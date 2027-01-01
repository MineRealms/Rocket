package cn.minerealms.astracivilization.bandfolk;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.EntityHitResult;
import org.lwjgl.glfw.GLFW;

/** Read-only ledger view. The open screen is the sole owner of a report. */
public final class DecisionScreen extends Screen {
    private static final int INK = 0xFFF4ECD9, MUTED = 0xFFC0BFAD, GOLD = 0xFFF4C77B, MINT = 0xFF9AE3BC;
    private static final int HEADER = 76, FOOTER = 30;
    private static int sequence;

    private enum Section {
        OBSERVATIONS("Observations", 0xFF95D7F6),
        PLANS("Plans", GOLD),
        REASONS("Reasons", 0xFFD3B8F6),
        RESULTS("Results", MINT),
        HISTORY("History", 0xFF95D7F6),
        SKILLS("Skills", GOLD),
        RELATIONS("Relations", 0xFFD3B8F6),
        TEACHING("Teaching", MINT);

        final String key;
        final int color;
        Section(String key, int color) { this.key = key; this.color = color; }
    }
    private record Line(FormattedCharSequence text, boolean first) {}

    private final BandScreen ledger;
    private final UUID target;
    private final int session = ++sequence;
    private final List<AbstractButton> controls = new ArrayList<>();
    private final List<Card> cards = new ArrayList<>();
    private int page;
    private DecisionPath route;
    private boolean rotating;
    private int left, top, w, h, age;
    private CompoundTag data;
    private Section expanded;
    private Component tooltip;

    private DecisionScreen(BandScreen ledger, UUID target) {
        super(text("title"));
        this.ledger = ledger;
        this.target = target;
    }

    static Component text(String key, Object... args) {
        return Component.translatable("bandfolk.inspect." + key, args);
    }

    static Component shortcut() {
        return text("shortcut", BandControls.INSPECT.getTranslatedKeyMessage());
    }

