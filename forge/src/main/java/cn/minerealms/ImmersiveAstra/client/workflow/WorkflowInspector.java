package cn.minerealms.ImmersiveAstra.client.workflow;

import cn.minerealms.ImmersiveAstra.freight.FreightFilter;
import cn.minerealms.ImmersiveAstra.workflow.WorkflowNodes;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

final class WorkflowInspector {
    private record Row(String key, String kind, int top) {}

    private final WorkflowScreen screen;
    private final List<Row> visible = new ArrayList<>();
    private Rect2i bounds;
    private int first, maximum, total;
    private String nodeId = "";
    private String editing = "";
    private long lastInput;
    private String renderedSelector = "";
    private WorkflowIngredient renderedIngredient;
    private WorkflowScreen.GhostSlot ingredientTarget;

    WorkflowInspector(WorkflowScreen screen) { this.screen = screen; }

    void reset() {
        first = 0;
        nodeId = "";
        editing = "";
    }

    void build(Rect2i bounds, boolean widgets) {
        this.bounds = bounds;
        visible.clear();
        ingredientTarget = null;
        var node = screen.selectedNode();
        if (node == null) return;
        var id = node.get("id").getAsString();
        if (!id.equals(nodeId)) {
            reset();
            nodeId = id;
        }
        var parameters = node.getAsJsonObject("params");
        String definitions = screen.spec(node).getString("Parameters");
        var fields = definitions.isBlank() ? new JsonObject() : JsonParser.parseString(definitions).getAsJsonObject();
        for (String key : parameters.keySet()) if (!fields.has(key)) fields.addProperty(key, "json");
        var keys = new ArrayList<>(fields.keySet());
        total = keys.size();
        int top = rowsTop();
        int bottom = bounds.getY() + bounds.getHeight() - 6;
        maximum = total;
        int used = 0;
        for (int i = total - 1; i >= 0; i--) {
            used += rowHeight(fields.get(keys.get(i)).getAsString());
            if (used > bottom - top && maximum < total) break;
            maximum = i;
        }
        first = Math.max(0, Math.min(first, maximum));
        for (int i = first; i < total; i++) {
            String key = keys.get(i);
            String kind = fields.get(key).getAsString();
            int height = rowHeight(kind);
            if (top + height > bottom) break;
            Row row = new Row(key, kind, top);
            visible.add(row);
            if (kind.equals("item")) ingredientTarget = new WorkflowScreen.GhostSlot(nodeId, key, slot(row));
            if (widgets) addField(row, parameters.get(key));
            top += height;
        }
    }

    private boolean compact() { return bounds.getHeight() < 106; }
    private int rowsTop() { return bounds.getY() + (compact() ? 26 : 33); }
    private int rowHeight(String kind) { return kind.equals("item") ? (compact() ? 41 : 63) : 34; }

    private int left() { return bounds.getX() + 8; }
    private int fieldWidth() { return bounds.getWidth() - 19; }

    private Rect2i slot(Row row) { return new Rect2i(left(), row.top() + 13, 25, 25); }

