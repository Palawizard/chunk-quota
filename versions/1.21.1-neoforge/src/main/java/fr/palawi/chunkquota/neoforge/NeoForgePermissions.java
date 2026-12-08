package fr.palawi.chunkquota.neoforge;

import fr.palawi.chunkquota.core.ModInfo;
import fr.palawi.chunkquota.core.Permission;
import fr.palawi.chunkquota.mc.Game;
import fr.palawi.chunkquota.mc.PermissionCheck;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;

/**
 * The nodes of PERM-01 through NeoForge's {@code PermissionAPI}, so a permission mod decides; a
 * node it does not define falls back to the node's op level.
 */
final class NeoForgePermissions implements PermissionCheck {
    private final Map<Permission, PermissionNode<Boolean>> nodes = new EnumMap<>(Permission.class);

    NeoForgePermissions() {
        for (Permission permission : Permission.values()) {
            nodes.put(
                    permission,
                    new PermissionNode<>(
                            ModInfo.MOD_ID,
                            permission.path(),
                            PermissionTypes.BOOLEAN,
                            (player, uuid, context) ->
                                    player != null && Game.hasOpLevel(player, permission.opLevel())));
        }
    }

    void gather(PermissionGatherEvent.Nodes event) {
        nodes.values().forEach(event::addNodes);
    }

    @Override
    public boolean has(ServerPlayer player, Permission permission) {
        return PermissionAPI.getPermission(player, nodes.get(permission));
    }
}
