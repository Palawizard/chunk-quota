# Join bot

Dev-only headless client used by the production smoke test (`scripts/prod-smoke.ps1`). It logs in to an offline-mode server as a vanilla client, joins the world, answers keep-alives and teleports, prints the system messages it receives, and reports how the join ended. It never ships in a mod JAR.

Run it with any JDK 17 or later:

```
java testmod/join-bot/JoinBot.java --port 25566 --protocol 767 --name Bot
```

Protocols: 763 (1.20.1), 767 (1.21.1), 777 (26.3). Exit codes: 0 joined and stayed, 2 usage error, 3 disconnected by the server, 4 network error or timeout.
