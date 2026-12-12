package cn.minerealms.ImmersiveAstra.dimension;

import net.minecraft.world.entity.Entity;

public interface EntityGravityState {
    boolean astra$explicitNoGravity();

    static boolean explicitNoGravity(Entity entity) {
        return ((EntityGravityState) entity).astra$explicitNoGravity();
    }
}
