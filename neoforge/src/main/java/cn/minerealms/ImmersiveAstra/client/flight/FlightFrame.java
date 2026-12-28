package cn.minerealms.ImmersiveAstra.client.flight;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.opengl.GL30;

/**
 * setLevel pumps a frame with no world while changing the client level. Keep just its
 * predecessor's colour on the GPU until the first positioned world render. The vanilla
 * screen still ticks, blocks input and decides when the destination is ready.
 */
final class FlightFrame {
    private final ResourceLocation destination;
    private final long started = System.nanoTime();
    private TextureTarget previous;
    private boolean positioned;
    private boolean live;

    FlightFrame(ResourceLocation destination) {
        this.destination = destination;
        var mc = Minecraft.getInstance();
        var main = mc.getMainRenderTarget();
        if (mc.screen != null || mc.getOverlay() != null || main.width <= 0 || main.height <= 0) return;
        try {
            previous = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
            copy(main, previous);
        } catch (RuntimeException unavailable) {
            close();
            com.mojang.logging.LogUtils.getLogger().warn("Could not preserve the flight framebuffer", unavailable);
        } finally {
            main.bindWrite(true);
        }
    }

    private static void copy(RenderTarget from, RenderTarget to) {
        int read = GL30.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int draw = GL30.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        boolean scissor = GL30.glIsEnabled(GL30.GL_SCISSOR_TEST);
        try {
            if (scissor) GL30.glDisable(GL30.GL_SCISSOR_TEST);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from.frameBufferId);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, to.frameBufferId);
            GL30.glBlitFramebuffer(0, 0, from.viewWidth, from.viewHeight, 0, 0, to.viewWidth, to.viewHeight,
                    GL30.GL_COLOR_BUFFER_BIT, GL30.GL_NEAREST);
        } finally {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            if (scissor) GL30.glEnable(GL30.GL_SCISSOR_TEST);
        }
    }

    void positioned() { positioned = true; }
    void beginFrame() { live = false; }

    void rendered(RenderLevelStageEvent event) {
        var level = Minecraft.getInstance().level;
        if (positioned && event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL && level != null
                && destination.equals(level.dimension().location())) live = true;
    }

    boolean expired() {
        var mc = Minecraft.getInstance();
        return previous == null || System.nanoTime() - started > 4_000_000_000L
                || positioned && !(mc.screen instanceof ReceivingLevelScreen);
    }

    void present(ScreenEvent.Render.Pre event) {
        // setLevel pumps a temporary screen. startWaitingForNewLevel installs
        // another one for the same respawn. Bound them by route, not object identity.
        if (expired() || !(event.getScreen() instanceof ReceivingLevelScreen)) return;
        var level = Minecraft.getInstance().level;
        if (positioned && (level == null || !destination.equals(level.dimension().location()))) return;
        if (!live) {
            event.getGuiGraphics().flush();
            copy(previous, Minecraft.getInstance().getMainRenderTarget());
        }
        event.setCanceled(true);
    }

    void close() {
        if (previous != null) previous.destroyBuffers();
        previous = null;
    }
}
