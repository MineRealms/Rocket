package cn.minerealms.astracivilization.bandfolk;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class HandFollowTests {
    @GameTest(template = "hand_meadow", batch = "bandfolk_recall_land")
    public static void recallStaffReturnsOnlyAssignedFollowers(GameTestHelper test) {
        var level = test.getLevel();
        int y = level.getMaxBuildHeight() - test.absolutePos(BlockPos.ZERO).getY() - 15;
        var home = new BlockPos(5, y, 5);
        floor(test, home.offset(-4, -1, -3), home.offset(5, -1, 3));
        var captain = player(test, "RecallCaptain", home);
        var outsider = player(test, "RecallVisitor", home.north());
        var lost = (HandEntity)test.spawnWithNoFreeWill(EntityType.VILLAGER, home.east(12));
        var staying = (HandEntity)test.spawnWithNoFreeWill(EntityType.VILLAGER, home.east(13));
        var team = recruit(test, lost, captain);
        var member = new BandData.Member("Waiting guard", BandData.Profession.WARDEN, BandData.TradeTheme.GEAR);
        member.personalOrder = BandData.Order.STAY;
        var data = BandData.get(level);
        data.addHand(team, staying.getUUID(), member);
        staying.syncBand(team, member);
        var staff = Bandfolk.RECALL_STAFF.get();
        outsider.setItemInHand(InteractionHand.MAIN_HAND, staff.getDefaultInstance());
        captain.setItemInHand(InteractionHand.MAIN_HAND, staff.getDefaultInstance());
        // A hand that is not in the entity lookup yet is queued instead of recalled at once.
        test.startSequence().thenWaitUntil(() -> test.assertTrue(level.getEntity(lost.getUUID()) == lost
                && level.getEntity(staying.getUUID()) == staying, "The hands have not entered the entity lookup"))
                .thenExecute(() -> {
            test.assertTrue(!staff.use(level, outsider, InteractionHand.MAIN_HAND).getResult().consumesAction(),
                    "A visitor recalled another player's hand");
            var stayAt = staying.position();
            test.assertTrue(staff.use(level, captain, InteractionHand.MAIN_HAND).getResult().consumesAction()
                            && lost.distanceToSqr(captain) <= 25 && staying.position().equals(stayAt),
                    "The staff did not recall the lost follower alone");
            var saved = BandData.load(data.save(new net.minecraft.nbt.CompoundTag()));
            test.assertTrue(saved.forHand(lost.getUUID()).hands.get(lost.getUUID()).lastSeen
                            .equals(GlobalPos.of(level.dimension(), lost.blockPosition())),
                    "The recalled follower's location did not survive saving");
        }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_recall_water", timeoutTicks = 120)
    public static void recallStaffUsesAClearSubmergedLanding(GameTestHelper test) {
        var level = test.getLevel();
        int y = level.getMaxBuildHeight() - test.absolutePos(BlockPos.ZERO).getY() - 15;
        var home = new BlockPos(5, y, 5);
        for (var pos : BlockPos.betweenClosed(home.offset(-4, -2, -4), home.offset(4, 3, 4))) {
            boolean wall = pos.getY() < y - 1 || Math.abs(pos.getX() - home.getX()) == 4
                    || Math.abs(pos.getZ() - home.getZ()) == 4;
            test.setBlock(pos, wall ? Blocks.STONE : Blocks.WATER);
        }
        var captain = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "RecallDiver")) {
            @Override public boolean isInWater() { return true; }
        };
        captain.setPos(Vec3.atBottomCenterOf(test.absolutePos(home)));
        var lost = (HandEntity)test.spawnWithNoFreeWill(EntityType.VILLAGER, home.east(12));
        var team = recruit(test, lost, captain);
        var id = lost.getUUID();
        var staff = Bandfolk.RECALL_STAFF.get();
        captain.setItemInHand(InteractionHand.MAIN_HAND, staff.getDefaultInstance());
        test.assertTrue(staff.use(level, captain, InteractionHand.MAIN_HAND).getResult().consumesAction()
                && level.getBlockState(lost.blockPosition()).is(Blocks.WATER)
                && level.getBlockState(lost.blockPosition().above()).is(Blocks.WATER)
                && lost.distanceToSqr(captain) < 25 && team.hands.containsKey(id),
                "The staff did not recall the hand to a clear submerged landing");
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_recall_unloaded", timeoutTicks = 1200)
    public static void recallStaffFindsASavedHandAfterItsChunkUnloads(GameTestHelper test) {
        var level = test.getLevel();
        var remote = level.getServer().getLevel(Level.NETHER);
        test.assertTrue(remote != null, "The unloaded-follower test needs the Nether");
        int y = level.getMaxBuildHeight() - test.absolutePos(BlockPos.ZERO).getY() - 15;
        var home = new BlockPos(5, y, 5);
        floor(test, home.offset(-4, -1, -3), home.offset(4, -1, 3));
        var caller = player(test, "RecallAfterUnload", home);
        var anchor = new BlockPos(204, 112, 122);
        var chunk = new ChunkPos(anchor);
        remote.setChunkForced(chunk.x, chunk.z, true);
        // Entities tick only once the two surrounding rings exist. An idle test server outruns their generation.
        ChunkPos.rangeClosed(chunk, 2).forEach(near -> remote.getChunk(near.x, near.z));
        remote.setBlockAndUpdate(anchor, Blocks.AIR.defaultBlockState());
        remote.setBlockAndUpdate(anchor.above(), Blocks.AIR.defaultBlockState());
        remote.setBlockAndUpdate(anchor.below(), Blocks.STONE.defaultBlockState());
        var original = (HandEntity)EntityType.VILLAGER.create(remote);
        original.setInvulnerable(true);
        original.setPersistenceRequired();
        original.setPos(Vec3.atBottomCenterOf(anchor));
        test.assertTrue(remote.addFreshEntity(original), "Could not stage an eventually unloaded follower");
        var team = recruit(test, original, caller);
        var id = original.getUUID();
        var member = team.hands.get(id);
        var staff = Bandfolk.RECALL_STAFF.get();
        caller.setItemInHand(InteractionHand.MAIN_HAND, staff.getDefaultInstance());
        test.startSequence().thenWaitUntil(() ->
                test.assertTrue(member.lastSeen != null && member.lastSeen.dimension().equals(Level.NETHER),
                        "The hand's last known chunk was not recorded"))
                .thenExecute(() -> {
                    remote.save(null, true, false);
                    remote.setChunkForced(chunk.x, chunk.z, false);
                })
                .thenWaitUntil(() -> test.assertTrue(remote.getEntity(id) == null, "The remote chunk did not unload"))
                .thenExecute(() -> test.assertTrue(staff.use(level, caller, InteractionHand.MAIN_HAND)
                        .getResult().consumesAction(), "The wand could not queue a previously saved hand"))
                .thenWaitUntil(() -> {
                    // An idle test server runs many times faster than play, so a search can expire
                    // before the disk has answered. A player would simply use the staff again.
                    if (level.getGameTime() % 130 == 0 && !(level.getEntity(id) instanceof HandEntity))
                        staff.use(level, caller, InteractionHand.MAIN_HAND);
                    test.assertTrue(level.getEntity(id) instanceof HandEntity moved
                            && moved.distanceToSqr(caller) < 25 && remote.getEntity(id) == null,
                            "The wand did not bring back the unloaded hand");
                })
                .thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_follow_offline", timeoutTicks = 180)
    public static void waitsForTheAbsentLeaderUntilOrderedBackToWork(GameTestHelper test) {
        int siteY = test.getLevel().getMaxBuildHeight() - test.absolutePos(BlockPos.ZERO).getY() - 12;
        var start = new BlockPos(4, siteY, 5);
        var post = start.east(6);
        for (BlockPos pos : BlockPos.betweenClosed(start.offset(-1, -1, -2), post.offset(1, -1, 2))) {
            test.setBlock(pos, Blocks.STONE);
            for (int height = 1; height <= 3; height++) test.setBlock(pos.above(height), Blocks.AIR);
        }
        var hand = (HandEntity)test.spawn(EntityType.VILLAGER, start);
        var owner = player(test, "OfflineCaptain", start);
        var team = recruit(test, hand, owner);
        var member = team.hands.get(hand.getUUID());
        member.profession = BandData.Profession.WARDEN;
        hand.syncBand(team, member);
        hand.setHunger(95);
        test.setBlock(post, Blocks.BARREL);
        team.strongbox = GlobalPos.of(test.getLevel().dimension(), test.absolutePos(post));

        var staying = hand.position();
        test.startSequence().thenIdle(50).thenExecute(() -> {
            test.assertTrue(hand.distanceToSqr(staying) < 1 && hand.getNavigation().isDone(),
                    "A hungry guard abandoned its follow order while the leader was away");
            hand.setHunger(20);
            owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Bandfolk.LEDGER.get()));
            test.assertTrue(BandService.action(owner, "personal", hand.getUUID(), "WORK"),
                    "The captain could not resume the guard's usual work");
        }).thenWaitUntil(() -> test.assertTrue(hand.distanceToSqr(staying) > 4,
                "The guard did not return to its work post at " + test.absolutePos(post) + " from " + hand.position()
                        + ", order " + team.effectiveOrder(hand.getUUID()))).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_follow_travel", timeoutTicks = 220)
    public static void followsQuicklyAndCatchesUpOnlyOnSafeGround(GameTestHelper test) {
        var level = test.getLevel();
        int siteY = level.getMaxBuildHeight() - test.absolutePos(BlockPos.ZERO).getY() - 14;
        var start = new BlockPos(4, siteY, 5);
        var distant = start.east(30);
        floor(test, start.offset(-2, -1, -3), start.offset(10, -1, 3));
        for (BlockPos pos : BlockPos.betweenClosed(distant.offset(-4, -1, -4), distant.offset(4, -1, 4))) {
            test.setBlock(pos, Blocks.STONE);
            for (int y = 1; y <= 10; y++) test.setBlock(pos.above(y), Blocks.AIR);
        }
        for (int x = -2; x <= 10; x++) {
            for (int y = 0; y <= 1; y++) {
                test.setBlock(start.offset(x, y, -1), Blocks.STONE);
                test.setBlock(start.offset(x, y, 1), Blocks.STONE);
            }
        }
        var hand = (HandEntity) test.spawn(EntityType.VILLAGER, start);
        var owner = player(test, "FollowCaptain", start.east(8));
        var band = recruit(test, hand, owner);
        level.addNewPlayer(owner);
        var landingArea = test.absolutePos(distant);
        var forced = ChunkPos.rangeClosed(new ChunkPos(landingArea.offset(-5, 0, -5)),
                        new ChunkPos(landingArea.offset(5, 0, 5)))
                .filter(chunk -> level.setChunkForced(chunk.x, chunk.z, true)).toList();
        Runnable cleanup = () -> {
            level.removePlayerImmediately(owner, Entity.RemovalReason.DISCARDED);
            forced.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false));
        };

        test.runAfterDelay(45, () -> {
            try {
                test.assertTrue(level.getPlayerByUUID(owner.getUUID()) == owner
                                && hand.distanceToSqr(owner) < 25 && hand.getY() >= test.absolutePos(start).getY(),
                        "The hand did not close an ordinary gap on foot, hand at " + hand.position() + ", owner at " + owner.position()
                                + ", ticks=" + hand.tickCount + ", onGround=" + hand.onGround()
                                + ", order=" + band.effectiveOrder(hand.getUUID()) + ", path=" + hand.getNavigation().getPath()
                                + ", owner tracked=" + (level.getPlayerByUUID(owner.getUUID()) == owner));
                movePlayer(test, owner, distant.above(7));
            } catch (RuntimeException failure) {
                cleanup.run();
                throw failure;
            }
        });
        test.runAfterDelay(94, () -> {
            try {
                test.assertTrue(hand.distanceToSqr(owner) > 12 * 12, "The hand teleported into thin air");
                movePlayer(test, owner, distant);
            } catch (RuntimeException failure) {
                cleanup.run();
                throw failure;
            }
        });
        test.runAfterDelay(164, () -> {
            try {
                test.assertTrue(hand.distanceToSqr(owner) < 25 && level.getBlockState(hand.blockPosition().below()).is(Blocks.STONE),
                        "The hand did not catch up onto the safe platform: " + hand.position() + ", owner at " + owner.position());
                band.order = BandData.Order.STAY;
                movePlayer(test, owner, start);
            } catch (RuntimeException failure) {
                cleanup.run();
                throw failure;
            }
        });
        test.runAfterDelay(207, () -> {
            try {
                test.assertTrue(hand.distanceToSqr(owner) > 12 * 12, "A waiting hand still followed its captain");
                test.succeed();
            } finally {
                cleanup.run();
            }
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_follow_damage", timeoutTicks = 120)
    public static void followsAPlayersAttackAgainstAnOtherwiseIdleMonster(GameTestHelper test) {
        var start = new BlockPos(6, 85, 5);
        floor(test, start.offset(-2, -1, -2), start.offset(3, -1, 2));
        var hand = (HandEntity) test.spawn(EntityType.VILLAGER, start);
        var owner = player(test, "MonsterFightCaptain", start.north(2));
        hand.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        var band = recruit(test, hand, owner);
        test.assertTrue(BandService.quickFollowCombat(owner, hand.getId()) && band.followCombat,
                "The captain could not enable follower combat");
        var skeleton = test.spawnWithNoFreeWill(EntityType.SKELETON, start.east(1));
        skeleton.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        hand.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, skeleton.getEyePosition());
        test.assertTrue(skeleton.hurt(test.getLevel().damageSources().playerAttack(owner), 1),
                "The captain could not hit the test skeleton");
        float healthAfterOwnerHit = skeleton.getHealth();
        test.succeedWhen(() -> {
            test.assertTrue(hand.getTarget() == skeleton && skeleton.getHealth() < healthAfterOwnerHit,
                    "The following farmhand did not join its captain's attack: " + hand.getTarget()
                            + ", health=" + skeleton.getHealth() + ", position=" + hand.position() + ", ticks=" + hand.tickCount);
            test.assertTrue(hand.getAttackAnim(1.0F) > 0, "The farmhand hit without advancing its arm swing");
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_follow_pvp")
    public static void followsCurrentManagersCombatWithinTeamRules(GameTestHelper test) {
        var level = test.getLevel();
        var start = new BlockPos(6, 2, 5);
        var hand = (HandEntity) test.spawn(EntityType.VILLAGER, start);
        var owner = player(test, "TestCaptain", start);
        var manager = player(test, "TestManager", start.north(1));
        var ally = player(test, "TestAlly", start.south(2));
        var outsider = player(test, "TestOutsider", start.east(3));
        var band = recruit(test, hand, owner);
        band.playerMembers.add(manager.getUUID());
        band.playerMembers.add(ally.getUUID());
        band.administrators.add(manager.getUUID());
        band.hands.get(hand.getUUID()).followPlayer = manager.getUUID();

        strike(test, manager, ally);
        hand.brain.tick();
        test.assertTrue(hand.getTarget() == null, "The hand accepted an order to attack a teammate");

        strike(test, manager, outsider);
        hand.brain.tick();
        test.assertTrue(hand.getTarget() == null, "A following hand copied an attack before combat was enabled");

        test.assertTrue(BandService.quickFollowCombat(manager, hand.getId()), "The manager could not enable follower combat");
        strike(test, outsider, manager);
        hand.brain.tick();
        test.assertTrue(hand.getTarget() == null, "The hand retaliated against a player during ceasefire");

        var otherHire = (HandEntity) test.spawnWithNoFreeWill(EntityType.VILLAGER, start.west(2));
        recruit(test, otherHire, outsider);
        strike(test, manager, otherHire);
        strike(test, ally, outsider);
        strike(test, manager, ally);
        hand.brain.tick();
        test.assertTrue(hand.getTarget() == null, "Ceasefire allowed an attack on a hire or ally, or an order from a regular member");

        strike(test, manager, outsider);
        hand.brain.tick();
        test.assertTrue(hand.getTarget() == outsider, "Ceasefire blocked a manager's deliberate attack order");

        band.administrators.remove(manager.getUUID());
        strike(test, manager, outsider);
        test.runAfterDelay(25, () -> {
            test.assertTrue(hand.getTarget() == null, "The hand kept a player target ordered by a revoked manager");
            var cow = test.spawnWithNoFreeWill(EntityType.COW, start.east(1));
            strike(test, owner, cow);
            hand.brain.tick();
            test.assertTrue(hand.getTarget() == cow, "The captain could not order an attack on a neutral creature during ceasefire");
            band.order = BandData.Order.STAY;
            hand.syncBand(band, band.hands.get(hand.getUUID()));
            hand.brain.tick();
            test.assertTrue(hand.getTarget() == null, "A waiting hand continued following an attack order");
            test.succeed();
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_swim_follow", timeoutTicks = 145)
    public static void hiredHandSwimsToItsSubmergedLeader(GameTestHelper test) {
        swimToLeader(test, new BlockPos(9, 2, 0));
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_swim_dive", timeoutTicks = 145)
    public static void hiredHandDivesToItsSubmergedLeader(GameTestHelper test) {
        swimToLeader(test, new BlockPos(5, -8, 0));
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_fuse", timeoutTicks = 260)
    public static void handsRunFromLitTntAndReturnToTheirLeader(GameTestHelper test) {
        var level = test.getLevel();
        int siteY = level.getMaxBuildHeight() - test.absolutePos(BlockPos.ZERO).getY() - 14;
        var start = new BlockPos(6, siteY, 5);
        floor(test, start.offset(-18, -1, -12), start.offset(18, -1, 12));
        // The runners leave the structure's own chunk and would freeze outside it.
        var forced = net.minecraft.world.level.ChunkPos.rangeClosed(
                        new net.minecraft.world.level.ChunkPos(test.absolutePos(start.offset(-18, 0, -12))),
                        new net.minecraft.world.level.ChunkPos(test.absolutePos(start.offset(18, 0, 12))))
                .filter(chunk -> level.setChunkForced(chunk.x, chunk.z, true)).toList();
        var hand = (HandEntity) test.spawn(EntityType.VILLAGER, start);
        var villager = (HandEntity) test.spawn(EntityType.VILLAGER, start.south(2));
        var owner = player(test, "FuseCaptain", start.north(2));
        recruit(test, hand, owner);
        level.addNewPlayer(owner);
        Runnable cleanup = () -> {
            if (!owner.isRemoved()) level.removePlayerImmediately(owner, Entity.RemovalReason.DISCARDED);
            forced.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false));
        };
        test.runAfterDelay(259, cleanup);
        // Inside the search box, outside the hearing distance.
        var distant = fuse(test, start.offset(20, 20, 20));
        var near = new PrimedTnt[1];
        test.startSequence().thenIdle(10).thenExecute(() -> {
            test.assertTrue(!hand.fuse.live() && !villager.fuse.live(), "A fuse out of earshot raised the alarm");
            distant.discard();
            near[0] = fuse(test, start.south());
        }).thenIdle(45).thenExecute(() -> {
            // A failed assertion must not leave the TNT behind to explode in a later run.
            near[0].discard();
            for (var runner : new HandEntity[]{hand, villager})
                test.assertTrue(runner.fuse.evading() && runner.distanceToSqr(near[0]) > 6 * 6
                                && runner.getY() > near[0].getY() - 1,
                        "Stayed beside lit TNT or fell: " + runner.position() + ", fuse at " + near[0].position());
        }).thenWaitUntil(() -> test.assertTrue(!hand.fuse.evading() && !villager.fuse.evading()
                        && hand.distanceToSqr(owner) < 25,
                "The hired hand did not go back to its leader: " + hand.position() + " evading " + hand.fuse.evading()
                        + ", leader " + owner.position() + ", villager " + villager.position() + " evading "
                        + villager.fuse.evading() + " alive " + villager.isAlive() + " ticking "
                        + level.isPositionEntityTicking(villager.blockPosition()))).thenExecute(cleanup).thenSucceed();
    }

    private static PrimedTnt fuse(GameTestHelper test, BlockPos pos) {
        var at = test.absoluteVec(Vec3.atBottomCenterOf(pos));
        var tnt = new PrimedTnt(test.getLevel(), at.x, at.y, at.z, null);
        tnt.setFuse(200);
        tnt.setNoGravity(true);
        tnt.setDeltaMovement(Vec3.ZERO);
        test.getLevel().addFreshEntity(tnt);
        return tnt;
    }

    private static void swimToLeader(GameTestHelper test, BlockPos distance) {
        var level = test.getLevel();
        var center = test.absolutePos(new BlockPos(2, 2, 5)).atY(level.getMaxBuildHeight() - 38);
        int floor = Math.min(0, distance.getY()) - 1;
        for (var pos : BlockPos.betweenClosed(center.offset(-1, floor, -2), center.offset(11, 4, 2))) {
            boolean wall = pos.getY() == center.getY() + floor || Math.abs(pos.getZ() - center.getZ()) == 2
                    || pos.getX() == center.getX() - 1 || pos.getX() == center.getX() + 11;
            level.setBlockAndUpdate(pos, (wall ? Blocks.STONE : Blocks.WATER).defaultBlockState());
        }
        var hand = (HandEntity) EntityType.VILLAGER.create(level);
        hand.setPos(Vec3.atBottomCenterOf(center));
        hand.setYRot(-90);
        hand.setYHeadRot(-90);
        level.addFreshEntity(hand);
        var leader = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "BandSwimTest")) {
            @Override public boolean isInWater() { return true; }
        };
        leader.setPos(Vec3.atBottomCenterOf(center.offset(distance)));
        leader.setNoGravity(true);
        level.addNewPlayer(leader);
        // A leaked player makes vanilla despawn remote hostiles in unrelated batches.
        Runnable cleanup = () -> {
            if (!leader.isRemoved()) level.removePlayerImmediately(leader, Entity.RemovalReason.DISCARDED);
        };
        test.runAfterDelay(144, cleanup);
        recruit(test, hand, leader);
        test.succeedWhen(() -> {
            test.assertTrue(hand.swimFollowing() && hand.isInWater() && hand.distanceToSqr(leader) < 16,
                    "The hired follower did not swim to its submerged leader. Position: " + hand.position()
                            + ", leader=" + leader.position() + ", swimming=" + hand.swimFollowing()
                            + ", in water=" + hand.isInWater() + ", path=" + hand.getNavigation().getPath());
            cleanup.run();
        });
    }

    private static void strike(GameTestHelper test, Player attacker, LivingEntity victim) {
        HandFollow.handleDamage(victim,
                test.getLevel().damageSources().playerAttack(attacker), 1);
    }

    private static FakePlayer player(GameTestHelper test, String name, BlockPos pos) {
        var player = new FakePlayer(test.getLevel(), new GameProfile(UUID.randomUUID(), name)) {
            @Override public boolean canHarmPlayer(Player target) {
                return true;
            }
        };
        movePlayer(test, player, pos);
        return player;
    }

    private static void movePlayer(GameTestHelper test, Player player, BlockPos pos) {
        player.setPos(test.absoluteVec(Vec3.atBottomCenterOf(pos)));
    }

    private static void floor(GameTestHelper test, BlockPos from, BlockPos to) {
        for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
            test.setBlock(pos, Blocks.STONE);
            for (int height = 1; height <= 2; height++) test.setBlock(pos.above(height), Blocks.AIR);
            test.setBlock(pos.above(3), Blocks.STONE);
        }
    }

    private static BandData.Band recruit(GameTestHelper test, HandEntity hand, FakePlayer owner) {
        var data = BandData.get(test.getLevel());
        var band = new BandData.Band(owner.getUUID());
        band.order = BandData.Order.FOLLOW;
        var member = new BandData.Member("Follower", BandData.Profession.FARMHAND, BandData.TradeTheme.FIELD);
        data.add(band);
        data.addHand(band, hand.getUUID(), member);
        hand.syncBand(band, member);
        return band;
    }
}
