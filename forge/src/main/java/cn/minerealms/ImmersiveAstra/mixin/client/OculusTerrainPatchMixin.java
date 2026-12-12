package cn.minerealms.ImmersiveAstra.mixin.client;

import cn.minerealms.ImmersiveAstra.client.flight.ClientFlightHandoff;
import cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.SodiumTerrainPipeline", remap = false)
abstract class OculusTerrainPatchMixin {
    @Unique private final Map<List<Object>, Map<?, ?>> rocket$patchedSources = new LinkedHashMap<>();
    @Unique private static Method rocket$patchMethod;

    @Redirect(method = {"lambda$patchShaders$7", "lambda$patchShaders$10", "lambda$patchShaders$13", "lambda$patchShaders$16"},
            at = @At(value = "INVOKE", target = "Lnet/irisshaders/iris/pipeline/transform/TransformPatcher;patchSodium(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Lnet/irisshaders/iris/gl/blending/AlphaTest;Lnet/irisshaders/iris/gl/state/ShaderAttributeInputs;Lit/unimi/dsi/fastutil/objects/Object2ObjectMap;)Ljava/util/Map;"),
            remap = false)
    private Map<?, ?> rocket$reusePatchedSources(String name, String vertex, String geometry, String control,
            String evaluation, String fragment, @Coerce Object alpha, @Coerce Object inputs, @Coerce Object textures) {
        boolean rocketPack = ShaderpackBridge.sharedPipelineDimension() != null;
        List<Object> key = Arrays.asList(name, vertex, geometry, control, evaluation, fragment, alpha, inputs,
                Collections.unmodifiableMap(new HashMap<>((Map<?, ?>) textures)));
        Map<?, ?> cached = rocketPack && ClientFlightHandoff.hasActiveCommit() ? rocket$patchedSources.get(key) : null;
        if (cached != null) {
            ShaderpackBridge.recordTerrainPatchReuse();
            return cached;
        }
        try {
            if (rocket$patchMethod == null) {
                rocket$patchMethod = Arrays.stream(Class.forName("net.irisshaders.iris.pipeline.transform.TransformPatcher").getMethods())
                        .filter(method -> method.getName().equals("patchSodium") && method.getParameterCount() == 9)
                        .findFirst().orElseThrow(() -> new NoSuchMethodException("Oculus patchSodium"));
            }
            Map<?, ?> result = (Map<?, ?>) rocket$patchMethod.invoke(null, name, vertex, geometry, control, evaluation, fragment, alpha, inputs, textures);
            if (rocketPack) {
                // Cache only pure source conversion; patchShaders must still initialize rendering state.
                if (rocket$patchedSources.size() >= 8 && !rocket$patchedSources.containsKey(key))
                    rocket$patchedSources.remove(rocket$patchedSources.keySet().iterator().next());
                rocket$patchedSources.put(key, Collections.unmodifiableMap(new HashMap<>(result)));
            } else rocket$patchedSources.clear();
            return result;
        } catch (InvocationTargetException error) {
            if (error.getCause() instanceof RuntimeException cause) throw cause;
            if (error.getCause() instanceof Error cause) throw cause;
            throw new IllegalStateException("Oculus terrain shader conversion failed", error.getCause());
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Oculus terrain shader API does not match this ROCKET profile", error);
        }
    }
}
