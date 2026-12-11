import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Dev-only headless client for the smoke tests: logs in to an offline-mode server as a vanilla
 * client, joins the world, answers keep-alives and teleports, reports its position after each
 * teleport and then every second, and logs what the smoke test checks: system messages and the
 * action bar with their click and hover events ({@link JoinBotText}), entities added and removed,
 * block and inventory slot updates ({@link JoinBotWorld}). A system message can ask it to use its
 * held item, to run a command as this player or to leave before the end of its stay. It reports
 * how the join ended and never ships in a mod JAR.
 * Packet ids and layouts come from each version's decompiled sources and data reports (see
 * {@link JoinBotProfile}).
 *
 * <p>Build and run with any JDK 17 or later: {@code javac -d out *.java}, then
 * {@code java -cp out JoinBot --port 25566 --protocol 763 --name Bot}.
 * Exit codes: 0 joined and stayed, 2 usage error, 3 disconnected by the server, 4 network error
 * or timeout.
 */
public final class JoinBot {
    private static final int EXIT_STAYED = 0;
    private static final int EXIT_USAGE = 2;
    private static final int EXIT_DISCONNECTED = 3;
    private static final int EXIT_ERROR = 4;
    private static final int MAX_PACKET = 8 * 1024 * 1024;
    private static final String USE_ITEM_REQUEST = "joinbot:use-item-below";
    private static final String USE_ITEM_ON_REQUEST = "joinbot:use-item-on ";
    private static final String RUN_REQUEST = "joinbot:run ";
    private static final String LEAVE_REQUEST = "joinbot:leave";

    private enum Phase {
        LOGIN,
        CONFIGURATION,
        PLAY
    }

    private final JoinBotProfile profile;
    private final String host;
    private final int port;
    private final String name;
    private final int viewDistance;
    private final long staySeconds;
    private final long timeoutSeconds;

    private DataInputStream in;
    private OutputStream out;
    private int compressionThreshold = -1;
    private Phase phase = Phase.LOGIN;
    private boolean joined;
    private boolean leaveRequested;
    private boolean loadedSent;
    private boolean positionKnown;
    private long lastMoveSent;
    private double x;
    private double y;
    private double z;
    private float yRot;
    private float xRot;
    private int useSequence;

    private JoinBot(
            JoinBotProfile profile, String host, int port, String name, int viewDistance, long stay, long timeout) {
        this.profile = profile;
        this.host = host;
        this.port = port;
        this.name = name;
        this.viewDistance = viewDistance;
        this.staySeconds = stay;
        this.timeoutSeconds = timeout;
    }

