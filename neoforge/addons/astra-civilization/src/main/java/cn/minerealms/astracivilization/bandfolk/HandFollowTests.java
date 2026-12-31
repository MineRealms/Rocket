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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post;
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
                            "The wand did not bring back the unloaded hand: here=" + level.getEntity(id) + " remote=" + remote.getEntity(id)
                                    + " seen=" + member.lastSeen + " remoteLoaded=" + remote.hasChunk(chunk.x, chunk.z)
                                    + " ticking=" + remote.isPositionEntityTicking(anchor) + " player=" + level.getPlayerByUUID(caller.getUUID()));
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

    @GameTest(template = "hand_meadow", batch = "bandfolk_follow_damage", setupTicks = 10, timeoutTicks = 120)
    public static void followsAPlayersAttackAgainstAnOtherwiseIdleMonster(GameTestHelper test) {
        var start = new BlockPos(6, 85, 5);
        floor(test, start.offset(-2, -1, -2), start.offset(3, -1, 2));
        prepareCombatLane(test,start,20);
    }

    private static void prepareCombatLane(GameTestHelper test, BlockPos start, int remaining) {
        // A generated lane can straddle two chunks. Blocks can already be
        // present before both entity sections tick. Wait before spawning, so
        // neither combatant gets an unsupervised turn before the first hit.
        var level=test.getLevel();
        var first=test.absolutePos(start);
        var second=test.absolutePos(start.east());
        if (!level.isPositionEntityTicking(first) || !level.isPositionEntityTicking(second)) {
            test.assertTrue(remaining>0,"Combat lane did not start ticking at "+first+" and "+second);
            test.runAfterDelay(1,()->prepareCombatLane(test,start,remaining-1));
            return;
        }
        var hand = (HandEntity) test.spawn(EntityType.VILLAGER, start);
        var owner = player(test, "MonsterFightCaptain", start.north(2));
        var band = recruit(test, hand, owner);
        test.assertTrue(BandService.quickFollowCombat(owner, hand.getId()) && band.followCombat,
                "The captain could not enable follower combat");
        var skeleton = test.spawnWithNoFreeWill(EntityType.SKELETON, start.east(1));
        var district = new ChunkPos(skeleton.blockPosition()).toLong();
        var town = VillageTerritories.get(test.getLevel()).register(district, java.util.Set.of(district));
        skeleton.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        {
            var nearby=test.getLevel().getEntities(owner,owner.getBoundingBox().inflate(6));
            test.assertTrue(nearby.contains(hand) && nearby.contains(skeleton)
                    && level.isPositionEntityTicking(hand.blockPosition()) && level.isPositionEntityTicking(skeleton.blockPosition()),
                    "Follower and target not indexed at "+hand.blockPosition()+" and "+skeleton.blockPosition()
                            +", present="+nearby.contains(hand)+"/"+nearby.contains(skeleton));
        }
        test.assertTrue(skeleton.hurt(test.getLevel().damageSources().playerAttack(owner), 1),
                "The captain could not hit the test skeleton");
        float healthAfterOwnerHit = skeleton.getHealth();
        test.succeedWhen(() -> {
            test.assertTrue(hand.getTarget() == skeleton && skeleton.getHealth() < healthAfterOwnerHit,
                    "The following farmhand did not join its captain's attack, target="+hand.getTarget()
                            +", remaining="+skeleton.getHealth()+", ticks="+hand.tickCount);
            test.assertTrue(hand.getAttackAnim(1.0F) > 0, "The farmhand hit without advancing its arm swing");
            test.assertTrue(!town.wanted.containsKey(owner.getUUID()) && !town.wanted.containsKey(hand.getUUID()),
                    "Attacking a monster triggered a village alarm");
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_undirected_hit")
    public static void undirectedDefenseDoesNotChargeCrew(GameTestHelper test) {
        var level = test.getLevel();
        var start = new BlockPos(4, 110, 5);
        floor(test, start.offset(-2, -1, -2), start.offset(3, -1, 2));
        var hand = (HandEntity) test.spawn(EntityType.VILLAGER, start);
        var owner = player(test, "Defender", start.north());
        recruit(test, hand, owner);
        var resident = (HandEntity) test.spawnWithNoFreeWill(EntityType.VILLAGER, start.east());
        long id = ChunkPos.asLong(resident.blockPosition());
        var town = VillageTerritories.get(level).register(id, java.util.Set.of(id));
        resident.setHomeVillage(id);
        test.assertTrue(hand.hurt(level.damageSources().mobAttack(resident), 2)
                        && resident.hurt(level.damageSources().mobAttack(hand), 2), "Defensive exchange failed");
        test.assertTrue(town.wanted.isEmpty(), "An uncommanded defensive hit raised a warrant");
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_assault_melee", timeoutTicks = 110)
    public static void orderedMeleeBlamesTheManagerOnly(GameTestHelper test) {
        orderedAssault(test, false);
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_assault_arrow", timeoutTicks = 170)
    public static void orderedArrowRemembersItsCaptain(GameTestHelper test) {
        orderedAssault(test, true);
    }

    private static void orderedAssault(GameTestHelper test, boolean ranged) {
        var level = test.getLevel();
        var start = new BlockPos(3, ranged ? 131 : 122, 6);
        floor(test, start.offset(-2, -1, -2), start.offset(12, -1, 2));
        var hand = (HandEntity) test.spawn(EntityType.VILLAGER, start);
        var owner = player(test, "AssaultCaptain", start.north(2));
        var manager = player(test, "AssaultAdmin", start.south(2));
        var issuer = ranged ? owner : manager;
        var innocent = ranged ? manager : owner;
        var band = recruit(test, hand, owner);
        band.playerMembers.add(manager.getUUID());
        band.administrators.add(manager.getUUID());
        band.followCombat = true;
        var victim = (HandEntity) test.spawnWithNoFreeWill(EntityType.VILLAGER, start.east(ranged ? 10 : 1));
        var district = new ChunkPos(victim.blockPosition()).toLong();
        var towns = VillageTerritories.get(level);
        var claim = new java.util.HashSet<Long>();
        claim.add(district);
        claim.add(ChunkPos.asLong(hand.blockPosition()));
        var guardAt = start.east(2);
        claim.add(ChunkPos.asLong(test.absolutePos(guardAt)));
        var town = towns.register(district, claim);
        var otherId = new ChunkPos(victim.blockPosition().east(48)).toLong();
        var other = towns.register(otherId, java.util.Set.of(otherId));
        victim.setHomeVillage(district);
        victim.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        hand.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        hand.setYRot(-90);
        hand.setYHeadRot(-90);
        hand.setItemInHand(InteractionHand.MAIN_HAND, net.minecraft.world.item.Items.IRON_SWORD.getDefaultInstance());
        if (ranged) {
            var bow = net.minecraft.world.item.Items.BOW.getDefaultInstance();
            bow.enchant(level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                    .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.INFINITY), 1);
            hand.setItemInHand(InteractionHand.OFF_HAND, bow);
        }
        level.addNewPlayer(owner);
        level.addNewPlayer(manager);
        // Issue the follow order through the damage listener without applying a direct
        // player hit. Only the actual hand's damage can create this wanted entry.
        strike(test, issuer, victim);
        test.assertTrue(!town.wanted.containsKey(issuer.getUUID()) && !town.wanted.containsKey(hand.getUUID()),
                "An order alone raised the alarm");
        var fired = new boolean[1];
        test.onEachTick(() -> {
            if (!ranged || fired[0]) return;
            var shots = level.getEntitiesOfClass(net.minecraft.world.entity.projectile.AbstractArrow.class,
                    hand.getBoundingBox().inflate(12), arrow -> arrow.getOwner() == hand);
            if (shots.isEmpty()) return;
            var arrow = shots.get(0);
            fired[0] = true;
            band.followCombat = false;
            hand.brain.stopAssisting();
            var source = level.damageSources().arrow(arrow, hand);
            test.assertTrue(cn.minerealms.astracivilization.storage.NpcCombat.orderIssuer(source, hand) == null,
                    "An unintended target inherited a directed charge");
        });
        test.startSequence().thenWaitUntil(() -> {
            test.assertTrue(victim.getLastHurtByMob() == hand && victim.getHealth() < victim.getMaxHealth(),
                    "No real hit from the ordered hand, target=" + hand.getTarget() + ", fired=" + fired[0]);
            test.assertTrue(town.wanted.getOrDefault(issuer.getUUID(), 0L) > level.getGameTime(),
                    "The responsible player was not wanted");
            test.assertTrue(town.wanted.getOrDefault(hand.getUUID(), 0L) > level.getGameTime(),
                    "The hand that carried out the order was not wanted");
        }).thenExecute(() -> {
            try {
                test.assertTrue(!ranged || fired[0], "Expected a real arrow");
                test.assertTrue(!town.wanted.containsKey(innocent.getUUID()) && !other.wanted.containsKey(issuer.getUUID()),
                        "The alarm spread to the wrong player or district");
                test.assertTrue(!other.wanted.containsKey(hand.getUUID()) && town.wanted.size() == 2,
                        "Anyone other than the actual issuer and attacker was charged");
                var restored = VillageTerritories.load(towns.save(new net.minecraft.nbt.CompoundTag())).byId(district);
                test.assertTrue(VillageTerritories.targetable(level, restored, hand), "Hand warrant lost on save");
                // With the issuer out of the city a different resident can identify the attacker.
                var guard = (HandEntity) test.spawnWithNoFreeWill(EntityType.VILLAGER, guardAt);
                guard.setHomeVillage(district);
                guard.setYHeadRot(90);
                guard.setYRot(90);
                guard.setXRot(0);
                movePlayer(test, issuer, start.east(65));
                test.assertTrue(town.contains(guard.blockPosition()) && VillageRules.canSeeSuspect(guard, hand),
                        "Observer not in sight of the attacker inside the city " + guard.blockPosition() + " -> " + hand.blockPosition());
                test.assertTrue(VillageRules.withinPursuit(guard, hand), "Guard rejected the attacker's warrant");
                test.assertTrue(VillageRules.enemy(guard) == hand, "Guard could not select the attacker after the issuer left");
                test.assertTrue(!VillageRules.withinPursuit(hand, hand), "Wanted hand joined its own pursuit");
                var initial = hand.position();
                hand.setPos(initial.add(64, 0, 0));
                test.assertTrue(!VillageRules.withinPursuit(guard, hand), "Pursuit crossed the settlement boundary");
                hand.setPos(initial);
                restored.wanted.put(hand.getUUID(), level.getGameTime());
                test.assertTrue(!VillageTerritories.targetable(level, restored, hand), "Expired hand warrant stayed active");
                hand.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
                test.assertTrue(!hand.isAlive() && !town.wanted.containsKey(hand.getUUID())
                                && town.wanted.containsKey(issuer.getUUID()), "Death cleared the wrong warrant");
                test.assertTrue(cn.minerealms.astracivilization.storage.NpcCombat.orderIssuer(
                        level.damageSources().mobAttack(hand), victim) == null, "A follow-up defensive hit retained the order");
            } finally {
                level.removePlayerImmediately(owner, Entity.RemovalReason.DISCARDED);
                level.removePlayerImmediately(manager, Entity.RemovalReason.DISCARDED);
            }
        }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_follow_pvp")
    public static void followsCurrentManagersCombatWithinTeamRules(GameTestHelper test) {
        // The follower event queries the server's entity section. Allow the new
        // test structure to enter the ticking set before posting damage events.
        test.startSequence().thenWaitUntil(()->{
            for (var p:java.util.List.of(new BlockPos(6,2,5),new BlockPos(4,2,5),new BlockPos(9,2,5))) {
                var at=test.absolutePos(p);
                test.assertTrue(test.getLevel().isPositionEntityTicking(at)
                        && test.getLevel().areEntitiesLoaded(new net.minecraft.world.level.ChunkPos(at).toLong()),
                        "Waiting for the follower test section "+at);
            }
        }).thenExecute(()->managerCombat(test));
    }

    private static void managerCombat(GameTestHelper test) {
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
        test.assertTrue(hand.getTarget() == outsider, "Ceasefire blocked a manager's deliberate attack order; indexed="
                +level.getEntitiesOfClass(HandEntity.class,manager.getBoundingBox().inflate(16)).contains(hand)
                +" sight="+hand.hasLineOfSight(outsider)+" acquired="+hand.brain.canAcquire(outsider)
                +" target="+hand.getTarget()+" manager="+band.canManage(manager.getUUID())
                +" follow="+band.followCombat+" order="+band.effectiveOrder(hand.getUUID()));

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

    private static void strike(GameTestHelper test, Player attacker, LivingEntity victim) {
        NeoForge.EVENT_BUS.post(new LivingDamageEvent.Post(victim,
                new net.neoforged.neoforge.common.damagesource.DamageContainer(
                        test.getLevel().damageSources().playerAttack(attacker), 1)));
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