    private void addField(Row row, JsonElement value) {
        int x = left(), y = row.top();
        String key = row.key(), kind = row.kind();
        String data = value == null ? "" : !value.isJsonPrimitive() || kind.equals("json") ? value.toString() : value.getAsString();
        if (isAsset(kind) || kind.equals("milestone") || kind.equals("metric") || kind.equals("pipe_metric")) {
            List<WorkflowPicker.Choice> choices = choices(kind);
            String display = choices.stream().filter(option -> option.value().equals(data))
                    .map(WorkflowPicker.Choice::name).findFirst().orElse(data);
            if (display.isBlank() && kind.equals("milestone")) display = screen.tr("milestone.complete");
            int clearSpace = isAsset(kind) ? 22 : 0;
            var choose = screen.button(Component.literal(display.isBlank() ? screen.tr("choose") : display),
                    x, y + 12, fieldWidth() - clearSpace, 17, () ->
                            screen.openPicker(new WorkflowPicker(screen, parameter(key), choices,
                                    picked -> finish(key, picked))));
            choose.active = screen.edit();
            if (clearSpace != 0) {
                var clear = screen.button(Component.literal("×"), x + fieldWidth() - 20, y + 12, 20, 17,
                        () -> {
                            screen.changeParameter(nodeId, key, null, true);
                            screen.refreshWidgets();
                        });
                clear.active = screen.edit() && !data.isBlank();
            }
            return;
        }

        if (kind.equals("item") && compact()) return;
        int fieldY = y + (kind.equals("item") ? 41 : 12);
        if (kind.equals("boolean")) {
            var button = screen.button(Component.literal(screen.tr(Boolean.parseBoolean(data) ? "setting.on" : "setting.off")),
                    x, fieldY, fieldWidth(), 17, () -> {
                        screen.changeParameter(nodeId, key, new JsonPrimitive(!Boolean.parseBoolean(data)), true);
                        screen.refreshWidgets();
                    });
            button.active = screen.edit();
            return;
        }
        var box = screen.field(parameter(key), x, fieldY, fieldWidth());
        box.setValue(data);
        box.setEditable(screen.edit());
        if (kind.equals("item")) box.setHint(Component.translatable("astra.workflow.picker.registry_hint"));
        box.setResponder(text -> {
            try {
                JsonElement parsed = parse(kind, text);
                box.setTextColor(WorkflowSkin.TEXT);
                long now = net.minecraft.Util.getMillis();
                boolean remember = !editing.equals(key) || now - lastInput > 900;
                screen.changeParameter(nodeId, key, parsed, remember);
                editing = key;
                lastInput = now;
                screen.clearHint("invalid_parameter");
            } catch (RuntimeException error) {
                box.setTextColor(0xffff9a81);
                screen.hint("invalid_parameter");
            }
        });
    }

    private static JsonElement parse(String kind, String text) {
        if (text.isBlank()) return null;
        return switch (kind) {
            case "number" -> new JsonPrimitive(Long.parseLong(text));
            case "json" -> JsonParser.parseString(text);
            case "item" -> {
                var filter = FreightFilter.parse(text);
                if (filter == null) throw new IllegalArgumentException("invalid selector");
                yield new JsonPrimitive(filter.toString());
            }
            default -> new JsonPrimitive(text);
        };
    }

    private void finish(String key, String picked) {
        screen.changeParameter(nodeId, key, new JsonPrimitive(picked), true);
        screen.closePicker();
    }

    private List<WorkflowPicker.Choice> choices(String kind) {
        if (kind.equals("milestone")) return List.of(
                new WorkflowPicker.Choice("partial", screen.tr("milestone.partial")),
                new WorkflowPicker.Choice("received", screen.tr("milestone.received")),
                new WorkflowPicker.Choice("complete", screen.tr("milestone.complete")));
        if (kind.equals("metric")) {
            return WorkflowNodes.METRICS.stream().map(key -> new WorkflowPicker.Choice(key,
                    key.startsWith("env_") ? Component.translatable("ia.board." + key).getString()
                            : screen.tr("metric." + key))).toList();
        }
        if (kind.equals("pipe_metric")) {
            return List.of("connected", "accepted_in", "accepted_out", "rate_in", "rate_out", "fluid_stored", "voltage", "amperage",
                            "peak_voltage", "peak_amperage").stream()
                    .map(key -> new WorkflowPicker.Choice(key, screen.tr("pipe_metric." + key))).toList();
        }
        var choices = new ArrayList<WorkflowPicker.Choice>();
        for (var entry : screen.list("Assets")) {
            var asset = (CompoundTag) entry;
            String type = asset.getString("Kind");
            if (kind.equals(type) || kind.equals("asset") || kind.equals("pipe") && type.equals("gate")
                    || kind.equals("location") && (type.equals("station") || type.equals("elevator"))) {
                choices.add(new WorkflowPicker.Choice(asset.getString("Id"), asset.getString("Title")));
            }
        }
        choices.sort(java.util.Comparator.comparing(WorkflowPicker.Choice::name, String.CASE_INSENSITIVE_ORDER));
        return choices;
    }

