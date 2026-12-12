package cn.minerealms.ImmersiveAstra.client.rocket;

import net.minecraft.world.entity.Entity;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

final class SiteControlRenderer<T extends Entity> extends EntityRenderer<T> {
    SiteControlRenderer(EntityRendererProvider.Context context) { super(context); }
    @Override public ResourceLocation getTextureLocation(T entity) { return RocketRenderer.WHITE; }
}
