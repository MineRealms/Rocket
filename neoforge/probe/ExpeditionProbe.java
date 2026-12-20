package test;

import cn.minerealms.ImmersiveAstra.equipment.EvaSuitPower;
import cn.minerealms.ImmersiveAstra.expedition.ExpeditionMenu;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions.Route;
import cn.minerealms.ImmersiveAstra.expedition.ExpeditionPlatform;
import cn.minerealms.ImmersiveAstra.lunar.LunarSystems;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;

import java.util.List;
import java.util.Locale;

import static cn.minerealms.ImmersiveAstra.expedition.ExpeditionPlatform.item;

/** Exercise every route as a survival player with no command privileges. */
final class ExpeditionProbe {
    private enum Suit {
        STANDARD, COLD, HOT;

        Item item() {
            return switch (this) {
                case STANDARD -> LunarSystems.EVA_KIT.get();
                case COLD -> LunarSystems.COLD_EVA_SUIT.get();
                case HOT -> LunarSystems.HEAT_EVA_SUIT.get();
            };
        }

        ItemStack stack(boolean charged) {
            var stack = new ItemStack(item());
            if (charged) EvaSuitPower.receive(stack, EvaSuitPower.CAPACITY, false);
            return stack;
        }
    }

    private record Trip(Route route, String motor, String tier, int cells, int ticks, Suit suit) {
        String command() { return "ia expedition " + route.name().toLowerCase(Locale.ROOT); }
        Item drive() { return item(motor + "_drive"); }
        Item cell() { return item(motor + "_cell"); }
    }

    private static final List<Trip> TRIPS = List.of(
            new Trip(Route.MARS, "argon", "IV", 2, 160, Suit.STANDARD),
            new Trip(Route.BELT_SURVEY, "argon", "IV", 3, 200, Suit.STANDARD),
            new Trip(Route.VENUS, "xenon", "LuV", 3, 240, Suit.STANDARD),
            new Trip(Route.MERCURY, "xenon", "LuV", 4, 300, Suit.STANDARD),
            new Trip(Route.PROXIMA, "helium", "ZPM", 8, 500, Suit.STANDARD),
            new Trip(Route.CERES, "xenon", "LuV", 4, 320, Suit.COLD),
            new Trip(Route.JUPITER_ORBIT, "helium", "ZPM", 4, 360, Suit.COLD),
            new Trip(Route.IO, "helium", "ZPM", 5, 380, Suit.HOT),
            new Trip(Route.EUROPA, "helium", "ZPM", 5, 400, Suit.COLD),
            new Trip(Route.GANYMEDE, "helium", "ZPM", 6, 420, Suit.COLD),
            new Trip(Route.SATURN_RINGS, "krypton", "UV", 4, 460, Suit.COLD),
            new Trip(Route.ENCELADUS, "krypton", "UV", 5, 480, Suit.COLD),
            new Trip(Route.TITAN, "krypton", "UV", 6, 500, Suit.COLD),
            new Trip(Route.PLUTO, "krypton", "UV", 8, 600, Suit.COLD),
            new Trip(Route.BARNARDA_C, "krypton", "UV", 12, 720, Suit.COLD)
    );

    private static final int ATLAS_SLOT = 0;
    private static final int DRIVE_SLOT = 1;
    private static final int FARE_SLOT = 2;
    private static final int PACK_SLOT = 3;

    private static int index = -1;
    private static long since;
    private static long waitingForStation = -1;
    private static boolean back;
    private static BlockPos home;

