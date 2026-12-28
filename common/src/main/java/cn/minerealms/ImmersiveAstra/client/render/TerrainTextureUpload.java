package cn.minerealms.ImmersiveAstra.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.opengl.GL11;

/** DynamicTexture allocates and uploads on the caller's active texture unit. */
final class TerrainTextureUpload {
    private TerrainTextureUpload() {}

    static void preservingBinding(Runnable update) {
        // Iris/Oculus may already have bound a scene buffer when it asks for a map ID.
        // Its supplier runs before the map's own sampler unit is selected.
        int unit = GlStateManager._getActiveTexture();
        int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            update.run();
        } finally {
            RenderSystem.activeTexture(unit);
            RenderSystem.bindTexture(previous);
        }
    }
}
