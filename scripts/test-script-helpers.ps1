# Tests the helpers of common.ps1 whose behaviour differs between Windows PowerShell 5.1 and
# PowerShell 7, the retry rule of the RCON client and the verdict of a smoke boot. CI runs it
# with both.

. (Join-Path $PSScriptRoot 'common.ps1')
. (Join-Path $PSScriptRoot 'smoke-helpers.ps1')
$failures = 0
function Assert-That {
    param([bool]$Condition, [string]$Name)
    if ($Condition) { Write-Host "ok   $Name" } else { Write-Host "FAIL $Name" -ForegroundColor Red; $script:failures++ }
}

function Get-ErrorMessage {
    param([scriptblock]$Script)
    try { $null = & $Script; return $null } catch { return $_.Exception.Message }
}

# Fake RCON server run in a background runspace. It answers the login and the command with
# 'pong' and counts connections and commands. 'drop-first' closes the first connection before
# the login answer; 'drop-after-command' reads the command and closes without answering.
$fakeRconServer = {
    param($Listener, $Mode, $Stats)
    function Read-Exact($Stream, $Count) {
        $buffer = New-Object byte[] $Count
        $offset = 0
        while ($offset -lt $Count) {
            $read = $Stream.Read($buffer, $offset, $Count - $offset)
            if ($read -le 0) { return $null }
            $offset += $read
        }
        return , $buffer
    }
    function Read-Packet($Stream) {
        $length = Read-Exact $Stream 4
        if ($null -eq $length) { return $null }
        $payload = Read-Exact $Stream ([BitConverter]::ToInt32($length, 0))
        if ($null -eq $payload) { return $null }
        return [BitConverter]::ToInt32($payload, 0)
    }
    function Write-Packet($Stream, $Id, $Body) {
        $bytes = [System.Text.Encoding]::UTF8.GetBytes($Body)
        $packet = New-Object byte[] (14 + $bytes.Length)
        [Array]::Copy([BitConverter]::GetBytes([int](10 + $bytes.Length)), 0, $packet, 0, 4)
        [Array]::Copy([BitConverter]::GetBytes([int]$Id), 0, $packet, 4, 4)
        [Array]::Copy($bytes, 0, $packet, 12, $bytes.Length)
        $Stream.Write($packet, 0, $packet.Length)
    }
    while ($true) {
        try { $client = $Listener.AcceptTcpClient() } catch { return }
        $Stats.Connections++
        try {
            if ($Mode -eq 'drop-first' -and $Stats.Connections -eq 1) { continue }
            $stream = $client.GetStream()
            $loginId = Read-Packet $stream
            if ($null -eq $loginId) { continue }
            Write-Packet $stream $loginId ''
            $commandId = Read-Packet $stream
            if ($null -eq $commandId) { continue }
            $Stats.Commands++
            if ($Mode -eq 'drop-after-command') { continue }
            Write-Packet $stream $commandId 'pong'
        } finally { $client.Close() }
    }
}

function Test-FakeRcon {
    # Runs Invoke-Rcon against the fake server and returns its answer or error and the counters.
    param([string]$Mode, [int]$Retries)
    $listener = New-Object System.Net.Sockets.TcpListener -ArgumentList ([System.Net.IPAddress]::Loopback), 0
    $listener.Start()
    $stats = [hashtable]::Synchronized(@{ Connections = 0; Commands = 0 })
    $shell = [powershell]::Create()
    [void]$shell.AddScript($fakeRconServer).AddArgument($listener).AddArgument($Mode).AddArgument($stats)
    $handle = $shell.BeginInvoke()
    try {
        $port = $listener.LocalEndpoint.Port
        $script:answer = $null
        $errorMessage = Get-ErrorMessage { $script:answer = Invoke-Rcon -Port $port -Password 'p' -Command 'ping' -Retries $Retries }
        return @{ Answer = $script:answer; Error = $errorMessage; Connections = $stats.Connections; Commands = $stats.Commands }
    } finally {
        $listener.Stop()
        [void]$shell.EndInvoke($handle)
        $shell.Dispose()
    }
}

