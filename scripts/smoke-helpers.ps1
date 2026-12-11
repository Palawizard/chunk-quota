# Helpers dot-sourced by prod-smoke.ps1 after common.ps1: the protocol of each Minecraft version
# the smoke test joins, server log waits, the verdict of a server boot, a small RCON client and
# the headless join client from testmod/join-bot. Works on Windows PowerShell 5.1 and on
# PowerShell 7.

$minecraftVersions = @{
    '1.20.1' = @{ Java = 17; Protocol = 763 }
    '1.21.1' = @{ Java = 21; Protocol = 767 }
}

function Get-MinecraftVersionSettings {
    param([string]$Minecraft)
    if (-not $minecraftVersions.ContainsKey($Minecraft)) {
        throw "No smoke settings for Minecraft $Minecraft. Known versions: $($minecraftVersions.Keys -join ', ')."
    }
    return $minecraftVersions[$Minecraft]
}

function Read-GrowingText {
    # A log another process writes, as one string: Get-Content -Raw can give two strings while the
    # file grows, and callers cut the text at an earlier length.
    param([string]$Path)
    if (-not (Test-Path -LiteralPath $Path)) { return '' }
    $stream = [System.IO.File]::Open($Path, 'Open', 'Read', 'ReadWrite')
    try {
        $reader = New-Object System.IO.StreamReader($stream)
        return $reader.ReadToEnd()
    } finally {
        $stream.Dispose()
    }
}

function Get-ServerLogText {
    param([string]$ServerDir)
    return Read-GrowingText (Join-Path $ServerDir 'logs/latest.log')
}

function Wait-ServerLog {
    param([string]$ServerDir, [System.Diagnostics.Process]$Process, [string]$Pattern, [int]$Seconds, [int]$Offset = 0)
    $deadline = (Get-Date).AddSeconds($Seconds)
    while ((Get-Date) -lt $deadline) {
        $text = Get-ServerLogText $ServerDir
        if ($text.Length -gt $Offset -and $text.Substring($Offset) -match $Pattern) { return }
        if ($Process.HasExited) { throw "The server stopped while waiting for '$Pattern'." }
        Start-Sleep -Milliseconds 500
    }
    throw "The server log has no '$Pattern' after $Seconds s."
}

function Get-SmokeVerdict {
    # End-of-boot checks of the smoke test. Returns the problems found (none when the boot
    # passed) and the mod's loaded line. $ExitCode is null when the process is still running.
    param(
        [string]$Log,
        [string]$ModId,
        [string]$ExpectedLine,
        [bool]$Started,
        [bool]$StopSent,
        [bool]$Killed,
        [Nullable[int]]$ExitCode,
        [string]$LastRconError,
        [int]$TimeoutMinutes,
        [string]$StdoutPath,
        [string]$StderrPath,
        # A pattern for the mod's error lines this boot expects (a scenario that checks an error):
        # at least one must be logged, and those are not counted as problems. Null for none.
        [string]$ExpectedModError
    )
    $nl = [Environment]::NewLine
    $problems = New-Object System.Collections.Generic.List[string]
    $loadedLine = $null
    if (-not $Started) {
        $state = "it exited with code $ExitCode"
        if ($Killed) { $state = "it was still starting after $TimeoutMinutes min" }
        $problems.Add("never reached 'Done! For help': $state.")
        $stdoutTail = (Get-Content -LiteralPath $StdoutPath -Tail 40 -ErrorAction SilentlyContinue) -join $nl
        $stderrTail = (Get-Content -LiteralPath $StderrPath -Tail 20 -ErrorAction SilentlyContinue) -join $nl
        $problems.Add("end of the server output:$nl$stdoutTail$nl$stderrTail")
    } else {
        $lines = $Log -split "`r?`n"
        $loadedLine = $lines | Where-Object { $_.Contains($ExpectedLine) } | Select-Object -First 1
        if (-not $loadedLine) { $problems.Add("the log has no '$ExpectedLine' line.") }
        if (-not $StopSent) {
            $problems.Add("it could not be stopped over RCON: $LastRconError")
        } elseif ($Killed) {
            $problems.Add('it did not exit within 60 s of the stop command and was killed.')
        } elseif ($ExitCode -ne 0) {
            $problems.Add("it exited with code $ExitCode after the stop command.")
        }
        if ($Log -notmatch 'All dimensions are saved') { $problems.Add('it did not finish saving the world on shutdown.') }
        # The mod's own logger, the loader warning about the mod's resources (pack.mcmeta), and
        # Mixin messages about the mod's mixin config or refmap.
        $modPattern = "/(WARN|ERROR)\].*(\[$ModId/|mod:$ModId|$ModId\.(mixins|refmap)\.json)"
        $modProblem = @($lines | Where-Object {
                $_ -match $modPattern -and -not ($ExpectedModError -and $_ -match $ExpectedModError)
            }) | Select-Object -First 1
        if ($modProblem) { $problems.Add("it logged a warning or an error about the mod: $($modProblem.Trim())") }
        if ($ExpectedModError -and -not @($lines | Where-Object { $_ -match $modPattern -and $_ -match $ExpectedModError })) {
            $problems.Add("the mod did not log the expected error '$ExpectedModError'.")
        }
    }
    return @{ Problems = $problems.ToArray(); LoadedLine = $loadedLine }
}

