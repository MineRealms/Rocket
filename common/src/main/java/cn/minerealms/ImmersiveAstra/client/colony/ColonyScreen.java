package cn.minerealms.ImmersiveAstra.client.colony;

import cn.minerealms.ImmersiveAstra.client.gui.TerminalSkin;
import cn.minerealms.ImmersiveAstra.station.DirectoryBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

import static cn.minerealms.ImmersiveAstra.client.gui.TerminalSkin.*;

/** A view of the server's order book. Payments, receiver selection and progression stay on the server. */
public final class ColonyScreen extends Screen {
    private static final int CYAN = 0xff7cdae7, TRACK = 0xff32495c, INK = 0xff081520;
    private static final List<String> PHASES = List.of("exchange", "cryogenics", "habitat", "resilience",
            "autonomous", "expedition", "commission", "settled");
    private static final List<String> ACTIONS = List.of("charter", "drill", "second", "deploy",
            "subscribe", "release", "clear");

    private record Need(ItemStack icon, Component name, int paid, int total) {}
    private final List<Need> order = new ArrayList<>();
    private final List<Control> controls = new ArrayList<>();
    private CompoundTag data;
    private String phase, dialog = "";
    private boolean checks;
    private int left, top, w, h, pane, mx, my, waiting, feedback;
    private Component tooltip;

