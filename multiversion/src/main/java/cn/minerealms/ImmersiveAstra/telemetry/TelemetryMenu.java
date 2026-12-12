package cn.minerealms.ImmersiveAstra.telemetry;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.ItemLike;
import net.neoforged.fml.ModList;

import java.util.*;

import static cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenterMachine.*;

/** Only server-created display stacks are sent to the client. No interaction can transfer them. */
final class TelemetryMenu extends ChestMenu {
    private final ServerPlayer viewer;
    private final TelemetryCenterMachine center;
    private final ItemStack pad;
    private long nextRefresh;
    private int page;
    private static boolean satelliteApiFailed;

    static void open(ServerPlayer player, TelemetryCenterMachine center, ItemStack pad) {
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new TelemetryMenu(id, player, center, pad),
                message("title")));
    }

    private TelemetryMenu(int id, ServerPlayer viewer, TelemetryCenterMachine center, ItemStack pad) {
        super(MenuType.GENERIC_9x6, id, viewer.getInventory(), new SimpleContainer(54), 6);
        this.viewer = viewer;
        this.center = center;
        this.pad = pad;
        refresh();
    }

    @Override public boolean stillValid(Player player) {
        return center.powered() && center.isFormed() && center.allows(player.getUUID())
                && (pad.isEmpty() ? player.level() == center.getLevel()
                        && player.blockPosition().distSqr(center.getPos()) < 45 * 45
                        : player.getMainHandItem() == pad || player.getOffhandItem() == pad);
    }

    @Override public void clicked(int slot, int button, ClickType type, Player player) {
        if (type == ClickType.PICKUP && (slot == 45 || slot == 53) && stillValid(player)) {
            page += slot == 45 ? -1 : 1;
            refresh();
        }
        sendAllDataToRemote();
    }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }

    @Override public void broadcastChanges() {
        if (viewer != null && viewer.tickCount >= nextRefresh && stillValid(viewer)) refresh();
        super.broadcastChanges();
    }

    private static ItemStack card(ItemLike item, Component name, Component... lines) {
        var stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, name);
        stack.set(DataComponents.LORE, new ItemLore(List.of(lines)));
        return stack;
    }

    private void refresh() {
        nextRefresh = viewer.tickCount + 20;
        var cards = new ArrayList<ItemStack>();
        var server = viewer.getServer();
        for (var level : server.getAllLevels()) {
            List<cn.minerealms.ImmersiveAstra.hv.FlightRocket> rockets = new ArrayList<>(level.getEntities(Astra.ROCKET.get(), entity -> center.allows(entity.owner())));
            rockets.addAll(level.getEntities(cn.minerealms.ImmersiveAstra.rocket.HeavySystems.ROCKET.get(),
                    entity -> center.allows(entity.owner())));
            for (var rocket : rockets) {
                var flight = rocket.telemetry();
                if (flight == null) continue;
                cards.add(card(Items.FIREWORK_ROCKET, message("rocket", rocket instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity ? rocket.getName() : flight.vehicle().toString(), flight.phase().toString()),
                        message("position", level.dimension().location().toString(), rocket.blockPosition().toShortString()),
                        message("flight", Math.round(flight.elapsed()), Math.round(flight.altitude())),
                        message("velocity", Math.round(flight.radialSpeed()), Math.round(flight.tangentSpeed())),
                        message("fuel", Math.round(flight.propellant1()), Math.round(flight.propellant2())),
                        message("energy", Math.round(flight.energyUsed()))));
            }
            for (var site : loaded(level)) {
                if (!site.solar || !site.isFormed() || !center.allows(site.getOwnerUUID())) continue;
                var lines = new ArrayList<Component>();
                site.addDisplayText(lines);
                cards.add(card(TelemetrySystems.PANEL.get(),
                        message("position", level.dimension().location().toString(), site.getPos().toShortString()),
                        lines.toArray(Component[]::new)));
            }
            if (level.dimension().equals(SpaceRuntime.SPACE)) {
                var station = StationSystems.ownedStation(viewer, level);
                if (station != null) cards.add(card(StationSystems.CORE.get(), message("station", station.toShortString())));
            }
            if (!satelliteApiFailed && ModList.get().isLoaded("gcyr")) satellites(level, cards);
        }
        for (var habitat : cn.minerealms.ImmersiveAstra.environment.Habitats.installations(server, center::allows)) {
            var climate = habitat.climate();
            cards.add(card(Items.OAK_SAPLING, habitat.name(),
                    message("position", habitat.dimension().toString(), habitat.pos().toShortString()),
                    message("climate", climate.temperature(), climate.pressure()),
                    message(climate.breathable() ? "breathable" : "unbreathable")));
        }
        var inventory = getContainer();
        inventory.clearContent();
        int last = Math.max(0, (cards.size() - 1) / 45);
        page = Math.clamp(page, 0, last);
        for (int slot = 0; slot < 45 && page * 45 + slot < cards.size(); slot++)
            inventory.setItem(slot, cards.get(page * 45 + slot));
        if (page > 0) inventory.setItem(45, card(Items.ARROW, message("previous")));
        if (page < last) inventory.setItem(53, card(Items.ARROW, message("next")));
        inventory.setItem(49, card(TelemetrySystems.DESK.get(), message("page", page + 1, last + 1, cards.size()),
                message(center.shared ? "shared" : "private"), message("help")));
    }

    private static Object call(Object object, String name) throws ReflectiveOperationException {
        return object.getClass().getMethod(name).invoke(object);
    }

    private void satellites(ServerLevel level, List<ItemStack> cards) {
        try {
            var api = Class.forName("argent_matter.gcyr.api.space.satellite.capability.SatelliteWorldSavedData");
            var data = api.getMethod("getOrCreate", ServerLevel.class).invoke(null, level);
            if (data == null) return;
            for (Object satellite : (List<?>) call(data, "getSatellites")) {
                var info = call(satellite, "getData");
                if (!center.allows((UUID) call(info, "owner"))) continue;
                var loc = call(info, "locationInWorld");
                String key = (String) call(call(satellite, "getType"), "toLangString");
                String status = (boolean) call(satellite, "isNeedsRepair") ? "repair"
                        : (boolean) call(satellite, "isJammed") ? "jammed" : "online";
                cards.add(card(Items.COMPASS, Component.translatable(key), message(status),
                        message("position", level.dimension().location().toString(), call(loc, "x") + " / " + call(loc, "y"))));
            }
        } catch (ReflectiveOperationException | LinkageError | ClassCastException ex) {
            satelliteApiFailed = true;
            com.mojang.logging.LogUtils.getLogger().warn("GCYR satellite telemetry unavailable", ex);
        }
    }
}
