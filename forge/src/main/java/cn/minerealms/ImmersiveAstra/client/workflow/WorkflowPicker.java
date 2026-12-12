package cn.minerealms.ImmersiveAstra.client.workflow;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

final class WorkflowPicker {
    record Choice(String value, String name) {}

    interface Host {
        AbstractWidget button(Component text, int x, int y, int width, int height, Runnable action);
        EditBox field(Component description, int x, int y, int width);
        void focusPicker(EditBox field);
        void refreshWidgets();
        void closePicker();
        boolean hasJei();
    }

    private final Host host;
    private final Component title;
    private final Consumer<String> pick;
    private final List<Choice> choices;
    private final boolean ingredients;
    private boolean fluids, inventory;
    private String query = "";
    private int first;
    private Rect2i bounds;
    private EditBox filter;
    private List<WorkflowIngredient> items, liquids, itemTags, fluidTags;
    private List<WorkflowIngredient> matchedIngredients = List.of();
    private List<Choice> matchedChoices = List.of();

    WorkflowPicker(Host host, Component title, String current, Consumer<String> pick) {
        this(host, title, pick, List.of(), true);
        fluids = current.startsWith("fluid:");
    }

    WorkflowPicker(Host host, Component title, List<Choice> choices, Consumer<String> pick) {
        this(host, title, pick, choices, false);
    }

    private WorkflowPicker(Host host, Component title, Consumer<String> pick, List<Choice> choices,
                           boolean ingredients) {
        this.host = host;
        this.title = title;
        this.pick = pick;
        this.choices = choices;
        this.ingredients = ingredients;
    }

    void build(Rect2i editor) {
        int width = Math.min(365, editor.getWidth() - 18);
        int height = Math.min(305, editor.getHeight() - 24);
        bounds = new Rect2i(editor.getX() + editor.getWidth() - width - 9,
                editor.getY() + (editor.getHeight() - height) / 2, width, height);
        int x = bounds.getX(), y = bounds.getY();
        host.button(Component.literal("×"), x + width - 24, y + 6, 17, 16, host::closePicker);
        if (ingredients) {
            int buttonWidth = Math.min(77, (width - 26) / 4);
            tab("picker.catalog", x + 8, y + 29, buttonWidth, !inventory, () -> inventory = false);
            tab("picker.inventory", x + 10 + buttonWidth, y + 29, buttonWidth, inventory, () -> inventory = true);
            tab("picker.items", x + width - 10 - buttonWidth * 2, y + 29, buttonWidth, !fluids, () -> fluids = false);
            tab("picker.fluids", x + width - 8 - buttonWidth, y + 29, buttonWidth, fluids, () -> fluids = true);
        }
        Component searchHint = Component.translatable(ingredients ? "immersiveastra.material_picker.search" : "astra.workflow.search");
        filter = host.field(searchHint, x + 8, y + (ingredients ? 50 : 30), width - 16);
        filter.setValue(query);
        filter.setHint(searchHint);
        filter.setResponder(value -> {
            query = value;
            first = 0;
            match();
        });
        match();
    }

    private void tab(String key, int x, int y, int width, boolean selected, Runnable change) {
        var button = host.button(Component.translatable("astra.workflow." + key), x, y, width, 16, () -> {
            change.run();
            first = 0;
            host.refreshWidgets();
            focusSearch();
        });
        button.active = !selected;
    }

    private void match() {
        String term = query.strip().toLowerCase(Locale.ROOT);
        if (ingredients) {
            boolean tags = term.startsWith("#") || term.startsWith("fluid:#");
            String search = tags ? term.substring(term.indexOf('#') + 1) : term;
            var matches = source(tags).stream().filter(value -> value.matches(search));
            if (!search.isEmpty()) matches = matches.sorted(java.util.Comparator.comparing(ingredient ->
                    !ingredient.value().equalsIgnoreCase(term) && !ingredient.nameText().equalsIgnoreCase(term)));
            matchedIngredients = matches.toList();
        } else {
            matchedChoices = choices.stream().filter(choice -> choice.name.toLowerCase(Locale.ROOT).contains(term)
                    || choice.value.toLowerCase(Locale.ROOT).contains(term)).toList();
        }
        first = Math.min(first, lastPage());
    }

    private List<WorkflowIngredient> source(boolean tags) {
        if (tags) {
            if (fluids) {
                if (fluidTags == null) fluidTags = WorkflowIngredient.tags(true);
                return fluidTags;
            }
            if (itemTags == null) itemTags = WorkflowIngredient.tags(false);
            return itemTags;
        }
        if (inventory) return WorkflowIngredient.inventory(fluids);
        if (fluids) {
            if (liquids == null) liquids = WorkflowIngredient.catalog(true);
            return liquids;
        }
        if (items == null) items = WorkflowIngredient.catalog(false);
        return items;
    }

