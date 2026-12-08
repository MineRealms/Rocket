package cn.minerealms.ImmersiveAstra.core.feature;

import cn.minerealms.ImmersiveAstra.core.body.BodyCatalog;
import net.minecraft.nbt.CompoundTag;

import java.util.Objects;
import java.util.UUID;

public record IntegrationSnapshot(UUID epoch, long revision, double threshold,
                                   IntegrationProfile profile, BodyCatalog catalog, String diagnostic) {
    public static final int SCHEMA = 1;

    public IntegrationSnapshot {
        Objects.requireNonNull(epoch);
        Objects.requireNonNull(profile);
        Objects.requireNonNull(catalog);
        if (revision < 1 || !Double.isFinite(threshold) || threshold < 384 || threshold > 16384
                || diagnostic == null || diagnostic.length() > 2048)
            throw new IllegalArgumentException("Invalid integration snapshot");
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Schema", SCHEMA);
        tag.putUUID("Epoch", epoch);
        tag.putLong("Revision", revision);
        tag.putDouble("Threshold", threshold);
        tag.put("Profile", profile.save());
        tag.put("Catalog", catalog.save());
        tag.putString("Hash", catalog.hash());
        tag.putString("Diagnostic", diagnostic);
        return tag;
    }

    public static IntegrationSnapshot load(CompoundTag tag) {
        if (tag.getInt("Schema") != SCHEMA) throw new IllegalArgumentException("Unsupported integration schema");
        BodyCatalog catalog = BodyCatalog.load(tag.getCompound("Catalog"));
        if (!catalog.hash().equals(tag.getString("Hash"))) throw new IllegalArgumentException("Catalog hash mismatch");
        return new IntegrationSnapshot(tag.getUUID("Epoch"), tag.getLong("Revision"), tag.getDouble("Threshold"),
                IntegrationProfile.load(tag.getCompound("Profile")), catalog, tag.getString("Diagnostic"));
    }
}
