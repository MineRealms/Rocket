package cn.minerealms.ImmersiveAstra.frontier.mars;

import cn.minerealms.ImmersiveAstra.environment.industry.ServiceBlocks;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static cn.minerealms.ImmersiveAstra.frontier.mars.MarsFrontier.*;

/** Each brinemaster has a shared daily supply. Standing follows the courier across cities. */
final class WaterContract {
    private static final int LIMIT = 4;
    private static final int TRUSTED = 3;
    private static final int FILTERS = 3;
    private long day = -1;
    private int orders;
    private boolean reserveUsed;

    void serve(Player player) {
        long today = player.level().getGameTime() / 24000;
        if (today > day) {
            day = today;
            orders = 0;
            reserveUsed = false;
        }
        var record = GuildRecord.data(player);
        int standing = record.getInt("WaterStanding");
        var held = player.getMainHandItem();
        if (held.is(MARK.get())) {
            if (standing < TRUSTED || held.getCount() < 2 || reserveUsed) {
                status(player, standing);
                return;
            }
            held.shrink(2);
            reserveUsed = true;
            give(player, new ItemStack(ServiceBlocks.FILTER.get(), FILTERS));
            player.displayClientMessage(message("water.reserve"), true);
            return;
        }
        if (orders >= LIMIT || held.isEmpty()) {
            status(player, standing);
            return;
        }
        // Drain a single copy first. Failed or partial drains leave the actual container untouched.
        boolean purify = held.is(Items.WATER_BUCKET) && player.getOffhandItem().is(Items.CHARCOAL);
        var remainder = purify ? new ItemStack(Items.BUCKET) : WaterSupply.drain(held.copyWithCount(1));
        if (remainder == null) {
            status(player, standing);
            return;
        }
        if (purify) player.getOffhandItem().shrink(1);
        held.shrink(1);
        if (held.isEmpty()) player.setItemInHand(InteractionHand.MAIN_HAND, remainder);
        else give(player, remainder);
        orders++;
        standing = Math.min(TRUSTED, standing + 1);
        record.putInt("WaterStanding", standing);
        GuildRecord.stamp(player, 1);
        give(player, new ItemStack(ServiceBlocks.FILTER.get(), FILTERS));
        give(player, new ItemStack(MARK.get()));
        player.displayClientMessage(message("water.paid", standing, LIMIT - orders), false);
        if (standing == TRUSTED && !reserveUsed) player.displayClientMessage(message("water.trusted"), false);
    }

    private void status(Player player, int standing) {
        player.displayClientMessage(message("water.status", LIMIT - orders, standing, reserveUsed ? 0 : 1), false);
    }

    private static void give(Player player, ItemStack stack) {
        if (!stack.isEmpty() && !player.addItem(stack)) player.drop(stack, false);
    }

    void save(CompoundTag tag) {
        tag.putLong("WaterDay", day);
        tag.putInt("WaterOrders", orders);
        tag.putBoolean("ReserveUsed", reserveUsed);
    }

    void load(CompoundTag tag) {
        if (!tag.contains("WaterDay")) return;
        day = tag.getLong("WaterDay");
        orders = Math.max(0, Math.min(LIMIT, tag.getInt("WaterOrders")));
        reserveUsed = tag.getBoolean("ReserveUsed");
    }
}
