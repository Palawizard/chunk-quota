# Removal scenarios of the production-JAR smoke test, dot-sourced by smoke-scenarios.ps1 with the
# same variables; Invoke-SmokeQuota runs them after the action scenarios of smoke-actions.ps1.
# In the chunk east of the action scenarios, a scene built with the removals off, which a reload
# turns on:
#   - 40 hoppers over a limit of 32: the 8 of the top row are broken, the hopper items and their
#     iron ingots on the ground; 40 glass blocks over 32: 8 glass items;
#   - 40 cows over 30: the 10 first in the removal order are removed, no loot;
#   - a chest minecart over 0: the minecart item and its diamonds; a zombie over 0: its picked-up
#     sword, not its helmet (drop chance 0); a wither over 0 stays, and the log says why;
#   - one log line per removal and one staff line per incident and pass;
#   - 4 water sources over a limit of 2, in the End, which the level cannot break: each is tried
#     once;
#   - with the next recount an hour away, the 3 cows now first in the order are named and 3 more
#     summoned: the pass takes the named ones out of the count and removes no other cow;
#   - a zombie and a hopper holding an item that throws as it drops: the zombie stays and is tried
#     once, the hopper is broken with its own item.
# Last, 5 cows in a chunk no player loads: they leave the count when it unloads and come back when
# it loads; over a limit of 2 while it is unloaded, with a pass every hour, loading the chunk again
# removes 3 of them at once.
# Works on Windows PowerShell 5.1 and on PowerShell 7.

