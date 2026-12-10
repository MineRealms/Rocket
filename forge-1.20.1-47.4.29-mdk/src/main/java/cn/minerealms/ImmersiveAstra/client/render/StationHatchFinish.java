package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;

public final class StationHatchFinish {
    private static final TagKey<Block> FINISHES = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "elevator_wall_finishes"));

    private StationHatchFinish() {}

    public static BlockState find(BlockGetter level, BlockPos pos, MetaMachine machine) {
        if (!(machine instanceof ItemBusPartMachine || machine instanceof FluidHatchPartMachine || machine instanceof EnergyHatchPartMachine)
                || !((IMultiPart) machine).getControllers().isEmpty()) return null;
        var matches = new LinkedHashMap<BlockState, Integer>();
        var axis = machine.getFrontFacing().getAxis();
        for (Direction side : Direction.values()) {
            if (side.getAxis() == axis) continue;
            var state = level.getBlockState(pos.relative(side));
            if (state.is(FINISHES)) matches.merge(state, 1, Integer::sum);
        }
        return matches.entrySet().stream().filter(entry -> entry.getValue() >= 2)
                .max(java.util.Map.Entry.comparingByValue()).map(java.util.Map.Entry::getKey).orElse(null);
    }
}
