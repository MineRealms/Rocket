package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import java.util.List;

/** An installed GT casing with a station-specific passive thermal cover. */
final class CabinFrame extends Block {
    private final char tier;
    CabinFrame(char tier){
        super(Properties.of().strength(5,12).sound(SoundType.METAL).requiresCorrectToolForDrops());
        this.tier=tier;
    }
    @Override public List<ItemStack> getDrops(BlockState state,LootParams.Builder params){
        var gt=CabinPlatform.block(tier);
        return gt.defaultBlockState().getDrops(params);
    }
}
