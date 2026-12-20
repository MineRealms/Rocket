package cn.minerealms.ImmersiveAstra.environment.weather;

import cn.minerealms.ImmersiveAstra.planetary.PlanetContent;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** One field outcrop per selected chunk. No block entity, fluid source or forced neighbour load. */
public final class WeatherGeology extends Feature<NoneFeatureConfiguration> {
    private static final Map<String,String> VENTS = Map.of(
            "io_caldera", "sulfur_fumarole", "titan_methane_basin", "methane_geyser",
            "enceladus_fissures", "ice_geyser", "ceres_ice_faults", "brine_fumarole");
    private static final String[] ROCKS = {"io","titan","enceladus","ceres","europa","pluto","ganymede","barnarda_c"};
    private static Supplier<? extends Item> screen;

    public static void register(BiFunction<String,Supplier<Block>,Supplier<? extends Block>> blocks,
                                BiFunction<String,Supplier<Item>,Supplier<? extends Item>> items) {
        for (String body : ROCKS) registerRock(body + "_sinter", false, blocks, items);
        for (String vent : new java.util.TreeSet<>(VENTS.values())) registerRock(vent, true, blocks, items);
        screen = items.apply("field_screen", () -> new Item(new Item.Properties().durability(180)));
    }

    private static void registerRock(String name, boolean vent,
                                     BiFunction<String,Supplier<Block>,Supplier<? extends Block>> blocks,
                                     BiFunction<String,Supplier<Item>,Supplier<? extends Item>> items) {
        var block = blocks.apply(name, () -> {
            var properties = Block.Properties.of().strength(2.6f, 5).requiresCorrectToolForDrops()
                    .sound(SoundType.STONE).lightLevel(s -> name.equals("sulfur_fumarole") ? 9 : 0);
            return vent ? new Vent(properties.noOcclusion()) : new Block(properties);
        });
        items.apply(name, () -> new BlockItem(block.get(), new Item.Properties()));
    }

    static class Vent extends Block {
        Vent(Properties properties) { super(properties); }

        @Override public void animateTick(net.minecraft.world.level.block.state.BlockState state,
                net.minecraft.world.level.Level level, BlockPos pos, net.minecraft.util.RandomSource random) {
            if (!level.isEmptyBlock(pos.above())) return;
            var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(this).getPath();
            String body = switch (id) {
                case "sulfur_fumarole" -> "io";
                case "methane_geyser" -> "titan";
                case "ice_geyser" -> "enceladus";
                default -> "ceres";
            };
            var dimension = level.dimension().location();
            if (!dimension.getNamespace().equals("immersiveastra") || !dimension.getPath().equals(body)) return;
            var particle = switch (id) {
                case "sulfur_fumarole" -> net.minecraft.core.particles.ParticleTypes.SMOKE;
                case "ice_geyser" -> net.minecraft.core.particles.ParticleTypes.SNOWFLAKE;
                default -> net.minecraft.core.particles.ParticleTypes.CLOUD;
            };
            level.addParticle(particle, pos.getX()+.5, pos.getY()+.92, pos.getZ()+.5,
                    random.nextGaussian()*.012, .08 + random.nextDouble()*.06, random.nextGaussian()*.012);
        }
    }

    static Item screen() { return screen.get(); }
    public WeatherGeology() { super(NoneFeatureConfiguration.CODEC); }

    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        var level = context.level();
        var world = level.getLevel().dimension().location();
        if (!world.getNamespace().equals("immersiveastra")) return false;
        var random = context.random();
        if (random.nextInt(4) != 0) return false;
        int x = (context.origin().getX() & ~15) + 4 + random.nextInt(8);
        int z = (context.origin().getZ() & ~15) + 4 + random.nextInt(8);
        var center = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE_WG,x,z)-1, z);
        var key = level.getBiome(center).unwrapKey().map(k -> k.location()).orElse(null);
        if (key == null) return false;
        String vent = VENTS.get(key.getPath());
        String body = world.getPath();
        if (!key.getNamespace().equals("immersiveastra") || !key.getPath().startsWith(body + "_")
                || java.util.Arrays.stream(ROCKS).noneMatch(body::equals)) return false;
        Block cap = PlanetContent.block("geo_" + body + "_01");
        Block stone = PlanetContent.block("geo_" + body + "_02");
        var rock = block(body + "_sinter");
        if (!level.getBlockState(center).isSolid() || !level.getFluidState(center).isEmpty()) return false;
        boolean placed = false;
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            int r2 = dx*dx + dz*dz;
            if (r2 > 4 + random.nextInt(6)) continue;
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG,x+dx,z+dz)-1;
            if (Math.abs(y-center.getY()) > 2) continue;
            var at = new BlockPos(x+dx,y,z+dz);
            var state = level.getBlockState(at);
            if (!state.is(cap) && !state.is(stone) && !state.is(rock)
                    && !state.is(net.minecraft.world.level.block.Blocks.SMOOTH_BASALT)) continue;
            placed |= level.setBlock(at, (r2 == 0 && vent != null ? block(vent) : rock).defaultBlockState(), 2);
            if (vent != null && r2 >= 2 && r2 <= 5 && level.isEmptyBlock(at.above()) && random.nextBoolean())
                level.setBlock(at.above(), rock.defaultBlockState(), 2);
        }
        return placed;
    }

    private static Block block(String id) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("immersiveastra",id));
    }
}
