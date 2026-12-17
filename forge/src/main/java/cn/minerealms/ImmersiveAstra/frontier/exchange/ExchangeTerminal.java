package cn.minerealms.ImmersiveAstra.frontier.exchange;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

final class ExchangeTerminal extends Block {
    static final int WAIT = 600;
    private static final String PAD = "AstraLiftPad", READY = "AstraLiftReady", PASS = "AstraLiftAccess";
    ExchangeTerminal() { super(Exchange.stone().lightLevel(state -> 7)); }

    @Override public InteractionResult use(BlockState state, Level world, BlockPos pos, Player user,
                                            InteractionHand hand, BlockHitResult hit) {
        if (world.isClientSide) return InteractionResult.SUCCESS;
        if (!(user instanceof ServerPlayer player) || player.isSpectator()
                || !pos.closerToCenterThan(player.position(), 6)) return InteractionResult.FAIL;
        var level = player.serverLevel();
        var site = ExchangeSite.at(level, pos);
        if (site == null) return InteractionResult.FAIL;
        if (this == Exchange.LIFT.get()) {
            startLift(player, site, pos);
        } else if (this == Exchange.DRAW.get()) {
            draw(player);
        } else {
            boolean vault = this == Exchange.VAULT.get();
            ExchangeLaw.alarm(level, site, player);
            if (vault && !access(player, site)) return InteractionResult.FAIL;
            var storage = vault ? site.vault : site.desk;
            player.openMenu(new SimpleMenuProvider((id, inventory, p) ->
                    new ChestMenu(MenuType.GENERIC_9x1, id, inventory, storage, 1) {
                        @Override public boolean stillValid(Player viewer) {
                            return viewer.level() == level && pos.closerToCenterThan(viewer.position(), 6)
                                    && level.getBlockState(pos).is(ExchangeTerminal.this)
                                    && (!vault || access(player, site));
                        }
                    }, getName()));
        }
        return InteractionResult.CONSUME;
    }

    static boolean key(ItemStack stack, ExchangeSite site) {
        return stack.is(Exchange.KEY.get()) && stack.hasTag() && stack.getTag().contains("Exchange")
                && stack.getTag().getLong("Exchange") == site.center.asLong();
    }

    static boolean access(ServerPlayer player, ExchangeSite site) {
        var data = player.getPersistentData();
        return data.contains(PASS) && data.getLong(PASS) == site.center.asLong();
    }

    private static boolean eligible(ServerPlayer player, ExchangeSite site, BlockPos pad) {
        int y = pad.getY() - site.center.getY();
        if (!pad.closerToCenterThan(player.position(), 3.5) || !site.contains(pad)
                || !player.level().getBlockState(pad).is(Exchange.LIFT.get())) return false;
        return y == ExchangeSite.LOWER && access(player, site)
                || y == ExchangeSite.UPPER && player.isHolding(stack -> key(stack, site));
    }

    static void startLift(ServerPlayer player, ExchangeSite site, BlockPos pos) {
        var data = player.getPersistentData();
        if (!eligible(player, site, pos)) {
            message(player, "key");
            return;
        }
        if (data.contains(PAD)) return;
        data.putLong(PAD, pos.asLong());
        data.putLong(READY, player.level().getGameTime() + WAIT);
        ExchangeLaw.alarm(player.serverLevel(), site, player);
        message(player, "lift_alarm", WAIT / 20);
    }

    static void clear(ServerPlayer player) {
        var data = player.getPersistentData();
        data.remove(PAD);
        data.remove(READY);
        data.remove(PASS);
    }

    static void tick(ServerPlayer player, ExchangeSite site) {
        var data = player.getPersistentData();
        if (site == null) {
            if (data.contains(PAD) || data.contains(PASS)) clear(player);
            return;
        }
        if (player.getY() < site.center.getY() && !access(player, site) && !player.isSpectator()) {
            clear(player);
            move(player, site.center);
            ExchangeLaw.alarm(player.serverLevel(), site, player);
            return;
        }
        if (player.getY() >= site.center.getY() && data.contains(PASS)) data.remove(PASS);
        if (!data.contains(PAD)) return;
        BlockPos pad = BlockPos.of(data.getLong(PAD));
        if (!eligible(player, site, pad)) {
            data.remove(PAD);
            data.remove(READY);
            message(player, "cancel");
            return;
        }
        long left = data.getLong(READY) - player.level().getGameTime();
        if (left > 0) {
            if (left < WAIT && left % 20 == 0) message(player, "wait", left / 20);
            return;
        }
        boolean down = pad.getY() > site.center.getY();
        var dest = pad.atY(site.center.getY() + (down ? ExchangeSite.LOWER : ExchangeSite.UPPER));
        data.remove(PAD);
        data.remove(READY);
        if (!player.level().getBlockState(dest).is(Exchange.LIFT.get())) return;
        if (down) data.putLong(PASS, site.center.asLong());
        else data.remove(PASS);
        move(player, dest);
    }

    private static void move(ServerPlayer player, BlockPos dest) {
        player.stopRiding();
        player.closeContainer();
        player.teleportTo(dest.getX() + .5, dest.getY() + 1.05, dest.getZ() + .5);
        player.fallDistance = 0;
    }

    static void message(Player player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("exchange.immersiveastra." + key, args), true);
    }

    static int winnings(int roll) {
        return roll < 55 ? 0 : roll < 85 ? 4 : roll < 98 ? 24 : 128;
    }

    private static void draw(ServerPlayer player) {
        if (ExchangeLaw.wanted(player)) {
            message(player, "banned");
            return;
        }
        var inv = player.getInventory();
        if (player.getCooldowns().isOnCooldown(Items.EMERALD)) return;
        if (inv.items.stream().filter(ExchangeTerminal::cash).mapToInt(ItemStack::getCount).sum() < 8) {
            message(player, "price");
            return;
        }
        int debt = 8;
        for (var stack : inv.items) {
            if (!cash(stack)) continue;
            int paid = Math.min(debt, stack.getCount());
            stack.shrink(paid);
            debt -= paid;
            if (debt == 0) break;
        }
        player.getCooldowns().addCooldown(Items.EMERALD, 20);
        int payout = winnings(player.getRandom().nextInt(100));
        for (int remaining = payout; remaining > 0; remaining -= 64)
            inv.placeItemBackInInventory(new ItemStack(Items.EMERALD, Math.min(64, remaining)));
        inv.setChanged();
        message(player, "payout", payout);
    }

    private static boolean cash(ItemStack stack) {
        return stack.is(Items.EMERALD) && !EnchantmentHelper.hasVanishingCurse(stack);
    }
}
