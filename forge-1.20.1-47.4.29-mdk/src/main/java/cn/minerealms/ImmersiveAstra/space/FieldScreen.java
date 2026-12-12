package cn.minerealms.ImmersiveAstra.space;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID, value = Dist.CLIENT)
public final class FieldScreen extends AbstractContainerScreen<FieldMenu> {
    @Mod.EventBusSubscriber(modid = ExampleMod.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> MenuScreens.register(SpaceDevices.MENU.get(), FieldScreen::new));
        }
    }

    private static final int CYAN = 0xff64e3df, ORANGE = 0xffffb061, WHITE = 0xffe2ecf3, DIM = 0xff93acbc;
    private static FieldDevice preview;
    private static long until;
    private static final int[][] KEYS = {{12,114,102}, {120,114,114}, {12,84,34}, {200,84,34}, {12,140,222}};

    FieldScreen(FieldMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = 246;
        imageHeight = 172;
    }

    private static Component tr(String name, Object... args) { return Component.translatable("field.astra." + name, args); }

    @Override public void render(GuiGraphics g, int mx, int my, float delta) {
        renderBackground(g);
        super.render(g, mx, my, delta);
    }

    @Override protected void renderLabels(GuiGraphics g, int x, int y) {}

    @Override protected void renderBg(GuiGraphics g, float delta, int mx, int my) {
        var device = menu.device;
        if (device == null) return;
        var data = menu.values;
        boolean gravity = device.kind == SpaceFields.Kind.GRAVITY;
        int accent = gravity ? CYAN : ORANGE;
        g.pose().pushPose();
        g.pose().translate(leftPos, topPos, 0);
        g.fill(0, 0, imageWidth, imageHeight, 0xff455c70);
        g.fill(1, 1, 245, 171, 0xff101d29);
        g.fill(1, 1, 245, 24, 0xff23384b);
        g.fill(1, 1, 5, 24, accent);
        g.drawString(font, title, 12, 9, WHITE, false);
        var status = FieldDevice.Status.values()[data.get(0)];
        var line = tr("status." + status.name().toLowerCase(Locale.ROOT));
        g.drawString(font, line, 12, 31, menu.number(6) > 0 ? CYAN : ORANGE, false);
        String power = data.get(3) + " EU/t";
        g.drawString(font, power, 234 - font.width(power), 31, WHITE, false);
        int stored = menu.number(1), capacity = device.tier.capacity();
        g.fill(12, 46, 234, 51, 0xff344555);
        g.fill(12, 46, 12 + 222 * stored / capacity, 51, accent);
        g.drawString(font, stored + " / " + capacity + " EU", 12, 57, DIM, false);
        var volume = menu.number(6) + " m³";
        g.drawString(font, volume, 234 - font.width(volume), 57, WHITE, false);
        g.fill(12, 74, 234, 75, 0xff304254);
        g.drawCenteredString(font, gravity ? Component.literal(data.get(4) + "%  g") : tr("thermal"), 123, 91, accent);
        for (int i = 0; i < KEYS.length; i++) {
            if (!gravity && (i == 2 || i == 3)) continue;
            var key = KEYS[i];
            boolean hover = hit(key, mx, my);
            g.fill(key[0], key[1], key[0]+key[2], key[1]+20, hover ? 0xff375a70 : 0xff243c50);
            g.fill(key[0], key[1]+19, key[0]+key[2], key[1]+20, hover ? accent : 0xff466377);
            Component label = switch (i) {
                case 0 -> tr((data.get(5) & 1) == 0 ? "enable" : "disable");
                case 1 -> tr((data.get(5) & 2) == 0 ? "cable" : "auto");
                case 2 -> Component.literal("−");
                case 3 -> Component.literal("+");
                default -> tr("preview");
            };
            g.drawCenteredString(font, label, key[0]+key[2]/2, key[1]+6, hover ? accent : WHITE);
        }
        g.pose().popPose();
    }

    private boolean hit(int[] key, double x, double y) {
        return isHovering(key[0], key[1], key[2], 20, x, y);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && menu.device != null) for (int i = 0; i < KEYS.length; i++) {
            if (!hit(KEYS[i], x, y)) continue;
            if (i == 4) {
                preview = menu.device;
                until = minecraft.level.getGameTime() + 200;
                onClose();
            } else if (i < 2 || menu.device.kind == SpaceFields.Kind.GRAVITY) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, i);
            }
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @SubscribeEvent public static void outline(RenderLevelStageEvent event) {
        if (preview == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;
        var mc = Minecraft.getInstance();
        if (mc.level != preview.getLevel() || preview.isRemoved() || mc.level.getGameTime() >= until) {
            preview = null;
            return;
        }
        var field = preview.active;
        if (field == null && preview.tier.width > 0)
            field = new SpaceFields.Field(preview.getBlockPos(), preview.tier.width, java.util.List.of(), 100);
        if (field == null) return;
        var pose = event.getPoseStack();
        var eye = event.getCamera().getPosition();
        pose.pushPose();
        pose.translate(-eye.x, -eye.y, -eye.z);
        var buffers = mc.renderBuffers().bufferSource();
        var lines = buffers.getBuffer(RenderType.lines());
        float red = preview.kind == SpaceFields.Kind.HEAT ? 1f : .2f;
        if (field.width() > 0) LevelRenderer.renderLineBox(pose, lines,
                new AABB(field.min(), field.max().offset(1, 1, 1)), red, .86f, 1.1f-red, 1f);
        else for (var room : field.rooms()) LevelRenderer.renderLineBox(pose, lines,
                new AABB(room.min(field.origin()), room.max(field.origin()).offset(1, 1, 1)), red, .86f, 1.1f-red, 1f);
        buffers.endBatch(RenderType.lines());
        pose.popPose();
    }
}
