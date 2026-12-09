package fr.palawi.chunkquota.core.alert;

import fr.palawi.chunkquota.core.ModInfo;
import fr.palawi.chunkquota.core.alert.AlertLine.Click;
import fr.palawi.chunkquota.core.alert.AlertLine.ClickAction;
import fr.palawi.chunkquota.core.alert.AlertLine.Color;
import fr.palawi.chunkquota.core.alert.AlertLine.Part;
import fr.palawi.chunkquota.core.count.ChunkKeys;
import fr.palawi.chunkquota.core.incident.Incident;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The output of {@code /chunkquota} subcommands (CMD-01, CMD-02): a summary line, then at most 10
 * lines, with ids, coordinates and buttons as in alerts.
 */
public final class CommandLines {
    public static final int PAGE_SIZE = 10;
    private static final String PREFIX = "[" + ModInfo.MOD_NAME + "] ";
    private static final String COMMAND = "/" + ModInfo.MOD_ID;

    /**
     * Highest count to limit ratio first, then highest count, which puts a 0 of a limit of 0 (equal
     * to any ratio by cross multiplication) after every count above 0.
     */
    private static final Comparator<AlertMessages.RuleCount> HIGHEST_RATIO_FIRST = (a, b) -> {
        int byRatio = Long.compare((long) b.count() * a.limit(), (long) a.count() * b.limit());
        return byRatio != 0 ? byRatio : Integer.compare(b.count(), a.count());
    };

    private CommandLines() {}

    /** One line of {@code top}: a chunk, its rule over the others, and its teleport command. */
    public record TopLine(String dimension, long chunk, String rule, int count, int limit, String teleport) {}

    /**
     * {@code status}.
     *
     * @param configError the error of the config file at startup, or null when it was read
     * @param reloadError the error of the last reload, which kept the config in use, or null
     * @param unknownTargets the targets of the config in use that name nothing the game knows
     */
    public static List<AlertLine> status(
            String version,
            String configError,
            String reloadError,
            List<String> unknownTargets,
            int rules,
            int loadedChunks,
            int open,
            int kept) {
        String config = configError == null ? "config ok" : "config error, defaults in use: " + configError;
        if (!unknownTargets.isEmpty()) {
            config += "; " + unknownTargetsText(unknownTargets);
        }
        if (reloadError != null) {
            config += "; last reload failed, config in use kept: " + reloadError;
        }
        return List.of(
                summary(ModInfo.versionLine(version) + ", " + config),
                plain(rules + (rules == 1 ? " rule, " : " rules, ") + loadedChunks + " loaded chunks counted"),
                new AlertLine(List.of(new Part(
                        open + " open, " + kept + " kept incidents, see " + COMMAND + " list",
                        Color.WHITE,
                        new Click(ClickAction.RUN_COMMAND, COMMAND + " list"),
                        null))));
    }

    /** {@code list [page]}: the incidents newest first, 10 a page; pages start at 1. */
    public static List<AlertLine> list(List<Incident> newestFirst, int page) {
        if (newestFirst.isEmpty()) {
            return List.of(summary("No incident"));
        }
        int pages = (newestFirst.size() + PAGE_SIZE - 1) / PAGE_SIZE;
        if (page < 1 || page > pages) {
            return List.of(summary("No page " + page + ", pages 1 to " + pages));
        }
        int open = 0;
        for (Incident incident : newestFirst) {
            open += incident.open() ? 1 : 0;
        }
        List<AlertLine> lines = new ArrayList<>();
        lines.add(summary(
                "Incidents, page " + page + "/" + pages + " (" + newestFirst.size() + " kept, " + open + " open)"));
        int from = (page - 1) * PAGE_SIZE;
        for (Incident incident : newestFirst.subList(from, Math.min(newestFirst.size(), from + PAGE_SIZE))) {
            lines.add(incidentLine(incident));
        }
        return lines;
    }

    /** {@code here}: the rules that apply in the chunk, highest ratio first, at most 10. */
    public static List<AlertLine> here(String dimension, long chunk, List<AlertMessages.RuleCount> counts) {
        List<AlertMessages.RuleCount> sorted = new ArrayList<>(counts);
        sorted.sort(HIGHEST_RATIO_FIRST);
        List<AlertLine> lines = new ArrayList<>();
        lines.add(summary("Chunk " + ChunkKeys.x(chunk) + " " + ChunkKeys.z(chunk) + " in " + dimension
                + (counts.isEmpty() ? ": no rule applies here" : "")));
        for (AlertMessages.RuleCount count : sorted.subList(0, Math.min(PAGE_SIZE, sorted.size()))) {
            Color color = count.count() > count.limit() ? Color.GOLD : Color.WHITE;
            lines.add(new AlertLine(
                    List.of(Part.plain(count.rule() + " " + count.count() + "/" + count.limit(), color))));
        }
        return lines;
    }

