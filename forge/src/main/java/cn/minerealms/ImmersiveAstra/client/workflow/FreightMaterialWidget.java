package cn.minerealms.ImmersiveAstra.client.workflow;

import cn.minerealms.ImmersiveAstra.freight.FreightFilter;
import com.lowdragmc.lowdraglib.gui.ingredient.IGhostIngredientTarget;
import com.lowdragmc.lowdraglib.gui.ingredient.Target;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.ModList;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Card and modal selector inside the existing LDLib cargo menu. */
public final class FreightMaterialWidget extends Widget implements IGhostIngredientTarget {
    public record Selection(UUID endpoint, String value) {}

    private static final int FILTER_UPDATE = 1;
    private static final int SELECT = 1;
    private final Supplier<Selection> read;
    private final Consumer<FreightFilter> apply;
    private final boolean canClear;
    private Selection selection;
    @OnlyIn(Dist.CLIENT) private Popup popup;
    @OnlyIn(Dist.CLIENT) private WorkflowIngredient preview;
    @OnlyIn(Dist.CLIENT) private String previewKey;
    @OnlyIn(Dist.CLIENT) private boolean consumeRelease;

    public FreightMaterialWidget(int x, int y, int width, boolean canClear, Supplier<Selection> read,
                                 Consumer<FreightFilter> apply) {
        super(x, y, width, 20);
        this.canClear = canClear;
        this.read = read;
        this.apply = apply;
    }

    @Override public void writeInitialData(FriendlyByteBuf buffer) {
        super.writeInitialData(buffer);
        selection = read.get();
        writeSelection(buffer);
    }

    @Override public void readInitialData(FriendlyByteBuf buffer) {
        super.readInitialData(buffer);
        readSelection(buffer);
    }

    @Override public void detectAndSendChanges() {
        super.detectAndSendChanges();
        var current = read.get();
        if (Objects.equals(current, selection)) return;
        selection = current;
        writeUpdateInfo(FILTER_UPDATE, this::writeSelection);
    }

    @Override public void readUpdateInfo(int id, FriendlyByteBuf buffer) {
        if (id == FILTER_UPDATE) readSelection(buffer);
        else super.readUpdateInfo(id, buffer);
    }

    private void writeSelection(FriendlyByteBuf buffer) {
        buffer.writeBoolean(selection != null);
        if (selection != null) {
            buffer.writeUUID(selection.endpoint());
            buffer.writeUtf(selection.value(), 128);
        }
    }

    private void readSelection(FriendlyByteBuf buffer) {
        selection = buffer.readBoolean() ? new Selection(buffer.readUUID(), buffer.readUtf(128)) : null;
    }

    @Override public void handleClientAction(int id, FriendlyByteBuf buffer) {
        if (id != SELECT) {
            super.handleClientAction(id, buffer);
            return;
        }
        var current = read.get();
        UUID requested = buffer.readUUID();
        String value = buffer.readUtf(128);
        if (current == null || !current.endpoint().equals(requested) || current.value().equals(value)) return;
        var filter = FreightFilter.parse(value);
        if (filter != null ? filter.registered() : canClear && value.isEmpty()) apply.accept(filter);
    }

    @OnlyIn(Dist.CLIENT) private void select(UUID endpoint, String value) {
        if (selection != null && selection.endpoint().equals(endpoint)) {
            writeClientAction(SELECT, buffer -> {
                buffer.writeUUID(endpoint);
                buffer.writeUtf(value, 128);
            });
        }
        close();
    }

