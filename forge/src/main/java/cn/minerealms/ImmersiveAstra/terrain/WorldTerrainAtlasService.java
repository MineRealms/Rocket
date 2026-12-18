package cn.minerealms.ImmersiveAstra.terrain;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.Config;
import cn.minerealms.ImmersiveAstra.dimension.SpaceDimension;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

@Mod.EventBusSubscriber(modid = IA.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WorldTerrainAtlasService {
    private static final ResourceLocation EARTH_ORBIT = ResourceLocation.fromNamespaceAndPath("gcyr", "overworld_orbit");

    private WorldTerrainAtlasService() {}

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        OrbitalTerrainAtlas.tick(event.getServer());
    }

    static boolean eligible(ServerPlayer player) {
        return Config.generateOrbitalTerrain && player.isAlive() && (player.level().dimension().equals(Level.OVERWORLD) && player.getY() >= 300
                || player.level().dimension().equals(SpaceDimension.SPACE_DIMENSION)
                || player.level().dimension().location().equals(EARTH_ORBIT));
    }

    static OrbitalTerrainAtlas.Cache data(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(AtlasData::load, AtlasData::new, "rocket_terrain_atlas_v2");
    }

    public static String status(ServerPlayer player) { return OrbitalTerrainAtlas.status(player); }

    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        IaCommands.mount(event.getDispatcher(), IaCommands.admin()
                .then(Commands.literal("terrain").then(Commands.literal("status").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    context.getSource().sendSuccess(() -> Component.literal(status(player)), false); return 1;
                })).then(Commands.literal("refresh").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    data(player.server.overworld()).clear();
                    // Refresh all viewers of this shared source to avoid a completed cursor retaining stale data.
                    OrbitalTerrainAtlas.reset();
                    context.getSource().sendSuccess(() -> Component.literal("Terrain cache cleared; active views will resample without loading chunks."), false);
                    return 1;
                }))));
    }

    @SubscribeEvent public static void blockChanged(BlockEvent.BreakEvent event) { invalidateColumn(event); }
    @SubscribeEvent public static void blockPlaced(BlockEvent.EntityPlaceEvent event) { invalidateColumn(event); }
    private static void invalidateColumn(BlockEvent event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension().equals(Level.OVERWORLD))
            OrbitalTerrainAtlas.invalidate(level, event.getPos());
    }

    @SubscribeEvent public static void loaded(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension().equals(Level.OVERWORLD)
                && event.getChunk() instanceof LevelChunk chunk && level.getServer().isSameThread()) {
            // Enqueue coordinates only. Chunk loading may still be in progress during this callback.
            var pos = chunk.getPos();
            OrbitalTerrainAtlas.revisit(level, pos.getMinBlockX(), pos.getMinBlockZ());
        }
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        OrbitalTerrainAtlas.logout(event.getEntity().getUUID());
    }
    @SubscribeEvent public static void stop(ServerStoppingEvent event) { OrbitalTerrainAtlas.reset(); }

    private static final class AtlasData extends OrbitalTerrainAtlas.Cache {
        @Override public CompoundTag save(CompoundTag tag) {
            return write(tag);
        }

        static AtlasData load(CompoundTag tag) {
            AtlasData data = new AtlasData();
            data.read(tag);
            return data;
        }
    }
}
