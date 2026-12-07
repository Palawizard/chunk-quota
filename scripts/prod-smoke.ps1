[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [string]$BandId,
    [Parameter(Mandatory)]
    [ValidateSet('forge', 'fabric', 'neoforge')]
    [string]$Loader,
    [switch]$SkipBuild,
    [switch]$Fresh,
    [int]$ServerPort = 25566,
    [int]$RconPort = 25576,
    [int]$TimeoutMinutes = 10
)

# Production smoke test: install the loader's real dedicated server for one band, drop
# the packaged JAR into mods/, boot the server, check that the mod logged its loaded
# line, run the scenarios of scripts/smoke-scenarios.ps1, stop the server over RCON and
# check that it saved the world and exited with code 0. This tests the file players
# install, not a dev run (gradlew runServer).

. (Join-Path $PSScriptRoot 'common.ps1')
. (Join-Path $PSScriptRoot 'smoke-helpers.ps1')
. (Join-Path $PSScriptRoot 'smoke-scenarios.ps1')

$band = (Get-VersionMatrix).bands | Where-Object { $_.id -eq $BandId } | Select-Object -First 1
if (-not $band) { throw "Unknown band '$BandId'." }
$loaderConfig = $band.loaders.$Loader
if (-not $loaderConfig) { throw "Loader '$Loader' is not defined for band '$BandId'." }

$modProps = Get-ModProperties
$bandProps = Get-BandProperties $loaderConfig
$modId = $modProps['mod_id']
$expectedLine = "[$modId] loaded on $Loader, band $BandId"
$rconPassword = "$modId-smoke"
$cacheRoot = Join-Path $ProjectRoot 'build/prod-smoke'
$serverDir = Join-Path $cacheRoot "$BandId-$Loader"
$installedMarker = Join-Path $serverDir '.installed'

function Get-File {
    param([string]$Url, [string]$Destination)
    if (Test-Path -LiteralPath $Destination) { return }
    New-Item -ItemType Directory -Path (Split-Path -Parent $Destination) -Force | Out-Null
    Write-Host "  download $Url"
    $partial = "$Destination.part"
    Invoke-WebRequest -Uri $Url -OutFile $partial -UseBasicParsing -TimeoutSec 300
    Move-Item -LiteralPath $partial -Destination $Destination -Force
}

function Get-ModJar {
    $libs = Join-Path (Get-BandDirectory $loaderConfig) 'build/libs'
    $name = "$($loaderConfig.artifact)-$($modProps['mod_version']).jar"
    $jar = Join-Path $libs $name
    if (-not (Test-Path -LiteralPath $jar)) { throw "No release JAR $name in $libs. Build the band first." }
    return $jar
}

function Install-FabricServer {
    $installers = Invoke-RestMethod -Uri 'https://meta.fabricmc.net/v2/versions/installer' -TimeoutSec 120
    $installer = ($installers | Where-Object { $_.stable } | Select-Object -First 1).version
    $loaderVersion = $bandProps['fabric_loader_version']
    $url = "https://meta.fabricmc.net/v2/versions/loader/$($band.compileTarget)/$loaderVersion/$installer/server/jar"
    Get-File -Url $url -Destination (Join-Path $serverDir 'fabric-server-launch.jar')
}

function Install-InstallerServer {
    param([string]$Url, [string]$JavaExe)
    $installer = Join-Path $cacheRoot "_installers/$(Split-Path -Leaf $Url)"
    Get-File -Url $Url -Destination $installer
    Write-Host "  installServer ($BandId/$Loader)"
    $log = Join-Path $serverDir 'install.log'
    # The installer writes its own log next to the current directory, so run it from the server folder.
    Push-Location -LiteralPath $serverDir
    try { $run = Invoke-NativeCapture -FilePath $JavaExe -Arguments @('-jar', $installer, '--installServer', $serverDir) } finally { Pop-Location }
    Set-Content -LiteralPath $log -Value $run.Output -Encoding utf8
    if ($run.Code -ne 0) { throw "installServer failed, see $log." }
}

