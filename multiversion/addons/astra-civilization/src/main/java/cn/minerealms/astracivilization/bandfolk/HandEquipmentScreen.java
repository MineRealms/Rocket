package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

final class HandEquipmentScreen extends AbstractContainerScreen<HandEquipmentMenu> {
    private static final int INK = 0xFFF0E1BF;
    private static final int MUTED = 0xFFB5AD99;

    HandEquipmentScreen(HandEquipmentMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageHeight = 158;
        inventoryLabelY = 64;
    }

    @Override protected void renderBg(GuiGraphics graphics, float tick, int mouseX, int mouseY) {
        graphics.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xFF9A855D);
        graphics.fill(leftPos + 1, topPos + 1, leftPos + imageWidth - 1, topPos + imageHeight - 1, 0xFF252720);
        for (var slot : menu.slots) {
            int x = leftPos + slot.x;
            int y = topPos + slot.y;
            graphics.fill(x - 1, y - 1, x + 17, y + 17, 0xFF625B45);
            graphics.fill(x, y, x + 16, y + 16, 0xFF161812);
        }
    }

    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, font.plainSubstrByWidth(title.getString(), imageWidth - 16),
                titleLabelX, titleLabelY, INK, false);
        graphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, MUTED, false);
        for (int i = 0; i < HandEquipmentMenu.EQUIPMENT.size(); i++) {
            var part = HandEquipmentMenu.EQUIPMENT.get(i);
            var label = Component.translatable("equipment.bandfolk." + part.getName());
            graphics.drawCenteredString(font, label, HandEquipmentMenu.equipmentX(i) + 8, 25, MUTED);
        }
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float tick) {
        renderBackground(graphics, mouseX, mouseY, tick);
        super.render(graphics, mouseX, mouseY, tick);
        renderTooltip(graphics, mouseX, mouseY);
    }
}