$dir = Join-Path ([IO.Path]::GetTempPath()) ([IO.Path]::GetRandomFileName())
New-Item -ItemType Directory -Path $dir | Out-Null
try {
    # Same layout as the results.json that prod-smoke-all.ps1 writes.
    $one = Join-Path $dir 'one.json'
    Set-Content -LiteralPath $one -Encoding utf8 -Value '[{"Band":"b1","Loader":"forge","Status":"PASS","Detail":"d","SmokeKey":"k1"}]'
    $passed = Read-PassedSmokeKeys $one
    Assert-That (($passed.Count -eq 1) -and ($passed['b1/forge'] -eq 'k1')) 'results.json with one entry'

    $three = Join-Path $dir 'three.json'
    Set-Content -LiteralPath $three -Encoding utf8 -Value ('[{"Band":"b1","Loader":"forge","Status":"PASS","Detail":"d","SmokeKey":"k1"},' +
        '{"Band":"b2","Loader":"neoforge","Status":"FAIL","Detail":"d","SmokeKey":null},' +
        '{"Band":"b3","Loader":"neoforge","Status":"PASS","Detail":"d","SmokeKey":"k3"}]')
    $passed = Read-PassedSmokeKeys $three
    Assert-That (($passed.Count -eq 2) -and ($passed['b1/forge'] -eq 'k1') -and ($passed['b3/neoforge'] -eq 'k3')) 'results.json with several entries keeps the PASS ones'

    if ($OnWindows) { $capture = Invoke-NativeCapture -FilePath 'cmd.exe' -Arguments @('/c', 'echo out& echo err 1>&2& exit /b 3') }
    else { $capture = Invoke-NativeCapture -FilePath 'sh' -Arguments @('-c', 'echo out; echo err >&2; exit 3') }
    Assert-That ($capture.Code -eq 3) 'Invoke-NativeCapture returns the exit code'
    Assert-That (($capture.Output -match 'out') -and ($capture.Output -match 'err')) 'Invoke-NativeCapture keeps stdout and stderr'
    # CI shells end with 'exit $LASTEXITCODE': the 3 above must not become the script's result.
    $global:LASTEXITCODE = 0

    $firstBand = @((Get-VersionMatrix).bands)[0].id
    Assert-That ($null -eq (Get-ErrorMessage { Assert-BandSelection })) 'Assert-BandSelection accepts no filter'
    Assert-That ((Get-ErrorMessage { Assert-BandSelection -OnlyBands @('nope') }) -like 'Unknown band*') 'Assert-BandSelection refuses an unknown band'
    Assert-That ((Get-ErrorMessage { Assert-BandSelection -OnlyBands @($firstBand) -OnlyLoaders @('no-such-loader') }) -like 'No band and loader match*') 'Assert-BandSelection refuses a filter that selects nothing'

    $closed = New-Object System.Net.Sockets.TcpListener -ArgumentList ([System.Net.IPAddress]::Loopback), 0
    $closed.Start()
    $closedPort = $closed.LocalEndpoint.Port
    $closed.Stop()
    Assert-That ((Get-ErrorMessage { Invoke-Rcon -Port $closedPort -Password 'p' -Command 'ping' -Retries 1 }) -like '*no login after 2 attempt(s)*') 'Invoke-Rcon gives up on a closed port after its retries'

    $result = Test-FakeRcon -Mode 'drop-first' -Retries 3
    Assert-That (($result.Answer -eq 'pong') -and ($result.Connections -eq 2) -and ($result.Commands -eq 1)) 'Invoke-Rcon retries a login the server dropped'

    $result = Test-FakeRcon -Mode 'drop-after-command' -Retries 3
    Assert-That (($result.Error -like "RCON 'ping'*failed*") -and ($result.Connections -eq 1) -and ($result.Commands -eq 1)) 'Invoke-Rcon never sends a command twice'

    # Lines of a real smoke boot (NeoForge 1.21.1, 2026-12-08): the mod's loaded line, the
    # offline mode warnings, the join and the RCON stop up to the save. Each case breaks one part.
    $bootLog = Get-Content -LiteralPath (Join-Path $PSScriptRoot 'fixtures/neoforge-1.21.1-boot.log') -Raw
    $loaded = '[chunkquota] loaded on neoforge, band 1.21-1.21.4'
    # The timestamp of the fixture's first line, for the warning lines the cases add.
    $stamp = (($bootLog -split ' ')[0..1]) -join ' '
    function Get-LikeLiteral([string]$Text) { [System.Management.Automation.WildcardPattern]::Escape($Text) }
    function Get-Verdict {
        param([hashtable]$Change = @{})
        $verdictArgs = @{
            Log = $bootLog; ModId = 'chunkquota'; ExpectedLine = $loaded; Started = $true; StopSent = $true
            Killed = $false; ExitCode = 0; LastRconError = $null; TimeoutMinutes = 10
            StdoutPath = (Join-Path $dir 'stdout.log'); StderrPath = (Join-Path $dir 'stderr.log')
        }
        foreach ($key in $Change.Keys) { $verdictArgs[$key] = $Change[$key] }
        return Get-SmokeVerdict @verdictArgs
    }
    function Test-OneProblem {
        param([hashtable]$Change, [string]$Like, [string]$Name)
        $problems = @((Get-Verdict $Change).Problems)
        Assert-That (($problems.Count -eq 1) -and ($problems[0] -like $Like)) $Name
        if ($problems.Count -ne 1) { Write-Host "     problems: $($problems -join ' | ')" }
    }

    $verdict = Get-Verdict
    Assert-That ((@($verdict.Problems).Count -eq 0) -and ($verdict.LoadedLine.EndsWith($loaded))) 'Get-SmokeVerdict passes a clean boot and finds the loaded line'
    Test-OneProblem @{ Log = $bootLog.Replace($loaded, '[chunkquota] starting') } "*no '$(Get-LikeLiteral $loaded)' line*" 'Get-SmokeVerdict fails a boot without the loaded line'
    Test-OneProblem @{ StopSent = $false; LastRconError = 'Connection refused' } '*could not be stopped over RCON: Connection refused' 'Get-SmokeVerdict fails a server RCON could not stop'
    Test-OneProblem @{ Killed = $true; ExitCode = 137 } '*did not exit within 60 s*' 'Get-SmokeVerdict fails a server killed after the stop command'
    Test-OneProblem @{ ExitCode = 1 } '*exited with code 1 after the stop command*' 'Get-SmokeVerdict fails a non-zero exit code'
    Test-OneProblem @{ Log = $bootLog.Replace('All dimensions are saved', 'Saving chunks') } '*did not finish saving*' 'Get-SmokeVerdict fails a boot that did not save the world'
    $modWarnings = @(
        "[modloading-worker-0/WARN] [chunkquota/]: config file is invalid",
        "[main/ERROR] [net.neoforged.fml.loading.moddiscovery.ModFileParser/]: mod:chunkquota has no pack.mcmeta",
        "[main/WARN] [mixin/]: Error loading class from chunkquota.mixins.json"
    )
    foreach ($warning in $modWarnings) {
        Test-OneProblem @{ Log = "$bootLog$stamp $warning" } "*about the mod: *$(Get-LikeLiteral $warning)" "Get-SmokeVerdict fails on '$warning'"
    }
    $configError = "[Server thread/ERROR] [chunkquota/]: [chunkquota] config error, defaults in use (notify only): rules must be a list of rules"
    $expected = Get-Verdict @{ Log = "$bootLog$stamp $configError"; ExpectedModError = 'config error, defaults in use' }
    Assert-That (@($expected.Problems).Count -eq 0) 'Get-SmokeVerdict passes the mod error the boot expects'
    Test-OneProblem @{ Log = "$bootLog$stamp $configError$([Environment]::NewLine)$stamp $($modWarnings[0])"; ExpectedModError = 'config error, defaults in use' } `
        "*about the mod: *$(Get-LikeLiteral $modWarnings[0])" 'Get-SmokeVerdict fails another mod warning when one error is expected'
    Test-OneProblem @{ ExpectedModError = 'config error, defaults in use' } "*did not log the expected error 'config error, defaults in use'*" `
        'Get-SmokeVerdict fails a boot that did not log the error it expects'

    Set-Content -LiteralPath (Join-Path $dir 'stdout.log') -Encoding utf8 -Value 'Exception in thread "main" java.lang.ExceptionInInitializerError'
    Set-Content -LiteralPath (Join-Path $dir 'stderr.log') -Encoding utf8 -Value 'Caused by: java.lang.NullPointerException'
    $problems = @((Get-Verdict @{ Log = ''; Started = $false; StopSent = $false; ExitCode = 1 }).Problems)
    Assert-That (($problems.Count -eq 2) -and ($problems[0] -like "*never reached*exited with code 1.") -and
        ($problems[1] -like '*ExceptionInInitializerError*NullPointerException*')) 'Get-SmokeVerdict fails a server that never started and shows its output'
    $problems = @((Get-Verdict @{ Log = ''; Started = $false; StopSent = $false; Killed = $true; ExitCode = $null }).Problems)
    Assert-That ($problems[0] -like '*still starting after 10 min.') 'Get-SmokeVerdict fails a server still starting at the deadline'
} finally {
    Remove-Item -LiteralPath $dir -Recurse -Force
}
if ($failures -gt 0) { throw "$failures script helper test(s) failed." }
Write-Host 'Script helpers behave as expected.' -ForegroundColor Green
