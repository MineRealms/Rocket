package cn.minerealms.ImmersiveAstra.shipyard.shared;

import cn.minerealms.ImmersiveAstra.freight.OrbitalFerry;
import net.minecraft.world.phys.Vec3;

/** Same camera on both sides of the orbital handoff. No aperture or screen overlay. */
public final class FerryWindow {
    private FerryWindow() {}
    public static Vec3 chase(net.minecraft.world.entity.Entity player, OrbitalFerry ferry, boolean mirrored, float partial) {
        var center=ferry.getPosition(partial).add(0,3.25,0);
        var direction=player.getViewVector(partial).scale(mirrored?-1:1);
        var wanted=center.subtract(direction.scale(13));
        var hit=player.level().clip(new net.minecraft.world.level.ClipContext(center,wanted,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,player));
        return hit.getType()==net.minecraft.world.phys.HitResult.Type.MISS?wanted:hit.getLocation().add(direction.scale(.3));
    }
}
