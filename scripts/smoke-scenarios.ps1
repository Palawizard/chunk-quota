# Scenarios of the production-JAR smoke test, dot-sourced by prod-smoke.ps1 after common.ps1 and
# smoke-helpers.ps1. They use its variables ($band, $modProps, $serverDir, $ServerPort, $RconPort,
# $rconPassword) and run over one boot, with the hook trace on (-Dchunkquota.hookTrace=true):
#   - /chunkquota answers the mod version over RCON;
#   - the headless join client, a vanilla client without the mod, joins, uses a spawn egg and a
#     block on a block under it, and leaves;
#   - the test harness works: the join client logs chat click and hover events, the action bar,
#     block and slot updates, entities added and removed, and the output of a command it runs;
#     a command run through RCON 'execute as' runs as that player;
#   - every game hook of the mod logs that it was reached: block change, chunk load and unload,
#     entity add from each source, entity chunk change, entity removal, block placement by a
#     dispenser. The trace logs each hook once per boot, so a wait proves that the hook was
#     reached during the boot, not that this step reached it.
# Then the quota scenarios of smoke-quota.ps1, the action scenarios of smoke-actions.ps1, the
# removal scenarios of smoke-removals.ps1 and the marker scenarios of smoke-markers.ps1, and a
# second boot with a broken config file.
# Works on Windows PowerShell 5.1 and on PowerShell 7.

. (Join-Path $PSScriptRoot 'smoke-quota.ps1')
. (Join-Path $PSScriptRoot 'smoke-actions.ps1')
. (Join-Path $PSScriptRoot 'smoke-removals.ps1')
. (Join-Path $PSScriptRoot 'smoke-markers.ps1')

function Get-SmokeServerProperties {
    # Operators get level 2, the staff level: /chunkquota reload, at level 3, stays refused to them.
    # Command blocks, minecarts included, run only when enabled.
    return @('op-permission-level=2', 'enable-command-block=true')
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
    param([string]$Pattern, [int]$Seconds = 30, [string]$Name = 'SmokeBot')
    $deadline = (Get-Date).AddSeconds($Seconds)
    while ((Get-JoinBotLog $serverDir $Name) -notmatch $Pattern) {
        if ((Get-Date) -gt $deadline) { throw "The join bot log of $Name has no '$Pattern' after $Seconds s." }
        Start-Sleep -Milliseconds 250
    }
}

function Wait-JoinBotSettled {
    # After a teleport the client reports its position at once. When that report reaches the server
    # before its next tick, the server measures the move from the position of its last tick, finds
    # it too quick and sends the player back with a new teleport; until the client confirms it, the
    # server ignores the use of an item on a block. Settled: no new teleport for one second.
    param([int]$Seconds = 10, [string]$Name = 'SmokeBot')
    $deadline = (Get-Date).AddSeconds($Seconds)
    $teleports = -1
    while ($true) {
        $count = ([regex]::Matches((Get-JoinBotLog $serverDir $Name), '(?m)^\[join-bot\] at ')).Count
        if ($count -eq $teleports) { return }
        if ((Get-Date) -gt $deadline) { throw "The join bot $Name was still being teleported after $Seconds s." }
        $teleports = $count
        Start-Sleep -Seconds 1
    }
}

function Invoke-SmokeBotCommand {
    # Runs a command as the player, through RCON: the player's position and '@s', the console's
    # output and permission level.
    param([string]$Name, [string]$Command, [string]$Pattern)
    return Invoke-SmokeRcon -Command "execute as $Name at @s run $Command" -Pattern $Pattern
}

function Get-SmokeProtocolId {
    # The protocol id the join bot logs for an entity type, an item or a block (default state).
    param([ValidateSet('entity', 'item', 'block')][string]$Kind, [string]$Id)
    $answer = Invoke-SmokeRcon -Command "cqtest id $Kind $Id" -Pattern "^$Kind $([regex]::Escape($Id)) \d+$"
    return [int]($answer -split ' ')[-1]
}

