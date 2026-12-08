# Scenarios of the production-JAR smoke test, dot-sourced by prod-smoke.ps1 after common.ps1 and
# smoke-helpers.ps1. They use its variables ($band, $modProps, $serverDir, $ServerPort, $RconPort,
# $rconPassword) and run over one boot:
#   - /chunkquota answers the mod version over RCON;
#   - the headless join client, a vanilla client without the mod, joins, stays 5 s and leaves.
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

function Invoke-SmokeJoin {
    param([string]$JavaExe)
    $settings = Get-MinecraftVersionSettings $band.compileTarget
    Install-JoinBotClasses -JavaExe $JavaExe -Destination (Join-Path $serverDir 'join-bot')
    $offset = (Get-ServerLogText $serverDir).Length
    $bot = Start-JoinBotProcess -JavaExe $JavaExe -ClassDir 'join-bot' -WorkDir $serverDir -Port $ServerPort `
        -Protocol $settings.Protocol -Name 'SmokeBot' -StaySeconds 5 -ViewDistance 4
    try {
        Wait-ServerLog -ServerDir $serverDir -Process $script:serverProcess -Pattern 'SmokeBot\[[^\]]*\] logged in' -Seconds 120 -Offset $offset
        Assert-JoinBotLeft -Process $bot -WorkDir $serverDir -Name 'SmokeBot' -Seconds 60
        Wait-ServerLog -ServerDir $serverDir -Process $script:serverProcess -Pattern 'SmokeBot lost connection' -Seconds 30 -Offset $offset
        Write-Host '  a vanilla client without the mod joined and left normally'
    } finally {
        Stop-ProcessTree $bot
    }
}

function Invoke-SmokeScenarios {
    param([string]$JavaExe, [string[]]$LaunchArgs)

    Invoke-Server -JavaExe $JavaExe -LaunchArgs $LaunchArgs -Boot 'boot 1: command and join' -WhileRunning {
        $expected = [regex]::Escape("$($modProps['mod_name']) $($modProps['mod_version'])")
        Invoke-SmokeRcon -Command $modProps['mod_id'] -Pattern "^$expected$" | Out-Null
        Invoke-SmokeJoin -JavaExe $JavaExe
    } | Out-Null
}