function Get-InstallerLaunchArgs {
    $libraries = Join-Path $serverDir 'libraries'
    $argsName = if ($OnWindows) { 'win_args.txt' } else { 'unix_args.txt' }
    $argsFile = Get-ChildItem -LiteralPath $libraries -Recurse -Filter $argsName -File -ErrorAction SilentlyContinue |
        Select-Object -First 1
    $launch = @()
    if (Test-Path -LiteralPath (Join-Path $serverDir 'user_jvm_args.txt')) { $launch += '@user_jvm_args.txt' }
    if ($argsFile) {
        $relative = $argsFile.FullName.Substring($serverDir.Length).TrimStart('\', '/')
        $launch += "@$relative"
    } else {
        $shim = Get-ChildItem -LiteralPath $serverDir -Filter '*-shim.jar' -File -ErrorAction SilentlyContinue | Select-Object -First 1
        if (-not $shim) { throw "The installer produced neither $argsName nor a shim JAR in $serverDir." }
        $launch += @('-jar', $shim.Name)
    }
    return $launch + 'nogui'
}

function Write-ServerConfig {
    Set-Content -LiteralPath (Join-Path $serverDir 'eula.txt') -Value 'eula=true' -Encoding ascii
    Set-Content -LiteralPath (Join-Path $serverDir 'server.properties') -Encoding ascii -Value (@(
        'online-mode=false'
        "server-port=$ServerPort"
        'enable-rcon=true'
        "rcon.port=$RconPort"
        "rcon.password=$rconPassword"
        'view-distance=4'
        'simulation-distance=4'
        'spawn-protection=0'
        'level-name=smokeworld'
        # Only this machine can join the offline-mode server or reach RCON, whose password is public.
        'server-ip=127.0.0.1'
        # The join client stands in the air after a teleport; without this the server kicks it.
        'allow-flight=true'
    ) + @(Get-SmokeServerProperties))
}

function Reset-ServerState {
    param([string]$ModJar)
    $mods = Join-Path $serverDir 'mods'
    if (Test-Path -LiteralPath $mods) { Remove-Item -LiteralPath $mods -Recurse -Force }
    New-Item -ItemType Directory -Path $mods -Force | Out-Null
    Copy-Item -LiteralPath $ModJar -Destination $mods
    foreach ($stale in 'smokeworld', 'logs', 'crash-reports', "config/$modId.json") {
        $path = Join-Path $serverDir $stale
        if (Test-Path -LiteralPath $path) { Remove-Item -LiteralPath $path -Recurse -Force }
    }
}

function Read-ExactBytes {
    param([System.IO.Stream]$Stream, [int]$Count)
    $buffer = New-Object byte[] $Count
    $offset = 0
    while ($offset -lt $Count) {
        $read = $Stream.Read($buffer, $offset, $Count - $offset)
        if ($read -le 0) { throw 'RCON connection closed.' }
        $offset += $read
    }
    return , $buffer
}

function Send-RconPacket {
    param([System.IO.Stream]$Stream, [int]$RequestId, [int]$Type, [string]$Body)
    $bytes = [System.Text.Encoding]::UTF8.GetBytes($Body)
    $length = 4 + 4 + $bytes.Length + 2
    $packet = New-Object byte[] (4 + $length)
    [Array]::Copy([BitConverter]::GetBytes([int]$length), 0, $packet, 0, 4)
    [Array]::Copy([BitConverter]::GetBytes($RequestId), 0, $packet, 4, 4)
    [Array]::Copy([BitConverter]::GetBytes($Type), 0, $packet, 8, 4)
    [Array]::Copy($bytes, 0, $packet, 12, $bytes.Length)
    $Stream.Write($packet, 0, $packet.Length)
    $Stream.Flush()
}

function Read-RconPacketId {
    param([System.IO.Stream]$Stream)
    $lengthBytes = Read-ExactBytes -Stream $Stream -Count 4
    $payload = Read-ExactBytes -Stream $Stream -Count ([BitConverter]::ToInt32($lengthBytes, 0))
    return [BitConverter]::ToInt32($payload, 0)
}

function Stop-ServerWithRcon {
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $client.Connect('127.0.0.1', $RconPort)
        $stream = $client.GetStream()
        $stream.ReadTimeout = 10000
        Send-RconPacket -Stream $stream -RequestId 1 -Type 3 -Body $rconPassword
        if ((Read-RconPacketId -Stream $stream) -ne 1) { throw 'RCON authentication failed.' }
        Send-RconPacket -Stream $stream -RequestId 2 -Type 2 -Body 'stop'
        Read-RconPacketId -Stream $stream | Out-Null
    } finally {
        $client.Dispose()
    }
}

