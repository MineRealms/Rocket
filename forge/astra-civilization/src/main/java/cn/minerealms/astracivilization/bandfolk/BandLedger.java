package cn.minerealms.astracivilization.bandfolk;

import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;

final class BandLedger extends Item {
    BandLedger() { super(new Properties().stacksTo(1)); }

    static boolean held(Player player) {
        return player.isHolding(Bandfolk.LEDGER.get());
    }

    static void open(ServerPlayer player, UUID selectedHand) {
        show(player, new BandMenu.View(BandMenu.Page.HANDS, selectedHand, 0));
    }

    static void show(ServerPlayer player, BandMenu.View view) {
        var snapshot = BandMenu.snapshot(player, view);
        NetworkHooks.openScreen(player, new SimpleMenuProvider((id, inventory, user) ->
                new BandMenu(id, snapshot), Component.translatable("item.bandfolk.ledger")),
                buf -> buf.writeNbt(snapshot));
    }

    @Override public InteractionResult onItemUseFirst(ItemStack stack, net.minecraft.world.item.context.UseOnContext context) {
        if (context.getPlayer() == null || !context.getPlayer().isShiftKeyDown()) return InteractionResult.PASS;
        if (context.getPlayer() instanceof ServerPlayer server) {
            var pos = context.getClickedPos();
            if (!LineOrders.mark(server, pos) && !HandTerrain.mark(server, pos)) open(server, null);
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer server) {
            var owner = LineOrders.resume(server);
            if (owner == null) open(server, null);
            else show(server, new BandMenu.View(BandMenu.Page.BLUEPRINTS, null, 0, owner));
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    @Override public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (!player.isShiftKeyDown() || !(target instanceof HandEntity)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer server) {
            var band = BandData.get(server.serverLevel()).forHand(target.getUUID());
            if (band == null || !band.canManage(server.getUUID())) {
                player.displayClientMessage(Component.translatable("bandfolk.status.only_management"), true);
            } else show(server, new BandMenu.View(BandMenu.Page.HANDS, target.getUUID(), 0, band.commander));
        }
        return InteractionResult.sidedSuccess(player.level().isClientSide);
    }
}
