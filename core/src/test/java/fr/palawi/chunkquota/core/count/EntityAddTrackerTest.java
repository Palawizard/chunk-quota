package fr.palawi.chunkquota.core.count;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class EntityAddTrackerTest {
    private final EntityAddTracker tracker = new EntityAddTracker();

    @Test
    void anAddOutsideAnyCallIsNew() {
        assertEquals(EntityAddSource.NEW, tracker.sourceOf(false));
        assertEquals(EntityAddSource.DISK, tracker.sourceOf(true));
    }

    @Test
    void diskComesFirstThenWorldGenerationThenTeleport() {
        tracker.enterTeleport();
        assertEquals(EntityAddSource.TELEPORT, tracker.sourceOf(false));
        tracker.enterWorldGeneration();
        assertEquals(EntityAddSource.WORLD_GENERATION, tracker.sourceOf(false));
        assertEquals(EntityAddSource.DISK, tracker.sourceOf(true));
        tracker.exitWorldGeneration();
        assertEquals(EntityAddSource.TELEPORT, tracker.sourceOf(false));
        tracker.exitTeleport();
        assertEquals(EntityAddSource.NEW, tracker.sourceOf(false));
    }

    @Test
    void anAddDuringACommandComesFromTheCommandUnlessItIsATeleport() {
        tracker.enterCommand();
        assertEquals(EntityAddSource.COMMAND, tracker.sourceOf(false));
        tracker.enterTeleport();
        assertEquals(EntityAddSource.TELEPORT, tracker.sourceOf(false));
        tracker.exitTeleport();
        tracker.exitCommand();
        assertEquals(EntityAddSource.NEW, tracker.sourceOf(false));
    }

    @Test
    void anAddDuringASparedCallIsSparedUnlessACommandMadeIt() {
        tracker.enterSpared();
        assertEquals(EntityAddSource.SPARED, tracker.sourceOf(false));
        tracker.enterCommand();
        assertEquals(EntityAddSource.COMMAND, tracker.sourceOf(false));
        tracker.exitCommand();
        tracker.exitSpared();
        assertEquals(EntityAddSource.NEW, tracker.sourceOf(false));
    }

    @Test
    void nestedCallsEndWithTheOuterOne() {
        tracker.enterWorldGeneration();
        tracker.enterWorldGeneration();
        tracker.exitWorldGeneration();
        assertEquals(EntityAddSource.WORLD_GENERATION, tracker.sourceOf(false));
        tracker.exitWorldGeneration();
        assertEquals(EntityAddSource.NEW, tracker.sourceOf(false));
    }

    @Test
    void clearsTheMarkOfACallThatEndedWithAnException() {
        assertEquals(List.of(), tracker.clearLeftMarks());
        tracker.enterTeleport();
        tracker.enterWorldGeneration();
        tracker.enterCommand();
        tracker.enterSpared();
        assertEquals(List.of("world generation", "teleport", "command", "spared add"), tracker.clearLeftMarks());
        assertEquals(EntityAddSource.NEW, tracker.sourceOf(false));
        assertEquals(List.of(), tracker.clearLeftMarks());
        tracker.enterSpared();
        assertEquals(List.of("spared add"), tracker.clearLeftMarks());
    }

    @Test
    void anExtraExitDoesNotHideTheNextCall() {
        tracker.exitTeleport();
        tracker.enterTeleport();
        assertEquals(EntityAddSource.TELEPORT, tracker.sourceOf(false));
    }

    @Test
    void namesTheSourceForTheLog() {
        assertEquals("world-generation", EntityAddSource.WORLD_GENERATION.id());
        assertEquals("disk", EntityAddSource.DISK.id());
    }
}
