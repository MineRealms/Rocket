package cn.minerealms.ImmersiveAstra.rocket;

import cn.minerealms.ImmersiveAstra.station.HeavyCargoBerth;
import cn.minerealms.ImmersiveAstra.station.StationBerths;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.util.UUID;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = IA.MODID)
public final class S50Supply extends SavedData {
    private static final String DATA_ID = "astra_s50_supply";
    private static final String PLAYER_TAG = "ForgeData";
    private static final S50SupplyStorage.Reader READ_SAVE = path -> NbtIo.readCompressed(path.toFile());
    private S50SupplyReceipts receipts = new S50SupplyReceipts();

    private static S50Supply get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(S50Supply::load, S50Supply::new, DATA_ID);
    }

    private static S50Supply load(CompoundTag root) {
        var data = new S50Supply();
        data.receipts.load(root);
        return data;
    }

    @Override public CompoundTag save(CompoundTag root) {
        return receipts.save(root);
    }

    private boolean commit(MinecraftServer server, S50SupplyReceipts next) {
        var path = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(DATA_ID + ".dat");
        var root = new CompoundTag();
        root.put("data", next.save(new CompoundTag()));
        NbtUtils.addCurrentDataVersion(root);
        try {
            S50SupplyStorage.write(path, root);
            receipts = next;
            return true;
        } catch (IOException error) {
            com.mojang.logging.LogUtils.getLogger().error("Could not commit S-50 receipts", error);
            return false;
        }
    }

    public static boolean signed(MinecraftServer server, UUID ship, UUID actor) {
        return get(server).receipts.signed(ship, actor);
    }

    public static BlockPos destination(ServerLevel level, UUID station, UUID actor) {
        var target = StationData.get(level.getServer()).station(station);
        return target != null && !target.isElevator() && target.status == StationData.Status.READY
                && target.canAccessCargo(actor) && target.orbiting("earth")
                && get(level.getServer()).receipts.canReceive(station) ? HeavyCargoBerth.collar(target).west(12).above(18) : null;
    }

    static boolean receive(ServerLevel level, RocketEntity ship, UUID station, UUID actor) {
        if (!(level.dimension().equals(StationService.host(level.getServer()))) || level.getEntity(ship.getUUID()) != ship || !ship.getPassengers().isEmpty()) return false;
        var data = get(level.getServer());
        if (data.receipts.signed(ship.getUUID(), actor)) {
            ship.cargo().deserializeNBT(new net.minecraftforge.items.ItemStackHandler(27).serializeNBT());
            return true;
        }
        var point = destination(level, station, actor);
        if (point == null || ship.distanceToSqr(point.getCenter()) > 4) return false;
        var target = StationData.get(level.getServer()).station(station);
        if (!HeavyCargoBerth.ready(level, target)) return false;

        var berths = StationBerths.get(level.getServer());
        if (berths.reserve(station, ship.getUUID(), StationBerths.Port.H1) != StationBerths.Port.H1) return false;
        try {
            var cargo = new ListTag();
            var stacks = ship.cargo();
            for (int slot = 0; slot < stacks.getSlots(); slot++) {
                var stack = stacks.getStackInSlot(slot);
                if (!stack.isEmpty()) cargo.add(stack.save(new CompoundTag()));
            }
            var next = data.receipts.copy();
            if (!next.receive(ship.getUUID(), station, actor, cargo) || !data.commit(level.getServer(), next)) return false;
        } finally {
            berths.release(station, ship.getUUID());
        }
        // The receipt is already on disk. An earlier entity snapshot can replay it.
        ship.cargo().deserializeNBT(new net.minecraftforge.items.ItemStackHandler(27).serializeNBT());
        return true;
    }

    static void reconcile(ServerLevel level, RocketEntity ship, UUID actor) {
        if (actor != null && signed(level.getServer(), ship.getUUID(), actor)) ship.cargo().deserializeNBT(new net.minecraftforge.items.ItemStackHandler(27).serializeNBT());
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        FlightCommands.register(event.getDispatcher());
        cn.minerealms.ImmersiveAstra.command.IaCommands.mount(event.getDispatcher(), Commands.literal("s50")
                .then(Commands.literal("collect").executes(ctx -> collect(ctx.getSource().getPlayerOrException()))));
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            get(player.serverLevel().getServer()).reconcileClaim(player);
        }
    }

    private boolean reconcileClaim(ServerPlayer player) {
        var claim = receipts.pending(player.getUUID());
        if (claim == null) return true;
        try {
            var file = S50SupplyStorage.playerFile(player);
            boolean missing = Files.notExists(file);
            if (missing && claim.hadSave()) return false;
            boolean paid = !missing && S50SupplyStorage.savedAcceptance(player, claim.token(), READ_SAVE, PLAYER_TAG);
            // Do not release or finish a parcel while the live and saved player disagree.
            if (paid != S50SupplyStorage.accepted(player, claim.token())) return false;
            return finishClaim(player, claim, paid);
        } catch (IOException error) {
            com.mojang.logging.LogUtils.getLogger().warn("Unconfirmed S-50 collection for {}", player.getUUID(), error);
            return false;
        }
    }

    private boolean finishClaim(ServerPlayer player, S50SupplyReceipts.Claim claim, boolean paid) {
        var next = receipts.copy();
        next.resolve(claim, paid);
        return commit(player.serverLevel().getServer(), next);
    }

    private static int collect(ServerPlayer player) {
        var level = player.serverLevel();
        var target = StationService.current(player);
        if (target == null || !target.canAccessCargo(player.getUUID()) || player.isSpectator()
                || !player.isAlive() || player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(target.core())) > 64) {
            player.sendSystemMessage(Component.translatable("immersiveastra.s50.collect_access"));
            return 0;
        }
        var data = get(level.getServer());
        if (!data.reconcileClaim(player)) return 0;
        var receipt = data.receipts.next(target.id);
        if (receipt == null) {
            player.sendSystemMessage(Component.translatable("immersiveastra.s50.collect_empty"));
            return 0;
        }
        var plan = S50SupplyStorage.plan(player.getInventory(), receipt.stacks(), ItemStack::of,
                stack -> stack.save(new CompoundTag()));
        if (plan.count() == 0) {
            player.sendSystemMessage(Component.translatable("immersiveastra.s50.collected", 0));
            return 0;
        }

        var reserved = data.receipts.copy();
        var claim = reserved.reserve(receipt, player.getUUID(), !Files.notExists(S50SupplyStorage.playerFile(player)), plan.remaining());
        if (!data.commit(level.getServer(), reserved)) return 0;
        try {
            if (!S50SupplyStorage.grant(player, claim.token(), plan, READ_SAVE, PLAYER_TAG)) {
                com.mojang.logging.LogUtils.getLogger().warn("S-50 claim not confirmed in player save for {}", player.getUUID());
                return 0;
            }
        } catch (IOException error) {
            com.mojang.logging.LogUtils.getLogger().error("Could not verify S-50 inventory for {}", player.getUUID(), error);
            return 0;
        }
        data.finishClaim(player, claim, true);
        player.sendSystemMessage(Component.translatable("immersiveastra.s50.collected", plan.count()));
        return plan.count();
    }
}
