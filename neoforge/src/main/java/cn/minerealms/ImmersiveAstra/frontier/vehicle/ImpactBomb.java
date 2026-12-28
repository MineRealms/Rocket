package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import javax.annotation.Nullable;
import java.util.UUID;

/** Impact fuze with vanilla TNT physics, exposure, knockback and block destruction. */
@EventBusSubscriber(modid = Astra.MOD_ID)
public final class ImpactBomb extends PrimedTnt {
    static final int DAMAGE = 70;
    private static final double RELEASE_OFFSET = 1.1;
    // TNT power 4, diameter 8. The blast origin is just above the ground, so a
    // standing target directly below the drop takes 56 unmitigated points.
    private static final float POINT_BLANK = 56f;
    @Nullable private UUID pilotId;
    @Nullable private LivingEntity pilot;

    public ImpactBomb(EntityType<? extends ImpactBomb> type, Level level) {
        super(type, level);
        setFuse(1200);
    }

    ImpactBomb(Aircraft plane, LivingEntity owner) {
        this(ArmoredVehicles.BOMB.get(), plane.level());
        pilot = owner;
        pilotId = owner.getUUID();
        var start = releasePosition(plane);
        moveTo(start.x, start.y, start.z, 0, 0);
        setDeltaMovement(0, -.45, 0);
    }

    private static Vec3 releasePosition(Aircraft plane) {
        return plane.position().subtract(0, RELEASE_OFFSET, 0);
    }

    record Prediction(boolean obstructed, @Nullable Vec3 impact) {}

    // No forward impulse. Sweep the actual bomb footprint, including partial blocks at its edges.
    static Prediction predict(Aircraft plane) {
        var level = plane.level();
        var start = releasePosition(plane);
        var bounds = ArmoredVehicles.BOMB.get().getDimensions().makeBoundingBox(start);
        if (start.y < level.getMinBuildHeight() || !level.noCollision(null, bounds))
            return new Prediction(true, null);
        // Check short sections from the top so a low pass never scans down to bedrock.
        var cursor = bounds.move(0, Math.min(0, level.getMaxBuildHeight() + 1 - bounds.minY), 0);
        while (cursor.minY >= level.getMinBuildHeight()) {
            double fall = -16;
            for (var shape : level.getBlockCollisions(null, cursor.expandTowards(0, -16, 0)))
                fall = shape.collide(Direction.Axis.Y, cursor, fall);
            if (fall > -16) return new Prediction(false, new Vec3(start.x, cursor.minY + fall, start.z));
            cursor = cursor.move(0, -16, 0);
        }
        return new Prediction(false, null);
    }

    @Override @Nullable public LivingEntity getOwner() {
        if (pilot == null && pilotId != null && level() instanceof ServerLevel level
                && level.getEntity(pilotId) instanceof LivingEntity owner) pilot = owner;
        return pilot;
    }

    @Override public void tick() {
        super.tick();
        if (!level().isClientSide && !isRemoved() && onGround()) {
            discard();
            explode();
        }
    }

    @Override protected void explode() {
        // The long safety timer can only remove a stranded bomb, never airburst it.
        if (onGround()) super.explode();
    }

    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (pilotId != null) tag.putUUID("Pilot", pilotId);
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        pilotId = tag.hasUUID("Pilot") ? tag.getUUID("Pilot") : null;
        pilot = null;
    }

    static float damage(DamageSource source, float amount) {
        return source.getDirectEntity() instanceof ImpactBomb
                ? Math.min(DAMAGE, amount * DAMAGE / POINT_BLANK) : amount;
    }

    // Adjust the single vanilla hit before armor. Do not issue another hit or mutate other TNT.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBlast(LivingIncomingDamageEvent event) {
        if (event.getSource().getDirectEntity() instanceof ImpactBomb)
            event.setAmount(damage(event.getSource(), event.getAmount()));
    }
}
