package cn.minerealms.ImmersiveAstra.fauna;

import cn.minerealms.ImmersiveAstra.Astra;
import java.util.Locale;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = Astra.MOD_ID, value = Dist.CLIENT)
public final class OuterRenderer extends MobRenderer<OuterMob, OuterModel> {
    private final ResourceLocation skin;

    private OuterRenderer(EntityRendererProvider.Context context, OuterKind kind) {
        super(context, new OuterModel(kind), switch (kind) {
            case LEVIATHAN -> .94f;
            case GRAZER, RELIC -> .53f;
            case ARTISAN -> .36f;
            default -> .25f;
        });
        skin = ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID,
                "textures/entity/outer/" + kind.name().toLowerCase(Locale.ROOT) + ".png");
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        for (var kind : OuterKind.values()) {
            event.registerEntityRenderer(OuterLife.type(kind), context -> new OuterRenderer(context, kind));
        }
    }

    @Override public ResourceLocation getTextureLocation(OuterMob mob) { return skin; }
}
