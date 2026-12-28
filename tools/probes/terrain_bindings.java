// Run in a test world, outside capture. The local 1 km map refills over the next 64 ticks.
var reply = new java.util.concurrent.CompletableFuture<String>();
Runnable check = () -> {
    try {
        var report = new com.google.gson.JsonObject();
        var tests = new com.google.gson.JsonArray();
        report.addProperty("shaders", cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge.isActive());
        report.add("checks", tests);
        int originalUnit = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL13.GL_ACTIVE_TEXTURE);
        var dirty = cn.minerealms.ImmersiveAstra.client.render.WorldTerrainAtlas.class.getDeclaredField("dirty");
        dirty.setAccessible(true);
        boolean valid = true;
        for (int slot : new int[]{0, 3}) {
            int unit = org.lwjgl.opengl.GL13.GL_TEXTURE0 + slot;
            com.mojang.blaze3d.systems.RenderSystem.activeTexture(unit);
            int original = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_TEXTURE_BINDING_2D);
            int sentinel = com.mojang.blaze3d.platform.GlStateManager._genTexture();
            try {
                for (String operation : new String[]{"world-init", "world-refresh", "local-init"}) {
                    com.mojang.blaze3d.systems.RenderSystem.activeTexture(unit);
                    com.mojang.blaze3d.systems.RenderSystem.bindTexture(sentinel);
                    int before = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_TEXTURE_BINDING_2D);
                    int map;
                    if (operation.equals("local-init")) {
                        cn.minerealms.ImmersiveAstra.client.render.OrbitalTerrainRenderer.invalidateTerrain();
                        map = cn.minerealms.ImmersiveAstra.client.render.OrbitalTerrainRenderer.terrainTexture();
                    } else {
                        if (operation.equals("world-init"))
                            cn.minerealms.ImmersiveAstra.client.render.WorldTerrainAtlas.invalidate();
                        else dirty.setBoolean(null, true); // Exercise a late tile without changing any terrain data.
                        map = cn.minerealms.ImmersiveAstra.client.render.WorldTerrainAtlas.textureId();
                    }
                    int active = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL13.GL_ACTIVE_TEXTURE);
                    int after = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_TEXTURE_BINDING_2D);
                    var test = new com.google.gson.JsonObject();
                    test.addProperty("operation", operation);
                    test.addProperty("slot", slot);
                    test.addProperty("afterSlot", active - org.lwjgl.opengl.GL13.GL_TEXTURE0);
                    test.addProperty("before", before);
                    test.addProperty("after", after);
                    test.addProperty("map", map);
                    tests.add(test);
                    valid &= before == sentinel && active == unit && after == sentinel && map != sentinel
                            && org.lwjgl.opengl.GL11.glIsTexture(map) && !dirty.getBoolean(null);
                }
            } finally {
                com.mojang.blaze3d.systems.RenderSystem.activeTexture(unit);
                com.mojang.blaze3d.systems.RenderSystem.bindTexture(org.lwjgl.opengl.GL11.glIsTexture(original) ? original : 0);
                com.mojang.blaze3d.platform.GlStateManager._deleteTexture(sentinel);
                com.mojang.blaze3d.systems.RenderSystem.activeTexture(originalUnit);
            }
        }
        report.addProperty("result", valid ? "PASS" : "FAIL");
        reply.complete(report.toString());
    } catch (Throwable error) {
        reply.completeExceptionally(error);
    }
};
if (com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread()) check.run();
else com.mojang.blaze3d.systems.RenderSystem.recordRenderCall(check::run);
return reply.get(20, java.util.concurrent.TimeUnit.SECONDS);
