package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.block.PipeBlock;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.pipenet.IPipeNode;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.common.item.behavior.IntCircuitBehaviour;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.core.registries.BuiltInRegistries;

/** Optional GT classes stay behind the ModList check in CrewOrders / CrewOrder. */
final class LineGT {
    private LineGT() {}

    static boolean isPipe(Block block) { return block instanceof PipeBlock; }

    static LinePlan capture(ServerLevel level, UUID owner, String name, BlockPos a, BlockPos b) {
        var lo = new BlockPos(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()));
        var hi = new BlockPos(Math.max(a.getX(),b.getX()),Math.max(a.getY(),b.getY()),Math.max(a.getZ(),b.getZ()));
        var delta = hi.subtract(lo);
        if (delta.getX()>=20 || delta.getZ()>=20 || delta.getY()>=4)
            throw new IllegalArgumentException("框选范围最大 20×4×20");
        List<LinePlan.Cell> cells = new ArrayList<>();
        boolean gt = false;
        for (var at : BlockPos.betweenClosed(lo,hi)) {
            if (!level.hasChunkAt(at) || !CrewSpace.mayUse(level,at,owner))
                throw new IllegalArgumentException("未加载或未获授权 " + at.toShortString());
            var state = level.getBlockState(at);
            if (state.isAir()) continue;
            var block = state.getBlock();
            String id = BuiltInRegistries.BLOCK.getKey(block).toString();
            boolean greg = id.startsWith("gtceu:");
            var machine = MetaMachine.getMachine(level,at);
            var entity = level.getBlockEntity(at);
            boolean pipe = entity instanceof IPipeNode<?,?>;
            boolean casing = !state.hasBlockEntity() && (id.contains("casing") || id.endsWith("_coil_block"));
            if (!(greg && (machine!=null || pipe || casing) || block==Blocks.BARREL || block==Blocks.HOPPER)
                    || !state.getFluidState().isEmpty() || HandStorage.locked(level,at) || HandStorage.streetBin(level,at))
                throw new IllegalArgumentException("请缩小框选，暂不支持 " + id + " " + at.toShortString());
            if (machine!=null && !FactoryGT.allowed(level,at,owner))
                throw new IllegalArgumentException("无权复制他人的机器 " + at.toShortString());
            LinePlan.resolve(id);
            gt |= greg;
            Direction front = Direction.UP, out = Direction.UP;
            for (var prop : state.getProperties())
                if (prop instanceof DirectionProperty dir && prop.getName().equals("facing")) front = state.getValue(dir);
            int circuit = -1, links = 0;
            boolean auto = false;
            if (machine instanceof SimpleTieredMachine simple) {
                out = simple.getOutputFacingItems();
                if (out==null) out = front.getOpposite();
                auto = simple.isAutoOutputItems() && inside(at.relative(out),lo,hi);
                var slot = simple.getCircuitInventory();
                if (slot!=null && slot.getSlots()>0 && !slot.getStackInSlot(0).isEmpty()) {
                    var chip = slot.getStackInSlot(0);
                    if (IntCircuitBehaviour.isIntegratedCircuit(chip)) circuit=IntCircuitBehaviour.getCircuitConfiguration(chip);
                }
            }
            if (entity instanceof IPipeNode<?,?> node)
                for (var side : Direction.values())
                    if (inside(at.relative(side),lo,hi) && node.isConnected(side)) links |= LinePlan.bit(side);
            cells.add(new LinePlan.Cell(at.subtract(lo),block,front,out,auto,circuit,links));
            if (cells.size()>LinePlan.LIMIT) throw new IllegalArgumentException("单张蓝图最多 96 个方块");
        }
        if (!gt) throw new IllegalArgumentException("范围内没有格雷设备");
        cells.sort(Comparator.comparingInt((LinePlan.Cell cell)->cell.pos().getY())
                .thenComparingInt(cell->cell.block() instanceof PipeBlock ? 1 : 0));
        return new LinePlan(name,List.copyOf(cells));
    }

    private static boolean inside(BlockPos pos,BlockPos lo,BlockPos hi) {
        return pos.getX()>=lo.getX() && pos.getY()>=lo.getY() && pos.getZ()>=lo.getZ()
                && pos.getX()<=hi.getX() && pos.getY()<=hi.getY() && pos.getZ()<=hi.getZ();
    }

    // Called only on a block this order just placed. Never restore the original machine's NBT.
    static void configure(ServerLevel level, UUID owner, LinePlan.Cell cell) {
        var machine = MetaMachine.getMachine(level,cell.pos());
        if (machine!=null) {
            machine.setOwnerUUID(owner);
            if (machine instanceof SimpleTieredMachine simple) {
                simple.setOutputFacingItems(cell.out());
                simple.setAutoOutputItems(cell.auto());
                var slot = simple.getCircuitInventory();
                if (cell.circuit()>=0 && cell.circuit()<=32 && slot!=null && slot.getSlots()>0)
                    slot.setStackInSlot(0,IntCircuitIngredient.circuit(cell.circuit()).getItems()[0].copy());
            }
            machine.notifyBlockUpdate();
        }
        var entity = level.getBlockEntity(cell.pos());
        if (entity!=null) entity.setChanged();
    }

    @SuppressWarnings({"rawtypes","unchecked"})
    static boolean connect(ServerLevel level, LinePlan.Cell cell, Direction side) {
        if (!(cell.block() instanceof PipeBlock pipe)
                || !(level.getBlockEntity(cell.pos()) instanceof IPipeNode node)) return false;
        if (!node.isConnected(side)) {
            if (!pipe.canConnect(node,side)) return false;
            node.setConnection(side,true,false);
        }
        return node.isConnected(side);
    }

    static boolean matches(ServerLevel level,LinePlan.Cell cell) {
        var state = level.getBlockState(cell.pos());
        if (!state.is(cell.block())) return false;
        for (var prop : state.getProperties())
            if (prop instanceof DirectionProperty d && prop.getName().equals("facing") && state.getValue(d)!=cell.front())
                return false;
        return !(cell.block() instanceof IMachineBlock) || MetaMachine.getMachine(level,cell.pos())!=null;
    }
}
