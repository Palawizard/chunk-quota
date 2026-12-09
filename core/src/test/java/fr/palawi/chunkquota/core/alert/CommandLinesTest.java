package fr.palawi.chunkquota.core.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import fr.palawi.chunkquota.core.alert.AlertLine.Click;
import fr.palawi.chunkquota.core.alert.AlertLine.ClickAction;
import fr.palawi.chunkquota.core.alert.AlertLine.Color;
import fr.palawi.chunkquota.core.alert.AlertMessages.RuleCount;
import fr.palawi.chunkquota.core.config.Json;
import fr.palawi.chunkquota.core.count.ChunkKeys;
import fr.palawi.chunkquota.core.incident.Incident;
import fr.palawi.chunkquota.core.incident.IncidentRegistry;
import fr.palawi.chunkquota.core.incident.Position;
import fr.palawi.chunkquota.core.rules.RuleSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class CommandLinesTest {
    private final IncidentRegistry registry = new IncidentRegistry(rules(), 200, 0);

    private static RuleSet rules() {
        try {
            return RuleSet.read(Json.parse("""
                            [{"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 32}]
                            """), "rules");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private List<Incident> incidents(int count) {
        for (int i = 0; i < count; i++) {
            Incident incident = registry.update("minecraft:overworld", ChunkKeys.pack(i, 0), 0, 40, i);
            incident.position(new Position(i * 16, 64, 3));
        }
        return registry.newestFirst();
    }

    private static List<String> texts(List<AlertLine> lines) {
        return lines.stream().map(AlertLine::text).toList();
    }

    @Test
    void statusSaysTheConfigStateCountsAndIncidents() {
        assertEquals(
                List.of(
                        "[Chunk Quota] Chunk Quota 0.1.0, config ok",
                        "7 rules, 120 loaded chunks counted",
                        "2 open, 5 kept incidents, see /chunkquota list"),
                texts(CommandLines.status("0.1.0", null, null, List.of(), 7, 120, 2, 5)));
        List<AlertLine> broken =
                CommandLines.status("0.1.0", "rules[0].limit: expected a whole number", null, List.of(), 7, 0, 0, 0);
        assertEquals(
                "[Chunk Quota] Chunk Quota 0.1.0, config error, defaults in use: rules[0].limit: expected a whole number",
                broken.get(0).text());
        assertEquals(
                new Click(ClickAction.RUN_COMMAND, "/chunkquota list"),
                broken.get(2).parts().get(0).click());
    }

    @Test
    void statusSaysALastReloadFailed() {
        assertEquals(
                "[Chunk Quota] Chunk Quota 0.1.0, config ok; last reload failed, config in use kept: rules must be a list of rules",
                CommandLines.status("0.1.0", null, "rules must be a list of rules", List.of(), 7, 120, 2, 5)
                        .get(0)
                        .text());
    }

    @Test
    void statusNamesTheTargetsThatMatchNothing() {
        assertEquals(
                "[Chunk Quota] Chunk Quota 0.1.0, config ok; 2 targets match nothing: hoppers minecraft:hoppers,"
                        + " cows #minecraft:cowz",
                CommandLines.status(
                                "0.1.0",
                                null,
                                null,
                                List.of("hoppers minecraft:hoppers", "cows #minecraft:cowz"),
                                7,
                                120,
                                2,
                                5)
                        .get(0)
                        .text());
        assertEquals(
                "1 target matches nothing: hoppers minecraft:hoppers",
                CommandLines.unknownTargetsText(List.of("hoppers minecraft:hoppers")));
    }

    @Test
    void listShowsTenIncidentsAPageNewestFirst() {
        List<Incident> all = incidents(12);
        registry.update("minecraft:overworld", ChunkKeys.pack(0, 0), 0, 1, 50);
        registry.tick(50, incident -> {});
        List<AlertLine> first = CommandLines.list(all, 1);
        assertEquals(11, first.size());
        assertEquals(
                "[Chunk Quota] Incidents, page 1/2 (12 kept, 11 open)",
                first.get(0).text());
        assertEquals(
                "#12 hoppers 40/32 at minecraft:overworld 176 64 3, open [Teleport]",
                first.get(1).text());
        assertEquals(
                new Click(ClickAction.COPY_TO_CLIPBOARD, "176 64 3"),
                first.get(1).parts().get(1).click());
        assertEquals(
                new Click(ClickAction.RUN_COMMAND, "/chunkquota tp 12"),
                first.get(1).parts().get(3).click());
        assertEquals(
                List.of(
                        "[Chunk Quota] Incidents, page 2/2 (12 kept, 11 open)",
                        "#2 hoppers 40/32 at minecraft:overworld 16 64 3, open [Teleport]",
                        "#1 hoppers 1/32 at minecraft:overworld 0 64 3, closed [Teleport]"),
                texts(CommandLines.list(all, 2)));
        assertEquals(List.of("[Chunk Quota] No page 3, pages 1 to 2"), texts(CommandLines.list(all, 3)));
        assertEquals(List.of("[Chunk Quota] No incident"), texts(CommandLines.list(List.of(), 1)));
    }

    @Test
    void hereListsTheRulesHighestRatioFirstAndColoursThoseOver() {
        List<AlertLine> lines = CommandLines.here(
                "minecraft:overworld",
                ChunkKeys.pack(7, -22),
                List.of(new RuleCount("villagers", 4, 40), new RuleCount("hoppers", 52, 32)));
        assertEquals(
                List.of("[Chunk Quota] Chunk 7 -22 in minecraft:overworld", "hoppers 52/32", "villagers 4/40"),
                texts(lines));
        assertEquals(Color.GOLD, lines.get(1).parts().get(0).color());
        assertEquals(Color.WHITE, lines.get(2).parts().get(0).color());
        assertEquals(
                List.of("[Chunk Quota] Chunk 0 0 in minecraft:the_end: no rule applies here"),
                texts(CommandLines.here("minecraft:the_end", ChunkKeys.pack(0, 0), List.of())));
    }

    @Test
    void hereSortsAZeroOfALimitOfZeroAsTheLowestRatio() {
        List<RuleCount> counts =
                List.of(new RuleCount("unused", 0, 0), new RuleCount("cows", 1, 40), new RuleCount("banned", 1, 0));
        assertEquals(
                List.of("banned 1/0", "cows 1/40", "unused 0/0"),
                texts(CommandLines.here("minecraft:overworld", ChunkKeys.pack(0, 0), counts))
                        .subList(1, 4));
    }

    @Test
    void topGivesEachChunkATeleportButton() {
        List<AlertLine> lines = CommandLines.top(
                "hoppers",
                List.of(new CommandLines.TopLine(
                        "minecraft:overworld", ChunkKeys.pack(7, -22), "hoppers", 52, 32, "/chunkquota tp 4")));
        assertEquals(
                List.of(
                        "[Chunk Quota] Top chunks for hoppers",
                        "minecraft:overworld chunk 7 -22: hoppers 52/32 [Teleport]"),
                texts(lines));
        assertEquals(
                new Click(ClickAction.RUN_COMMAND, "/chunkquota tp 4"),
                lines.get(1).parts().get(1).click());
        assertEquals(
                List.of("[Chunk Quota] Top chunks for every rule: nothing counted"),
                texts(CommandLines.top(null, List.of())));
    }

    @Test
    void shortAnswers() {
        Incident incident = incidents(1).get(0);
        assertEquals("No incident #9", CommandLines.noIncident(9).text());
        assertEquals(
                "Teleported to incident #1 at minecraft:overworld 0 64 3",
                CommandLines.teleported(incident).text());
        assertEquals("[Chunk Quota] Alerts off", CommandLines.alerts(false).text());
        assertEquals(
                List.of("[Chunk Quota] Config reloaded: 1 rule"), texts(CommandLines.reloaded(1, 0, false, List.of())));
        assertEquals(
                List.of("[Chunk Quota] Config reloaded: 2 rules, 1 incident closed by the new config"),
                texts(CommandLines.reloaded(2, 1, false, List.of())));
        assertEquals(
                List.of("[Chunk Quota] Config file missing, defaults written and reloaded: 3 rules, 2 incidents"
                        + " closed by the new config"),
                texts(CommandLines.reloaded(3, 2, true, List.of())));
        assertEquals(
                List.of(
                        "[Chunk Quota] Config reloaded: 2 rules",
                        "1 target matches nothing: hoppers minecraft:hoppers"),
                texts(CommandLines.reloaded(2, 0, false, List.of("hoppers minecraft:hoppers"))));
        assertEquals(
                "Incident #1 is in minecraft:overworld, which is not loaded",
                CommandLines.dimensionNotLoaded(incident).text());
        assertEquals(
                "[Chunk Quota] Config error, previous config kept: rules: expected a list",
                CommandLines.reloadFailed("rules: expected a list").text());
        assertEquals("No rule named cows", CommandLines.unknownRule("cows").text());
        assertNull(CommandLines.noIncident(9).parts().get(0).click());
    }
}
