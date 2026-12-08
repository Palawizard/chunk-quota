package fr.palawi.chunkquota.mc;

import fr.palawi.chunkquota.core.ModInfo;
import fr.palawi.chunkquota.core.alert.AlertMessages;
import fr.palawi.chunkquota.core.alert.CommandLines;
import fr.palawi.chunkquota.core.config.Config;
import fr.palawi.chunkquota.core.count.ChunkCounter;
import fr.palawi.chunkquota.core.count.ChunkKeys;
import fr.palawi.chunkquota.core.count.DimensionCounts;
import fr.palawi.chunkquota.core.count.RecountSchedule;
import fr.palawi.chunkquota.core.incident.Incident;
import fr.palawi.chunkquota.core.incident.IncidentRegistry;
import fr.palawi.chunkquota.core.incident.Position;
import fr.palawi.chunkquota.core.incident.UnplacedIncidents;
import fr.palawi.chunkquota.core.rules.RuleKind;
import fr.palawi.chunkquota.core.rules.RuleSet;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The mod's state for one server run: the config, the counts and their incidents, the recount
 * pass. Made before the levels load, dropped when the server stops. The game hooks call the static
 * methods; they do nothing off the server thread, and the recount fixes what they missed.
 */
public final class QuotaServer {
    private static final Logger LOGGER = LoggerFactory.getLogger(ModInfo.MOD_ID);
    private static final int TICKS_PER_SECOND = 20;
    private static volatile QuotaServer current;

    private final MinecraftServer server;
    private final String configError;
    private final ChunkCounter<BlockState, EntityType<?>> counter;
    private final RecountSchedule<RecountTarget> recount;
    private final Reference2ObjectOpenHashMap<Level, DimensionCounts<BlockState, EntityType<?>>> dimensions =
            new Reference2ObjectOpenHashMap<>();
    private final UnplacedIncidents unplaced;
    private final StaffAlerts alerts;
    private final List<String> unknownTargets;
    private final boolean reloadWroteDefaults;
    private long ticks;
    private String reloadError;
    private int closedByReload;
    private int recountedChunks;
    private int driftChunks;

    private record RecountTarget(ServerLevel level, long chunk) {}

    /**
     * @param previous the state of the config before a reload, whose incidents, loaded chunks and
     *     counts go on; null at startup
     * @param wroteDefaults whether the reload found no file and wrote the defaults
     */
    private QuotaServer(
            MinecraftServer server, Config config, String configError, QuotaServer previous, boolean wroteDefaults) {
        this.server = server;
        this.configError = configError;
        this.reloadWroteDefaults = wroteDefaults;
        RuleSet rules = config.rules();
        unknownTargets = rules.unknownTargets(BlockStateFacts.INSTANCE, EntityTypeFacts.INSTANCE);
        if (!unknownTargets.isEmpty()) {
            LOGGER.warn("[{}] {}", ModInfo.MOD_ID, CommandLines.unknownTargetsText(unknownTargets));
        }
        int closeAfterTicks = config.incidentsCloseAfterSeconds() * TICKS_PER_SECOND;
        var blockMatcher = rules.matcher(RuleKind.BLOCKS, BlockStateFacts.INSTANCE);
        var entityMatcher = rules.matcher(RuleKind.ENTITIES, EntityTypeFacts.INSTANCE);
        recount = new RecountSchedule<>(config.recountSeconds() * TICKS_PER_SECOND, config.recountChunksPerTick());
        if (previous == null) {
            IncidentRegistry incidents = new IncidentRegistry(rules, config.incidentsKeep(), closeAfterTicks);
            counter = new ChunkCounter<>(
                    rules, blockMatcher, entityMatcher, incidents, config.ignoredDimensions(), this::opened);
            unplaced = new UnplacedIncidents();
        } else {
            ticks = previous.ticks;
            IncidentRegistry incidents = previous.counter
                    .incidents()
                    .reloaded(
                            rules,
                            config.ignoredDimensions(),
                            config.incidentsKeep(),
                            closeAfterTicks,
                            ticks,
                            incident -> {
                                previous.logClosed(incident);
                                closedByReload++;
                            });
            counter = previous.counter.reloaded(
                    rules, blockMatcher, entityMatcher, incidents, config.ignoredDimensions(), this::opened);
            unplaced = previous.unplaced;
            unplaced.dropClosed();
            recount.passSoon();
        }
        alerts = new StaffAlerts(
                server,
                config.alertsCooldownSeconds(),
                config.alertsMaxLinesPerMinute(),
                previous == null ? null : previous.alerts);
    }

