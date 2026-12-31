package cn.minerealms.ImmersiveAstra.frontier.gear;

import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;

final class SolarLaserItem extends Item {
    private static final String CHARGE = "SolarCharge";

    SolarLaserItem() { super(new Properties().stacksTo(1)); }

    static int charge(ItemStack stack) {
        return stack.has(DataComponents.CUSTOM_DATA) ? Mth.clamp(stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getInt(CHARGE), 0, SolarBeam.CAPACITY) : 0;
    }

    @Override public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.isClientSide || (entity.tickCount + entity.getId()) % SolarBeam.CHARGE_INTERVAL != 0) return;
        int stored = charge(stack);
        if (stored < SolarBeam.CAPACITY && SolarBeam.sunny(level, entity.blockPosition().above()))
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt(CHARGE, stored + 1));
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var laser = player.getItemInHand(hand);
        if (!(level instanceof ServerLevel server)) return InteractionResultHolder.success(laser);
        if (player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(laser);
        var powder = ammunition(player);
        if (!player.getAbilities().instabuild) {
            if (charge(laser) == 0 || powder.isEmpty()) {
                player.displayClientMessage(Component.translatable(charge(laser) == 0
                        ? "gear.immersiveastra.no_charge" : "gear.immersiveastra.no_powder"), true);
                return InteractionResultHolder.fail(laser);
            }
            powder.shrink(1);
            CustomData.update(DataComponents.CUSTOM_DATA, laser, tag -> tag.putInt(CHARGE, charge(laser) - 1));
            player.getInventory().setChanged();
        }
        var from = player.getEyePosition();
        var hit = SolarBeam.trace(server, player, from, from.add(player.getLookAngle().scale(32)));
        SolarBeam.fire(server, from, hit, server.damageSources().playerAttack(player), player);
        server.gameEvent(GameEvent.PROJECTILE_SHOOT, player.position(), GameEvent.Context.of(player));
        player.getCooldowns().addCooldown(this, 10);
        return InteractionResultHolder.consume(laser);
    }

    private static ItemStack ammunition(Player player) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var stack = inventory.getItem(i);
            if (stack.is(Items.GUNPOWDER)) return stack;
        }
        return ItemStack.EMPTY;
    }

    @Override public boolean isBarVisible(ItemStack stack) { return charge(stack) < SolarBeam.CAPACITY; }
    @Override public int getBarWidth(ItemStack stack) { return Math.round(13f * charge(stack) / SolarBeam.CAPACITY); }
    @Override public int getBarColor(ItemStack stack) { return 0xffb84d; }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flags) {
        lines.add(Component.translatable("gear.immersiveastra.charge", charge(stack), SolarBeam.CAPACITY));
        lines.add(Component.translatable("gear.immersiveastra.laser_hint"));
    }
}
