package fr.palawi.chunkquota.core.config;

import fr.palawi.chunkquota.core.rules.RuleSet;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * {@code config/chunkquota.json} (CFG-01). Missing keys take their default, unknown keys stay
 * where they are when the file is written back, and a known key with a wrong type or range is an
 * error that names it. Every action is off by default. Structure and file handling copied from
 * the maintainer's mod Chunk Pruner.
 */
public final class Config {
    private static final int DAY_SECONDS = 86_400;
    private static final int MAX_COUNT = 10_000;
    private static final Pattern DIMENSION_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    /** The starter rules (RULE-04): alert only, as every action is off by default. */
    static final String STARTER_RULES = """
            [
              {"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 48},
              {"name": "spawners", "kind": "blocks", "targets": ["minecraft:spawner"], "limit": 8},
              {"name": "farm-animals", "kind": "entities", "targets": ["minecraft:cow", "minecraft:mooshroom", "minecraft:sheep",
                "minecraft:pig", "minecraft:chicken", "minecraft:goat", "minecraft:rabbit"], "limit": 60},
              {"name": "villagers", "kind": "entities", "targets": ["minecraft:villager"], "limit": 40},
              {"name": "armor-stands", "kind": "entities", "targets": ["minecraft:armor_stand"], "limit": 32},
              {"name": "item-frames", "kind": "entities", "targets": ["minecraft:item_frame", "minecraft:glow_item_frame"], "limit": 64},
              {"name": "block-entities", "kind": "blocks", "targets": ["block_entities"], "limit": 1024}
            ]
            """;

    private final Map<String, Object> raw;
    private final Object rulesValue;
    private final RuleSet rules;
    private final int alertsCooldownSeconds;
    private final int alertsMaxLinesPerMinute;
    private final int markersLifetimeSeconds;
    private final int markersMaxPerShow;
    private final int incidentsKeep;
    private final int incidentsCloseAfterSeconds;
    private final List<String> ignoredDimensions;
    private final int recountSeconds;
    private final int recountChunksPerTick;
    private final int actionsMaxPerMinute;
    private final boolean denyEntities;
    private final boolean denyBlocks;
    private final boolean removeEntities;
    private final int removeEntitiesSeconds;
    private final int removeEntitiesMaxPerPass;
    private final boolean removeBlocks;
    private final int removeBlocksMaxPerPass;

    private Config(Map<String, Object> raw) throws JsonException {
        this.raw = raw;
        rulesValue = raw.containsKey("rules") ? raw.get("rules") : Json.parse(STARTER_RULES);
        rules = RuleSet.read(rulesValue, "rules");
        Map<String, Object> alerts = object(raw, "alerts", "alerts");
        alertsCooldownSeconds = whole(alerts, "alerts.cooldownSeconds", 300, 0, DAY_SECONDS);
        alertsMaxLinesPerMinute = whole(alerts, "alerts.maxLinesPerMinute", 10, 1, 1000);
        Map<String, Object> markers = object(raw, "markers", "markers");
        markersLifetimeSeconds = whole(markers, "markers.lifetimeSeconds", 60, 1, 3600);
        markersMaxPerShow = whole(markers, "markers.maxPerShow", 16, 1, 256);
        Map<String, Object> incidents = object(raw, "incidents", "incidents");
        incidentsKeep = whole(incidents, "incidents.keep", 200, 1, MAX_COUNT);
        incidentsCloseAfterSeconds = whole(incidents, "incidents.closeAfterSeconds", 60, 0, DAY_SECONDS);
        ignoredDimensions = dimensions(object(raw, "dimensions", "dimensions"));
        Map<String, Object> recount = object(raw, "recount", "recount");
        recountSeconds = whole(recount, "recount.seconds", 300, 1, DAY_SECONDS);
        recountChunksPerTick = whole(recount, "recount.chunksPerTick", 4, 1, 1000);
        Map<String, Object> actions = object(raw, "actions", "actions");
        actionsMaxPerMinute = whole(actions, "actions.maxPerMinute", 20, 0, MAX_COUNT);
        denyEntities = bool(object(actions, "actions.denyEntities", "denyEntities"), "actions.denyEntities.enabled");
        denyBlocks = bool(object(actions, "actions.denyBlocks", "denyBlocks"), "actions.denyBlocks.enabled");
        Map<String, Object> removeEntitiesObject = object(actions, "actions.removeEntities", "removeEntities");
        removeEntities = bool(removeEntitiesObject, "actions.removeEntities.enabled");
        removeEntitiesSeconds = whole(removeEntitiesObject, "actions.removeEntities.seconds", 60, 1, DAY_SECONDS);
        removeEntitiesMaxPerPass = whole(removeEntitiesObject, "actions.removeEntities.maxPerPass", 50, 0, MAX_COUNT);
        Map<String, Object> removeBlocksObject = object(actions, "actions.removeBlocks", "removeBlocks");
        removeBlocks = bool(removeBlocksObject, "actions.removeBlocks.enabled");
        removeBlocksMaxPerPass = whole(removeBlocksObject, "actions.removeBlocks.maxPerPass", 16, 0, MAX_COUNT);
    }