    /** Reads the config (CFG-02) and starts counting; called before the levels load. */
    public static void start(MinecraftServer server) {
        Config.Loaded loaded = Config.startup(configFile());
        if (loaded.error() != null) {
            LOGGER.error("[{}] config error, defaults in use (notify only): {}", ModInfo.MOD_ID, loaded.error());
        }
        current = new QuotaServer(server, loaded.config(), loaded.error(), null, false);
        LOGGER.info(
                "[{}] {} rules, recount every {} s",
                ModInfo.MOD_ID,
                loaded.config().rules().size(),
                loaded.config().recountSeconds());
    }

    /** The state of the running server, for the commands; null when no server runs. */
    public static QuotaServer current() {
        return current;
    }

    /**
     * {@code /chunkquota reload} (CFG-02): reads the file again and applies it as a whole, or keeps
     * the config in use. A missing file is written with the defaults, as at startup.
     *
     * @return the error that kept the config in use, or null when the new config applies
     */
    public static String reload() {
        QuotaServer state = onServerThread();
        if (state == null) {
            return "the server is not running";
        }
        boolean missing = !Files.exists(configFile());
        Config.Loaded loaded = Config.startup(configFile());
        if (loaded.error() != null) {
            LOGGER.error("[{}] reload failed, previous config kept: {}", ModInfo.MOD_ID, loaded.error());
            state.reloadError = loaded.error();
            return loaded.error();
        }
        if (missing) {
            LOGGER.warn("[{}] reload found no config file, defaults written to {}", ModInfo.MOD_ID, configFile());
        }
        state.placeRemaining();
        QuotaServer next = new QuotaServer(state.server, loaded.config(), null, state, missing);
        next.countEntitiesAgain();
        current = next;
        int rules = loaded.config().rules().size();
        LOGGER.info("[{}] config reloaded: {} {}", ModInfo.MOD_ID, rules, rules == 1 ? "rule" : "rules");
        return null;
    }

    static Path configFile() {
        return ChunkQuotaMod.configDir().resolve(ModInfo.MOD_ID + ".json");
    }

    /**
     * After a reload, every loaded entity counts again with the new rules and this state, so its
     * moves and removals keep being followed; the old marks would be ignored until the recount.
     */
    private void countEntitiesAgain() {
        for (ServerLevel level : server.getAllLevels()) {
            DimensionCounts<BlockState, EntityType<?>> dimension = dimension(level);
            LongIterator chunks = ChunkScan.entityChunks(level).iterator();
            while (chunks.hasNext()) {
                long chunk = chunks.nextLong();
                dimension.entitiesCounted(chunk, recountEntities(dimension, level, chunk), ticks);
            }
        }
    }

    /** The targets of this config that name nothing the game knows. */
    public List<String> unknownTargets() {
        return unknownTargets;
    }

    /** The incidents the reload that made this state closed. */
    public int closedByReload() {
        return closedByReload;
    }

    /** Whether the reload that made this state found no file and wrote the defaults. */
    public boolean reloadWroteDefaults() {
        return reloadWroteDefaults;
    }

    /** The error of the config file at startup, or null; a failed reload keeps the config in use. */
    public String configError() {
        return configError;
    }

    /** The error of the last reload, which kept this config in use; null when there was none. */
    public String reloadError() {
        return reloadError;
    }

    public ChunkCounter<BlockState, EntityType<?>> counter() {
        return counter;
    }

    public StaffAlerts alerts() {
        return alerts;
    }

    /** The loaded chunks counted, ignored dimensions left out. */
    public int countedChunks() {
        int chunks = 0;
        for (DimensionCounts<BlockState, EntityType<?>> dimension : counter.dimensions()) {
            chunks += dimension.ignored() ? 0 : dimension.loadedChunks().size();
        }
        return chunks;
    }

    public static void stop() {
        current = null;
    }

    public static void serverTick() {
        QuotaServer state = onServerThread();
        if (state != null) {
            state.tick();
        }
    }

    /** Tags may have changed (datapack reload). */
    public static void tagsChanged() {
        QuotaServer state = onServerThread();
        if (state != null) {
            state.counter.tagsChanged();
        }
    }

    public static void chunkLoaded(LevelChunk chunk) {
        QuotaServer state = onServerThread();
        if (state == null || !(chunk.getLevel() instanceof ServerLevel level)) {
            return;
        }
        DimensionCounts<BlockState, EntityType<?>> dimension = state.dimension(level);
        if (dimension.ignored()) {
            dimension.chunkLoaded(chunk.getPos().toLong(), null, state.now());
        } else {
            dimension.chunkLoaded(chunk.getPos().toLong(), ChunkScan.blockCounts(dimension, chunk), state.now());
            state.placeOpened(dimension, level, chunk);
        }
    }

    public static void chunkUnloaded(LevelChunk chunk) {
        QuotaServer state = onServerThread();
        if (state != null && chunk.getLevel() instanceof ServerLevel level) {
            state.dimension(level).chunkUnloaded(chunk.getPos().toLong());
        }
    }