function Invoke-SmokeHarness {
    # The join client stands on a stone block at y 249, with its chunk loaded.
    param([string]$Name)
    $hopperState = Get-SmokeProtocolId -Kind block -Id 'minecraft:hopper'
    $hopperItem = Get-SmokeProtocolId -Kind item -Id 'minecraft:hopper'
    $displayType = Get-SmokeProtocolId -Kind entity -Id 'minecraft:block_display'

    $message = '{"text":"Harness ","extra":[{"text":"[Run]","clickEvent":{"action":"run_command","value":"/cqtest"},"hoverEvent":{"action":"show_text","contents":"Hover text"}}]}'
    Invoke-SmokeRcon -Command "tellraw $Name $message" -Pattern '^$' | Out-Null
    Wait-JoinBotLog -Pattern 'chat: Harness \[Run\]'
    Wait-JoinBotLog -Pattern 'chat click: run_command /cqtest'
    Wait-JoinBotLog -Pattern 'chat hover: Hover text'
    Invoke-SmokeRcon -Command "cqtest actionbar $Name Overlay text" -Pattern "^actionbar sent to $Name$" | Out-Null
    Wait-JoinBotLog -Pattern 'actionbar: Overlay text'
    Invoke-SmokeRcon -Command "title $Name actionbar `"Title text`"" -Pattern 'actionbar' | Out-Null
    Wait-JoinBotLog -Pattern 'actionbar: Title text'

    # One block, then four in one section in one tick (one section update packet).
    Invoke-SmokeBotCommand -Name $Name -Command 'setblock ~2 ~-1 ~ minecraft:hopper' -Pattern 'Changed the block' | Out-Null
    Wait-JoinBotLog -Pattern "block -?\d+ 249 -?\d+ state $hopperState\b"
    $position = [regex]::Match((Get-JoinBotLog $serverDir $Name), 'at (-?\d+)\.\d 250\.0 (-?\d+)\.\d')
    $x0 = [Math]::Floor([int]$position.Groups[1].Value / 16) * 16
    $z0 = [Math]::Floor([int]$position.Groups[2].Value / 16) * 16
    Invoke-SmokeRcon -Command "fill $x0 246 $z0 $($x0 + 3) 246 $z0 minecraft:hopper" -Pattern 'Successfully filled 4' | Out-Null
    foreach ($dx in 0..3) { Wait-JoinBotLog -Pattern "block $($x0 + $dx) 246 $z0 state $hopperState\b" }

    Invoke-SmokeRcon -Command "give $Name minecraft:hopper 5" -Pattern 'Gave 5' | Out-Null
    Wait-JoinBotLog -Pattern "slot container 0 slot \d+ item $hopperItem count 5"

    Invoke-SmokeBotCommand -Name $Name -Command 'summon minecraft:block_display ~ ~ ~ {Tags:["cq_harness"]}' -Pattern 'Summoned' | Out-Null
    Wait-JoinBotLog -Pattern "entity add \d+ type $displayType at"
    $entityId = [regex]::Match((Get-JoinBotLog $serverDir $Name), "entity add (\d+) type $displayType at").Groups[1].Value
    Invoke-SmokeRcon -Command 'kill @e[tag=cq_harness]' -Pattern 'Killed' | Out-Null
    Wait-JoinBotLog -Pattern "entity remove( \d+)* $entityId\b"

    Invoke-SmokeBotCommand -Name $Name -Command 'cqtest actionbar @s Run as the player' -Pattern "^actionbar sent to $Name$" | Out-Null
    Wait-JoinBotLog -Pattern 'actionbar: Run as the player'
    Invoke-SmokeRcon -Command "op $Name" -Pattern 'Made' | Out-Null
    Invoke-SmokeRcon -Command "tellraw $Name `"joinbot:run cqtest id item minecraft:hopper`"" -Pattern '^$' | Out-Null
    Wait-JoinBotLog -Pattern "chat: item minecraft:hopper $hopperItem"
    Invoke-SmokeRcon -Command "deop $Name" -Pattern 'Made' | Out-Null
    Write-Host '  the test harness logged chat events, the action bar, blocks, slots, entities and command output'
}

function Invoke-SmokeJoin {
    # The client stands on a stone block high in the air, uses a spawn egg on it, then a stone
    # block, and leaves by itself when asked to.
    param([string]$JavaExe)
    $settings = Get-MinecraftVersionSettings $band.compileTarget
    Install-JoinBotClasses -JavaExe $JavaExe -Destination (Join-Path $serverDir 'join-bot')
    $offset = (Get-ServerLogText $serverDir).Length
    $bot = Start-JoinBotProcess -JavaExe $JavaExe -ClassDir 'join-bot' -WorkDir $serverDir -Port $ServerPort `
        -Protocol $settings.Protocol -Name 'SmokeBot' -StaySeconds 45 -ViewDistance 4
    try {
        Wait-ServerLog -ServerDir $serverDir -Process $script:serverProcess -Pattern 'SmokeBot\[[^\]]*\] logged in' -Seconds 120 -Offset $offset
        Invoke-SmokeRcon -Command 'execute at SmokeBot run tp SmokeBot ~ 250 ~' -Pattern 'Teleported' | Out-Null
        Wait-JoinBotLog -Pattern 'at -?\d+\.\d -?250\.0 -?\d+\.\d'
        Wait-JoinBotSettled
        Invoke-SmokeRcon -Command 'execute at SmokeBot run setblock ~ ~-1 ~ minecraft:stone' -Pattern 'Changed the block' | Out-Null
        Invoke-SmokeRcon -Command 'give SmokeBot minecraft:cow_spawn_egg' -Pattern 'Gave 1' | Out-Null
        Invoke-SmokeRcon -Command 'tellraw SmokeBot "joinbot:use-item-below"' -Pattern '^$' | Out-Null
        Wait-SmokeHook 'spawn-egg-use'
        Invoke-SmokeRcon -Command 'give SmokeBot minecraft:stone' -Pattern 'Gave 1' | Out-Null
        Invoke-SmokeRcon -Command 'tellraw SmokeBot "joinbot:use-item-below"' -Pattern '^$' | Out-Null
        Wait-SmokeHook 'block-item-place:player'
        Invoke-SmokeHarness -Name 'SmokeBot'
        Invoke-SmokeRcon -Command 'tellraw SmokeBot "joinbot:leave"' -Pattern '^$' | Out-Null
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
    # The removal scenarios log the water sources the level cannot break, and the zombie and the
    # hopper whose drops throw.
    Invoke-Server -JavaExe $JavaExe -LaunchArgs $traceArgs -Boot 'boot 1: command, join, hooks and quotas' `
        -ExpectedModError '/WARN\].*could not break minecraft:water at minecraft:the_end |/ERROR\].* zombies: could not remove minecraft:zombie at minecraft:overworld 4227 200 4003$|/ERROR\].* hoppers: broke minecraft:hopper at minecraft:overworld 4237 201 4013, .*but an error was thrown' -WhileRunning {
        $expected = [regex]::Escape("$($modProps['mod_name']) $($modProps['mod_version'])")
        Invoke-SmokeRcon -Command $modProps['mod_id'] -Pattern "^$expected$" | Out-Null
        Invoke-SmokeJoin -JavaExe $JavaExe
        Invoke-SmokeWorldHooks
        Invoke-SmokeQuota -JavaExe $JavaExe
    } | Out-Null
    Invoke-SmokeBrokenConfig -JavaExe $JavaExe -LaunchArgs $LaunchArgs
}