    public static void show(CompoundTag tag) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;
        if (!tag.getBoolean("Update")) client.setScreen(new ColonyScreen(tag));
        else if (client.screen instanceof ColonyScreen screen) {
            screen.read(tag);
            screen.buttons();
        }
    }

    private ColonyScreen(CompoundTag tag) {
        super(ui("title"));
        read(tag);
    }

    private static Component ui(String key, Object... args) {
        return Component.translatable("ia.colony.ui." + key, args);
    }

    private void read(CompoundTag tag) {
        data = tag;
        dialog = "";
        waiting = 0;
        feedback = tag.getString("Message").isBlank() ? 0 : 140;
        phase = tag.getString("Phase");
        if (!hasChecks()) checks = false;
        order.clear();
        var needs = tag.getList("Needs", Tag.TAG_COMPOUND);
        for (int i = 0; i < needs.size(); i++) {
            CompoundTag row = needs.getCompound(i);
            String id = row.getString("Item");
            var key = ResourceLocation.tryParse(id);
            var icon = key == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(key));
            order.add(new Need(icon, icon.isEmpty() ? Component.literal(id) : icon.getHoverName(),
                    row.getInt("Paid"), row.getInt("Total")));
        }
    }

    private boolean hasChecks() {
        return phase.equals("resilience") || phase.equals("expedition");
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override protected void init() {
        w = Math.min(width - 8, 440);
        h = Math.min(height - 8, 286);
        left = (width - w) / 2;
        top = (height - h) / 2;
        pane = w - 124;
        buttons();
    }

    @Override public void tick() {
        if (feedback > 0) feedback--;
        if (waiting > 0 && --waiting == 0) waiting = -1;
    }

    private void send(String action) {
        if (waiting != 0 || data.getCompound("Errors").contains(action)) return;
        dialog = "";
        waiting = 200;
        buttons();
        DirectoryBridge.colony(action, data.getLong("Session"));
    }

    private void prompt(String action) {
        dialog = action;
        buttons();
    }

    @Override public void onClose() {
        if (dialog.isEmpty()) super.onClose();
        else prompt("");
    }

    private void buttons() {
        setFocused(null);
        clearWidgets();
        controls.clear();
        add(w - 100, 9, 65, ui("status"), ui("hint.status"), false, waiting == 0, () -> send("status"));
        add(w - 29, 9, 20, Component.literal("x"), Component.translatable("gui.close"), false, true, this::onClose);
        var errors = data.getCompound("Errors");
        for (int i = 0; i < ACTIONS.size(); i++) {
            String key = ACTIONS.get(i);
            String reason = errors.getString(key);
            boolean enabled = reason.isEmpty() && waiting == 0;
            Component hint = reason.isEmpty() ? ui("hint." + key) : Component.translatable(reason);
            add(w - 108, 51 + 19 * i + (i >= 4 ? 4 : 0), 96, ui(key), hint,
                    enabled && i < 5, enabled, () -> prompt(key));
        }
        if (hasChecks()) {
            int split = (pane - 10) / 2;
            boolean drill = phase.equals("resilience");
            int made = Integer.bitCount(data.getInt("Made") & 7);
            if (drill && data.getLong("EU") >= data.getLong("RequiredEU")) made++;
            add(12, 76, split, totals(), instructions(), !checks, true, () -> page(false));
            add(14 + split, 76, split, ui("checks", made, drill ? 4 : 3),
                    ui(drill ? "hint.drill" : "hint.second"), checks, true, () -> page(true));
        }
        if (!dialog.isEmpty()) {
            // Background controls are drawn but excluded from keyboard and mouse dispatch.
            clearWidgets();
            add(w / 2 - 98, h / 2 + 41, 92, ui("confirm"), null, true, true, () -> send(dialog));
            add(w / 2 + 6, h / 2 + 41, 92, Component.translatable("gui.cancel"), null, false, true, () -> prompt(""));
        }
    }

    private void page(boolean showChecks) {
        checks = showChecks;
        buttons();
    }

    private void add(int x, int y, int width, Component label, Component hint, boolean primary, boolean enabled, Runnable action) {
        var control = new Control(x, y, width, label, hint, primary, action);
        control.active = enabled;
        controls.add(addWidget(control));
    }

    private final class Control extends Button {
        private final Component hint;
        private final boolean primary;

        Control(int x, int y, int width, Component label, Component hint, boolean primary, Runnable action) {
            super(left + x, top + y, width, 18, label, b -> action.run(), DEFAULT_NARRATION);
            this.hint = hint;
            this.primary = primary;
        }

        @Override public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            boolean hot = isHoveredOrFocused();
            TerminalSkin.button(g, getX(), getY(), width, height, active, hot, primary);
            String text = fit(getMessage(), width - 8);
            int color = !active ? 0xff8ca2b4 : primary ? AMBER : hot ? CYAN : TEXT;
            g.drawString(font, text, getX() + (width - font.width(text)) / 2, getY() + 5, color, false);
            if (hot && !active) g.fill(getX() + 3, getY() + 4, getX() + 4, getY() + 14, AMBER);
            if (hot && hint != null) ColonyScreen.this.tooltip = hint;
        }
    }

    private Component totals() {
        int paid = 0, total = 0;
        for (var need : order) {
            paid += need.paid;
            total += need.total;
        }
        return ui("order", paid, total);
    }

    private Component instructions() {
        if (phase.equals("resilience") && !data.getBoolean("Trial")) return ui("hint.drill");
        return ui(phase.equals("expedition") ? "expedition" : "cargo");
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        tooltip = null;
        mx = mouseX - left;
        my = mouseY - top;
        g.fill(0, 0, width, height, 0xa0030a11);
        g.pose().pushPose();
        g.pose().translate(left, top, 0);
        shell(g, 0, 0, w, h);
        header(g, 6, 6, w - 12, 24);
        label(g, Component.literal("IA  /  ").append(title), 16, 14, w - 120, TEXT);
        inset(g, w - 112, 34, 104, 157);
        label(g, ui("actions"), w - 104, 40, 88, CYAN);
        g.fill(w - 104, 128, w - 16, 129, TRACK);
        stage(g);
        inset(g, 8, 73, pane, h - 114);
        if (order.isEmpty()) guide(g);
        else if (checks) checklist(g);
        else manifest(g);
        footer(g);
        g.pose().popPose();

        int background = controls.size() - (dialog.isEmpty() ? 0 : 2);
        for (int i = 0; i < background; i++) controls.get(i).render(g, mouseX, mouseY, partial);
        if (!dialog.isEmpty()) {
            tooltip = null;
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            g.fill(0, 0, width, height, 0xb0040910);
            g.pose().translate(left, top, 0);
            confirm(g);
            g.pose().translate(-left, -top, 0);
            for (int i = background; i < controls.size(); i++) controls.get(i).render(g, mouseX, mouseY, partial);
            g.pose().popPose();
        }
        if (tooltip != null) g.renderTooltip(font, font.split(tooltip, Math.min(245, width - 24)), mouseX, mouseY);
    }

    private void stage(GuiGraphics g) {
        inset(g, 8, 34, pane, 37);
        int stage = PHASES.indexOf(phase) + 1;
        Component full = phase.isEmpty() ? ui("unstarted") : Component.translatable("ia.colony.phase." + phase);
        Component name = switch (phase) {
            case "commission", "autonomous", "settled" -> ui(phase);
            default -> full;
        };
        label(g, name, 14, 40, pane - 47, TEXT);
        label(g, Component.literal(stage + " / " + PHASES.size()), pane - 29, 40, 32, CYAN);
        for (int i = 0; i < PHASES.size(); i++) {
            int x = 14 + i * (pane - 10) / PHASES.size();
            int end = 12 + (i + 1) * (pane - 10) / PHASES.size();
            g.fill(x, 51, end, 54, i >= stage ? TRACK : i == stage - 1 && stage < 8 ? AMBER : CYAN);
        }
        if (over(12, 37, pane - 8, 19)) tooltip = full;
        Component home = ui("home", value("Home"));
        Component second = ui("base", value("Second"), value("Body"));
        Component landing = data.getString("Landing").isEmpty() ? ui("site_missing")
                : ui("site", value("Destination"), value("Landing"));
        boolean away = !data.getString("Body").isEmpty();
        Component line = phase.isEmpty() ? ui("orbit") : !away ? home : data.getString("Landing").isEmpty() ? second : landing;
        label(g, line, 14, 58, pane - 12, MUTED);
        if (away && over(12, 55, pane - 8, 14))
            tooltip = home.copy().append("\n").append(second).append("\n").append(landing);
    }

    private String value(String key) {
        String value = data.getString(key);
        return value.isEmpty() ? "—" : value;
    }

    private void manifest(GuiGraphics g) {
        if (!hasChecks()) {
            label(g, totals(), 15, 80, pane - 14, CYAN);
            if (over(12, 76, pane - 8, 18)) tooltip = instructions();
        }
        int pitch = rowSpacing(g, 96, order.size(), instructions());
        for (int i = 0; i < order.size(); i++) {
            var need = order.get(i);
            int y = 96 + i * pitch, center = y + pitch / 2;
            boolean complete = need.paid >= need.total;
            boolean hot = over(12, y, pane - 8, pitch - 1);
            g.fill(12, y, pane + 4, y + pitch - 1, hot ? 0xff244659 : 0xff152c3d);
            g.renderItem(need.icon, 15, center - 8);
            label(g, need.name, 36, center - 6, pane - 70, complete ? GREEN : TEXT);
            label(g, Component.literal(need.paid + "/" + need.total), pane - 28, center - 6, 30, complete ? GREEN : AMBER);
            meter(g, 36, center + 5, pane - 38, need.paid, need.total);
            if (hot && (mx < 35 || mx >= pane - 32 || font.width(need.name) > pane - 70))
                tooltip = ui("shortage", need.name, Math.max(0, need.total - need.paid));
        }
    }

    // Reserve room for guidance only when the complete note fits below the rows.
    private int rowSpacing(GuiGraphics g, int start, int rows, Component note) {
        int available = h - 43 - start;
        int copyHeight = font.split(note, pane - 16).size() * 10;
        if (available < 20 * rows + copyHeight + 12) return Math.min(32, available / rows);
        int pitch = Math.min(32, (available - copyHeight - 12) / rows);
        int y = start + pitch * rows + 4;
        g.fill(16, y, pane, y + 1, TRACK);
        wrap(g, note, 16, y + 5, pane - 16, copyHeight, MUTED);
        return pitch;
    }

    private void meter(GuiGraphics g, int x, int y, int width, long done, long goal) {
        g.fill(x, y, x + width, y + 2, TRACK);
        if (goal > 0 && done > 0)
            g.fill(x, y, x + (int) (width * Math.min(done, goal) / goal), y + 2, done >= goal ? GREEN : CYAN);
    }

    private void checklist(GuiGraphics g) {
        boolean drill = phase.equals("resilience");
        boolean trial = data.getBoolean("Trial");
        int right = pane - 12;
        label(g, ui(drill ? trial ? "running" : "ready" : "local"), 15, 99, right, CYAN);
        if (drill) {
            long eu = data.getLong("EU"), goal = data.getLong("RequiredEU");
            label(g, Component.literal(eu + " / " + goal + " EU"), 15, 111, right, TEXT);
            meter(g, 15, 122, right, eu, goal);
            if (over(13, 97, right, 29)) tooltip = trial ? ui("power", eu, goal) : ui("hint.drill");
        } else {
            label(g, ui("warning"), 15, 112, right, AMBER);
            if (over(13, 97, right, 29)) tooltip = instructions();
        }
        int pitch = rowSpacing(g, 128, 3, drill ? ui("hint.drill") : instructions());
        for (int i = 0; i < 3; i++) {
            int y = 128 + i * pitch, cy = y + pitch / 2;
            boolean passed = (data.getInt("Made") & (1 << i)) != 0;
            g.fill(12, y, pane + 4, y + pitch - 2, 0xff152c3d);
            g.fill(17, cy - 4, 24, cy + 3, passed ? GREEN : TRACK);
            if (!passed) g.fill(18, cy - 3, 23, cy + 2, INK);
            label(g, ui((drill ? "drill." : "local.") + i), 30, cy - 5, pane - 54, passed ? GREEN : TEXT);
            label(g, Component.literal(passed ? "1/1" : "0/1"), pane - 19, cy - 5, 21, passed ? GREEN : MUTED);
        }
    }

    private void guide(GuiGraphics g) {
        String guide = phase.isEmpty() ? "begin" : phase;
        var copy = ui(guide.equals("begin") ? "begin" : guide + ".guide");
        int rows = font.split(copy, pane - 18).size();
        int sky = Math.max(22, Math.min(73, h - 148 - rows * 10));
        panorama(g, 12, 77, pane - 8, sky);
        label(g, ui(guide + ".title"), 17, 82 + sky, pane - 18, CYAN);
        wrap(g, copy, 17, 96 + sky, pane - 18, h - 45 - (96 + sky), TEXT);
    }

    // A station above a stepped planetary limb, drawn at native GUI pixel size.
    private void panorama(GuiGraphics g, int x, int y, int width, int height) {
        g.fillGradient(x, y, x + width, y + height, 0xff071220, 0xff133047);
        for (int i = 0; i < width / 5; i++) {
            int seed = (i + 7) * (i + 89) * 673;
            int sx = x + (seed & 65535) % width, sy = y + (seed >> 8) % (height - 2);
            g.fill(sx, sy, sx + 1, sy + 1, i % 6 == 0 ? MUTED : TRACK);
        }
        for (int i = 0; i < width; i += 4) {
            int dx = i - width * 3 / 4;
            int by = y + height - height / 5 - 2 + dx * dx / (width * 4);
            if (by >= y + height) continue;
            int end = x + Math.min(width, i + 4);
            g.fill(x + i, by, end, y + height, 0xff236583);
            g.fill(x + i, by, end, by + 1, CYAN);
            if (by + 5 < y + height && i / 12 % 5 == 0) g.fill(x + i, by + 3, end, by + 5, 0xff478b9e);
        }
        int cx = x + width / 2, cy = y + (height - 4) / 2;
        g.fill(cx - 31, cy - 1, cx + 32, cy + 1, MUTED);
        for (int side = -1; side <= 1; side += 2) {
            int panel = cx + side * 22;
            g.fill(panel - 10, cy - 4, panel + 10, cy + 5, 0xff4999b2);
            for (int i = 0; i < 4; i++) {
                int cell = panel - 9 + i * 5;
                g.fill(cell, cy - 3, cell + 4, cy, 0xff214c70);
                g.fill(cell, cy + 1, cell + 4, cy + 4, 0xff214c70);
            }
        }
        g.fill(cx - 3, cy - 7, cx + 4, cy + 7, MUTED);
        g.fill(cx - 8, cy - 3, cx + 9, cy + 4, 0xff53738a);
        g.fill(cx - 7, cy - 3, cx + 8, cy - 1, TEXT);
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, INK);
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, AMBER);
    }

    private Component target() {
        if (data.getString("Target").isEmpty()) return ui("no_target");
        var aim = ui("aim", data.getString("Target")).copy();
        if (data.getBoolean("Registered")) aim.append("  /  ").append(ui("registered"));
        return aim;
    }

    private void footer(GuiGraphics g) {
        int crew = data.getInt("Crew"), stress = data.getInt("Stress"), reserve = data.getInt("Reserve");
        int y = h - 35, span = w - 26;
        int x2 = 13 + span * 26 / 100, x3 = 13 + span * 45 / 100, x4 = 13 + span * 70 / 100;
        label(g, ui("buses", data.getInt("Receivers")), 13, y, x2 - 16, TEXT);
        label(g, ui("crew", crew), x2, y, x3 - x2 - 3, TEXT);
        label(g, ui("stress", stress < 0 ? "—" : stress), x3, y, x4 - x3 - 3, MUTED);
        label(g, ui("reserve", reserve < 0 ? "—" : ui("seconds", reserve)), x4, y, w - x4 - 10, MUTED);
        if (over(x2, y - 2, x3 - x2, 12)) tooltip = ui("range", crew, 4 * crew);
        if (over(x3, y - 2, w - x3 - 8, 12)) tooltip = Component.translatable("ia.colony.local",
                stress < 0 ? "—" : stress, reserve < 0 ? "—" : reserve);
        boolean tall = h >= 264;
        if (tall) {
            inset(g, w - 112, 194, 104, h - 235);
            wrap(g, target(), w - 105, 200, 90, h - 244, data.getBoolean("Registered") ? GREEN : CYAN);
        }
        inset(g, 8, h - 24, w - 16, 18);
        Component line = tall ? ui("tip") : target();
        int color = data.getBoolean("Registered") && !tall ? GREEN : MUTED;
        if (waiting != 0) {
            line = ui(waiting > 0 ? "waiting" : "timeout");
            color = AMBER;
        } else if (feedback > 0) {
            line = Component.translatable(data.getString("Message"));
            color = data.getBoolean("Failed") ? RED : GREEN;
        }
        label(g, line, 14, h - 19, w - 28, color);
        if (over(8, h - 24, w - 16, 18)) tooltip = line;
    }

    private void confirm(GuiGraphics g) {
        int cx = w / 2, cy = h / 2;
        shell(g, cx - 130, cy - 67, 260, 134);
        header(g, cx - 124, cy - 61, 248, 21);
        label(g, ui(dialog), cx - 116, cy - 54, 232, AMBER);
        Component scope = dialog.equals("clear") ? ui("buses", data.getInt("Receivers")) : target();
        label(g, scope, cx - 116, cy - 34, 232, CYAN);
        wrap(g, ui("hint." + dialog), cx - 116, cy - 19, 232, 58, TEXT);
    }

    private boolean over(int x, int y, int width, int height) {
        return mx >= x && mx < x + width && my >= y && my < y + height;
    }

    private String fit(Component message, int width) {
        String s = message.getString();
        return font.width(s) <= width ? s : font.plainSubstrByWidth(s, width - font.width("…")) + "…";
    }

    private void label(GuiGraphics g, Component message, int x, int y, int width, int color) {
        g.drawString(font, fit(message, width), x, y, color, false);
        if (font.width(message) > width && over(x, y - 1, width, 11)) tooltip = message;
    }

    private void wrap(GuiGraphics g, Component message, int x, int y, int width, int height, int color) {
        var lines = font.split(message, width);
        int limit = Math.min(lines.size(), height / 10);
        for (int i = 0; i < limit; i++) g.drawString(font, lines.get(i), x, y + i * 10, color, false);
        if (limit < lines.size() && over(x, y, width, height)) tooltip = message;
    }
}
