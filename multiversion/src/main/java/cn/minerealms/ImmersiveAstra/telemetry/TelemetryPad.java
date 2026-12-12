package cn.minerealms.ImmersiveAstra.telemetry;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import static cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenterMachine.*;

public final class TelemetryPad extends Item {
    TelemetryPad() { super(new Properties().stacksTo(1)); }

    static void useConsole(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || event.getEntity().isSpectator()) return;
        var level = event.getLevel();
        var pos = event.getPos();
        var block = level.getBlockState(pos);
        var stack = event.getItemStack();
        boolean pad = stack.is(TelemetrySystems.PAD.get());
        boolean screen = block.is(TelemetrySystems.DESK.get()) || block.is(TelemetrySystems.WALL_DISPLAY.get());
        boolean control = pad && block.is(TelemetrySystems.controller.getBlock());
        if (!control && !(screen && (pad || stack.isEmpty()))) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        for (var center : loaded(level)) {
            if (center.solar || !center.isFormed()) continue;
            var facing = center.getFrontFacing();
            var origin = TelemetryLayout.origin(center.getPos(), facing);
            char symbol = TelemetryLayout.symbol(origin, facing, pos);
            if (!(control ? center.getPos().equals(pos) : symbol == 'D' || symbol == 'M')) continue;
            var viewer = player.getUUID();
            if (center.getOwnerUUID() == null) {
                center.setOwnerUUID(viewer);
                center.markDirty();
            }
            if (!center.allows(viewer)) player.displayClientMessage(message("denied"), true);
            else if (!center.powered()) player.displayClientMessage(message("unpowered"), true);
            else if (pad && player.isShiftKeyDown()) {
                if (!viewer.equals(center.getOwnerUUID())) player.displayClientMessage(message("denied"), true);
                else if (!TelemetryTeams.available()) player.displayClientMessage(message("no_team"), true);
                else {
                    center.shared = !center.shared;
                    center.markDirty();
                    player.displayClientMessage(message(center.shared ? "shared" : "private"), true);
                }
            } else {
                if (pad) {
                    CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
                        tag.putString("Center", center.identity);
                        tag.putString("Dimension", level.dimension().location().toString());
                        tag.putLong("Controller", center.getPos().asLong());
                    });
                    player.displayClientMessage(message("linked"), true);
                }
                TelemetryMenu.open(player, center, pad ? stack : ItemStack.EMPTY);
            }
            return;
        }
        player.displayClientMessage(message("incomplete"), true);
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player user, InteractionHand hand) {
        var stack = user.getItemInHand(hand);
        if (user instanceof ServerPlayer player) {
            var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            var dimension = tag.getString("Dimension");
            for (var target : player.getServer().getAllLevels()) {
                if (!target.dimension().location().toString().equals(dimension)) continue;
                var pos = net.minecraft.core.BlockPos.of(tag.getLong("Controller"));
                if (!target.isLoaded(pos) || !(MetaMachine.getMachine(target, pos) instanceof TelemetryCenterMachine center)
                        || center.solar || !center.identity.equals(tag.getString("Center"))) break;
                if (!center.allows(player.getUUID())) player.displayClientMessage(message("denied"), true);
                else if (!center.powered() || !center.isFormed()) player.displayClientMessage(message("unpowered"), true);
                else TelemetryMenu.open(player, center, stack);
                return InteractionResultHolder.success(stack);
            }
            player.displayClientMessage(message(dimension.isEmpty() ? "instructions" : "offline"), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