    public static Config defaults() {
        try {
            return new Config(new LinkedHashMap<>());
        } catch (JsonException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Config fromJson(String text) throws JsonException {
        String body = text.startsWith("\uFEFF") ? text.substring(1) : text;
        if (!(Json.parse(body) instanceof Map<?, ?> root)) {
            throw new JsonException("the config must be a JSON object");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> frozen = (Map<String, Object>) Json.freeze(root);
        return new Config(frozen);
    }

    public static Config load(Path file) throws IOException, JsonException {
        return fromJson(Files.readString(file, StandardCharsets.UTF_8));
    }

    /**
     * The config file, written first with the defaults when it does not exist. The defaults go
     * to a temporary file that is then moved in place, so a process killed meanwhile never leaves
     * a half-written config behind.
     */
    public static Config loadOrWriteDefaults(Path file) throws IOException, JsonException {
        if (!Files.exists(file)) {
            try {
                Files.createDirectories(file.toAbsolutePath().getParent());
                Path temp = file.resolveSibling(file.getFileName() + ".tmp");
                try (FileChannel channel = FileChannel.open(
                        temp,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.TRUNCATE_EXISTING,
                        StandardOpenOption.WRITE)) {
                    channel.write(ByteBuffer.wrap(defaults().toJson().getBytes(StandardCharsets.UTF_8)));
                    channel.force(true);
                }
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException e) {
                throw new IOException("cannot write the defaults to " + file + ": " + describe(e), e);
            }
        }
        try {
            return load(file);
        } catch (IOException e) {
            throw new IOException("cannot read " + file + ": " + describe(e), e);
        }
    }

    /** The exception's type with its message, which alone can be just a path or a length. */
    private static String describe(IOException e) {
        return e.getClass().getSimpleName() + (e.getMessage() == null ? "" : " (" + e.getMessage() + ")");
    }

    /**
     * The config the mod runs on at startup (CFG-02): the file's, or the defaults (notify only)
     * with the error when the file cannot be read or has an error; the file is then left as it
     * is.
     */
    public static Loaded startup(Path file) {
        try {
            return new Loaded(loadOrWriteDefaults(file), null);
        } catch (IOException e) {
            return new Loaded(defaults(), e.getMessage());
        } catch (JsonException e) {
            return new Loaded(defaults(), file + ": " + e.getMessage());
        }
    }

    /** @param error null when the file was read; otherwise why the defaults are in use */
    public record Loaded(Config config, String error) {}

    /** The known keys with the values in use, in the order of CFG-01. */
    public Map<String, Object> effective() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("alerts", map("cooldownSeconds", alertsCooldownSeconds, "maxLinesPerMinute", alertsMaxLinesPerMinute));
        out.put("markers", map("lifetimeSeconds", markersLifetimeSeconds, "maxPerShow", markersMaxPerShow));
        out.put("incidents", map("keep", incidentsKeep, "closeAfterSeconds", incidentsCloseAfterSeconds));
        out.put("dimensions", map("ignored", ignoredDimensions));
        out.put("rules", rulesValue);
        out.put("recount", map("seconds", recountSeconds, "chunksPerTick", recountChunksPerTick));
        Map<String, Object> actions = map("maxPerMinute", actionsMaxPerMinute);
        actions.put("denyEntities", map("enabled", denyEntities));
        actions.put("denyBlocks", map("enabled", denyBlocks));
        Map<String, Object> removeEntitiesMap = map("enabled", removeEntities, "seconds", removeEntitiesSeconds);
        removeEntitiesMap.put("maxPerPass", removeEntitiesMaxPerPass);
        actions.put("removeEntities", removeEntitiesMap);
        actions.put("removeBlocks", map("enabled", removeBlocks, "maxPerPass", removeBlocksMaxPerPass));
        out.put("actions", actions);
        return out;
    }

    /**
     * The file content: every key of the file as it was (all checked when it was read, unknown
     * keys included), plus the missing known keys with their default.
     */
    public String toJson() {
        return Json.write(addMissing(raw, effective()));
    }

    private static Map<String, Object> addMissing(Map<String, Object> original, Map<String, Object> known) {
        Map<String, Object> out = new LinkedHashMap<>(original);
        known.forEach((key, value) -> {
            if (!original.containsKey(key)) {
                out.put(key, value);
            } else if (value instanceof Map<?, ?> inner && original.get(key) instanceof Map<?, ?> existing) {
                @SuppressWarnings("unchecked")
                Map<String, Object> e = (Map<String, Object>) existing;
                @SuppressWarnings("unchecked")
                Map<String, Object> v = (Map<String, Object>) inner;
                out.put(key, addMissing(e, v));
            }
        });
        return out;
    }

    private static Map<String, Object> map(Object... keysAndValues) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            out.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return out;
    }

    private static String lastPart(String name) {
        return name.substring(name.lastIndexOf('.') + 1);
    }

    private static int whole(Map<String, Object> map, String name, int fallback, int min, int max)
            throws JsonException {
        String key = lastPart(name);
        if (!map.containsKey(key)) {
            return fallback;
        }
        if (map.get(key) instanceof BigDecimal number) {
            try {
                int result = number.intValueExact();
                if (result >= min && result <= max) {
                    return result;
                }
            } catch (ArithmeticException e) {
                // not a whole number in range: reported below
            }
        }
        throw new JsonException(name + " must be a whole number from " + min + " to " + max);
    }

    /** A boolean key whose default is false: every action is off until turned on. */
    private static boolean bool(Map<String, Object> map, String name) throws JsonException {
        String key = lastPart(name);
        if (!map.containsKey(key)) {
            return false;
        }
        if (map.get(key) instanceof Boolean b) {
            return b;
        }
        throw new JsonException(name + " must be true or false");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Map<String, Object> map, String name, String key) throws JsonException {
        if (!map.containsKey(key)) {
            return Map.of();
        }
        if (map.get(key) instanceof Map<?, ?> inner) {
            return (Map<String, Object>) inner;
        }
        throw new JsonException(name + " must be an object");
    }

    private static List<String> dimensions(Map<String, Object> dimensions) throws JsonException {
        if (!dimensions.containsKey("ignored")) {
            return List.of();
        }
        if (!(dimensions.get("ignored") instanceof List<?> list)) {
            throw new JsonException("dimensions.ignored must be a list of dimension ids");
        }
        List<String> result = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            if (!(list.get(i) instanceof String id) || !DIMENSION_ID.matcher(id).matches()) {
                throw new JsonException(
                        "dimensions.ignored[" + i + "] must be a dimension id such as \"minecraft:the_end\"");
            }
            if (!result.contains(id)) {
                result.add(id);
            }
        }
        return List.copyOf(result);
    }

