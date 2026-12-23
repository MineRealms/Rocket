package cn.minerealms.astracivilization.bandfolk;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

final class BandMenu extends AbstractContainerMenu {
    enum Page { HANDS, PEOPLE, ORDERS, PROFESSION, THEME, PERSONAL, DISMISS, GUIDE, TERRAIN, BLUEPRINTS }
    record View(Page page, UUID selected, int offset, UUID commander) {
        View(Page page, UUID selected, int offset) { this(page, selected, offset, null); }
    }
    static final int ROWS = 4;
    static final int SWITCH_CREW_BUTTON = 16;
    static final int SET_ADMIN_BUTTON = 23;
    static final int FOLLOW_COMBAT_BUTTON = 32;
    static final int TERRAIN_BUTTON = 33;
    static final int CANCEL_TERRAIN_BUTTON = 34;
    static final int QUICK_ORDER = 40;
    static final int BLUEPRINTS = 44;
    static final int BIND_BOX = 45, ROTATE = 46, MATERIALS = 47, START_LINE = 48, HIDE_PLAN = 49, PROGRESS = 50;
    static final int PLAN_BASE = 60, PLAN_COUNT = LinePlan.PRESETS.size() + 8;
    final CompoundTag data;

    BandMenu(int id, Inventory inventory, FriendlyByteBuf input) {
        this(id, input.readNbt());
    }

    BandMenu(int id, CompoundTag data) {
        super(Bandfolk.MENU.get(), id);
        this.data = data;
    }

