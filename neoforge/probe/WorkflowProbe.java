package test;

import cn.minerealms.ImmersiveAstra.workflow.SignalPipeCover;
import cn.minerealms.ImmersiveAstra.workflow.WorkflowGraph;
import cn.minerealms.ImmersiveAstra.workflow.WorkflowSignalPort;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.block.FluidPipeBlock;
import com.gregtechceu.gtceu.common.blockentity.FluidPipeBlockEntity;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;

/** Runs only inside the isolated server probe, never in the released mod. */
public final class WorkflowProbe {
    private static final String PACKAGE = "cn.minerealms.ImmersiveAstra.workflow.";
    private static final String GRAPH = """
            {"schema":1,"name":"Probe","nodes":[
              {"id":"start","type":"manual","x":0,"y":0,"params":{}},
              {"id":"later","type":"delay","x":160,"y":0,"params":{"ticks":40}}
            ],"links":[{"from":"start","out":"next","to":"later","in":"in"}]}
            """;

    private static void check(boolean condition, String detail) {
        if (!condition) throw new AssertionError("Workflow: " + detail);
    }

    public static void test(ServerLevel level, ServerPlayer player) {
        try {
            graph(player);
            var origin = new BlockPos(98, 235, 98);
            var pipe = origin.east(4);
            for (var pos : new BlockPos[]{origin, origin.west(), pipe}) {
                check(level.getBlockState(pos).isAir(), "occupied probe space " + pos);
            }
            boolean shift = player.isShiftKeyDown();
            try {
                port(level, player, origin);
                pipes(level, player, pipe);
            } finally {
                player.setShiftKeyDown(shift);
                level.removeBlock(origin.west(), false);
                level.removeBlock(origin, false);
                level.removeBlock(pipe, false);
            }
            System.out.println("ASTRA_WORKFLOW_PASS graph enqueue resume redstone GT_meter GT_gate");
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("Workflow probe could not access internal state", ex);
        }
    }

    private static void graph(ServerPlayer player) throws ReflectiveOperationException {
        var graph = WorkflowGraph.read(GRAPH);
        check(graph.wiringIssues().isEmpty() && WorkflowGraph.read(graph.write()).links.equals(graph.links),
                "graph did not round-trip");
        check(WorkflowGraph.read(GRAPH.replace("\"in\":\"in\"", "\"in\":\"ticks\"")).wiringIssues()
                .containsValue("incompatible_ports"), "exec-to-number link accepted");
        var slotType = Class.forName(PACKAGE + "WorkflowStore$Slot");
        var constructor = slotType.getDeclaredConstructor(UUID.class, UUID.class, UUID.class);
        var draft = slotType.getDeclaredField("draft");
        var publish = slotType.getDeclaredMethod("publish", UUID.class, long.class);
        var manual = Class.forName(PACKAGE + "WorkflowProgram").getDeclaredMethod("manual", slotType);
        var save = slotType.getDeclaredMethod("save");
        var load = slotType.getDeclaredMethod("load", CompoundTag.class);
        for (var member : new java.lang.reflect.AccessibleObject[]{constructor, draft, publish, manual, save, load})
            member.setAccessible(true);
        var slot = constructor.newInstance(UUID.randomUUID(), UUID.randomUUID(), player.getUUID());
        draft.set(slot, graph);
        check(Boolean.FALSE.equals(manual.invoke(null, slot)), "unpublished program started");
        publish.invoke(slot, player.getUUID(), player.serverLevel().getGameTime());
        check(Boolean.TRUE.equals(manual.invoke(null, slot)), "manual event did not start");
        var saved = (CompoundTag) save.invoke(slot);
        var revisions = saved.getList("Revisions", net.minecraft.nbt.Tag.TAG_COMPOUND);
        check(revisions.size() == 1 && revisions.getCompound(0).getUUID("Actor").equals(player.getUUID()), "publish audit missing");
        var restored = load.invoke(null, saved.copy());
        check(Boolean.FALSE.equals(manual.invoke(null, restored)), "restored event entered twice");
        var runs = ((CompoundTag) save.invoke(restored)).getList("Runs", Tag.TAG_COMPOUND);
        check(runs.size() == 1 && runs.getCompound(0).getList("Queue", Tag.TAG_COMPOUND).size() == 1,
                "queued delay lost on reload");
    }

