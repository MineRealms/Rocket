package cn.minerealms.ImmersiveAstra.station.interior;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

/** The chassis is baked with the chunk. Only the live readout needs a renderer. */
public final class TerminalRenderer implements BlockEntityRenderer<TerminalEntity> {
    private final Font font;

    public TerminalRenderer(BlockEntityRendererProvider.Context context) {
        font = context.getFont();
    }

    @Override public int getViewDistance() { return 20; }

    @Override public void render(TerminalEntity terminal, float partialTick, PoseStack pose,
                                 MultiBufferSource buffers, int light, int overlay) {
        var state = terminal.getBlockState();
        if (!(state.getBlock() instanceof InteriorTerminal) || state.getValue(InteriorTerminal.KIND) == 6) return;
        pose.pushPose();
        pose.translate(.5, 13.6 / 16, .5);
        pose.mulPose(Axis.YP.rotationDegrees(-state.getValue(InteriorTerminal.FACING).toYRot()));
        // Screen spans x=2..14, y=8.5..14.25 at depth 4 in the south-facing model.
        pose.translate(-5.45 / 16, 0, -3.96 / 16);
        boolean online = terminal.online();
        for (int row = 0; row < 3; row++) {
            String value = terminal.line(row);
            if (value == null || value.isEmpty()) continue;
            float scale = Math.min(.009f, .68f / Math.max(1, font.width(value)));
            int color = online ? (row == 0 ? 0xff68f2ee : 0xffe5f7ff) : 0xffffae67;
            pose.pushPose();
            pose.translate(0, -row * .101, 0);
            pose.scale(scale, -scale, scale);
            font.drawInBatch(value, 0, 0, color, false, pose.last().pose(), buffers,
                    Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
        pose.popPose();
    }
}
