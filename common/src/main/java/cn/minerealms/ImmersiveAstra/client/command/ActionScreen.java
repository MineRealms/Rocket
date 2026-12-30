package cn.minerealms.ImmersiveAstra.client.command;

import cn.minerealms.ImmersiveAstra.client.gui.TerminalSkin;
import cn.minerealms.ImmersiveAstra.command.ActionCatalog;
import cn.minerealms.ImmersiveAstra.command.ActionCatalog.Action;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static cn.minerealms.ImmersiveAstra.client.gui.TerminalSkin.*;
import static cn.minerealms.ImmersiveAstra.command.ActionCatalog.Input.*;

/** Ordinary player commands only. A form never accepts a command string from a packet or a translation. */
public final class ActionScreen extends Screen {
    private static final int AQUA = 0xff80d9e0, TRACK = 0xff36525d;
    private static ActionCatalog last = ActionCatalog.HOME;
    private static int lastPage;

    private record Choice(String id, Component title) {}
    private final List<Control> controls = new ArrayList<>();
    private final List<Choice> choices = new ArrayList<>();
    private final int[] values = new int[3];
    private ActionCatalog section;
    private int page, choicePage, pages, request, loading, left, top, w, h, pane;
    private EditBox search;
    private Action form;
    private Choice selected;
    private String pad = "";
    private boolean failed;
    private Component tooltip, footer;
    private Control apply;

