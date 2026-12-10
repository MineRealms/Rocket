package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.elevator.ElevatorMeshSolids;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Player.class, remap = false)
abstract class ElevatorSneakMixin {
    @Group(name = "elevatorSupport", min = 1)
    @Redirect(method = {"maybeBackOffFromEdge", "isAboveGround"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;noCollision(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Z"), require = 0)
    private boolean astra$devSupport(Level level, Entity entity, AABB projected) {
        return astra$unsupported(level, entity, projected);
    }

    @Group(name = "elevatorSupport", min = 1)
    @Redirect(method = {"m_5763_", "m_36386_"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;m_45756_(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Z"), require = 0)
    private boolean astra$srgSupport(Level level, Entity entity, AABB projected) {
        return astra$unsupported(level, entity, projected);
    }

    @Unique
    private static boolean astra$unsupported(Level level, Entity entity, AABB projected) {
        double step = entity.getBoundingBox().minY - projected.minY;
        return level.noCollision(entity, projected)
                && !ElevatorMeshSolids.supportsFootprint(level, projected.move(0, step, 0), Math.max(0, step));
    }
}
