package fr.palawi.chunkquota.neoforge;

import fr.palawi.chunkquota.core.ModInfo;
import fr.palawi.chunkquota.mc.ChunkQuotaMod;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(ModInfo.MOD_ID)
public final class ChunkQuotaNeoForge {
    private static final Logger LOGGER = LoggerFactory.getLogger(ModInfo.MOD_ID);

    public ChunkQuotaNeoForge(ModContainer container) {
        NeoForgePermissions permissions = new NeoForgePermissions();
        NeoForge.EVENT_BUS.addListener(PermissionGatherEvent.Nodes.class, permissions::gather);
        ChunkQuotaMod.init(container.getModInfo().getVersion().toString(), FMLPaths.CONFIGDIR.get(), permissions);
        LOGGER.info(ModInfo.loadedLine("neoforge", "1.21-1.21.4"));
    }
}
