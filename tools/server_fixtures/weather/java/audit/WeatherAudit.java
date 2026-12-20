package audit;

import cn.minerealms.ImmersiveAstra.environment.weather.PlanetWeather;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="immersiveastra")
public final class WeatherAudit {
    private static final String[] BODIES = {"io","titan","ceres","enceladus","europa","ganymede","barnarda_c","pluto"};
    private static final String[] VENTS = {"io_caldera","titan_methane_basin","ceres_ice_faults","enceladus_fissures"};
    private static int index;
    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("immersiveastra",path);
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent tick) {
        if (!Boolean.getBoolean("ia.weather.check") || tick.phase != TickEvent.Phase.END || index >= BODIES.length) return;
        var server = tick.getServer();
        if (server.getTickCount() < 10 || server.getTickCount()%5 != 0) return;
        try {
            String body = BODIES[index];
            var level = server.getLevel(ResourceKey.create(Registries.DIMENSION,id(body)));
            if (level == null) throw new AssertionError("missing " + body);
            Map<String,BlockPos> areas = new HashMap<>();
            for (int x=-2048; x<=2048; x+=96) for (int z=-2048; z<=2048; z+=96) {
                var key = level.getUncachedNoiseBiome(x>>2,16,z>>2).unwrapKey().orElseThrow().location();
                areas.putIfAbsent(key.getPath(), new BlockPos(x,64,z));
            }
            System.out.println("IA_WEATHER_BIOMES "+body+" "+areas);
            if (areas.size()!=3 || !areas.containsKey(body)) throw new AssertionError("incomplete regions "+body);
            if (index < VENTS.length) checkVent(level,areas.get(VENTS[index]));
            if (++index == BODIES.length) {
                if (server.getRecipeManager().byKey(id("field_screen")).isEmpty()) throw new AssertionError("screen recipe");
                System.out.println("IA_WEATHER_PASS");
                server.halt(false);
            }
        } catch (Throwable problem) {
            index = BODIES.length;
            System.err.println("IA_WEATHER_FAIL "+problem);
            problem.printStackTrace();
            server.halt(false);
        }
    }

    private static void sampleWindow(ServerLevel level, BlockPos vent) {
        // Only this isolated fixture changes its clock. Restore even if an assertion trips.
        var clock = level.getServer().getWorldData().overworldData();
        long initial = clock.getGameTime();
        try {
            for (int second=0; second<2400; second++) {
                clock.setGameTime(second * 20L);
                if (PlanetWeather.sampling(level,vent.above()) == 1) {
                    System.out.println("IA_WEATHER_SAMPLING "+level.dimension().location()+" at second "+second);
                    return;
                }
            }
            throw new AssertionError("no live sampling window at "+vent);
        } finally {
            clock.setGameTime(initial);
        }
    }

    private static void checkVent(ServerLevel level, BlockPos start) {
        if (start == null) throw new AssertionError("vent biome");
        for (int i=0;i<25;i++) {
            int cx = (start.getX()>>4)+i%5-2, cz = (start.getZ()>>4)+i/5-2;
            var chunk = level.getChunk(cx,cz);
            for (int x=4;x<12;x++) for (int z=4;z<12;z++) {
                int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x,z);
                var at = new BlockPos(cx*16+x,y,cz*16+z);
                var key = BuiltInRegistries.BLOCK.getKey(chunk.getBlockState(at).getBlock());
                if (key.getPath().endsWith("_geyser") || key.getPath().endsWith("_fumarole")) {
                    System.out.println("IA_WEATHER_VENT "+key+" "+at);
                    sampleWindow(level,at);
                    return;
                }
            }
        }
        throw new AssertionError("no natural vent near "+start);
    }
}
