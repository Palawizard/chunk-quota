package fr.palawi.chunkquota.core.alert;

import fr.palawi.chunkquota.core.ModInfo;
import fr.palawi.chunkquota.core.alert.AlertLine.Click;
import fr.palawi.chunkquota.core.alert.AlertLine.ClickAction;
import fr.palawi.chunkquota.core.alert.AlertLine.Color;
import fr.palawi.chunkquota.core.alert.AlertLine.Part;
import fr.palawi.chunkquota.core.count.ChunkKeys;
import fr.palawi.chunkquota.core.count.DimensionCounts;
import fr.palawi.chunkquota.core.incident.Incident;
import fr.palawi.chunkquota.core.rules.RuleSet;
import java.util.ArrayList;
import java.util.List;

/** The text of alerts and incident log lines (ALR-01, ALR-03, INC-02). */
public final class AlertMessages {
    private static final String PREFIX = "[" + ModInfo.MOD_NAME + "] ";

    private AlertMessages() {}

    /** A rule's count in the incident's chunk, for the hover. */
    public record RuleCount(String rule, int count, int limit) {}

    /**
     * The staff line of a new incident: {@code [Chunk Quota] #4 hoppers 52/32 at
     * minecraft:overworld 120 64 -340 [Teleport] [Show]}.
     *
     * @param overInChunk every rule over its limit in the incident's chunk, for the hover
     */
    public static AlertLine incident(Incident incident, List<RuleCount> overInChunk) {
        String hover = hover(incident, overInChunk);
        List<Part> parts = new ArrayList<>();
        parts.add(Part.plain(PREFIX, Color.GOLD));
        parts.add(new Part(summary(incident) + " at " + incident.dimension() + " ", Color.WHITE, null, hover));
        String where = where(incident);
        Click copy = incident.position() == null ? null : new Click(ClickAction.COPY_TO_CLIPBOARD, where);
        parts.add(new Part(where, Color.WHITE, copy, hover));
        parts.add(Part.plain(" ", Color.WHITE));
        parts.add(button("[Teleport]", "tp", incident, "Teleport to incident #" + incident.id()));
        parts.add(Part.plain(" ", Color.WHITE));
        parts.add(button("[Show]", "show", incident, "Show what this incident counts"));
        return new AlertLine(parts);
    }

    /**
     * Every rule over its limit in the incident's chunk, for the hover, in rule order: the
     * incident's own rule at its last count, the others at their count now, and only the rules that
     * apply in the incident's dimension.
     */
    public static List<RuleCount> overInChunk(Incident incident, RuleSet rules, DimensionCounts<?, ?> dimension) {
        List<RuleCount> over = new ArrayList<>();
        for (int rule = 0; rule < rules.size(); rule++) {
            int limit = rules.get(rule).limit();
            int count = rule == incident.rule() ? incident.count() : dimension.count(incident.chunk(), rule);
            if (dimension.applies(rule) && count > limit) {
                over.add(new RuleCount(rules.get(rule).name(), count, limit));
            }
        }
        return over;
    }

    /** The console and log line of a new incident: the staff line without buttons, plus the chunk. */
    public static String consoleOpened(Incident incident) {
        String line = PREFIX + summary(incident) + " at " + incident.dimension() + " " + where(incident);
        return incident.position() == null ? line : line + ", " + chunk(incident);
    }

    /** The console and log line of a closed incident. */
    public static String consoleClosed(Incident incident) {
        return PREFIX + "#" + incident.id() + " " + incident.ruleName() + " closed at " + incident.count() + "/"
                + incident.limit() + " in " + incident.dimension() + " " + chunk(incident);
    }

    /**
     * What follows the name of the refused block or mob in the action bar message to the player
     * (DENY-02, MSG-01): {@code Hopper limit reached in this chunk (32)}, the name translated by
     * the client.
     */
    public static String limitReached(int limit) {
        return " limit reached in this chunk (" + limit + ")";
    }

    /** The line that stands for the lines the server-wide cap held back. */
    public static AlertLine folded(int count) {
        String text =
                count + (count == 1 ? " more incident" : " more incidents") + ", see /" + ModInfo.MOD_ID + " list";
        return new AlertLine(List.of(
                Part.plain(PREFIX, Color.GOLD),
                new Part(text, Color.WHITE, new Click(ClickAction.RUN_COMMAND, "/" + ModInfo.MOD_ID + " list"), null)));
    }

    static String summary(Incident incident) {
        return "#" + incident.id() + " " + incident.ruleName() + " " + incident.count() + "/" + incident.limit();
    }

    static String where(Incident incident) {
        return incident.position() == null
                ? chunk(incident)
                : incident.position().toString();
    }

    static String chunk(Incident incident) {
        return "chunk " + ChunkKeys.x(incident.chunk()) + " " + ChunkKeys.z(incident.chunk());
    }

    static String hover(Incident incident, List<RuleCount> overInChunk) {
        StringBuilder out = new StringBuilder("Chunk ")
                .append(ChunkKeys.x(incident.chunk()))
                .append(' ')
                .append(ChunkKeys.z(incident.chunk()))
                .append("\nOver the limit: ");
        for (int i = 0; i < overInChunk.size(); i++) {
            RuleCount rule = overInChunk.get(i);
            out.append(i == 0 ? "" : ", ")
                    .append(rule.rule())
                    .append(' ')
                    .append(rule.count())
                    .append('/')
                    .append(rule.limit());
        }
        List<String> actions = incident.actions();
        out.append("\nActions: ").append(actions.isEmpty() ? "none" : String.join(", ", actions));
        return out.toString();
    }

    static Part button(String text, String subcommand, Incident incident, String hover) {
        String command = "/" + ModInfo.MOD_ID + " " + subcommand + " " + incident.id();
        return new Part(text, Color.AQUA, new Click(ClickAction.RUN_COMMAND, command), hover);
    }
}
