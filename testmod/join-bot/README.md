# Join bot

Dev-only headless client used by the production smoke test (`scripts/prod-smoke.ps1`). It logs in to an offline-mode server as a vanilla client, joins the world, answers keep-alives and teleports, prints the system messages it receives, uses its held item on the block under it when a system message contains `joinbot:use-item-below`, and reports how the join ended. It never ships in a mod JAR.

Build and run it with any JDK 17 or later:

```
javac -d build/join-bot testmod/join-bot/*.java
java -cp build/join-bot JoinBot --port 25566 --protocol 767 --name Bot
```

Packet ids per protocol are in `JoinBotProfile.java`.

Protocols: 763 (1.20.1), 767 (1.21.1), 777 (26.3). Exit codes: 0 joined and stayed, 2 usage error, 3 disconnected by the server, 4 network error or timeout.
