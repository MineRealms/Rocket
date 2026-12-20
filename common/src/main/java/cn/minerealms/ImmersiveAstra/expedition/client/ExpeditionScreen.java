package cn.minerealms.ImmersiveAstra.expedition.client;

import cn.minerealms.ImmersiveAstra.client.gui.TerminalSkin;
import cn.minerealms.ImmersiveAstra.expedition.ExpeditionMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import static cn.minerealms.ImmersiveAstra.client.gui.TerminalSkin.*;

public final class ExpeditionScreen extends AbstractContainerScreen<ExpeditionMenu> {
    private final List<Integer> filtered = new ArrayList<>();
    private final List<RouteRow> rows = new ArrayList<>();
    private final List<ActionButton> utilities = new ArrayList<>();
    private EditBox search;
    private ActionButton launch;
    private int selected, scroll, listWidth, detailX;

    public ExpeditionScreen(ExpeditionMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    private static Component text(String key, Object... args) { return Component.translatable("ia.chart." + key, args); }
    private static Component destination(int index) { return Component.translatable("ia.expedition." + ExpeditionMenu.ROUTES.get(index).code()); }

    @Override protected void init() {
        imageWidth = Math.min(452, width - 8);
        imageHeight = Math.min(302, height - 8);
        super.init();
        listWidth = imageWidth < 380 ? 112 : 162;
        detailX = leftPos + listWidth + 20;
        rows.clear();
        utilities.clear();
        search = addRenderableWidget(new EditBox(font, leftPos + 15, topPos + 41, listWidth - 12, 14, text("search")));
        search.setBordered(false);
        search.setMaxLength(64);
        search.setHint(text("search"));
        search.setResponder(this::filter);
        int count = Math.max(1, (imageHeight - 108) / 23);
        for (int row = 0; row < count; row++) rows.add(addRenderableWidget(new RouteRow(leftPos + 12, topPos + 62 + row * 23, listWidth - 6)));
        launch = addRenderableWidget(new ActionButton(detailX + 7, topPos + imageHeight - 61,
                imageWidth - listWidth - 39, 22, text("launch"), () -> send(selected), true));
        int[] actions = {ExpeditionMenu.DEPART, ExpeditionMenu.HELM, ExpeditionMenu.SCAN, ExpeditionMenu.RETURN};
        String[] labels = {"depart", "helm", "scan", "return"};
        int buttonWidth = (imageWidth - 33) / 4;
        for (int i = 0; i < actions.length; i++) {
            int action = actions[i];
            var button = addRenderableWidget(new ActionButton(leftPos + 12 + i * (buttonWidth + 3), topPos + imageHeight - 29,
                    buttonWidth, 18, text(labels[i]), () -> send(action), false));
            button.action = action;
            utilities.add(button);
        }
        var close = addRenderableWidget(new ActionButton(leftPos + imageWidth - 29, topPos + 11, 17, 17,
                Component.literal("x"), this::onClose, false));
        close.setTooltip(Tooltip.create(Component.translatable("gui.close")));
        filter("");
        updateActions();
    }

    private void send(int action) {
        if (minecraft != null && minecraft.gameMode != null && menu.canAction(action))
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action);
    }

    private void filter(String query) {
        String term = query.strip().toLowerCase(Locale.ROOT);
        filtered.clear();
        for (int i = 0; i < ExpeditionMenu.ROUTES.size(); i++) {
            var route = ExpeditionMenu.ROUTES.get(i);
            if ((destination(i).getString() + " " + route.code() + " " + route.tier()).toLowerCase(Locale.ROOT).contains(term)) filtered.add(i);
        }
        scroll = 0;
        updateRows();
    }

