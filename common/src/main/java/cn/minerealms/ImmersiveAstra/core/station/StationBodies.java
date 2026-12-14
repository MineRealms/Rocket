package cn.minerealms.ImmersiveAstra.core.station;

import cn.minerealms.ImmersiveAstra.core.body.DimensionBinding;

import java.util.Set;
import java.util.regex.Pattern;

/** Persistent logical orbit keys. The station's physical dimension is selected independently. */
public final class StationBodies {
    public static final String EARTH = "earth";
    public static final String ALFHEIM = "pollution:alfheim";
    private static final Pattern ALFHEIM_KEY = Pattern.compile("(^|[:/])(?:alfheim|alfheim_orbit|orbit_alfheim)(?:$|/)");
    private static final Pattern LEGACY_KEY = Pattern.compile("[a-z0-9][a-z0-9_.-]{0,63}");
    private static final Pattern QUALIFIED_KEY = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final Set<String> GCYR_LEGACY = Set.of("mercury", "venus", "proxima_centauri_b", "asteroid_belt",
            "ceres", "jupiter_orbit", "io", "europa", "ganymede", "saturn_rings", "enceladus", "titan", "pluto", "barnarda_c");

    private StationBodies() {}

    public static boolean valid(String body) {
        return body != null && !isAlfheim(body) && (LEGACY_KEY.matcher(body).matches()
                || body.length() <= 128 && QUALIFIED_KEY.matcher(body).matches());
    }

    public static boolean isAlfheim(String key) {
        return key != null && ALFHEIM_KEY.matcher(key).find();
    }

    public static String of(DimensionBinding binding) {
        if (binding == null || isAlfheim(binding.dimension().location().toString())
                || isAlfheim(binding.counterpart().location().toString())) return null;
        var id = binding.body().id().location();
        String path = id.getPath();
        if (isAlfheim(path)) return null;
        boolean shortKey = id.getNamespace().equals("immersiveastra")
                || id.getNamespace().equals("gcyr") && GCYR_LEGACY.contains(path);
        return shortKey && LEGACY_KEY.matcher(path).matches() ? path : valid(id.toString()) ? id.toString() : null;
    }
}
