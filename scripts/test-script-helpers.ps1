# Tests the helpers of common.ps1 whose behaviour differs between Windows PowerShell 5.1 and
# PowerShell 7, and the retry rule of the RCON client. CI runs it with both.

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
} finally {
    Remove-Item -LiteralPath $dir -Recurse -Force
}
if ($failures -gt 0) { throw "$failures script helper test(s) failed." }
Write-Host 'Script helpers behave as expected.' -ForegroundColor Green