    private void updateRows() {
        scroll = Math.max(0, Math.min(scroll, Math.max(0, filtered.size() - rows.size())));
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            row.route = i + scroll < filtered.size() ? filtered.get(i + scroll) : -1;
            row.visible = row.route >= 0;
            if (row.visible) row.setMessage(destination(row.route));
        }
    }

    private void updateActions() {
        launch.active = menu.canAction(selected);
        launch.setTooltip(Tooltip.create(reason(menu.routeStatus(selected))));
        for (var button : utilities) {
            button.active = menu.canAction(button.action);
            var hint = text((button.active ? "action." : "disabled.") + button.action).copy();
            if (button.action == ExpeditionMenu.DEPART) hint.append("\n").append(menu.preview());
            button.setTooltip(Tooltip.create(hint));
        }
    }

    @Override protected void containerTick() { super.containerTick(); updateActions(); }

    private static Component reason(int status) {
        if ((status & ExpeditionMenu.UNAVAILABLE) != 0) return text("unavailable");
        if ((status & ExpeditionMenu.BUSY) != 0) return text("busy");
        if ((status & ExpeditionMenu.NO_STATION) != 0) return text("station");
        if ((status & ExpeditionMenu.THERMAL) != 0) return text("thermal");
        if ((status & ExpeditionMenu.EQUIPMENT) != 0) return text("equipment");
        return text("ready");
    }

    @Override protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        shell(g, leftPos, topPos, imageWidth, imageHeight);
        header(g, leftPos + 6, topPos + 6, imageWidth - 12, 27);
        inset(g, leftPos + 11, topPos + 37, listWidth - 3, 22);
        inset(g, detailX, topPos + 37, imageWidth - listWidth - 32, imageHeight - 72);
        g.drawString(font, title, leftPos + 15, topPos + 15, TEXT, false);
        if (filtered.isEmpty()) g.drawString(font, text("empty"), leftPos + 17, topPos + 69, MUTED, false);
        if (filtered.size() > rows.size()) {
            int track = rows.size() * 23 - 3;
            int thumb = Math.max(12, track * rows.size() / filtered.size());
            int x = leftPos + listWidth + 7, y = topPos + 62;
            g.fill(x, y, x + 2, y + track, 0xFF26383D);
            int offset = (track - thumb) * scroll / Math.max(1, filtered.size() - rows.size());
            g.fill(x, y + offset, x + 2, y + offset + thumb, MUTED);
        }
        renderDetails(g, mx, my);
    }

    private void renderDetails(GuiGraphics g, int mx, int my) {
        var route = ExpeditionMenu.ROUTES.get(selected);
        int x = detailX + 8, y = topPos + 45, w = imageWidth - listWidth - 49;
        boolean compact = imageHeight < 260;
        g.drawString(font, font.substrByWidth(destination(selected), w).getString(), x, y, TEXT, false);
        g.drawString(font, font.plainSubstrByWidth(route.dimension().toString(), w), x, y + 15, MUTED, false);
        g.fill(x, y + 29, x + w, y + 30, 0xFF3F555A);
        g.drawString(font, text("profile", route.tier(), route.durationSeconds()), x, y + 37, AMBER, false);
        int driveY = y + (compact ? 49 : 52), fuelY = y + (compact ? 67 : 72);
        material(g, route.motor() + "_drive", 1, x, driveY, w, "drive");
        material(g, route.motor() + "_cell", route.cells(), x, fuelY, w, "fuel");
        Component protection = text("protection." + route.thermal());
        g.drawString(font, font.substrByWidth(protection, w).getString(), x, y + (compact ? 87 : 95), MUTED, false);
        int status = menu.routeStatus(selected);
        Component message = reason(status);
        int statusTop = y + (compact ? 103 : 113), statusBottom = topPos + imageHeight - 67;
        g.enableScissor(x, statusTop, x + w, Math.max(statusTop, statusBottom));
        g.drawWordWrap(font, message, x, statusTop, w, status == 0 ? GREEN : AMBER);
        g.disableScissor();
        if (mx >= x && mx < x + w && my >= statusTop && my < statusBottom)
            g.renderTooltip(font, message, mx, my);
        if (mx >= x && mx < x + w && my >= driveY && my < driveY + 17)
            g.renderTooltip(font, item(route.motor() + "_drive").getHoverName(), mx, my);
        if (mx >= x && mx < x + w && my >= fuelY && my < fuelY + 17)
            g.renderTooltip(font, text("round_trip", item(route.motor() + "_cell").getHoverName(), route.cells()), mx, my);
    }

    private void material(GuiGraphics g, String id, int count, int x, int y, int w, String kind) {
        var stack = item(id);
        g.renderItem(stack, x, y);
        Component label = text(kind, stack.getHoverName(), count);
        g.drawString(font, font.substrByWidth(label, w - 21).getString(), x + 21, y + 4, TEXT, false);
    }

    private static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("immersiveastra", id)));
    }

    @Override protected void renderLabels(GuiGraphics g, int mx, int my) {}

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, 0x8A03080B);
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
    }

    public boolean mouseScrolled(double mx, double my, double amount) {
        if (mx >= leftPos + 10 && mx <= leftPos + listWidth + 10 && my >= topPos + 59 && my < topPos + imageHeight - 35) {
            scroll -= (int) Math.signum(amount);
            updateRows();
            return true;
        }
        return false;
    }

    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) { return mouseScrolled(mx, my, vertical); }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (!search.isFocused() && (key == 264 || key == 265) && !filtered.isEmpty()) {
            int index = Math.max(0, filtered.indexOf(selected));
            index = Math.max(0, Math.min(filtered.size() - 1, index + (key == 264 ? 1 : -1)));
            selected = filtered.get(index);
            if (index < scroll) scroll = index;
            if (index >= scroll + rows.size()) scroll = index - rows.size() + 1;
            updateRows(); updateActions();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    private final class RouteRow extends Button {
        private int route = -1;
        RouteRow(int x, int y, int w) {
            super(x, y, w, 21, Component.empty(), button -> {
                selected = ((RouteRow) button).route;
                updateActions();
            }, DEFAULT_NARRATION);
        }
        @Override public void renderWidget(GuiGraphics g, int mx, int my, float partial) {
            if (route < 0) return;
            boolean chosen = selected == route;
            if (chosen || isHoveredOrFocused()) TerminalSkin.button(g, getX(), getY(), width, height, true, isHoveredOrFocused(), chosen);
            int color = menu.routeStatus(route) == 0 ? GREEN : MUTED;
            g.fill(getX() + 6, getY() + 8, getX() + 9, getY() + 11, color);
            String tier = ExpeditionMenu.ROUTES.get(route).tier();
            int tierWidth = font.width(tier);
            g.drawString(font, font.substrByWidth(getMessage(), width - tierWidth - 26).getString(), getX() + 14, getY() + 6, chosen ? TEXT : MUTED, false);
            g.drawString(font, tier, getX() + width - tierWidth - 6, getY() + 6, AMBER, false);
        }
    }

    private final class ActionButton extends Button {
        private final boolean primary;
        private int action;
        ActionButton(int x, int y, int w, int h, Component label, Runnable run, boolean primary) {
            super(x, y, w, h, label, button -> run.run(), DEFAULT_NARRATION);
            this.primary = primary;
        }
        @Override public void renderWidget(GuiGraphics g, int mx, int my, float partial) {
            TerminalSkin.button(g, getX(), getY(), width, height, active, isHoveredOrFocused(), primary);
            g.drawCenteredString(font, font.substrByWidth(getMessage(), width - 8).getString(), getX() + width / 2, getY() + (height - 8) / 2, active ? TEXT : MUTED);
        }
    }
}
