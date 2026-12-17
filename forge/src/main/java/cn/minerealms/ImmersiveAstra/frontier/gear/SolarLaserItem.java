package cn.minerealms.ImmersiveAstra.frontier.gear;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;

final class SolarLaserItem extends Item {
    private static final String CHARGE = "SolarCharge";
    static final int CAPACITY = 50;

    SolarLaserItem() { super(new Properties().stacksTo(1)); }

    static int charge(ItemStack stack) {
        return stack.hasTag() ? Mth.clamp(stack.getTag().getInt(CHARGE), 0, CAPACITY) : 0;
    }

    @Override public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.isClientSide || (entity.tickCount + entity.getId()) % SolarBeam.CHARGE_INTERVAL != 0) return;
        int stored = charge(stack);
        if (stored < CAPACITY && level.getMaxLocalRawBrightness(BlockPos.containing(entity.getEyePosition())) > 0)
            stack.getOrCreateTag().putInt(CHARGE, stored + 1);
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var laser = player.getItemInHand(hand);
        if (!(level instanceof ServerLevel server)) return InteractionResultHolder.success(laser);
        if (player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(laser);
        int stored = charge(laser);
        if (stored == 0) {
            player.displayClientMessage(Component.translatable("gear.immersiveastra.no_charge"), true);
            return InteractionResultHolder.fail(laser);
        }
        laser.getOrCreateTag().putInt(CHARGE, stored - 1);
        player.getInventory().setChanged();
        level.gameEvent(GameEvent.PROJECTILE_SHOOT, player.position(), GameEvent.Context.of(player));
        var from = player.getEyePosition();
        var hit = SolarBeam.trace(server, player, from, from.add(player.getLookAngle().scale(32)));
        SolarBeam.fire(server, from, hit, server.damageSources().playerAttack(player), player);
        player.getCooldowns().addCooldown(this, 10);
        return InteractionResultHolder.consume(laser);
    }

    @Override public boolean isBarVisible(ItemStack stack) { return charge(stack) < CAPACITY; }
    @Override public int getBarWidth(ItemStack stack) { return Math.round(13f * charge(stack) / CAPACITY); }
    @Override public int getBarColor(ItemStack stack) { return 0xffb84d; }

    @Override public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flags) {
        lines.add(Component.translatable("gear.immersiveastra.charge", charge(stack), CAPACITY));
        lines.add(Component.translatable("gear.immersiveastra.laser_hint"));
    }
}
