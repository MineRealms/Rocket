package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.frontier.proxima.MindController;
import java.util.UUID;
import java.util.function.IntSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

/** Shared assertions called from the two loaders' GameTest fixtures. */
public final class ThreatPolicyChecks {
    private ThreatPolicyChecks() {}

    public static void defensiveTargeting(GameTestHelper test, ServerPlayer user, ServerPlayer peer) {
        var level = test.getLevel();
        var mount = user.blockPosition().below();
        var swarm = Civilization.SALT_SWARM.get().create(level);
        swarm.setPos(user.position());
        test.assertTrue(!ThreatPolicy.threatensParty(user, swarm), "Undisturbed salt swarm was treated as hostile");
        swarm.disturb(user);
        test.assertTrue(ThreatPolicy.threatensParty(user, swarm), "Disturbed salt swarm did not count as a threat");
        var porter = (Mob) BuiltInRegistries.ENTITY_TYPE.getOptional(
                ResourceLocation.parse("immersiveastra:salvage_porter")).orElseThrow().create(level);
        var load = porter.saveWithoutId(new CompoundTag());
        load.putBoolean("Haul", true);
        porter.load(load);
        porter.setTarget(user);
        test.assertTrue(porter.saveWithoutId(new CompoundTag()).getBoolean("Haul")
                && ThreatPolicy.protectedMob(porter) && !ThreatPolicy.threatensParty(user, porter),
                "A porter carrying mission cargo became a combat target");
        cn.minerealms.ImmersiveAstra.diplomacy.DefenseChecks.diplomacy(test, user);
        var attacker = test.spawn(EntityType.CREEPER, new BlockPos(6, 3, 5));
        var idle = test.spawn(EntityType.ZOMBIE, new BlockPos(7, 3, 6));
        var wolf = test.spawn(EntityType.WOLF, new BlockPos(6, 3, 7));
        wolf.tame(peer);
        wolf.setPersistentAngerTarget(user.getUUID());
        wolf.setTarget(user);
        test.assertTrue(!ThreatPolicy.groundGuardV1(user, mount, attacker)
                && !ThreatPolicy.threatensParty(user, idle)
                && !ThreatPolicy.threatensParty(user, wolf), "Idle monsters or pets classified as hostile");

        attacker.setTarget(peer);
        test.assertTrue(!ThreatPolicy.threatensParty(user, attacker)
                && !ThreatPolicy.groundGuardV1(user, mount, attacker), "Unrelated fight triggered the defenses");
        var board = level.getScoreboard();
        var team = board.addPlayerTeam(UUID.randomUUID().toString().substring(0, 12));
        try {
            board.addPlayerToTeam(user.getScoreboardName(), team);
            board.addPlayerToTeam(peer.getScoreboardName(), team);
            test.assertTrue(ThreatPolicy.threatensParty(user, attacker)
                    && !ThreatPolicy.groundGuardV1(user, mount, attacker), "Gear and battery authorization mixed up");
            attacker.setTarget(user);
            test.assertTrue(ThreatPolicy.groundGuardV1(user, mount, attacker), "Owner defense failed");
            var engineer = Civilization.ENGINEER.get().create(level);
            engineer.setTarget(user);
            board.addPlayerToTeam(engineer.getScoreboardName(), team);
            test.assertTrue(!ThreatPolicy.threatensParty(user, engineer), "Friendly engineer targeted");
            board.addPlayerToTeam(attacker.getScoreboardName(), team);
            test.assertTrue(!ThreatPolicy.threatensParty(user, attacker)
                    && !ThreatPolicy.groundGuardV1(user, mount, attacker), "A new teammate stayed locked");

            var golem = test.spawn(EntityType.IRON_GOLEM, new BlockPos(8, 3, 7));
            golem.setTarget(user);
            test.assertTrue(!ThreatPolicy.groundGuardV1(user, mount, golem), "Calm neutral mob targeted");
            golem.setPersistentAngerTarget(user.getUUID());
            test.assertTrue(ThreatPolicy.groundGuardV1(user, mount, golem), "Active non-monster threat missed");

            var baton = new ItemStack(ExpeditionGear.BATON.get());
            user.setItemInHand(InteractionHand.MAIN_HAND, baton);
            baton.getItem().use(level, user, InteractionHand.MAIN_HAND);
            test.assertTrue(golem.hasEffect(MobEffects.GLOWING) && !attacker.hasEffect(MobEffects.GLOWING)
                    && !idle.hasEffect(MobEffects.GLOWING) && !wolf.hasEffect(MobEffects.GLOWING),
                    "Baton marked a bystander or missed an active threat");
            var pick = new ItemStack(ExpeditionGear.GUARD_PICK.get());
            user.setItemInHand(InteractionHand.MAIN_HAND, pick);
            user.setShiftKeyDown(true);
            pick.getItem().hurtEnemy(pick, attacker, user);
            test.assertTrue(!user.getCooldowns().isOnCooldown(pick.getItem()), "Pick triggered on a teammate");
            pick.getItem().hurtEnemy(pick, golem, user);
            test.assertTrue(user.getCooldowns().isOnCooldown(pick.getItem()), "Pick missed an active threat");
            golem.setTarget(null);
            test.assertTrue(!ThreatPolicy.groundGuardV1(user, mount, golem), "Lock survived target loss");
        } finally {
            board.removePlayerTeam(team);
        }
        attacker.setTarget(user);
        user.setGameMode(GameType.CREATIVE);
        test.assertTrue(!ThreatPolicy.groundGuardV1(user, mount, attacker), "Creative victim triggered a shot");
        user.setGameMode(GameType.SURVIVAL);
        attacker.getPersistentData().putLong("immersiveastra:mind_control_until", level.getGameTime() + 1);
        test.assertTrue(MindController.protectedByControl(attacker)
                && !ThreatPolicy.threatensParty(user, attacker), "Reloaded controlled mob targeted");
        attacker.getPersistentData().putLong("immersiveastra:mind_control_until", level.getGameTime());
        test.assertTrue(ThreatPolicy.threatensParty(user, attacker), "Expired control retained immunity");
    }

