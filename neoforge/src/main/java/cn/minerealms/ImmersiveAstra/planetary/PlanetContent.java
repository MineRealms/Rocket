package cn.minerealms.ImmersiveAstra.planetary;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class PlanetContent {
    private static final String MOD_ID = "immersiveastra";
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, MOD_ID);
    private static final Map<String, Supplier<? extends Block>> PLANET_BLOCKS = new LinkedHashMap<>();
    private static final Map<String, Supplier<? extends Item>> PLANET_ITEMS = new LinkedHashMap<>();
    private static final String[] PLANETS = {
            "luna", "mars", "asteroid_belt", "venus", "mercury", "proxima_centauri_b", "ceres",
            "jupiter_orbit", "io", "europa", "ganymede", "saturn_rings", "enceladus", "titan", "pluto", "barnarda_c"
    };
    private static final Set<String> LOOSE = Set.of("geo_saturn_rings_02", "geo_titan_01");
    private static final Set<String> GLAZING = Set.of(
            "geo_venus_04", "geo_europa_04", "geo_barnarda_c_04", "geo_saturn_rings_01"
    );
    private static final Set<String> POROUS_FACES = Set.of("geo_proxima_centauri_b_04", "geo_saturn_rings_04");
    private static final Set<String> ICE = Set.of(
            "geo_europa_01", "geo_europa_02", "geo_ganymede_02", "geo_enceladus_01", "geo_enceladus_02",
            "geo_pluto_02", "geo_titan_02"
    );

    private PlanetContent() {}

    public static void register(IEventBus bus) {
        for (String planet : PLANETS) {
            for (int slot = 1; slot <= 10; slot++) {
                String id = "geo_" + planet + "_" + (slot < 10 ? "0" : "") + slot;
                if (slot <= 6) {
                    boolean machine = slot >= 5;
                    var block = BLOCKS.register(id, () -> createBlock(id, machine));
                    PLANET_BLOCKS.put(id, block);
                    PLANET_ITEMS.put(id, ITEMS.register(id, () -> new BlockItem(block.get(), new Item.Properties())));
                } else {
                    PLANET_ITEMS.put(id, ITEMS.register(id, () -> new Item(new Item.Properties())));
                }
            }
        }
        BLOCKS.register(bus);
        ITEMS.register(bus);
    }

    private static Block createBlock(String id, boolean machine) {
        var mined = Block.Properties.of().requiresCorrectToolForDrops();
        if (machine) return new Workstation(mined.strength(3.5F, 8).sound(SoundType.METAL));
        if (GLAZING.contains(id)) return new TransparentBlock(mined.noOcclusion().strength(0.8F, 1.5F).sound(SoundType.GLASS));
        if (POROUS_FACES.contains(id)) return new Block(mined.noOcclusion().strength(1.5F, 3).sound(SoundType.METAL));
        if (LOOSE.contains(id)) return new Block(mined.strength(0.7F).sound(SoundType.GRAVEL));
        if (ICE.contains(id)) return new Block(mined.strength(1.2F, 3).sound(SoundType.GLASS));
        return new Block(mined.strength(2, 6).sound(SoundType.STONE));
    }

    public static void display(CreativeModeTab.Output output) {
        PLANET_ITEMS.values().forEach(item -> output.accept(item.get()));
    }

    public static Block block(String id) {
        return PLANET_BLOCKS.get(id).get();
    }

    public static Item item(String id) {
        return PLANET_ITEMS.get(id).get();
    }

    private static final class Workstation extends HorizontalDirectionalBlock {
        private static final com.mojang.serialization.MapCodec<Workstation> CODEC = simpleCodec(Workstation::new);

        private Workstation(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
        }

        @Override
        public com.mojang.serialization.MapCodec<Workstation> codec() {
            return CODEC;
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
        }

        @Override
        public BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            return rotate(state, mirror.getRotation(state.getValue(FACING)));
        }
    }
}