    static boolean test(ServerPlayer player, ServerLevel space) throws Exception {
        long now = player.server.overworld().getGameTime();
        if (index < 0) {
            if (!List.of(Route.values()).equals(TRIPS.stream().map(Trip::route).toList())) {
                throw new AssertionError("Expedition route list or ordering changed");
            }
            home = StationSystems.ownedStation(player, space);
            if (home == null) throw new AssertionError("Expedition origin missing");
            space.getChunkSource().addRegionTicket(TicketType.POST_TELEPORT, new ChunkPos(home), 5, player.getId());
            player.setGameMode(GameType.SURVIVAL);
            StationSystems.allowSiteTransition(player);
            player.teleportTo(space, home.getX() + .5, home.getY(), home.getZ() + .5, 0, 0);
            index = 0;
        }
        var trip = TRIPS.get(index);
        long elapsed = now - since;
        if (since != 0 && elapsed > (back ? 100 : trip.ticks()) + 650) {
            throw new AssertionError("Expedition timeout " + trip.route() + " return=" + back + " at " + player.position());
        }
        if (since == 0) {
            if (back) {
                // The return record survives loss of the atlas and reusable drive.
                player.getInventory().setItem(ATLAS_SLOT, ItemStack.EMPTY);
                player.getInventory().setItem(DRIVE_SLOT, ItemStack.EMPTY);
                run(player, "ia expedition return");
            } else {
                if (!stationReady(player, space, trip, now)) return false;
                checkSurvivalGates(player, trip);
                if (trip.route() == Route.SATURN_RINGS) {
                    var menu = openChart(player);
                    int action = trip.route().ordinal();
                    if (!menu.canAction(action) || !menu.clickMenuButton(player, action)
                            || player.containerMenu != player.inventoryMenu) {
                        throw new AssertionError("Chart failed to launch " + trip.route());
                    }
                } else {
                    if (index == 0) checkChart(player);
                    run(player, trip.command());
                }
            }
            System.out.println("ASTRA_EXPERIMENT " + (back ? "ia expedition return" : trip.command()) + " " + player.position());
            since = now;
            return false;
        }
        if (!back) {
            if (!player.level().dimension().equals(trip.route().world)) return false;
            if (elapsed < trip.ticks()) throw new AssertionError("Expedition arrived before countdown " + trip.route());
            if (player.getInventory().countItem(trip.cell()) != 0 || player.getInventory().countItem(trip.drive()) != 1)
                throw new AssertionError("Incorrect fare for " + trip.route());
            checkLanding(player, trip);
            System.out.println("ASTRA_EXPEDITION_LANDED " + trip.route() + " " + player.position());
            back = true;
            since = 0;
            return false;
        }
        if (player.level() != space) return false;
        if (elapsed < 100 || !home.closerThan(player.blockPosition(), 12))
            throw new AssertionError("Wrong return countdown or station for " + trip.route());
        System.out.println("ASTRA_EXPEDITION_OK " + trip.route());
        back = false;
        since = 0;
        if (++index != TRIPS.size()) return false;
        player.getInventory().clearContent();
        System.out.println("ASTRA_SURVIVAL_GATES_OK");
        return true;
    }

    private static boolean stationReady(ServerPlayer player, ServerLevel space, Trip trip, long now) {
        var site = StationSystems.claimAt(player.serverLevel(), player.blockPosition());
        if (player.serverLevel() != space || site == null || !site.anchor().equals(home)
                || !site.dock(player.getUUID()) || !site.orbiting("earth") || !home.closerThan(player.blockPosition(), 24)) {
            throw new AssertionError("Expedition origin or docking authorization changed before " + trip.route());
        }
        // The station's structure samples loaded chunks on later ticks after a dimension return.
        if (!site.ready()) {
            if (waitingForStation < 0) waitingForStation = now;
            if (now - waitingForStation > 200) {
                throw new AssertionError("Expedition station did not become ready for " + trip.route()
                        + " at " + home + ", oxygen=" + site.oxygen() + ", energy=" + site.energy());
            }
            return false;
        }
        if (waitingForStation >= 0) {
            System.out.println("ASTRA_EXPEDITION_STATION_READY " + trip.route() + " wait=" + (now - waitingForStation));
            waitingForStation = -1;
        }
        return true;
    }

    private static ExpeditionMenu openChart(ServerPlayer player) throws Exception {
        run(player, "ia expedition");
        if (!(player.containerMenu instanceof ExpeditionMenu menu)
                || menu.getType() != ExpeditionPlatform.MENU.get() || !menu.slots.isEmpty())
            throw new AssertionError("Expected a dedicated orbital chart without item slots");
        return menu;
    }