    public static void blockChanged(LevelChunk chunk, BlockPos pos, BlockState old, BlockState now) {
        QuotaServer state = onServerThread();
        if (state == null || !(chunk.getLevel() instanceof ServerLevel level)) {
            return;
        }
        DimensionCounts<BlockState, EntityType<?>> dimension = state.dimension(level);
        int[] oldRules = dimension.blockRules(old);
        int[] newRules = dimension.blockRules(now);
        if (oldRules != newRules) {
            dimension.blockChanged(
                    chunk.getPos().toLong(), oldRules, newRules, pos.getX(), pos.getY(), pos.getZ(), state.now());
        }
    }

    public static void entityAdded(Entity entity) {
        QuotaServer state = onServerThread();
        if (state == null || !(entity.level() instanceof ServerLevel level)) {
            return;
        }
        DimensionCounts<BlockState, EntityType<?>> dimension = state.dimension(level);
        int[] rules = dimension.entityRules(entity.getType());
        if (rules.length == 0 || ChunkScan.exemption(entity).exempt()) {
            ((CountedEntity) entity).chunkquota$count(null);
            return;
        }
        BlockPos pos = entity.blockPosition();
        long chunk = ChunkScan.chunkOf(pos);
        ((CountedEntity) entity).chunkquota$count(new EntityCount(state, dimension, rules, chunk));
        dimension.entityAdded(chunk, rules, pos.getX(), pos.getY(), pos.getZ(), state.now());
    }

    /** The entity's section changed; {@code sectionKey} is its new one. */
    public static void entityMoved(Entity entity, long sectionKey) {
        QuotaServer state = onServerThread();
        EntityCount count = ((CountedEntity) entity).chunkquota$count();
        if (state == null || count == null || count.state() != state) {
            return;
        }
        long chunk = ChunkKeys.pack(SectionPos.x(sectionKey), SectionPos.z(sectionKey));
        long from = count.chunk();
        if (chunk != from) {
            count.chunk(chunk);
            BlockPos pos = entity.blockPosition();
            count.dimension().entityMoved(from, chunk, count.rules(), pos.getX(), pos.getY(), pos.getZ(), state.now());
        }
    }

    public static void entityRemoved(Entity entity, Entity.RemovalReason reason) {
        QuotaServer state = onServerThread();
        EntityCount count = ((CountedEntity) entity).chunkquota$count();
        if (state == null || count == null || count.state() != state) {
            return;
        }
        ((CountedEntity) entity).chunkquota$count(null);
        boolean unloaded =
                reason == Entity.RemovalReason.UNLOADED_TO_CHUNK || reason == Entity.RemovalReason.UNLOADED_WITH_PLAYER;
        count.dimension().entityRemoved(count.chunk(), count.rules(), unloaded, state.now());
    }

    private static QuotaServer onServerThread() {
        QuotaServer state = current;
        return state != null && state.server.isSameThread() ? state : null;
    }

    /** The ticks this server ran with the game: {@code /tick freeze} stops them, and a reload keeps them. */
    private long now() {
        return ticks;
    }

    DimensionCounts<BlockState, EntityType<?>> dimension(Level level) {
        DimensionCounts<BlockState, EntityType<?>> dimension = dimensions.get(level);
        if (dimension == null) {
            dimension = counter.dimension(Game.dimensionId(level));
            dimensions.put(level, dimension);
        }
        return dimension;
    }

    private void tick() {
        placeRemaining();
        if (!Game.runsNormally(server)) {
            return;
        }
        ticks++;
        counter.incidents().tick(now(), this::logClosed);
        alerts.tick(now());
        if (recount.tick(this::recountTargets, this::recount)) {
            LOGGER.debug(
                    "[{}] recount pass done: {} chunks, {} with drift", ModInfo.MOD_ID, recountedChunks, driftChunks);
            recountedChunks = 0;
            driftChunks = 0;
        }
    }

