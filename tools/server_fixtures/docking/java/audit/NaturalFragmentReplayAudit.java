package cn.minerealms.ImmersiveAstra.belt.asteroid;

import cn.minerealms.ImmersiveAstra.expedition.BeltRegions;
import net.minecraft.server.level.ServerLevel;

public final class NaturalFragmentReplayAudit {
    private NaturalFragmentReplayAudit() {}

    public static void run(ServerLevel level, DebrisWork.Detachment fragment) {
        var origin = fragment.body();
        var rock = BeltRegions.chunk(level, origin.getX(), origin.getZ()).stream()
                .filter(r -> r.x() == origin.getX() && r.y() == origin.getY() && r.z() == origin.getZ())
                .findFirst().orElseThrow();
        // Reproduce a journal that is newer than the source's saved edit state.
        var stale = new Asteroids.World(() -> {});
        var body = stale.shape(rock);
        var offsets = fragment.offsets().stream().map(p -> fragment.anchor().offset(p).subtract(origin)).toList();
        require(offsets.stream().allMatch(p -> body.material(p.getX(), p.getY(), p.getZ()) != 0),
                "stale source still has all fragment cells");
        int rockMaterial = body.material(0, 0, 0);
        DebrisWork.replay(level, stale);
        require(offsets.stream().allMatch(p -> body.material(p.getX(), p.getY(), p.getZ()) == 0),
                "durable reservation replay cuts the stale source");
        require(body.material(0, 0, 0) == rockMaterial, "replay preserves the mother body");
        int version = body.edits.version;
        DebrisWork.replay(level, stale);
        require(stale.shape(rock).edits.version == version, "repeat replay is idempotent");
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError("Natural fragment: " + message);
    }
}
