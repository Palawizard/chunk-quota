package fr.palawi.chunkquota.mc;

import fr.palawi.chunkquota.core.ModInfo;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Logs the first time each game hook fires, when the server runs with
 * {@code -Dchunkquota.hookTrace=true}. The smoke test turns it on to prove that every hook is
 * reached on the real server; otherwise a hook pays one boolean check.
 */
public final class HookTrace {
    private static final boolean ENABLED = Boolean.getBoolean("chunkquota.hookTrace");
    private static final Logger LOGGER = LoggerFactory.getLogger(ModInfo.MOD_ID);
    private static final Set<String> SEEN = ConcurrentHashMap.newKeySet();

    private HookTrace() {}

    public static boolean enabled() {
        return ENABLED;
    }

    public static void reached(String hook, String detail) {
        if (ENABLED && SEEN.add(hook)) {
            LOGGER.info("[{}] hook {} reached: {}", ModInfo.MOD_ID, hook, detail);
        }
    }
}
