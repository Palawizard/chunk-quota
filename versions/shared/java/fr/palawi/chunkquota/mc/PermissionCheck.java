package fr.palawi.chunkquota.mc;

import fr.palawi.chunkquota.core.Permission;
import net.minecraft.server.level.ServerPlayer;

/** Answers a permission node for an online player; each loader gives its own. */
@FunctionalInterface
public interface PermissionCheck {
    /** The op level of each node, for a loader with no permission API. */
    PermissionCheck OP_LEVELS = (player, permission) -> Game.hasOpLevel(player, permission.opLevel());

    boolean has(ServerPlayer player, Permission permission);
}
