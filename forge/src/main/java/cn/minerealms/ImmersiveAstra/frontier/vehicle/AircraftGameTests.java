package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.IA;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import java.util.UUID;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class AircraftGameTests {
    private static BlockPos sky(GameTestHelper t) {
        return new ChunkPos(t.absolutePos(BlockPos.ZERO)).getMiddleBlockPosition(t.getLevel().getMaxBuildHeight() - 34);
    }

    private static FakePlayer player(GameTestHelper t) {
        var p = new FakePlayer(t.getLevel(), new GameProfile(UUID.randomUUID(), "TestPilot"));
        p.setGameMode(GameType.SURVIVAL);
        p.moveTo(sky(t).north(4), 0, 0);
        return p;
    }

    private static Aircraft deploy(GameTestHelper t, FakePlayer p, boolean bomber) {
        var level = t.getLevel();
        var pad = sky(t).below();
        level.setBlockAndUpdate(pad, Blocks.STONE.defaultBlockState());
        var kit = new ItemStack((bomber ? ArmoredVehicles.BOMBER_KIT : ArmoredVehicles.FIGHTER_KIT).get());
        p.setItemInHand(InteractionHand.MAIN_HAND, kit);
        var use = new UseOnContext(p, InteractionHand.MAIN_HAND,
                new BlockHitResult(pad.getCenter(), Direction.UP, pad, false));
        t.assertTrue(kit.getItem().useOn(use).consumesAction() && kit.isEmpty(), "Aircraft kit failed to deploy");
        var craft = level.getEntitiesOfClass(Aircraft.class, new AABB(sky(t)).inflate(2)).get(0);
        var box = craft.getBoundingBox();
        t.assertTrue(craft.shouldBeSaved() && box.getXsize() <= 5 && box.getZsize() <= 5 && box.getYsize() <= 3
                && craft.canBeCollidedWith() && craft.bomber() == bomber, "Incorrect hull size or persistence");
        t.assertTrue(craft.interact(p, InteractionHand.MAIN_HAND).consumesAction()
                && craft.getFirstPassenger() == p, "Pilot could not board");
        craft.positionRider(p);
        level.removeBlock(pad, false);
        return craft;
    }

    @GameTest(template = "drift_empty", batch = "air_weapons")
    public static void fighter(GameTestHelper t) {
        var p = player(t);
        var level = t.getLevel();
        var craft = deploy(t, p, false);
        var target = EntityType.PIG.create(level);
        target.setNoAi(true);
        target.setNoGravity(true);
        target.setPos(p.getEyePosition().add(0,-.4,6));
        level.addFreshEntity(target);
        var block = BlockPos.containing(p.getEyePosition().add(0,0,3));
        level.setBlockAndUpdate(block, Blocks.STONE.defaultBlockState());
        var aim = new Vec3(0,0,1);
        t.assertTrue(!craft.fire(player(t), aim), "Non-driver fired cannon");
        t.assertTrue(craft.fire(p, aim) && target.getHealth() == 10 && !craft.fire(p, aim), "Wall or cooldown ignored");
        level.removeBlock(block, false);
        t.runAfterDelay(4, () -> {
            t.assertTrue(craft.fire(p, aim) && target.getHealth() == 5, "First shot did not deal five damage");
        });
        t.runAfterDelay(8, () -> {
            t.assertTrue(craft.fire(p, aim) && !target.isAlive(), "Rapid second shot blocked by damage cooldown");
            craft.discard();
            target.discard();
            t.succeed();
        });
    }

    @GameTest(template = "drift_empty", batch = "air_bombs", timeoutTicks = 140)
    public static void bomber(GameTestHelper t) {
        var p = player(t);
        var craft = deploy(t, p, true);
        var level = t.getLevel();
        var floor = sky(t).below(12);
        level.setBlockAndUpdate(floor, Blocks.DIRT.defaultBlockState());
        t.assertTrue(!craft.fire(p, Vec3.ZERO), "Survival bomber ignored missing TNT");
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TNT, 2));
        t.assertTrue(craft.fire(p, Vec3.ZERO) && !craft.fire(p, Vec3.ZERO)
                && p.getMainHandItem().getCount() == 1, "Bomb consumption or cooldown");
        var bombs = level.getEntitiesOfClass(PrimedTnt.class, new AABB(sky(t)).inflate(3));
        t.assertTrue(bombs.size() == 1 && bombs.get(0).getType() == EntityType.TNT
                && bombs.get(0).getOwner() == p && bombs.get(0).getFuse() == 80, "Not vanilla primed TNT");
        t.runAfterDelay(85, () -> {
            t.assertTrue(bombs.get(0).isRemoved() && level.isEmptyBlock(floor), "TNT did not detonate on the target");
            craft.discard();
            t.succeed();
        });
    }

    @GameTest(template = "drift_empty", batch = "air_patrol")
    public static void patrol(GameTestHelper t) {
        var level = t.getLevel();
        var start = Vec3.atBottomCenterOf(sky(t));
        var plane = AirPatrols.spawn(level, start, 0, false);
        t.assertTrue(plane != null && plane.getFirstPassenger() instanceof StarPilot
                && !plane.shouldBeSaved() && plane.target(level) == null, "Missing or aggressive patrol");
        var pilot = (StarPilot)plane.getFirstPassenger();
        t.assertTrue(AirPatrols.spawn(level, start.add(7,0,0), 90, true) == null, "Overlapping patrols");
        var target = EntityType.PIG.create(level);
        target.setNoGravity(true);
        target.setNoAi(true);
        target.setPos(start.add(0,-3,7));
        level.addFreshEntity(target);
        t.runAfterDelay(5, () -> {
            t.assertTrue(plane.getZ() > start.z && target.getHealth() == 10 && plane.getFirstPassenger() == pilot,
                    "Patrol did not fly neutrally");
            plane.hurt(level.damageSources().mobAttack(target), 1);
            t.assertTrue(plane.target(level) == target, "Aircraft ignored attacker");
        });
        t.runAfterDelay(9, () -> {
            t.assertTrue(target.getHealth() < 10, "Fighter did not retaliate");
            target.discard();
            pilot.discard();
            plane.discard();
            var bomber = AirPatrols.spawn(level, start, 0, true);
            t.assertTrue(bomber != null && bomber.getFirstPassenger() instanceof StarPilot, "Bomber missing pilot");
            var foe = EntityType.COW.create(level);
            foe.setNoAi(true);
            foe.setNoGravity(true);
            foe.setPos(start.add(0,-13,1));
            level.addFreshEntity(foe);
            bomber.getFirstPassenger().hurt(level.damageSources().mobAttack(foe), 1);
            t.assertTrue(bomber.target(level) == foe, "Pilot ignored attacker");
            t.runAfterDelay(3, () -> {
                var bombs = level.getEntitiesOfClass(PrimedTnt.class, new AABB(sky(t)).inflate(7));
                t.assertTrue(bombs.size() == 1 && bombs.get(0).getOwner() == bomber.getFirstPassenger(),
                        "No retaliatory bomb");
                bombs.forEach(Entity::discard);
                bomber.getFirstPassenger().discard();
                bomber.discard();
                foe.discard();
                t.succeed();
            });
        });
    }

    @GameTest(template = "drift_empty", batch = "air_safety")
    public static void safety(GameTestHelper t) {
        var level = t.getLevel();
        var bomber = AirPatrols.spawn(level, Vec3.atBottomCenterOf(sky(t)), 0, true);
        t.assertTrue(bomber != null && bomber.getFirstPassenger() instanceof StarPilot, "No patrol pilot");
        var pilot = (StarPilot)bomber.getFirstPassenger();
        var grief = level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING);
        boolean before = grief.get();
        try {
            grief.set(false, level.getServer());
            t.assertTrue(!bomber.fire(pilot, Vec3.ZERO), "Patrol bypassed mobGriefing");
        } finally {
            grief.set(before, level.getServer());
            pilot.discard();
            bomber.discard();
        }
        var p = player(t);
        var plane = deploy(t, p, true);
        p.setGameMode(GameType.CREATIVE);
        t.assertTrue(plane.fire(p, Vec3.ZERO), "Creative pilot needs ammunition");
        var bombs = level.getEntitiesOfClass(PrimedTnt.class, new AABB(sky(t)).inflate(4));
        t.assertTrue(bombs.size() == 1 && bombs.get(0).getOwner() == p, "Wrong number or owner of bombs");
        bombs.forEach(Entity::discard);
        plane.discard();
        t.succeed();
    }

    @GameTest(template = "drift_empty", batch = "air_hangar")
    public static void hangar(GameTestHelper t) {
        var p = player(t);
        var plane = deploy(t, p, true);
        var level = t.getLevel();
        var pad = sky(t).below();
        level.setBlockAndUpdate(pad, Blocks.STONE.defaultBlockState());
        plane.hurt(level.damageSources().generic(), 7);
        plane.controls(p, Aircraft.ASCEND | Aircraft.FIRE);
        p.stopRiding();
        t.runAfterDelay(6, () -> {
            t.assertTrue(plane.onGround(), "Empty aircraft did not land");
            p.setShiftKeyDown(true);
            t.assertTrue(plane.interact(p, InteractionHand.MAIN_HAND).consumesAction() && plane.isRemoved(),
                    "Could not recover parked aircraft");
            var kit = p.getInventory().items.stream().filter(s -> s.is(ArmoredVehicles.BOMBER_KIT.get()))
                    .findFirst().orElse(ItemStack.EMPTY);
            t.assertTrue(kit.hasTag() && kit.getTag().getFloat("Hull") == 57, "Recovered kit lost hull damage");
            level.removeBlock(pad, false);
            t.succeed();
        });
    }

    @GameTest(template = "drift_empty", batch = "air_pilot")
    public static void controls(GameTestHelper t) {
        var p = player(t);
        var craft = deploy(t, p, false);
        double y = craft.getY();
        p.zza = 1;
        craft.controls(p, Aircraft.ASCEND);
        t.runAfterDelay(5, () -> {
            t.assertTrue(craft.getY() > y + .5 && craft.getZ() > sky(t).getZ() + 1, "No climb or forward flight");
            p.zza = 0;
            craft.controls(p, Aircraft.DESCEND);
            craft.controls(player(t), Aircraft.ASCEND);
        });
        t.runAfterDelay(15, () -> {
            t.assertTrue(craft.getDeltaMovement().y < 0, "No descent or bystander stole controls");
            craft.discard();
            t.succeed();
        });
    }
}
