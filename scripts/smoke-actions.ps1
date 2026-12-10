# Action scenarios of the production-JAR smoke test, dot-sourced by smoke-scenarios.ps1 with the
# same variables; Invoke-SmokeQuota runs them after the quota scenarios, with its two join clients.
# In a fresh chunk, with the refusals of new mobs and of player placements on:
#   - PlainBot (no op) places a hopper over the limit: refused, the block stays air on the server
#     and on the client, the client gets its inventory again with the hopper in its hand and an
#     action bar message, and the server log has the refusal line; StaffBot gets no chat line;
#   - PlainBot places a door and a bed, two blocks each for a limit of one: refused, both halves
#     stay air on the server and on the client; a bed across a chunk border is placed;
#   - StaffBot (op level 2, so chunkquota.bypass) and a fake player place a hopper over the limit:
#     placed;
#   - cows summoned by command over the limit are let through; PlainBot's cow egg is refused and
#     given back, and so is a dispenser's, the second refusal folded into a later line;
#   - a mooshroom sheared by a dispenser becomes a cow over the limit, a tadpole grows into a frog
#     over a limit of 0, and a pig and a villager struck by lightning turn into a zombified piglin
#     and a witch over limits of 0: the conversions are let through.
# A reload to rules without the hoppers rule closes the hopper incidents, each logged, and answers
# their number. In the same chunk: an armor stand placed by PlainBot and a boat from a dispenser are
# let through over a limit of 0, a spawner spawns no cow (the pig riding each cow it makes is added
# on its own), a trial spawner spawns its breeze over a limit of 0, a wandering trader comes with
# its llamas leashed over limits of 0, and breeding gives no baby; a village generated for the test keeps its villagers with
# a limit of 0. The removal scenarios are in smoke-removals.ps1.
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
    {"name": "beds", "kind": "blocks", "targets": ["minecraft:red_bed"], "limit": 1},
    {"name": "cows", "kind": "entities", "targets": ["minecraft:cow"], "limit": 2},
    {"name": "frogs", "kind": "entities", "targets": ["minecraft:frog"], "limit": 0},
    {"name": "piglins", "kind": "entities", "targets": ["minecraft:zombified_piglin"], "limit": 0},
    {"name": "witches", "kind": "entities", "targets": ["minecraft:witch"], "limit": 0}
  ]
}
'@

