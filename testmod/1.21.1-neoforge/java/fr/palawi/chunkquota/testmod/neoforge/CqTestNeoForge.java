package fr.palawi.chunkquota.testmod.neoforge;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.horse.TraderLlama;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.WanderingTraderSpawner;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Dev-only helpers for the smoke test, as the {@code /cqtest} command:
 *
 * <ul>
 *   <li>{@code id entity|item|block <id>} answers the protocol id the join bot logs for that entity
 *       type, item or block (its default state);
 *   <li>{@code actionbar <player> <text>} sends the text to that player's action bar as a mod does,
 *       through the overlay flag of a system message;
 *   <li>{@code items <from> <to>} answers the total count of each item lying on the ground in the
 *       box, by item id;
 *   <li>{@code fakeplace <pos>} has a fake player place a hopper on top of the block at that
 *       position, as a machine of another mod does, and answers the result;
 *   <li>{@code trader} has the game's wandering trader spawner bring a trader with its llamas near
 *       a player, trying until its one in ten roll passes, and answers whether the trader is in the
 *       level, its llamas around it, how many of them it leads and the leads lying on the ground.
 * </ul>
 *
 * <p>An item named {@value #THROWING_ITEM} throws as it is dropped, as the loot of a broken modded
 * block or mob can.
 */
@Mod("cqtest")
public final class CqTestNeoForge {
    private static final Logger LOGGER = LoggerFactory.getLogger("cqtest");
    private static final String THROWING_ITEM = "cq-throw";

    public CqTestNeoForge() {
        NeoForge.EVENT_BUS.addListener(CqTestNeoForge::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(CqTestNeoForge::onEntityJoin);
        LOGGER.info("[cqtest] loaded on neoforge 1.21.1");
    }

    private static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof ItemEntity item) {
            Component name = item.getItem().get(DataComponents.CUSTOM_NAME);
            if (name != null && THROWING_ITEM.equals(name.getString())) {
                throw new IllegalStateException("The test item " + THROWING_ITEM + " was dropped");
            }
        }
    }

    private static void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(Commands.literal("cqtest")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("id")
                        .then(idOf("entity", BuiltInRegistries.ENTITY_TYPE))
                        .then(idOf("item", BuiltInRegistries.ITEM))
                        .then(Commands.literal("block")
                                .then(Commands.argument("id", ResourceLocationArgument.id())
                                        .executes(CqTestNeoForge::blockStateId))))
                .then(Commands.literal("actionbar")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("text", StringArgumentType.greedyString())
                                        .executes(CqTestNeoForge::actionBar))))
                .then(Commands.literal("items")
                        .then(Commands.argument("from", BlockPosArgument.blockPos())
                                .then(Commands.argument("to", BlockPosArgument.blockPos())
                                        .executes(CqTestNeoForge::items))))
                .then(Commands.literal("fakeplace")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(CqTestNeoForge::fakePlace)))
                .then(Commands.literal("trader").executes(CqTestNeoForge::trader)));
    }

    private static int trader(CommandContext<CommandSourceStack> context) {
        ServerLevel level = context.getSource().getServer().overworld();
        WanderingTraderSpawner spawner = new WanderingTraderSpawner(
                context.getSource().getServer().getWorldData().overworldData());
        try {
            Method spawn = WanderingTraderSpawner.class.getDeclaredMethod("spawn", ServerLevel.class);
            spawn.setAccessible(true);
            boolean spawned = false;
            for (int i = 0; i < 500 && !spawned; i++) {
                spawned = (boolean) spawn.invoke(spawner, level);
            }
            if (!spawned) {
                return answer(context, "trader not spawned");
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        Entity trader = level.getEntity(
                context.getSource().getServer().getWorldData().overworldData().getWanderingTraderId());
        if (trader == null) {
            return answer(context, "trader missing");
        }
        AABB around = trader.getBoundingBox().inflate(16);
        List<TraderLlama> llamas = level.getEntitiesOfClass(TraderLlama.class, around);
        long led = llamas.stream()
                .filter(llama -> llama.getLeashHolder() == trader)
                .count();
        int leads = level.getEntitiesOfClass(
                        ItemEntity.class, around, item -> item.getItem().is(Items.LEAD))
                .size();
        BlockPos at = trader.blockPosition();
        return answer(
                context,
                "trader at " + at.getX() + " " + at.getY() + " " + at.getZ() + " llamas " + llamas.size() + " led "
                        + led + " leads " + leads);
    }

    private static int fakePlace(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerLevel level = context.getSource().getLevel();
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(context, "pos");
        FakePlayer player = FakePlayerFactory.getMinecraft(level);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.HOPPER));
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        InteractionResult result =
                player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        return answer(context, "fakeplace " + result);
    }

    private static <T> LiteralArgumentBuilder<CommandSourceStack> idOf(String kind, Registry<T> registry) {
        return Commands.literal(kind)
                .then(Commands.argument("id", ResourceLocationArgument.id()).executes(context -> {
                    ResourceLocation id = ResourceLocationArgument.getId(context, "id");
                    if (!registry.containsKey(id)) {
                        return unknown(context, kind, id);
                    }
                    return answer(context, kind + " " + id + " " + registry.getId(registry.get(id)));
                }));
    }

    private static int blockStateId(CommandContext<CommandSourceStack> context) {
        ResourceLocation id = ResourceLocationArgument.getId(context, "id");
        if (!BuiltInRegistries.BLOCK.containsKey(id)) {
            return unknown(context, "block", id);
        }
        Block block = BuiltInRegistries.BLOCK.get(id);
        return answer(context, "block " + id + " " + Block.getId(block.defaultBlockState()));
    }

    private static int actionBar(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        player.displayClientMessage(Component.literal(StringArgumentType.getString(context, "text")), true);
        return answer(context, "actionbar sent to " + player.getGameProfile().getName());
    }

    private static int items(CommandContext<CommandSourceStack> context) {
        AABB box = AABB.encapsulatingFullBlocks(
                BlockPosArgument.getBlockPos(context, "from"), BlockPosArgument.getBlockPos(context, "to"));
        Map<String, Integer> totals = new TreeMap<>();
        for (ItemEntity item : context.getSource().getLevel().getEntitiesOfClass(ItemEntity.class, box)) {
            ItemStack stack = item.getItem();
            totals.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(), Integer::sum);
        }
        StringBuilder text = new StringBuilder("items");
        totals.forEach((id, count) -> text.append(' ').append(id).append('=').append(count));
        return answer(context, text.toString());
    }

    private static int answer(CommandContext<CommandSourceStack> context, String text) {
        context.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int unknown(CommandContext<CommandSourceStack> context, String kind, ResourceLocation id) {
        context.getSource().sendFailure(Component.literal("Unknown " + kind + " " + id));
        return 0;
    }
}