    private static void checkChart(ServerPlayer player) throws Exception {
        var menu = openChart(player);
        if (ExpeditionMenu.ROUTES.size() != TRIPS.size() || !menu.canAction(Route.MARS.ordinal())
                || menu.canAction(ExpeditionMenu.RETURN) || menu.clickMenuButton(player, ExpeditionMenu.RETURN))
            throw new AssertionError("Incorrect chart actions at the home station");
        for (var trip : TRIPS) {
            var view = ExpeditionMenu.ROUTES.get(trip.route().ordinal());
            String thermal = trip.suit() == Suit.STANDARD ? "none" : trip.suit().name().toLowerCase(Locale.ROOT);
            if (!view.code().equals(trip.route().name().toLowerCase(Locale.ROOT))
                    || !view.dimension().equals(trip.route().world.location())
                    || !view.motor().equals(trip.motor()) || !view.tier().equals(trip.tier())
                    || view.cells() != trip.cells() || view.durationSeconds() * 20 != trip.ticks()
                    || !view.thermal().equals(thermal)) {
                throw new AssertionError("Incorrect chart destination or fare for " + trip.route());
            }
        }
        if (menu.clickMenuButton(player, Route.SATURN_RINGS.ordinal()) || player.containerMenu != menu)
            throw new AssertionError("Chart accepted the Saturn route with only Mars supplies");
        player.closeContainer();
    }

    private static void checkLanding(ServerPlayer player, Trip trip) throws Exception {
        var level = player.serverLevel();
        var floor = player.blockPosition().below();
        if (trip.route() == Route.SATURN_RINGS) {
            if (!openChart(player).canAction(ExpeditionMenu.RETURN))
                throw new AssertionError("Missing return action after arrival");
            player.closeContainer();
        }
        if (!level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP))
            throw new AssertionError("Unsupported arrival on " + trip.route());
        if (trip.route() == Route.BELT_SURVEY) {
            if (!level.getBlockState(new BlockPos(0, 124, 5)).is(ExpeditionPlatform.block("relay_console")))
                throw new AssertionError("Relay not generated");
            run(player, "ia expedition scan");
        }
        if (trip.route() == Route.JUPITER_ORBIT || trip.route() == Route.SATURN_RINGS) {
            if (player.blockPosition().getY() != 124 || !level.getFluidState(floor).isEmpty())
                throw new AssertionError("Unsafe orbital deck arrival on " + trip.route());
        }
    }

    private static void checkSurvivalGates(ServerPlayer player, Trip trip) throws Exception {
        var inventory = player.getInventory();
        inventory.clearContent();
        inventory.setItem(ATLAS_SLOT, new ItemStack(item("orbital_atlas")));
        inventory.setItem(DRIVE_SLOT, new ItemStack(trip.drive()));
        inventory.setItem(FARE_SLOT, new ItemStack(trip.cell(), trip.cells()));
        if (trip.route() == Route.BELT_SURVEY) {
            player.setItemSlot(EquipmentSlot.CHEST, trip.suit().stack(true));
            rejected(player, trip, "Missing belt pack allowed");
            inventory.setItem(PACK_SLOT, new ItemStack(item("belt_pack")));
        }

        player.setItemSlot(EquipmentSlot.CHEST, trip.suit().stack(false));
        rejected(player, trip, "Uncharged EVA allowed");
        if (trip.suit() != Suit.STANDARD) {
            player.setItemSlot(EquipmentSlot.CHEST, Suit.STANDARD.stack(true));
            rejected(player, trip, "Wrong thermal suit allowed");
        }
        player.setItemSlot(EquipmentSlot.CHEST, trip.suit().stack(true));

        inventory.setItem(ATLAS_SLOT, ItemStack.EMPTY);
        rejected(player, trip, "Missing atlas allowed");
        inventory.setItem(ATLAS_SLOT, new ItemStack(item("orbital_atlas")));
        inventory.setItem(DRIVE_SLOT, ItemStack.EMPTY);
        rejected(player, trip, "Missing drive allowed");
        inventory.setItem(DRIVE_SLOT, new ItemStack(trip.drive()));
        inventory.setItem(FARE_SLOT, new ItemStack(trip.cell(), trip.cells() - 1));
        rejected(player, trip, "Insufficient fare allowed");
        inventory.setItem(FARE_SLOT, new ItemStack(trip.cell(), trip.cells()));

        run(player, trip.command());
        if (run(player, "ia expedition cancel") != 1 || inventory.countItem(trip.cell()) != trip.cells())
            throw new AssertionError("Correct supplies rejected or cancellation billed for " + trip.route());
    }

    private static void rejected(ServerPlayer player, Trip trip, String reason) throws Exception {
        run(player, trip.command());
        if (run(player, "ia expedition cancel") != 0) throw new AssertionError(reason + " on " + trip.route());
    }

    private static int run(ServerPlayer player, String command) throws Exception {
        return player.server.getCommands().getDispatcher().execute(command, player.createCommandSourceStack().withPermission(0));
    }
}
