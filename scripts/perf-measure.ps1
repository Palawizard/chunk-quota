[CmdletBinding()]
param(
    [string]$BandId = '1.21-1.21.4',
    [ValidateSet('neoforge')]
    [string]$Loader = 'neoforge',
    [int]$WarmupSeconds = 60,
    [int]$RunSeconds = 120,
    [int]$Runs = 3,
    [int]$SampleSeconds = 5,
    [string]$Heap = '4G',
    [int]$ServerPort = 25567,
    [int]$RconPort = 25577,
    [switch]$Actions
)

# PERF-01: mean tick time and area load time, with the mod and without it, on a reference
# scene. Reuses the dedicated server that prod-smoke.ps1 installed, in its own folder.
#
# The reference world is made once, without the mod: 25 chunks (0 0 to 4 4, forced loaded),
# each with 64 hoppers and 60 cows in a barrier pen, and a spawn chunk radius of 20, so the
# server loads 1681 pregenerated chunks before its "Done" line. The mod runs with its default
# config (the starter rules), under which each chunk holds 60 farm animals (the limit) and
# 64 hoppers (over the limit of 48, so 25 incidents open).
#
# Load time: the "Done (N s)" of a boot on a fresh copy of the world, median of $Runs boots per
# mode, the modes taking turns. Tick time: one boot per mode, $WarmupSeconds of warm-up, then
# $Runs runs of $RunSeconds; each run is the mean of the loader's tps command ("Overall", a
# mean of the last 100 ticks) read every $SampleSeconds, and the result is the median run.
#
# With -Actions, the mod runs the starter rules with every action on (refusals and both removals,
# their default budgets): its passes break the hoppers over the limit, 20 a minute, during the
# whole measurement, so the incidents close one after the other instead of staying open.

. (Join-Path $PSScriptRoot 'common.ps1')
. (Join-Path $PSScriptRoot 'smoke-helpers.ps1')

$ErrorActionPreference = 'Stop'
$band = (Get-VersionMatrix).bands | Where-Object { $_.id -eq $BandId } | Select-Object -First 1
if (-not $band) { throw "Unknown band '$BandId'." }
$loaderConfig = $band.loaders.$Loader
$modProps = Get-ModProperties
$modId = $modProps['mod_id']
$modJar = Join-Path (Get-BandDirectory $loaderConfig) "build/libs/$($loaderConfig.artifact)-$($modProps['mod_version']).jar"
if (-not (Test-Path -LiteralPath $modJar)) { throw "No release JAR $modJar. Build the band first." }
$smokeDir = Join-Path $ProjectRoot "build/prod-smoke/$BandId-$Loader"
$marker = Join-Path $smokeDir '.installed'
if (-not (Test-Path -LiteralPath $marker)) { throw "No server in $smokeDir. Run prod-smoke.ps1 for this band first." }
$loaderVersion = ((Get-Content -Raw -LiteralPath $marker).Trim() -split ' ')[1]
$perfDir = Join-Path $ProjectRoot "build/perf/$BandId-$Loader"
$templateDir = Join-Path $perfDir 'template'
$password = "$modId-perf"
$java = Get-JavaExe ([int]$band.java)
$argsFile = if ($OnWindows) { 'win_args.txt' } else { 'unix_args.txt' }

function Initialize-PerfServer {
    New-Item -ItemType Directory -Path $perfDir -Force | Out-Null
    if (-not (Test-Path -LiteralPath (Join-Path $perfDir 'libraries'))) {
        Write-Host "  copying the server from $smokeDir"
        Copy-Item -LiteralPath (Join-Path $smokeDir 'libraries') -Destination $perfDir -Recurse
    }
    Set-Content -LiteralPath (Join-Path $perfDir 'eula.txt') -Value 'eula=true' -Encoding ascii
    Set-Content -LiteralPath (Join-Path $perfDir 'user_jvm_args.txt') -Value '' -Encoding ascii
    Set-Content -LiteralPath (Join-Path $perfDir 'server.properties') -Encoding ascii -Value @(
        'online-mode=false'
        'server-ip=127.0.0.1'
        "server-port=$ServerPort"
        'enable-rcon=true'
        "rcon.port=$RconPort"
        "rcon.password=$password"
        'level-name=perfworld'
        'level-seed=chunkquota-perf'
        'view-distance=10'
        'simulation-distance=10'
        'spawn-protection=0'
        'max-players=1'
    )
}

