package cn.minerealms.ImmersiveAstra.frontier.proxima;

import cn.minerealms.ImmersiveAstra.fauna.IceshellStalker;
import cn.minerealms.ImmersiveAstra.fauna.RedlightSkimmer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.AABB;

public final class VeilFauna extends PathfinderMob {
    VeilFauna(EntityType<? extends VeilFauna> type, Level level) { super(type, level); }

    static AttributeSupplier.Builder attributes(boolean predator) {
        return createMobAttributes().add(Attributes.MAX_HEALTH, predator ? 14 : 10)
                .add(Attributes.MOVEMENT_SPEED, predator ? .29 : .24)
                .add(Attributes.ATTACK_DAMAGE, predator ? 3 : 1).add(Attributes.FOLLOW_RANGE, 14);
    }

    static boolean maySpawn(EntityType<VeilFauna> type, ServerLevelAccessor level, MobSpawnType reason,
                            BlockPos pos, RandomSource random) {
        if (!level.getLevel().dimension().location().equals(ResourceLocation.parse("gcyr:proxima_centauri_b"))
                || !level.getLevel().getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)
                || !level.getBlockState(pos.below()).is(ProximaFrontier.SOIL) || !level.isEmptyBlock(pos)
                || !level.isEmptyBlock(pos.above())) return false;
        String path = level.getBiome(pos).unwrapKey().map(k -> k.location().getPath()).orElse("");
        boolean sun = type == ProximaFrontier.LIZARD.get();
        if (!path.endsWith("_middle") && !path.endsWith(sun ? "_light_side" : "_dark_side")) return false;
        if (reason == MobSpawnType.CHUNK_GENERATION) return true;
        return random.nextInt(sun ? 5 : 2) == 0 && level.getLevel().getEntities(type,
                new AABB(pos).inflate(40, 16, 40), Entity::isAlive).size() < (sun ? 2 : 6);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        if (getType() == ProximaFrontier.LIZARD.get()) {
            targetSelector.addGoal(1, new HurtByTargetGoal(this));
            targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, RedlightSkimmer.class, 36,
                    true, false, prey -> getHealth() < getMaxHealth() || tickCount >= nextHunt));
            goalSelector.addGoal(1, new LeapAtTargetGoal(this, .45f));
            goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.15, false));
        } else {
            goalSelector.addGoal(1, new PanicGoal(this, 1.45));
            goalSelector.addGoal(2, new AvoidEntityGoal<>(this, IceshellStalker.class, 7, 1.05, 1.35));
            goalSelector.addGoal(3, new TemptGoal(this, 1.1, Ingredient.of(ProximaFrontier.CAP.get()), false));
        }
        goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, .85));
        goalSelector.addGoal(5, new RandomLookAroundGoal(this));
    }

    private int nextHunt = 400;

    @Override public boolean doHurtTarget(Entity other) {
        boolean hit = super.doHurtTarget(other);
        if (hit && other instanceof RedlightSkimmer && !other.isAlive()) {
            heal(4);
            nextHunt = tickCount + 2400;
        }
        return hit;
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (getType() == ProximaFrontier.DEER.get()) Forage.visit(this, true);
    }
}