function Get-ServerLog {
    $latest = Join-Path $serverDir 'logs/latest.log'
    $stdout = Join-Path $serverDir 'smoke.stdout.log'
    $text = ''
    foreach ($path in $latest, $stdout) {
        if (Test-Path -LiteralPath $path) { $text += (Get-Content -LiteralPath $path -Raw -ErrorAction SilentlyContinue) }
    }
    return $text
}

function Invoke-Server {
    # Boots the server, runs $WhileRunning once it is ready, stops it over RCON and returns the
    # log of this boot. A failure in $WhileRunning is thrown after the server stopped.
    param([string]$JavaExe, [string[]]$LaunchArgs, [string]$Boot, [scriptblock]$WhileRunning)
    $stdout = Join-Path $serverDir 'smoke.stdout.log'
    $stderr = Join-Path $serverDir 'smoke.stderr.log'
    Remove-Item -LiteralPath $stdout, $stderr -Force -ErrorAction SilentlyContinue
    # The log of the previous boot would show its 'Done' line, and its checks, before this server starts.
    Remove-Item -LiteralPath (Join-Path $serverDir 'logs/latest.log') -Force -ErrorAction SilentlyContinue

    Write-Host "Starting the $BandId/$Loader dedicated server with the release JAR ($Boot)"
    $startArgs = @{
        FilePath               = $JavaExe
        ArgumentList           = $LaunchArgs
        WorkingDirectory       = $serverDir
        RedirectStandardOutput = $stdout
        RedirectStandardError  = $stderr
        PassThru               = $true
    }
    if ($OnWindows) { $startArgs.WindowStyle = 'Hidden' }
    $process = Start-Process @startArgs
    # Windows PowerShell 5.1 only keeps the exit code of a process whose handle was read.
    if ($PSVersionTable.PSEdition -eq 'Desktop') { $null = $process.Handle }

    $deadline = (Get-Date).AddMinutes($TimeoutMinutes)
    $started = $false
    $stopSent = $false
    $rconFailures = 0
    $lastRconError = $null
    $scenarioDone = $false
    $scenarioError = $null
    $killed = $false
    $killError = $null
    $script:serverProcess = $process
    try {
        while ((Get-Date) -lt $deadline -and -not $process.HasExited) {
            $log = Get-ServerLog
            $started = $log -match 'Done \([^)]+\)! For help'
            if ($started -and -not $scenarioDone) {
                $scenarioDone = $true
                if ($WhileRunning) {
                    try { & $WhileRunning } catch { $scenarioError = $_ }
                }
            }
            if ($started -and -not $stopSent) {
                # The RCON listener can open a little after the "Done" line.
                try { Stop-ServerWithRcon; $stopSent = $true }
                catch {
                    $rconFailures++
                    $lastRconError = $_.Exception.Message
                    if ($rconFailures -gt 30) { break }
                }
            }
            if ($stopSent) { break }
            Start-Sleep -Seconds 1
        }
        if ($stopSent -and -not $process.HasExited) { $process.WaitForExit(60000) | Out-Null }
    } finally {
        if (-not $process.HasExited) {
            $killed = $true
            Write-Host '  server still running, killing it'
            try { $process.Kill($true) }
            catch {
                # Windows PowerShell 5.1 has no Kill(bool). taskkill fails when the server exits first,
                # and under 'Stop' its stderr would become an error that hides the original one.
                $killError = & { $ErrorActionPreference = 'Continue'; & taskkill.exe /PID $process.Id /T /F 2>&1 | Out-String }
            }
            if (-not $process.WaitForExit(30000)) {
                $killError = "server process $($process.Id) is still running after being killed, stop it before the next run. $killError"
            } else { $killError = $null }
        }
    }

    $log = Get-ServerLog
    $problems = New-Object System.Collections.Generic.List[string]
    if ($killError) { $problems.Add($killError.Trim()) }
    if ($scenarioError) {
        $problems.Add("scenario failed: $($scenarioError.Exception.Message)$($scenarioError.InvocationInfo.PositionMessage)")
    }
    if (-not $started) {
        $state = "it exited with code $($process.ExitCode)"
        if ($killed) { $state = "it was still starting after $TimeoutMinutes min" }
        $problems.Add("never reached 'Done! For help': $state.")
        $stdoutTail = (Get-Content -LiteralPath $stdout -Tail 40 -ErrorAction SilentlyContinue) -join [Environment]::NewLine
        $stderrTail = (Get-Content -LiteralPath $stderr -Tail 20 -ErrorAction SilentlyContinue) -join [Environment]::NewLine
        $problems.Add("end of the server output:$([Environment]::NewLine)$stdoutTail$([Environment]::NewLine)$stderrTail")
    } else {
        $loadedLine = ($log -split "`r?`n" | Where-Object { $_.Contains($expectedLine) } | Select-Object -First 1)
        if (-not $loadedLine) { $problems.Add("the log has no '$expectedLine' line.") }
        if (-not $stopSent) {
            $problems.Add("it could not be stopped over RCON: $lastRconError")
        } elseif ($killed) {
            $problems.Add('it did not exit within 60 s of the stop command and was killed.')
        } elseif ($process.ExitCode -ne 0) {
            $problems.Add("it exited with code $($process.ExitCode) after the stop command.")
        }
        if ($log -notmatch 'All dimensions are saved') { $problems.Add('it did not finish saving the world on shutdown.') }
        # The mod's own logger, the loader warning about the mod's resources (pack.mcmeta), and
        # Mixin messages about the mod's mixin config or refmap.
        $modPattern = "/(WARN|ERROR)\].*(\[$modId/|mod:$modId|$modId\.(mixins|refmap)\.json)"
        $modProblem = @($log -split "`r?`n" | Where-Object { $_ -match $modPattern }) | Select-Object -First 1
        if ($modProblem) { $problems.Add("it logged a warning or an error about the mod: $($modProblem.Trim())") }
    }
    if ($problems.Count -gt 0) {
        $nl = [Environment]::NewLine
        throw "$BandId/$Loader, $Boot`:$nl- $($problems -join "$nl- ")$($nl)Server files: $serverDir"
    }
    Write-Host "  log: $($loadedLine.Trim())"
    return $log
}

