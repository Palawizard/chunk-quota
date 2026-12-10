# Marker scenarios of the production-JAR smoke test (CMD-04), dot-sourced by smoke-scenarios.ps1 with
# the same variables; Invoke-SmokeQuota runs them after the removal scenarios of smoke-removals.ps1.
# StaffBot alone gets a box around each of the top 3 hoppers and at 3 cows, each with its data, plus
# a label; they go after their lifetime of 3 s, then, with a lifetime of 60 s, when a new show
# replaces them and on show off. Last,
# StaffBot sends PlainBot to an incident with execute as: the command node is checked on StaffBot.
# Works on Windows PowerShell 5.1 and on PowerShell 7.

function Get-SmokeMarkerRules {
    param([int]$Lifetime)
    return @"
{
  "alerts": {"cooldownSeconds": 0, "maxLinesPerMinute": 1000},
  "markers": {"lifetimeSeconds": $Lifetime, "maxPerShow": 3},
  "rules": [
    {"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 2},
    {"name": "cows", "kind": "entities", "targets": ["minecraft:cow"], "limit": 2}
  ]
}
"@
}

function Get-SmokeMarkers {
    # The entities of one type a client got after $Offset of its log: id and position of each.
    param([string]$Name, [int]$Offset, [int]$Type)
    $text = (Get-JoinBotLog $serverDir $Name).Substring($Offset)
    return @([regex]::Matches($text, "(?m)entity add (\d+) type $Type at (\S+ \S+ \S+)\r?$") | ForEach-Object {
        [pscustomobject]@{ Id = $_.Groups[1].Value; At = $_.Groups[2].Value }
    })
}

function Wait-SmokeMarkers {
    # Waits for the answer of show, then returns the markers: boxes first, the label last.
    param([string]$Answer, [int]$Offset, [int]$Box, [int]$Label, [int]$Boxes)
    # The same answer may be earlier in the log: only the part after the offset counts.
    $deadline = (Get-Date).AddSeconds(30)
    while ((Get-JoinBotLog $serverDir 'StaffBot').Substring($Offset) -notmatch [regex]::Escape("chat: [Chunk Quota] $Answer")) {
        if ((Get-Date) -gt $deadline) { throw "StaffBot got no '$Answer' after 30 s." }
        Start-Sleep -Milliseconds 250
    }
    $gotBoxes = Get-SmokeMarkers -Name 'StaffBot' -Offset $Offset -Type $Box
    $gotLabels = Get-SmokeMarkers -Name 'StaffBot' -Offset $Offset -Type $Label
    if ($gotBoxes.Count -ne $Boxes -or $gotLabels.Count -ne 1) {
        throw "StaffBot got $($gotBoxes.Count) box(es) and $($gotLabels.Count) label(s) for '$Answer', expected $Boxes and 1."
    }
    $text = (Get-JoinBotLog $serverDir 'StaffBot').Substring($Offset)
    foreach ($marker in @($gotBoxes) + @($gotLabels)) {
        if ($text -notmatch "(?m)entity data $($marker.Id)\r?$") { throw "StaffBot got no data for marker $($marker.Id)." }
    }
    return @($gotBoxes) + @($gotLabels)
}

function Wait-SmokeMarkersRemoved {
    # Waits for the removal of the markers in StaffBot's log after $Offset.
    param([object[]]$Markers, [int]$Offset, [int]$Seconds = 10)
    $ids = ($Markers | ForEach-Object { $_.Id }) -join ' '
    $deadline = (Get-Date).AddSeconds($Seconds)
    while ((Get-JoinBotLog $serverDir 'StaffBot').Substring($Offset) -notmatch "(?m)entity remove $ids\r?$") {
        if ((Get-Date) -gt $deadline) { throw "StaffBot got no removal of markers $ids after $Seconds s." }
        Start-Sleep -Milliseconds 250
    }
}

function Invoke-SmokeMarkers {
    # Chunk 275 240: 5 hoppers over a limit of 2 at rising heights, and 5 cows over 2.
    $x = 4400
    $z = 3840
    Write-SmokeConfig (Get-SmokeMarkerRules -Lifetime 3)
    Invoke-SmokeRcon -Command 'chunkquota reload' -Pattern '^\[Chunk Quota\] Config reloaded: 2 rules' | Out-Null
    Invoke-SmokeRcon -Command "forceload add $x $z" -Pattern '^Marked chunk' | Out-Null
    Wait-SmokeLoaded @("$x 200 $z")
    $offset = Get-SmokeLogOffset
    Invoke-SmokeRcon -Command "fill $x 199 $z $($x + 15) 199 $($z + 15) minecraft:stone" -Pattern 'Successfully filled|No blocks were filled' | Out-Null
    for ($i = 0; $i -lt 5; $i++) {
        Invoke-SmokeRcon -Command "setblock $($x + 2 + $i) $(200 + $i) $($z + 4) minecraft:hopper" -Pattern 'Changed the block' | Out-Null
    }
    $cowSpots = @()
    for ($i = 0; $i -lt 5; $i++) {
        $cx = $x + 2 + 2 * $i
        Invoke-SmokeRcon -Command "summon minecraft:cow $cx.5 200 $($z + 10).5 {NoAI:1b}" -Pattern 'Summoned' | Out-Null
        $cowSpots += "$cx.5 200.0 $($z + 10).5"
    }
    $hoppers = [int](Wait-SmokeLog -Offset $offset -Pattern '\[Chunk Quota\] #(\d+) hoppers 3/2 at minecraft:overworld \d+ \d+ \d+, chunk 275 240').Groups[1].Value
    $cows = [int](Wait-SmokeLog -Offset $offset -Pattern '\[Chunk Quota\] #(\d+) cows 3/2 at minecraft:overworld \d+ \d+ \d+, chunk 275 240').Groups[1].Value
    Wait-SmokeCount -X $x -Z $z -Rule 'cows' -Count 5
    $box = Get-SmokeProtocolId -Kind entity -Id 'minecraft:block_display'
    $label = Get-SmokeProtocolId -Kind entity -Id 'minecraft:text_display'

    # Blocks: the three top hoppers, a box around each, then the label; all gone after 3 s.
    $botOffset = (Get-JoinBotLog $serverDir 'StaffBot').Length
    $plainOffset = (Get-JoinBotLog $serverDir 'PlainBot').Length
    Send-SmokeBotRun -Name 'StaffBot' -Command "chunkquota show $hoppers"
    $first = Wait-SmokeMarkers -Answer "Showing 3 of 5 hoppers of incident #$hoppers for 3 s [Hide]" -Offset $botOffset -Box $box -Label $label -Boxes 3
    $expected = @(4, 3, 2) | ForEach-Object { "$($x + 2 + $_).5 $(200 + $_).0 $($z + 4).5" }
    $got = @($first | Select-Object -First 3 | ForEach-Object { $_.At })
    if (($got -join ', ') -ne ($expected -join ', ')) { throw "The hopper boxes are at $($got -join ', '), expected the top three at $($expected -join ', ')." }
    $shown = Get-Date
    Wait-SmokeMarkersRemoved -Markers $first -Offset $botOffset
    $kept = ((Get-Date) - $shown).TotalSeconds
    if ($kept -lt 2) { throw "The hopper markers went after $([math]::Round($kept, 1)) s, expected their lifetime of 3 s." }
    $plainText = (Get-JoinBotLog $serverDir 'PlainBot').Substring($plainOffset)
    foreach ($marker in $first) {
        if ($plainText -match "entity add $($marker.Id) ") { throw "PlainBot got marker $($marker.Id), sent to StaffBot only." }
    }

    # Entities: a box at three of the cows; a new show replaces them, and show off removes it. The
    # lifetime of 60 s keeps their expiry out of these checks.
    Write-SmokeConfig (Get-SmokeMarkerRules -Lifetime 60)
    Invoke-SmokeRcon -Command 'chunkquota reload' -Pattern '^\[Chunk Quota\] Config reloaded: 2 rules' | Out-Null
    $botOffset = (Get-JoinBotLog $serverDir 'StaffBot').Length
    Send-SmokeBotRun -Name 'StaffBot' -Command "chunkquota show $cows"
    $cowMarkers = Wait-SmokeMarkers -Answer "Showing 3 of 5 cows of incident #$cows for 60 s [Hide]" -Offset $botOffset -Box $box -Label $label -Boxes 3
    foreach ($marker in $cowMarkers | Select-Object -First 3) {
        if ($cowSpots -notcontains $marker.At) { throw "A cow box is at $($marker.At), not at a cow ($($cowSpots -join ', '))." }
    }
    $botOffset = (Get-JoinBotLog $serverDir 'StaffBot').Length
    Send-SmokeBotRun -Name 'StaffBot' -Command "chunkquota show $hoppers"
    $second = Wait-SmokeMarkers -Answer "Showing 3 of 5 hoppers of incident #$hoppers for 60 s [Hide]" -Offset $botOffset -Box $box -Label $label -Boxes 3
    Wait-SmokeMarkersRemoved -Markers $cowMarkers -Offset $botOffset -Seconds 2
    $botOffset = (Get-JoinBotLog $serverDir 'StaffBot').Length
    Send-SmokeBotRun -Name 'StaffBot' -Command 'chunkquota show off'
    Wait-JoinBotLog -Name 'StaffBot' -Pattern ([regex]::Escape('chat: [Chunk Quota] Markers removed'))
    Wait-SmokeMarkersRemoved -Markers $second -Offset $botOffset -Seconds 2
    Send-SmokeBotRun -Name 'StaffBot' -Command 'chunkquota show off'
    Wait-JoinBotLog -Name 'StaffBot' -Pattern ([regex]::Escape('chat: [Chunk Quota] No markers to remove'))

    if ((Get-ServerLogText $serverDir).Substring($offset) -match 'Display entity') { throw "The server log has a display error: $($matches[0])" }

    # Brigadier checks a node's requirement on the source that typed the command: StaffBot may send
    # PlainBot, who has no command node, to the incident; PlainBot is the one teleported.
    Send-SmokeBotRun -Name 'StaffBot' -Command "execute as PlainBot run chunkquota tp $hoppers"
    Wait-JoinBotLog -Name 'PlainBot' -Pattern ('at 44\d\d\.5 \d+\.0 384\d\.5')
    $position = Invoke-SmokeRcon -Command 'data get entity PlainBot Pos' -Pattern 'entity data'
    $coordinates = [regex]::Match($position, '\[(-?[\d.]+)d, (-?[\d.]+)d, (-?[\d.]+)d\]')
    $px = [int][Math]::Floor([double]::Parse($coordinates.Groups[1].Value, [Globalization.CultureInfo]::InvariantCulture))
    $pz = [int][Math]::Floor([double]::Parse($coordinates.Groups[3].Value, [Globalization.CultureInfo]::InvariantCulture))
    if ($px -lt $x -or $px -gt $x + 15 -or $pz -lt $z -or $pz -gt $z + 15) { throw "PlainBot was not sent to incident #$hoppers in chunk 275 240: $position" }
    Invoke-SmokeRcon -Command "kill @e[type=minecraft:cow,x=$x,y=190,z=$z,dx=16,dy=30,dz=16]" -Pattern 'Killed' | Out-Null
    Invoke-SmokeRcon -Command "forceload remove $x $z" -Pattern '^Unmarked chunk' | Out-Null
    Write-Host '  show sent StaffBot alone boxes around the top hoppers and at the cows with a label, removed after their lifetime, by a new show and by show off'
    Write-Host '  StaffBot sent PlainBot to an incident with execute as, the command node checked on StaffBot'
}
