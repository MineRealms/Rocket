package cn.minerealms.ImmersiveAstra.bandfolk;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class HandFollowTests {
    @GameTest(template = "hand_meadow", batch = "bandfolk_follow_travel", timeoutTicks = 220)
    public static void followsQuicklyAndCatchesUpOnlyOnSafeGround(GameTestHelper test) {
        var level = test.getLevel();
        var start = new BlockPos(4, 85, 5);
        var distant = start.east(30);
        floor(test, start.offset(-2, -1, -3), start.offset(10, -1, 3));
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
                        "The hand did not close an ordinary gap on foot, hand at " + hand.position() + ", owner at " + owner.position());
                movePlayer(test, owner, distant);
            } catch (RuntimeException failure) {
                cleanup.run();
                throw failure;
            }
        });
        test.runAfterDelay(94, () -> {
            try {
                test.assertTrue(hand.distanceToSqr(owner) > 12 * 12, "The hand teleported into thin air");
                floor(test, distant.offset(-3, -1, -3), distant.offset(3, -1, 3));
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
        var start = new BlockPos(6, 2, 5);
        var hand = (HandEntity) test.spawn(EntityType.VILLAGER, start);
        var owner = player(test, "MonsterFightCaptain", start.north(2));
        recruit(test, hand, owner);
        var skeleton = test.spawnWithNoFreeWill(EntityType.SKELETON, start.east(1));
        test.assertTrue(skeleton.hurt(test.getLevel().damageSources().playerAttack(owner), 1),
                "The captain could not hit the test skeleton");
        float healthAfterOwnerHit = skeleton.getHealth();
        test.succeedWhen(() -> test.assertTrue(hand.getTarget() == skeleton && skeleton.getHealth() < healthAfterOwnerHit,
                "The following farmhand did not join its captain's attack"));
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

        hitPlayer(test, manager, ally);
        hand.brain.tick();
        test.assertTrue(hand.getTarget() == null, "The hand accepted an order to attack a teammate");

        hitPlayer(test, outsider, manager);
        hand.brain.tick();
        test.assertTrue(hand.getTarget() == outsider, "The hand ignored a player attacking its followed manager");

        test.assertTrue(BandService.quickCeaseCombat(manager, hand.getId()), "The manager could not enable ceasefire");
        hitPlayer(test, manager, outsider);
        hand.brain.tick();
        test.assertTrue(hand.getTarget() == null, "Ceasefire allowed an attack order against a player");

        test.assertTrue(BandService.quickCeaseCombat(manager, hand.getId()), "The manager could not end ceasefire");
        hitPlayer(test, manager, outsider);
        hand.brain.tick();
        test.assertTrue(hand.getTarget() == outsider, "The hand did not join the manager's attack on an outsider");

        band.administrators.remove(manager.getUUID());
        hitPlayer(test, manager, outsider);
        test.runAfterDelay(25, () -> {
            test.assertTrue(hand.getTarget() == null, "The hand kept a player target ordered by a revoked manager");
            test.succeed();
        });
    }

    private static void hitPlayer(GameTestHelper test, Player attacker, Player victim) {
        MinecraftForge.EVENT_BUS.post(new LivingDamageEvent(victim,
                test.getLevel().damageSources().playerAttack(attacker), 1));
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
            for (int height = 1; height <= 3; height++) test.setBlock(pos.above(height), Blocks.AIR);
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