    static boolean isAsset(String kind) {
        return Set.of("asset", "pad", "station", "location", "route", "signal", "elevator", "bus", "machine", "pipe", "gate").contains(kind);
    }

    private static String selector(JsonObject params, String key) {
        JsonElement value = params.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }

    private Component parameter(String key) {
        return Component.translatableWithFallback("astra.workflow.param." + key, key);
    }

    boolean scroll(double delta) {
        int next = Math.max(0, Math.min(maximum, first - (int) Math.signum(delta)));
        if (next != first) {
            first = next;
            screen.refreshWidgets();
        }
        return true;
    }

    WorkflowScreen.GhostSlot ingredientTarget() { return ingredientTarget; }

    boolean click(double x, double y) {
        if (!screen.edit()) return false;
        for (Row row : visible) {
            int top = row.top() + 13;
            if (row.kind().equals("item") && x >= left() && x < left() + fieldWidth() && y >= top && y < top + 25) {
                var params = screen.selectedNode().getAsJsonObject("params");
                String current = selector(params, row.key());
                screen.openPicker(new WorkflowPicker(screen, parameter(row.key()), current,
                        picked -> finish(row.key(), picked)));
                return true;
            }
        }
        return false;
    }

    void render(GuiGraphics g, int mx, int my) {
        int x = left(), y = bounds.getY(), width = fieldWidth();
        screen.label(g, screen.tr("inspector"), x, y + 7, width, 0xff8de3d6);
        var selected = screen.selectedNode();
        if (selected == null) {
            screen.label(g, screen.tr("inspector.empty"), x, y + 22, width, 0xffa5bdc9);
            return;
        }
        var spec = screen.spec(selected);
        String title = spec.isEmpty() ? selected.get("type").getAsString() : screen.title(spec);
        screen.label(g, title, x, y + 20, width, WorkflowSkin.TEXT);
        String issue = screen.lock(nodeId);
        if (!issue.isEmpty()) {
            screen.label(g, "!", x + width - 8, y + 7, 8, 0xffffb198);
        }
        if (total == 0) screen.label(g, screen.tr("inspector.no_settings"), x, y + 38, width, 0xffa5bdc9);
        var params = selected.getAsJsonObject("params");
        for (var row : visible) {
            screen.label(g, parameter(row.key()).getString(), x, row.top(), width, 0xffadc7d0);
            if (!row.kind().equals("item")) continue;
            var rect = slot(row);
            String data = selector(params, row.key());
            if (!data.equals(renderedSelector)) {
                renderedSelector = data;
                renderedIngredient = WorkflowIngredient.resolve(data);
            }
            var ingredient = renderedIngredient;
            boolean hover = WorkflowScreen.contains(rect, mx, my);
            WorkflowSkin.slot(g, rect, hover);
            if (ingredient != null) {
                ingredient.render(g, rect.getX() + 4, rect.getY() + 4, false);
                screen.label(g, ingredient.nameText(), x + 30, row.top() + 15, width - 30, WorkflowSkin.TEXT);
                screen.label(g, data, x + 30, row.top() + 27, width - 30, 0xff9ab8c5);
            } else {
                g.drawCenteredString(screen.font(), "+", rect.getX() + 12, rect.getY() + 8, 0xff93d8ce);
                screen.label(g, screen.tr("choose"), x + 30, row.top() + 17, width - 30, WorkflowSkin.TEXT);
            }
        }
        WorkflowSkin.scrollbar(g, bounds.getX() + bounds.getWidth() - 7, rowsTop(), bounds.getY() + bounds.getHeight() - rowsTop() - 6,
                first, visible.size(), total);
    }
}
