package fr.palawi.chunkquota.core.alert;

import fr.palawi.chunkquota.core.ModInfo;
import fr.palawi.chunkquota.core.alert.AlertLine.Color;
import fr.palawi.chunkquota.core.alert.AlertLine.Part;
import fr.palawi.chunkquota.core.incident.Incident;
import fr.palawi.chunkquota.core.incident.Position;
import java.util.List;

/** The log and staff lines of the removals (REM-03, REM-04). */
public final class ActionMessages {
    private static final String PREFIX = "[" + ModInfo.MOD_NAME + "] ";

    private ActionMessages() {}

    /**
     * The log line of one removal: {@code [Chunk Quota] #4 hoppers: broke minecraft:hopper at
     * minecraft:overworld 120 70 -340, over the limit of 32}.
     *
     * @param block whether a block was broken, rather than an entity removed
     */
    public static String removedLog(Incident incident, boolean block, String target, Position position) {
        return PREFIX + "#" + incident.id() + " " + incident.ruleName() + ": " + (block ? "broke " : "removed ")
                + target + " at " + incident.dimension() + " " + position + ", over the limit of "
                + incident.limit();
    }

    /**
     * The log line of a removal that threw once its target was gone: {@code [Chunk Quota] #4 hoppers:
     * broke minecraft:hopper at minecraft:overworld 1 2 3, over the limit of 32, but an error was
     * thrown, so part of what it held may be lost}.
     */
    public static String removedWithErrorLog(Incident incident, boolean block, String target, Position position) {
        return removedLog(incident, block, target, position)
                + ", but an error was thrown, so part of what it held may be lost";
    }

    /**
     * The log line of a removal that left its target in place: {@code [Chunk Quota] #4 hoppers:
     * could not break minecraft:water at minecraft:overworld 1 2 3}.
     */
    public static String failedLog(Incident incident, boolean block, String target, Position position) {
        return PREFIX + "#" + incident.id() + " " + incident.ruleName() + ": could not "
                + (block ? "break " : "remove ") + target + " at " + incident.dimension() + " " + position;
    }

    /** The log line of a pass the action cap stopped while the chunk stays over the limit. */
    public static String cappedLog(Incident incident, int left) {
        return PREFIX + "#" + incident.id() + " " + incident.ruleName() + ": removal skipped, action cap reached, "
                + left + " over the limit of " + incident.limit() + " in " + incident.dimension() + " "
                + AlertMessages.chunk(incident);
    }

    /** The log line of a chunk that stays over the limit because of entities never removed. */
    public static String neverRemovedLog(Incident incident, int left) {
        return PREFIX + "#" + incident.id() + " " + incident.ruleName() + ": removal skipped, " + left
                + " over the limit of " + incident.limit() + " in " + incident.dimension() + " "
                + AlertMessages.chunk(incident) + ", the ender dragon and the wither are never removed";
    }

    /** What the incident's hover lists for a pass: {@code broke 8 blocks}. */
    public static String action(boolean blocks, int removed) {
        if (blocks) {
            return "broke " + removed + (removed == 1 ? " block" : " blocks");
        }
        return "removed " + removed + (removed == 1 ? " entity" : " entities");
    }

    /**
     * The staff line of a pass on an incident: {@code [Chunk Quota] #4 hoppers 32/32: broke 8 blocks
     * at minecraft:overworld 120 64 -340 [Teleport] [Show]}.
     *
     * @param count the count after the pass
     * @param overInChunk every rule over its limit in the chunk, for the hover
     */
    public static AlertLine removed(
            Incident incident, boolean blocks, int removed, int count, List<AlertMessages.RuleCount> overInChunk) {
        String hover = AlertMessages.hover(incident, overInChunk);
        String text = "#" + incident.id() + " " + incident.ruleName() + " " + count + "/" + incident.limit() + ": "
                + action(blocks, removed) + " at " + incident.dimension() + " " + AlertMessages.where(incident);
        return new AlertLine(List.of(
                Part.plain(PREFIX, Color.GOLD),
                new Part(text, Color.WHITE, null, hover),
                Part.plain(" ", Color.WHITE),
                AlertMessages.button("[Teleport]", "tp", incident, "Teleport to incident #" + incident.id()),
                Part.plain(" ", Color.WHITE),
                AlertMessages.button("[Show]", "show", incident, "Show what this incident counts")));
    }
}
