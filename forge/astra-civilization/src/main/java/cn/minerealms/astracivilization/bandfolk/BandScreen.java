package cn.minerealms.astracivilization.bandfolk;

import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = Bandfolk.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BandScreen extends AbstractContainerScreen<BandMenu> {
    private static final int INK = 0xFFF0E1BF;
    private static final int MUTED = 0xFFB5AD99;
    private static final int GOLD = 0xFFE6BA73;

    @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            MenuScreens.register(Bandfolk.MENU.get(), BandScreen::new);
            MenuScreens.register(Bandfolk.EQUIPMENT_MENU.get(), HandEquipmentScreen::new);
        });
    }

    BandScreen(BandMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 306;
        imageHeight = 221;
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("ledger.bandfolk." + key, args);
    }

    private static Component term(String type, String name) {
        return Component.translatable(type + ".bandfolk." + name.toLowerCase(Locale.ROOT));
    }

    @Override protected void init() {
        super.init();
        boolean empty = menu.commander() == null;
        button(empty ? 12 : 269, empty ? 138 : 4, empty ? 150 : 27, empty ? 19 : 14,
                empty ? Component.translatable("item.bandfolk.handbook") : Component.literal("?"),
                () -> CrewHandbookScreen.open(this), false);
        if (menu.commander() == null) return;
        var page = menu.page();
        boolean owner = menu.data.getBoolean("owner");
        if (menu.data.getBoolean("canSwitchCrew"))
            button(132, 3, 132, 15, tr("switch_crew", menu.data.getString("captainName")), BandMenu.SWITCH_CREW_BUTTON, false);
        for (int i = 0; i < 3; i++) {
            var tab = BandMenu.Page.values()[i];
            button(9 + i * 96, 25, 91, 16, tr(tab.name().toLowerCase(Locale.ROOT)), i,
                    page == tab || i == 2 && page == BandMenu.Page.TERRAIN
                            || i == 0 && page.ordinal() >= BandMenu.Page.PROFESSION.ordinal() && page.ordinal() <= BandMenu.Page.DISMISS.ordinal());
        }
        if (page == BandMenu.Page.GUIDE) return;
        if (page == BandMenu.Page.TERRAIN) {
            var kinds = HandTerrain.Kind.values();
            for (int i = 0; i < kinds.length; i++)
                button(11, 60 + 14 * i, 140, 13, term("terrain", kinds[i].name()), 20 + i, false);
            button(11, 159, 130, 17, tr("cancel_terrain"), BandMenu.CANCEL_TERRAIN_BUTTON, false);
            return;
        }
        if (page != BandMenu.Page.ORDERS) {
            for (int i = 0; i < menu.rows().size(); i++) {
                var row = menu.rows().getCompound(i);
                var label = Component.literal(row.getString("name")).append("  ").append(page == BandMenu.Page.PEOPLE ?
                        tr(row.getString("role")) : term("profession", row.getString("profession")));
                button(10, 48 + 21*i, 145, 19, label, i + 5, row.equals(menu.selected()));
            }
            int offset = menu.data.getInt("offset");
            if (offset > 0) button(10, 137, 26, 15, Component.literal("‹"), 3, false);
            if (offset + 1 < menu.data.getInt("pages")) button(128, 137, 27, 15, Component.literal("›"), 4, false);
        }
        var selected = menu.selected();
        if (page == BandMenu.Page.ORDERS) {
            enumButtons("order", BandData.Order.values(), 11, 65);
            if (owner) {
                button(167, 65, 126, 17, tr("clear_box"), 30, false);
                button(167, 85, 126, 17, tr("clear_farm"), 31, false);
            }
            boolean followCombat = menu.data.getBoolean("followCombat");
            button(167, 140, 126, 17, tr(followCombat ? "follow_combat_on" : "follow_combat_off"),
                    BandMenu.FOLLOW_COMBAT_BUTTON, followCombat);
            button(167, 159, 126, 17, tr("terrain"), BandMenu.TERRAIN_BUTTON, false);
        } else if (!selected.isEmpty()) {
            switch (page) {
                case HANDS -> {
                    button(166, 79, 130, 16, tr("profession"), 10, false);
                    if (selected.getString("profession").equals("trader")) button(166, 97, 130, 16, tr("theme"), 11, false);
                    button(166, 115, 130, 16, tr("personal"), 12, false);
                    button(166, 133, 130, 16, tr("dismiss"), 13, false);
                }
                case PEOPLE -> {
                    String role = selected.getString("role");
                    if (role.equals("nearby") || role.equals("ftb_party")) button(166, 82, 130, 18, tr("invite"), 20, false);
                    if (owner && (role.equals("member") || role.equals("admin"))) {
                        boolean admin = role.equals("admin");
                        button(166, 62, 130, 18, tr(admin ? "admin_on" : "admin_off"), BandMenu.SET_ADMIN_BUTTON, admin);
                        button(166, 82, 130, 18, tr("kick"), 21, false);
                        if (selected.getBoolean("online")) button(166, 104, 130, 18, tr("transfer"), 22, false);
                    }
                }
                case PROFESSION -> enumButtons("profession", BandData.Profession.values(), 166, 65);
                case THEME -> enumButtons("theme", BandData.TradeTheme.values(), 166, 65);
                case PERSONAL -> {
                    button(166, 65, 130, 16, term("order", "band"), 20, false);
                    for (int i = 0; i < BandData.Order.values().length; i++)
                        button(166, 83 + i * 17, 130, 16, term("order", BandData.Order.values()[i].name()), 21 + i, false);
                }
                case DISMISS -> button(166, 88, 130, 18, tr("confirm_dismiss"), 20, false);
                default -> {}
            }
            if (page.ordinal() >= BandMenu.Page.PROFESSION.ordinal()) button(166, 159, 130, 15, tr("back"), 14, false);
        }
    }

    private void enumButtons(String type, Enum<?>[] values, int x, int y) {
        boolean compact = values.length > 4 && menu.page() != BandMenu.Page.TERRAIN;
        for (int i = 0; i < values.length; i++) {
            Component label = term(type, values[i].name());
            if (menu.page() == BandMenu.Page.THEME) label = tr("price", label, 1);
            button(x + (compact ? (i % 2) * 66 : 0), y + (compact ? i / 2 : i) * 19,
                    compact ? 64 : 130, 17, label, 20 + i, false);
        }
    }

    private void button(int x, int y, int w, int h, Component name, int id, boolean selected) {
        button(x, y, w, h, name, () -> {
            if (minecraft != null && minecraft.gameMode != null)
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }, selected);
    }

    private void button(int x, int y, int w, int h, Component name, Runnable action, boolean selected) {
        addRenderableWidget(new AbstractButton(leftPos + x, topPos + y, w, h, name) {
            @Override public void onPress() { action.run(); }
            @Override protected void renderWidget(GuiGraphics g, int mx, int my, float dt) {
                int x = getX(), y = getY();
                g.fill(x,y,x+width,y+height, isHoveredOrFocused() ? 0xFF535147 : selected ? 0xFF45443B : 0xFF343630);
                g.fill(x,y,x+2,y+height,selected || isHoveredOrFocused() ? GOLD : 0xFF67685A);
                String label = font.plainSubstrByWidth(getMessage().getString(), width - 8);
                g.drawString(font,label,x+5,y+(height-8)/2,selected ? GOLD : INK,false);
            }
            @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
        });
    }

    @Override protected void renderBg(GuiGraphics g, float dt, int mx, int my) {
        int x = leftPos, y = topPos;
        g.fill(x,y,x+imageWidth,y+imageHeight,0xFF9C825A);
        g.fill(x+1,y+1,x+imageWidth-1,y+imageHeight-1,0xFF252923);
        g.fill(x+1,y+1,x+imageWidth-1,y+21,0xFF3E4036);
        g.fill(x+9,y+178,x+297,y+179,0xFF655D48);
        if (menu.commander() != null && menu.page() != BandMenu.Page.GUIDE) g.fill(x+160,y+47,x+161,y+154,0xFF4E5146);
    }

    @Override protected void renderLabels(GuiGraphics g, int mx, int my) {
        g.drawString(font,title,10,7,GOLD,false);
        if (menu.commander() == null) {
            g.drawWordWrap(font,tr("empty_guide"),12,44,278,INK);
            g.drawWordWrap(font,tr("safety"),12,182,280,MUTED);
            return;
        }
        if (!menu.data.getBoolean("owner") && !menu.data.getBoolean("canSwitchCrew")) {
            var crew = tr("crew_of", menu.data.getString("captainName"));
            g.drawString(font, font.plainSubstrByWidth(crew.getString(), 132), 132, 7, MUTED, false);
        }
        var page = menu.page();
        if (page == BandMenu.Page.GUIDE) {
            g.drawWordWrap(font,tr("empty_guide"),11,49,280,INK);
            g.drawWordWrap(font,tr("work_guide"),11,112,280,INK);
        } else if (page == BandMenu.Page.TERRAIN) {
            g.drawString(font, tr("terrain"), 11, 49, GOLD, false);
            if (menu.data.contains("project"))
                g.drawString(font, tr("project_progress", term("terrain", menu.data.getString("project")),
                        menu.data.getInt("projectCursor"), menu.data.getInt("projectSize")), 167, 49, INK, false);
            var data = menu.data;
            if (data.contains("resource")) {
                var report = Component.empty().append(Component.translatable(data.getString("resource")))
                        .append("\n").append(data.getString("at"));
                if (data.contains("grade"))
                    report.append("\n").append(term("rarity", data.getString("grade")));
                if (data.contains("percent")) report.append("  " + data.getInt("percent") + "%");
                if (data.contains("gatherStatus"))
                    report.append("\n").append(Component.translatable("bandfolk.terrain." + data.getString("gatherStatus"),
                            tr("worker"), data.getString("at")));
                g.drawWordWrap(font, report, 167, 64, 126, MUTED);
            } else g.drawWordWrap(font, tr("terrain_guide"), 167, 64, 126, MUTED);
        } else if (page == BandMenu.Page.ORDERS) {
            g.drawString(font,tr("current_order",term("order",menu.data.getString("order"))),11,49,INK,false);
            g.drawString(font,tr("marks",menu.data.getInt("marks")),167,49,MUTED,false);
            g.drawWordWrap(font,tr("marks_state",tr(menu.data.getBoolean("box") ? "set" : "unset"),
                    tr(menu.data.getBoolean("farm") ? "set" : "unset")),167,109,126,MUTED);
        } else {
            g.drawCenteredString(font,(menu.data.getInt("offset")+1)+" / "+menu.data.getInt("pages"),83,141,MUTED);
            var row = menu.selected();
            if (row.isEmpty()) g.drawString(font,tr("empty_list"),12,52,MUTED,false);
            else if (page == BandMenu.Page.HANDS) {
                g.drawString(font,tr("loyalty", row.getInt("loyalty")),166,48,INK,false);
                g.drawString(font,term("order",row.getString("personal")),166,58,MUTED,false);
                if ("trader".equals(row.getString("profession"))) g.drawString(font,term("theme",row.getString("theme")),166,68,MUTED,false);
            } else if (page == BandMenu.Page.PEOPLE) {
                var role = tr(row.getString("role"));
                var online = tr(row.getBoolean("online") ? "online" : "offline");
                g.drawString(font, Component.empty().append(role).append(" · ").append(online), 166, 50, INK, false);
            } else g.drawString(font,tr(page.name().toLowerCase(Locale.ROOT)),166,49,GOLD,false);
        }
        g.drawString(font,tr("payroll",menu.data.getInt("wage"),menu.data.getInt("missed")),10,183,GOLD,false);
        g.drawWordWrap(font,tr("safety"),10,197,286,MUTED);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float dt) {
        renderBackground(g);
        super.render(g,mx,my,dt);
        renderTooltip(g,mx,my);
    }
}
