package cn.minerealms.ImmersiveAstra.mixin.client;

import cn.minerealms.ImmersiveAstra.client.render.StationHatchFinish;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.client.model.TextureOverrideModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Pseudo
@Mixin(targets = "com.gregtechceu.gtceu.client.model.machine.MachineModel", remap = false)
abstract class StationHatchModelMixin {
    @Inject(method = "renderMachine", at = @At("RETURN"), cancellable = true, remap = false)
    private void astra$useWallFinish(MetaMachine machine, BlockAndTintGetter level, BlockPos pos, BlockState state,
                                     Direction side, RandomSource random, ModelData data, RenderType layer,
                                     CallbackInfoReturnable<List<BakedQuad>> result) {
        if (level == null || pos == null || result.getReturnValue().isEmpty()) return;
        BlockState finish = StationHatchFinish.find(level, pos, machine);
        boolean separatedFromShell = astra$overlapsShell(machine, level, pos);
        if (finish == null && !separatedFromShell) return;
        if (finish == null) {
            result.setReturnValue(result.getReturnValue().stream().map(StationHatchFinish::offsetFace).toList());
            return;
        }
        var model = Minecraft.getInstance().getBlockRenderer().getBlockModel(finish);
        var finishData = model.getModelData(level, pos, finish, ModelData.EMPTY);
        var sprites = new EnumMap<Direction, TextureAtlasSprite>(Direction.class);
        var quads = new ArrayList<BakedQuad>();
        for (var quad : result.getReturnValue()) {
            if (!quad.getSprite().contents().name().getPath().startsWith("block/casings/voltage/")) {
                quads.add(quad);
                continue;
            }
            var texture = sprites.computeIfAbsent(quad.getDirection(), face -> model
                    .getQuads(finish, face, RandomSource.create(0), finishData, null).stream()
                    .findFirst().map(BakedQuad::getSprite).orElseGet(() -> model.getParticleIcon(finishData)));
            quads.addAll(TextureOverrideModel.retextureQuads(List.of(quad),
                    Map.of("side", texture, "top", texture, "bottom", texture)));
        }
        result.setReturnValue(separatedFromShell ? quads.stream().map(StationHatchFinish::offsetFace).toList() : quads);
    }

    @org.spongepowered.asm.mixin.Unique
    private static boolean astra$overlapsShell(MetaMachine machine, BlockAndTintGetter level, BlockPos pos) {
        if (!(machine instanceof com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart part)) return false;
        if (cn.minerealms.ImmersiveAstra.launch.SiteMasks.covers(level, pos)
                || cn.minerealms.ImmersiveAstra.client.rocket.TelemetryCenterPresentation.covers(level, pos)) return true;
        if (!cn.minerealms.ImmersiveAstra.launch.LaunchMeshes.available()) return false;
        return part.getControllers().stream().anyMatch(controller ->
                controller instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorTerminalMachine
                        || controller instanceof cn.minerealms.ImmersiveAstra.elevator.HeavyElevatorModuleMachine);
    }
}