    public static void open(BandScreen ledger, UUID selected) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) return;
        if (selected == null && mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof Mob mob)
            selected = mob.getUUID();
        if (!BandLedger.held(mc.player) || ledger == null && selected == null) {
            mc.player.displayClientMessage(shortcut(), true);
            return;
        }
        var screen = new DecisionScreen(ledger, selected);
        mc.setScreen(screen);
        if (selected != null) BandNetwork.observe(selected, screen.session, false);
    }

    static void receive(int session, CompoundTag report) {
        if (Minecraft.getInstance().screen instanceof DecisionScreen view && view.session == session) {
            view.age = 0;
            view.update(report == null ? new CompoundTag() : report);
        }
    }

    private boolean live() { return data != null && !data.isEmpty(); }
    private int pages() { return live() && data.getBoolean("CanRoute") ? 3 : 2; }

    private void update(CompoundTag report) {
        boolean visible = live();
        int count = pages();
        data = report;
        if (visible != live() || count != pages()) {
            changePage(0);
        } else if (route != null) route.update(data);
        else if (live()) cards.forEach(Card::refresh);
    }

    @Override public void tick() {
        var player = minecraft.player;
        if (player == null || !player.isAlive() || !BandLedger.held(player)
                || ledger != null && player.containerMenu != ledger.getMenu()) {
            minecraft.setScreen(null);
            return;
        }
        if (target == null || data != null && data.isEmpty()) return;
        if (++age >= 40 && live()) update(null);
        if (age % DecisionWatch.INTERVAL == 0) BandNetwork.observe(target, session, route != null);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void onClose() {
        if (expanded != null) select(null);
        else if (ledger != null && minecraft.player != null && minecraft.player.containerMenu == ledger.getMenu())
            minecraft.setScreen(ledger);
        else super.onClose();
    }

    private void select(Section section) {
        expanded = section;
        rebuildWidgets();
    }

    private void changePage(int to) {
        if (to < 0 || to >= pages()) return;
        page = to;
        rotating = false;
        route = page == 2 ? new DecisionPath() : null;
        select(null);
    }

    private boolean insideRoute(double x, double y) {
        return route != null && x >= left + 8 && x < left + w - 8
                && y >= top + HEADER && y < top + h - FOOTER;
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (insideRoute(x, y) && (button == 0 || button == 1)) {
            rotating = button == 0;
            if (!rotating) route.reset();
            return true;
        }
        boolean handled = super.mouseClicked(x, y, button);
        // Expanding a section replaces its button during the click.
        if (getFocused() != null && !children().contains(getFocused())) setFocused(null);
        return handled;
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (rotating && route != null && button == 0) {
            route.rotate(dx, dy);
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        rotating = false;
        return super.mouseReleased(x, y, button);
    }

    @Override protected void init() {
        w = Math.min(504, width - 10);
        h = Math.min(360, height - 10);
        left = (width - w) / 2;
        top = (height - h) / 2;
        controls.clear();
        cards.clear();
        if (live() && route == null) {
            int span = (w - 22) / 2, stride = (h - HEADER - FOOTER - 6) / 2;
            for (var section : Section.values()) {
                if (section.ordinal() / 4 != page) continue;
                int i = section.ordinal() % 4;
                if (expanded != null && expanded != section) continue;
                var card = expanded == null
                        ? new Card(left + 8 + i % 2 * (span + 6), top + HEADER + i / 2 * (stride + 6), span, stride, section)
                        : new Card(left + 8, top + HEADER, w - 16, h - HEADER - FOOTER, section);
                cards.add(card);
                controls.add(addWidget(card));
            }
        }
        if (live() && expanded == null) {
            int span = Math.min(80, (w - 104) / pages());
            for (int i = 0; i < pages(); i++) {
                int tab = i;
                footer(left + 8 + span * i, span - 4, text("page." + i), page == i, () -> {
                    if (tab != page) changePage(tab);
                });
            }
        }
        footer(left + w - 92, 84, text(expanded != null ? "overview" : ledger == null ? "close" : "ledger"),
                false, this::onClose);
    }

    private void footer(int at, int span, Component label, boolean selected, Runnable action) {
        controls.add(addWidget(new AbstractButton(at, top + h - 24, span, 18, label) {
            @Override public void onPress() { action.run(); }
            @Override protected void renderWidget(GuiGraphics g, int mx, int my, float dt) {
                boolean focus = isHoveredOrFocused();
                int x = getX(), y = getY();
                g.fill(x, y, x + width, y + height, selected ? 0xFF355445 : focus ? 0xFF69563A : 0xFF443F31);
                g.fill(x, y, x + 2, y + height, selected ? MINT : GOLD);
                g.drawCenteredString(font, getMessage(), x + width / 2, y + 5, selected ? MINT : focus ? INK : GOLD);
            }
            @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
        }));
    }

    // Forge 1.20 and NeoForge 1.21 use different wheel signatures.
    public boolean mouseScrolled(double x, double y, double delta) {
        if (insideRoute(x, y)) {
            route.zoom(delta);
            return true;
        }
        return delta != 0 && scroll(delta > 0 ? -2 : 2);
    }
    public boolean mouseScrolled(double x, double y, double dx, double dy) { return mouseScrolled(x, y, dy); }

    private boolean scroll(int amount) {
        if (expanded == null) return false;
        var card = cards.get(0);
        card.offset = Math.max(0, Math.min(card.overflow(), card.offset + amount));
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (live() && key >= GLFW.GLFW_KEY_1 && key < GLFW.GLFW_KEY_1 + pages()) {
            if (page != key - GLFW.GLFW_KEY_1 || expanded != null) changePage(key - GLFW.GLFW_KEY_1);
            return true;
        }
        if (route != null && key == GLFW.GLFW_KEY_R) {
            route.reset();
            return true;
        }
        if (expanded != null) {
            if (key == GLFW.GLFW_KEY_UP) return scroll(-1);
            if (key == GLFW.GLFW_KEY_DOWN) return scroll(1);
            if (key == GLFW.GLFW_KEY_PAGE_UP) return scroll(-cards.get(0).capacity);
            if (key == GLFW.GLFW_KEY_PAGE_DOWN) return scroll(cards.get(0).capacity);
        }
        return super.keyPressed(key, scan, mods);
    }

    private final class Card extends AbstractButton {
        final Section section;
        final int capacity;
        final List<Line> lines = new ArrayList<>();
        ListTag rows;
        int offset;

        Card(int x, int y, int w, int h, Section section) {
            super(x, y, w, h, text(section.key));
            this.section = section;
            capacity = Math.max(1, (h - 22) / 11);
            refresh();
        }

        int overflow() { return Math.max(0, lines.size() - capacity); }

        void refresh() {
            var current = data.getList(section.key, Tag.TAG_STRING);
            if (current.equals(rows)) return;
            rows = current;
            lines.clear();
            for (int i = 0; i < rows.size(); i++) {
                boolean first = true;
                for (var line : font.split(Component.literal(rows.getString(i)), width - 28)) {
                    lines.add(new Line(line, first));
                    first = false;
                }
            }
            offset = Math.min(offset, overflow());
        }

        @Override public void onPress() { select(expanded == null ? section : null); }

        @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float dt) {
            int x = getX(), y = getY(), color = section.color;
            boolean focus = isHoveredOrFocused();
            g.fill(x, y, x + width, y + height, focus ? color : 0xFF505647);
            g.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xFF272D29);
            g.fill(x + 1, y + 1, x + width - 1, y + 17, focus ? 0xFF424C42 : 0xFF353D36);
            g.fill(x, y, x + 2, y + 17, color);
            g.drawString(font, getMessage(), x + 8, y + 5, color, false);
            g.drawString(font, Integer.toString(rows.size()), x + 15 + font.width(getMessage()), y + 5, MUTED, false);
            g.fill(x + width - 15, y + 8, x + width - 8, y + 9, color);
            if (expanded == null) g.fill(x + width - 12, y + 5, x + width - 11, y + 12, color);
            if (lines.isEmpty()) g.drawString(font, text("empty." + section.key), x + 9, y + 22, MUTED, false);
            for (int i = 0; i < capacity && offset + i < lines.size(); i++) {
                var line = lines.get(offset + i);
                int baseline = y + 21 + i * 11;
                if (line.first()) g.fill(x + 7, baseline + 3, x + 10, baseline + 6, color);
                g.drawString(font, line.text(), x + 14, baseline, INK, false);
            }
            if (overflow() > 0) {
                if (expanded == null) g.drawString(font, "…", x + width - 13, y + 10 + capacity * 11, MUTED, false);
                else {
                    int track = height - 25, thumb = Math.max(8, track * capacity / lines.size());
                    int start = y + 21 + (track - thumb) * offset / overflow();
                    g.fill(x + width - 7, y + 21, x + width - 5, y + 21 + track, 0xFF505647);
                    g.fill(x + width - 7, start, x + width - 5, start + thumb, color);
                }
            }
        }
    }

    private void label(GuiGraphics g, Component value, int x, int y, int limit, int color, int mx, int my) {
        if (font.width(value) <= limit) {
            g.drawString(font, value, x, y, color, false);
            return;
        }
        String shortText = font.plainSubstrByWidth(value.getString(), limit - font.width("…")) + "…";
        g.drawString(font, shortText, x, y, color, false);
        if (mx >= x && mx < x + limit && my >= y - 2 && my < y + 11) tooltip = value;
    }

    private Component field(String key) {
        String value = data.getString(key);
        return value.isBlank() ? text("unknown") : Component.literal(value);
    }

    private void summary(GuiGraphics g, int mx, int my) {
        int x = left + 12, y = top + 31;
        int split = (w - 24) / 2;
        // The tracked entity supplies the player's language even on an English dedicated server.
        var local = minecraft.level == null ? null : minecraft.level.getEntity(data.getInt("Actor"));
        var name = local != null && target.equals(local.getUUID()) ? local.getName() : field("Name");
        label(g, name, x, y, split - 8, GOLD, mx, my);
        label(g, text("mood", field("Mood")), x + split, y, split, INK, mx, my);
        g.drawString(font, text("task"), x, y + 15, MUTED, false);
        label(g, field("Task"), x + 52, y + 15, w - 76, INK, mx, my);
        if (page != 0 && (data.contains("Progress") || data.contains("Elapsed") || data.contains("Duration"))) {
            progress(g, x, y + 29, mx, my);
        } else {
            g.drawString(font, text("next"), x, y + 29, MINT, false);
            label(g, field("Next"), x + 52, y + 29, w - 76, MINT, mx, my);
        }
        if (expanded != null) {
            var hint = text(cards.get(0).overflow() > 0 ? "scroll" : "collapse");
            label(g, hint, x, top + h - 19, w - 112, MUTED, mx, my);
        } else if (route != null) {
            var node = route.draw(g, font, left + 8, top + HEADER, w - 16, h - HEADER - FOOTER, mx, my);
            if (node != null) tooltip = node;
        } else if (w - 112 - pages() * 80 >= font.width(text("expand"))) {
            g.drawString(font, text("expand"), x + pages() * 80, top + h - 19, MUTED, false);
        }
    }

    private static String clock(long ticks) {
        long seconds = ticks / 20;
        return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }

    private void progress(GuiGraphics g, int x, int y, int mx, int my) {
        int end = left + w - 12;
        if (data.contains("Scope")) {
            var scope = field("Scope");
            int size = Math.min(font.width(scope), w / 6);
            label(g, scope, x, y, size, GOLD, mx, my);
            x += size + 7;
        }
        var timing = Component.empty();
        if (data.contains("Elapsed")) timing.append(text("elapsed", clock(data.getLong("Elapsed"))));
        if (data.contains("Duration")) {
            if (data.contains("Elapsed")) timing.append("   ");
            timing.append(text("duration", clock(data.getLong("Duration"))));
        }
        if (data.contains("Progress")) {
            int value = data.getInt("Progress");
            int bar = Math.max(24, Math.min(w / 3, end - x - font.width(timing) - 43));
            g.fill(x, y + 2, x + bar, y + 7, 0xFF3E5247);
            g.fill(x, y + 2, x + bar * value / 100, y + 7, MINT);
            g.drawString(font, value + "%", x + bar + 5, y, MINT, false);
            x += bar + 43;
        }
        label(g, timing, x, y, end - x, INK, mx, my);
    }

    private void notice(GuiGraphics g) {
        var message = target == null ? shortcut() : data != null ? text("denied", DecisionWatch.RANGE)
                : text(age >= 40 ? "timeout" : "waiting");
        var wrapped = font.split(message, w - 48);
        int y = top + (h - wrapped.size() * 13) / 2;
        for (var line : wrapped) {
            g.drawString(font, line, left + (w - font.width(line)) / 2, y, INK, false);
            y += 13;
        }
    }

    @Override public void render(GuiGraphics g, int mx, int my, float dt) {
        tooltip = null;
        int end = left + w, bottom = top + h;
        g.fill(0, 0, width, height, 0x8A0A100F);
        g.fill(left - 2, top + 2, end + 2, bottom + 3, 0x77000000);
        g.fill(left, top, end, bottom, 0xFFA68C61);
        g.fill(left + 1, top + 1, end - 1, bottom - 1, 0xFF1C231F);
        g.fillGradient(left + 1, top + 1, end - 1, top + 24, 0xFF484B3E, 0xFF383C32);
        g.fill(left + 1, top + 24, end - 1, top + 25, 0xFF75674C);
        // A stepped eye cut into the ledger's brass heading.
        int x = left + 10, y = top + 8;
        g.fill(x, y + 3, x + 15, y + 6, GOLD);
        g.fill(x + 2, y + 1, x + 13, y + 8, GOLD);
        g.fill(x + 5, y, x + 10, y + 9, GOLD);
        g.fill(x + 5, y + 2, x + 10, y + 7, 0xFF222B23);
        g.fill(x + 8, y + 2, x + 10, y + 4, INK);
        g.drawString(font, title, left + 32, top + 8, GOLD, false);
        if (live()) {
            boolean delayed = age > 2 * DecisionWatch.INTERVAL;
            var badge = delayed ? text("waiting") : text("live", data.getInt("Distance"));
            int start = end - 12 - font.width(badge);
            g.fill(start - 10, top + 10, start - 5, top + 15, delayed ? GOLD : age < 5 ? MINT : 0xFF68B88E);
            g.drawString(font, badge, start, top + 8, delayed ? GOLD : MINT, false);
            summary(g, mx, my);
        } else notice(g);
        for (var control : controls) control.render(g, mx, my, dt);
        if (tooltip != null) g.renderTooltip(font, font.split(tooltip, Math.min(275, w - 24)), mx, my);
    }
}