    private List<RecountTarget> recountTargets() {
        List<RecountTarget> targets = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            if (dimension(level).ignored()) {
                continue;
            }
            LongIterator chunks = dimension(level).loadedChunks().iterator();
            while (chunks.hasNext()) {
                targets.add(new RecountTarget(level, chunks.nextLong()));
            }
        }
        return targets;
    }

    /** Counts a loaded chunk again (CNT-03), exemptions included; skips a chunk unloaded since. */
    private void recount(RecountTarget target) {
        DimensionCounts<BlockState, EntityType<?>> dimension = dimension(target.level());
        long key = target.chunk();
        LevelChunk chunk = dimension.loaded(key)
                ? target.level().getChunkSource().getChunkNow(ChunkKeys.x(key), ChunkKeys.z(key))
                : null;
        if (chunk == null) {
            return;
        }
        int[] entityCounts =
                target.level().areEntitiesLoaded(key) ? recountEntities(dimension, target.level(), key) : null;
        recountedChunks++;
        if (dimension.recounted(key, ChunkScan.blockCounts(dimension, chunk), entityCounts, now())) {
            driftChunks++;
            LOGGER.debug(
                    "[{}] recount fixed chunk {} {} in {}",
                    ModInfo.MOD_ID,
                    ChunkKeys.x(key),
                    ChunkKeys.z(key),
                    dimension.id());
        }
        placeOpened(dimension, target.level(), chunk);
    }

    private int[] recountEntities(DimensionCounts<BlockState, EntityType<?>> dimension, ServerLevel level, long chunk) {
        int[] counts = new int[counter.rules().size()];
        ChunkScan.forEachEntity(level, chunk, entity -> {
            int[] rules = dimension.entityRules(entity.getType());
            if (rules.length == 0 || ChunkScan.exemption(entity).exempt()) {
                ((CountedEntity) entity).chunkquota$count(null);
                return;
            }
            ((CountedEntity) entity).chunkquota$count(new EntityCount(this, dimension, rules, chunk));
            for (int rule : rules) {
                counts[rule]++;
            }
        });
        return counts;
    }

    private void logClosed(Incident incident) {
        LOGGER.info(AlertMessages.consoleClosed(incident));
    }

    private void opened(Incident incident) {
        if (incident.position() == null) {
            unplaced.add(incident);
        } else {
            announce(incident);
        }
    }

    /** Logs a new incident (INC-02) and alerts staff (ALR-01). */
    private void announce(Incident incident) {
        LOGGER.info(AlertMessages.consoleOpened(incident));
        alerts.opened(incident, overInChunk(incident), now());
    }

    private List<AlertMessages.RuleCount> overInChunk(Incident incident) {
        DimensionCounts<BlockState, EntityType<?>> dimension = counter.dimension(incident.dimension());
        List<AlertMessages.RuleCount> over = new ArrayList<>();
        for (int rule = 0; rule < counter.rules().size(); rule++) {
            int limit = counter.rules().get(rule).limit();
            int count = rule == incident.rule() ? incident.count() : dimension.count(incident.chunk(), rule);
            if (dimension.applies(rule) && count > limit) {
                over.add(new AlertMessages.RuleCount(counter.rules().get(rule).name(), count, limit));
            }
        }
        return over;
    }

    /**
     * Gives the incidents opened in this chunk at its load or its recount the first block or entity
     * of their rule there (CNT-04), then logs them.
     */
    private void placeOpened(
            DimensionCounts<BlockState, EntityType<?>> dimension, ServerLevel level, LevelChunk chunk) {
        for (Incident incident : unplaced.take(dimension.id(), chunk.getPos().toLong())) {
            place(incident, dimension, level, chunk);
        }
    }

    /**
     * Places the incidents a lower count opened, which a reload that lowers a limit allows (a
     * removal over the new limit before the recount reaches the chunk), each in its own chunk.
     * Done at the next tick, out of the removal hooks.
     */
    private void placeRemaining() {
        if (unplaced.isEmpty()) {
            return;
        }
        for (Incident incident : unplaced.takeAll()) {
            ServerLevel level = level(incident.dimension());
            LevelChunk chunk = level == null
                    ? null
                    : level.getChunkSource().getChunkNow(ChunkKeys.x(incident.chunk()), ChunkKeys.z(incident.chunk()));
            if (chunk == null) {
                announce(incident);
            } else {
                place(incident, dimension(level), level, chunk);
            }
        }
    }

    private void place(
            Incident incident,
            DimensionCounts<BlockState, EntityType<?>> dimension,
            ServerLevel level,
            LevelChunk chunk) {
        int rule = incident.rule();
        incident.position(
                counter.rules().get(rule).kind() == RuleKind.BLOCKS
                        ? ChunkScan.firstBlock(dimension, chunk, rule)
                        : firstEntity(level, chunk.getPos().toLong(), rule));
        announce(incident);
    }

    private ServerLevel level(String dimensionId) {
        for (ServerLevel level : server.getAllLevels()) {
            if (Game.dimensionId(level).equals(dimensionId)) {
                return level;
            }
        }
        return null;
    }

    private Position firstEntity(ServerLevel level, long chunk, int rule) {
        Position[] found = new Position[1];
        ChunkScan.forEachEntity(level, chunk, entity -> {
            EntityCount count = ((CountedEntity) entity).chunkquota$count();
            if (found[0] == null && count != null && count.state() == this && ChunkScan.contains(count.rules(), rule)) {
                BlockPos pos = entity.blockPosition();
                found[0] = new Position(pos.getX(), pos.getY(), pos.getZ());
            }
        });
        return found[0];
    }
}
