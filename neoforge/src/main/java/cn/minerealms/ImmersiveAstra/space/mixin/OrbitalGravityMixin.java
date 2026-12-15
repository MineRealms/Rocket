package cn.minerealms.ImmersiveAstra.space.mixin;

import cn.minerealms.ImmersiveAstra.dimension.FlightGravity;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import cn.minerealms.ImmersiveAstra.space.SpaceFields;
import net.minecraft.tags.TagKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.spongepowered.asm.mixin.Unique;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Entity.class, remap = false)
abstract class OrbitalGravityMixin {
    @Unique private static final TagKey<EntityType<?>> ASTRA_ANCHORED =
            TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.parse("immersiveastra:gravity_anchored"));

    @Unique private static final ResourceLocation ASTRA_MOON = ResourceLocation.parse("gcyr:luna");
    @Unique private static final ResourceLocation ASTRA_CHAMBER =
            ResourceLocation.parse("immersiveastra:station_gravity");

    @Inject(method = "getGravity", at = @At("RETURN"), cancellable = true, remap = false)
    private void astra$orbitalGravity(CallbackInfoReturnable<Double> info) {
        var entity = (Entity)(Object)this;
        if (info.getReturnValue() == 0) return;
        // 1.21 routes these five vanilla gravity paths through Entity.getGravity.
        // GCYR vehicles integrate their own acceleration and must not receive this scale.
        var dimension = entity.level().dimension().location();
        double surfaceScale = dimension.equals(ASTRA_MOON) ? 1.0 / 6.0 : FlightGravity.expeditionScale(dimension);
        if (surfaceScale > 0 && surfaceScale != 1) {
            if (entity instanceof LivingEntity || entity instanceof ItemEntity || entity instanceof FallingBlockEntity
                    || entity instanceof AbstractArrow || entity instanceof ThrowableProjectile) {
                info.setReturnValue(info.getReturnValue() * surfaceScale);
            }
            return;
        }
        if (entity.getType().is(ASTRA_ANCHORED) || (surfaceScale != 0 && !PlanetRegistry.zeroGravity(entity.level()))) return;
        int percent = SpaceFields.gravityPercent(entity.level(), entity.blockPosition());
        if (entity instanceof LivingEntity living) {
            var gravity = living.getAttribute(Attributes.GRAVITY);
            // A tuned chamber has applied its own scale. Elsewhere a powered generator overrides deck gravity.
            if (gravity != null && gravity.getModifier(ASTRA_CHAMBER) != null) return;
            if (percent == 0 && SpaceRuntime.stationField(living)) return;
        }
        if (percent != 100) info.setReturnValue(info.getReturnValue() * percent / 100d);
    }
}
