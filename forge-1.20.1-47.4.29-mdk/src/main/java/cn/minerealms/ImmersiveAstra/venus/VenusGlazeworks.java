package cn.minerealms.ImmersiveAstra.venus;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

final class VenusGlazeworks {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ExampleMod.MODID);
    static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ExampleMod.MODID);
    static final RegistryObject<Block> FLUE = tile("venus_flue", 5);
    static final RegistryObject<Block> INLAY = tile("venus_glaze_inlay", 0);
    static final RegistryObject<Block> BRICK = tile("venus_fireclay", 0);
    static final RegistryObject<Block> LAMP = tile("venus_iris_lamp", 14);
    static final RegistryObject<Block> AMBER = BLOCKS.register("venus_amber_altar", TempleAltar::new);
    static final RegistryObject<Block> JADE = BLOCKS.register("venus_jade_altar", TempleAltar::new);
    static final RegistryObject<Block> VIGIL = BLOCKS.register("venus_vigil_altar", TempleAltar::new);
    static final RegistryObject<Item> CINDER = ITEMS.register("venus_hushed_cinder", () -> new Item(new Item.Properties()));
    static final RegistryObject<Block> KILN = block("venus_glaze_kiln", Kiln::new);
    static final RegistryObject<Item> FRIT = ITEMS.register("venus_frit", () -> new Item(new Item.Properties()));
    static final RegistryObject<Item> GLASS = ITEMS.register("venus_echo_glass", () -> new Item(new Item.Properties()));
    static final RegistryObject<Item> PROBE = ITEMS.register("venus_well_probe", WellProbe::new);

    private static RegistryObject<Block> tile(String name, int light) {
        return block(name, () -> new Block(BlockBehaviour.Properties.copy(Blocks.DEEPSLATE_BRICKS)
                .lightLevel(state -> light)));
    }

    private static RegistryObject<Block> block(String name, Supplier<Block> type) {
        var block = BLOCKS.register(name, type);
        ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    static void register(IEventBus bus) {
        TempleHorror.register(bus);
        BLOCKS.register(bus);
        ITEMS.register(bus);
    }

    static void display(CreativeModeTab.Output output) {
        ITEMS.getEntries().forEach(item -> output.accept(item.get()));
    }

    static final class Kiln extends Block {
        static final IntegerProperty STAGE = IntegerProperty.create("stage", 0, 3);
        static final int INTERVAL = 60;

        Kiln() {
            super(Properties.copy(Blocks.DEEPSLATE_BRICKS).pushReaction(PushReaction.BLOCK)
                    .lightLevel(state -> 3 + state.getValue(STAGE) * 4));
            registerDefaultState(defaultBlockState().setValue(STAGE, 0));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(STAGE);
        }

        @Override public boolean hasAnalogOutputSignal(BlockState state) { return true; }

        @Override public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
            return state.getValue(STAGE) * 5;
        }

        private static boolean heated(Level level, BlockPos pos) {
            if (!level.dimension().equals(VenusContent.VENUS) && !level.getBlockState(pos.below()).is(Blocks.MAGMA_BLOCK))
                return false;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos flue = pos.below().relative(side);
                if (!level.hasChunkAt(flue) || !level.getBlockState(flue).is(FLUE.get())) return false;
            }
            return true;
        }

        private void advance(ServerLevel level, BlockPos pos, BlockState state, int stage) {
            level.setBlockAndUpdate(pos, state.setValue(STAGE, stage));
            level.playSound(null, pos, stage == 3 ? SoundEvents.AMETHYST_BLOCK_CHIME : SoundEvents.FIRE_EXTINGUISH,
                    SoundSource.BLOCKS, 0.5f, 0.65f + stage * 0.2f);
            if (stage == 1 || stage == 2) level.scheduleTick(pos, this, INTERVAL);
        }

        @Override public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            int stage = state.getValue(STAGE);
            // Cold kilns retain their charge, with no polling until a player restarts them.
            if ((stage == 1 || stage == 2) && heated(level, pos)) advance(level, pos, state, stage + 1);
        }

        @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                                InteractionHand hand, BlockHitResult hit) {
            if (player.isSpectator() || !player.mayBuild() || !level.mayInteract(player, pos))
                return InteractionResult.PASS;
            if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
            int stage = state.getValue(STAGE);
            ItemStack held = player.getItemInHand(hand);
            String message;
            if (stage == 3) {
                advance(server, pos, state, 0);
                give(player, GLASS.get());
                if (held.is(DeepVenus.PASS.get())) give(player, INLAY.get().asItem());
                message = "finished";
            } else if (!heated(level, pos)) {
                message = "cold";
            } else if (stage > 0) {
                server.scheduleTick(pos, this, INTERVAL);
                message = "firing";
            } else if (held.is(FRIT.get())) {
                if (!player.getAbilities().instabuild) held.shrink(1);
                advance(server, pos, state, 1);
                message = "firing";
            } else {
                message = "empty";
            }
            player.displayClientMessage(Component.translatable("glaze.immersiveastra." + message), true);
            return InteractionResult.CONSUME;
        }

        private static void give(Player player, Item item) {
            var stack = item.getDefaultInstance();
            if (!player.addItem(stack)) player.drop(stack, false);
        }
    }

    private VenusGlazeworks() {}
}