function Start-PerfServer {
    param([bool]$WithMod)
    $mods = Join-Path $perfDir 'mods'
    if (Test-Path -LiteralPath $mods) { Remove-Item -LiteralPath $mods -Recurse -Force }
    New-Item -ItemType Directory -Path $mods -Force | Out-Null
    if ($WithMod) { Copy-Item -LiteralPath $modJar -Destination $mods }
    $config = Join-Path $perfDir "config/$modId.json"
    if (Test-Path -LiteralPath $config) { Remove-Item -LiteralPath $config -Force }
    if ($WithMod -and $Actions) {
        New-Item -ItemType Directory -Path (Split-Path -Parent $config) -Force | Out-Null
        $on = '{"enabled": true}'
        Set-Content -LiteralPath $config -Encoding ascii -Value `
            "{`"actions`": {`"denyEntities`": $on, `"denyBlocks`": $on, `"removeEntities`": $on, `"removeBlocks`": $on}}"
    }
    $out = Join-Path $perfDir 'perf.stdout.log'
    Remove-Item -LiteralPath $out, (Join-Path $perfDir 'perf.stderr.log') -Force -ErrorAction SilentlyContinue
    $launch = @("-Xms$Heap", "-Xmx$Heap", '@user_jvm_args.txt', "@libraries/net/neoforged/neoforge/$loaderVersion/$argsFile", 'nogui')
    $startArgs = @{
        FilePath               = $java
        ArgumentList           = $launch
        WorkingDirectory       = $perfDir
        RedirectStandardOutput = $out
        RedirectStandardError  = (Join-Path $perfDir 'perf.stderr.log')
        PassThru               = $true
    }
    if ($OnWindows) { $startArgs.WindowStyle = 'Hidden' }
    $process = Start-Process @startArgs
    if ($PSVersionTable.PSEdition -eq 'Desktop') { $null = $process.Handle }
    $deadline = (Get-Date).AddMinutes(10)
    while ($true) {
        $text = ''
        if (Test-Path -LiteralPath $out) { $text = [string](Get-Content -Raw -LiteralPath $out) }
        if ($text -match 'Done \((\d+(?:\.\d+)?)s\)!') {
            $seconds = [double]::Parse($Matches[1], [Globalization.CultureInfo]::InvariantCulture)
            break
        }
        if ($process.HasExited) { throw "The server exited with code $($process.ExitCode) before its Done line; see $out." }
        if ((Get-Date) -gt $deadline) { Stop-ProcessTree $process; throw "No Done line within 10 minutes; see $out." }
        Start-Sleep -Milliseconds 200
    }
    if ($WithMod -and $text -notmatch "\[$modId\] loaded on $Loader") { Stop-ProcessTree $process; throw 'The mod did not load.' }
    return [pscustomobject]@{ Process = $process; DoneSeconds = $seconds }
}

function Open-Rcon {
    $attempt = 0
    while ($true) {
        $client = New-Object System.Net.Sockets.TcpClient
        try {
            $client.Connect('127.0.0.1', $RconPort)
            $stream = $client.GetStream()
            $stream.ReadTimeout = 30000
            Send-RconRequest -Stream $stream -RequestId 1 -Type 3 -Body $password
            if ((Read-RconReply -Stream $stream).Id -ne 1) { throw 'wrong password' }
            return [pscustomobject]@{ Client = $client; Stream = $stream }
        } catch {
            $client.Dispose()
            $attempt++
            if ($attempt -gt 30) { throw "RCON on port ${RconPort}: no login: $($_.Exception.Message)" }
            Start-Sleep -Seconds 1
        }
    }
}

function Send-Command {
    param($Rcon, [string]$Command)
    Send-RconRequest -Stream $Rcon.Stream -RequestId 2 -Type 2 -Body $Command
    return (Read-RconReply -Stream $Rcon.Stream).Body.Trim()
}

function Stop-PerfServer {
    # Stops the server over RCON, connecting when no connection is given; kills it when that fails.
    param($Server, $Rcon)
    $stopped = $false
    try {
        if ($null -eq $Rcon) { $Rcon = Open-Rcon }
        Send-RconRequest -Stream $Rcon.Stream -RequestId 2 -Type 2 -Body 'stop'
        $stopped = $Server.Process.WaitForExit(120000)
    } finally {
        if ($null -ne $Rcon) { $Rcon.Client.Dispose() }
        if (-not $stopped) { Stop-ProcessTree $Server.Process }
    }
    if (-not $stopped) { throw 'The server did not stop within 2 minutes; its process was killed.' }
}

function Stop-PerfServerAfter {
    # For a finally block: a failed stop is thrown only when the try block did not fail first, so
    # the first error is the one reported.
    param($Server, $Rcon, $Failure)
    try {
        Stop-PerfServer $Server $Rcon
    } catch {
        if ($null -eq $Failure) { throw }
        Write-Warning "The server also failed to stop: $_"
    }
}

function Copy-World {
    param([string]$From, [string]$To)
    if (Test-Path -LiteralPath $To) { Remove-Item -LiteralPath $To -Recurse -Force }
    Copy-Item -LiteralPath $From -Destination $To -Recurse
}

function New-ReferenceWorld {
    $world = Join-Path $perfDir 'perfworld'
    if (Test-Path -LiteralPath $world) { Remove-Item -LiteralPath $world -Recurse -Force }
    Write-Host 'Reference world: generating and building the scene (without the mod)'
    $server = Start-PerfServer -WithMod $false
    $rcon = $null
    $failure = $null
    try {
        $rcon = Open-Rcon
        foreach ($rule in 'doMobSpawning false', 'doDaylightCycle false', 'doWeatherCycle false', 'maxEntityCramming 0', 'spawnChunkRadius 20') {
            $answer = Send-Command $rcon "gamerule $rule"
            if ($answer -notmatch 'is now set to') { throw "gamerule ${rule}: $answer" }
        }
        Send-Command $rcon 'forceload add 0 0 79 79' | Out-Null
        Start-Sleep -Seconds 5
        for ($cx = 0; $cx -lt 5; $cx++) {
            for ($cz = 0; $cz -lt 5; $cz++) {
                $x = $cx * 16
                $z = $cz * 16
                $answer = Send-Command $rcon "fill $x 200 $z $($x + 15) 203 $($z + 15) minecraft:barrier outline"
                if ($answer -notmatch 'Successfully filled') { throw "Pen in chunk $cx ${cz}: $answer" }
                $answer = Send-Command $rcon "fill $($x + 4) 200 $($z + 4) $($x + 11) 200 $($z + 11) minecraft:hopper"
                if ($answer -notmatch 'Successfully filled 64') { throw "Hoppers in chunk $cx ${cz}: $answer" }
                for ($i = 0; $i -lt 60; $i++) {
                    $answer = Send-Command $rcon "summon minecraft:cow $($x + 2 + ($i % 12)).5 201 $($z + 2 + 2 * [math]::Floor($i / 12)).5"
                    if ($answer -notmatch 'Summoned') { throw "Cow in chunk $cx ${cz}: $answer" }
                }
            }
        }
        $cows = Send-Command $rcon 'execute if entity @e[type=minecraft:cow,x=0,y=199,z=0,dx=80,dy=6,dz=80]'
        if ($cows -notmatch 'count: 1500$') { throw "The scene should hold 1500 cows: $cows" }
        Write-Host "  cows in the scene: $cows"
    } catch {
        $failure = $_
        throw
    } finally {
        Stop-PerfServerAfter $server $rcon $failure
    }
    Write-Host '  second boot, so the spawn area of radius 20 is generated before Done'
    $server = Start-PerfServer -WithMod $false
    Stop-PerfServer $server
    Copy-World $world $templateDir
}

function Test-StarterRules {
    # The mod runs on its 7 starter rules, each target known to the game.
    param([string]$Status)
    return $Status -match 'config ok' -and $Status -notmatch 'match(es)? nothing' -and $Status -match '\b7 rules'
}

function Assert-ModScene {
    # The starter rules over every scene chunk: 25 hopper incidents open, none closed. With the
    # actions on, the removals close them over time, so only the rules are checked.
    param([string]$Status)
    Write-Host "  $Status"
    if ($Actions) {
        if (-not (Test-StarterRules $Status)) { throw "The mod should run on its starter rules: $Status" }
    } elseif (-not (Test-StarterRules $Status) -or $Status -notmatch '\b25 open, 25 kept incidents') {
        throw "The mod should run on its starter rules with 25 open incidents: $Status"
    }
}

function Assert-Removals {
    # With the actions on, the passes broke hoppers while the tick time was measured.
    $log = [string](Get-Content -Raw -LiteralPath (Join-Path $perfDir 'perf.stdout.log'))
    $broken = [regex]::Matches($log, '#\d+ hoppers: broke minecraft:hopper at ').Count
    if ($broken -eq 0) { throw 'The actions were on, but no pass broke a hopper.' }
    Write-Host "  hoppers broken by the removal passes during this boot: $broken"
}

function Format-Invariant {
    param([string]$Format, [object[]]$Values)
    return [string]::Format([Globalization.CultureInfo]::InvariantCulture, $Format, $Values)
}

function Get-Median {
    param([double[]]$Values)
    $sorted = $Values | Sort-Object
    return $sorted[[math]::Floor($sorted.Count / 2)]
}

function Measure-TickTime {
    param([bool]$WithMod)
    $label = if ($WithMod) { 'with the mod' } else { 'without the mod' }
    Copy-World $templateDir (Join-Path $perfDir 'perfworld')
    $server = Start-PerfServer -WithMod $WithMod
    $rcon = $null
    $failure = $null
    $runMeans = New-Object System.Collections.Generic.List[double]
    try {
        $rcon = Open-Rcon
        Write-Host "Tick time $label`: $WarmupSeconds s of warm-up"
        if ($WithMod) { Assert-ModScene (Send-Command $rcon "$modId status") }
        Start-Sleep -Seconds $WarmupSeconds
        for ($run = 1; $run -le $Runs; $run++) {
            $samples = New-Object System.Collections.Generic.List[double]
            $end = (Get-Date).AddSeconds($RunSeconds)
            while ((Get-Date) -lt $end) {
                Start-Sleep -Seconds $SampleSeconds
                $answer = Send-Command $rcon "$Loader tps"
                if ($answer -notmatch 'Overall: [\d.,]+ TPS \(([\d.,]+) ms/tick\)') { throw "tps answered: $answer" }
                $samples.Add([double]::Parse($Matches[1].Replace(',', '.'), [Globalization.CultureInfo]::InvariantCulture))
            }
            $mean = ($samples | Measure-Object -Average).Average
            Write-Host (Format-Invariant '  run {0}: {1:0.000} ms/tick over {2} samples' $run, $mean, $samples.Count)
            $runMeans.Add($mean)
        }
        if ($WithMod) { Assert-ModScene (Send-Command $rcon "$modId status") }
        if ($WithMod -and $Actions) { Assert-Removals }
    } catch {
        $failure = $_
        throw
    } finally {
        Stop-PerfServerAfter $server $rcon $failure
    }
    return [pscustomobject]@{ Runs = $runMeans.ToArray(); Median = (Get-Median $runMeans.ToArray()) }
}

function Measure-LoadTime {
    $times = @{ $false = New-Object System.Collections.Generic.List[double]; $true = New-Object System.Collections.Generic.List[double] }
    for ($run = 1; $run -le $Runs; $run++) {
        foreach ($withMod in $false, $true) {
            Copy-World $templateDir (Join-Path $perfDir 'perfworld')
            $server = Start-PerfServer -WithMod $withMod
            $rcon = $null
            $failure = $null
            try {
                # Checked after Done, so the measured time does not include it.
                if ($withMod) {
                    $rcon = Open-Rcon
                    $status = Send-Command $rcon "$modId status"
                    if (-not (Test-StarterRules $status)) { throw "The mod should run on its starter rules: $status" }
                }
            } catch {
                $failure = $_
                throw
            } finally {
                Stop-PerfServerAfter $server $rcon $failure
            }
            $label = if ($withMod) { 'with' } else { 'without' }
            Write-Host (Format-Invariant 'Load time run {0} {1} the mod: {2:0.000} s' $run, $label, $server.DoneSeconds)
            $times[$withMod].Add($server.DoneSeconds)
        }
    }
    return [pscustomobject]@{
        Without = [pscustomobject]@{ Runs = $times[$false].ToArray(); Median = (Get-Median $times[$false].ToArray()) }
        With    = [pscustomobject]@{ Runs = $times[$true].ToArray(); Median = (Get-Median $times[$true].ToArray()) }
    }
}

function Get-MachineLine {
    $cpu = $null
    if ($OnWindows) {
        $cpu = (Get-CimInstance Win32_Processor | Select-Object -First 1).Name
    } elseif (Test-Path -LiteralPath '/proc/cpuinfo') {
        $line = Select-String -LiteralPath '/proc/cpuinfo' -Pattern '^model name\s*:\s*(.+)$' | Select-Object -First 1
        if ($line) { $cpu = $line.Matches[0].Groups[1].Value }
    }
    $javaVersion = ((Invoke-NativeCapture $java @('-version')).Output -split "`n")[0]
    return "$cpu, $([Environment]::ProcessorCount) threads, heap $Heap, $javaVersion, $Loader $loaderVersion"
}

$started = Get-Date
Initialize-PerfServer
if (-not (Test-Path -LiteralPath $templateDir)) { New-ReferenceWorld }
$load = Measure-LoadTime
$tickWithout = Measure-TickTime -WithMod $false
$tickWith = Measure-TickTime -WithMod $true

$commit = (& git -C $ProjectRoot rev-parse --short HEAD)
if ($LASTEXITCODE -ne 0) { throw 'git rev-parse failed.' }
$changes = & git -C $ProjectRoot status --porcelain --untracked-files=no
if ($LASTEXITCODE -ne 0) { throw 'git status failed.' }
$dirty = [bool]$changes
$jarHash = (Get-FileHash -LiteralPath $modJar -Algorithm SHA256).Hash.ToLowerInvariant()
$result = [pscustomobject]@{
    date        = (Get-Date -Format 'yyyy-MM-dd')
    commit      = $commit
    dirty       = $dirty
    actions     = [bool]$Actions
    jarSha256   = $jarHash
    machine     = (Get-MachineLine)
    tickWithout = $tickWithout
    tickWith    = $tickWith
    load        = $load
}
$resultFile = Join-Path $perfDir ("results-{0:yyyyMMdd-HHmm}.json" -f $started)
$result | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath $resultFile -Encoding utf8
Write-Host ''
Write-Host "Machine: $($result.machine)"
Write-Host "Commit: $commit$(if ($dirty) { ' with uncommitted changes' }), JAR SHA-256 $jarHash"
Write-Host "Mod config: starter rules, $(if ($Actions) { 'every action on' } else { 'alerts only' })"
Write-Host (Format-Invariant 'Mean tick time: {0:0.000} ms without the mod, {1:0.000} ms with it ({2:+0.0;-0.0} %)' `
    $tickWithout.Median, $tickWith.Median, (100 * ($tickWith.Median / $tickWithout.Median - 1)))
Write-Host (Format-Invariant 'Area load time: {0:0.000} s without the mod, {1:0.000} s with it ({2:+0.0;-0.0} %)' `
    $load.Without.Median, $load.With.Median, (100 * ($load.With.Median / $load.Without.Median - 1)))
Write-Host "Results: $resultFile ($([math]::Round(((Get-Date) - $started).TotalMinutes, 1)) min)"
