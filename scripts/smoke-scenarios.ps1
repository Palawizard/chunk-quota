# Scenarios of the production-JAR smoke test, dot-sourced by prod-smoke.ps1 after common.ps1 and
# smoke-helpers.ps1. They use its variables ($band, $modProps, $serverDir, $ServerPort, $RconPort,
# $rconPassword) and run over one boot, with the hook trace on (-Dchunkquota.hookTrace=true):
#   - /chunkquota answers the mod version over RCON;
#   - the headless join client, a vanilla client without the mod, joins, uses a spawn egg and a
#     block on a block under it, and leaves;
#   - every game hook of the mod logs that it was reached: block change, chunk load and unload,
#     entity add from each source, entity chunk change, entity removal, block placement by a
#     dispenser. The trace logs each hook once per boot, so a wait proves that the hook was
#     reached during the boot, not that this step reached it.
# Works on Windows PowerShell 5.1 and on PowerShell 7.

function Get-SmokeServerProperties {
    return @()
}

function Invoke-SmokeRcon {
    param([string]$Command, [string]$Pattern)
    $answer = Invoke-Rcon -Port $RconPort -Password $rconPassword -Command $Command -Retries 30
    if ($Pattern -and $answer -notmatch $Pattern) { throw "RCON '$Command' answered '$answer', expected /$Pattern/." }
    return $answer
}

function Wait-SmokeHook {
    param([string]$Hook, [int]$Seconds = 60)
    $pattern = "\[$($modProps['mod_id'])\] hook $([regex]::Escape($Hook)) reached"
    try {
        Wait-ServerLog -ServerDir $serverDir -Process $script:serverProcess -Pattern $pattern -Seconds $Seconds
    } catch {
        $botLog = Get-JoinBotLog $serverDir 'SmokeBot'
        if ($botLog) { throw "$($_.Exception.Message) Join bot log:$([Environment]::NewLine)$botLog" }
        throw
    }
    Write-Host "  hook $Hook reached"
}

function Wait-SmokeLoaded {
    # forceload returns before the chunks are loaded; the steps after it need them loaded.
    param([string[]]$Positions, [int]$Seconds = 60)
    $deadline = (Get-Date).AddSeconds($Seconds)
    foreach ($position in $Positions) {
        while ((Invoke-SmokeRcon -Command "execute if loaded $position") -notmatch '^Test passed') {
            if ((Get-Date) -gt $deadline) { throw "The block at $position is not loaded after $Seconds s." }
            Start-Sleep -Milliseconds 500
        }
    }
}

function Wait-JoinBotLog {
    param([string]$Pattern, [int]$Seconds = 30)
    $deadline = (Get-Date).AddSeconds($Seconds)
    while ((Get-JoinBotLog $serverDir 'SmokeBot') -notmatch $Pattern) {
        if ((Get-Date) -gt $deadline) { throw "The join bot log has no '$Pattern' after $Seconds s." }
        Start-Sleep -Milliseconds 250
    }
}

