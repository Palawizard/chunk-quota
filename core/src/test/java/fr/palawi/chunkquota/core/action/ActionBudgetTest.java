package fr.palawi.chunkquota.core.action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ActionBudgetTest {
    @Test
    void capsEachKindPerPass() {
        ActionBudget budget = new ActionBudget(50, 16, 1000);
        assertEquals(30, budget.takeEntities(0, 30));
        assertEquals(20, budget.takeEntities(0, 30));
        assertEquals(0, budget.takeEntities(0, 1));
        assertEquals(16, budget.takeBlocks(0, 40));
        budget.startPass();
        assertEquals(50, budget.takeEntities(1200, 60));
        assertEquals(8, budget.takeBlocks(1200, 8));
    }

    @Test
    void capsActionsPerMinuteAcrossPasses() {
        ActionBudget budget = new ActionBudget(50, 16, 20);
        assertEquals(16, budget.takeBlocks(0, 16));
        assertEquals(4, budget.takeEntities(0, 10));
        budget.startPass();
        assertEquals(0, budget.takeEntities(600, 10));
        assertEquals(0, budget.takeBlocks(1199, 1));
        assertEquals(16, budget.takeBlocks(1200, 16));
        assertEquals(4, budget.takeEntities(1200, 50));
    }

    @Test
    void saysWhetherAnActionIsLeftWithoutTakingIt() {
        ActionBudget budget = new ActionBudget(1, 1, 3);
        assertTrue(budget.hasEntities(0));
        assertTrue(budget.hasEntities(0));
        assertEquals(1, budget.takeEntities(0, 1));
        assertFalse(budget.hasEntities(0));
        assertTrue(budget.hasBlocks(0));
        assertEquals(1, budget.takeBlocks(0, 1));
        assertFalse(budget.hasBlocks(0));
        budget.startPass();
        assertTrue(budget.hasBlocks(10));
        assertEquals(1, budget.takeBlocks(10, 1));
        budget.startPass();
        assertFalse(budget.hasEntities(20));
        assertTrue(budget.hasEntities(1200));
    }

    @Test
    void grantsNothingWithZeroCaps() {
        ActionBudget budget = new ActionBudget(0, 16, 0);
        assertEquals(0, budget.takeEntities(0, 5));
        assertEquals(0, budget.takeBlocks(0, 5));
    }

    @Test
    void keepsTheLastMinuteOverAReload() {
        ActionBudget budget = new ActionBudget(50, 16, 20);
        assertEquals(15, budget.takeEntities(100, 15));
        ActionBudget reloaded = budget.reloaded(50, 16, 20);
        assertEquals(5, reloaded.takeEntities(200, 10));
        assertEquals(0, reloaded.takeBlocks(1299, 1));
        assertEquals(15, reloaded.takeBlocks(1300, 16));
    }

    @Test
    void appliesTheNewCapsAfterAReload() {
        ActionBudget budget = new ActionBudget(50, 16, 20);
        assertEquals(10, budget.takeEntities(0, 10));
        ActionBudget reloaded = budget.reloaded(4, 2, 12);
        assertEquals(2, reloaded.takeEntities(0, 10));
        reloaded.startPass();
        assertEquals(0, reloaded.takeBlocks(0, 2));
    }

    @Test
    void refusesNegativeCaps() {
        assertThrows(IllegalArgumentException.class, () -> new ActionBudget(-1, 16, 20));
    }
}
