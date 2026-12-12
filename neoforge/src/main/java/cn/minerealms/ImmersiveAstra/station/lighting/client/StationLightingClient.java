package cn.minerealms.ImmersiveAstra.station.lighting.client;


import cn.minerealms.ImmersiveAstra.station.lighting.FixtureBlock;
import cn.minerealms.ImmersiveAstra.station.lighting.FixtureEntity;
import cn.minerealms.ImmersiveAstra.station.lighting.LightSelection;
import cn.minerealms.ImmersiveAstra.station.lighting.StationLighting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT)
public final class StationLightingClient {
    private StationLightingClient() {}

    @SubscribeEvent
    public static void setup(RegisterMenuScreensEvent event) {
        event.register(StationLighting.DIMMER_MENU.get(), DimmerScreen::new);
    }

    @SubscribeEvent
    public static void blockColors(RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, index) -> {
            if (index != 0) return -1;
            int color = level != null && pos != null && level.getBlockEntity(pos) instanceof FixtureEntity fixture
                    ? fixture.color() : FixtureEntity.DEFAULT_COLOR;
            int stage = state.getValue(FixtureBlock.LEVEL);
            if (stage == 0 || stage == 4) return color | 0xff000000;
            int gain = 48 + stage * 13;
            return 0xff000000 | (((color >> 16 & 255) * gain / 100) << 16)
                    | (((color >> 8 & 255) * gain / 100) << 8)
                    | ((color & 255) * gain / 100);
        }, StationLighting.PANEL.get(), StationLighting.INDUSTRIAL.get(), StationLighting.DECK.get(),
                StationLighting.STRIP_2.get(), StationLighting.STRIP_3.get(), StationLighting.STRIP_4.get());
    }

    @SubscribeEvent
    public static void itemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, index) -> index == 0 ? FixtureEntity.DEFAULT_COLOR | 0xff000000 : -1,
                StationLighting.PANEL_ITEM.get(), StationLighting.INDUSTRIAL_ITEM.get(), StationLighting.DECK_ITEM.get(),
                StationLighting.STRIP_2_ITEM.get(), StationLighting.STRIP_3_ITEM.get(), StationLighting.STRIP_4_ITEM.get());
    }

    @EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT)
    public static final class Outline {
        @SubscribeEvent
        public static void render(RenderLevelStageEvent event) {
            if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null || mc.options.hideGui) return;
            var stack = mc.player.getMainHandItem();
            if (!stack.is(StationLighting.DIMMER.get())) stack = mc.player.getOffhandItem();
            if (!stack.is(StationLighting.DIMMER.get())) return;
            var selection = LightSelection.read(stack);
            if (selection == null || !selection.bounded()
                    || !mc.level.dimension().location().equals(selection.dimension())) return;

            var eye = event.getCamera().getPosition();
            var pose = event.getPoseStack();
            var buffers = mc.renderBuffers().bufferSource();
            pose.pushPose();
            pose.translate(-eye.x, -eye.y, -eye.z);
            var a = selection.minimum();
            var b = selection.maximum();
            LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()),
                    new AABB(a.getX(), a.getY(), a.getZ(), b.getX() + 1, b.getY() + 1, b.getZ() + 1)
                            .inflate(0.005), 0.4F, 0.92F, 0.86F, 0.9F);
            pose.popPose();
            buffers.endBatch(RenderType.lines());
        }
    }
}
