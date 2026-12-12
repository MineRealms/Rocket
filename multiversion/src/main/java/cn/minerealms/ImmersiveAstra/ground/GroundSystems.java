package cn.minerealms.ImmersiveAstra.ground;

import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.hv.MissionControl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.LinkedHashMap;
import java.util.Map;

/** Ground hardware for a preloaded vehicle. Its controller is at the launch axis, not the front wall. */
public final class GroundSystems {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("immersiveastra");
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("immersiveastra");
    public static final DeferredBlock<Block> LP0 = register("proto_launch_pad", HvVehicle.P01);
    public static final DeferredBlock<Block> LP1 = register("light_launch_pad", HvVehicle.L10);
    public static final DeferredBlock<Block> LP2 = register("medium_launch_pad", HvVehicle.C20);
    public static final DeferredBlock<Block> LP3 = register("heavy_launch_pad", HvVehicle.H40);
    public static final DeferredBlock<Block> CONSOLE = register("mission_control", null);

    private GroundSystems() {}

    private static DeferredBlock<Block> register(String name, HvVehicle vehicle) {
        DeferredBlock<Block> block = BLOCKS.register(name, () -> new GroundBlock(vehicle));
        ITEMS.registerSimpleBlockItem(block);
        return block;
    }

    public static void init(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        bus.addListener(GroundSystems::creative);
    }

    private static void creative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(CreativeModeTabs.FUNCTIONAL_BLOCKS) && ModList.get().isLoaded("gtceu")) {
            event.accept(LP0.get());
            event.accept(LP1.get());
            event.accept(LP2.get());
            event.accept(LP3.get());
            event.accept(CONSOLE.get());
        }
    }

    public static void addRecipes(RecipeOutput output) {
        if (ModList.get().isLoaded("gtceu")) GroundRecipes.register(output);
    }

    public static Block controller(HvVehicle vehicle) {
        return switch (vehicle) {
            case P01 -> LP0.get();
            case L10 -> LP1.get();
            case C20 -> LP2.get();
            case H40 -> LP3.get();
        };
    }

    private static int radius(HvVehicle vehicle) {
        return vehicle.foundationDepth() / 2;
    }

    private static Block gt(String name) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("gtceu", name)).orElseThrow();
    }

    private static Block cell(int x, int y, int z, HvVehicle vehicle) {
        int half = vehicle.foundationWidth() / 2;
        int deep = radius(vehicle);
        if (x == 0 && z == 0 && y == vehicle.foundationHeight() - 1) return controller(vehicle);
        if (z == deep && y == 1) {
            if (x == 0) return CONSOLE.get();
            if (x == -half) return gt("hv_input_bus");
            if (x == -half + 1 || x == -half + 2) return gt("hv_input_hatch");
            if (x == half - 1) return gt("hv_energy_input_hatch");
            if (x == half) return gt("hv_output_bus");
        }
        if (y == 0 || Math.abs(x) == half || Math.abs(z) == deep || (x == 0 && z == 0))
            return gt("solid_machine_casing");
        return Blocks.AIR;
    }

    /** Build guide and fixture helper. Includes every interior air position. Does not touch a level. */
    public static Map<BlockPos, Block> layout(BlockPos pad, HvVehicle vehicle, Direction front) {
        if (!front.getAxis().isHorizontal()) throw new IllegalArgumentException("Expected horizontal front");
        Map<BlockPos, Block> result = new LinkedHashMap<>();
        int half = vehicle.foundationWidth() / 2;
        int deep = radius(vehicle);
        BlockPos base = pad.below(vehicle.foundationHeight() - 1);
        for (int y = 0; y < vehicle.foundationHeight(); y++) {
            for (int z = -deep; z <= deep; z++) {
                BlockPos row = base.above(y).relative(front, z);
                for (int x = -half; x <= half; x++) {
                    result.put(row.relative(front.getClockWise(), x), cell(x, y, z, vehicle));
                }
            }
        }
        return result;
    }

    private static boolean is(ServerLevel level, BlockPos pos, Block block) {
        return !level.isOutsideBuildHeight(pos) && level.getWorldBorder().isWithinBounds(pos)
                && level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                && (block == Blocks.AIR ? level.getBlockState(pos).isAir() : level.getBlockState(pos).is(block));
    }

    private static boolean formed(ServerLevel level, BlockPos pad, HvVehicle vehicle, Direction front) {
        if (!ModList.get().isLoaded("gtceu") || !is(level, pad, controller(vehicle))) return false;
        int half = vehicle.foundationWidth() / 2;
        int deep = radius(vehicle);
        var right = front.getClockWise();
        var pos = new BlockPos.MutableBlockPos();
        int base = pad.getY() + 1 - vehicle.foundationHeight();
        for (int y = 0; y < vehicle.foundationHeight(); y++) {
            for (int z = -deep; z <= deep; z++) {
                for (int x = -half; x <= half; x++) {
                    pos.set(pad.getX() + right.getStepX() * x + front.getStepX() * z,
                            base + y, pad.getZ() + right.getStepZ() * x + front.getStepZ() * z);
                    if (!is(level, pos, cell(x, y, z, vehicle))) return false;
                }
            }
        }
        return true;
    }

    /** A console only binds through a complete structure. An unloaded chunk cannot satisfy a check. */
    public static BlockPos console(ServerLevel level, BlockPos pad, HvVehicle vehicle) {
        if (!is(level, pad, controller(vehicle))) return null;
        for (Direction front : Direction.Plane.HORIZONTAL) {
            BlockPos pos = pad.below(vehicle.foundationHeight() - 2).relative(front, radius(vehicle));
            if (is(level, pos, CONSOLE.get()) && formed(level, pad, vehicle, front)) return pos;
        }
        return null;
    }

    public static BlockPos pad(ServerLevel level, BlockPos console, HvVehicle vehicle) {
        if (!is(level, console, CONSOLE.get())) return null;
        for (Direction front : Direction.Plane.HORIZONTAL) {
            BlockPos pad = console.above(vehicle.foundationHeight() - 2).relative(front.getOpposite(), radius(vehicle));
            if (formed(level, pad, vehicle, front)) return pad;
        }
        return null;
    }

    public static boolean ready(ServerLevel level, BlockPos pad, HvVehicle vehicle) {
        if (console(level, pad, vehicle) == null) return false;
        int half = vehicle == HvVehicle.P01 ? 3 : 4;
        int clear = (int) Math.ceil(vehicle.height + 3);
        for (BlockPos pos : BlockPos.betweenClosed(pad.offset(-half, 1, -half), pad.offset(half, clear, half))) {
            if (!is(level, pos, Blocks.AIR)) return false;
        }
        return true;
    }

    private static final class GroundBlock extends Block {
        private final HvVehicle vehicle;

        private GroundBlock(HvVehicle vehicle) {
            super(BlockBehaviour.Properties.of().sound(SoundType.METAL)
                    .requiresCorrectToolForDrops().strength(5, 12));
            this.vehicle = vehicle;
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                   BlockHitResult hit) {
            // Let the held kit receive its Item.useOn callback on a pad.
            if (vehicle != null && !player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
            if (player instanceof ServerPlayer owner) {
                if (vehicle == null) {
                    MissionControl.use(owner, pos);
                } else {
                    int height = vehicle.foundationHeight();
                    String status = ready(owner.serverLevel(), pos, vehicle) ? "ready" : "incomplete";
                    owner.displayClientMessage(Component.translatable("astra.ground." + status, vehicle.display,
                            vehicle.foundationWidth(), 2 * radius(vehicle) + 1, height), true);
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
