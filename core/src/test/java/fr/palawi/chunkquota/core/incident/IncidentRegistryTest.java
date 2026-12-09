package fr.palawi.chunkquota.core.incident;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.palawi.chunkquota.core.config.Json;
import fr.palawi.chunkquota.core.config.JsonException;
import fr.palawi.chunkquota.core.count.ChunkKeys;
import fr.palawi.chunkquota.core.rules.RuleSet;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class IncidentRegistryTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";
    private static final long CHUNK = ChunkKeys.pack(7, -22);
    private static final long OTHER = ChunkKeys.pack(8, -22);
    private static final int HOPPERS = 0;
    private static final int COWS = 1;
    private static final int CLOSE_AFTER = 1200;

    static RuleSet rules() {
        try {
            return RuleSet.read(Json.parse("""
                            [{"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 32},
                             {"name": "cows", "kind": "entities", "targets": ["minecraft:cow"], "limit": 30}]
                            """), "rules");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static RuleSet rulesWithHopperLimit(int limit) throws JsonException {
        return RuleSet.read(Json.parse("""
                [{"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": %d},
                 {"name": "cows", "kind": "entities", "targets": ["minecraft:cow"], "limit": 30}]
                """.formatted(limit)), "rules");
    }

    private final IncidentRegistry registry = new IncidentRegistry(rules(), 200, CLOSE_AFTER);
    private final List<Incident> closed = new ArrayList<>();

    private void tick(long tick) {
        registry.tick(tick, closed::add);
    }

    @Test
    void opensOverTheLimitOnly() {
        assertNull(registry.update(OVERWORLD, CHUNK, HOPPERS, 32, 0));
        Incident incident = registry.update(OVERWORLD, CHUNK, HOPPERS, 33, 5);
        assertNotNull(incident);
        assertEquals(1, incident.id());
        assertEquals(OVERWORLD, incident.dimension());
        assertEquals(CHUNK, incident.chunk());
        assertEquals("hoppers", incident.ruleName());
        assertEquals(32, incident.limit());
        assertEquals(33, incident.count());
        assertEquals(5, incident.openedTick());
        assertTrue(incident.open());
        assertNull(incident.position());
    }

    @Test
    void keepsOneIncidentPerChunkAndRule() {
        Incident first = registry.update(OVERWORLD, CHUNK, HOPPERS, 40, 0);
        assertNull(registry.update(OVERWORLD, CHUNK, HOPPERS, 52, 1));
        assertEquals(52, first.count());
        assertEquals(2, registry.update(OVERWORLD, CHUNK, COWS, 31, 2).id());
        assertEquals(3, registry.update(OVERWORLD, OTHER, HOPPERS, 33, 3).id());
        assertEquals(4, registry.update(NETHER, CHUNK, HOPPERS, 33, 4).id());
        assertEquals(4, registry.openCount());
    }

    @Test
    void closesAfterStayingAtOrUnderTheLimit() {
        Incident incident = registry.update(OVERWORLD, CHUNK, HOPPERS, 40, 0);
        registry.update(OVERWORLD, CHUNK, HOPPERS, 32, 100);
        tick(100 + CLOSE_AFTER - 1);
        assertTrue(incident.open());
        tick(100 + CLOSE_AFTER);
        assertFalse(incident.open());
        assertEquals(100 + CLOSE_AFTER, incident.closedTick());
        assertEquals(List.of(incident), closed);
        assertEquals(32, incident.count());
    }

    @Test
    void goingOverAgainRestartsTheCountdown() {
        Incident incident = registry.update(OVERWORLD, CHUNK, COWS, 31, 0);
        // A cow crossing the border back and forth at the limit.
        for (int tick = 10; tick < 5000; tick += 20) {
            registry.update(OVERWORLD, CHUNK, COWS, 30, tick);
            tick(tick);
            registry.update(OVERWORLD, CHUNK, COWS, 31, tick + 10);
            tick(tick + 10);
        }
        assertTrue(incident.open());
        assertEquals(1, registry.newestFirst().size());
    }

    @Test
    void staysOpenWhileTheChunkIsUnloaded() {
        Incident incident = registry.update(OVERWORLD, CHUNK, HOPPERS, 40, 0);
        registry.update(OVERWORLD, CHUNK, HOPPERS, 10, 100);
        registry.unloaded(OVERWORLD, CHUNK);
        tick(100 + 10 * CLOSE_AFTER);
        assertTrue(incident.open());
        // Loaded again, still over: no new incident.
        registry.loaded(OVERWORLD, CHUNK);
        assertNull(registry.update(OVERWORLD, CHUNK, HOPPERS, 40, 20000));
        assertEquals(1, registry.newestFirst().size());
        // Loaded again under the limit: the countdown starts at the load.
        registry.update(OVERWORLD, CHUNK, HOPPERS, 0, 30000);
        tick(30000 + CLOSE_AFTER);
        assertFalse(incident.open());
    }

    @Test
    void opensANewIncidentAfterAClose() {
        Incident first = registry.update(OVERWORLD, CHUNK, HOPPERS, 40, 0);
        registry.update(OVERWORLD, CHUNK, HOPPERS, 0, 1);
        tick(1 + CLOSE_AFTER);
        Incident second = registry.update(OVERWORLD, CHUNK, HOPPERS, 40, 2000);
        assertNotNull(second);
        assertEquals(2, second.id());
        assertFalse(first.open());
        assertEquals(List.of(second, first), registry.newestFirst());
    }

    @Test
    void dropsTheOldestClosedIncidentFirst() {
        IncidentRegistry small = new IncidentRegistry(rules(), 3, 0);
        Incident a = small.update(OVERWORLD, ChunkKeys.pack(0, 0), HOPPERS, 40, 0);
        Incident b = small.update(OVERWORLD, ChunkKeys.pack(1, 0), HOPPERS, 40, 0);
        Incident c = small.update(OVERWORLD, ChunkKeys.pack(2, 0), HOPPERS, 40, 0);
        small.update(OVERWORLD, ChunkKeys.pack(1, 0), HOPPERS, 0, 1);
        small.tick(1, i -> {});
        assertFalse(b.open());
        Incident d = small.update(OVERWORLD, ChunkKeys.pack(3, 0), HOPPERS, 40, 2);
        assertEquals(List.of(d, c, a), small.newestFirst());
        assertNull(small.get(b.id()));
        assertEquals(a, small.get(a.id()));
    }

    @Test
    void dropsByOpeningOrderNotClosingOrder() {
        IncidentRegistry small = new IncidentRegistry(rules(), 2, 0);
        Incident older = small.update(OVERWORLD, ChunkKeys.pack(0, 0), HOPPERS, 40, 0);
        Incident newer = small.update(OVERWORLD, ChunkKeys.pack(1, 0), HOPPERS, 40, 1);
        small.update(OVERWORLD, ChunkKeys.pack(1, 0), HOPPERS, 0, 2);
        small.tick(2, i -> {});
        small.update(OVERWORLD, ChunkKeys.pack(0, 0), HOPPERS, 0, 3);
        small.tick(3, i -> {});
        assertFalse(older.open());
        assertFalse(newer.open());
        Incident third = small.update(OVERWORLD, ChunkKeys.pack(2, 0), HOPPERS, 40, 4);
        assertEquals(List.of(third, newer), small.newestFirst());
    }

    @Test
    void neverDropsAnOpenIncident() {
        IncidentRegistry small = new IncidentRegistry(rules(), 2, 0);
        Incident a = small.update(OVERWORLD, ChunkKeys.pack(0, 0), HOPPERS, 40, 0);
        small.update(OVERWORLD, ChunkKeys.pack(1, 0), HOPPERS, 40, 0);
        small.update(OVERWORLD, ChunkKeys.pack(2, 0), HOPPERS, 40, 0);
        assertEquals(a, small.get(a.id()));
        assertEquals(3, small.openCount());
        // Still over: the same incident, no new one.
        assertNull(small.update(OVERWORLD, ChunkKeys.pack(0, 0), HOPPERS, 41, 1));
        // Once some close, the list goes back to the last two.
        small.update(OVERWORLD, ChunkKeys.pack(0, 0), HOPPERS, 0, 2);
        small.update(OVERWORLD, ChunkKeys.pack(1, 0), HOPPERS, 0, 2);
        List<Incident> closedNow = new ArrayList<>();
        small.tick(2, closedNow::add);
        assertEquals(2, closedNow.size());
        assertEquals(
                List.of(3, 2), small.newestFirst().stream().map(Incident::id).toList());
    }

    @Test
    void ignoresTheCountsOfAnUnloadedChunk() {
        Incident incident = registry.update(OVERWORLD, CHUNK, HOPPERS, 40, 0);
        registry.unloaded(OVERWORLD, CHUNK);
        // The entities of an unload leave the count before the chunk is gone.
        registry.update(OVERWORLD, CHUNK, HOPPERS, 0, 5);
        tick(5 + 10 * CLOSE_AFTER);
        assertTrue(incident.open());
        assertEquals(40, incident.count());
        registry.loaded(OVERWORLD, CHUNK);
        registry.update(OVERWORLD, CHUNK, HOPPERS, 0, 20000);
        tick(20000 + CLOSE_AFTER);
        assertFalse(incident.open());
    }

    @Test
    void theCountdownKeepsItsStartWhileUnderTheLimit() {
        Incident incident = registry.update(OVERWORLD, CHUNK, HOPPERS, 40, 0);
        registry.update(OVERWORLD, CHUNK, HOPPERS, 32, 100);
        registry.update(OVERWORLD, CHUNK, HOPPERS, 31, 500);
        registry.update(OVERWORLD, CHUNK, HOPPERS, 30, 900);
        tick(100 + CLOSE_AFTER);
        assertFalse(incident.open());
        assertEquals(100 + CLOSE_AFTER, incident.closedTick());
    }

    @Test
    void answersNullForAnUnknownId() {
        assertNull(registry.get(1));
        registry.update(OVERWORLD, CHUNK, HOPPERS, 40, 0);
        assertNull(registry.get(2));
    }

    @Test
    void recordsPositionAndActions() {
        Incident incident = registry.update(OVERWORLD, CHUNK, HOPPERS, 40, 0);
        incident.position(new Position(120, 64, -340));
        incident.addAction("removed 8 hoppers");
        assertEquals("120 64 -340", incident.position().toString());
        assertEquals(List.of("removed 8 hoppers"), incident.actions());
    }

    private static RuleSet reloadedRules() {
        try {
            return RuleSet.read(Json.parse("""
                            [{"name": "chests", "kind": "blocks", "targets": ["minecraft:chest"], "limit": 4},
                             {"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 40},
                             {"name": "cows", "kind": "blocks", "targets": ["minecraft:cow_spawn_egg"], "limit": 1}]
                            """), "rules");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void aReloadKeepsTheIncidentsOfARuleByName() {
        Incident hoppers = registry.update(OVERWORLD, CHUNK, HOPPERS, 33, 0);
        IncidentRegistry next = registry.reloaded(reloadedRules(), List.of(), 200, CLOSE_AFTER, 10, closed::add);
        assertTrue(hoppers.open());
        assertEquals(1, hoppers.rule());
        assertEquals(40, hoppers.limit());
        assertSame(hoppers, next.get(hoppers.id()));
        assertNull(next.update(OVERWORLD, CHUNK, 1, 41, 20));
        assertEquals(41, hoppers.count());
        next.update(OVERWORLD, CHUNK, 1, 40, 30);
        next.tick(30 + CLOSE_AFTER, closed::add);
        assertEquals(List.of(hoppers), closed);
        assertEquals(2, next.update(OVERWORLD, CHUNK, 0, 5, 40).id());
    }

    @Test
    void aReloadClosesTheIncidentsOfARuleGoneOrOfAnotherKind() {
        Incident cows = registry.update(OVERWORLD, CHUNK, COWS, 31, 0);
        IncidentRegistry next = registry.reloaded(reloadedRules(), List.of(), 200, CLOSE_AFTER, 10, closed::add);
        assertFalse(cows.open());
        assertEquals(10, cows.closedTick());
        assertEquals(List.of(cows), closed);
        assertEquals(0, next.openCount());
        assertSame(cows, next.get(cows.id()));
    }

    @Test
    void aReloadClosesTheIncidentsOfARuleRemoved() throws Exception {
        Incident cows = registry.update(OVERWORLD, CHUNK, COWS, 31, 0);
        RuleSet hoppersOnly = RuleSet.read(Json.parse("""
                [{"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 32}]
                """), "rules");
        IncidentRegistry next = registry.reloaded(hoppersOnly, List.of(), 200, CLOSE_AFTER, 10, closed::add);
        assertFalse(cows.open());
        assertEquals(10, cows.closedTick());
        assertEquals(List.of(cows), closed);
        assertEquals(0, next.openCount());
    }

    @Test
    void aReloadClosesTheIncidentsOfADimensionTheRuleNoLongerCountsIn() throws Exception {
        Incident overworld = registry.update(OVERWORLD, CHUNK, HOPPERS, 33, 0);
        Incident nether = registry.update(NETHER, CHUNK, HOPPERS, 33, 0);
        RuleSet netherOnly = RuleSet.read(Json.parse("""
                [{"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 32,
                  "dimensions": ["minecraft:the_nether"]}]
                """), "rules");
        IncidentRegistry next = registry.reloaded(netherOnly, List.of(), 200, CLOSE_AFTER, 10, closed::add);
        assertFalse(overworld.open());
        assertTrue(nether.open());
        next.reloaded(netherOnly, List.of(NETHER), 200, CLOSE_AFTER, 20, closed::add);
        assertFalse(nether.open());
        assertEquals(List.of(overworld, nether), closed);
    }

    @Test
    void aReloadStartsOrStopsTheCloseCountdownAgainstTheNewLimit() throws JsonException {
        Incident hoppers = registry.update(OVERWORLD, CHUNK, HOPPERS, 33, 0);
        registry.update(OVERWORLD, CHUNK, HOPPERS, 30, 100);
        RuleSet lower = rulesWithHopperLimit(20);
        IncidentRegistry next = registry.reloaded(lower, List.of(), 200, 10, 110, closed::add);
        next.tick(100 + CLOSE_AFTER, closed::add);
        assertTrue(hoppers.open(), "30 is over the new limit of 20");

        IncidentRegistry raised = next.reloaded(rulesWithHopperLimit(40), List.of(), 200, 10, 200, closed::add);
        raised.tick(209, closed::add);
        assertTrue(hoppers.open());
        raised.tick(210, closed::add);
        assertFalse(hoppers.open(), "30 is under the new limit of 40 since the reload");
    }

    @Test
    void aReloadThatRaisesTheLimitOfAnUnloadedChunkStartsNoCountdown() throws JsonException {
        Incident hoppers = registry.update(OVERWORLD, CHUNK, HOPPERS, 33, 0);
        registry.unloaded(OVERWORLD, CHUNK);
        IncidentRegistry raised = registry.reloaded(rulesWithHopperLimit(40), List.of(), 200, 10, 100, closed::add);
        raised.tick(100 + 10 * CLOSE_AFTER, closed::add);
        assertTrue(hoppers.open(), "the chunk is unloaded, so its count is not known");
        raised.loaded(OVERWORLD, CHUNK);
        raised.update(OVERWORLD, CHUNK, HOPPERS, 33, 20_000);
        raised.tick(20_009, closed::add);
        assertTrue(hoppers.open());
        raised.tick(20_010, closed::add);
        assertFalse(hoppers.open(), "33 is under the new limit of 40 once the chunk is back");
    }

    @Test
    void findsTheOpenIncidentOfARuleInAChunk() {
        Incident hoppers = registry.update(OVERWORLD, CHUNK, HOPPERS, 33, 0);
        assertSame(hoppers, registry.openIncident(OVERWORLD, CHUNK, HOPPERS));
        assertNull(registry.openIncident(OVERWORLD, CHUNK, COWS));
        assertNull(registry.openIncident(NETHER, CHUNK, HOPPERS));
        registry.update(OVERWORLD, CHUNK, HOPPERS, 0, 1);
        tick(1 + CLOSE_AFTER);
        assertNull(registry.openIncident(OVERWORLD, CHUNK, HOPPERS));
    }
}
