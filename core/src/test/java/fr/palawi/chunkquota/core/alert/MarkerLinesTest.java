package fr.palawi.chunkquota.core.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;

import fr.palawi.chunkquota.core.alert.AlertLine.Click;
import fr.palawi.chunkquota.core.alert.AlertLine.ClickAction;
import fr.palawi.chunkquota.core.config.Json;
import fr.palawi.chunkquota.core.count.ChunkKeys;
import fr.palawi.chunkquota.core.incident.Incident;
import fr.palawi.chunkquota.core.incident.IncidentRegistry;
import fr.palawi.chunkquota.core.rules.RuleSet;
import org.junit.jupiter.api.Test;

class MarkerLinesTest {
    private final Incident incident =
            new IncidentRegistry(rules(), 200, 0).update("minecraft:the_nether", ChunkKeys.pack(7, -22), 0, 40, 0);

    private static RuleSet rules() {
        try {
            return RuleSet.read(Json.parse("""
                            [{"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 32}]
                            """), "rules");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void theAnswerOfShowSaysHowManyOfWhatAndForHowLong() {
        AlertLine line = MarkerLines.shown(incident, 16, 41, 60);
        assertEquals("[Chunk Quota] Showing 16 of 41 hoppers of incident #1 for 60 s [Hide]", line.text());
        assertEquals(
                new Click(ClickAction.RUN_COMMAND, "/chunkquota show off"),
                line.parts().get(2).click());
    }

    @Test
    void theAnswersThatShowNothingOfferTheTeleport() {
        AlertLine elsewhere = MarkerLines.otherDimension(incident);
        assertEquals(
                "Incident #1 is in minecraft:the_nether, markers show in your dimension only [Teleport]",
                elsewhere.text());
        assertEquals(
                new Click(ClickAction.RUN_COMMAND, "/chunkquota tp 1"),
                elsewhere.parts().get(1).click());
        assertEquals(
                "The chunk 7 -22 of incident #1 is not loaded [Teleport]",
                MarkerLines.chunkNotLoaded(incident).text());
        assertEquals(
                "Incident #1: hoppers counts nothing in chunk 7 -22 now",
                MarkerLines.nothingCounted(incident).text());
    }

    @Test
    void showOffSaysWhetherThereWereMarkers() {
        assertEquals("[Chunk Quota] Markers removed", MarkerLines.removed(true).text());
        assertEquals(
                "[Chunk Quota] No markers to remove", MarkerLines.removed(false).text());
    }

    @Test
    void theLabelGivesTheCountNow() {
        assertEquals("#1 hoppers 33/24", MarkerLines.label(incident, 33, 24));
        assertEquals(
                "Incident #1: the config has no rule named hoppers now",
                MarkerLines.ruleGone(incident).text());
    }
}
