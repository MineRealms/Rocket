package cn.minerealms.ImmersiveAstra.frontier.exchange.client;

import cn.minerealms.ImmersiveAstra.client.gui.TerminalSkin;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import static cn.minerealms.ImmersiveAstra.client.gui.TerminalSkin.*;

public final class ExchangeScreen extends AbstractContainerScreen<ExchangeMenu> {
    public ExchangeScreen(ExchangeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 300;
        imageHeight = 238;
    }

    private Component text(String key, Object... args) {
        return Component.translatable("exchange.immersiveastra.ui." + key, args);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        shell(g, leftPos, topPos, imageWidth, imageHeight);
        header(g, leftPos + 6, topPos + 6, imageWidth - 12, 27);
        inset(g, leftPos + 17, topPos + 49, 70, 69);
        int accent = menu.vault() ? AMBER : GREEN;
        g.fill(leftPos + 12, topPos + 38, leftPos + 288, topPos + 39, 0xFF45565A);
        g.fill(leftPos + 12, topPos + 38, leftPos + 86, topPos + 39, accent);
        for (var slot : menu.slots) TerminalSkin.slot(g, leftPos + slot.x, topPos + slot.y);
        int occupied = 0;
        for (int i = 0; i < 9; i++) if (menu.getSlot(i).hasItem()) occupied++;
        g.drawString(font, text(menu.vault() ? "vault" : "desk"), leftPos + 16, topPos + 15, TEXT, false);
        g.drawString(font, text("capacity", occupied), leftPos + 104, topPos + 52, TEXT, false);
        g.fill(leftPos + 104, topPos + 69, leftPos + 281, topPos + 70, 0xFF45565A);
        g.fill(leftPos + 105, topPos + 79, leftPos + 109, topPos + 83, accent);
        g.drawString(font, text(menu.vault() ? "authorized" : "public"), leftPos + 115, topPos + 77, accent, false);
        g.drawWordWrap(font, text(menu.vault() ? "vault_scope" : "desk_scope"), leftPos + 104, topPos + 94, 177, MUTED);
        g.drawString(font, text("inventory"), leftPos + 69, topPos + 130, MUTED, false);
        var pos = menu.terminalPos();
        g.drawString(font, text("terminal", pos.getX(), pos.getY(), pos.getZ()), leftPos + 18, topPos + 224, MUTED, false);
        // Mechanical handles distinguish the storage faces without covering the item slots.
        for (int y : new int[]{57, 99}) {
            g.fill(leftPos + 19, topPos + y, leftPos + 22, topPos + y + 11, accent);
            g.fill(leftPos + 82, topPos + y, leftPos + 85, topPos + y + 11, accent);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g, mouseX, mouseY, partial);
        super.render(g, mouseX, mouseY, partial);
        renderTooltip(g, mouseX, mouseY);
    }
}
