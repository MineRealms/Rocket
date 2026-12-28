package cn.minerealms.ImmersiveAstra.fauna;

import cn.minerealms.ImmersiveAstra.IA;
import java.util.Locale;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = IA.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class OuterRenderer extends MobRenderer<OuterMob, OuterModel> {
    private final ResourceLocation skin;

    private OuterRenderer(EntityRendererProvider.Context context, OuterKind kind) {
        super(context, new OuterModel(kind), switch (kind) {
            case LEVIATHAN -> .94f;
            case GRAZER, RELIC -> .53f;
            case ARTISAN -> .36f;
            default -> .25f;
        });
        skin = ResourceLocation.fromNamespaceAndPath(IA.MODID,
                "textures/entity/outer/" + kind.name().toLowerCase(Locale.ROOT) + ".png");
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        for (var kind : OuterKind.values()) {
            event.registerEntityRenderer(OuterLife.type(kind), context -> new OuterRenderer(context, kind));
        }
    }

    @Override public ResourceLocation getTextureLocation(OuterMob mob) { return skin; }
}
