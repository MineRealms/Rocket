package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.dimension.EntityGravityState;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.station.StationGravity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Entity.class, remap = false)
abstract class OrbitalGravityMixin implements EntityGravityState {
    @Shadow(aliases = "f_19836_", remap = false) @Final private static EntityDataAccessor<Boolean> DATA_NO_GRAVITY;

    @Override public boolean astra$explicitNoGravity() {
        return ((Entity) (Object) this).getEntityData().get(DATA_NO_GRAVITY);
    }

    @Inject(method = {"saveWithoutId", "m_20240_"}, at = @At("RETURN"), remap = false)
    private void astra$saveExplicitGravity(CompoundTag tag, CallbackInfoReturnable<CompoundTag> info) {
        // Orbit changes the effective physics without changing the persistent NoGravity flag.
        if (tag.getBoolean("NoGravity") && !astra$explicitNoGravity()
                && PlanetRegistry.weightless((Entity) (Object) this)) tag.remove("NoGravity");
    }

    @Inject(method = {"isNoGravity", "m_20068_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void astra$orbitalGravity(CallbackInfoReturnable<Boolean> info) {
        var entity = (Entity) (Object) this;
        if (PlanetRegistry.weightless(entity)
                && (!(entity instanceof LivingEntity living) || !StationGravity.hasField(living))) {
            info.setReturnValue(true);
        }
    }
}
