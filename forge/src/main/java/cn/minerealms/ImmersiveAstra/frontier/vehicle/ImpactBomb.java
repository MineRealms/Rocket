package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.IA;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.UUID;

/** Impact fuze with vanilla TNT physics, exposure, knockback and block destruction. */
@Mod.EventBusSubscriber(modid = IA.MODID)
public final class ImpactBomb extends PrimedTnt {
    static final int DAMAGE = 70;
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
        moveTo(plane.getX(), plane.getY() - 1.1, plane.getZ(), 0, 0);
        setDeltaMovement(0, -.45, 0);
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
    public static void onBlast(LivingHurtEvent event) {
        if (event.getSource().getDirectEntity() instanceof ImpactBomb)
            event.setAmount(damage(event.getSource(), event.getAmount()));
    }
}
