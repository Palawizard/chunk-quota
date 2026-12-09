# Action scenarios of the production-JAR smoke test, dot-sourced by smoke-scenarios.ps1 with the
# same variables; Invoke-SmokeQuota runs them last, with its two join clients. In a fresh chunk,
# with the refusals of new mobs and of player placements on:
#   - PlainBot (no op) places a hopper over the limit: refused, the block stays air on the server
#     and on the client, the client gets its inventory again and an action bar message, keeps the
#     hopper, and the server log has the refusal line; StaffBot gets no chat line for it;
#   - PlainBot places a door, two blocks for a limit of one: refused, both halves stay air;
#   - StaffBot (op level 2, so chunkquota.bypass) places a hopper over the limit: placed;
#   - cows summoned by command over the limit are let through; PlainBot's cow egg is refused and
#     given back, and so is a dispenser's, the second refusal folded into a later line.
# Works on Windows PowerShell 5.1 and on PowerShell 7.

$denyRules = @'
{
  "alerts": {"cooldownSeconds": 0, "maxLinesPerMinute": 1000},
  "incidents": {"closeAfterSeconds": 1},
  "recount": {"seconds": 2},
  "actions": {"denyEntities": {"enabled": true}, "denyBlocks": {"enabled": true}},
  "rules": [
    {"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 2},
    {"name": "doors", "kind": "blocks", "targets": ["minecraft:oak_door"], "limit": 1},
    {"name": "cows", "kind": "entities", "targets": ["minecraft:cow"], "limit": 2}
  ]
}
'@

function Move-SmokeBot {
    # Teleports a client and waits until the server accepts its item uses again; the position as the
    # client logs it, one decimal each.
    param([string]$Name, [string]$Position)
    Invoke-SmokeRcon -Command "tp $Name $Position" -Pattern 'Teleported' | Out-Null
    $parts = $Position -split ' '
    Wait-JoinBotLog -Name $Name -Pattern ("at {0} {1} {2}" -f ($parts | ForEach-Object { [regex]::Escape("$_") }))
    Wait-JoinBotSettled -Name $Name
}

function Send-SmokeBotUse {
    param([string]$Name, [int]$X, [int]$Y, [int]$Z)
    Invoke-SmokeRcon -Command "tellraw $Name `"joinbot:use-item-on $X $Y $Z`"" -Pattern '^$' | Out-Null
}

function Assert-SmokeBlock {
    param([int]$X, [int]$Y, [int]$Z, [string]$Block)
    $answer = Invoke-SmokeRcon -Command "execute if block $X $Y $Z $Block" -Pattern '^Test (passed|failed)'
    if ($answer -notmatch '^Test passed') { throw "The block at $X $Y $Z is not $Block." }
}

function Assert-SmokeHolds {
    # clear with a count of 0 only counts the items.
    param([string]$Name, [string]$Item, [int]$Count)
    $answer = Invoke-SmokeRcon -Command "clear $Name $Item 0"
    if ($answer -notmatch "Found $Count matching item") { throw "$Name does not hold $Count $Item`: $answer" }
}

function Invoke-SmokeDenials {
    # Chunk 262 250, loaded by the two clients standing in it.
    $x0 = 4192
    $z0 = 4000
    $chunk = 'minecraft:overworld, chunk 262 250'
    Move-SmokeBot -Name 'PlainBot' -Position '4200.5 200.0 4008.5'
    Move-SmokeBot -Name 'StaffBot' -Position '4196.5 200.0 4004.5'
    Wait-SmokeLoaded @("$x0 199 $z0", "$($x0 + 15) 199 $($z0 + 15)")
    Invoke-SmokeRcon -Command "fill $x0 199 $z0 $($x0 + 15) 199 $($z0 + 15) minecraft:stone" -Pattern 'Successfully filled|No blocks were filled' | Out-Null
    Invoke-SmokeRcon -Command "fill $x0 200 $z0 $($x0 + 15) 210 $($z0 + 15) minecraft:air" -Pattern 'Successfully filled|No blocks were filled' | Out-Null
    Invoke-SmokeRcon -Command "kill @e[type=!minecraft:player,x=$x0,y=190,z=$z0,dx=16,dy=40,dz=16]" | Out-Null
    Start-Sleep -Seconds 2
    Write-SmokeConfig $denyRules
    Invoke-SmokeRcon -Command 'chunkquota reload' -Pattern '^\[Chunk Quota\] Config reloaded: 3 rules' | Out-Null

    $offset = Get-SmokeLogOffset
    $plainOffset = (Get-JoinBotLog $serverDir 'PlainBot').Length
    Invoke-SmokeRcon -Command "setblock $($x0 + 1) 200 $($z0 + 1) minecraft:hopper" -Pattern 'Changed the block' | Out-Null
    Invoke-SmokeRcon -Command "setblock $($x0 + 2) 200 $($z0 + 1) minecraft:hopper" -Pattern 'Changed the block' | Out-Null
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'hoppers' -Count 2
    Invoke-SmokeRcon -Command 'item replace entity PlainBot weapon.mainhand with minecraft:hopper' -Pattern 'Replaced a slot' | Out-Null
    Send-SmokeBotUse -Name 'PlainBot' -X 4200 -Y 199 -Z 4010
    Wait-SmokeLog -Offset $offset -Pattern "Refused 1 hoppers in $chunk" | Out-Null
    Wait-JoinBotLog -Name 'PlainBot' -Pattern 'actionbar: block\.minecraft\.hopper limit reached in this chunk \(2\)'
    $plainLog = (Get-JoinBotLog $serverDir 'PlainBot').Substring($plainOffset)
    if ($plainLog -notmatch 'block 4200 200 4010 state 0\b') { throw 'PlainBot was not told the refused hopper is air.' }
    if ($plainLog -notmatch 'content container 0 ') { throw 'PlainBot did not get its inventory again after the refusal.' }
    Assert-SmokeBlock -X 4200 -Y 200 -Z 4010 -Block 'minecraft:air'
    Assert-SmokeHolds -Name 'PlainBot' -Item 'minecraft:hopper' -Count 1
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'hoppers' -Count 2
    if ((Get-JoinBotLog $serverDir 'StaffBot') -match 'chat: .*Refused') { throw 'StaffBot got a chat line for a refusal.' }
    Write-Host '  a hopper placed over the limit was refused: kept by the player, air on the server and the client, with the action bar message and one log line'

    Invoke-SmokeRcon -Command 'item replace entity PlainBot weapon.mainhand with minecraft:oak_door' -Pattern 'Replaced a slot' | Out-Null
    Send-SmokeBotUse -Name 'PlainBot' -X 4202 -Y 199 -Z 4008
    Wait-SmokeLog -Offset $offset -Pattern "Refused 1 doors in $chunk" | Out-Null
    Assert-SmokeBlock -X 4202 -Y 200 -Z 4008 -Block 'minecraft:air'
    Assert-SmokeBlock -X 4202 -Y 201 -Z 4008 -Block 'minecraft:air'
    Write-Host '  a door, two blocks for a limit of one, was refused'

    Invoke-SmokeRcon -Command 'item replace entity StaffBot weapon.mainhand with minecraft:hopper' -Pattern 'Replaced a slot' | Out-Null
    Send-SmokeBotUse -Name 'StaffBot' -X 4196 -Y 199 -Z 4006
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'hoppers' -Count 3
    Assert-SmokeBlock -X 4196 -Y 200 -Z 4006 -Block 'minecraft:hopper'
    Write-Host '  a player with chunkquota.bypass placed a hopper over the limit'

    foreach ($dx in 0, 2, 4) {
        Invoke-SmokeRcon -Command "summon minecraft:cow $(4194 + $dx).5 200 4013.5 {NoAI:1b}" -Pattern 'Summoned' | Out-Null
    }
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'cows' -Count 3
    Invoke-SmokeRcon -Command 'item replace entity PlainBot weapon.mainhand with minecraft:cow_spawn_egg' -Pattern 'Replaced a slot' | Out-Null
    Send-SmokeBotUse -Name 'PlainBot' -X 4201 -Y 199 -Z 4010
    Wait-SmokeLog -Offset $offset -Pattern "Refused 1 cows in $chunk" | Out-Null
    Assert-SmokeHolds -Name 'PlainBot' -Item 'minecraft:cow_spawn_egg' -Count 1
    Invoke-SmokeRcon -Command "setblock 4206 200 4006 minecraft:dispenser[facing=up]{Items:[{Slot:0b,id:`"minecraft:cow_spawn_egg`",count:1}]}" -Pattern 'Changed the block' | Out-Null
    Invoke-SmokeRcon -Command 'setblock 4206 200 4007 minecraft:redstone_block' -Pattern 'Changed the block' | Out-Null
    $lines = "Refused 1 cows in $([regex]::Escape($chunk))"
    $deadline = (Get-Date).AddSeconds(15)
    while ([regex]::Matches((Get-ServerLogText $serverDir).Substring($offset), $lines).Count -lt 2) {
        if ((Get-Date) -gt $deadline) { throw 'The dispenser cow egg was not refused in 15 s.' }
        Start-Sleep -Milliseconds 500
    }
    $eggs = Invoke-SmokeRcon -Command 'data get block 4206 200 4006 Items[0].count'
    if ($eggs -notmatch 'has the following block data: 1\b') { throw "The dispenser did not keep its refused egg: $eggs" }
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'cows' -Count 3
    Write-Host '  cows summoned by command went over the limit, and cow eggs from a player and a dispenser were refused and given back'
}
