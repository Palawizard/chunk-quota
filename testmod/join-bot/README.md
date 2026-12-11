# Join bot

Dev-only headless client used by the production smoke test (`scripts/prod-smoke.ps1`). It logs in to an offline-mode server as a vanilla client, joins the world, answers keep-alives and teleports, and reports how the join ended. It never ships in a mod JAR.

It logs one line for each of:

- a system message (`chat: <text>`) or an action bar message (`actionbar: <text>`), followed by the click events (`chat click: run_command /chunkquota tp 4`) and hover texts (`chat hover: <text>`) of its parts;
- an entity added (`entity add <id> type <type id> at <x> <y> <z>`), given its data (`entity data <id>`, values not decoded) or removed (`entity remove <id>...`);
- a block update, alone or in a section update (`block <x> <y> <z> state <state id>`);
- an inventory slot update (`slot container <id> slot <n> item <item id> count <n>`), or the whole inventory sent again (`content container <id> state <n> slots <n> items <slot>:<item id>*<count>...`, the slots that hold an item; an item with added components ends the list with `unread from <slot>`).

Type, item and block state ids are protocol ids; the test mod (`/cqtest id`) gives them. These packets are decoded for protocol 767 (1.21.1) only.

A system message asks it to act: `joinbot:use-item-below` uses the held item on the top of the block under it, `joinbot:use-item-on <x> <y> <z>` on the top of that block, `joinbot:run <command>` runs the command as this player, with this player's permissions, and `joinbot:leave` makes it leave at once, as at the end of its stay.

Build and run it with any JDK 17 or later:

```
javac -d build/join-bot testmod/join-bot/*.java
java -cp build/join-bot JoinBot --port 25566 --protocol 767 --name Bot
```

Packet ids per protocol are in `JoinBotProfile.java`.

Protocols: 763 (1.20.1), 767 (1.21.1), 777 (26.3). Exit codes: 0 joined and stayed, 2 usage error, 3 disconnected by the server, 4 network error or timeout.
