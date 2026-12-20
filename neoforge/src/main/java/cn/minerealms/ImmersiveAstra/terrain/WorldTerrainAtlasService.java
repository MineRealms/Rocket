package cn.minerealms.ImmersiveAstra.terrain;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class WorldTerrainAtlasService {
    private static final ResourceLocation EARTH_ORBIT = ResourceLocation.fromNamespaceAndPath("gcyr", "overworld_orbit");

    private WorldTerrainAtlasService() {}

    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        OrbitalTerrainAtlas.tick(event.getServer());
    }

    static boolean eligible(ServerPlayer player) {
        return SpaceRuntime.TERRAIN.get() && player.isAlive() && (player.level().dimension().equals(Level.OVERWORLD) && player.getY() >= 300
                || player.level().dimension().equals(SpaceRuntime.host())
                || player.level().dimension().location().equals(EARTH_ORBIT));
    }

    static OrbitalTerrainAtlas.Cache data(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(AtlasData::new, (tag,registries) -> AtlasData.load(tag)), "rocket_terrain_atlas_v2");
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
        @Override public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
            return write(tag);
        }

        static AtlasData load(CompoundTag tag) {
            AtlasData data = new AtlasData();
            data.read(tag);
            return data;
        }
    }
}
