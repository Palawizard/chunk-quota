package fr.palawi.chunkquota.core.alert;

import fr.palawi.chunkquota.core.ModInfo;
import fr.palawi.chunkquota.core.alert.AlertLine.Click;
import fr.palawi.chunkquota.core.alert.AlertLine.ClickAction;
import fr.palawi.chunkquota.core.alert.AlertLine.Color;
import fr.palawi.chunkquota.core.alert.AlertLine.Part;
import fr.palawi.chunkquota.core.incident.Incident;
import java.util.List;

/** The answers of {@code show <id>} and {@code show off}, and the text of the label marker (CMD-04). */
public final class MarkerLines {
    private static final String PREFIX = "[" + ModInfo.MOD_NAME + "] ";
    private static final String SHOW_OFF = "/" + ModInfo.MOD_ID + " show off";

    private MarkerLines() {}

    /**
     * {@code [Chunk Quota] Showing 16 of 40 hoppers of incident #12 for 60 s [Hide]}.
     *
     * @param counted what the incident's rule counts in its chunk now
     */
    public static AlertLine shown(Incident incident, int shown, int counted, int seconds) {
        return new AlertLine(List.of(
                Part.plain(PREFIX, Color.GOLD),
                Part.plain(
                        "Showing " + shown + " of " + counted + " " + incident.ruleName() + " of incident #"
                                + incident.id() + " for " + seconds + " s ",
                        Color.WHITE),
                new Part("[Hide]", Color.AQUA, new Click(ClickAction.RUN_COMMAND, SHOW_OFF), "Remove the markers")));
    }

    /** The rule counts nothing in the incident's chunk now: no marker is sent. */
    public static AlertLine nothingCounted(Incident incident) {
        return plain("Incident #" + incident.id() + ": " + incident.ruleName() + " counts nothing in "
                + AlertMessages.chunk(incident) + " now");
    }

    /** Markers are placed in the viewer's own level, so they only show for a player in that dimension. */
    public static AlertLine otherDimension(Incident incident) {
        return withTeleport(
                incident,
                "Incident #" + incident.id() + " is in " + incident.dimension()
                        + ", markers show in your dimension only ");
    }

    public static AlertLine chunkNotLoaded(Incident incident) {
        return withTeleport(
                incident,
                "The " + AlertMessages.chunk(incident) + " of incident #" + incident.id() + " is not loaded ");
    }

    public static AlertLine removed(boolean hadMarkers) {
        return new AlertLine(List.of(
                Part.plain(PREFIX, Color.GOLD),
                Part.plain(hadMarkers ? "Markers removed" : "No markers to remove", Color.WHITE)));
    }

    /** The config in use has no rule of that name: a closed incident outlived it. */
    public static AlertLine ruleGone(Incident incident) {
        return plain("Incident #" + incident.id() + ": the config has no rule named " + incident.ruleName() + " now");
    }

    /**
     * The text above the main position: {@code #12 hoppers 40/32}, with the count and the limit of
     * the rule now, which a reload may have changed since the incident closed.
     */
    public static String label(Incident incident, int counted, int limit) {
        return "#" + incident.id() + " " + incident.ruleName() + " " + counted + "/" + limit;
    }

    private static AlertLine withTeleport(Incident incident, String text) {
        return new AlertLine(List.of(
                Part.plain(text, Color.WHITE),
                AlertMessages.button("[Teleport]", "tp", incident, "Teleport to incident #" + incident.id())));
    }

    private static AlertLine plain(String text) {
        return new AlertLine(List.of(Part.plain(text, Color.WHITE)));
    }
}
