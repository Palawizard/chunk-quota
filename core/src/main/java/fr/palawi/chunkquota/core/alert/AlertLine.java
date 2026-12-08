package fr.palawi.chunkquota.core.alert;

import java.util.List;

/**
 * A chat line as a list of styled parts, with no Minecraft class; the band turns it into a
 * {@code Component}.
 */
public record AlertLine(List<Part> parts) {
    public AlertLine {
        parts = List.copyOf(parts);
    }

    /** Chat colours, named as the game's {@code ChatFormatting} values. */
    public enum Color {
        GOLD,
        WHITE,
        AQUA
    }

    public enum ClickAction {
        RUN_COMMAND,
        COPY_TO_CLIPBOARD
    }

    /** What clicking a part does. */
    public record Click(ClickAction action, String value) {}

    /**
     * @param click null when the part does nothing on click
     * @param hover null when the part shows nothing on hover
     */
    public record Part(String text, Color color, Click click, String hover) {
        static Part plain(String text, Color color) {
            return new Part(text, color, null, null);
        }
    }

    /** The text of every part, as a player reads it. */
    public String text() {
        StringBuilder out = new StringBuilder();
        for (Part part : parts) {
            out.append(part.text());
        }
        return out.toString();
    }
}