    public RuleSet rules() {
        return rules;
    }

    public int alertsCooldownSeconds() {
        return alertsCooldownSeconds;
    }

    public int alertsMaxLinesPerMinute() {
        return alertsMaxLinesPerMinute;
    }

    public int markersLifetimeSeconds() {
        return markersLifetimeSeconds;
    }

    public int markersMaxPerShow() {
        return markersMaxPerShow;
    }

    public int incidentsKeep() {
        return incidentsKeep;
    }

    public int incidentsCloseAfterSeconds() {
        return incidentsCloseAfterSeconds;
    }

    public List<String> ignoredDimensions() {
        return ignoredDimensions;
    }

    public int recountSeconds() {
        return recountSeconds;
    }

    public int recountChunksPerTick() {
        return recountChunksPerTick;
    }

    public int actionsMaxPerMinute() {
        return actionsMaxPerMinute;
    }

    public boolean denyEntities() {
        return denyEntities;
    }

    public boolean denyBlocks() {
        return denyBlocks;
    }

    public boolean removeEntities() {
        return removeEntities;
    }

    public int removeEntitiesSeconds() {
        return removeEntitiesSeconds;
    }

    public int removeEntitiesMaxPerPass() {
        return removeEntitiesMaxPerPass;
    }

    public boolean removeBlocks() {
        return removeBlocks;
    }

    public int removeBlocksMaxPerPass() {
        return removeBlocksMaxPerPass;
    }
}