    public static void show(String id) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) return;
        for (var tab : ActionCatalog.values()) {
            if (tab.id().equals(id)) mc.setScreen(new ActionScreen(tab, 0));
        }
    }

    public static void reopen() {
        var mc = Minecraft.getInstance();
        if (mc.getConnection() != null && mc.getConnection().getCommands().findNode(List.of("ia", "gui")) != null)
            mc.setScreen(new ActionScreen(last, lastPage));
    }

    private ActionScreen(ActionCatalog tab, int number) {
        super(text("title"));
        section = tab;
        page = number;
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("ia.actions." + key, args);
    }

    private static Component title(Action action) { return text("do." + action.key()); }
    private static Component tab(ActionCatalog page) { return text("page." + page.id()); }
    @Override public boolean isPauseScreen() { return false; }

    @Override protected void init() {
        w = Math.min(452, width - 8);
        h = Math.min(288, height - 8);
        left = (width - w) / 2;
        top = (height - h) / 2;
        pane = 12 + Math.max(86, w / 4);
        String query = search == null ? "" : search.getValue();
        search = new EditBox(font, left + w - 145, top + 14, 104, 12, text("search"));
        search.setBordered(false);
        search.setMaxLength(48);
        search.setHint(text("search"));
        search.setValue(query);
        search.setResponder(s -> {
            page = 0;
            rebuild();
            setFocused(search);
        });
        rebuild();
    }

    private boolean available(Action action) {
        var connection = minecraft.getConnection();
        if (connection == null) return false;
        var node = connection.getCommands().getRoot().getChild("ia");
        for (String literal : action.path().split(" ")) {
            if (node == null) return false;
            node = node.getChild(literal);
            if (!(node instanceof LiteralCommandNode<?>)) return false;
        }
        return switch (action.input()) {
            case DIRECT, REVIEW -> node.getCommand() != null;
            default -> !node.getChildren().isEmpty();
        };
    }

    private void rebuild() {
        setFocused(null);
        clearWidgets();
        controls.clear();
        button(w - 29, 9, 20, Component.literal("×"), this::onClose).hint = Component.translatable("gui.close");
        if (form == null) browse();
        else editor();
    }

    private void browse() {
        addWidget(search);
        String query = search.getValue().strip().toLowerCase(Locale.ROOT);
        List<Action> actions = query.isEmpty() ? section.actions :
                java.util.Arrays.stream(ActionCatalog.values()).flatMap(s -> s.actions.stream()).distinct()
                        .filter(a -> (title(a).getString() + " /ia " + a.path()).toLowerCase(Locale.ROOT).contains(query))
                        .toList();
        actions = actions.stream().filter(this::available).toList();
        int pitch = (h - 66) / ActionCatalog.values().length;
        for (var group : ActionCatalog.values()) {
            var nav = button(10, 38 + pitch * group.ordinal(), pane - 16, tab(group), () -> {
                section = group;
                page = 0;
                search.setValue("");
                rebuild();
            });
            nav.icon = new ItemStack(switch (group) {
                case HOME -> Items.COMPASS;
                case VESSEL -> Items.SPYGLASS;
                case HULL -> Items.SHIELD;
                case BELT -> Items.ENDER_PEARL;
                case SALVAGE -> Items.IRON_PICKAXE;
                case SHUTTLE -> Items.MINECART;
                case FLIGHT -> Items.FIREWORK_ROCKET;
                case SUPPLY -> Items.BARREL;
                case DIPLOMACY -> Items.EMERALD;
            });
            nav.primary = group == section && query.isEmpty();
            nav.setHeight(pitch - 2);
        }
        int rows = Math.max(1, (h - 122) / 21);
        pages = Math.max(1, (actions.size() + rows * 2 - 1) / (rows * 2));
        page = Math.min(page, pages - 1);
        if (query.isEmpty()) {
            last = section;
            lastPage = page;
        }
        arrows(page);
        int span = (w - pane - 18) / 2;
        int step = Math.min(28, (h - 121) / Math.max(1, Math.min(rows, (actions.size() + 1) / 2)));
        for (int i = 0; i < rows * 2; i++) {
            int index = page * rows * 2 + i;
            if (index >= actions.size()) break;
            Action action = actions.get(index);
            var control = button(pane + 4 + i % 2 * span, 91 + i / 2 * step, span - 3, title(action), () -> choose(action));
            control.command = "/ia " + action.path();
            control.setHeight(step - 2);
            control.more = action.input() != DIRECT;
        }
        if (actions.isEmpty()) pages = 0;
    }

    private void arrows(int index) {
        if (pages < 2) return;
        button(w - 91, 39, 19, Component.literal("<"), () -> move(-1)).active = index > 0;
        button(w - 33, 39, 19, Component.literal(">"), () -> move(1)).active = index + 1 < pages;
    }

    private void move(int delta) {
        if (pages < 2) return;
        int next = Math.max(0, Math.min(pages - 1, (form == null ? page : choicePage) + delta));
        if (form == null) page = next;
        else {
            if (choicePage != next) selected = null;
            choicePage = next;
        }
        rebuild();
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        boolean handled = super.mouseClicked(x, y, button);
        // A button can have just replaced the widget tree. Do not leave focus on a hidden action.
        if (getFocused() != null && !children().contains(getFocused())) setFocused(null);
        return handled;
    }

    public boolean mouseScrolled(double x, double y, double amount) {
        if (amount == 0 || pages < 2) return false;
        move(amount > 0 ? -1 : 1);
        return true;
    }
    public boolean mouseScrolled(double x, double y, double dx, double dy) { return mouseScrolled(x, y, dy); }

    @Override public void onClose() {
        if (form == null) super.onClose();
        else {
            request++;
            loading = 0;
            form = null;
            rebuild();
        }
    }

    private void choose(Action action) {
        if (action.input() == DIRECT) { send(action, ""); return; }
        form = action;
        selected = null;
        choices.clear();
        choicePage = 0;
        failed = false;
        java.util.Arrays.fill(values, 0);
        pad = "";
        switch (action.input()) {
            case MINUTES, COUNT -> values[0] = 1;
            case PAD, TANKER -> {
                if (minecraft.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
                    var pos = hit.getBlockPos();
                    pad = pos.getX() + " " + pos.getY() + " " + pos.getZ();
                    if (action.input() == TANKER) fetch();
                }
            }
            case STOP, STATION, RELAY, WRECK, ORDER -> fetch();
            case PLAYER -> {
                var connection = minecraft.getConnection();
                if (connection != null) connection.getListedOnlinePlayers().stream()
                        .filter(p -> !p.getProfile().getId().equals(minecraft.player.getUUID()))
                        .map(p -> p.getProfile().getName()).filter(s -> s.matches("[A-Za-z0-9_]{1,16}"))
                        .sorted(String.CASE_INSENSITIVE_ORDER).forEach(s -> choices.add(new Choice(s, Component.literal(s))));
            }
        }
        rebuild();
    }

    // Use the same permission-filtered suggestions as chat. Only canonical UUIDs become arguments.
    private void fetch() {
        var connection = minecraft.getConnection();
        if (connection == null) return;
        int token = ++request;
        loading = 120;
        String prefix = "ia " + form.path() + " " + (pad.isEmpty() ? "" : pad + " ");
        var dispatcher = connection.getCommands();
        dispatcher.getCompletionSuggestions(dispatcher.parse(prefix, connection.getSuggestionsProvider()))
                .whenCompleteAsync((result, error) -> {
                    if (request != token || minecraft.screen != this || connection != minecraft.getConnection()) return;
                    loading = 0;
                    failed = error != null;
                    if (!failed) for (var suggestion : result.getList()) {
                        String id = suggestion.getText();
                        if (id.length() != 36) continue;
                        try {
                            if (!UUID.fromString(id).toString().equals(id)) continue;
                        } catch (IllegalArgumentException ignored) { continue; }
                        Component name = suggestion.getTooltip() instanceof Component label ? label : Component.empty();
                        choices.add(new Choice(id, name));
                    }
                    choices.sort(Comparator.comparing(c -> c.title.getString(), String.CASE_INSENSITIVE_ORDER));
                    rebuild();
                }, minecraft);
    }

    @Override public void tick() {
        if (loading > 0 && --loading == 0) {
            request++;
            failed = true;
            rebuild();
        }
    }

    private int max() { return form.input() == MINUTES ? 15 : 64; }
    private String number(int i) {
        return form.input() == VECTOR ? String.format(Locale.ROOT, "%.1f", values[i] / 10.0) : Integer.toString(values[i]);
    }

    private String argument() {
        return switch (form.input()) {
            case REVIEW -> "";
            case COUNT, MINUTES -> number(0);
            case VECTOR -> number(0) + " " + number(1) + " " + number(2);
            case PAD -> pad.isEmpty() ? null : pad;
            default -> selected == null ? null : (pad.isEmpty() ? "" : pad + " ") + selected.id;
        };
    }

    private void editor() {
        pages = 1;
        button(14, h - 31, 76, Component.translatable("gui.cancel"), this::onClose);
        button(w - 190, h - 31, 82, text("edit"), () -> {
            String argument = argument();
            minecraft.setScreen(new ChatScreen("/ia " + form.path() + (form.input() == REVIEW ? "" :
                    " " + (argument == null ? (pad.isEmpty() ? "" : pad + " ") : argument))));
        });
        apply = button(w - 102, h - 31, 88, text(form.input() == WRECK ? "preview" : "apply"), () -> {
            String argument = argument();
            if (argument != null) send(form, argument);
        });
        apply.primary = true;
        apply.active = argument() != null;

        switch (form.input()) {
            case MINUTES, COUNT, VECTOR -> {
                boolean vector = form.input() == VECTOR;
                for (int i = 0; i < (vector ? 3 : 1); i++) {
                    int axis = i, y = 97 + i * 23;
                    button(w / 2 - 65, y, 30, Component.literal("−"),
                            () -> values[axis] = Math.max(vector ? -10 : 1, values[axis] - 1));
                    button(w / 2 + 35, y, 30, Component.literal("+"),
                            () -> values[axis] = Math.min(vector ? 10 : max(), values[axis] + 1));
                    if (vector) button(w / 2 + 76, y, 32, Component.literal("0"), () -> values[axis] = 0);
                }
                if (!vector) {
                    int[] presets = form.input() == MINUTES ? new int[]{1,5,10,15} : new int[]{1,4,16,32,64};
                    for (int i = 0; i < presets.length; i++) {
                        int value = presets[i];
                        button(w / 2 - presets.length * 23 + i * 46, 132, 42, Component.literal("" + value), () -> values[0] = value);
                    }
                }
            }
            case REVIEW, PAD -> {}
            default -> {
                int rows = Math.max(1, (h - 149) / 20);
                pages = Math.max(1, (choices.size() + rows - 1) / rows);
                choicePage = Math.min(choicePage, pages - 1);
                arrows(choicePage);
                for (int row = 0; row < rows; row++) {
                    int i = choicePage * rows + row;
                    if (i >= choices.size()) break;
                    var choice = choices.get(i);
                    var label = form.input() == PLAYER ? choice.title : text("choice", choice.id.substring(0, 8), choice.title);
                    var pick = button(15, 91 + row * 20, w - 30, label, () -> {
                        selected = choice;
                        rebuild();
                    });
                    pick.primary = selected == choice;
                    if (form.input() != PLAYER) pick.hint = choice.title.copy().append("\n").append(choice.id);
                }
            }
        }
    }

    private void send(Action action, String argument) {
        var connection = minecraft.getConnection();
        if (connection == null || !available(action)) { rebuild(); return; }
        super.onClose();
        connection.sendCommand("ia " + action.path() + (argument.isEmpty() ? "" : " " + argument));
    }

    private Control button(int x, int y, int width, Component label, Runnable task) {
        var control = addWidget(new Control(left + x, top + y, width, label, task));
        controls.add(control);
        return control;
    }

    private final class Control extends Button {
        private boolean primary, more;
        private ItemStack icon;
        private String command;
        private Component hint;
        Control(int x, int y, int width, Component label, Runnable task) {
            super(x, y, width, 18, label, button -> task.run(), DEFAULT_NARRATION);
        }
        @Override public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            int x = getX(), y = getY(), cy = y + height / 2;
            boolean hot = isHoveredOrFocused();
            if (icon != null) {
                g.fill(x, y, x + width, y + height, primary ? 0xff28505b : hot ? 0xff223e49 : 0xff152932);
                if (primary) g.fill(x, y, x + 2, y + height, AQUA);
                g.renderItem(icon, x + 4, cy - 8);
            } else {
                TerminalSkin.button(g, x, y, width, height, active, hot, primary);
            }
            int limit = width - (icon != null ? 26 : more ? 16 : 8);
            String label = fit(getMessage(), limit);
            int color = !active ? MUTED : primary ? (icon == null ? AMBER : AQUA) : hot ? AQUA : TEXT;
            int tx = icon != null ? 23 : (width - font.width(label) - (more ? 5 : 0)) / 2;
            g.drawString(font, label, x + tx, cy - 4, color, false);
            if (more) g.drawString(font, "›", x + width - 10, cy - 4, AMBER, false);
            if (hot) {
                if (command != null) footer = Component.literal(command);
                if (hint != null) tooltip = hint;
                else if (font.width(getMessage()) > limit) tooltip = getMessage();
            }
        }
    }

    private String fit(Component message, int width) {
        String s = message.getString();
        return font.width(s) <= width ? s : font.plainSubstrByWidth(s, width - font.width("…")) + "…";
    }

    private void label(GuiGraphics g, Component line, int x, int y, int width, int color) {
        g.drawString(font, fit(line, width), left + x, top + y, color, false);
    }

    private void note(GuiGraphics g, Component line, int x, int y, int width, int lines, int color) {
        var parts = font.split(line, width);
        for (int i = 0; i < Math.min(lines, parts.size()); i++)
            g.drawString(font, parts.get(i), left + x, top + y + 10 * i, color, false);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        tooltip = null;
        footer = null;
        g.fill(0, 0, width, height, 0xa0030a11);
        shell(g, left, top, w, h);
        header(g, left + 6, top + 6, w - 12, 24);
        label(g, title, 15, 14, w - 171, TEXT);
        if (form == null) {
            inset(g, left + w - 151, top + 9, 117, 18);
            search.render(g, mouseX, mouseY, partial);
            inset(g, left + 7, top + 34, pane - 10, h - 61);
            inset(g, left + pane, top + 34, w - pane - 8, h - 61);
            boolean filter = !search.getValue().isBlank();
            label(g, filter ? text("results") : tab(section), pane + 9, 44, w - pane - 102, AQUA);
            note(g, text(filter ? "search.help" : "intro." + section.id()), pane + 9, 59, w - pane - 26, 3, MUTED);
            if (pages == 0) label(g, text("empty"), pane + 9, 100, w - pane - 24, AMBER);
        } else {
            inset(g, left + 8, top + 34, w - 16, h - 72);
            label(g, title(form), 17, 45, w - 116, AQUA);
            String key = form.input() == REVIEW ? "review." + form.key()
                    : "input." + form.input().name().toLowerCase(Locale.ROOT);
            note(g, text(key), 17, 60, w - 34, form.input() == REVIEW ? 5 : 3, TEXT);
            switch (form.input()) {
                case COUNT, MINUTES, VECTOR -> {
                    boolean vector = form.input() == VECTOR;
                    for (int i = 0; i < (vector ? 3 : 1); i++) {
                        int y = 97 + i * 23;
                        if (vector) label(g, Component.literal("XYZ".substring(i, i + 1)), w / 2 - 88, y + 5, 15, AQUA);
                        inset(g, left + w / 2 - 30, top + y, 60, 18);
                        g.drawCenteredString(font, number(i), left + w / 2, top + y + 5, AMBER);
                    }
                }
                case REVIEW -> {
                    g.fill(left + 17, top + 121, left + w - 17, top + 122, TRACK);
                    note(g, text("review.help"), 17, 132, w - 34, 3, MUTED);
                }
                case PAD, TANKER -> {
                    if (pad.isEmpty()) label(g, text("aim"), 17, 97, w - 34, AMBER);
                    else if (form.input() == PAD) label(g, text("target", pad), 17, 104, w - 34, GREEN);
                    else emptyChoices(g);
                }
                default -> emptyChoices(g);
            }
            String argument = argument();
            Component preview = Component.literal("/ia " + form.path() + " " + (argument == null ? pad : argument));
            label(g, preview, 16, h - 54, w - 32, apply.active ? GREEN : MUTED);
            if (font.width(preview) > w - 32 && mouseY >= top + h - 58 && mouseY <= top + h - 40)
                tooltip = preview;
        }
        if (pages > 1) g.drawCenteredString(font, ((form == null ? page : choicePage) + 1) + "/" + pages,
                left + w - 53, top + 44, TEXT);
        for (var control : controls) control.render(g, mouseX, mouseY, partial);
        if (form == null) label(g, footer == null ? text("tip") : footer, 14, h - 19, w - 28, footer == null ? MUTED : AMBER);
        if (tooltip != null) g.renderTooltip(font, font.split(tooltip, Math.min(275, w - 24)), mouseX, mouseY);
    }

    private void emptyChoices(GuiGraphics g) {
        if (choices.isEmpty()) note(g, text(loading > 0 ? "loading" : failed ? "timeout" :
                "empty." + form.input().name().toLowerCase(Locale.ROOT)), 17, 99, w - 34, 5, AMBER);
    }
}
