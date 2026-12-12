package cn.minerealms.ImmersiveAstra.telemetry;

import com.gregtechceu.gtceu.api.gui.factory.MachineUIFactory;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.lowdragmc.lowdraglib.gui.factory.HeldItemUIFactory;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

final class TelemetryPad extends Item implements HeldItemUIFactory.IHeldItemUIHolder {
    TelemetryPad() { super(new Properties().stacksTo(1)); }

    @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel level) || !(context.getPlayer() instanceof ServerPlayer actor)) {
            return InteractionResult.PASS;
        }
        var pos = context.getClickedPos();
        var machine = MetaMachine.getMachine(level, pos);
        if (machine instanceof TelemetryCenterMachine center) {
            var data = TelemetryAssets.get(level.getServer());
            var address = center.address();
            var asset = data.at(address);
            var type = TelemetryAssets.trackable(center);
            if (asset == null && type != null && data.claim(actor, pos, type)) asset = data.at(address);
            if (!center.isFormed() || !TelemetryAssets.mayView(asset, actor.getUUID())) {
                actor.displayClientMessage(TelemetryAssets.status("denied"), true);
                return InteractionResult.FAIL;
            }
            var binding = address.write();
            binding.putUUID("Center", asset.id);
            stack.getOrCreateTag().put("Telemetry", binding);
            actor.displayClientMessage(TelemetryAssets.status("bound"), true);
            return InteractionResult.CONSUME;
        }
        if (actor.isShiftKeyDown() && binding(actor, stack) != null) {
            var type = TelemetryAssets.trackable(machine);
            if (type != null && TelemetryAssets.get(level.getServer()).claim(actor, pos, type)) {
                actor.displayClientMessage(TelemetryAssets.status("registered"), true);
                return InteractionResult.CONSUME;
            }
        }
        return InteractionResult.PASS;
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer server) {
            if (binding(server, stack) == null) {
                player.displayClientMessage(TelemetryAssets.status("bind_hint"), true);
                return InteractionResultHolder.fail(stack);
            }
            HeldItemUIFactory.INSTANCE.openUI(server, hand);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    private static TelemetryAssets.Address binding(ServerPlayer player, ItemStack stack) {
        var tag = stack.getTagElement("Telemetry");
        if (!stack.is(TelemetryCenter.PAD.get()) || tag == null || !tag.hasUUID("Center")) return null;
        var address = TelemetryAssets.Address.read(tag);
        var asset = address == null ? null : TelemetryAssets.get(player.server).at(address);
        return TelemetryAssets.mayView(asset, player.getUUID()) && asset.id.equals(tag.getUUID("Center")) ? address : null;
    }

    @Override public ModularUI createUI(Player player, HeldItemUIFactory.HeldItemHolder holder) {
        return TelemetryDashboard.open(player, holder,
                () -> player instanceof ServerPlayer server ? binding(server, player.getItemInHand(holder.getHand())) : null,
                false);
    }

    static void openConsole(ServerPlayer player, BlockPos pos, InteractionHand hand) {
        for (var center : TelemetryCenterMachine.loaded(player.serverLevel())) {
            if (!center.isFormed()) continue;
            char symbol = center.modularCore()
                    ? pos.equals(center.getPos().relative(center.getFrontFacing().getCounterClockWise())) ? 'D' : ' '
                    : TelemetryLayout.symbol(TelemetryLayout.origin(center.getPos(), center.getFrontFacing()),
                    center.getFrontFacing(), pos);
            if (symbol != 'D' && symbol != 'M') continue;
            MachineUIFactory.INSTANCE.openUI(center, player);
            return;
        }
        player.displayClientMessage(TelemetryAssets.status("incomplete"), true);
    }
}
