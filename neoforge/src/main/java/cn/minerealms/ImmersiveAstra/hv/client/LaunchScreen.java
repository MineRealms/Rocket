package cn.minerealms.ImmersiveAstra.hv.client;

import cn.minerealms.ImmersiveAstra.hv.MissionControl;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

public final class LaunchScreen extends Screen {
    private final MissionControl.Panel panel;
    private int target;

    public LaunchScreen(MissionControl.Panel panel) {
        super(Component.translatable("astra.flight.control"));
        this.panel = panel;
    }

    public static void open(MissionControl.Panel panel) {
        Minecraft.getInstance().setScreen(new LaunchScreen(panel));
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override protected void init() {
        int x = width / 2 - 105, y = height / 2 + 7 - (panel.elevators().isEmpty() ? 0 : 14);
        action(x, y, 102, "test", MissionControl.TEST, true);
        action(x + 108, y, 102, "crew", MissionControl.CREW, panel.crew());
        action(x, y + 27, 210, "unload", MissionControl.UNLOAD, true);
        if (!panel.elevators().isEmpty()) {
            addRenderableWidget(Button.builder(targetLabel(), button -> {
                target = (target + 1) % panel.elevators().size();
                button.setMessage(targetLabel());
            }).bounds(x, y + 54, 112, 21).build());
            action(x + 118, y + 54, 92, "construction", MissionControl.CONSTRUCTION, true);
        }
    }

    private Component targetLabel() {
        return Component.literal("X-60 " + panel.elevators().get(target).toString().substring(0, 8));
    }

    private void action(int x, int y, int width, String key, int mode, boolean enabled) {
        var button = new Button(x, y, width, 21, Component.translatable("astra.flight." + key), b -> {
            PacketDistributor.sendToServer(new MissionControl.Order(panel.console(), panel.rocket(), mode,
                    mode == MissionControl.CONSTRUCTION ? java.util.Optional.of(panel.elevators().get(target)) : java.util.Optional.empty()));
            onClose();
        }, supplier -> supplier.get()) {
            @Override protected void renderWidget(GuiGraphics g, int mx, int my, float tick) {
                int color = !active ? 0xff526572 : mode == MissionControl.UNLOAD ? 0xffedb767 : 0xff68deca;
                g.fill(getX(), getY(), getX()+getWidth(), getY()+getHeight(),
                        active && isHoveredOrFocused() ? 0xff305064 : 0xff192f40);
                g.fill(getX(), getY(), getX()+2, getY()+getHeight(), color);
                g.drawCenteredString(font, getMessage(), getX()+getWidth()/2, getY()+6, color);
            }
        };
        button.active = enabled;
        addRenderableWidget(button);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float tick) {
        int extra = panel.elevators().isEmpty() ? 0 : 28;
        int x = width / 2 - 118, y = height / 2 - 68 - extra / 2;
        g.fill(0,0,width,height,0x78020b13);
        g.fill(x,y,x+236,y+136+extra,0xff0d1c29);
        g.fill(x,y,x+236,y+2,0xff62dece);
        g.drawString(font,title,x+13,y+14,0xffe0f7fa);
        g.drawString(font,"A / 02",x+184,y+14,0xff7796ac);
        g.fill(x+13,y+30,x+223,y+31,0xff294358);
        g.drawString(font,panel.vehicle() + "   /   " + panel.engine(),x+13,y+40,0xff6edccd);
        g.drawString(font,Component.translatable("astra.flight.link",panel.console().toShortString()),x+13,y+55,0xff98b3c6);
    }
}
