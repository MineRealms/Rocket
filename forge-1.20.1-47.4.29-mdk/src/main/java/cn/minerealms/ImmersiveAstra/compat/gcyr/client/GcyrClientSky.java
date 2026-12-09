package cn.minerealms.ImmersiveAstra.compat.gcyr.client;

import argent_matter.gcyr.client.dimension.ClientModSkies;
import cn.minerealms.ImmersiveAstra.platform.forge.IntegrationService;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** GCYR also reads its own map directly. Preserve entries for unselected worlds and disconnects. */
public final class GcyrClientSky implements Runnable {
    private static final Map<ResourceLocation, DimensionSpecialEffects> ORIGINALS = new HashMap<>();
    private static final Set<ResourceLocation> HIDDEN = new HashSet<>();

    @Override public void run() {
        var snapshot = IntegrationService.clientSnapshot();
        Set<ResourceLocation> selected = new HashSet<>();
        if (snapshot != null && snapshot.profile().earthVisuals()) {
            snapshot.catalog().bindings().stream().filter(binding -> binding.provider().equals("gcyr")
                    && (!binding.surface() && binding.earthVisuals()
                    || binding.surface() && binding.body().id().toString().equals("immersiveastra:moon")))
                    .forEach(binding -> selected.add(binding.dimension().location()));
        }
        for (ResourceLocation id : Set.copyOf(HIDDEN)) {
            if (!selected.contains(id)) {
                DimensionSpecialEffects original = ORIGINALS.remove(id);
                if (original != null) ClientModSkies.DIMENSION_SPECIAL_EFFECTS.putIfAbsent(id, original);
                HIDDEN.remove(id);
            }
        }
        for (ResourceLocation id : selected) {
            DimensionSpecialEffects current = ClientModSkies.DIMENSION_SPECIAL_EFFECTS.remove(id);
            if (current != null) ORIGINALS.put(id, current);
            HIDDEN.add(id);
        }
    }
}
