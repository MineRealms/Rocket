package cn.minerealms.ImmersiveAstra.hv;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetrySatellites;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.core.HolderLookup;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class L10Relays extends SavedData {
    private static final String PAYLOAD = "AstraL10Relay";
    private final L10RelayLedger relays = new L10RelayLedger();

    private static L10Relays get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(L10Relays::new, (root, registries) -> load(root)), "astra_l10_relays");
    }

    private static L10Relays load(CompoundTag root) {
        var ledger = new L10Relays();
        ledger.relays.load(root);
        return ledger;
    }

    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) { return relays.save(root); }

    public static boolean loaded(Entity rocket) { return rocket.getPersistentData().contains(PAYLOAD, Tag.TAG_COMPOUND); }

    static boolean load(Entity rocket, ServerPlayer owner, InteractionHand hand) {
        var stack = owner.getItemInHand(hand);
        if (!stack.is(Items.RECOVERY_COMPASS) || loaded(rocket) || owner.serverLevel().dimension() != Level.OVERWORLD
                || owner.isSpectator() || !owner.isAlive() || !owner.mayBuild()) return false;
        rocket.getPersistentData().put(PAYLOAD, stack.copyWithCount(1).save(rocket.registryAccess()));
        if (!owner.isCreative()) stack.shrink(1);
        owner.sendSystemMessage(Component.translatable("immersiveastra.l10.payload"));
        return true;
    }

    static boolean unload(Entity rocket, ServerPlayer owner, InteractionHand hand) {
        if (!loaded(rocket) || !owner.getItemInHand(hand).isEmpty() || owner.isSpectator()
                || !owner.isAlive() || !owner.mayBuild()) return false;
        var payload = rocket.getPersistentData().getCompound(PAYLOAD);
        var item = ItemStack.parseOptional(rocket.registryAccess(), payload);
        if (item.isEmpty()) return false;
        owner.setItemInHand(hand, item);
        rocket.getPersistentData().remove(PAYLOAD);
        return true;
    }

    static boolean deploy(Entity rocket, UUID owner, BlockPos launchSite) {
        if (!loaded(rocket) || !(rocket.level() instanceof ServerLevel space) || owner == null || launchSite == null
                || space.dimension() == Level.OVERWORLD) return false;
        var server = space.getServer();
        var data = get(server);
        if (data.relays.deploy(rocket.getUUID(), owner, launchSite, server.overworld().getGameTime())) {
            data.setDirty();
            server.overworld().getDataStorage().save();
            var player = server.getPlayerList().getPlayer(owner);
            if (player != null) player.sendSystemMessage(Component.translatable("immersiveastra.l10.deployed", rocket.getUUID().toString()));
        }
        rocket.getPersistentData().remove(PAYLOAD);
        return true;
    }

    public static boolean deployed(MinecraftServer server, UUID flight) { return get(server).relays.contains(flight); }

    public static List<TelemetrySatellites.Reading> readings(MinecraftServer server, Predicate<UUID> allowed) {
        long now = server.overworld().getGameTime();
        return get(server).relays.entries().stream().filter(relay -> allowed.test(relay.owner()))
                .map(relay -> new TelemetrySatellites.Reading(relay.flight(),
                        "L-10 - " + relay.station().getX() + " / " + relay.station().getZ(),
                        relay.active(now) ? "active" : "repair", L10RelayLedger.RANGE, relay.signals(now))).toList();
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        IaCommands.mount(event.getDispatcher(), Commands.literal("satellite")
                .then(Commands.literal("load").then(Commands.argument("controller", BlockPosArgument.blockPos())
                        .executes(ctx -> payload(ctx.getSource().getPlayerOrException(), BlockPosArgument.getLoadedBlockPos(ctx, "controller"), true))))
                .then(Commands.literal("unload").then(Commands.argument("controller", BlockPosArgument.blockPos())
                        .executes(ctx -> payload(ctx.getSource().getPlayerOrException(), BlockPosArgument.getLoadedBlockPos(ctx, "controller"), false))))
                .then(Commands.literal("service").then(Commands.argument("flight", UuidArgument.uuid())
                        .suggests((ctx, builder) -> {
                            var player = ctx.getSource().getPlayer();
                            if (player != null) {
                                long now = player.server.overworld().getGameTime();
                                get(player.server).relays.entries().stream()
                                        .filter(r -> r.owner().equals(player.getUUID()) && !r.active(now))
                                        .filter(r -> r.flight().toString().startsWith(builder.getRemainingLowerCase()))
                                        .forEach(r -> builder.suggest(r.flight().toString(),
                                                Component.translatable("ia.actions.relay", r.station().toShortString())));
                            }
                            return builder.buildFuture();
                        })
                        .executes(ctx -> service(ctx.getSource().getPlayerOrException(), UuidArgument.getUuid(ctx, "flight"))))));
    }

    private static int payload(ServerPlayer player, BlockPos controller, boolean load) {
        var level = player.serverLevel();
        if (level.dimension() != Level.OVERWORLD || player.distanceToSqr(controller.getCenter()) > 64
                || !level.mayInteract(player, controller)
                || !(MetaMachine.getMachine(level, controller) instanceof cn.minerealms.ImmersiveAstra.launch.LaunchComplexMachine pad)
                || !pad.isFormed() || pad.vehicle() != HvVehicle.L10) return 0;
        var rocket = pad.craft();
        if (rocket == null || !rocket.staged()
                || !player.getUUID().equals(rocket.owner())) return 0;
        boolean accepted = load ? load(rocket, player, InteractionHand.MAIN_HAND) : unload(rocket, player, InteractionHand.MAIN_HAND);
        return accepted ? 1 : 0;
    }

    private static int service(ServerPlayer player, UUID flight) {
        var level = player.serverLevel();
        var data = get(level.getServer());
        var relay = data.relays.get(flight);
        long now = level.getGameTime();
        if (relay == null || !relay.owner().equals(player.getUUID()) || level.dimension() != Level.OVERWORLD
                || player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(relay.station())) > 64
                || !TelemetryAssets.controls(level, relay.station(), player.getUUID())
                || player.isSpectator() || !player.isAlive()) return 0;
        var supply = player.getMainHandItem();
        if (!supply.is(Items.REDSTONE)) {
            player.sendSystemMessage(Component.translatable("immersiveastra.l10.service_supply"));
            return 0;
        }
        if (relay.active(now)) return 0;
        if (!player.isCreative()) supply.shrink(1);
        data.relays.service(relay, now);
        data.setDirty();
        player.sendSystemMessage(Component.translatable("immersiveastra.l10.serviced"));
        return 1;
    }
}
