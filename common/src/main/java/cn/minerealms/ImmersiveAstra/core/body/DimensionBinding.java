package cn.minerealms.ImmersiveAstra.core.body;

import cn.minerealms.ImmersiveAstra.dimension.FlightEnvironment;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import java.util.Objects;

public record DimensionBinding(String provider, BodyDefinition body, ResourceKey<Level> dimension,
                               ResourceKey<Level> counterpart, boolean surface, boolean legacy,
                               double orbitEntryY, double minimumBoundaryY, boolean earthVisuals) {
    public DimensionBinding {
        if (provider == null || !provider.matches("[a-z0-9_.-]{1,64}"))
            throw new IllegalArgumentException("Invalid provider id");
        Objects.requireNonNull(body);
        Objects.requireNonNull(dimension);
        Objects.requireNonNull(counterpart);
        if (dimension.equals(counterpart) || !Double.isFinite(orbitEntryY)
                || !Double.isFinite(minimumBoundaryY)) throw new IllegalArgumentException("Invalid dimension binding");
    }

    public double boundary(double threshold) {
        return surface ? Math.max(threshold, minimumBoundaryY) : orbitEntryY;
    }

    public FlightEnvironment environment() {
        return new FlightEnvironment(dimension, surface, !surface, surface ? body.gravity() : 0,
                body.radius(), body.mu(), surface && body.atmosphere(), dimension.location());
    }

    public String identity() { return provider + "/" + body.id() + "/" + (surface ? "surface" : "orbit"); }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Provider", provider);
        tag.put("Body", body.save());
        tag.putString("Dimension", dimension.location().toString());
        tag.putString("Counterpart", counterpart.location().toString());
        tag.putBoolean("Surface", surface);
        tag.putBoolean("Legacy", legacy);
        tag.putDouble("OrbitEntryY", orbitEntryY);
        tag.putDouble("MinimumBoundaryY", minimumBoundaryY);
        tag.putBoolean("EarthVisuals", earthVisuals);
        return tag;
    }

    public static DimensionBinding load(CompoundTag tag) {
        return new DimensionBinding(tag.getString("Provider"), BodyDefinition.load(tag.getCompound("Body")),
                dimension(tag.getString("Dimension")), dimension(tag.getString("Counterpart")),
                tag.getBoolean("Surface"), tag.getBoolean("Legacy"), tag.getDouble("OrbitEntryY"),
                tag.getDouble("MinimumBoundaryY"), tag.getBoolean("EarthVisuals"));
    }

    private static ResourceKey<Level> dimension(String value) {
        ResourceLocation id = ResourceLocation.tryParse(value);
        if (id == null) throw new IllegalArgumentException("Invalid dimension id: " + value);
        return ResourceKey.create(Registries.DIMENSION, id);
    }
}
