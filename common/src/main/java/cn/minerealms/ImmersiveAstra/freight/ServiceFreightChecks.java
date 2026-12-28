package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.environment.industry.ServiceBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

/** Runs against the real receiving bus and its saved stock, without a simulated transport. */
public final class ServiceFreightChecks {
    private ServiceFreightChecks() {}

    public static void exercise(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(2, 1, 2));
        level.setBlockAndUpdate(pos, FreightBlocks.RECEIVE.get().defaultBlockState());
        var tile = (FreightPortBlockEntity) level.getBlockEntity(pos);
        var owner = UUID.randomUUID();
        tile.claim(owner);
        var port = tile.port();
        var filter = ServiceBlocks.FILTER.get();
        port.stock.setStackInSlot(0, new ItemStack(filter, 11));
        test.assertTrue(tile.takeServiceStock(UUID.randomUUID(), filter, 8).isEmpty(), "Foreign supply");
        var first = tile.takeServiceStock(owner, filter, 8);
        port.sealed = true;
        test.assertTrue(tile.takeServiceStock(owner, filter, 8).isEmpty(), "Sealed supply");
        port.sealed = false;
        var last = tile.takeServiceStock(owner, filter, 8);
        test.assertTrue(first.getCount() == 8 && last.getCount() == 3
                && tile.takeServiceStock(owner, filter, 8).isEmpty(), "Partial transfer lost or duplicated filters");
        test.succeed();
    }
}
