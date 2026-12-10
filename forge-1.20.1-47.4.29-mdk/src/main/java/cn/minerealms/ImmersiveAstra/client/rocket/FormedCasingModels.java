package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.launch.SiteMasks;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ChunkRenderTypeSet;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.List;

@Mod.EventBusSubscriber(modid=ExampleMod.MODID,bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class FormedCasingModels {
    private static final ModelProperty<Boolean> HIDDEN=new ModelProperty<>();
    private FormedCasingModels() {}
    @SubscribeEvent public static void models(ModelEvent.ModifyBakingResult event) {
        event.getModels().replaceAll((id,model) -> {
            if (id.getNamespace().equals("gtceu") && id.getPath().equals("solid_machine_casing")) return new Mask(model, false);
            if (id.getNamespace().equals(ExampleMod.MODID) && switch (id.getPath()) {
                case "telemetry_shell", "telemetry_glass", "telemetry_light", "telemetry_desk", "telemetry_wall_display", "telemetry_rack" -> true;
                default -> false;
            }) return new Mask(model, true);
            return model;
        });
    }
    private static final class Mask extends BakedModelWrapper<BakedModel> {
        private final boolean telemetry;
        Mask(BakedModel model, boolean telemetry) { super(model); this.telemetry = telemetry; }
        @Override public ModelData getModelData(BlockAndTintGetter level,BlockPos pos,BlockState state,ModelData data) {
            boolean hidden = telemetry ? TelemetryCenterPresentation.hidden(level,pos,state) : SiteMasks.hidden(level,pos,state);
            return super.getModelData(level,pos,state,data).derive().with(HIDDEN,hidden).build();
        }
        @Override public List<BakedQuad> getQuads(BlockState state,Direction face,RandomSource random,ModelData data,RenderType type) {
            return Boolean.TRUE.equals(data.get(HIDDEN))?List.of():super.getQuads(state,face,random,data,type);
        }
        @Override public ChunkRenderTypeSet getRenderTypes(BlockState state,RandomSource random,ModelData data) {
            return Boolean.TRUE.equals(data.get(HIDDEN))?ChunkRenderTypeSet.none():super.getRenderTypes(state,random,data);
        }
    }
}