    static CompoundTag snapshot(ServerPlayer player, View view) {
        var data = new CompoundTag();
        data.putString("page", view.page().name());
        var crews = BandData.get(player.serverLevel());
        var band = crews.managed(player.getUUID(), view.commander());
        if (band == null) return data;
        var captain = person(player, band.commander, "commander");
        data.putBoolean("owner", player.getUUID().equals(band.commander));
        data.putUUID("crew", band.commander);
        boolean gt = net.minecraftforge.fml.ModList.get().isLoaded("gtceu");
        data.putBoolean("gt", gt);
        if (gt && view.page() == Page.BLUEPRINTS) LineOrders.snapshot(player, band, data);
        data.putString("captainName", captain.getString("name"));
        data.putBoolean("canSwitchCrew", crews.manageable(player.getUUID()).size() > 1);
        BandService.pruneLoadedMarks(player.serverLevel(), band);
        data.putInt("missed", band.missedDays);
        data.putInt("wage", BandConfig.get().dailyWage);
        data.putBoolean("box", band.strongbox != null);
        data.putBoolean("farm", band.farmCenter != null);
        data.putInt("marks", band.marks.size());
        data.putString("order", key(band.order));
        data.putBoolean("followCombat", band.followCombat);
        if (band.project != null) {
            data.putString("project", key(band.project.kind));
            data.putInt("projectCursor", band.project.completed());
            data.putInt("projectSize", band.project.size());
            var survey = band.project.gather;
            if (survey != null) {
                var target = survey.targets.get(band.project.cursor);
                data.putString("resource", target.block().getDescriptionId());
                data.putString("at", target.pos().toShortString());
                var grade = GatherPlan.grade(target.block().defaultBlockState());
                if (grade != null) data.putString("grade", key(grade));
                if (survey.duration > 0) data.putInt("percent", (int)Math.min(100, 100L * survey.worked / survey.duration));
                if (!survey.status.isEmpty()) data.putString("gatherStatus", survey.status);
            }
        }
        List<CompoundTag> entries = new ArrayList<>();
        if (view.page() == Page.PEOPLE) {
            entries.add(captain);
            band.playerMembers.stream().filter(id -> !id.equals(band.commander))
                    .map(id -> person(player, id, band.isAdministrator(id) ? "admin" : "member"))
                    .sorted(BY_NAME).forEach(entries::add);
            var party = FtbParty.of(player.getUUID());
            player.getServer().getPlayerList().getPlayers().stream()
                    .filter(other -> other.isAlive() && !other.isSpectator() && !band.playerMembers.contains(other.getUUID()))
                    .filter(other -> BandService.near(player, other) || party.members().contains(other.getUUID()))
                    .map(other -> person(player, other.getUUID(), BandService.near(player, other) ? "nearby" : "ftb_party"))
                    .sorted(BY_NAME).forEach(entries::add);
        } else if (view.page() != Page.ORDERS && view.page() != Page.GUIDE && view.page() != Page.TERRAIN && view.page() != Page.BLUEPRINTS) {
            band.hands.forEach((id, hand) -> {
                var row = row(id, hand.name);
                row.putString("profession", key(hand.profession));
                row.putString("theme", key(hand.theme));
                row.putString("personal", hand.personalOrder == null ? "band" : key(hand.personalOrder));
                row.putInt("loyalty", hand.loyalty);
                entries.add(row);
            });
            entries.sort(BY_NAME);
        }
        int maxPage = entries.isEmpty() ? 0 : (entries.size() - 1) / ROWS;
        int page = Math.max(0, Math.min(view.offset(), maxPage));
        int selected = -1;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).getUUID("id").equals(view.selected())) { selected = i; break; }
        }
        if (selected >= 0) page = selected / ROWS;
        else if (!entries.isEmpty()) selected = page * ROWS;
        if (selected >= 0) data.put("selected", entries.get(selected).copy());
        var rows = new ListTag();
        for (int i = page * ROWS; i < Math.min(entries.size(), (page + 1) * ROWS); i++) rows.add(entries.get(i));
        data.put("rows", rows);
        data.putInt("offset", page);
        data.putInt("pages", maxPage + 1);
        return data;
    }

    private static String key(Enum<?> value) { return value.name().toLowerCase(Locale.ROOT); }
    private static final Comparator<CompoundTag> BY_NAME = Comparator.comparing((CompoundTag t) -> t.getString("name"))
            .thenComparing(t -> t.getUUID("id"));
    private static CompoundTag row(UUID id, String name) {
        var tag = new CompoundTag();
        tag.putUUID("id", id);
        tag.putString("name", name == null || name.isBlank() ? id.toString().substring(0, 8) : name);
        return tag;
    }
    private static CompoundTag person(ServerPlayer viewer, UUID id, String role) {
        var online = viewer.getServer().getPlayerList().getPlayer(id);
        var cache = viewer.getServer().getProfileCache();
        String name = online != null ? online.getGameProfile().getName() : cache == null ? null :
                cache.get(id).map(com.mojang.authlib.GameProfile::getName).orElse(null);
        var row = row(id, name);
        row.putString("role", role);
        row.putBoolean("online", online != null);
        return row;
    }

    Page page() { return Page.valueOf(data.getString("page")); }
    UUID commander() { return data.hasUUID("crew") ? data.getUUID("crew") : null; }
    ListTag rows() { return data.getList("rows", Tag.TAG_COMPOUND); }
    CompoundTag selected() { return data.getCompound("selected"); }

    @Override public boolean stillValid(Player player) {
        if (!BandLedger.held(player)) return false;
        UUID commander = commander();
        return !(player instanceof ServerPlayer server) || commander == null
                || BandData.get(server.serverLevel()).managed(player.getUUID(), commander) != null;
    }
    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }

    // Vanilla routes the button through the player's currently open container id.
    // Targets are taken from that server-side view, never from a client-supplied UUID.
    @Override public boolean clickMenuButton(Player user, int button) {
        if (!(user instanceof ServerPlayer player) || player.containerMenu != this || !stillValid(player)) return false;
        UUID id = selected().hasUUID("id") ? selected().getUUID("id") : null;
        UUID commander = commander();
        int offset = data.getInt("offset");
        Page page = page();
        if (button == 15) {
            BandLedger.show(player, new View(Page.GUIDE, null, 0, commander));
            return true;
        }
        if (button >= 0 && button <= 2) {
            BandLedger.show(player, new View(Page.values()[button], null, 0, commander));
            return true;
        }
        if (commander == null) return false;
        if (!player.isAlive() || player.isSpectator()) return false;
        if (page == Page.HANDS && id != null && button >= QUICK_ORDER && button < QUICK_ORDER + BandData.Order.values().length) {
            var order = BandData.Order.values()[button - QUICK_ORDER];
            if (!BandService.action(player, commander, "personal", id, order.name())) return false;
            BandLedger.show(player, new View(Page.HANDS, id, offset, commander));
            return true;
        }
        boolean dispatch = page == Page.HANDS || page == Page.ORDERS;
        if (dispatch && button == BLUEPRINTS && data.getBoolean("gt")) {
            BandLedger.show(player, new View(Page.BLUEPRINTS, null, 0, commander));
            return true;
        }
        if (page == Page.BLUEPRINTS && button != SWITCH_CREW_BUTTON) {
            var crew = BandData.get(player.serverLevel()).managed(player.getUUID(), commander);
            return crew != null && data.getBoolean("gt") && LineOrders.click(player, crew, data, button);
        }
        if (dispatch && button == TERRAIN_BUTTON) {
            BandLedger.show(player, new View(Page.TERRAIN, null, 0, commander));
            return true;
        }
        if (page == Page.TERRAIN && button != SWITCH_CREW_BUTTON) {
            int index = button - 20;
            if (button == CANCEL_TERRAIN_BUTTON)
                BandService.action(player, commander, "cancel_terrain", null, "");
            else if (index >= 0 && index < HandTerrain.Kind.values().length) {
                if (!BandService.action(player, commander, "terrain_kind", null, HandTerrain.Kind.values()[index].name())) return false;
                player.closeContainer();
                return true;
            } else return false;
            BandLedger.show(player, new View(Page.TERRAIN, null, 0, commander));
            return true;
        }
        if (button == SWITCH_CREW_BUTTON) {
            var crews = BandData.get(player.serverLevel()).manageable(player.getUUID());
            if (crews.size() < 2) return false;
            for (int i = 0; i < crews.size(); i++) {
                if (crews.get(i).commander.equals(commander)) {
                    BandLedger.show(player, new View(Page.HANDS, null, 0, crews.get((i + 1) % crews.size()).commander));
                    return true;
                }
            }
            return false;
        }
        if (button == 3 || button == 4) {
            BandLedger.show(player, new View(page, null, offset + (button == 3 ? -1 : 1), commander));
            return true;
        }
        if (button >= 5 && button < 5 + rows().size()) {
            BandLedger.show(player, new View(page, rows().getCompound(button - 5).getUUID("id"), offset, commander));
            return true;
        }
        if (page == Page.HANDS && id != null && button >= 10 && button <= 13) {
            BandLedger.show(player, new View(Page.values()[Page.PROFESSION.ordinal() + button - 10], id, offset, commander));
            return true;
        }
        if (page.ordinal() >= Page.PROFESSION.ordinal() && button == 14) {
            BandLedger.show(player, new View(Page.HANDS, id, offset, commander));
            return true;
        }
        boolean known = true;
        int n = button - 20;
        if (page == Page.ORDERS && n >= 0 && n < BandData.Order.values().length) {
            BandService.action(player, commander, "order", null, BandData.Order.values()[n].name());
        } else if (page == Page.ORDERS && (button == 30 || button == 31)) {
            BandService.action(player, commander, button == 30 ? "clear_box" : "clear_farm", null, "");
        } else if (page == Page.ORDERS && button == FOLLOW_COMBAT_BUTTON) {
            BandService.action(player, commander, "toggle_follow_combat", null, "");
        } else if (page == Page.PEOPLE && id != null && button >= 20 && button <= 22) {
            BandService.action(player, commander, List.of("invite","kick","transfer").get(n), id, "");
        } else if (page == Page.PEOPLE && id != null && button == SET_ADMIN_BUTTON) {
            BandService.action(player, commander, "set_admin", id, Boolean.toString(!selected().getString("role").equals("admin")));
        } else if (page == Page.PROFESSION && id != null && n >= 0 && n < BandData.Profession.values().length) {
            BandService.action(player, commander, "profession", id, BandData.Profession.values()[n].name());
        } else if (page == Page.THEME && id != null && n >= 0 && n < BandData.TradeTheme.values().length) {
            BandService.action(player, commander, "theme", id, BandData.TradeTheme.values()[n].name());
        } else if (page == Page.PERSONAL && id != null && n >= 0 && n <= BandData.Order.values().length) {
            BandService.action(player, commander, "personal", id, n == 0 ? "BAND" : BandData.Order.values()[n - 1].name());
        } else if (page == Page.DISMISS && id != null && button == 20) {
            BandService.action(player, commander, "dismiss", id, "");
        } else known = false;
        if (known) BandLedger.show(player, new View(page.ordinal() >= Page.PROFESSION.ordinal() ? Page.HANDS : page, id, offset, commander));
        return known;
    }
}
