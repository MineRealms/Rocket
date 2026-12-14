package cn.minerealms.ImmersiveAstra.core.feature;

import net.minecraft.nbt.CompoundTag;

public record IntegrationProfile(String backend, boolean replaceRockets, boolean cabinEnvironment,
                                  boolean earthVisuals) {
    public IntegrationProfile {
        if (!backend.equals("builtin") && !backend.equals("gcyr"))
            throw new IllegalArgumentException("Unsupported planet backend: " + backend);
        if (!backend.equals("gcyr") && (replaceRockets || cabinEnvironment))
            throw new IllegalArgumentException("Backend features require their provider");
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Backend", backend);
        tag.putBoolean("ReplaceRockets", replaceRockets);
        tag.putBoolean("CabinEnvironment", cabinEnvironment);
        tag.putBoolean("EarthVisuals", earthVisuals);
        return tag;
    }

    public static IntegrationProfile load(CompoundTag tag) {
        return new IntegrationProfile(tag.getString("Backend"), tag.getBoolean("ReplaceRockets"),
                tag.getBoolean("CabinEnvironment"), tag.getBoolean("EarthVisuals"));
    }
}
