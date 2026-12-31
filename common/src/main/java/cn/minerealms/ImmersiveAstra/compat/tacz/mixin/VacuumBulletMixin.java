package cn.minerealms.ImmersiveAstra.compat.tacz.mixin;

import cn.minerealms.ImmersiveAstra.compat.tacz.VacuumProjectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

/** The bullet sends both values to clients when it spawns, so they only need setting once on the server. */
@Pseudo
@Mixin(targets = "com.tacz.guns.entity.EntityKineticBullet", remap = false)
abstract class VacuumBulletMixin implements VacuumProjectile {
    @Shadow private float friction;
    @Shadow private float gravity;

    @Override public void ia$vacuum(boolean weightless) {
        friction *= .01f;
        if (weightless) gravity = 0;
    }
}
