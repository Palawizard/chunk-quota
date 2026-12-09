package fr.palawi.chunkquota.core.rules;

import fr.palawi.chunkquota.core.config.Json;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Real block and entity type facts of NeoForge 1.21.1, read from
 * {@code target-facts-1.21.1-neoforge.json}: registry ids, tags with nested tags resolved, mob
 * categories, and which blocks hold a block entity, taken from the game's sources and data.
 */
public final class GameFacts {
    /** One block or entity type; tests use it as the band's key, compared by identity. */
    public record Type(String id, String category, boolean blockEntity, Set<String> tags) {}

    static final Map<String, Type> ENTITY_TYPES;
    static final Map<String, Type> BLOCKS;
    private static final Map<String, Type> STATES = new HashMap<>();

    static {
        try (InputStream in = GameFacts.class.getResourceAsStream("/target-facts-1.21.1-neoforge.json")) {
            Map<?, ?> root = (Map<?, ?>) Json.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            ENTITY_TYPES = types((Map<?, ?>) root.get("entityTypes"));
            BLOCKS = types((Map<?, ?>) root.get("blocks"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private GameFacts() {}

    private static Map<String, Type> types(Map<?, ?> entries) {
        Map<String, Type> out = new LinkedHashMap<>();
        entries.forEach((id, value) -> {
            Map<?, ?> fact = (Map<?, ?>) value;
            Set<String> tags = Set.copyOf(
                    ((List<?>) fact.get("tags")).stream().map(String::valueOf).toList());
            out.put(
                    (String) id,
                    new Type(
                            (String) id,
                            (String) fact.get("category"),
                            Boolean.TRUE.equals(fact.get("blockEntity")),
                            tags));
        });
        return out;
    }

    public static Type entity(String id) {
        return require(ENTITY_TYPES, id);
    }

    public static Type block(String id) {
        return require(BLOCKS, id);
    }

    /**
     * A block state written as {@code minecraft:water[level=0]}, with its block's facts. Each call
     * with the same text gives the same object, as the game has one instance per state.
     */
    public static Type state(String state) {
        return STATES.computeIfAbsent(state, text -> {
            Type block = BLOCKS.get(text.split("\\[")[0]);
            if (block == null) {
                throw new IllegalArgumentException("no block of " + text + " in the fixture");
            }
            return new Type(block.id(), block.category(), block.blockEntity(), block.tags());
        });
    }

    private static Type require(Map<String, Type> types, String id) {
        Type type = types.get("minecraft:" + id);
        if (type == null) {
            throw new IllegalArgumentException("no " + id + " in the fixture");
        }
        return type;
    }

    /**
     * Facts as a band gives them, counting how often the matcher asks for each key. The ids and tags
     * it knows are those of blocks and entity types, or of one of them as a band's registry gives.
     */
    public static final class Facts implements TargetFacts<Type> {
        public final Map<Type, Integer> asked = new IdentityHashMap<>();
        private final List<Map<String, Type>> registries;

        public Facts() {
            this(List.of(BLOCKS, ENTITY_TYPES));
        }

        private Facts(List<Map<String, Type>> registries) {
            this.registries = registries;
        }

        public static Facts blocks() {
            return new Facts(List.of(BLOCKS));
        }

        public static Facts entities() {
            return new Facts(List.of(ENTITY_TYPES));
        }

        @Override
        public String id(Type key) {
            asked.merge(key, 1, Integer::sum);
            return key.id();
        }

        @Override
        public boolean hasTag(Type key, String tag) {
            return key.tags().contains(tag);
        }

        @Override
        public boolean inGroup(Type key, String group) {
            return group.equals("block_entities") ? key.blockEntity() : group.equals(key.category());
        }

        @Override
        public boolean knownId(String id) {
            return registries.stream().anyMatch(types -> types.containsKey(id));
        }

        @Override
        public boolean knownTag(String tag) {
            return registries.stream()
                    .flatMap(types -> types.values().stream())
                    .anyMatch(type -> type.tags().contains(tag));
        }
    }
}
