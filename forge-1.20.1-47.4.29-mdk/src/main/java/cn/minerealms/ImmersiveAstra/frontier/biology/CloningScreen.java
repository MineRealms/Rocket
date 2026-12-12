package cn.minerealms.ImmersiveAstra.frontier.biology;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CloningScreen extends AbstractContainerScreen<CloningMenu> {
    private static final int INK = 0xFFF1E8E2;
    private static final int MUTED = 0xFFBEB1AD;
    private static final String[] LABELS = {"cells", "fuel", "ender", "spider", "donor", "output"};
    private Button clone;

    CloningScreen(CloningMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageHeight = 173;
        inventoryLabelY = 78;
    }

    @SubscribeEvent public static void register(FMLClientSetupEvent event) {
        event.enqueueWork(() -> MenuScreens.register(BioResources.CLONER_MENU.get(), CloningScreen::new));
    }

    @Override protected void init() {
        super.init();
        clone = addRenderableWidget(Button.builder(label("clone"), button -> {
            if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, CloningMenu.CLONE_BUTTON);
        }).bounds(leftPos + 48, topPos + 55, 80, 18).build());
        clone.active = menu.canClone();
    }

    @Override protected void containerTick() { clone.active = menu.canClone(); }

    @Override protected void renderBg(GuiGraphics g, float delta, int mouseX, int mouseY) {
        g.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xFF7D655E);
        g.fill(leftPos + 1, topPos + 1, leftPos + imageWidth - 1, topPos + imageHeight - 1, 0xFF2C2828);
        g.fill(leftPos + 1, topPos + 1, leftPos + imageWidth - 1, topPos + 20, 0xFF493932);
        for (var slot : menu.slots) {
            int x = leftPos + slot.x, y = topPos + slot.y;
            g.fill(x - 1, y - 1, x + 17, y + 17, slot.index == CloningMachine.OUTPUT ? 0xFFBD9066 : 0xFF6F605C);
            g.fill(x, y, x + 16, y + 16, 0xFF1D1B1C);
        }
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, titleLabelX, titleLabelY, INK, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, MUTED, false);
        for (int slot = 0; slot < LABELS.length; slot++)
            g.drawCenteredString(font, label(LABELS[slot]), CloningMenu.machineX(slot) + 8, 25, MUTED);
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float tick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, tick);
        renderTooltip(graphics, mouseX, mouseY);
    }

    private static Component label(String key) {
        return Component.translatable("biology.immersiveastra.cloner." + key);
    }
}