function Invoke-SmokeJoin {
    # The client stands on a stone block high in the air, uses a spawn egg on it, then a stone
    # block, and leaves by itself after its stay.
    param([string]$JavaExe)
    $settings = Get-MinecraftVersionSettings $band.compileTarget
    Install-JoinBotClasses -JavaExe $JavaExe -Destination (Join-Path $serverDir 'join-bot')
    $offset = (Get-ServerLogText $serverDir).Length
    $bot = Start-JoinBotProcess -JavaExe $JavaExe -ClassDir 'join-bot' -WorkDir $serverDir -Port $ServerPort `
        -Protocol $settings.Protocol -Name 'SmokeBot' -StaySeconds 20 -ViewDistance 4
    try {
        Wait-ServerLog -ServerDir $serverDir -Process $script:serverProcess -Pattern 'SmokeBot\[[^\]]*\] logged in' -Seconds 120 -Offset $offset
        Invoke-SmokeRcon -Command 'execute at SmokeBot run tp SmokeBot ~ 250 ~' -Pattern 'Teleported' | Out-Null
        Wait-JoinBotLog -Pattern 'at -?\d+\.\d -?250\.0 -?\d+\.\d'
        Invoke-SmokeRcon -Command 'execute at SmokeBot run setblock ~ ~-1 ~ minecraft:stone' -Pattern 'Changed the block' | Out-Null
        Invoke-SmokeRcon -Command 'give SmokeBot minecraft:cow_spawn_egg' -Pattern 'Gave 1' | Out-Null
        Invoke-SmokeRcon -Command 'tellraw SmokeBot "joinbot:use-item-below"' -Pattern '^$' | Out-Null
        Wait-SmokeHook 'spawn-egg-use'
        Invoke-SmokeRcon -Command 'give SmokeBot minecraft:stone' -Pattern 'Gave 1' | Out-Null
        Invoke-SmokeRcon -Command 'tellraw SmokeBot "joinbot:use-item-below"' -Pattern '^$' | Out-Null
        Wait-SmokeHook 'block-item-place:player'
        Assert-JoinBotLeft -Process $bot -WorkDir $serverDir -Name 'SmokeBot' -Seconds 60
        Wait-ServerLog -ServerDir $serverDir -Process $script:serverProcess -Pattern 'SmokeBot lost connection' -Seconds 30 -Offset $offset
        Write-Host '  a vanilla client without the mod joined, used items and left normally'
    } finally {
        Stop-ProcessTree $bot
    }
}

function Invoke-SmokeWorldHooks {
    # A far area no player is near: generated, loaded, changed, unloaded and loaded again from disk.
    $area = '4000 4000 4095 4095'
    $areaBlocks = @('4000 200 4000', '4095 200 4095', '4040 200 4008')
    Invoke-SmokeRcon -Command "forceload add $area" -Pattern '^Marked \d+ chunks' | Out-Null
    Wait-SmokeLoaded $areaBlocks
    Wait-SmokeHook 'chunk-load'
    Wait-SmokeHook 'entity-add:world-generation'
    Invoke-SmokeRcon -Command 'setblock 4008 200 4008 minecraft:stone' -Pattern 'Changed the block' | Out-Null
    Wait-SmokeHook 'block-change'

    Invoke-SmokeRcon -Command 'summon minecraft:cow 4008 201 4008 {NoAI:1b,Tags:["cq_move"]}' -Pattern 'Summoned' | Out-Null
    Wait-SmokeHook 'entity-add:new'
    Invoke-SmokeRcon -Command 'tp @e[tag=cq_move] 4040 201 4008' -Pattern 'Teleported' | Out-Null
    Wait-SmokeHook 'entity-chunk-change'
    Invoke-SmokeRcon -Command 'execute as @e[tag=cq_move] in minecraft:the_nether run tp @s 0 100 0' -Pattern 'Teleported' | Out-Null
    Wait-SmokeHook 'entity-add:teleport'
    Wait-SmokeHook 'entity-remove:changed_dimension'

    Invoke-SmokeRcon -Command 'summon minecraft:cow 4012 201 4012 {NoAI:1b,Tags:["cq_kill"]}' -Pattern 'Summoned' | Out-Null
    Invoke-SmokeRcon -Command 'kill @e[tag=cq_kill]' -Pattern 'Killed' | Out-Null
    Wait-SmokeHook 'entity-remove:killed'

    Invoke-SmokeRcon -Command 'setblock 4016 200 4016 minecraft:dispenser[facing=up]' -Pattern 'Changed the block' | Out-Null
    Invoke-SmokeRcon -Command 'item replace block 4016 200 4016 container.0 with minecraft:shulker_box' -Pattern '^Replaced a slot' | Out-Null
    Invoke-SmokeRcon -Command 'setblock 4017 200 4016 minecraft:redstone_block' -Pattern 'Changed the block' | Out-Null
    Wait-SmokeHook 'block-item-place:no-player'

    Invoke-SmokeRcon -Command 'summon minecraft:cow 4020 201 4020 {NoAI:1b,PersistenceRequired:1b}' -Pattern 'Summoned' | Out-Null
    Invoke-SmokeRcon -Command "forceload remove $area" -Pattern '^Unmarked \d+ chunks' | Out-Null
    Wait-SmokeHook 'chunk-unload'
    Wait-SmokeHook 'entity-remove:unloaded_to_chunk'
    Invoke-SmokeRcon -Command "forceload add $area" -Pattern '^Marked \d+ chunks' | Out-Null
    Wait-SmokeLoaded $areaBlocks
    Wait-SmokeHook 'entity-add:disk'
}

function Invoke-SmokeScenarios {
    param([string]$JavaExe, [string[]]$LaunchArgs)

    $traceArgs = @("-D$($modProps['mod_id']).hookTrace=true") + $LaunchArgs
    Invoke-Server -JavaExe $JavaExe -LaunchArgs $traceArgs -Boot 'boot 1: command, join and hooks' -WhileRunning {
        $expected = [regex]::Escape("$($modProps['mod_name']) $($modProps['mod_version'])")
        Invoke-SmokeRcon -Command $modProps['mod_id'] -Pattern "^$expected$" | Out-Null
        Invoke-SmokeJoin -JavaExe $JavaExe
        Invoke-SmokeWorldHooks
    } | Out-Null
}