function Move-SmokeBot {
    # Teleports a client and waits until the server accepts its item uses again; the position as the
    # client logs it, one decimal each. The yaw sets the way it faces: 0 south, -90 east.
    param([string]$Name, [string]$Position, [int]$Yaw = 0)
    $botOffset = (Get-JoinBotLog $serverDir $Name).Length
    Invoke-SmokeRcon -Command "tp $Name $Position $Yaw 0" -Pattern 'Teleported' | Out-Null
    $at = "at {0} {1} {2}" -f (($Position -split ' ') | ForEach-Object { [regex]::Escape("$_") })
    $deadline = (Get-Date).AddSeconds(30)
    while ((Get-JoinBotLog $serverDir $Name).Substring($botOffset) -notmatch $at) {
        if ((Get-Date) -gt $deadline) { throw "The join bot $Name was not teleported to $Position in 30 s." }
        Start-Sleep -Milliseconds 250
    }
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
    Invoke-SmokeRcon -Command 'chunkquota reload' -Pattern '^\[Chunk Quota\] Config reloaded: 7 rules' | Out-Null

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
    # Slot 36 is the first hotbar slot, the hand: the client used up its hopper, the server gives it back.
    $hopperItem = Get-SmokeProtocolId -Kind item -Id 'minecraft:hopper'
    if ($plainLog -notmatch "content container 0 state \d+ slots \d+ items( \S+)* 36:$hopperItem\*1(\s|$)") { throw 'PlainBot was not sent its inventory again with the hopper in its hand after the refusal.' }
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
    $plainLog = (Get-JoinBotLog $serverDir 'PlainBot').Substring($plainOffset)
    foreach ($y in 200, 201) {
        if ($plainLog -notmatch "block 4202 $y 4008 state 0\b") { throw "PlainBot was not told the refused door is air at y $y." }
    }
    Write-Host '  a door, two blocks for a limit of one, was refused on the server and the client'

    Invoke-SmokeRcon -Command 'item replace entity PlainBot weapon.mainhand with minecraft:red_bed' -Pattern 'Replaced a slot' | Out-Null
    # PlainBot faces south: the head goes one block south of the foot, both in this chunk.
    Send-SmokeBotUse -Name 'PlainBot' -X 4204 -Y 199 -Z 4010
    Wait-SmokeLog -Offset $offset -Pattern "Refused 1 beds in $chunk" | Out-Null
    Assert-SmokeHolds -Name 'PlainBot' -Item 'minecraft:red_bed' -Count 1
    $plainLog = (Get-JoinBotLog $serverDir 'PlainBot').Substring($plainOffset)
    foreach ($z in 4010, 4011) {
        Assert-SmokeBlock -X 4204 -Y 200 -Z $z -Block 'minecraft:air'
        if ($plainLog -notmatch "block 4204 200 $z state 0\b") { throw "PlainBot was not told the refused bed is air at z $z." }
    }
    Write-Host '  a bed, two blocks for a limit of one, was refused with both halves, kept by the player'

    # Facing east on the chunk's east edge: the head lands in the next chunk, one block in each.
    Invoke-SmokeRcon -Command 'fill 4207 200 4010 4208 200 4010 minecraft:air' -Pattern 'Successfully filled|No blocks were filled' | Out-Null
    Move-SmokeBot -Name 'PlainBot' -Position '4205.5 200.0 4010.5' -Yaw -90
    Send-SmokeBotUse -Name 'PlainBot' -X 4207 -Y 199 -Z 4010
    Wait-SmokeCount -X ($x0 + 16) -Z $z0 -Rule 'beds' -Count 1
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'beds' -Count 1
    Assert-SmokeBlock -X 4207 -Y 200 -Z 4010 -Block 'minecraft:red_bed[part=foot]'
    Assert-SmokeBlock -X 4208 -Y 200 -Z 4010 -Block 'minecraft:red_bed[part=head]'
    Invoke-SmokeRcon -Command 'fill 4207 200 4010 4208 200 4010 minecraft:air' -Pattern 'Successfully filled' | Out-Null
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'beds' -Count 0
    Move-SmokeBot -Name 'PlainBot' -Position '4200.5 200.0 4008.5'
    Write-Host '  a bed across a chunk border, one block on each side for a limit of one, was placed'

    Invoke-SmokeRcon -Command 'item replace entity StaffBot weapon.mainhand with minecraft:hopper' -Pattern 'Replaced a slot' | Out-Null
    Send-SmokeBotUse -Name 'StaffBot' -X 4196 -Y 199 -Z 4006
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'hoppers' -Count 3
    Assert-SmokeBlock -X 4196 -Y 200 -Z 4006 -Block 'minecraft:hopper'
    Write-Host '  a player with chunkquota.bypass placed a hopper over the limit'

    $fakeOffset = Get-SmokeLogOffset
    $answer = Invoke-SmokeRcon -Command 'cqtest fakeplace 4198 199 4006' -Pattern '^fakeplace '
    if ($answer -notmatch '^fakeplace (SUCCESS|CONSUME)') { throw "The fake player could not place its hopper: $answer" }
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'hoppers' -Count 4
    Assert-SmokeBlock -X 4198 -Y 200 -Z 4006 -Block 'minecraft:hopper'
    if ((Get-ServerLogText $serverDir).Substring($fakeOffset) -match 'Refused \d+ hoppers') { throw 'The hopper of a fake player was refused.' }
    Write-Host '  a fake player, as a machine of another mod, placed a hopper over the limit'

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

    # Conversions the game makes without convertTo: the old mob is gone either way.
    $offset = Get-SmokeLogOffset
    Invoke-SmokeRcon -Command 'summon minecraft:mooshroom 4198.5 200 4010.5 {NoAI:1b}' -Pattern 'Summoned' | Out-Null
    Invoke-SmokeRcon -Command "setblock 4198 200 4009 minecraft:dispenser[facing=south]{Items:[{Slot:0b,id:`"minecraft:shears`",count:1}]}" -Pattern 'Changed the block' | Out-Null
    Invoke-SmokeRcon -Command 'setblock 4198 201 4009 minecraft:redstone_block' -Pattern 'Changed the block' | Out-Null
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'cows' -Count 4
    Invoke-SmokeRcon -Command 'summon minecraft:tadpole 4196.5 200 4009.5 {Age:23999}' -Pattern 'Summoned' | Out-Null
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'frogs' -Count 1
    Invoke-SmokeRcon -Command 'kill @e[type=minecraft:frog]' -Pattern 'Killed' | Out-Null
    # The cow does not keep the NoAI of the mooshroom: the only cow here without it, which could walk
    # under a bolt.
    Invoke-SmokeRcon -Command "kill @e[type=minecraft:cow,x=$x0,y=190,z=$z0,dx=16,dy=40,dz=16,nbt=!{NoAI:1b}]" -Pattern 'Killed' | Out-Null
    Invoke-SmokeRcon -Command 'fill 4198 200 4009 4198 201 4009 minecraft:air' -Pattern 'Successfully filled' | Out-Null
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'cows' -Count 3
    # Each bolt hits the entities within 3 blocks: none but its mob stands there.
    Invoke-SmokeRcon -Command 'summon minecraft:pig 4194.5 200 4009.5 {NoAI:1b}' -Pattern 'Summoned' | Out-Null
    Invoke-SmokeRcon -Command 'summon minecraft:lightning_bolt 4194.5 200 4009.5' -Pattern 'Summoned' | Out-Null
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'piglins' -Count 1
    Invoke-SmokeRcon -Command 'summon minecraft:villager 4206.5 200 4002.5 {NoAI:1b}' -Pattern 'Summoned' | Out-Null
    Invoke-SmokeRcon -Command 'summon minecraft:lightning_bolt 4206.5 200 4002.5' -Pattern 'Summoned' | Out-Null
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'witches' -Count 1
    if ((Get-ServerLogText $serverDir).Substring($offset) -match 'Refused \d+ (cows|frogs|piglins|witches)') { throw "A conversion was refused: $($matches[0])" }
    Invoke-SmokeRcon -Command "kill @e[type=minecraft:zombified_piglin,x=$x0,y=190,z=$z0,dx=16,dy=40,dz=16]" -Pattern 'Killed' | Out-Null
    Invoke-SmokeRcon -Command "kill @e[type=minecraft:witch,x=$x0,y=190,z=$z0,dx=16,dy=40,dz=16]" -Pattern 'Killed' | Out-Null
    Invoke-SmokeRcon -Command "fill $x0 200 $z0 $($x0 + 15) 201 $($z0 + 15) minecraft:air replace minecraft:fire" -Pattern 'Successfully filled|No blocks were filled' | Out-Null
    Write-Host '  a sheared mooshroom, a grown tadpole and a pig and a villager struck by lightning were let through over their limits'
}

$sourceRules = @'
{
  "alerts": {"cooldownSeconds": 0, "maxLinesPerMinute": 1000},
  "actions": {"denyEntities": {"enabled": true}, "denyBlocks": {"enabled": true}},
  "rules": [
    {"name": "cows", "kind": "entities", "targets": ["minecraft:cow"], "limit": 2},
    {"name": "stands", "kind": "entities", "targets": ["minecraft:armor_stand"], "limit": 0},
    {"name": "boats", "kind": "entities", "targets": ["minecraft:boat"], "limit": 0},
    {"name": "villagers", "kind": "entities", "targets": ["minecraft:villager", "minecraft:zombie_villager"], "limit": 0},
    {"name": "breezes", "kind": "entities", "targets": ["minecraft:breeze"], "limit": 0},
    {"name": "traders", "kind": "entities", "targets": ["minecraft:wandering_trader"], "limit": 0},
    {"name": "llamas", "kind": "entities", "targets": ["minecraft:trader_llama"], "limit": 0}
  ]
}
'@

function Wait-SmokeRefusal {
    # Waits for a refusal line of the rule in the chunk after $Offset.
    param([string]$Rule, [string]$Chunk, [int]$Offset, [string]$What, [int]$Seconds = 20)
    $line = "Refused \d+ $Rule in $([regex]::Escape($Chunk))"
    $deadline = (Get-Date).AddSeconds($Seconds)
    while ((Get-ServerLogText $serverDir).Substring($Offset) -notmatch $line) {
        if ((Get-Date) -gt $deadline) { throw "No refusal of $What in $Seconds s." }
        Start-Sleep -Milliseconds 500
    }
}

function Invoke-SmokeDenialSources {
    # In the chunk of Invoke-SmokeDenials, its 3 cows over the limit of 2, with PlainBot at 4200 4008.
    $x0 = 4192
    $z0 = 4000
    $chunk = 'minecraft:overworld, chunk 262 250'
    # The new config has no hoppers rule: the reload closes the incident of the hopper placed with
    # the bypass, and says how many it closed, each with its log line.
    Write-SmokeConfig $sourceRules
    $offset = Get-SmokeLogOffset
    $answer = Invoke-SmokeRcon -Command 'chunkquota reload' -Pattern '^\[Chunk Quota\] Config reloaded: 7 rules, \d+ incidents? closed by the new config'
    $closed = [int][regex]::Match($answer, 'rules, (\d+) incident').Groups[1].Value
    $log = (Get-ServerLogText $serverDir).Substring($offset)
    if ($log -notmatch '\[Chunk Quota\] #\d+ hoppers closed at 4/2 in minecraft:overworld chunk 262 250') { throw 'The reload did not log the close of the hopper incident.' }
    $logged = [regex]::Matches($log, '\[Chunk Quota\] #\d+ \S+ closed at ').Count
    if ($logged -ne $closed) { throw "The reload answered $closed incidents closed and logged $logged." }
    Write-Host "  a reload without the hoppers rule closed $closed incidents, the hopper one among them, each logged"
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'cows' -Count 3

    # Entities that are not mobs are never refused, even over a limit of 0.
    $offset = Get-SmokeLogOffset
    Invoke-SmokeRcon -Command 'item replace entity PlainBot weapon.mainhand with minecraft:armor_stand' -Pattern 'Replaced a slot' | Out-Null
    Send-SmokeBotUse -Name 'PlainBot' -X 4201 -Y 199 -Z 4010
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'stands' -Count 1
    $left = Invoke-SmokeRcon -Command 'clear PlainBot minecraft:armor_stand 0'
    if ($left -notmatch 'No items were found') { throw "PlainBot still holds its armor stand: $left" }
    Invoke-SmokeRcon -Command 'setblock 4194 198 4002 minecraft:stone' -Pattern 'Changed the block|Could not set' | Out-Null
    Invoke-SmokeRcon -Command 'setblock 4194 199 4002 minecraft:water' -Pattern 'Changed the block' | Out-Null
    Invoke-SmokeRcon -Command 'setblock 4193 200 4002 minecraft:dispenser[facing=east]{Items:[{Slot:0b,id:"minecraft:oak_boat",count:1}]}' -Pattern 'Changed the block' | Out-Null
    Invoke-SmokeRcon -Command 'setblock 4193 201 4002 minecraft:redstone_block' -Pattern 'Changed the block' | Out-Null
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'boats' -Count 1
    Wait-SmokeLog -Offset $offset -Pattern "\[Chunk Quota\] #\d+ stands 1/0 at minecraft:overworld 4201 200 4010, chunk 262 250" | Out-Null
    Wait-SmokeLog -Offset $offset -Pattern "\[Chunk Quota\] #\d+ boats 1/0 at minecraft:overworld \d+ \d+ \d+, chunk 262 250" | Out-Null
    if ((Get-ServerLogText $serverDir).Substring($offset) -match 'Refused \d+ (stands|boats)') { throw "A non-mob entity was refused: $($matches[0])" }
    Write-Host '  an armor stand placed by a player and a boat from a dispenser were let through over a limit of 0'

    # A spawner next to PlainBot: each cow it spawns is refused, and the pig riding it is added on
    # its own rather than on a cow that is not in the level.
    $offset = Get-SmokeLogOffset
    $spawnData = '{entity:{id:"minecraft:cow",Passengers:[{id:"minecraft:pig",NoAI:1b}]},custom_spawn_rules:{block_light_limit:[0,15],sky_light_limit:[0,15]}}'
    Invoke-SmokeRcon -Command "setblock 4202 200 4012 minecraft:spawner{SpawnData:$spawnData,Delay:5,MinSpawnDelay:10,MaxSpawnDelay:20,SpawnCount:4,SpawnRange:2,MaxNearbyEntities:20,RequiredPlayerRange:32}" -Pattern 'Changed the block' | Out-Null
    try {
        Wait-SmokeRefusal -Rule 'cows' -Chunk $chunk -Offset $offset -What 'the cows of a spawner'
    } finally {
        Invoke-SmokeRcon -Command 'setblock 4202 200 4012 minecraft:air' -Pattern 'Changed the block' | Out-Null
    }
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'cows' -Count 3
    $pigs = Invoke-SmokeRcon -Command "execute if entity @e[type=minecraft:pig,x=$x0,y=190,z=$z0,dx=16,dy=40,dz=16]" -Pattern '^Test (passed|failed)'
    if ($pigs -notmatch '^Test passed') { throw 'The pigs riding the refused cows were not added.' }
    $riding = Invoke-SmokeRcon -Command "execute as @e[type=minecraft:pig,x=$x0,y=190,z=$z0,dx=16,dy=40,dz=16] on vehicle if entity @s" -Pattern '^Test (passed|failed)|^$'
    if ($riding -match '^Test passed') { throw "A pig still rides a refused cow: $riding" }
    Invoke-SmokeRcon -Command "kill @e[type=minecraft:pig,x=$x0,y=190,z=$z0,dx=16,dy=40,dz=16]" -Pattern 'Killed' | Out-Null
    Write-Host '  a spawner at the limit spawned no cow, and the pigs riding them were added on their own'

    # A trial spawner refused its mob would count it as beaten and give its reward: the breeze it
    # spawns over the limit of 0 is let through. Breezes never spawn on their own.
    $offset = Get-SmokeLogOffset
    Invoke-SmokeRcon -Command 'fill 4203 200 4003 4207 202 4005 minecraft:air' -Pattern 'Successfully filled|No blocks were filled' | Out-Null
    $breeze = '{id:"minecraft:breeze",Pos:[4206.5d,200.0d,4004.5d],NoAI:1b}'
    Invoke-SmokeRcon -Command "setblock 4204 200 4004 minecraft:trial_spawner{spawn_data:{entity:$breeze},normal_config:{total_mobs:1.0f,simultaneous_mobs:1.0f}}" -Pattern 'Changed the block' | Out-Null
    try {
        Wait-SmokeCount -X $x0 -Z $z0 -Rule 'breezes' -Count 1 -Seconds 20
    } finally {
        Invoke-SmokeRcon -Command 'setblock 4204 200 4004 minecraft:air' -Pattern 'Changed the block' | Out-Null
    }
    if ((Get-ServerLogText $serverDir).Substring($offset) -match 'Refused \d+ breezes') { throw 'The mob of a trial spawner was refused.' }
    Invoke-SmokeRcon -Command "kill @e[type=minecraft:breeze,x=$x0,y=190,z=$z0,dx=16,dy=40,dz=16]" -Pattern 'Killed' | Out-Null
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'breezes' -Count 0
    Write-Host '  a trial spawner spawned its breeze over a limit of 0'

    # The game's wandering trader spawner, near one of the clients: llamas leashed to a refused
    # trader would drop their leads. Trader and llamas are let through over limits of 0.
    $offset = Get-SmokeLogOffset
    $answer = Invoke-SmokeRcon -Command 'cqtest trader' -Pattern '^trader '
    if ($answer -notmatch '^trader at -?\d+ -?\d+ -?\d+ llamas (\d+) led (\d+) leads (\d+)') { throw "The wandering trader is not in the level: $answer" }
    $llamas = [int]$matches[1]
    if ([int]$matches[2] -ne $llamas -or [int]$matches[3] -ne 0) { throw "The llamas of the wandering trader lost their leads: $answer" }
    if ((Get-ServerLogText $serverDir).Substring($offset) -match 'Refused \d+ (traders|llamas)') { throw "The wandering trader or its llamas were refused: $($matches[0])" }
    Invoke-SmokeRcon -Command 'kill @e[type=minecraft:trader_llama]' | Out-Null
    Invoke-SmokeRcon -Command 'kill @e[type=minecraft:wandering_trader]' -Pattern 'Killed' | Out-Null
    Write-Host "  a wandering trader and its $llamas llamas, each leashed to it, were let through over limits of 0"

    # Two cows in love in a glass pen: their baby is refused.
    Invoke-SmokeRcon -Command 'fill 4193 199 4011 4197 202 4014 minecraft:glass hollow' -Pattern 'Successfully filled' | Out-Null
    $offset = Get-SmokeLogOffset
    Invoke-SmokeRcon -Command 'summon minecraft:cow 4194.5 200 4012.5 {InLove:600,Tags:["cq_breed"]}' -Pattern 'Summoned' | Out-Null
    Invoke-SmokeRcon -Command 'summon minecraft:cow 4196.5 200 4013.5 {InLove:600,Tags:["cq_breed"]}' -Pattern 'Summoned' | Out-Null
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'cows' -Count 5
    Wait-SmokeRefusal -Rule 'cows' -Chunk $chunk -Offset $offset -What 'a baby cow' -Seconds 30
    $inWorld = Invoke-SmokeRcon -Command "execute if entity @e[type=minecraft:cow,x=$x0,y=190,z=$z0,dx=16,dy=40,dz=16]" -Pattern '^Test (passed|failed)'
    if ($inWorld -notmatch 'count: 5\b') { throw "Breeding at the limit gave a baby cow: $inWorld" }
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'cows' -Count 5
    Invoke-SmokeRcon -Command 'kill @e[tag=cq_breed]' -Pattern 'Killed' | Out-Null
    Invoke-SmokeRcon -Command "kill @e[type=!minecraft:player,type=!minecraft:cow,x=$x0,y=190,z=$z0,dx=16,dy=40,dz=16]" | Out-Null
    Write-Host '  breeding at the limit gave no baby'
}

function Invoke-SmokeVillage {
    # A village the world has not generated yet: world generation adds its villagers as new mobs,
    # and none of them is refused with a limit of 0.
    Write-SmokeConfig $sourceRules
    Invoke-SmokeRcon -Command 'chunkquota reload' -Pattern '^\[Chunk Quota\] Config reloaded: 7 rules' | Out-Null
    $found = Invoke-SmokeRcon -Command 'locate structure #minecraft:village' -Pattern 'nearest|Could not find'
    $at = [regex]::Match($found, 'at \[(-?\d+), ~, (-?\d+)\]')
    if (-not $at.Success) { throw "No village found: $found" }
    $vx = [int]$at.Groups[1].Value
    $vz = [int]$at.Groups[2].Value
    $area = "$($vx - 40) $($vz - 40) $($vx + 40) $($vz + 40)"
    $offset = Get-SmokeLogOffset
    Invoke-SmokeRcon -Command "forceload add $area" -Pattern '^Marked \d+ chunks' | Out-Null
    try {
        $selector = "@e[type=minecraft:villager,x=$($vx - 40),y=-64,z=$($vz - 40),dx=80,dy=400,dz=80]"
        $deadline = (Get-Date).AddSeconds(90)
        while ((Invoke-SmokeRcon -Command "execute if entity $selector" -Pattern '^Test (passed|failed)') -notmatch '^Test passed') {
            if ((Get-Date) -gt $deadline) { throw "The village at $vx $vz has no villager 90 s after forceload add." }
            Start-Sleep -Seconds 1
        }
        Wait-SmokeLog -Offset $offset -Pattern '\[Chunk Quota\] #\d+ villagers \d+/0 at minecraft:overworld' -Seconds 30 | Out-Null
        if ((Get-ServerLogText $serverDir).Substring($offset) -match 'Refused \d+ villagers') { throw "World generation had villagers refused: $($matches[0])" }
    } finally {
        Invoke-SmokeRcon -Command "forceload remove $area" | Out-Null
    }
    Write-Host "  the village generated at $vx $vz kept its villagers with a limit of 0, counted and alerted"
}