function Get-SmokeRemovalRules {
    param([bool]$Remove, [int]$Seconds = 2, [int]$CowLimit = 30, [int]$Recount = 2)
    $on = if ($Remove) { 'true' } else { 'false' }
    return @"
{
  "alerts": {"cooldownSeconds": 0, "maxLinesPerMinute": 1000},
  "incidents": {"closeAfterSeconds": 1},
  "recount": {"seconds": $Recount},
  "actions": {
    "maxPerMinute": 1000,
    "removeEntities": {"enabled": $on, "seconds": $Seconds},
    "removeBlocks": {"enabled": $on, "maxPerPass": 50}
  },
  "rules": [
    {"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 32},
    {"name": "glass", "kind": "blocks", "targets": ["minecraft:glass"], "limit": 32},
    {"name": "cows", "kind": "entities", "targets": ["minecraft:cow"], "limit": $CowLimit},
    {"name": "minecarts", "kind": "entities", "targets": ["minecraft:chest_minecart"], "limit": 0},
    {"name": "zombies", "kind": "entities", "targets": ["minecraft:zombie"], "limit": 0},
    {"name": "withers", "kind": "entities", "targets": ["minecraft:wither"], "limit": 0},
    {"name": "water", "kind": "blocks", "targets": ["minecraft:water"], "limit": 2, "dimensions": ["minecraft:the_end"]}
  ]
}
"@
}

function Get-SmokeGroundItems {
    # The items lying in a box, as /cqtest items answers them: 'items minecraft:glass=8 ...'.
    param([string]$From, [string]$To)
    return Invoke-SmokeRcon -Command "cqtest items $From $To" -Pattern '^items'
}

function Invoke-SmokeRemovals {
    # Chunk 264 250, loaded by the two clients standing two chunks west. Built with the removals off,
    # then a reload turns them on: the next pass removes the excess.
    $x0 = 4224
    $z0 = 4000
    Wait-SmokeLoaded @("$x0 199 $z0", "$($x0 + 15) 199 $($z0 + 15)")
    Invoke-SmokeRcon -Command "fill $x0 199 $z0 $($x0 + 15) 199 $($z0 + 15) minecraft:stone" -Pattern 'Successfully filled|No blocks were filled' | Out-Null
    Invoke-SmokeRcon -Command "fill $x0 200 $z0 $($x0 + 15) 210 $($z0 + 15) minecraft:air" -Pattern 'Successfully filled|No blocks were filled' | Out-Null
    Invoke-SmokeRcon -Command "kill @e[type=!minecraft:player,x=$x0,y=190,z=$z0,dx=16,dy=40,dz=16]" | Out-Null
    Write-SmokeConfig (Get-SmokeRemovalRules -Remove $false)
    Invoke-SmokeRcon -Command 'chunkquota reload' -Pattern '^\[Chunk Quota\] Config reloaded: 7 rules' | Out-Null

    # 32 hoppers and 32 glass blocks on the ground, far from the 8 of each placed one block higher,
    # whose drops would otherwise fall into a hopper.
    $ingots = '{Items:[{Slot:0b,id:"minecraft:iron_ingot",count:3}]}'
    Invoke-SmokeRcon -Command "fill $x0 200 $z0 $($x0 + 15) 200 $($z0 + 1) minecraft:hopper" -Pattern 'Successfully filled' | Out-Null
    Invoke-SmokeRcon -Command "fill $x0 200 $($z0 + 4) $($x0 + 15) 200 $($z0 + 5) minecraft:glass" -Pattern 'Successfully filled' | Out-Null
    Invoke-SmokeRcon -Command "fill $x0 201 $($z0 + 15) $($x0 + 7) 201 $($z0 + 15) minecraft:hopper$ingots" -Pattern 'Successfully filled' | Out-Null
    Invoke-SmokeRcon -Command "fill $($x0 + 8) 201 $($z0 + 11) $($x0 + 15) 201 $($z0 + 11) minecraft:glass" -Pattern 'Successfully filled' | Out-Null
    # The lowest UUIDs come first in the removal order: the first pass takes the first 10 cows, which
    # leaves the next 3 at the front for the step that names them.
    for ($i = 0; $i -lt 40; $i++) {
        $x = $x0 + 1 + ($i % 10)
        $z = $z0 + 6 + [math]::Floor($i / 10)
        $uuid = if ($i -lt 10) { ",UUID:[I;-2147483648,0,0,$($i + 1)]" } elseif ($i -lt 13) { ",UUID:[I;-2147483648,0,1,$($i - 9)]" } else { '' }
        Invoke-SmokeRcon -Command "summon minecraft:cow $x.5 200 $z.5 {NoAI:1b$uuid}" -Pattern 'Summoned' | Out-Null
    }
    Invoke-SmokeRcon -Command "summon minecraft:chest_minecart $($x0 + 13).5 200 $($z0 + 8).5 {Items:[{Slot:0b,id:`"minecraft:diamond`",count:5}]}" -Pattern 'Summoned' | Out-Null
    # The sword was picked up (drop chance above 1); the helmet keeps it from burning, and never drops.
    Invoke-SmokeRcon -Command "summon minecraft:zombie $($x0 + 13).5 200 $($z0 + 14).5 {NoAI:1b,HandItems:[{id:`"minecraft:iron_sword`",count:1},{}],HandDropChances:[2.0f,0.0f],ArmorItems:[{},{},{},{id:`"minecraft:leather_helmet`",count:1}],ArmorDropChances:[0.0f,0.0f,0.0f,0.0f]}" -Pattern 'Summoned' | Out-Null
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'hoppers' -Count 40
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'glass' -Count 40
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'cows' -Count 40
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'minecarts' -Count 1
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'zombies' -Count 1
    # Above the ground hoppers, away from the drops checked below; its nether star falls into a hopper.
    Invoke-SmokeRcon -Command "summon minecraft:wither $($x0 + 13).5 203 $($z0 + 1).5 {NoAI:1b}" -Pattern 'Summoned' | Out-Null
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'withers' -Count 1
    # 4 water sources over a limit of 2, in a pit of stone in the End, which has no water of its own:
    # the level cannot break a source.
    $end = 'execute in minecraft:the_end'
    Invoke-SmokeRcon -Command "$end run forceload add 1000 1000" -Pattern '^Marked chunk' | Out-Null
    $deadline = (Get-Date).AddSeconds(60)
    while ((Invoke-SmokeRcon -Command "$end if loaded 1000 64 1000") -notmatch '^Test passed') {
        if ((Get-Date) -gt $deadline) { throw 'The End chunk at 1000 1000 is not loaded after 60 s.' }
        Start-Sleep -Milliseconds 500
    }
    Invoke-SmokeRcon -Command "$end run fill 1000 63 1000 1005 64 1002 minecraft:stone" -Pattern 'Successfully filled' | Out-Null
    $waterOffset = Get-SmokeLogOffset
    Invoke-SmokeRcon -Command "$end run fill 1001 64 1001 1004 64 1001 minecraft:water" -Pattern 'Successfully filled' | Out-Null
    Wait-SmokeLog -Offset $waterOffset -Pattern '\[Chunk Quota\] #\d+ water 3/2 at minecraft:the_end ' | Out-Null

    $offset = Get-SmokeLogOffset
    $removalOffset = $offset
    $staffOffset = (Get-JoinBotLog $serverDir 'StaffBot').Length
    Write-SmokeConfig (Get-SmokeRemovalRules -Remove $true)
    Invoke-SmokeRcon -Command 'chunkquota reload' -Pattern '^\[Chunk Quota\] Config reloaded: 7 rules' | Out-Null
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'hoppers' -Count 32
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'glass' -Count 32
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'cows' -Count 30
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'minecarts' -Count 0
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'zombies' -Count 0
    $log = (Get-ServerLogText $serverDir).Substring($offset)
    $broken = [regex]::Matches($log, "broke minecraft:hopper at minecraft:overworld (42[23]\d) (\d+) (\d+), over the limit of 32")
    if ($broken.Count -ne 8) { throw "The pass broke $($broken.Count) hoppers, expected 8." }
    foreach ($line in $broken) {
        if ($line.Groups[2].Value -ne '201' -or $line.Groups[3].Value -ne "$($z0 + 15)") { throw "A hopper was broken out of the top row: $($line.Value)" }
    }
    $removedCows = [regex]::Matches($log, 'removed minecraft:cow at minecraft:overworld 42[23]\d ').Count
    if ($removedCows -ne 10) { throw "The pass removed $removedCows cows, expected 10." }
    Wait-SmokeLog -Offset $offset -Pattern 'withers: removal skipped, 1 over the limit of 0 in minecraft:overworld chunk 264 250, the ender dragon and the wither are never removed' | Out-Null
    $wither = Invoke-SmokeRcon -Command "execute if entity @e[type=minecraft:wither,x=$x0,y=190,z=$z0,dx=16,dy=40,dz=16]" -Pattern '^Test (passed|failed)'
    if ($wither -notmatch '^Test passed') { throw 'The wither was removed.' }
    Invoke-SmokeRcon -Command 'kill @e[type=minecraft:wither]' -Pattern 'Killed' | Out-Null
    for ($x = $x0; $x -le $x0 + 7; $x++) { Assert-SmokeBlock -X $x -Y 201 -Z ($z0 + 15) -Block 'minecraft:air' }
    Assert-SmokeBlock -X ($x0 + 8) -Y 201 -Z ($z0 + 11) -Block 'minecraft:air'

    $deadline = (Get-Date).AddSeconds(15)
    $expected = @{
        'top hoppers' = @("$($x0 - 1) 199 $($z0 + 13)", "$($x0 + 9) 203 $($z0 + 17)", 'items minecraft:hopper=8 minecraft:iron_ingot=24')
        'top glass' = @("$($x0 + 7) 199 $($z0 + 10)", "$($x0 + 16) 203 $($z0 + 12)", 'items minecraft:glass=8')
        'minecart' = @("$($x0 + 11) 199 $($z0 + 5)", "$($x0 + 16) 203 $($z0 + 9)", 'items minecraft:chest_minecart=1 minecraft:diamond=5')
        'zombie' = @("$($x0 + 11) 199 $($z0 + 13)", "$($x0 + 16) 203 $($z0 + 17)", 'items minecraft:iron_sword=1')
    }
    foreach ($name in $expected.Keys) {
        $box = $expected[$name]
        while (($items = Get-SmokeGroundItems -From $box[0] -To $box[1]) -ne $box[2]) {
            if ((Get-Date) -gt $deadline) {
                $around = Get-SmokeGroundItems -From "$($x0 - 8) 190 $($z0 - 8)" -To "$($x0 + 24) 210 $($z0 + 24)"
                throw "The drops of the $name are '$items', expected '$($box[2])'; around the chunk: '$around'."
            }
            Start-Sleep -Milliseconds 500
        }
    }
    $cowDrops = Get-SmokeGroundItems -From "$x0 199 $($z0 + 5)" -To "$($x0 + 10) 203 $($z0 + 9)"
    if ($cowDrops -ne 'items') { throw "The removed cows dropped loot: $cowDrops" }
    $staff = (Get-JoinBotLog $serverDir 'StaffBot').Substring($staffOffset)
    foreach ($pattern in 'hoppers 32/32: broke 8 blocks at', 'glass 32/32: broke 8 blocks at', 'cows 30/30: removed 10 entities at', 'minecarts 0/0: removed 1 entity at', 'zombies 0/0: removed 1 entity at') {
        if ($staff -notmatch "chat: \[Chunk Quota\] #\d+ $pattern") { throw "StaffBot got no '$pattern' line." }
    }
    Write-Host '  the removals broke the 8 top hoppers and glass blocks with their drops and contents, removed 10 of 40 cows without loot, a chest minecart with its items and a zombie with its picked-up sword, and left the wither, each pass with one staff line'

    # Named after the reload's recount, with the next recount an hour away: the 3 cows at the front
    # of the order still count, and 3 more put the chunk over. The pass meets the named ones first
    # and takes them out of the count, which ends the excess without removing a cow.
    Write-SmokeConfig (Get-SmokeRemovalRules -Remove $true -Recount 3600)
    Invoke-SmokeRcon -Command 'chunkquota reload' -Pattern '^\[Chunk Quota\] Config reloaded: 7 rules' | Out-Null
    $offset = Get-SmokeLogOffset
    for ($i = 1; $i -le 3; $i++) {
        Invoke-SmokeRcon -Command "data merge entity 80000000-0000-0000-0000-00010000000$i {CustomName:'`"kept`"'}" -Pattern 'Modified entity data' | Out-Null
        Invoke-SmokeRcon -Command "summon minecraft:cow $($x0 + $i).5 200 $($z0 + 10).5 {NoAI:1b}" -Pattern 'Summoned' | Out-Null
    }
    # Only a pass brings the count back to 30, at once or one cow at a time between the summons.
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'cows' -Count 30
    $log = (Get-ServerLogText $serverDir).Substring($offset)
    if ($log -match 'removed minecraft:cow') { throw "The pass removed a cow in place of the named ones: $($matches[0])" }
    $kept = Invoke-SmokeRcon -Command "execute if entity @e[type=minecraft:cow,name=kept,x=$x0,y=190,z=$z0,dx=16,dy=40,dz=16]" -Pattern '^Test (passed|failed)'
    if ($kept -notmatch '^Test passed, count: 3\b') { throw "The named cows did not all stay: $kept" }
    # The water sources were tried once, on the first pass, and passed over on every pass since.
    $failedWater = [regex]::Matches((Get-ServerLogText $serverDir).Substring($removalOffset), 'could not break minecraft:water').Count
    if ($failedWater -ne 4) { throw "The passes tried the water sources $failedWater times, expected 4." }
    for ($x = 1001; $x -le 1004; $x++) {
        Invoke-SmokeRcon -Command "$end if block $x 64 1001 minecraft:water" -Pattern '^Test passed' | Out-Null
    }
    Invoke-SmokeRcon -Command "$end run forceload remove 1000 1000" -Pattern '^Unmarked chunk' | Out-Null
    Write-Host '  cows named since the last recount left the count at the pass, which removed no other cow in their place; the water sources it could not break were tried once'

    # Items named cq-throw throw as they drop (the test mod). A zombie holding one throws before it
    # leaves: it stays, tried once. A hopper holding one throws once it is air: it counts as broken,
    # still drops its own item, and the log says part of what it held may be lost.
    $offset = Get-SmokeLogOffset
    $thrown = '{id:"minecraft:stick",count:1,components:{"minecraft:custom_name":"\"cq-throw\""}}'
    Invoke-SmokeRcon -Command "kill @e[type=minecraft:item,x=$($x0 + 12),y=199,z=$($z0 + 12),dx=2,dy=4,dz=2]" | Out-Null
    Invoke-SmokeRcon -Command "summon minecraft:zombie $($x0 + 3).5 200 $($z0 + 3).5 {NoAI:1b,HandItems:[$thrown,{}],HandDropChances:[2.0f,0.0f],ArmorItems:[{},{},{},{id:`"minecraft:leather_helmet`",count:1}],ArmorDropChances:[0.0f,0.0f,0.0f,0.0f]}" -Pattern 'Summoned' | Out-Null
    Invoke-SmokeRcon -Command "setblock $($x0 + 13) 201 $($z0 + 13) minecraft:hopper{Items:[$($thrown -replace '\{id', '{Slot:0b,id')]}" -Pattern 'Changed the block' | Out-Null
    $zombieLine = "could not remove minecraft:zombie at minecraft:overworld $($x0 + 3) 200 $($z0 + 3)"
    Wait-SmokeLog -Offset $offset -Pattern ([regex]::Escape($zombieLine)) | Out-Null
    Wait-SmokeLog -Offset $offset -Pattern ([regex]::Escape("broke minecraft:hopper at minecraft:overworld $($x0 + 13) 201 $($z0 + 13), over the limit of 32, but an error was thrown, so part of what it held may be lost")) | Out-Null
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'hoppers' -Count 32
    $brokenHoppers = [regex]::Matches((Get-ServerLogText $serverDir).Substring($offset), 'broke minecraft:hopper at minecraft:overworld 42[23]\d ').Count
    if ($brokenHoppers -ne 1) { throw "The pass broke $brokenHoppers hoppers for one over the limit." }
    Assert-SmokeBlock -X ($x0 + 13) -Y 201 -Z ($z0 + 13) -Block 'minecraft:air'
    # The game skips the removal of the block entity when the hopper throws while dropping.
    Invoke-SmokeRcon -Command "data get block $($x0 + 13) 201 $($z0 + 13)" -Pattern 'not a block entity' | Out-Null
    $deadline = (Get-Date).AddSeconds(15)
    while (($items = Get-SmokeGroundItems -From "$($x0 + 12) 199 $($z0 + 12)" -To "$($x0 + 14) 203 $($z0 + 14)") -ne 'items minecraft:hopper=1') {
        if ((Get-Date) -gt $deadline) { throw "The hopper that threw dropped '$items', expected its own item." }
        Start-Sleep -Milliseconds 500
    }
    # Two more passes, 2 s apart, pass over the zombie.
    Start-Sleep -Seconds 5
    $tries = [regex]::Matches((Get-ServerLogText $serverDir).Substring($offset), [regex]::Escape($zombieLine)).Count
    if ($tries -ne 1) { throw "The passes tried the zombie that throws $tries times, expected 1." }
    Wait-SmokeCount -X $x0 -Z $z0 -Rule 'zombies' -Count 1
    Invoke-SmokeRcon -Command "item replace entity @e[type=minecraft:zombie,x=$x0,y=190,z=$z0,dx=16,dy=40,dz=16] weapon.mainhand with minecraft:air" -Pattern 'Replaced a slot' | Out-Null
    Invoke-SmokeRcon -Command "kill @e[type=minecraft:zombie,x=$x0,y=190,z=$z0,dx=16,dy=40,dz=16]" -Pattern 'Killed' | Out-Null
    Write-Host '  a zombie whose drop threw stayed and was tried once; a hopper whose contents threw was broken with its own item, the log saying part of its contents may be lost'
}

