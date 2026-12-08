import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A text component received from the server: its plain text, then the click and hover events of
 * its parts in order. From 1.20.3 a component is network NBT; field names are those of the 1.21.1
 * {@code ComponentSerialization} and {@code Style} codecs ({@code text}, {@code translate},
 * {@code with}, {@code extra}, {@code clickEvent} with {@code action} and {@code value},
 * {@code hoverEvent} with {@code action} and {@code contents}). Before 1.20.3 it is a JSON string,
 * kept as received.
 */
record JoinBotText(String plain, List<String> clicks, List<String> hovers) {
    static JoinBotText ofJson(String json) {
        return new JoinBotText(json, List.of(), List.of());
    }

    static JoinBotText read(DataInputStream packet) throws IOException {
        int type = packet.readUnsignedByte();
        return of(readNbt(packet, type, 0));
    }

    private static JoinBotText of(Object node) {
        StringBuilder plain = new StringBuilder();
        List<String> clicks = new ArrayList<>();
        List<String> hovers = new ArrayList<>();
        flatten(node, plain, clicks, hovers);
        return new JoinBotText(plain.toString(), clicks, hovers);
    }

    private static void flatten(Object node, StringBuilder plain, List<String> clicks, List<String> hovers) {
        if (node instanceof List<?> list) {
            for (Object element : list) {
                flatten(element, plain, clicks, hovers);
            }
            return;
        }
        if (!(node instanceof Map<?, ?> compound)) {
            plain.append(node);
            return;
        }
        // A list whose elements have different NBT types wraps each one in a compound under "".
        if (compound.containsKey("")) {
            flatten(compound.get(""), plain, clicks, hovers);
        }
        if (compound.get("text") != null) {
            plain.append(compound.get("text"));
        }
        if (compound.get("translate") != null) {
            plain.append(compound.get("translate"));
            if (compound.get("with") instanceof List<?> arguments) {
                for (Object argument : arguments) {
                    plain.append(' ');
                    flatten(argument, plain, clicks, hovers);
                }
            }
        }
        if (compound.get("clickEvent") instanceof Map<?, ?> click) {
            clicks.add(click.get("action") + " " + click.get("value"));
        }
        if (compound.get("hoverEvent") instanceof Map<?, ?> hover) {
            Object contents = hover.get("contents");
            hovers.add("show_text".equals(hover.get("action")) ? of(contents).plain() : hover.get("action") + "");
        }
        if (compound.get("extra") != null) {
            flatten(compound.get("extra"), plain, clicks, hovers);
        }
    }

    private static Object readNbt(DataInputStream input, int type, int depth) throws IOException {
        if (depth > 64) {
            throw new IOException("NBT too deep");
        }
        switch (type) {
            case 1:
                return input.readByte();
            case 2:
                return input.readShort();
            case 3:
                return input.readInt();
            case 4:
                return input.readLong();
            case 5:
                return input.readFloat();
            case 6:
                return input.readDouble();
            case 7:
                return "byte[" + skip(input, input.readInt()) + "]";
            case 8:
                return input.readUTF();
            case 9: {
                int elementType = input.readUnsignedByte();
                int size = input.readInt();
                List<Object> list = new ArrayList<>();
                for (int i = 0; i < size; i++) {
                    list.add(readNbt(input, elementType, depth + 1));
                }
                return list;
            }
            case 10: {
                Map<String, Object> compound = new LinkedHashMap<>();
                for (int child = input.readUnsignedByte(); child != 0; child = input.readUnsignedByte()) {
                    String key = input.readUTF();
                    compound.put(key, readNbt(input, child, depth + 1));
                }
                return compound;
            }
            case 11:
                return "int[" + skip(input, input.readInt() * 4L) + "]";
            case 12:
                return "long[" + skip(input, input.readInt() * 8L) + "]";
            default:
                throw new IOException("unknown NBT type " + type);
        }
    }

    private static long skip(DataInputStream input, long bytes) throws IOException {
        if (bytes < 0 || input.readNBytes((int) bytes).length < bytes) {
            throw new EOFException();
        }
        return bytes;
    }
}