    @OnlyIn(Dist.CLIENT) @Override
    public void drawInBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        int x = getPositionX(), y = getPositionY(), width = getSizeWidth();
        boolean hover = popup == null && isMouseOverElement(mouseX, mouseY) && selection != null;
        WorkflowSkin.slot(graphics, new Rect2i(x, y, width, getSizeHeight()), hover);
        var item = preview();
        if (item != null) item.render(graphics, x + 3, y + 2, false);
        var mc = Minecraft.getInstance();
        boolean clear = clearAvailable();
        int suffix = clear ? 34 : 18;
        String label = item != null ? item.nameText() : message(selection == null ? "no_route"
                : canClear ? "any" : "choose").getString();
        graphics.drawString(mc.font, mc.font.plainSubstrByWidth(label, width - 26 - suffix), x + 24, y + 6,
                selection == null ? 0xff8ba2a8 : WorkflowSkin.TEXT, false);
        if (selection != null) {
            graphics.drawString(mc.font, "▾", x + width - suffix + 3, y + 5, 0xff92cec9, false);
            if (clear) {
                graphics.vLine(x + width - 17, y + 2, y + 18, 0xff486775);
                graphics.drawString(mc.font, "×", x + width - 12, y + 6, 0xffe5b3a2, false);
            }
        }
    }

    @OnlyIn(Dist.CLIENT) @Override
    public void drawInForeground(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        if (popup != null) {
            if (selection == null || !selection.endpoint().equals(popup.endpoint)) {
                close();
                return;
            }
            popup.render(graphics, mouseX, mouseY, partialTicks);
        } else if (isMouseOverElement(mouseX, mouseY) && selection != null) {
            var item = preview();
            var tooltip = clearAvailable() && mouseX >= getPositionX() + getSizeWidth() - 17
                    ? List.of(message("clear")) : item == null ? List.of(message("choose"))
                    : List.of(item.name(), Component.literal(item.value()).withStyle(net.minecraft.ChatFormatting.GRAY),
                            message("choose"));
            graphics.renderComponentTooltip(Minecraft.getInstance().font, tooltip, mouseX, mouseY);
        }
    }

    @OnlyIn(Dist.CLIENT) private WorkflowIngredient preview() {
        String value = selection == null ? "" : selection.value();
        if (!Objects.equals(previewKey, value)) {
            previewKey = value;
            preview = WorkflowIngredient.resolve(value);
        }
        return preview;
    }

    @OnlyIn(Dist.CLIENT) private boolean clearAvailable() {
        return canClear && selection != null && !selection.value().isEmpty();
    }

    @OnlyIn(Dist.CLIENT) @Override public boolean mouseClicked(double x, double y, int button) {
        if (popup != null) {
            consumeRelease = true;
            if (!popup.picker.contains(x, y)) close();
            else popup.click(x, y, button);
            return true;
        }
        if (selection == null || button != 0 || !isMouseOverElement(x, y)) return false;
        consumeRelease = true;
        if (clearAvailable() && x >= getPositionX() + getSizeWidth() - 17) select(selection.endpoint(), "");
        else {
            setFocus(true);
            popup = new Popup(selection);
            popup.refreshWidgets();
            popup.picker.focusSearch();
        }
        return true;
    }

    @OnlyIn(Dist.CLIENT) @Override public boolean mouseReleased(double x, double y, int button) {
        if (!consumeRelease && popup == null) return false;
        consumeRelease = false;
        return true;
    }

    @OnlyIn(Dist.CLIENT) @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return popup != null || consumeRelease;
    }

    @OnlyIn(Dist.CLIENT) @Override public boolean mouseWheelMove(double x, double y, double delta) {
        if (popup == null) return false;
        if (popup.picker.contains(x, y)) popup.picker.scroll(delta);
        return true;
    }

    @OnlyIn(Dist.CLIENT) @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (popup == null) return false;
        if (key == GLFW.GLFW_KEY_ESCAPE) close();
        else if (key == GLFW.GLFW_KEY_TAB
                || key == GLFW.GLFW_KEY_F && (modifiers & GLFW.GLFW_MOD_CONTROL) != 0) popup.picker.focusSearch();
        else popup.search.keyPressed(key, scan, modifiers);
        return true;
    }

    @OnlyIn(Dist.CLIENT) @Override public boolean charTyped(char code, int modifiers) {
        if (popup == null) return false;
        popup.search.charTyped(code, modifiers);
        return true;
    }

    @OnlyIn(Dist.CLIENT) @Override public void updateScreen() {
        if (popup != null) popup.search.tick();
    }

    @OnlyIn(Dist.CLIENT) private void close() {
        if (popup != null) {
            popup = null;
            setFocus(false);
        }
    }

    @OnlyIn(Dist.CLIENT) @Override public List<Target> getPhantomTargets(Object value) {
        if (selection == null) return List.of();
        WorkflowIngredient ingredient;
        if (value instanceof ItemStack stack) ingredient = WorkflowIngredient.from(stack);
        else if (value instanceof FluidStack stack) ingredient = WorkflowIngredient.from(stack);
        else if (value instanceof com.lowdragmc.lowdraglib.side.fluid.FluidStack stack && !stack.isEmpty()) {
            ingredient = WorkflowIngredient.from(new FluidStack(stack.getFluid(), 1000));
        } else return List.of();
        if (ingredient == null) return List.of();
        UUID endpoint = selection.endpoint();
        Rect2i area = popup == null
                ? new Rect2i(getPositionX(), getPositionY(), 22, getSizeHeight()) : popup.picker.ingredientSlot();
        if (area == null) return List.of();
        return List.of(new Target() {
            @Override public Rect2i getArea() { return area; }
            @Override public void accept(Object ignored) { select(endpoint, ingredient.value()); }
        });
    }

    private static Component message(String key) {
        return Component.translatable("immersiveastra.material_picker." + key);
    }

    @OnlyIn(Dist.CLIENT)
    private final class Popup implements WorkflowPicker.Host {
        final UUID endpoint;
        final WorkflowPicker picker;
        final List<AbstractWidget> controls = new ArrayList<>();
        EditBox search;
        Rect2i lastBounds;

        Popup(Selection current) {
            endpoint = current.endpoint();
            picker = new WorkflowPicker(this, message("title"), current.value(), value -> select(endpoint, value));
        }

        @Override public AbstractWidget button(Component text, int x, int y, int width, int height, Runnable action) {
            var button = WorkflowSkin.button(text, ignored -> action.run()).bounds(x, y, width, height).build();
            controls.add(button);
            return button;
        }

        @Override public EditBox field(Component name, int x, int y, int width) {
            search = new WorkflowSkin.Field(Minecraft.getInstance().font, x, y, width, 17, name);
            search.setMaxLength(128);
            controls.add(search);
            return search;
        }

        @Override public void focusPicker(EditBox field) { field.setFocused(true); }
        @Override public void closePicker() { close(); }
        @Override public boolean hasJei() { return ModList.get().isLoaded("jei"); }

        @Override public void refreshWidgets() {
            controls.clear();
            lastBounds = visiblePanel();
            picker.build(lastBounds);
        }

        void click(double x, double y, int button) {
            for (var control : List.copyOf(controls)) {
                if (control.mouseClicked(x, y, button)) return;
            }
            if (button == 0) picker.click(x, y);
        }

        private Rect2i visiblePanel() {
            var viewport = Minecraft.getInstance().getWindow();
            int left = Math.max(0, gui.getGuiLeft()), top = Math.max(0, gui.getGuiTop());
            int right = Math.min(viewport.getGuiScaledWidth(), gui.getGuiLeft() + gui.getWidth());
            int bottom = Math.min(viewport.getGuiScaledHeight(), gui.getGuiTop() + gui.getHeight());
            return new Rect2i(left, top, right - left, bottom - top);
        }

        void render(GuiGraphics graphics, int x, int y, float partialTicks) {
            var current = visiblePanel();
            if (lastBounds.getX() != current.getX() || lastBounds.getY() != current.getY()
                    || lastBounds.getWidth() != current.getWidth() || lastBounds.getHeight() != current.getHeight()) {
                refreshWidgets();
                picker.focusSearch();
            }
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 452);
            graphics.fill(lastBounds.getX(), lastBounds.getY(), WorkflowScreen.right(lastBounds),
                    WorkflowScreen.bottom(lastBounds), 0x80080e17);
            picker.render(graphics, x, y);
            for (var control : controls) control.render(graphics, x, y, partialTicks);
            graphics.pose().popPose();
        }
    }
}