function Stop-ProcessTree {
    param([System.Diagnostics.Process]$Process)
    if ($Process.HasExited) { return }
    try { $Process.Kill() } catch { Write-Host "  could not kill process $($Process.Id): $($_.Exception.Message)" }
    if (-not $Process.WaitForExit(30000)) { throw "Process $($Process.Id) is still running after being killed." }
}

function Read-RconBytes {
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

function Send-RconRequest {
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

function Read-RconReply {
    param([System.IO.Stream]$Stream)
    $lengthBytes = Read-RconBytes -Stream $Stream -Count 4
    $payload = Read-RconBytes -Stream $Stream -Count ([BitConverter]::ToInt32($lengthBytes, 0))
    return @{
        Id   = [BitConverter]::ToInt32($payload, 0)
        Body = [System.Text.Encoding]::UTF8.GetString($payload, 8, $payload.Length - 10)
    }
}

function Invoke-Rcon {
    # Sends one command and returns the server's answer. The listener opens a little after the
    # "Done" line, so the connection and the login are retried; the command is sent only once.
    param([int]$Port, [string]$Password, [string]$Command, [int]$Retries = 0)
    $attempt = 0
    while ($true) {
        $client = New-Object System.Net.Sockets.TcpClient
        try {
            $client.Connect('127.0.0.1', $Port)
            $stream = $client.GetStream()
            $stream.ReadTimeout = 15000
            Send-RconRequest -Stream $stream -RequestId 1 -Type 3 -Body $Password
            $loginId = (Read-RconReply -Stream $stream).Id
            break
        } catch {
            $client.Dispose()
            $attempt++
            if ($attempt -gt $Retries) {
                throw "RCON on port ${Port}: no login after $attempt attempt(s): $($_.Exception.Message)"
            }
            if ($attempt -eq 1) { Write-Host "  rcon: waiting for the listener on port $Port" }
            Start-Sleep -Seconds 1
        }
    }
    try {
        if ($loginId -ne 1) { throw 'wrong password.' }
        Send-RconRequest -Stream $stream -RequestId 2 -Type 2 -Body $Command
        $answer = (Read-RconReply -Stream $stream).Body.Trim()
        Write-Host "  rcon> $Command -> $answer"
        return $answer
    } catch {
        throw "RCON '$Command' on port ${Port} failed: $($_.Exception.Message)"
    } finally {
        $client.Dispose()
    }
}

function Install-JoinBotClasses {
    param([string]$JavaExe, [string]$Destination)
    if (Test-Path -LiteralPath $Destination) { Remove-Item -LiteralPath $Destination -Recurse -Force }
    $javacName = 'javac'
    if ($OnWindows) { $javacName = 'javac.exe' }
    $javac = Join-Path (Split-Path -Parent $JavaExe) $javacName
    $sources = @(Get-ChildItem -LiteralPath (Join-Path $ProjectRoot 'testmod/join-bot') -Filter '*.java' -File | ForEach-Object { $_.FullName })
    & $javac -d $Destination $sources
    if ($LASTEXITCODE -ne 0) { throw "javac failed on the join bot (exit code $LASTEXITCODE)." }
}

function Start-JoinBotProcess {
    param([string]$JavaExe, [string]$ClassDir, [string]$WorkDir, [int]$Port, [int]$Protocol, [string]$Name,
        [int]$StaySeconds, [int]$ViewDistance)
    $botArgs = @('-cp', $ClassDir, 'JoinBot', '--port', "$Port", '--protocol', "$Protocol", '--name', $Name,
        '--stay-seconds', "$StaySeconds", '--timeout-seconds', '120', '--view-distance', "$ViewDistance")
    $startArgs = @{
        FilePath               = $JavaExe
        ArgumentList           = $botArgs
        WorkingDirectory       = $WorkDir
        RedirectStandardOutput = (Join-Path $WorkDir "bot-$Name.log")
        RedirectStandardError  = (Join-Path $WorkDir "bot-$Name.err.log")
        PassThru               = $true
    }
    if ($OnWindows) { $startArgs.WindowStyle = 'Hidden' }
    $process = Start-Process @startArgs
    # Windows PowerShell 5.1 only keeps the exit code of a process whose handle was read.
    if ($PSVersionTable.PSEdition -eq 'Desktop') { $null = $process.Handle }
    return $process
}

function Assert-JoinBotLeft {
    # The client leaves by itself, when asked to or after its stay. A kick is not used to end the
    # join: when the server closes a connection with unread client packets, Windows can drop the
    # disconnect packet before the client reads it.
    param([System.Diagnostics.Process]$Process, [string]$WorkDir, [string]$Name, [int]$Seconds)
    if (-not $Process.WaitForExit($Seconds * 1000)) { throw "The join bot $Name did not leave within $Seconds s." }
    # The overload without a timeout also waits for the redirected output to be written.
    $Process.WaitForExit()
    $text = Get-JoinBotLog $WorkDir $Name
    if ($text -notmatch 'joined the world' -or $text -notmatch 'left after staying') {
        $errPath = Join-Path $WorkDir "bot-$Name.err.log"
        $errors = (Get-Content -LiteralPath $errPath -Tail 20 -ErrorAction SilentlyContinue) -join [Environment]::NewLine
        throw "The join bot $Name did not join and leave normally (exit code $($Process.ExitCode)): $text$([Environment]::NewLine)$errors"
    }
}

function Get-JoinBotLog {
    param([string]$WorkDir, [string]$Name)
    $path = Join-Path $WorkDir "bot-$Name.log"
    return Read-GrowingText $path
}
