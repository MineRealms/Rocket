package cn.minerealms.ImmersiveAstra.client.habitat;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.environment.HabitatBlocks;
import cn.minerealms.ImmersiveAstra.environment.HabitatPanel;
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

@Mod.EventBusSubscriber(modid = ExampleMod.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class HabitatScreen extends AbstractContainerScreen<HabitatPanel> {
    private static final String KEY = "immersiveastra.habitat.";
    private static final int TEXT = 0xffeef7f6;
    private static final int MUTED = 0xffacc4ca;
    private static final int WATER = 0xff7fd3c2;
    private static final int ALERT = 0xffffbe80;

    private HabitatScreen(HabitatPanel menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 304;
        imageHeight = 155;
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> MenuScreens.register(HabitatBlocks.PANEL.get(), HabitatScreen::new));
    }

    @Override protected void init() {
        super.init();
        control(HabitatPanel.Control.POWER, "switch");
        control(HabitatPanel.Control.IRRIGATION, "irrigation");
        control(HabitatPanel.Control.ELECTROLYSIS, "electrolyse");
        if (menu.district()) control(HabitatPanel.Control.SHARE, "share");
    }

    private void control(HabitatPanel.Control control, String key) {
        var widget = addRenderableWidget(new ControlButton(leftPos + 14 + control.ordinal() * 70, topPos + 126,
                Component.translatable(KEY + key), control.ordinal()));
        widget.active = menu.editable();
    }

    @Override protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        g.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xff54727b);
        g.fill(leftPos + 1, topPos + 1, leftPos + imageWidth - 1, topPos + imageHeight - 1, 0xff1c2932);
        g.fill(leftPos + 1, topPos + 1, leftPos + imageWidth - 1, topPos + 25, 0xff30544f);
        g.fill(leftPos + 14, topPos + 47, leftPos + 290, topPos + 51, 0xff0d181d);
        g.fill(leftPos + 14, topPos + 47, leftPos + 14 + menu.pressure() * 276 / 95, topPos + 51,
                menu.pressure() >= 65 ? WATER : ALERT);
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 14, 9, TEXT, false);
        g.drawString(font, Component.translatable(KEY + "climate", menu.pressure(), menu.temperature(),
                text(menu.humid(), "wet", "dry")), 14, 32, WATER, false);
        g.drawString(font, Component.translatable(KEY + "storage", menu.energy(), menu.oxygen(), menu.water()),
                14, 56, TEXT, false);
        g.drawString(font, Component.translatable(KEY + "mode", text(menu.enabled(), "enabled", "paused"),
                text(menu.electrolysing(), "auto_oxygen", "external_oxygen"),
                text(menu.irrigating(), "irrigating", "no_irrigation")), 14, 70, MUTED, false);
        var breach = menu.breach();
        if (breach != null) {
            g.drawString(font, Component.translatable(KEY + (menu.pylonDistance() == 0 ? "breach" : "pylon"),
                    breach.getX(), breach.getY(), breach.getZ()), 14, 86, ALERT, false);
        } else if (menu.pylonDistance() > 0) {
            g.drawWordWrap(font, Component.translatable(KEY + "radius", menu.pylonDistance()), 14, 85, 276, MUTED);
        } else {
            g.drawWordWrap(font, Component.translatable(KEY + "seal"), 14, 85, 276, MUTED);
        }
        if (menu.district()) g.drawString(font, text(menu.sharing(), "shared_on", "shared_off"), 14, 110, MUTED, false);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partial);
        renderTooltip(g, mouseX, mouseY);
    }

    private static Component text(boolean state, String on, String off) {
        return Component.translatable(KEY + (state ? on : off));
    }

    private final class ControlButton extends Button {
        ControlButton(int x, int y, Component label, int action) {
            super(x, y, 66, 18, label, button -> {
                if (minecraft != null && minecraft.gameMode != null)
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action);
            }, DEFAULT_NARRATION);
        }
        @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            int x = getX(), y = getY();
            int background = !active ? 0xff29383e : isHoveredOrFocused() ? 0xff407d72 : 0xff326052;
            g.fill(x, y, x + width, y + height, background);
            g.drawCenteredString(font, getMessage(), x + width / 2, y + 5, active ? TEXT : MUTED);
        }
    }
}
