package cn.minerealms.ImmersiveAstra.core.body;

import net.minecraft.nbt.CompoundTag;

import java.util.Objects;

public record BodyDefinition(BodyId id, double radius, double mu, double gravity,
                             boolean atmosphere, boolean oxygen, double temperature,
                             boolean estimatedOrbitParameters) {
    public BodyDefinition {
        Objects.requireNonNull(id);
        if (!Double.isFinite(radius) || radius <= 0 || !Double.isFinite(mu) || mu <= 0
                || !Double.isFinite(gravity) || gravity < 0
                || !Double.isFinite(temperature) || temperature < 0)
            throw new IllegalArgumentException("Invalid physical parameters for " + id);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Id", id.toString());
        tag.putDouble("Radius", radius);
        tag.putDouble("Mu", mu);
        tag.putDouble("Gravity", gravity);
        tag.putBoolean("Atmosphere", atmosphere);
        tag.putBoolean("Oxygen", oxygen);
        tag.putDouble("Temperature", temperature);
        tag.putBoolean("Estimated", estimatedOrbitParameters);
        return tag;
    }

    public static BodyDefinition load(CompoundTag tag) {
        return new BodyDefinition(BodyId.of(tag.getString("Id")), tag.getDouble("Radius"),
                tag.getDouble("Mu"), tag.getDouble("Gravity"), tag.getBoolean("Atmosphere"),
                tag.getBoolean("Oxygen"), tag.getDouble("Temperature"), tag.getBoolean("Estimated"));
    }
}
