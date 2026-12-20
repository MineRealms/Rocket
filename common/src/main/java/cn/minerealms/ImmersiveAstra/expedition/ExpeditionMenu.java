package cn.minerealms.ImmersiveAstra.expedition;

import java.util.Arrays;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;

/** A slot-free chart. Data values describe availability, never grant authority. */
public final class ExpeditionMenu extends AbstractContainerMenu {
    public static final int DEPART = 100, HELM = 101, SCAN = 102, RETURN = 103;
    public static final int UNAVAILABLE = 1, NO_STATION = 2, EQUIPMENT = 4, THERMAL = 8, BUSY = 16;
    public record RouteView(String code, ResourceLocation dimension, String tier, String motor,
                            int cells, int durationSeconds, String thermal) {}
    public static final List<RouteView> ROUTES = Arrays.stream(Expeditions.Route.values())
            .map(route -> new RouteView(route.code(), route.world.location(), route.tier, route.motor,
                    route.cells, route.duration / 20, route.thermalGear == null ? "none"
                            : route == Expeditions.Route.IO ? "hot" : "cold"))
            .toList();
    private static final int ACTIONS = ROUTES.size(), LENGTH = ACTIONS + 1;
    private final Player owner;
    private final SimpleContainerData state = new SimpleContainerData(LENGTH);
    private Component preview = Component.empty();
    private long lastRefresh = Long.MIN_VALUE;

    public ExpeditionMenu(int id, Inventory inventory) {
        super(ExpeditionPlatform.MENU.get(), id);
        owner = inventory.player;
        if (owner instanceof ServerPlayer player) preview = BeltFlights.preview(player);
        addDataSlots(state);
        refresh();
    }

    public static ExpeditionMenu read(int id, Inventory inventory, FriendlyByteBuf buffer) {
        var menu = new ExpeditionMenu(id, inventory);
        for (int i = 0; i < LENGTH; i++) menu.state.set(i, buffer.readUnsignedShort());
        String key = buffer.readUtf(256);
        int count = buffer.readVarInt();
        if (count < 0 || count > 8) throw new IllegalArgumentException("Invalid shuttle preview");
        Object[] args = new Object[count];
        for (int i = 0; i < count; i++) args[i] = buffer.readUtf(256);
        menu.preview = Component.translatable(key, args);
        return menu;
    }

    public static void write(FriendlyByteBuf buffer, ServerPlayer player) {
        for (int status : statuses(player)) buffer.writeShort(status);
        var contents = (TranslatableContents) BeltFlights.preview(player).getContents();
        buffer.writeUtf(contents.getKey(), 256);
        buffer.writeVarInt(contents.getArgs().length);
        for (Object argument : contents.getArgs()) buffer.writeUtf(String.valueOf(argument), 256);
    }

    public Component preview() { return preview; }

    public int routeStatus(int index) {
        return index >= 0 && index < ROUTES.size() ? state.get(index) : UNAVAILABLE;
    }

    public boolean canAction(int action) {
        if (action >= 0 && action < ROUTES.size()) return routeStatus(action) == 0;
        return action >= DEPART && action <= RETURN && (state.get(ACTIONS) & 1 << (action - DEPART)) != 0;
    }

    private static int[] statuses(ServerPlayer player) {
        int[] values = new int[LENGTH];
        var home = ExpeditionPlatform.station(player);
        boolean usable = usable(player);
        for (var route : Expeditions.Route.values()) {
            int status = player.server.getLevel(route.world) == null ? UNAVAILABLE : 0;
            if (home == null) status |= NO_STATION;
            if (!usable || player.isPassenger() || Expeditions.busy(player)) status |= BUSY;
            if (home != null && !route.ready(player, home)) status |= EQUIPMENT;
            if (!route.thermalReady(player)) status |= THERMAL;
            values[route.ordinal()] = status;
        }
        if (usable) {
            if (BeltFlights.canDepart(player)) values[ACTIONS] |= 1;
            if (BeltFlights.canHelm(player)) values[ACTIONS] |= 2;
            if (player.level().dimension().equals(Expeditions.BELT)) values[ACTIONS] |= 4;
            if (Expeditions.canReturnFromMenu(player) || BeltFlights.canReturnFromMenu(player)) values[ACTIONS] |= 8;
        }
        return values;
    }

    private static boolean usable(Player player) {
        return player.isAlive() && !player.isSpectator() && !player.isSleeping()
                && (player.isCreative() || player.getInventory().countItem(ExpeditionPlatform.item("orbital_atlas")) > 0);
    }

    private void refresh() {
        if (owner instanceof ServerPlayer player) {
            int[] values = statuses(player);
            for (int i = 0; i < LENGTH; i++) state.set(i, values[i]);
        }
    }

    @Override public void broadcastChanges() {
        long tick = owner.level().getGameTime();
        if (lastRefresh == Long.MIN_VALUE || tick - lastRefresh >= 10 || tick < lastRefresh) {
            refresh();
            lastRefresh = tick;
        }
        super.broadcastChanges();
    }
    @Override public boolean stillValid(Player player) { return player == owner && usable(player); }
    @Override public void clicked(int slot, int button, ClickType type, Player player) {}
    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }

    @Override public boolean clickMenuButton(Player player, int action) {
        if (!(player instanceof ServerPlayer server) || server.containerMenu != this || !stillValid(player)) return false;
        refresh();
        if (!canAction(action)) return false;
        server.closeContainer();
        if (action >= 0 && action < ROUTES.size()) Expeditions.request(server, Expeditions.Route.values()[action]);
        else switch (action) {
            case DEPART -> BeltFlights.depart(server);
            case HELM -> BeltFlights.helm(server);
            case SCAN -> Expeditions.scan(server);
            case RETURN -> Expeditions.request(server, null);
            default -> { return false; }
        }
        return true;
    }
}
