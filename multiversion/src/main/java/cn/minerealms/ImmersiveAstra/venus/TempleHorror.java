package cn.minerealms.ImmersiveAstra.venus;

import cn.minerealms.ImmersiveAstra.Astra;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

final class TempleHorror extends Monster {
    private static final DeferredRegister<EntityType<?>> MOBS =
            DeferredRegister.create(Registries.ENTITY_TYPE, Astra.MOD_ID);
    static final DeferredHolder<EntityType<?>, EntityType<TempleHorror>> ORACLE = mob("venus_ash_oracle", .94f, 1.68f, 0xcf7cf1);
    static final DeferredHolder<EntityType<?>, EntityType<TempleHorror>> CRAWLER = mob("venus_chime_crawler", 1.3f, .96f, 0xffa55a);
    private static final EntityDataAccessor<Boolean> CHANTING =
            SynchedEntityData.defineId(TempleHorror.class, EntityDataSerializers.BOOLEAN);
    private int cooldown = 36;

    private static DeferredHolder<EntityType<?>, EntityType<TempleHorror>> mob(String id, float w, float h, int color) {
        var type = MOBS.register(id, () -> EntityType.Builder.of(TempleHorror::new, MobCategory.MONSTER)
                .sized(w, h).fireImmune().clientTrackingRange(7).build(VenusContent.id(id).toString()));
        VenusGlazeworks.ITEMS.register(id + "_spawn_egg", () ->
                new DeferredSpawnEggItem(type, 0x291a39, color, new Item.Properties()));
        return type;
    }

    static void register(IEventBus bus) {
        MOBS.register(bus);
        bus.addListener(TempleHorror::attributes);
        bus.addListener(TempleHorror::placements);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        for (var type : List.of(ORACLE, CRAWLER)) {
            boolean oracle = type == ORACLE;
            event.put(type.get(), createMonsterAttributes().add(Attributes.MAX_HEALTH, oracle ? 28 : 38)
                    .add(Attributes.ATTACK_DAMAGE, oracle ? 3 : 5).add(Attributes.FOLLOW_RANGE, 16)
                    .add(Attributes.MOVEMENT_SPEED, oracle ? .19 : .245).build());
        }
    }

    private static void placements(RegisterSpawnPlacementsEvent event) {
        for (var type : List.of(ORACLE, CRAWLER))
            event.register(type.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    TempleHorror::habitat, RegisterSpawnPlacementsEvent.Operation.REPLACE);
    }

    private static boolean habitat(EntityType<TempleHorror> type, ServerLevelAccessor level, MobSpawnType reason,
                                   BlockPos pos, RandomSource random) {
        return reason == MobSpawnType.NATURAL && level.getLevel().dimension().equals(VenusContent.VENUS)
                && level.getDifficulty() != Difficulty.PEACEFUL && random.nextInt(7) == 0
                && level.getLevel().getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)
                && VenusUnderground.isCave(level.getBiome(pos)) && !level.canSeeSky(pos)
                && level.getMaxLocalRawBrightness(pos) <= 7 && level.getFluidState(pos).isEmpty()
                && level.getLevel().getEntitiesOfClass(TempleHorror.class, new AABB(pos).inflate(32)).size() < 3;
    }

    TempleHorror(EntityType<? extends TempleHorror> type, Level level) {
        super(type, level);
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0, false) {
            @Override public boolean canUse() { return !chanting() && super.canUse(); }
            @Override public boolean canContinueToUse() { return !chanting() && super.canContinueToUse(); }
        });
        goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, .7, 160));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);

        builder.define(CHANTING, false);
    }

    boolean chanting() { return entityData.get(CHANTING); }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel server)) return;
        if (isPersistenceRequired() && !hasRestriction()) restrictTo(blockPosition(), 9);
        entityData.set(CHANTING, Resonance.busy(this));
        if (cooldown > 0) cooldown--;
        if (chanting()) {
            getNavigation().stop();
            return;
        }
        var target = getTarget();
        boolean oracle = getType() == ORACLE.get();
        if (target == null || cooldown > 0 || !target.isAlive() || distanceToSqr(target) > (oracle ? 196 : 64)
                || !hasLineOfSight(target)) return;
        getLookControl().setLookAt(target);
        (oracle ? Resonance.SEAL : Resonance.BELL).cast(server, this, target);
        cooldown = oracle ? 104 : 124;
    }

    @Override protected void dropCustomDeathLoot(ServerLevel server, DamageSource source, boolean hit) {
        super.dropCustomDeathLoot(server, source, hit);
        if (hit) spawnAtLocation(VenusGlazeworks.CINDER.get());
    }
}
