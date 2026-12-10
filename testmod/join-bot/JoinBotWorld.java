import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The world changes the smoke test checks on the client side, each turned into one log line:
 * entities added, given their data and removed, block updates, and inventory slot updates. Layouts
 * are those of the 1.21.1 packets ({@code ClientboundAddEntityPacket},
 * {@code ClientboundSetEntityDataPacket}, {@code ClientboundRemoveEntitiesPacket},
 * {@code ClientboundBlockUpdatePacket}, {@code ClientboundSectionBlocksUpdatePacket},
 * {@code ClientboundContainerSetSlotPacket}). Ids are the protocol ids of the registries (entity
 * types, items) and of block states; the smoke test gets them from the test mod. A packet is
 * already in memory, so a line can stop reading before its end.
 */
final class JoinBotWorld {
    private JoinBotWorld() {}

    static String addEntity(DataInputStream packet) throws IOException {
        int id = JoinBot.readVarInt(packet);
        packet.readLong();
        packet.readLong();
        int type = JoinBot.readVarInt(packet);
        double x = packet.readDouble();
        double y = packet.readDouble();
        double z = packet.readDouble();
        return String.format(Locale.ROOT, "entity add %d type %d at %.1f %.1f %.1f", id, type, x, y, z);
    }

    /** The data values themselves are not decoded: their layout depends on each value's type. */
    static String entityData(DataInputStream packet) throws IOException {
        return "entity data " + JoinBot.readVarInt(packet);
    }

    static String removeEntities(DataInputStream packet) throws IOException {
        int count = JoinBot.readVarInt(packet);
        StringBuilder line = new StringBuilder("entity remove");
        for (int i = 0; i < count; i++) {
            line.append(' ').append(JoinBot.readVarInt(packet));
        }
        return line.toString();
    }

    static String blockUpdate(DataInputStream packet) throws IOException {
        long pos = packet.readLong();
        int state = JoinBot.readVarInt(packet);
        // BlockPos.asLong: 26 bits of x, 26 bits of z, 12 bits of y.
        int x = (int) (pos >> 38);
        int y = (int) (pos << 52 >> 52);
        int z = (int) (pos << 26 >> 38);
        return block(x, y, z, state);
    }

    static List<String> sectionBlocksUpdate(DataInputStream packet) throws IOException {
        long section = packet.readLong();
        // SectionPos.asLong: 22 bits of x, 22 bits of z, 20 bits of y.
        int sx = (int) (section >> 42);
        int sy = (int) (section << 44 >> 44);
        int sz = (int) (section << 22 >> 42);
        int count = JoinBot.readVarInt(packet);
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            long entry = readVarLong(packet);
            // Block state id, then SectionPos.sectionRelativePos: x << 8 | z << 4 | y.
            int state = (int) (entry >>> 12);
            int local = (int) (entry & 0xFFF);
            int x = sx * 16 + (local >> 8 & 15);
            int y = sy * 16 + (local & 15);
            int z = sz * 16 + (local >> 4 & 15);
            lines.add(block(x, y, z, state));
        }
        return lines;
    }

    static String containerSetSlot(DataInputStream packet) throws IOException {
        int container = packet.readByte();
        JoinBot.readVarInt(packet);
        int slot = packet.readShort();
        int count = JoinBot.readVarInt(packet);
        String item = count > 0 ? String.valueOf(JoinBot.readVarInt(packet)) : "none";
        return "slot container " + container + " slot " + slot + " item " + item + " count " + count;
    }

    /**
     * The non-empty slots as {@code slot:item*count}, read up to the first item with added data
     * components, which have no length prefix to skip them; the items the smoke test gives have none.
     */
    static String containerSetContent(DataInputStream packet) throws IOException {
        int container = packet.readUnsignedByte();
        int state = JoinBot.readVarInt(packet);
        int slots = JoinBot.readVarInt(packet);
        StringBuilder items = new StringBuilder();
        for (int slot = 0; slot < slots; slot++) {
            int count = JoinBot.readVarInt(packet);
            if (count <= 0) {
                continue;
            }
            int item = JoinBot.readVarInt(packet);
            int added = JoinBot.readVarInt(packet);
            int removed = JoinBot.readVarInt(packet);
            if (added > 0) {
                items.append(" unread from ").append(slot);
                break;
            }
            for (int i = 0; i < removed; i++) {
                JoinBot.readVarInt(packet);
            }
            items.append(' ').append(slot).append(':').append(item).append('*').append(count);
        }
        return "content container " + container + " state " + state + " slots " + slots + " items" + items;
    }

    private static String block(int x, int y, int z, int state) {
        return "block " + x + " " + y + " " + z + " state " + state;
    }

    private static long readVarLong(DataInputStream input) throws IOException {
        long value = 0;
        for (int shift = 0; shift < 70; shift += 7) {
            int b = input.readUnsignedByte();
            value |= (long) (b & 0x7f) << shift;
            if ((b & 0x80) == 0) {
                return value;
            }
        }
        throw new IOException("VarLong too long");
    }
}
