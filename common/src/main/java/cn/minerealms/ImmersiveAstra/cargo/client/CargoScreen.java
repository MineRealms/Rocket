package cn.minerealms.ImmersiveAstra.cargo.client;

import cn.minerealms.ImmersiveAstra.cargo.CargoMenu;
import cn.minerealms.ImmersiveAstra.client.gui.TerminalSkin;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

import static cn.minerealms.ImmersiveAstra.client.gui.TerminalSkin.*;

/** Nine consecutive cargo slots form a rack. Each half of paired storage has its own column. */
public final class CargoScreen extends AbstractContainerScreen<CargoMenu> {
    private static final int TRACK = 0xFF3B535F;
    private static final int RACK_STEP = 57;
    private final int capacity;
    private final int inventoryTop;

    public CargoScreen(CargoMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        capacity = menu.getContainer().getContainerSize();
        imageWidth = 312;
        imageHeight = capacity == 9 ? 174 : 234;
        inventoryTop = imageHeight - 138;

        // Only relocate the client mirror. Keep both indices so drag, hotkeys and quick-move
        // refer to exactly the same storage and player slots as the server.
        for (int i = 0; i < capacity; i++) {
            int rack = i / 9;
            position(i, 14 + rack / 3 * 59 + i % 3 * 18, rackY(rack) + i / 3 % 3 * 18);
        }
        for (int i = 0; i < 36; i++) {
            position(capacity + i, 139 + i % 9 * 18, inventoryTop + 20 + i / 9 * 18 + (i >= 27 ? 5 : 0));
        }
    }

    private int rackY(int rack) {
        return (capacity == 9 ? 61 : 54) + rack % 3 * RACK_STEP;
    }

    private void position(int index, int x, int y) {
        Slot old = menu.getSlot(index);
        Slot slot = new Slot(old.container, old.getContainerSlot(), x, y);
        slot.index = old.index;
        menu.slots.set(index, slot);
    }

    @Override protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        int occupied = 0, units = 0;
        for (int i = 0; i < capacity; i++) {
            var stack = menu.getSlot(i).getItem();
            if (!stack.isEmpty()) occupied++;
            units += stack.getCount();
        }
        int x = leftPos, y = topPos;
        shell(g, x, y, imageWidth, imageHeight);
        header(g, x + 6, y + 6, imageWidth - 12, 26);
        // Three amber shelf rails in the title identify the cargo terminal.
        for (int i = 0; i < 3; i++) g.fill(x + 15, y + 14 + 4 * i, x + 26, y + 16 + 4 * i, AMBER);
        g.drawString(font, font.substrByWidth(title, 151).getString(), x + 33, y + 15, TEXT, false);
        String count = occupied + " / " + capacity;
        g.drawString(font, count, x + 295 - font.width(count), y + 15, TEXT, false);
        meter(g, x + 191, y + 17, 6, occupied, capacity);

        inset(g, x + 8, y + 36, 122, imageHeight - (capacity == 9 ? 74 : 44));
        if (capacity == 54) {
            for (int column = 0; column < 2; column++) {
                var bay = Component.translatable("ia.cargo.bay", column == 0 ? "A" : "B");
                g.drawString(font, bay, x + 40 + column * 59 - font.width(bay) / 2, y + 41, AMBER, false);
            }
        } else {
            g.drawString(font, Component.translatable("ia.cargo.rack"), x + 15, y + 42, MUTED, false);
        }
        for (int rack = 0; rack < capacity / 9; rack++) {
            int used = 0;
            for (int i = 0; i < 9; i++) if (menu.getSlot(rack * 9 + i).hasItem()) used++;
            int top = y + rackY(rack);
            if (capacity == 54) {
                meter(g, x + 14 + rack / 3 * 59, top + 53, 6, used, 9);
            } else {
                g.drawString(font, "A" + (rack + 1), x + 79, top + 6, AMBER, false);
                g.drawString(font, used + " / 9", x + 79, top + 21, TEXT, false);
                meter(g, x + 79, top + 38, 5, used, 9);
            }
        }
        if (capacity > 9) {
            inset(g, x + 134, y + 36, 170, 55);
            g.fill(x + 218, y + 45, x + 219, y + 82, TRACK);
            metric(g, x + 145, y + 49, "ia.cargo.units", units, TEXT);
            metric(g, x + 229, y + 49, "ia.cargo.free", capacity - occupied, occupied == capacity ? AMBER : GREEN);
        }
        int bag = y + inventoryTop;
        inset(g, x + 134, bag, 170, 100);
        g.drawString(font, playerInventoryTitle, x + 141, bag + 6, MUTED, false);
        g.fill(x + 139, bag + 75, x + 299, bag + 76, TRACK);
        for (Slot slot : menu.slots) TerminalSkin.slot(g, x + slot.x, y + slot.y);

        int hintY = y + imageHeight - 29;
        g.fill(x + 139, hintY, x + 141, hintY + 12, GREEN);
        g.drawString(font, Component.translatable("ia.cargo.move"), x + 147, hintY + 2, MUTED, false);
    }

    private void metric(GuiGraphics g, int x, int y, String key, int value, int color) {
        g.drawString(font, Component.translatable(key), x, y, MUTED, false);
        g.drawString(font, Integer.toString(value), x, y + 18, color, false);
    }

    private static void meter(GuiGraphics g, int x, int y, int step, int used, int total) {
        int color = used == total ? AMBER : GREEN;
        for (int i = 0; i < 9; i++) {
            int start = x + i * step;
            g.fill(start, y, start + step - 1, y + 3, i * total < used * 9 ? color : TRACK);
        }
    }

    @Override protected void renderLabels(GuiGraphics g, int mx, int my) {}

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, 0x8A03080B);
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
    }
}