    void focusSearch() { host.focusPicker(filter); }

    private static void label(GuiGraphics graphics, String text, int x, int y, int width, int color) {
        var font = Minecraft.getInstance().font;
        graphics.drawString(font, font.plainSubstrByWidth(text, Math.max(0, width)), x, y, color, false);
    }

    Rect2i ingredientSlot() {
        return ingredients && host.hasJei() ? new Rect2i(bounds.getX() + bounds.getWidth() - 54, bounds.getY() + 5, 20, 20) : null;
    }

    boolean contains(double x, double y) { return WorkflowScreen.contains(bounds, x, y); }
    private int top() { return bounds.getY() + (ingredients ? 72 : 51); }
    private int cell() { return ingredients ? 21 : 23; }
    private int columns() { return ingredients ? Math.max(1, (bounds.getWidth() - 24) / cell()) : 1; }
    private int rows() { return Math.max(1, (bounds.getY() + bounds.getHeight() - (ingredients ? 33 : 11) - top()) / cell()); }
    private int size() { return ingredients ? matchedIngredients.size() : matchedChoices.size(); }
    private int lastPage() { return Math.max(0, (size() + columns() - 1) / columns() - rows()); }

    private int index(double mx, double my) {
        int left = bounds.getX() + 8;
        int span = ingredients ? columns() * cell() : bounds.getWidth() - 24;
        if (mx < left || mx >= left + span || my < top() || my >= top() + rows() * cell()) return -1;
        int column = ingredients ? (int) (mx - left) / cell() : 0;
        return ((int) (my - top()) / cell() + first) * columns() + column;
    }

    boolean click(double mx, double my) {
        int index = index(mx, my);
        if (index < 0 || index >= size()) return false;
        pick.accept(ingredients ? matchedIngredients.get(index).value() : matchedChoices.get(index).value());
        return true;
    }

    void scroll(double delta) {
        first = Math.max(0, Math.min(lastPage(), first - (int) Math.signum(delta) * 3));
    }

    void render(GuiGraphics g, int mx, int my) {
        int x = bounds.getX(), y = bounds.getY(), w = bounds.getWidth(), h = bounds.getHeight();
        WorkflowSkin.panel(g, bounds, 0xff142633);
        label(g, title.getString(), x + 9, y + 10, w - (ingredients ? 72 : 35), WorkflowSkin.TEXT);
        var slot = ingredientSlot();
        if (slot != null) {
            WorkflowSkin.slot(g, slot, WorkflowScreen.contains(slot, mx, my));
            g.drawCenteredString(Minecraft.getInstance().font, "↓", slot.getX() + 10, slot.getY() + 6, 0xff8cdbcf);
        }
        int hover = index(mx, my);
        for (int i = 0; i < rows() * columns(); i++) {
            int n = first * columns() + i;
            if (n >= size()) break;
            int left = x + 8 + (i % columns()) * cell();
            int top = top() + (i / columns()) * cell();
            if (ingredients) {
                WorkflowSkin.slot(g, new Rect2i(left, top, 20, 20), n == hover);
                matchedIngredients.get(n).render(g, left + 2, top + 2, inventory);
            } else {
                var choice = matchedChoices.get(n);
                g.fill(left, top, x + w - 15, top + 21, n == hover ? 0xff31535a : 0xff233947);
                label(g, choice.name(), left + 5, top + 6, w - 30, WorkflowSkin.TEXT);
            }
        }
        int totalRows = (size() + columns() - 1) / columns();
        WorkflowSkin.scrollbar(g, x + w - 10, top(), rows() * cell(), first, rows(), totalRows);
        if (size() == 0) label(g, Component.translatable("astra.workflow.picker.empty").getString(), x + 9, top() + 5, w - 18, 0xff87a3af);
        if (ingredients) {
            int base = y + h - 28;
            g.fill(x + 8, base - 3, x + w - 8, base - 2, 0xff405766);
            if (hover >= 0 && hover < size()) {
                var ingredient = matchedIngredients.get(hover);
                label(g, ingredient.nameText(), x + 9, base + 1, w - 18, WorkflowSkin.TEXT);
                String count = ingredient.fluid().isEmpty() ? " ×" + ingredient.item().getCount()
                        : " · " + ingredient.fluid().getAmount() + " mB";
                label(g, ingredient.value() + (inventory ? count : ""), x + 9, base + 13, w - 18, 0xff9ab8c5);
            } else label(g, Component.translatable(host.hasJei() ? "astra.workflow.picker.drag" : "astra.workflow.picker.select").getString(), x + 9, base + 4, w - 18, 0xff9ab8c5);
        }
    }
}
