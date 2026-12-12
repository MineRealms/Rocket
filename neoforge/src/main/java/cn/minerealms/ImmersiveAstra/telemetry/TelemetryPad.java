package cn.minerealms.ImmersiveAstra.telemetry;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import java.util.Comparator;
import java.util.UUID;
import java.util.WeakHashMap;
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
        boolean control = (pad || stack.isEmpty() && !event.getEntity().isShiftKeyDown())
                && (block.is(TelemetrySystems.controller.getBlock()) || block.is(TelemetrySystems.compact.getBlock()));
        if (!control && !(screen && (pad || stack.isEmpty()))) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        for (var center : loaded(level)) {
            if (center.solar || !center.isFormed()) continue;
            var facing = center.getFrontFacing();
            var origin = TelemetryLayout.origin(center.getPos(), facing);
            char symbol = TelemetryLayout.symbol(origin, facing, pos);
            boolean console = center.modularCore() ? center.getPos().relative(facing.getCounterClockWise()).equals(pos)
                    : symbol == 'D' || symbol == 'M';
            if (!(control ? center.getPos().equals(pos) : console)) continue;
            var viewer = player.getUUID();
            var ledger = TelemetryAssets.get(player.server);
            if (center.getOwnerUUID() == null) {
                var reference = ledger.registered(player.serverLevel(), center.getPos());
                if (reference == null && !player.hasPermissions(2)) {
                    player.displayClientMessage(message("denied"), true);
                    return;
                }
                center.setOwnerUUID(reference == null ? viewer : reference.owner());
                center.markDirty();
            }
            var asset = ledger.ensure(center);
            if (asset == null || !center.allows(viewer)) player.displayClientMessage(message("denied"), true);
            else if (!center.powered()) player.displayClientMessage(message(center.serviceStatus()), true);
            else if (pad && player.isShiftKeyDown()) {
                if (!viewer.equals(center.getOwnerUUID())) player.displayClientMessage(message("denied"), true);
                else if (!TelemetryTeams.available()) player.displayClientMessage(message("no_team"), true);
                else {
                    asset.team = center.shared = !center.shared;
                    ledger.setDirty();
                    center.markDirty();
                    player.displayClientMessage(message(center.shared ? "shared" : "private"), true);
                }
            } else {
                if (pad) {
                    CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
                        var binding = center.address().write();
                        binding.putUUID("Center", asset.id);
                        tag.put("Telemetry", binding);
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

    static void point(ServerPlayer player, net.minecraft.core.BlockPos pos) {
        for (var center : loaded(player.level())) {
            if (center.solar || center.modularCore() || !center.powered() || !center.allows(player.getUUID())) continue;
            var front = center.getFrontFacing();
            if (TelemetryLayout.symbol(TelemetryLayout.origin(center.getPos(), front), front, pos) == 'M') {
                TelemetryMenu.open(player, center, ItemStack.EMPTY);
                return;
            }
        }
    }

    private static final TicketType<UUID> REMOTE = TicketType.create("astra_telemetry_pad_view",
            Comparator.<UUID>naturalOrder(),60);
    private record Pending(InteractionHand hand, ItemStack stack, TelemetryAssets.Address address, UUID id, int deadline) {}
    private static final WeakHashMap<ServerPlayer, Pending> WAITING = new WeakHashMap<>();

    static void retain(ServerLevel level, TelemetryAssets.Address address, UUID id) {
        level.getChunkSource().addRegionTicket(REMOTE,new ChunkPos(address.pos()),3,id);
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player user, InteractionHand hand) {
        var stack = user.getItemInHand(hand);
        if (user instanceof ServerPlayer player && !player.isSpectator()) {
            var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            var dimension = tag.getString("Dimension");
            var ledger = TelemetryAssets.get(player.server);
            for (var target : player.server.getAllLevels()) {
                if (!target.dimension().location().toString().equals(dimension)) continue;
                var address = TelemetryAssets.Address.at(target,net.minecraft.core.BlockPos.of(tag.getLong("Controller")));
                var asset = ledger.at(address);
                if (asset == null || !asset.id.toString().equals(tag.getString("Center"))) break;
                if (!TelemetryAssets.mayView(asset,player.getUUID())) {
                    player.displayClientMessage(message("denied"), true);
                    return InteractionResultHolder.fail(stack);
                }
                if (target.hasChunkAt(address.pos()) && !(MetaMachine.getMachine(target,address.pos())
                        instanceof TelemetryCenterMachine)) break;
                retain(target,address,asset.id);
                WAITING.put(player,new Pending(hand,stack,address,asset.id,player.tickCount+50));
                player.getCooldowns().addCooldown(this,10);
                return InteractionResultHolder.success(stack);
            }
            player.displayClientMessage(message(dimension.isEmpty() ? "instructions" : "offline"), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    // A ticket may need several ticks to bring the controller and adjacent hatches online.
    static void poll(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var request = WAITING.get(player);
        if (request == null) return;
        var level = player.server.getLevel(request.address.dimension());
        var ledger = TelemetryAssets.get(player.server);
        var asset = ledger.at(request.address);
        if (player.getItemInHand(request.hand) != request.stack || level == null || asset == null
                || !request.id.equals(asset.id) || !TelemetryAssets.mayView(asset,player.getUUID())
                || player.isSpectator() || player.containerMenu != player.inventoryMenu) {
            WAITING.remove(player);
            return;
        }
        var machine = level.hasChunkAt(request.address.pos())
                ? MetaMachine.getMachine(level,request.address.pos()) : null;
        if (machine instanceof TelemetryCenterMachine center && center.powered() && center.isFormed()
                && ledger.ensure(center) == asset && center.allows(player.getUUID())) {
            WAITING.remove(player);
            TelemetryMenu.open(player,center,request.stack);
        } else if (player.tickCount >= request.deadline) {
            WAITING.remove(player);
            player.displayClientMessage(message(machine instanceof TelemetryCenterMachine center
                    ? center.serviceStatus() : "offline"),true);
        }
    }
}