function Invoke-SmokeLoadRemoval {
    # Chunk 270 240, far from the two clients: only forceload loads it.
    $x = 4320
    $z = 3840
    Write-SmokeConfig (Get-SmokeRemovalRules -Remove $false -CowLimit 2)
    Invoke-SmokeRcon -Command 'chunkquota reload' -Pattern '^\[Chunk Quota\] Config reloaded: 7 rules' | Out-Null
    Invoke-SmokeRcon -Command "forceload add $x $z" -Pattern '^Marked chunk' | Out-Null
    Wait-SmokeLoaded @("$x 200 $z")
    Invoke-SmokeRcon -Command "kill @e[type=minecraft:cow,x=$x,y=-64,z=$z,dx=16,dy=400,dz=16]" | Out-Null
    Start-Sleep -Seconds 2
    for ($i = 0; $i -lt 5; $i++) {
        Invoke-SmokeRcon -Command "summon minecraft:cow $($x + 2 + 2 * $i).5 200 $($z + 8).5 {NoAI:1b}" -Pattern 'Summoned' | Out-Null
    }
    Wait-SmokeCount -X $x -Z $z -Rule 'cows' -Count 5
    Invoke-SmokeRcon -Command "forceload remove $x $z" -Pattern '^Unmarked chunk' | Out-Null
    # Selectors stop finding the cows as soon as the chunk loses its ticket, while they stay in memory
    # until the chunk unloads; the count only drops when they leave memory.
    Wait-SmokeCount -X $x -Z $z -Rule 'cows' -Count 0 -Seconds 60
    Invoke-SmokeRcon -Command "forceload add $x $z" -Pattern '^Marked chunk' | Out-Null
    Wait-SmokeCount -X $x -Z $z -Rule 'cows' -Count 5 -Seconds 30
    Write-Host '  the cows of a chunk left the count when it unloaded and came back when it loaded'
    Invoke-SmokeRcon -Command "forceload remove $x $z" -Pattern '^Unmarked chunk' | Out-Null
    Wait-SmokeCount -X $x -Z $z -Rule 'cows' -Count 0 -Seconds 60
    $offset = Get-SmokeLogOffset
    Write-SmokeConfig (Get-SmokeRemovalRules -Remove $true -Seconds 3600 -CowLimit 2)
    Invoke-SmokeRcon -Command 'chunkquota reload' -Pattern '^\[Chunk Quota\] Config reloaded: 7 rules' | Out-Null
    try {
        Invoke-SmokeRcon -Command "forceload add $x $z" -Pattern '^Marked chunk' | Out-Null
        Wait-SmokeLoaded @("$x 200 $z")
        Wait-SmokeCount -X $x -Z $z -Rule 'cows' -Count 2
        $removed = [regex]::Matches((Get-ServerLogText $serverDir).Substring($offset), 'removed minecraft:cow at minecraft:overworld 43[23]\d ').Count
        if ($removed -ne 3) { throw "Loading the chunk removed $removed cows, expected 3." }
    } finally {
        Invoke-SmokeRcon -Command "forceload remove $x $z" | Out-Null
    }
    Write-Host '  loading a chunk over a limit removed its excess cows at once, with the next pass an hour away'
}