    /** {@code top [rule]}; {@code rule} is null for every rule. */
    public static List<AlertLine> top(String rule, List<TopLine> top) {
        String title = rule == null ? "every rule" : rule;
        if (top.isEmpty()) {
            return List.of(summary("Top chunks for " + title + ": nothing counted"));
        }
        List<AlertLine> lines = new ArrayList<>();
        lines.add(summary("Top chunks for " + title));
        for (TopLine line : top) {
            lines.add(new AlertLine(List.of(
                    Part.plain(
                            line.dimension() + " chunk " + ChunkKeys.x(line.chunk()) + " " + ChunkKeys.z(line.chunk())
                                    + ": " + line.rule() + " " + line.count() + "/" + line.limit() + " ",
                            Color.WHITE),
                    new Part(
                            "[Teleport]",
                            Color.AQUA,
                            new Click(ClickAction.RUN_COMMAND, line.teleport()),
                            "Teleport to this chunk"))));
        }
        return lines;
    }

    /** {@code tp} or {@code show} with an id that never existed or was dropped. */
    public static AlertLine noIncident(int id) {
        return plain("No incident #" + id);
    }

    public static AlertLine teleported(Incident incident) {
        return plain("Teleported to incident #" + incident.id() + " at " + incident.dimension() + " "
                + AlertMessages.where(incident));
    }

    public static AlertLine alerts(boolean on) {
        return summary(on ? "Alerts on" : "Alerts off");
    }

    /**
     * @param closed the incidents the new config closed: rule removed or of another kind, or its
     *     dimension no longer counted
     * @param wroteDefaults whether the file was missing, so the defaults were written and apply
     * @param unknownTargets the targets of the new config that match nothing, named on a second line
     */
    public static List<AlertLine> reloaded(int rules, int closed, boolean wroteDefaults, List<String> unknownTargets) {
        AlertLine summary = summary((wroteDefaults ? "Config file missing, defaults written and" : "Config")
                + " reloaded: "
                + rules + (rules == 1 ? " rule" : " rules")
                + (closed == 0
                        ? ""
                        : ", " + closed + (closed == 1 ? " incident" : " incidents") + " closed by the new config"));
        return unknownTargets.isEmpty()
                ? List.of(summary)
                : List.of(summary, plain(unknownTargetsText(unknownTargets)));
    }

    /** {@code rule target, rule target}: the targets that match nothing, for status and the log. */
    public static String unknownTargetsText(List<String> unknownTargets) {
        return (unknownTargets.size() == 1 ? "1 target matches" : unknownTargets.size() + " targets match")
                + " nothing: " + String.join(", ", unknownTargets);
    }

    public static AlertLine dimensionNotLoaded(Incident incident) {
        return plain("Incident #" + incident.id() + " is in " + incident.dimension() + ", which is not loaded");
    }

    public static AlertLine reloadFailed(String error) {
        return summary("Config error, previous config kept: " + error);
    }

    public static AlertLine unknownRule(String rule) {
        return plain("No rule named " + rule);
    }

    private static AlertLine incidentLine(Incident incident) {
        String where = AlertMessages.where(incident);
        Click copy = incident.position() == null ? null : new Click(ClickAction.COPY_TO_CLIPBOARD, where);
        return new AlertLine(List.of(
                Part.plain(AlertMessages.summary(incident) + " at " + incident.dimension() + " ", Color.WHITE),
                new Part(where, Color.WHITE, copy, null),
                Part.plain(incident.open() ? ", open " : ", closed ", Color.WHITE),
                AlertMessages.button("[Teleport]", "tp", incident, "Teleport to incident #" + incident.id())));
    }

    private static AlertLine summary(String text) {
        return new AlertLine(List.of(Part.plain(PREFIX, Color.GOLD), Part.plain(text, Color.WHITE)));
    }

    private static AlertLine plain(String text) {
        return new AlertLine(List.of(Part.plain(text, Color.WHITE)));
    }
}