    public static void solarTurret(GameTestHelper test, ServerPlayer owner, IntSupplier powder) {
        var level = test.getLevel();
        owner.setGameMode(GameType.SURVIVAL);
        owner.moveTo(test.absolutePos(new BlockPos(5, 3, 5)), 0, 0);
        var mob = test.spawn(EntityType.HUSK, new BlockPos(8, 3, 3));
        // removeFreeWill() clears movement goals but leaves the target selector running.
        mob.setNoAi(true);
        float health = mob.getHealth();
        mob.setTarget(owner);
        // Each phase lasts at least one full scan interval, regardless of the turret's random phase.
        test.startSequence().thenIdle(17).thenExecute(() -> {
            test.assertTrue(powder.getAsInt() == 1 && mob.getHealth() == health, "Offline owner authorized a shot");
            mob.setTarget(null);
            level.addNewPlayer(owner);
        }).thenIdle(17).thenExecute(() -> {
            test.assertTrue(powder.getAsInt() == 1 && mob.getHealth() == health, "Idle monster consumed ammunition");
            mob.setNoAi(false);
            mob.setTarget(owner);
        }).thenWaitUntil(() -> test.assertTrue(mob.getHealth() < health && mob.getRemainingFireTicks() > 0
                && powder.getAsInt() == 0, "Turret did not fire at the active attacker"))
                .thenExecute(() -> level.removePlayerImmediately(owner, Entity.RemovalReason.DISCARDED))
                .thenSucceed();
    }

    public static void sanctuary(GameTestHelper test, ServerPlayer user, BlockPos edge) {
        var mob = EntityType.CREEPER.create(user.serverLevel());
        user.setGameMode(GameType.SURVIVAL);
        user.moveTo(edge.east(5).above(), 0, 0);
        mob.moveTo(edge.above(), 0, 0);
        mob.setTarget(user);
        test.assertTrue(!ThreatPolicy.threatensParty(user, mob), "Target protected by the exchange was marked");
        mob.moveTo(edge.east(3).above(), 0, 0);
        test.assertTrue(!ThreatPolicy.groundGuardV1(user, edge, mob)
                && ThreatPolicy.groundGuardV1(user, edge.east(2), mob), "Battery ignored the exchange boundary");
        user.moveTo(edge.above(), 0, 0);
        test.assertTrue(!ThreatPolicy.groundGuardV1(user, edge.east(2), mob), "Protected owner triggered a shot");
    }
}
