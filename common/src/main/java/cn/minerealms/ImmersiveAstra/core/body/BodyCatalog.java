package cn.minerealms.ImmersiveAstra.core.body;

import cn.minerealms.ImmersiveAstra.dimension.FlightEnvironment;
import cn.minerealms.ImmersiveAstra.dimension.FlightRoute;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

/** An immutable, provider-neutral view. Providers are never called by render or flight ticks. */
public final class BodyCatalog {
    public static final int MAX_BINDINGS = 512;
    private final List<DimensionBinding> bindings;
    private final String hash;

    public BodyCatalog(List<DimensionBinding> entries) {
        if (entries.size() > MAX_BINDINGS) throw new IllegalArgumentException("Too many dimension bindings");
        bindings = List.copyOf(entries);
        var identities = new HashSet<String>();
        var dimensions = new HashSet<String>();
        for (DimensionBinding entry : bindings) {
            if (!identities.add(entry.identity()) || !dimensions.add(entry.provider() + "/" + entry.dimension().location()))
                throw new IllegalArgumentException("Duplicate binding: " + entry.identity());
        }
        for (DimensionBinding entry : bindings) {
            DimensionBinding other = binding(entry.counterpart(), entry.provider());
            if (other == null || !other.counterpart().equals(entry.dimension())
                    || other.surface() == entry.surface() || !other.body().equals(entry.body()))
                throw new IllegalArgumentException("Unpaired binding: " + entry.identity());
        }
        hash = fingerprint();
    }

    public List<DimensionBinding> bindings() { return bindings; }
    public String hash() { return hash; }

    public DimensionBinding binding(ResourceKey<Level> dimension) {
        return bindings.stream().filter(entry -> entry.dimension().equals(dimension)).findFirst().orElse(null);
    }

    public DimensionBinding binding(ResourceKey<Level> dimension, String provider) {
        return bindings.stream().filter(entry -> entry.provider().equals(provider)
                && entry.dimension().equals(dimension)).findFirst().orElse(null);
    }

    public FlightEnvironment environment(ResourceKey<Level> dimension) {
        DimensionBinding entry = binding(dimension);
        return entry == null ? null : entry.environment();
    }

    public FlightRoute route(ResourceKey<Level> source, double threshold) {
        DimensionBinding from = binding(source);
        if (from == null) return null;
        if (from.legacy()) return FlightRoute.legacy(threshold, source);
        return route(from, binding(from.counterpart(), from.provider()), threshold);
    }

    public FlightRoute route(ResourceKey<Level> source, ResourceKey<Level> requestedTarget, double threshold) {
        if (source == null) return null;
        if (requestedTarget == null) return route(source, threshold);
        DimensionBinding first = binding(source);
        if (first != null && first.legacy() && first.counterpart().equals(requestedTarget))
            return FlightRoute.legacy(threshold, source);
        // An explicit backend target selects its binding even when Overworld also has a builtin route.
        for (DimensionBinding target : bindings) {
            if (target.legacy() || !target.dimension().equals(requestedTarget)) continue;
            DimensionBinding from = binding(source, target.provider());
            if (from == null) continue;
            if (source.equals(requestedTarget)) target = binding(from.counterpart(), from.provider());
            else if (from.surface() && target.surface()) target = binding(target.counterpart(), target.provider());
            return route(from, target, threshold);
        }
        return null;
    }

    private FlightRoute route(DimensionBinding from, DimensionBinding target, double threshold) {
        if (target == null) return null;
        return new FlightRoute(from.dimension(), target.dimension(), from.boundary(threshold),
                target.orbitEntryY(), from.environment(), target.environment(),
                from.surface() || !target.surface(), false);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag entries = new ListTag();
        bindings.forEach(entry -> entries.add(entry.save()));
        tag.put("Bindings", entries);
        return tag;
    }

    public static BodyCatalog load(CompoundTag tag) {
        ListTag entries = tag.getList("Bindings", Tag.TAG_COMPOUND);
        if (entries.size() > MAX_BINDINGS) throw new IllegalArgumentException("Too many bindings in snapshot");
        return new BodyCatalog(entries.stream().map(entry -> DimensionBinding.load((CompoundTag) entry)).toList());
    }

    public void checkExistingBindings(BodyCatalog previous) {
        for (DimensionBinding old : previous.bindings) {
            DimensionBinding entry = bindings.stream()
                    .filter(candidate -> candidate.identity().equals(old.identity())).findFirst().orElse(null);
            if (entry == null || !old.dimension().equals(entry.dimension()) || !old.counterpart().equals(entry.counterpart())
                    || old.legacy() != entry.legacy() || old.orbitEntryY() != entry.orbitEntryY()
                    || old.minimumBoundaryY() != entry.minimumBoundaryY())
                throw new IllegalStateException("Binding migration required: " + old.identity());
        }
    }

    private String fingerprint() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            // Fixed field order avoids depending on CompoundTag's map iteration order.
            for (DimensionBinding entry : bindings) {
                BodyDefinition body = entry.body();
                List<?> fields = List.of(entry.identity(), entry.dimension().location(), entry.counterpart().location(),
                        entry.legacy(), entry.orbitEntryY(), entry.minimumBoundaryY(), entry.earthVisuals(),
                        body.radius(), body.mu(), body.gravity(), body.atmosphere(), body.oxygen(),
                        body.temperature(), body.estimatedOrbitParameters());
                for (Object field : fields) {
                    digest.update(Objects.toString(field).getBytes(StandardCharsets.UTF_8));
                    digest.update((byte) 0);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
}
