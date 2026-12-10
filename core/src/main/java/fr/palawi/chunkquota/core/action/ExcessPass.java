package fr.palawi.chunkquota.core.action;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Predicate;

/**
 * Removes the excess of one chunk and rule (REM-01, REM-02), front of the removal order first. The
 * count is read again before each removal, since removing one target may remove others (the other
 * half of a door, the passengers of a vehicle); a target that no longer counts or is never removed
 * is passed over, and the budget is asked before each removal (REM-03). A removal that fails still
 * uses its action, so a target that cannot be removed does not hold the pass.
 */
public final class ExcessPass {
    private ExcessPass() {}

    /**
     * @param removed the removals made
     * @param left how far the count stays over the limit, 0 when the excess is gone
     * @param capped whether the budget stopped the pass while the count was over the limit
     */
    public record Result(int removed, int left, boolean capped) {}

    /**
     * @param ordered the targets in removal order
     * @param count the count of the rule in the chunk, as it is now
     * @param budget takes one action from the budget, or says there is none left
     * @param removable whether a target may be removed now
     * @param remove removes a target, and says whether it is gone
     */
    public static <T> Result run(
            List<T> ordered,
            int limit,
            IntSupplier count,
            BooleanSupplier budget,
            Predicate<T> removable,
            Predicate<T> remove) {
        int removed = 0;
        for (T target : ordered) {
            if (count.getAsInt() <= limit) {
                break;
            }
            if (!removable.test(target)) {
                continue;
            }
            if (!budget.getAsBoolean()) {
                return new Result(removed, count.getAsInt() - limit, true);
            }
            if (remove.test(target)) {
                removed++;
            }
        }
        return new Result(removed, Math.max(0, count.getAsInt() - limit), false);
    }
}
