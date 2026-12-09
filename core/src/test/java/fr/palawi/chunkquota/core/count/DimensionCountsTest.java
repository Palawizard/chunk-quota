package fr.palawi.chunkquota.core.count;

import static fr.palawi.chunkquota.core.rules.GameFacts.entity;
import static fr.palawi.chunkquota.core.rules.GameFacts.state;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import fr.palawi.chunkquota.core.config.Json;
import fr.palawi.chunkquota.core.config.JsonException;
import fr.palawi.chunkquota.core.incident.Incident;
import fr.palawi.chunkquota.core.incident.IncidentRegistry;
import fr.palawi.chunkquota.core.incident.Position;
import fr.palawi.chunkquota.core.rules.GameFacts;
import fr.palawi.chunkquota.core.rules.RuleKind;
import fr.palawi.chunkquota.core.rules.RuleSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DimensionCountsTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";
    private static final int CLOSE_AFTER = 20;
    private static final long CHUNK = ChunkKeys.pack(3, -2);
    private static final long NEXT_CHUNK = ChunkKeys.pack(4, -2);

    private final RuleSet rules = rules();
    private final int hoppers = rules.indexOf("hoppers");
    private final int blockEntities = rules.indexOf("block-entities");
    private final int netherHoppers = rules.indexOf("nether-hoppers");
    private final int cows = rules.indexOf("cows");
    private final IncidentRegistry incidents = new IncidentRegistry(rules, 200, CLOSE_AFTER);
    private final List<Incident> opened = new ArrayList<>();
    private final GameFacts.Facts facts = new GameFacts.Facts();
    private final ChunkCounter<GameFacts.Type, GameFacts.Type> counter = new ChunkCounter<>(
            rules,
            rules.matcher(RuleKind.BLOCKS, facts),
            rules.matcher(RuleKind.ENTITIES, facts),
            incidents,
            List.of("minecraft:the_end"),
            opened::add);
    private final DimensionCounts<GameFacts.Type, GameFacts.Type> overworld = counter.dimension(OVERWORLD);

    private static RuleSet rules() {
        try {
            return RuleSet.read(Json.parse("""
                            [
                              {"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 2},
                              {"name": "cows", "kind": "entities", "targets": ["minecraft:cow"], "limit": 2},
                              {"name": "block-entities", "kind": "blocks", "targets": ["block_entities"], "limit": 100},
                              {"name": "nether-hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 1, "dimensions": ["minecraft:the_nether"]}
                            ]
                            """), "rules");
        } catch (JsonException e) {
            throw new IllegalStateException(e);
        }
    }

    private int[] hopper(DimensionCounts<GameFacts.Type, GameFacts.Type> dimension) {
        return dimension.blockRules(state("minecraft:hopper[enabled=true,facing=down]"));
    }

    private int[] stone() {
        return overworld.blockRules(state("minecraft:stone"));
    }

    private int[] cow() {
        return overworld.entityRules(entity("cow"));
    }

    private int[] counts(int... perRule) {
        assertEquals(rules.size(), perRule.length);
        return perRule;
    }

    @Test
    void aBlockCountsForEveryRuleItMatchesThatAppliesInTheDimension() {
        assertArrayEquals(new int[] {hoppers, blockEntities}, hopper(overworld));
        assertArrayEquals(new int[] {hoppers, blockEntities, netherHoppers}, hopper(counter.dimension(NETHER)));
        assertArrayEquals(new int[0], stone());
        assertSame(hopper(overworld), hopper(overworld));
    }

    @Test
    void anIgnoredDimensionCountsNothing() {
        DimensionCounts<GameFacts.Type, GameFacts.Type> end = counter.dimension("minecraft:the_end");
        assertTrue(end.ignored());
        assertArrayEquals(new int[0], hopper(end));
        assertArrayEquals(new int[0], end.entityRules(entity("cow")));
        end.chunkLoaded(CHUNK, counts(5, 0, 5, 5), 0);
        assertTrue(end.loaded(CHUNK));
        assertEquals(0, end.count(CHUNK, hoppers));
        assertEquals(List.of(), opened);
    }

    @Test
    void blockCountsStartAtLoadThenFollowChangesUntilUnload() {
        overworld.chunkLoaded(CHUNK, counts(1, 0, 3, 1), 0);
        assertEquals(1, overworld.count(CHUNK, hoppers));
        assertEquals(3, overworld.count(CHUNK, blockEntities));
        assertEquals(0, overworld.count(CHUNK, netherHoppers));

        overworld.blockChanged(CHUNK, stone(), hopper(overworld), 50, 64, -30, 1);
        assertEquals(2, overworld.count(CHUNK, hoppers));
        overworld.blockChanged(CHUNK, hopper(overworld), stone(), 50, 64, -30, 2);
        assertEquals(1, overworld.count(CHUNK, hoppers));
        assertEquals(3, overworld.count(CHUNK, blockEntities));

        overworld.chunkUnloaded(CHUNK);
        assertFalse(overworld.loaded(CHUNK));
        assertEquals(0, overworld.count(CHUNK, hoppers));
        overworld.blockChanged(CHUNK, stone(), hopper(overworld), 50, 64, -30, 3);
        assertEquals(0, overworld.count(CHUNK, hoppers));
    }

    @Test
    void theBlockThatCrossesTheLimitIsTheIncidentPosition() {
        overworld.chunkLoaded(CHUNK, counts(2, 0, 2, 0), 0);
        assertEquals(List.of(), opened);
        overworld.blockChanged(CHUNK, stone(), hopper(overworld), 50, 64, -30, 5);
        assertEquals(1, opened.size());
        Incident incident = opened.get(0);
        assertEquals(hoppers, incident.rule());
        assertEquals(3, incident.count());
        assertEquals(new Position(50, 64, -30), incident.position());
        assertEquals(OVERWORLD, incident.dimension());
        assertEquals(CHUNK, incident.chunk());
    }

    @Test
    void aChunkThatLoadsOverTheLimitOpensAnIncidentWithoutPosition() {
        overworld.chunkLoaded(CHUNK, counts(4, 0, 4, 0), 0);
        assertEquals(1, opened.size());
        assertNull(opened.get(0).position());
    }

    @Test
    void aChunkUnloadedAndLoadedAgainOverTheLimitKeepsItsIncident() {
        overworld.chunkLoaded(CHUNK, counts(4, 0, 4, 0), 0);
        overworld.chunkUnloaded(CHUNK);
        incidents.tick(1000, closed -> {});
        overworld.chunkLoaded(CHUNK, counts(4, 0, 4, 0), 1000);
        assertEquals(1, opened.size());
        assertTrue(opened.get(0).open());
    }

    @Test
    void entityCountsFollowAddsMovesAndRemovals() {
        overworld.entityAdded(CHUNK, cow(), 50, 70, -30, 0);
        overworld.entityAdded(CHUNK, cow(), 51, 70, -30, 0);
        assertEquals(2, overworld.count(CHUNK, cows));
        overworld.entityMoved(CHUNK, NEXT_CHUNK, cow(), 64, 70, -30, 1);
        assertEquals(1, overworld.count(CHUNK, cows));
        assertEquals(1, overworld.count(NEXT_CHUNK, cows));
        overworld.entityRemoved(NEXT_CHUNK, cow(), false, 2);
        assertEquals(0, overworld.count(NEXT_CHUNK, cows));
        assertEquals(List.of(), opened);
    }

    @Test
    void theEntityThatCrossesTheLimitIsTheIncidentPosition() {
        overworld.entityAdded(NEXT_CHUNK, cow(), 64, 70, -30, 0);
        overworld.entityAdded(NEXT_CHUNK, cow(), 65, 70, -30, 0);
        overworld.entityAdded(CHUNK, cow(), 50, 70, -30, 0);
        overworld.entityMoved(CHUNK, NEXT_CHUNK, cow(), 66, 71, -29, 3);
        assertEquals(1, opened.size());
        assertEquals(new Position(66, 71, -29), opened.get(0).position());
        assertEquals(NEXT_CHUNK, opened.get(0).chunk());
    }

    @Test
    void entitiesThatUnloadLeaveTheCountsButKeepTheirIncidentOpen() {
        overworld.chunkLoaded(CHUNK, counts(0, 0, 0, 0), 0);
        for (int i = 0; i < 3; i++) {
            overworld.entityAdded(CHUNK, cow(), 50, 70, -30, 0);
        }
        Incident incident = opened.get(0);
        for (int i = 0; i < 3; i++) {
            overworld.entityRemoved(CHUNK, cow(), true, 10);
        }
        assertEquals(0, overworld.count(CHUNK, cows));
        incidents.tick(10 + CLOSE_AFTER * 10, closed -> {});
        assertTrue(incident.open());
        assertEquals(3, incident.count());
    }

    @Test
    void entitiesThatDieLetTheirIncidentClose() {
        for (int i = 0; i < 3; i++) {
            overworld.entityAdded(CHUNK, cow(), 50, 70, -30, 0);
        }
        Incident incident = opened.get(0);
        overworld.entityRemoved(CHUNK, cow(), false, 10);
        incidents.tick(10 + CLOSE_AFTER, closed -> {});
        assertFalse(incident.open());
    }

    @Test
    void aChunkLoadDoesNotGiveEntityCountsToTheIncidents() {
        overworld.chunkLoaded(CHUNK, counts(0, 0, 0, 0), 0);
        for (int i = 0; i < 3; i++) {
            overworld.entityAdded(CHUNK, cow(), 50, 70, -30, 0);
        }
        Incident incident = opened.get(0);
        overworld.chunkUnloaded(CHUNK);
        overworld.chunkLoaded(CHUNK, counts(0, 0, 0, 0), 100);
        incidents.tick(100 + CLOSE_AFTER * 10, closed -> {});
        assertTrue(incident.open());
        assertEquals(1, opened.size());
    }

    @Test
    void aRecountFixesDriftAndReportsWhetherThereWasAny() {
        overworld.chunkLoaded(CHUNK, counts(1, 0, 1, 0), 0);
        overworld.entityAdded(CHUNK, cow(), 50, 70, -30, 0);
        assertFalse(overworld.recounted(CHUNK, counts(1, 0, 1, 0), counts(0, 1, 0, 0), 10));
        assertTrue(overworld.recounted(CHUNK, counts(1, 0, 1, 0), counts(0, 0, 0, 0), 20));
        assertEquals(0, overworld.count(CHUNK, cows));
        assertTrue(overworld.recounted(CHUNK, counts(2, 0, 2, 0), null, 30));
        assertEquals(2, overworld.count(CHUNK, hoppers));
    }

    @Test
    void aRecountWithoutLoadedEntitiesKeepsTheEntityCounts() {
        overworld.chunkLoaded(CHUNK, counts(0, 0, 0, 0), 0);
        overworld.entityAdded(CHUNK, cow(), 50, 70, -30, 0);
        assertFalse(overworld.recounted(CHUNK, counts(0, 0, 0, 0), null, 10));
        assertEquals(1, overworld.count(CHUNK, cows));
    }

    @Test
    void aRecountOverTheLimitOpensAnIncidentWithoutPosition() {
        overworld.chunkLoaded(CHUNK, counts(0, 0, 0, 0), 0);
        overworld.recounted(CHUNK, counts(0, 0, 0, 0), counts(0, 5, 0, 0), 10);
        assertEquals(1, opened.size());
        assertEquals(cows, opened.get(0).rule());
        assertNull(opened.get(0).position());
    }

    @Test
    void aRecountOfAChunkNotLoadedDoesNothing() {
        assertFalse(overworld.recounted(CHUNK, counts(5, 0, 5, 0), counts(0, 5, 0, 0), 10));
        assertEquals(0, overworld.count(CHUNK, hoppers));
        assertEquals(List.of(), opened);
    }

    @Test
    void aReloadKeepsTheLoadedChunksAndTheBlockCountsOfTheRulesKeptAndTheEntitiesAreCountedAgain()
            throws JsonException {
        overworld.chunkLoaded(CHUNK, counts(2, 0, 2, 0), 0);
        overworld.entityAdded(CHUNK, cow(), 0, 70, 0, 0);
        RuleSet next = RuleSet.read(Json.parse("""
                        [
                          {"name": "cows", "kind": "entities", "targets": ["minecraft:cow"], "limit": 5},
                          {"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 9}
                        ]
                        """), "rules");
        List<Incident> openedAfter = new ArrayList<>();
        ChunkCounter<GameFacts.Type, GameFacts.Type> reloaded = counter.reloaded(
                next,
                next.matcher(RuleKind.BLOCKS, facts),
                next.matcher(RuleKind.ENTITIES, facts),
                incidents.reloaded(next, List.of(), 200, CLOSE_AFTER, 1, incident -> {}),
                List.of(),
                openedAfter::add);
        DimensionCounts<GameFacts.Type, GameFacts.Type> after = reloaded.dimension(OVERWORLD);
        assertTrue(after.loaded(CHUNK));
        assertEquals(0, after.count(CHUNK, 0), "the band counts the entities again");
        assertEquals(2, after.count(CHUNK, 1));
        after.entitiesCounted(CHUNK, new int[] {6, 99}, 2);
        assertEquals(6, after.count(CHUNK, 0));
        assertEquals(2, after.count(CHUNK, 1), "an entity count does not touch the block rules");
        assertEquals(1, openedAfter.size());
    }

    @Test
    void aBlockRuleKeptByNameWithOtherTargetsCountsFromZeroAndItsIncidentWaitsForTheRecount() throws JsonException {
        Incident incident = openHopperIncident();
        BlockReload reload = reloadHoppersToChests(counter, incidents, 1);
        assertEquals(0, reload.dimension().count(CHUNK, 0), "the hoppers counted before are no chests");
        placeTwoChests(reload.dimension(), 2);
        assertEquals(2, reload.dimension().count(CHUNK, 0));
        reload.incidents().tick(3 + CLOSE_AFTER, closed -> fail("closed before the recount: " + closed));
        assertTrue(incident.open(), "the rule is known by its name, so its incident stays open");
        assertEquals(3, incident.count(), "the incident keeps its count until the recount");

        reload.dimension().recounted(CHUNK, new int[] {2}, null, 4 + CLOSE_AFTER);
        assertEquals(2, incident.count());
        assertClosesAfterTheCountdown(reload.incidents(), incident, 4 + CLOSE_AFTER);
    }

    @Test
    void aSecondReloadBeforeTheRecountKeepsTheIncidentWaiting() throws JsonException {
        Incident incident = openHopperIncident();
        BlockReload first = reloadHoppersToChests(counter, incidents, 1);
        BlockReload second = reloadHoppersToChests(first.counter(), first.incidents(), 2);
        assertEquals(0, second.dimension().count(CHUNK, 0), "same targets as the first reload: still from zero");
        placeTwoChests(second.dimension(), 3);
        second.incidents().tick(4 + CLOSE_AFTER, closed -> fail("closed before the recount: " + closed));
        assertTrue(incident.open());
        assertEquals(3, incident.count());
    }

    @Test
    void aChunkLoadedAgainEndsTheWaitWithItsFullCount() throws JsonException {
        Incident incident = openHopperIncident();
        BlockReload reload = reloadHoppersToChests(counter, incidents, 1);
        reload.dimension().chunkUnloaded(CHUNK);
        reload.dimension().chunkLoaded(CHUNK, new int[] {2}, 2);
        assertEquals(2, incident.count());
        assertClosesAfterTheCountdown(reload.incidents(), incident, 2);
    }

    private Incident openHopperIncident() {
        overworld.chunkLoaded(CHUNK, counts(3, 0, 3, 0), 0);
        assertEquals(1, opened.size());
        return opened.get(0);
    }

    private record BlockReload(
            ChunkCounter<GameFacts.Type, GameFacts.Type> counter,
            IncidentRegistry incidents,
            DimensionCounts<GameFacts.Type, GameFacts.Type> dimension) {}

    /** Reloads to the hoppers rule alone, limit 2, now on chests. */
    private BlockReload reloadHoppersToChests(
            ChunkCounter<GameFacts.Type, GameFacts.Type> from, IncidentRegistry fromIncidents, long tick)
            throws JsonException {
        RuleSet next = RuleSet.read(Json.parse("""
                        [
                          {"name": "hoppers", "kind": "blocks", "targets": ["minecraft:chest"], "limit": 2}
                        ]
                        """), "rules");
        IncidentRegistry nextIncidents = fromIncidents.reloaded(
                next, List.of(), 200, CLOSE_AFTER, tick, closed -> fail("closed by the reload: " + closed));
        ChunkCounter<GameFacts.Type, GameFacts.Type> reloaded = from.reloaded(
                next,
                next.matcher(RuleKind.BLOCKS, facts),
                next.matcher(RuleKind.ENTITIES, facts),
                nextIncidents,
                List.of(),
                incident -> fail("opened " + incident));
        return new BlockReload(reloaded, nextIncidents, reloaded.dimension(OVERWORLD));
    }

    private void placeTwoChests(DimensionCounts<GameFacts.Type, GameFacts.Type> dimension, long tick) {
        int[] chest = dimension.blockRules(state("minecraft:chest[facing=north,type=single,waterlogged=false]"));
        dimension.blockChanged(CHUNK, new int[0], chest, 1, 70, 1, tick);
        dimension.blockChanged(CHUNK, new int[0], chest, 2, 70, 1, tick);
    }

    /** Two chests are not over the limit of 2: the incident closes once the countdown from {@code from} ends. */
    private static void assertClosesAfterTheCountdown(IncidentRegistry registry, Incident incident, long from) {
        List<Incident> closed = new ArrayList<>();
        registry.tick(from + CLOSE_AFTER, closed::add);
        assertEquals(List.of(incident), closed);
    }

    @Test
    void anOpenEntityIncidentKeptByAReloadStaysOpenOnceItsEntitiesAreCountedAgain() throws JsonException {
        Incident incident = openCowIncident();
        Reloaded reloaded = reloadCows("minecraft:cow");
        reloaded.dimension().entitiesCounted(CHUNK, new int[] {3, 0}, 2);
        reloaded.incidents().tick(2 + CLOSE_AFTER, closed -> fail("closed at 3/2"));
        assertTrue(incident.open());
        assertEquals(0, incident.rule());
        assertEquals(3, incident.count());
        assertEquals(List.of(), reloaded.opened());
    }

    @Test
    void anOpenEntityIncidentFollowsTheEntitiesCountedAgainWhenAReloadChangesItsTargets() throws JsonException {
        Incident incident = openCowIncident();
        Reloaded reloaded = reloadCows("minecraft:pig");
        reloaded.dimension().entitiesCounted(CHUNK, new int[] {0, 0}, 2);
        assertEquals(0, incident.count());
        List<Incident> closed = new ArrayList<>();
        reloaded.incidents().tick(2 + CLOSE_AFTER, closed::add);
        assertEquals(List.of(incident), closed);
        assertFalse(incident.open());
        assertEquals(List.of(), reloaded.opened());
    }

    private Incident openCowIncident() {
        overworld.chunkLoaded(CHUNK, counts(0, 0, 0, 0), 0);
        for (int i = 0; i < 3; i++) {
            overworld.entityAdded(CHUNK, cow(), i, 70, 0, 0);
        }
        assertEquals(1, opened.size());
        return opened.get(0);
    }

    private record Reloaded(
            DimensionCounts<GameFacts.Type, GameFacts.Type> dimension,
            IncidentRegistry incidents,
            List<Incident> opened) {}

    /** Reloads at tick 1 to a cows rule first, limit 2, on the given target, then hoppers. */
    private Reloaded reloadCows(String target) throws JsonException {
        RuleSet next = RuleSet.read(Json.parse("""
                        [
                          {"name": "cows", "kind": "entities", "targets": ["%s"], "limit": 2},
                          {"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 9}
                        ]
                        """.formatted(target)), "rules");
        IncidentRegistry nextIncidents = incidents.reloaded(next, List.of(), 200, CLOSE_AFTER, 1, closed -> {});
        List<Incident> openedAfter = new ArrayList<>();
        ChunkCounter<GameFacts.Type, GameFacts.Type> reloaded = counter.reloaded(
                next,
                next.matcher(RuleKind.BLOCKS, facts),
                next.matcher(RuleKind.ENTITIES, facts),
                nextIncidents,
                List.of(),
                openedAfter::add);
        return new Reloaded(reloaded.dimension(OVERWORLD), nextIncidents, openedAfter);
    }

    @Test
    void aReloadDropsTheCountsOfARuleThatNoLongerAppliesInTheDimension() throws JsonException {
        overworld.chunkLoaded(CHUNK, counts(2, 0, 2, 0), 0);
        RuleSet nether = RuleSet.read(Json.parse("""
                        [{"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 9,
                          "dimensions": ["minecraft:the_nether"]}]
                        """), "rules");
        ChunkCounter<GameFacts.Type, GameFacts.Type> reloaded = counter.reloaded(
                nether,
                nether.matcher(RuleKind.BLOCKS, facts),
                nether.matcher(RuleKind.ENTITIES, facts),
                incidents.reloaded(nether, List.of(), 200, CLOSE_AFTER, 1, incident -> {}),
                List.of(),
                opened::add);
        DimensionCounts<GameFacts.Type, GameFacts.Type> after = reloaded.dimension(OVERWORLD);
        assertFalse(after.applies(0));
        assertEquals(0, after.count(CHUNK, 0));
        after.forEachCount(0, (chunk, count) -> fail("no count kept for a rule that does not apply"));
    }

    @Test
    void forEachCountGivesTheBlockOrEntityCountsOfTheRule() {
        overworld.chunkLoaded(CHUNK, counts(2, 0, 2, 0), 0);
        overworld.chunkLoaded(NEXT_CHUNK, counts(0, 0, 0, 0), 0);
        overworld.entityAdded(NEXT_CHUNK, cow(), 0, 70, 0, 0);
        Map<Long, Integer> cowCounts = new HashMap<>();
        overworld.forEachCount(cows, cowCounts::put);
        assertEquals(Map.of(NEXT_CHUNK, 1), cowCounts);
        Map<Long, Integer> hopperCounts = new HashMap<>();
        overworld.forEachCount(hoppers, hopperCounts::put);
        assertEquals(Map.of(CHUNK, 2), hopperCounts);
    }

    @Test
    void entitiesAddedBeforeTheirChunkLoadsKeepTheirCount() {
        overworld.entityAdded(CHUNK, cow(), 0, 70, 0, 0);
        overworld.entityAdded(CHUNK, cow(), 0, 70, 0, 0);
        overworld.entityAdded(CHUNK, cow(), 0, 70, 0, 0);
        overworld.chunkLoaded(CHUNK, counts(0, 0, 0, 0), 1);
        assertEquals(3, overworld.count(CHUNK, cows));
    }

    @Test
    void aTagChangeAsksTheFactsAgain() {
        GameFacts.Type hopperState = state("minecraft:hopper[enabled=true,facing=down]");
        overworld.blockRules(hopperState);
        int asked = facts.asked.getOrDefault(hopperState, 0);
        overworld.blockRules(hopperState);
        assertEquals(asked, facts.asked.getOrDefault(hopperState, 0), "the matcher keeps its answer");
        counter.tagsChanged();
        overworld.blockRules(hopperState);
        assertTrue(facts.asked.get(hopperState) > asked);
    }

    @Test
    void anIgnoredDimensionKnowsItsLoadedChunksForAReloadThatCountsIt() {
        DimensionCounts<GameFacts.Type, GameFacts.Type> end = counter.dimension("minecraft:the_end");
        end.chunkLoaded(CHUNK, counts(5, 0, 5, 0), 0);
        assertEquals(0, end.count(CHUNK, hoppers));
        ChunkCounter<GameFacts.Type, GameFacts.Type> reloaded = counter.reloaded(
                rules,
                rules.matcher(RuleKind.BLOCKS, facts),
                rules.matcher(RuleKind.ENTITIES, facts),
                incidents.reloaded(rules, List.of(), 200, CLOSE_AFTER, 1, incident -> {}),
                List.of(),
                opened::add);
        DimensionCounts<GameFacts.Type, GameFacts.Type> after = reloaded.dimension("minecraft:the_end");
        assertFalse(after.ignored());
        assertTrue(after.loaded(CHUNK));
        assertTrue(after.recounted(CHUNK, counts(5, 0, 5, 0), null, 2));
        assertEquals(5, after.count(CHUNK, hoppers));
    }

    @Test
    void aReloadTellsTheNewCallbackAndARemovalOverALowerLimitOpensWithoutPosition() throws JsonException {
        overworld.chunkLoaded(CHUNK, counts(2, 0, 2, 0), 0);
        RuleSet lower = RuleSet.read(Json.parse("""
                        [{"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 0}]
                        """), "rules");
        List<Incident> openedAfter = new ArrayList<>();
        ChunkCounter<GameFacts.Type, GameFacts.Type> reloaded = counter.reloaded(
                lower,
                lower.matcher(RuleKind.BLOCKS, facts),
                lower.matcher(RuleKind.ENTITIES, facts),
                incidents.reloaded(lower, List.of(), 200, CLOSE_AFTER, 1, incident -> {}),
                List.of(),
                openedAfter::add);
        DimensionCounts<GameFacts.Type, GameFacts.Type> after = reloaded.dimension(OVERWORLD);
        int[] hopperHere = after.blockRules(state("minecraft:hopper[enabled=true,facing=down]"));
        int[] stoneHere = after.blockRules(state("minecraft:stone"));
        after.blockChanged(CHUNK, hopperHere, stoneHere, 1, 70, 1, 2);
        assertEquals(List.of(), opened);
        assertEquals(1, openedAfter.size());
        Incident incident = openedAfter.get(0);
        assertEquals(1, incident.count());
        assertEquals(CHUNK, incident.chunk());
        assertNull(incident.position(), "a removal gives no position, the band finds one in the chunk");
    }
}