    private static void port(ServerLevel level, ServerPlayer player, BlockPos pos) throws ReflectiveOperationException {
        var block = (WorkflowSignalPort) WorkflowSignalPort.PORT.get();
        var state = block.defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        block.setPlacedBy(level, pos, state, player, new ItemStack(block));
        var tile = level.getBlockEntity(pos);
        var sample = tile.getClass().getDeclaredMethod("sample");
        sample.setAccessible(true);
        level.setBlockAndUpdate(pos.west(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        check(Integer.valueOf(15).equals(sample.invoke(tile)), "redstone input");
        player.setShiftKeyDown(true);
        block.useWithoutItem(state, level, pos, player, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        var data = tile.saveWithoutMetadata(level.registryAccess());
        check(data.getBoolean("IsOutput") && player.getUUID().equals(data.getUUID("Owner"))
                && Integer.valueOf(0).equals(sample.invoke(tile)), "owner mode switch or safe reset");
    }

    private static void pipes(ServerLevel level, ServerPlayer player, BlockPos pos) throws ReflectiveOperationException {
        var block = BuiltInRegistries.BLOCK.stream().filter(FluidPipeBlock.class::isInstance)
                .filter(value -> BuiltInRegistries.BLOCK.getKey(value).getPath().contains("steel"))
                .findFirst().orElseThrow();
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        var pipe = (FluidPipeBlockEntity) level.getBlockEntity(pos);
        var covers = pipe.getCoverContainer();
        for (var side : new Direction[]{Direction.WEST, Direction.EAST}) {
            var id = ResourceLocation.fromNamespaceAndPath("immersiveastra",
                    side == Direction.WEST ? "pipe_signal_meter" : "pipe_signal_gate");
            var definition = GTRegistries.COVERS.get(id);
            var stack = new ItemStack(BuiltInRegistries.ITEM.get(id));
            check(definition != null, "missing GT cover definition " + id);
            check(!stack.isEmpty(), "missing cover item " + id);
            // LDLib can scan a published cover before PipeCoverContainer calls markAllDirty().
            var pending = definition.createCoverBehavior(covers, side).getSyncStorage();
            pending.hasDirtySyncFields();
            pending.hasDirtyPersistedFields();
            check(covers.canPlaceCoverOnSide(definition, side), "pipe refused side " + side);
            check(covers.placeCoverOnSide(side, stack, definition, player), "cover cannot attach " + id);
        }
        var meter = (SignalPipeCover) covers.getCoverAtSide(Direction.WEST);
        var accepted = SignalPipeCover.class.getDeclaredField("acceptedIn");
        accepted.setAccessible(true);
        var input = pipe.getTankList(Direction.WEST);
        var output = pipe.getTankList(Direction.EAST);
        var water = new FluidStack(Fluids.WATER, 16);
        int possible = input.fill(water, FluidAction.SIMULATE);
        check(possible > 0 && accepted.getLong(meter) == 0, "simulation counted or blocked");
        check(input.fill(water, FluidAction.EXECUTE) == possible && accepted.getLong(meter) == possible,
                "real flow must count exactly once");
        check(SignalPipeCover.pipeBlocked(pipe, Direction.EAST)
                && output.fill(water, FluidAction.EXECUTE) == 0 && output.drain(1, FluidAction.EXECUTE).isEmpty(),
                "closed gate passed water");
        check(input.drain(possible, FluidAction.EXECUTE).getAmount() == possible, "meter drain");
        var drained = SignalPipeCover.class.getDeclaredField("acceptedOut");
        drained.setAccessible(true);
        check(drained.getLong(meter) == possible, "drain counted incorrectly");
    }
}