    public static void main(String[] args) {
        Map<String, String> options = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i++) {
            if (!args[i].startsWith("--") || i + 1 >= args.length) {
                System.err.println("Usage: java JoinBot.java --port <port> --protocol <763|767|777> --name <name>"
                        + " [--host 127.0.0.1] [--stay-seconds 5] [--timeout-seconds 120] [--view-distance 8]");
                System.exit(EXIT_USAGE);
            }
            options.put(args[i].substring(2), args[++i]);
        }
        JoinBotProfile profile = null;
        for (JoinBotProfile candidate : JoinBotProfile.ALL) {
            if (String.valueOf(candidate.protocol()).equals(options.get("protocol"))) {
                profile = candidate;
            }
        }
        if (profile == null || !options.containsKey("port") || !options.containsKey("name")) {
            System.err.println("--port, --name and a known --protocol (763, 767 or 777) are required.");
            System.exit(EXIT_USAGE);
        }
        JoinBot bot;
        try {
            bot = new JoinBot(
                    profile,
                    options.getOrDefault("host", "127.0.0.1"),
                    Integer.parseInt(options.get("port")),
                    options.get("name"),
                    Integer.parseInt(options.getOrDefault("view-distance", "8")),
                    Long.parseLong(options.getOrDefault("stay-seconds", "5")),
                    Long.parseLong(options.getOrDefault("timeout-seconds", "120")));
        } catch (NumberFormatException e) {
            System.err.println(
                    "--port, --view-distance, --stay-seconds and --timeout-seconds take numbers: " + e.getMessage());
            System.exit(EXIT_USAGE);
            return;
        }
        System.exit(bot.run());
    }

    private int run() {
        log("connecting to " + host + ":" + port + " as " + name + " (Minecraft " + profile.minecraft() + ", protocol "
                + profile.protocol() + ")");
        long deadline = System.currentTimeMillis() + timeoutSeconds * 1000;
        long leaveAt = Long.MAX_VALUE;
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 10_000);
            in = new DataInputStream(socket.getInputStream());
            out = socket.getOutputStream();
            sendHandshakeAndHello();
            while (true) {
                long now = System.currentTimeMillis();
                if (joined && leaveRequested) {
                    log("left after staying until asked to leave");
                    return EXIT_STAYED;
                }
                if (joined && now >= leaveAt) {
                    log("left after staying " + staySeconds + " s");
                    return EXIT_STAYED;
                }
                if (positionKnown && now - lastMoveSent >= 1000) {
                    reportPosition();
                }
                if (!joined && now >= deadline) {
                    log("timeout: not joined after " + timeoutSeconds + " s (phase " + phase + ")");
                    return EXIT_ERROR;
                }
                // Only the wait for a new packet times out quickly, so the loop can check its clocks.
                // Once a packet has started, a timeout is an error: skipping part of it would
                // desynchronise the stream.
                int first;
                socket.setSoTimeout(1000);
                try {
                    first = in.read();
                } catch (SocketTimeoutException e) {
                    continue;
                }
                if (first < 0) {
                    throw new EOFException();
                }
                socket.setSoTimeout(30_000);
                byte[] packet = readPacket(first);
                Integer result;
                try {
                    result = handle(new DataInputStream(new ByteArrayInputStream(packet)));
                } catch (EOFException e) {
                    // The packet is already in memory: running past its end is a decoding error of
                    // this client, not the server closing the connection.
                    throw new IOException("truncated " + packet.length + "-byte packet in phase " + phase, e);
                }
                if (result != null) {
                    return result;
                }
                if (joined && leaveAt == Long.MAX_VALUE) {
                    leaveAt = System.currentTimeMillis() + staySeconds * 1000;
                }
            }
        } catch (EOFException e) {
            log("connection closed by the server (phase " + phase + ", joined " + joined + ")");
            return joined ? EXIT_DISCONNECTED : EXIT_ERROR;
        } catch (IOException | DataFormatException e) {
            log("network error: " + e);
            return EXIT_ERROR;
        }
    }

    private void sendHandshakeAndHello() throws IOException {
        Buf handshake = new Buf(0);
        handshake.varInt(profile.protocol()).string(host).u16(port).varInt(2);
        send(handshake);
        UUID offlineId = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
        Buf hello = new Buf(0).string(name);
        if (profile.helloHasOptionalUuid()) {
            hello.bool(true);
        }
        hello.uuid(offlineId);
        send(hello);
    }

    private Integer handle(DataInputStream packet) throws IOException {
        int id = readVarInt(packet);
        switch (phase) {
            case LOGIN -> {
                return handleLogin(id, packet);
            }
            case CONFIGURATION -> {
                return handleConfiguration(id, packet);
            }
            default -> {
                return handlePlay(id, packet);
            }
        }
    }

    private Integer handleLogin(int id, DataInputStream packet) throws IOException {
        if (id == profile.id("loginDisconnect")) {
            return disconnected(readString(packet));
        } else if (id == profile.id("loginCompression")) {
            compressionThreshold = readVarInt(packet);
            log("compression threshold " + compressionThreshold);
        } else if (id == profile.id("loginCustomQuery")) {
            int transaction = readVarInt(packet);
            log("login query " + readString(packet) + " answered as not understood");
            send(new Buf(profile.id("loginCustomQueryAnswer"))
                    .varInt(transaction)
                    .bool(false));
        } else if (id == profile.id("loginCookieRequest")) {
            send(new Buf(profile.id("loginCookieResponse"))
                    .string(readString(packet))
                    .bool(false));
        } else if (id == profile.id("loginSuccess")) {
            log("login accepted");
            if (profile.configurationPhase()) {
                send(new Buf(profile.id("loginAcknowledged")));
                phase = Phase.CONFIGURATION;
                send(clientInformation(profile.id("cfgClientInformationOut")));
            } else {
                phase = Phase.PLAY;
            }
        } else {
            log("unexpected login packet " + id);
        }
        return null;
    }

    private Integer handleConfiguration(int id, DataInputStream packet) throws IOException {
        if (id == profile.id("cfgDisconnect")) {
            return disconnected(JoinBotText.read(packet).plain());
        } else if (id == profile.id("cfgKeepAlive")) {
            send(new Buf(profile.id("cfgKeepAliveOut")).i64(packet.readLong()));
        } else if (id == profile.id("cfgPing")) {
            send(new Buf(profile.id("cfgPongOut")).i32(packet.readInt()));
        } else if (id == profile.id("cfgSelectKnownPacks")) {
            send(new Buf(profile.id("cfgSelectKnownPacksOut")).varInt(0));
        } else if (id == profile.id("cfgCodeOfConduct")) {
            send(new Buf(profile.id("cfgAcceptCodeOfConductOut")));
        } else if (id == profile.id("cfgCookieRequest")) {
            send(new Buf(profile.id("cfgCookieResponseOut"))
                    .string(readString(packet))
                    .bool(false));
        } else if (id == profile.id("cfgFinish")) {
            log("configuration finished");
            send(new Buf(profile.id("cfgFinishOut")));
            phase = Phase.PLAY;
        }
        return null;
    }

    private Integer handlePlay(int id, DataInputStream packet) throws IOException {
        if (id == profile.id("playDisconnect")) {
            return disconnected(
                    profile.configurationPhase() ? JoinBotText.read(packet).plain() : readString(packet));
        } else if (id == profile.id("playKeepAlive")) {
            send(new Buf(profile.id("playKeepAliveOut")).i64(packet.readLong()));
        } else if (id == profile.id("playPing")) {
            send(new Buf(profile.id("playPongOut")).i32(packet.readInt()));
        } else if (id == profile.id("playLogin")) {
            joined = true;
            // Every login is a new world for the client: as the vanilla client, it says again that
            // it has loaded it (26.3), and waits for a teleport before it reports a position.
            loadedSent = false;
            positionKnown = false;
            log("joined the world");
            if (!profile.configurationPhase()) {
                send(clientInformation(profile.id("playClientInformationOut")));
            }
        } else if (id == profile.id("playPlayerPosition")) {
            acceptTeleport(packet);
        } else if (id == profile.id("playSystemChat")) {
            JoinBotText text =
                    profile.configurationPhase() ? JoinBotText.read(packet) : JoinBotText.ofJson(readString(packet));
            // The overlay flag sends the message to the action bar (Player#displayClientMessage).
            boolean overlay = packet.readBoolean();
            logText(overlay ? "actionbar" : "chat", text);
            if (!overlay) {
                handleRequest(text.plain());
            }
        } else if (id == profile.id("playSetActionBarText")) {
            logText("actionbar", JoinBotText.read(packet));
        } else if (id == profile.id("playAddEntity")) {
            log(JoinBotWorld.addEntity(packet));
        } else if (id == profile.id("playSetEntityData")) {
            log(JoinBotWorld.entityData(packet));
        } else if (id == profile.id("playRemoveEntities")) {
            log(JoinBotWorld.removeEntities(packet));
        } else if (id == profile.id("playBlockUpdate")) {
            log(JoinBotWorld.blockUpdate(packet));
        } else if (id == profile.id("playSectionBlocksUpdate")) {
            JoinBotWorld.sectionBlocksUpdate(packet).forEach(JoinBot::log);
        } else if (id == profile.id("playContainerSetContent")) {
            log(JoinBotWorld.containerSetContent(packet));
        } else if (id == profile.id("playContainerSetSlot")) {
            log(JoinBotWorld.containerSetSlot(packet));
        } else if (id == profile.id("playChunkBatchFinished")) {
            send(new Buf(profile.id("playChunkBatchReceivedOut")).f32(64.0f));
        } else if (id == profile.id("playStartConfiguration")) {
            send(new Buf(profile.id("playConfigurationAcknowledgedOut")));
            phase = Phase.CONFIGURATION;
            // Play packets are not allowed in the configuration phase; the next teleport resumes them.
            positionKnown = false;
        }
        return null;
    }

    private void acceptTeleport(DataInputStream packet) throws IOException {
        int teleportId;
        int relatives;
        double nx;
        double ny;
        double nz;
        float nyRot;
        float nxRot;
        if (profile.teleportIdFirst()) {
            teleportId = readVarInt(packet);
            nx = packet.readDouble();
            ny = packet.readDouble();
            nz = packet.readDouble();
            packet.readDouble();
            packet.readDouble();
            packet.readDouble();
            nyRot = packet.readFloat();
            nxRot = packet.readFloat();
            relatives = packet.readInt();
        } else {
            nx = packet.readDouble();
            ny = packet.readDouble();
            nz = packet.readDouble();
            nyRot = packet.readFloat();
            nxRot = packet.readFloat();
            relatives = packet.readUnsignedByte();
            teleportId = readVarInt(packet);
        }
        // Bits 0 to 4 mark x, y, z, yaw and pitch as relative, on every supported version.
        x = (relatives & 1) != 0 ? x + nx : nx;
        y = (relatives & 2) != 0 ? y + ny : ny;
        z = (relatives & 4) != 0 ? z + nz : nz;
        yRot = (relatives & 8) != 0 ? yRot + nyRot : nyRot;
        xRot = (relatives & 16) != 0 ? xRot + nxRot : nxRot;
        Buf accept = new Buf(profile.id("playAcceptTeleportationOut")).varInt(teleportId);
        if (profile.teleportIdFirst()) {
            accept.f64(x).f64(y).f64(z).f32(yRot).f32(xRot);
        }
        send(accept);
        log(String.format(java.util.Locale.ROOT, "at %.1f %.1f %.1f", x, y, z));
        if (profile.id("playPlayerLoadedOut") >= 0 && joined && !loadedSent) {
            send(new Buf(profile.id("playPlayerLoadedOut")));
            loadedSent = true;
        }
        positionKnown = true;
        // On 26.3 the confirmation carries the position and the vanilla client sends nothing more
        // (ClientPacketListener#handleMovePlayer). The reports of every second go on.
        if (!profile.teleportIdFirst()) {
            reportPosition();
        }
    }

    private static void logText(String channel, JoinBotText text) {
        log(channel + ": " + text.plain());
        text.clicks().forEach(click -> log(channel + " click: " + click));
        text.hovers().forEach(hover -> log(channel + " hover: " + hover));
    }

    private void handleRequest(String text) throws IOException {
        if (text.contains(USE_ITEM_REQUEST)) {
            useItemOn((int) Math.floor(x), (int) Math.floor(y) - 1, (int) Math.floor(z));
        } else if (text.startsWith(USE_ITEM_ON_REQUEST)) {
            String[] at = text.substring(USE_ITEM_ON_REQUEST.length()).trim().split(" ");
            useItemOn(Integer.parseInt(at[0]), Integer.parseInt(at[1]), Integer.parseInt(at[2]));
        } else if (text.startsWith(RUN_REQUEST)) {
            runCommand(text.substring(RUN_REQUEST.length()));
        } else if (text.equals(LEAVE_REQUEST)) {
            leaveRequested = true;
        }
    }

    /**
     * Runs a command as this player, as typing it in chat does: the server checks this player's
     * permissions and sends the output to this client. Commands with signed arguments
     * ({@code /msg}, {@code /say}) are refused by a server that enforces secure profiles.
     */
    private void runCommand(String command) throws IOException {
        int packetId = profile.id("playChatCommandOut");
        if (packetId < 0) {
            log("cannot run a command (Minecraft " + profile.minecraft() + ")");
            return;
        }
        send(new Buf(packetId).string(command));
        log("ran /" + command);
    }

    /**
     * Uses the item in the main hand on the top face of a block, as a right click does. The smoke
     * test gives the item, then asks for the use with a system message. The server only accepts a
     * block within reach of the player.
     */
    private void useItemOn(int bx, int by, int bz) throws IOException {
        int packetId = profile.id("playUseItemOnOut");
        if (packetId < 0 || !positionKnown) {
            log("cannot use an item now (Minecraft " + profile.minecraft() + ", position known " + positionKnown + ")");
            return;
        }
        // BlockPos.asLong: 26 bits of x, 26 bits of z, 12 bits of y.
        long pos = ((long) (bx & 0x3FFFFFF) << 38) | ((long) (bz & 0x3FFFFFF) << 12) | (by & 0xFFF);
        // Main hand, face up (Direction ordinal 1), hit at the middle of the face, not inside.
        send(new Buf(packetId)
                .varInt(0)
                .i64(pos)
                .varInt(1)
                .f32(0.5f)
                .f32(1.0f)
                .f32(0.5f)
                .bool(false)
                .varInt(++useSequence));
        log("used the held item on " + bx + " " + by + " " + bz);
    }

    /**
     * Sends the position. The server may have closed the connection right after sending its
     * disconnect packet: a failed write then stops the reports and the client reads on, so that
     * packet and its reason are not lost.
     */
    private void reportPosition() {
        try {
            sendPosition();
        } catch (IOException e) {
            log("position report failed (" + e.getMessage() + "), reading on");
            positionKnown = false;
        }
    }

    /**
     * On 1.20.1 and 1.21.1 the server moves its chunk tracking (which chunks load and tick around
     * the player) only when the client reports a position, not when it accepts a teleport. The
     * client sends its position after each teleport, then every second, as a vanilla client does
     * when it stands still.
     */
    private void sendPosition() throws IOException {
        // The last byte is 0, not on ground: a boolean on 1.20.1 and 1.21.1, a flag byte on 26.3.
        send(new Buf(profile.id("playMovePlayerPosRotOut"))
                .f64(x)
                .f64(y)
                .f64(z)
                .f32(yRot)
                .f32(xRot)
                .u8(0));
        // On 26.3 the server accepts one position per client tick, and a client tick ends with this
        // packet. 1.20.1 and 1.21.1 have no such packet.
        if (profile.id("playClientTickEndOut") >= 0) {
            send(new Buf(profile.id("playClientTickEndOut")));
        }
        lastMoveSent = System.currentTimeMillis();
    }

    private Buf clientInformation(int packetId) {
        Buf info = new Buf(packetId)
                .string("en_us")
                .u8(viewDistance)
                .varInt(0)
                .bool(true)
                .u8(0x7f)
                .varInt(1)
                .bool(false)
                .bool(true);
        if (profile.particleStatusInClientInfo()) {
            info.varInt(0);
        }
        return info;
    }

    private int disconnected(String reason) {
        log("disconnected by the server, joined " + joined + ", reason: " + reason);
        return EXIT_DISCONNECTED;
    }

    private void send(Buf buf) throws IOException {
        byte[] body = buf.bytes();
        ByteArrayOutputStream frame = new ByteArrayOutputStream();
        if (compressionThreshold >= 0) {
            ByteArrayOutputStream inner = new ByteArrayOutputStream();
            if (body.length >= compressionThreshold) {
                writeVarInt(inner, body.length);
                Deflater deflater = new Deflater();
                deflater.setInput(body);
                deflater.finish();
                byte[] chunk = new byte[8192];
                while (!deflater.finished()) {
                    inner.write(chunk, 0, deflater.deflate(chunk));
                }
                deflater.end();
            } else {
                writeVarInt(inner, 0);
                inner.write(body);
            }
            body = inner.toByteArray();
        }
        writeVarInt(frame, body.length);
        frame.write(body);
        out.write(frame.toByteArray());
        out.flush();
    }

    private byte[] readPacket(int firstByte) throws IOException, DataFormatException {
        int length = readVarInt(in, firstByte);
        if (length < 0 || length > MAX_PACKET) {
            throw new IOException("bad packet length " + length);
        }
        byte[] frame = new byte[length];
        in.readFully(frame);
        if (compressionThreshold < 0) {
            return frame;
        }
        DataInputStream frameIn = new DataInputStream(new ByteArrayInputStream(frame));
        int dataLength = readVarInt(frameIn);
        byte[] rest = frameIn.readAllBytes();
        if (dataLength == 0) {
            return rest;
        }
        if (dataLength > MAX_PACKET) {
            throw new IOException("bad uncompressed length " + dataLength);
        }
        Inflater inflater = new Inflater();
        inflater.setInput(rest);
        byte[] data = new byte[dataLength];
        int done = 0;
        while (done < dataLength && !inflater.finished()) {
            int read = inflater.inflate(data, done, dataLength - done);
            if (read == 0 && inflater.needsInput()) {
                break;
            }
            done += read;
        }
        inflater.end();
        if (done < dataLength) {
            throw new IOException("compressed packet ended after " + done + " of " + dataLength + " bytes");
        }
        return data;
    }

    private static byte[] readExactly(DataInputStream input, int length) throws IOException {
        byte[] bytes = input.readNBytes(length);
        if (bytes.length < length) {
            throw new EOFException();
        }
        return bytes;
    }

    private static String readString(DataInputStream input) throws IOException {
        int length = readVarInt(input);
        if (length < 0 || length > MAX_PACKET) {
            throw new IOException("bad string length " + length);
        }
        return new String(readExactly(input, length), StandardCharsets.UTF_8);
    }

    static int readVarInt(InputStream input) throws IOException {
        int first = input.read();
        if (first < 0) {
            throw new EOFException();
        }
        return readVarInt(input, first);
    }

    private static int readVarInt(InputStream input, int firstByte) throws IOException {
        int value = 0;
        int b = firstByte;
        for (int shift = 0; shift < 35; shift += 7) {
            if (shift > 0) {
                b = input.read();
                if (b < 0) {
                    throw new EOFException();
                }
            }
            value |= (b & 0x7f) << shift;
            if ((b & 0x80) == 0) {
                return value;
            }
        }
        throw new IOException("VarInt too long");
    }

    private static void writeVarInt(OutputStream output, int value) throws IOException {
        while ((value & ~0x7f) != 0) {
            output.write((value & 0x7f) | 0x80);
            value >>>= 7;
        }
        output.write(value);
    }

    private static void log(String message) {
        System.out.println("[join-bot] " + message);
        System.out.flush();
    }

    /** A serverbound packet being built: its id, then its fields in protocol order. */
    private static final class Buf {
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        Buf(int packetId) {
            if (packetId < 0) {
                throw new IllegalStateException("packet not available in this protocol version");
            }
            varInt(packetId);
        }

        Buf varInt(int value) {
            try {
                writeVarInt(bytes, value);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            return this;
        }

        Buf string(String value) {
            byte[] utf8 = value.getBytes(StandardCharsets.UTF_8);
            varInt(utf8.length);
            return raw(utf8);
        }

        Buf raw(byte[] value) {
            bytes.write(value, 0, value.length);
            return this;
        }

        Buf bool(boolean value) {
            return u8(value ? 1 : 0);
        }

        Buf u8(int value) {
            bytes.write(value);
            return this;
        }

        Buf u16(int value) {
            return u8(value >>> 8).u8(value & 0xff);
        }

        Buf i32(int value) {
            return i64High(value, 4);
        }

        Buf i64(long value) {
            return i64High(value, 8);
        }

        Buf f32(float value) {
            return i32(Float.floatToIntBits(value));
        }

        Buf f64(double value) {
            return i64(Double.doubleToLongBits(value));
        }

        Buf uuid(UUID value) {
            return i64(value.getMostSignificantBits()).i64(value.getLeastSignificantBits());
        }

        private Buf i64High(long value, int size) {
            for (int i = size - 1; i >= 0; i--) {
                bytes.write((int) (value >>> (8 * i)) & 0xff);
            }
            return this;
        }

        byte[] bytes() {
            return bytes.toByteArray();
        }
    }
}
