package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.environment.industry.ServiceBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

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
        port.stock.setStackInSlot(0, new ItemStack(filter, 4));
        port.stock.setStackInSlot(1, new ItemStack(Items.BREAD, 2));
        var extra = pos.east(12);
        java.util.function.Consumer<FreightPortBlockEntity> pull = bus -> bus.takeServiceStock(owner, filter, 1);
        ColonyWorkforce.dispatch(level, extra, owner, 2, port, tile, bus -> {});
        test.assertTrue(port.stock.getStackInSlot(1).getCount() == 2, "No delivery should leave rations untouched");
        ColonyWorkforce.dispatch(level, extra, UUID.randomUUID(), 2, port, tile, pull);
        port.sealed = true;
        ColonyWorkforce.dispatch(level, extra, owner, 2, port, tile, pull);
        port.sealed = false;
        ColonyWorkforce.dispatch(level, pos.east(16), owner, 2, port, tile, pull);
        test.assertTrue(port.stock.getStackInSlot(0).getCount() == 4 && port.stock.getStackInSlot(1).getCount() == 2,
                "A foreign, sealed or distant port supplied a shift");
        ColonyWorkforce.dispatch(level, pos.east(8), owner, 2, port, tile, pull);
        test.assertTrue(port.stock.getStackInSlot(0).getCount() == 3 && port.stock.getStackInSlot(1).getCount() == 2,
                "Base range consumed rations");
        ColonyWorkforce.dispatch(level, extra, owner, 2, port, tile, pull);
        ColonyWorkforce.dispatch(level, extra, owner, 2, port, tile, pull);
        ColonyWorkforce.dispatch(level, extra, owner, 2, port, tile, pull);
        test.assertTrue(port.stock.getStackInSlot(0).getCount() == 1 && port.stock.getStackInSlot(1).isEmpty(),
                "An extended shift failed to charge exactly one ration per delivery");
        test.succeed();
    }
}