if (-not $SkipBuild) {
    Invoke-Gradle -ProjectDirectory (Get-BandDirectory $loaderConfig) -GradleJava $loaderConfig.gradleJava -Arguments @('build')
}

if ($Fresh -and (Test-Path -LiteralPath $serverDir)) { Remove-Item -LiteralPath $serverDir -Recurse -Force }
New-Item -ItemType Directory -Path $serverDir -Force | Out-Null

$javaExe = Get-JavaExe -Version $band.java
$modJar = Get-ModJar

$installKey = switch ($Loader) {
    'fabric' { "fabric $($band.compileTarget) $($bandProps['fabric_loader_version'])" }
    'forge' { "forge $($band.compileTarget)-$($bandProps['forge_version'])" }
    'neoforge' { "neoforge $($bandProps['neo_version'])" }
}
$installed = if (Test-Path -LiteralPath $installedMarker) { (Get-Content -LiteralPath $installedMarker -Raw).Trim() } else { '' }
if ($installed -and $installed -ne $installKey) {
    Write-Host "  cached server is '$installed', the band wants '$installKey': reinstalling"
    Remove-Item -LiteralPath $serverDir -Recurse -Force
    New-Item -ItemType Directory -Path $serverDir -Force | Out-Null
    $installed = ''
}
if (-not $installed) {
    switch ($Loader) {
        'fabric' { Install-FabricServer }
        'forge' {
            $version = "$($band.compileTarget)-$($bandProps['forge_version'])"
            Install-InstallerServer -JavaExe $javaExe -Url "https://maven.minecraftforge.net/net/minecraftforge/forge/$version/forge-$version-installer.jar"
        }
        'neoforge' {
            $version = $bandProps['neo_version']
            Install-InstallerServer -JavaExe $javaExe -Url "https://maven.neoforged.net/releases/net/neoforged/neoforge/$version/neoforge-$version-installer.jar"
        }
    }
    Set-Content -LiteralPath $installedMarker -Value $installKey -Encoding ascii
}

Write-ServerConfig
Reset-ServerState -ModJar $modJar
if ($Loader -eq 'fabric') {
    $launchArgs = @('-Xmx2G', '-jar', 'fabric-server-launch.jar', 'nogui')
} else {
    $launchArgs = Get-InstallerLaunchArgs
}
Invoke-SmokeScenarios -JavaExe $javaExe -LaunchArgs $launchArgs
Write-Host "$BandId/$Loader OK: the release JAR loaded on a real dedicated server, every scenario passed, and the server stopped cleanly each time." -ForegroundColor Green
