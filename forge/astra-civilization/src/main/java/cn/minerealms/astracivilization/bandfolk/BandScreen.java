package cn.minerealms.astracivilization.bandfolk;

import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = Bandfolk.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BandScreen extends AbstractContainerScreen<BandMenu> {
    private static final int INK = 0xFFF0E1BF;
    private static final int MUTED = 0xFFB5AD99;
    private static final int GOLD = 0xFFE6BA73;
    private static final int CYAN = 0xFF9BDFFF;
    private static final int MINT = 0xFFB5F0C4;
    private static final int INSPECT = -2;
    private static final String[] VOLTAGES = {"LV", "MV", "HV"};
    private enum PlanGroup { PRESETS, LARGE, SAVED }
    private int tier;
    private PlanGroup group = PlanGroup.PRESETS;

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
        String draft = menu.data.getString("draft");
        if (!draft.isEmpty()) {
            // Preset names include the voltage prefix. Custom names cannot contain spaces.
            int prefix = draft.indexOf(' ') + 1;
            if (prefix == 0) group = PlanGroup.SAVED;
            else {
                if (LinePlan.PRESETS.indexOf(draft.substring(prefix)) >= LinePlan.FIRST_LARGE_PLAN) group = PlanGroup.LARGE;
                for (int i = 0; i < VOLTAGES.length; i++)
                    if (draft.startsWith(VOLTAGES[i] + " ")) tier = i;
            }
        }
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
        if (empty) {
            inspectButton(166, 138, 128);
            return;
        }
        var page = menu.page();
        boolean owner = menu.data.getBoolean("owner");
        if (menu.data.getBoolean("canSwitchCrew"))
            button(132, 3, 132, 15, tr("switch_crew", menu.data.getString("captainName")), BandMenu.SWITCH_CREW_BUTTON, false);
        for (int i = 0; i < 3; i++) {
            var tab = BandMenu.Page.values()[i];
            button(10 + i * 96, 25, 94, 16, tr(tab.name().toLowerCase(Locale.ROOT)), i,
                    page == tab || i == 2 && (page == BandMenu.Page.TERRAIN || page == BandMenu.Page.BLUEPRINTS)
                            || i == 0 && page.ordinal() >= BandMenu.Page.PROFESSION.ordinal() && page.ordinal() <= BandMenu.Page.DISMISS.ordinal());
        }
        if (page == BandMenu.Page.GUIDE) return;
        if (page == BandMenu.Page.BLUEPRINTS) {
            planButtons();
            return;
        }
        if (page == BandMenu.Page.HANDS || page == BandMenu.Page.ORDERS) {
            boolean gt = menu.data.getBoolean("gt");
            boolean inspect = page == BandMenu.Page.HANDS;
            int span = gt && inspect ? 102 : 146;
            button(10, 159, gt || inspect ? span - 6 : 286, 20, tr("terrain"), BandMenu.TERRAIN_BUTTON, false);
            if (gt) button(10 + span, 159, inspect ? 106 : 140, 20, tr("blueprints"), BandMenu.BLUEPRINTS, false);
            if (inspect) inspectButton(gt ? 224 : 156, 159, gt ? 72 : 140);
        }
        if (page == BandMenu.Page.TERRAIN) {
            var kinds = HandTerrain.Kind.values();
            for (int i = 0; i < kinds.length; i++)
                button(11, 60 + 14 * i, 140, 13, term("terrain", kinds[i].name()), 20 + i, false);
            button(11, 159, 140, 17, tr("cancel_terrain"), BandMenu.CANCEL_TERRAIN_BUTTON, false);
            return;
        }
        if (page != BandMenu.Page.ORDERS) {
            for (int i = 0; i < menu.rows().size(); i++) {
                var row = menu.rows().getCompound(i);
                var label = Component.literal(row.getString("name")).append("  ").append(page == BandMenu.Page.PEOPLE ?
                        tr(row.getString("role")) : term("profession", row.getString("profession")));
                button(10, 60 + 19*i, 140, 17, label, i + 5, row.equals(menu.selected()));
            }
            int offset = menu.data.getInt("offset");
            if (offset > 0) button(10, 138, 26, 16, Component.literal("‹"), 3, false);
            if (offset + 1 < menu.data.getInt("pages")) button(124, 138, 26, 16, Component.literal("›"), 4, false);
        }
        var selected = menu.selected();
        if (page == BandMenu.Page.ORDERS) {
            enumButtons("order", BandData.Order.values(), 11, 65);
            if (owner) {
                button(167, 65, 126, 17, tr("clear_box"), 30, false);
                button(167, 85, 126, 17, tr("clear_farm"), 31, false);
            }
            boolean followCombat = menu.data.getBoolean("followCombat");
            button(167, 137, 126, 17, tr(followCombat ? "follow_combat_on" : "follow_combat_off"),
                    BandMenu.FOLLOW_COMBAT_BUTTON, followCombat);
        } else if (!selected.isEmpty()) {
            switch (page) {
                case HANDS -> {
                    for (var order : BandData.Order.values()) {
                        int i = order.ordinal();
                        button(156 + i % 2 * 72, 60 + i / 2 * 22, 68, 20, term("order", order.name()),
                                BandMenu.QUICK_ORDER + i, order.name().equalsIgnoreCase(selected.getString("personal")));
                    }
                    boolean trader = selected.getString("profession").equals("trader");
                    button(156, 106, trader ? 68 : 140, 15, tr("profession"), 10, false);
                    if (trader) button(228, 106, 68, 15, tr("theme"), 11, false);
                    button(156, 123, 68, 15, tr("more_orders"), 12, false);
                    button(228, 123, 68, 15, tr("dismiss"), 13, false);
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
                    var personal = selected.getString("personal");
                    button(166, 65, 130, 16, term("order", "band"), 20, "band".equals(personal));
                    for (int i = 0; i < BandData.Order.values().length; i++)
                        button(166, 83 + i * 17, 130, 16, term("order", BandData.Order.values()[i].name()), 21 + i,
                                BandData.Order.values()[i].name().equalsIgnoreCase(personal));
                }
                case DISMISS -> button(166, 88, 130, 18, tr("confirm_dismiss"), 20, false);
                default -> {}
            }
            if (page.ordinal() >= BandMenu.Page.PROFESSION.ordinal()) button(166, 159, 130, 15, tr("back"), 14, false);
        }
    }

    private void inspectButton(int x, int y, int width) {
        var selected = menu.selected();
        var id = selected.hasUUID("id") ? selected.getUUID("id") : null;
        var inspect = button(x, y, width, 20, tr("inspect"), () -> DecisionScreen.open(this, id), false, INSPECT);
        inspect.setTooltip(Tooltip.create(DecisionScreen.shortcut()));
    }

    private void planButtons() {
        var plans = menu.data.getList("plans", Tag.TAG_STRING);
        String draft = menu.data.getString("draft");
        int presets = LinePlan.PRESETS.size();
        for (var tab : PlanGroup.values()) {
            button(10 + tab.ordinal() * 48, 47, 44, 16, tr(tab.name().toLowerCase(Locale.ROOT)), () -> {
                group = tab;
                rebuildWidgets();
            }, group == tab);
        }
        if (group == PlanGroup.SAVED) {
            for (int i = presets; i < plans.size(); i++)
                button(10, 66 + (i - presets) * 14, 140, 13, Component.literal(plans.getString(i)),
                        BandMenu.PLAN_BASE + i, draft.equals(plans.getString(i)));
        } else {
            for (int i = 0; i < VOLTAGES.length; i++) {
                int voltage = i;
                button(10 + i * 48, 66, 44, 16, Component.literal(VOLTAGES[i]), () -> {
                    tier = voltage;
                    rebuildWidgets();
                }, tier == i);
            }
            int first = group == PlanGroup.LARGE ? LinePlan.FIRST_LARGE_PLAN : 0;
            int end = Math.min(plans.size(), group == PlanGroup.LARGE ? presets : LinePlan.FIRST_LARGE_PLAN);
            for (int i = first; i < end; i++) {
                var label = tr("plan." + i);
                var plan = button(10, 85 + (i - first) * 19, 140, 17, label,
                        BandMenu.PLAN_BASE + i + tier * BandMenu.PLAN_COUNT, draft.equals(VOLTAGES[tier] + " " + plans.getString(i)));
                if (group == PlanGroup.LARGE)
                    plan.setTooltip(Tooltip.create(Component.empty()
                            .append(label.copy().withStyle(ChatFormatting.AQUA))
                            .append("\n").append(tr("plan." + i + ".description"))
                            .append("\n").append(tr("large_prep").copy().withStyle(ChatFormatting.GOLD))));
            }
        }
        button(156, 47, 140, 17, tr("bind_box"), BandMenu.BIND_BOX, false);
        String active = menu.data.getString("activeLine");
        if (!draft.isEmpty()) {
            button(156, 111, 68, 17, tr("rotate"), BandMenu.ROTATE, false);
            button(228, 111, 68, 17, tr("materials"), BandMenu.MATERIALS, false);
            button(156, 131, 68, 19, tr("start"), BandMenu.START_LINE, false);
            button(228, 131, 68, 19, tr("hide"), BandMenu.HIDE_PLAN, false);
        } else if (!active.isEmpty()) {
            button(156, 131, 140, 19, tr("materials"), BandMenu.MATERIALS, false);
        }
        button(156, 158, 140, 19, draft.isEmpty() || active.isEmpty() ? tr("progress") : tr("line_progress", active),
                BandMenu.PROGRESS, false);
    }

    private void enumButtons(String type, Enum<?>[] values, int x, int y) {
        boolean compact = values.length > 4;
        for (int i = 0; i < values.length; i++) {
            Component label = term(type, values[i].name());
            if (menu.page() == BandMenu.Page.THEME) label = tr("price", label, 1);
            button(x, y + i * (compact ? 15 : 19), 130, compact ? 14 : 17, label, 20 + i, false);
        }
    }

    private AbstractButton button(int x, int y, int w, int h, Component name, int id, boolean selected) {
        return button(x, y, w, h, name, () -> {
            if (minecraft != null && minecraft.gameMode != null)
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }, selected, id);
    }

    private void button(int x, int y, int w, int h, Component name, Runnable action, boolean selected) {
        button(x, y, w, h, name, action, selected, -1);
    }

    private AbstractButton button(int x, int y, int w, int h, Component name, Runnable action, boolean selected, int id) {
        var icon = switch (id) {
            case INSPECT -> new ItemStack(Items.SPYGLASS);
            case BandMenu.TERRAIN_BUTTON -> new ItemStack(Items.IRON_SHOVEL);
            case BandMenu.BLUEPRINTS -> new ItemStack(Items.FILLED_MAP);
            default -> ItemStack.EMPTY;
        };
        boolean order = id == INSPECT || id >= BandMenu.QUICK_ORDER && id < BandMenu.BLUEPRINTS || id == BandMenu.START_LINE;
        boolean plan = id == BandMenu.BLUEPRINTS || id >= BandMenu.PLAN_BASE;
        boolean row = id >= 5 && id < 5 + BandMenu.ROWS;
        int accent = plan ? CYAN : order ? MINT : GOLD;
        int background = plan ? 0xFF284556 : order ? 0xFF324B3C : !icon.isEmpty() ? 0xFF58472F : 0xFF373A33;
        int maxWidth = w - (icon.isEmpty() ? 10 : 30);
        String label = fit(name, maxWidth);
        var widget = addRenderableWidget(new AbstractButton(leftPos + x, topPos + y, w, h, name) {
            @Override public void onPress() { action.run(); }
            @Override protected void renderWidget(GuiGraphics g, int mx, int my, float dt) {
                int x = getX(), y = getY();
                boolean focus = isHoveredOrFocused();
                int selectedColor = order ? 0xFF42654C : plan ? 0xFF365F76 : 0xFF564A34;
                g.fill(x, y, x + width, y + height, selected ? selectedColor : background);
                if (focus) g.fill(x, y, x + width, y + height, 0x20FFFFFF);
                g.fill(x, y, x + 2, y + height, selected || focus || !icon.isEmpty() ? accent : 0xFF67685A);
                int left = row ? x + 6 : x + (width - font.width(label) - (icon.isEmpty() ? 0 : 20)) / 2;
                if (!icon.isEmpty()) {
                    g.renderItem(icon, left, y + (height - 16) / 2);
                    left += 20;
                }
                g.drawString(font, label, left, y + (height - 8) / 2, selected || plan || order ? accent : INK, false);
            }
            @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
        });
        if (font.width(name) > maxWidth) widget.setTooltip(Tooltip.create(name));
        return widget;
    }

    private String fit(Component text, int width) {
        if (font.width(text) <= width) return text.getString();
        return font.plainSubstrByWidth(text.getString(), width - font.width("…")) + "…";
    }

    @Override protected void renderBg(GuiGraphics g, float dt, int mx, int my) {
        int x = leftPos, y = topPos;
        g.fill(x,y,x+imageWidth,y+imageHeight,0xFF9C825A);
        g.fill(x+1,y+1,x+imageWidth-1,y+imageHeight-1,0xFF252923);
        g.fill(x+1,y+1,x+imageWidth-1,y+21,0xFF3E4036);
        g.fill(x+9,y+183,x+297,y+184,0xFF655D48);
        if (menu.commander() != null && menu.page() != BandMenu.Page.GUIDE) {
            int bottom = menu.page() == BandMenu.Page.BLUEPRINTS ? 178 : 154;
            g.fill(x+152,y+47,x+153,y+bottom,0xFF4E5146);
        }
    }

    private void renderPlans(GuiGraphics g) {
        var data = menu.data;
        if (group == PlanGroup.SAVED && data.getList("plans", Tag.TAG_STRING).size() == LinePlan.PRESETS.size())
            g.drawWordWrap(font, tr("no_saved_plans"), 10, 73, 140, MUTED);
        if (group == PlanGroup.LARGE)
            g.drawString(font, tr("plan_details"), 10, 166, MUTED, false);
        var box = data.getString("lineBox");
        g.drawString(font, fit(box.isEmpty() ? tr("no_box") : Component.literal(box), 140), 156, 69, box.isEmpty() ? GOLD : MINT, false);
        var draft = data.getString("draft");
        var active = data.getString("activeLine");
        if (!draft.isEmpty()) {
            int prefix = draft.indexOf(' ') + 1;
            int preset = prefix > 0 ? LinePlan.PRESETS.indexOf(draft.substring(prefix)) : -1;
            Component name = preset < 0 ? Component.literal(draft)
                    : Component.literal(draft.substring(0, prefix)).append(tr("plan." + preset));
            var preview = tr("preview_name", name);
            g.drawString(font, fit(font.width(preview) > 140 ? name : preview, 140), 156, 85, CYAN, false);
            g.drawString(font, fit(Component.literal(data.getString("site")), 140), 156, 97, MUTED, false);
        } else if (!active.isEmpty()) {
            g.drawString(font, tr("building"), 156, 86, GOLD, false);
            g.drawWordWrap(font, Component.literal(active), 156, 99, 140, INK);
        } else {
            g.drawWordWrap(font, tr("plan_guide"), 156, 87, 140, INK);
        }
        g.drawWordWrap(font, tr(draft.isEmpty() ? "plan_hint" : "preview_hint"), 10, 190, 286, MUTED);
    }

    @Override protected void renderLabels(GuiGraphics g, int mx, int my) {
        g.drawString(font,title,10,7,GOLD,false);
        if (menu.commander() == null) {
            g.drawWordWrap(font,tr("empty_guide"),12,44,278,INK);
            g.drawWordWrap(font,tr("safety"),12,190,280,MUTED);
            return;
        }
        if (!menu.data.getBoolean("owner") && !menu.data.getBoolean("canSwitchCrew")) {
            var crew = tr("crew_of", menu.data.getString("captainName"));
            g.drawString(font, font.plainSubstrByWidth(crew.getString(), 132), 132, 7, MUTED, false);
        }
        var page = menu.page();
        if (page == BandMenu.Page.BLUEPRINTS) {
            renderPlans(g);
            return;
        } else if (page == BandMenu.Page.GUIDE) {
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
            g.drawString(font, tr(page == BandMenu.Page.PEOPLE ? "people" : "choose_hand"), 10, 48, GOLD, false);
            g.drawCenteredString(font,(menu.data.getInt("offset")+1)+" / "+menu.data.getInt("pages"),80,142,MUTED);
            var row = menu.selected();
            if (row.isEmpty()) g.drawString(font,tr("empty_list"),12,66,MUTED,false);
            else if (page == BandMenu.Page.HANDS) {
                String personal = row.getString("personal");
                boolean shared = personal.equals("band");
                var order = term("order", shared ? menu.data.getString("order") : personal);
                g.drawString(font, tr(shared ? "crew_order" : "own_order", order), 156, 48, MINT, false);
                g.drawString(font, tr("loyalty", row.getInt("loyalty")), 156, 143, MUTED, false);
                if ("trader".equals(row.getString("profession"))) {
                    var theme = term("theme", row.getString("theme"));
                    g.drawString(font, theme, 296 - font.width(theme), 143, GOLD, false);
                }
            } else if (page == BandMenu.Page.PEOPLE) {
                var role = tr(row.getString("role"));
                var online = tr(row.getBoolean("online") ? "online" : "offline");
                g.drawString(font, Component.empty().append(role).append(" · ").append(online), 166, 50, INK, false);
            } else g.drawString(font,tr(page.name().toLowerCase(Locale.ROOT)),166,49,GOLD,false);
        }
        g.drawString(font,tr("payroll",menu.data.getInt("wage"),menu.data.getInt("missed")),10,188,GOLD,false);
        g.drawWordWrap(font,tr(page == BandMenu.Page.HANDS ? "hands_hint" : "safety"),10,200,286,MUTED);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float dt) {
        renderBackground(g);
        super.render(g,mx,my,dt);
        renderTooltip(g,mx,my);
    }
}
