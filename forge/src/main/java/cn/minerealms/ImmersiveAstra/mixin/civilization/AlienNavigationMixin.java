package cn.minerealms.ImmersiveAstra.mixin.civilization;

import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior;
import cn.minerealms.ImmersiveAstra.storage.NpcGroundNavigation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Mob.class, remap = false)
abstract class AlienNavigationMixin {
    @Inject(method = {"createNavigation", "m_6037_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void astra$residentNavigation(Level level, CallbackInfoReturnable<PathNavigation> callback) {
        var mob = (Mob) (Object) this;
        if (mob instanceof ResidentBehavior.Resident) callback.setReturnValue(new NpcGroundNavigation(mob,level,null,
                level instanceof net.minecraft.server.level.ServerLevel server && !level.dimension().equals(Level.OVERWORLD)
                        ? eyes->cn.minerealms.ImmersiveAstra.environment.CrewPort.walkAir(server,eyes,mob) : null));
    }
}
