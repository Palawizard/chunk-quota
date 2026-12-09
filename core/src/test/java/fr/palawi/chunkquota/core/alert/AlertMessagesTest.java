package fr.palawi.chunkquota.core.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import fr.palawi.chunkquota.core.alert.AlertLine.Click;
import fr.palawi.chunkquota.core.alert.AlertLine.ClickAction;
import fr.palawi.chunkquota.core.alert.AlertLine.Color;
import fr.palawi.chunkquota.core.alert.AlertLine.Part;
import fr.palawi.chunkquota.core.alert.AlertMessages.RuleCount;
import fr.palawi.chunkquota.core.config.Json;
import fr.palawi.chunkquota.core.count.ChunkKeys;
import fr.palawi.chunkquota.core.incident.Incident;
import fr.palawi.chunkquota.core.incident.IncidentRegistry;
import fr.palawi.chunkquota.core.incident.Position;
import fr.palawi.chunkquota.core.rules.RuleSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class AlertMessagesTest {
    private static final String HOVER =
            "Chunk 7 -22\nOver the limit: hoppers 52/32, block-entities 1100/1024\nActions: none";

    private final IncidentRegistry registry = new IncidentRegistry(rules(), 200, 1200);

    private static RuleSet rules() {
        try {
            return RuleSet.read(Json.parse("""
                            [{"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 32}]
                            """), "rules");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Incident #4: three others opened before it. */
    private Incident fourth() {
        for (int i = 0; i < 3; i++) {
            registry.update("minecraft:overworld", ChunkKeys.pack(100 + i, 0), 0, 40, 0);
        }
        // Block 120 64 -340 is in chunk 7 -22.
        Incident incident = registry.update("minecraft:overworld", ChunkKeys.pack(7, -22), 0, 52, 0);
        incident.position(new Position(120, 64, -340));
        return incident;
    }

    @Test
    void buildsTheStaffLine() {
        AlertLine line = AlertMessages.incident(
                fourth(), List.of(new RuleCount("hoppers", 52, 32), new RuleCount("block-entities", 1100, 1024)));
        assertEquals(
                "[Chunk Quota] #4 hoppers 52/32 at minecraft:overworld 120 64 -340 [Teleport] [Show]", line.text());
        List<Part> parts = line.parts();
        assertEquals(new Part("[Chunk Quota] ", Color.GOLD, null, null), parts.get(0));
        assertEquals(HOVER, parts.get(1).hover());
        assertEquals(
                new Part("120 64 -340", Color.WHITE, new Click(ClickAction.COPY_TO_CLIPBOARD, "120 64 -340"), HOVER),
                parts.get(2));
        assertEquals(
                new Part(
                        "[Teleport]",
                        Color.AQUA,
                        new Click(ClickAction.RUN_COMMAND, "/chunkquota tp 4"),
                        "Teleport to incident #4"),
                parts.get(4));
        assertEquals(
                new Click(ClickAction.RUN_COMMAND, "/chunkquota show 4"),
                parts.get(6).click());
    }

    @Test
    void listsTheActionsInTheHover() {
        Incident incident = fourth();
        incident.addAction("removed 8 hoppers");
        incident.addAction("removed 4 hoppers");
        AlertLine line = AlertMessages.incident(incident, List.of(new RuleCount("hoppers", 52, 32)));
        assertEquals(
                "Chunk 7 -22\nOver the limit: hoppers 52/32\nActions: removed 8 hoppers, removed 4 hoppers",
                line.parts().get(1).hover());
    }

    @Test
    void fallsBackToTheChunkWithoutAPosition() {
        Incident incident = registry.update("minecraft:the_nether", ChunkKeys.pack(-1, 3), 0, 33, 0);
        AlertLine line = AlertMessages.incident(incident, List.of(new RuleCount("hoppers", 33, 32)));
        assertEquals(
                "[Chunk Quota] #1 hoppers 33/32 at minecraft:the_nether chunk -1 3 [Teleport] [Show]", line.text());
        assertNull(line.parts().get(2).click());
        assertEquals(
                "[Chunk Quota] #1 hoppers 33/32 at minecraft:the_nether chunk -1 3",
                AlertMessages.consoleOpened(incident));
    }

    @Test
    void buildsThePlayerMessageAfterTheName() {
        assertEquals("Hopper limit reached in this chunk (32)", "Hopper" + AlertMessages.limitReached(32));
    }

    @Test
    void buildsTheConsoleLines() {
        Incident incident = fourth();
        assertEquals(
                "[Chunk Quota] #4 hoppers 52/32 at minecraft:overworld 120 64 -340, chunk 7 -22",
                AlertMessages.consoleOpened(incident));
        registry.update("minecraft:overworld", ChunkKeys.pack(7, -22), 0, 30, 10);
        assertEquals(
                "[Chunk Quota] #4 hoppers closed at 30/32 in minecraft:overworld chunk 7 -22",
                AlertMessages.consoleClosed(incident));
    }

    @Test
    void buildsTheFoldedLine() {
        assertEquals(
                "[Chunk Quota] 7 more incidents, see /chunkquota list",
                AlertMessages.folded(7).text());
        assertEquals(
                "[Chunk Quota] 1 more incident, see /chunkquota list",
                AlertMessages.folded(1).text());
        assertEquals(
                new Click(ClickAction.RUN_COMMAND, "/chunkquota list"),
                AlertMessages.folded(3).parts().get(1).click());
    }
}
