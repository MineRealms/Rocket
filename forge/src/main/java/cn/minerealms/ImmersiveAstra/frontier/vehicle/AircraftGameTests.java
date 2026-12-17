package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.hv.HvContent;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.crafting.RecipeType;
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

    private static Pig target(GameTestHelper t, Vec3 pos) {
        var pig = EntityType.PIG.create(t.getLevel());
        pig.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        pig.setHealth(100);
        pig.setNoAi(true);
        pig.setNoGravity(true);
        pig.setPos(pos);
        t.getLevel().addFreshEntity(pig);
        return pig;
    }

    @GameTest(template = "drift_empty", batch = "air_weapons")
    public static void fighter(GameTestHelper t) {
        var p = player(t);
        var level = t.getLevel();
        var craft = deploy(t, p, false);
        var target = target(t, p.getEyePosition().add(0,-.4,6));
        var block = BlockPos.containing(p.getEyePosition().add(0,0,3));
        level.setBlockAndUpdate(block, Blocks.STONE.defaultBlockState());
        var aim = new Vec3(0,0,1);
        t.assertTrue(!craft.fire(player(t), aim), "Non-driver fired cannon");
        t.assertTrue(craft.fire(p, aim) && target.getHealth() == 100 && !craft.fire(p, aim), "Wall or cooldown ignored");
        level.removeBlock(block, false);
        t.runAfterDelay(4, () -> {
            t.assertTrue(craft.fire(p, aim) && target.getHealth() == 72, "First shot should deal 28 damage");
        });
        t.runAfterDelay(8, () -> {
            t.assertTrue(craft.fire(p, aim) && target.getHealth() == 44, "Rapid second shot should deal 28 damage");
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
        t.assertTrue(bombs.size() == 1 && bombs.get(0) instanceof ImpactBomb
                && bombs.get(0).getOwner() == p, "Missing impact bomb or wrong pilot");
        var center = target(t, Vec3.atBottomCenterOf(floor.above()));
        var near = target(t, center.position().add(3,0,0));
        var beyond = target(t, center.position().add(0,0,9));
        t.runAfterDelay(4, () -> t.assertTrue(!bombs.get(0).isRemoved() && center.getHealth() == 100
                && !level.isEmptyBlock(floor), "Bomb detonated in flight"));
        t.runAfterDelay(21, () -> {
            t.assertTrue(bombs.get(0).isRemoved() && level.isEmptyBlock(floor), "No explosion on landing");
            t.assertTrue(center.getHealth() == 30, "Expected 70 at impact, remaining health " + center.getHealth());
            t.assertTrue(near.getHealth() > 30 && near.getHealth() < 100 && beyond.getHealth() == 100,
                    "Wrong TNT falloff or radius");
            center.discard();
            near.discard();
            beyond.discard();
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
            t.assertTrue(kit.hasTag() && kit.getTag().getFloat("Hull") == 313, "Recovered kit lost hull damage");
            level.removeBlock(pad, false);
            t.succeed();
        });
    }

    @GameTest(template = "drift_empty", batch = "air_workbench")
    public static void workbench(GameTestHelper t) {
        var level = t.getLevel();
        var grid = new TransientCraftingContainer(player(t).inventoryMenu, 3, 3);
        var steel = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("gtceu", "steel_block"));
        t.assertTrue(steel != null && steel != Items.AIR, "Missing steel block");
        for (boolean bomber : new boolean[] {false, true}) {
            var weapon = bomber ? Items.TNT : Items.DISPENSER;
            var engine = HvContent.P01_ENGINE.get();
            var parts = new net.minecraft.world.item.Item[] {weapon, Items.TINTED_GLASS, weapon,
                    steel, ArmoredVehicles.HULL.get(), steel, engine, HvContent.P01_AVIONICS.get(), engine};
            for (int i = 0; i < parts.length; ++i) grid.setItem(i, new ItemStack(parts[i]));
            var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level);
            var kit = (bomber ? ArmoredVehicles.BOMBER_KIT : ArmoredVehicles.FIGHTER_KIT).get();
            t.assertTrue(recipe.isPresent(), "Missing recipe for " + kit);
            var result = recipe.get().assemble(grid, level.registryAccess());
            t.assertTrue(result.is(kit) && result.getCount() == 1, "Wrong aircraft output " + result);
            grid.setItem(8, ItemStack.EMPTY);
            t.assertTrue(!recipe.get().matches(grid, level), "Accepted a missing engine");
        }
        t.succeed();
    }

    @GameTest(template = "drift_empty", batch = "air_health")
    public static void hull(GameTestHelper t) {
        for (boolean bomber : new boolean[] {false, true}) {
            var plane = (bomber ? ArmoredVehicles.BOMBER : ArmoredVehicles.FIGHTER).get().create(t.getLevel());
            int full = bomber ? 320 : 200;
            var data = new net.minecraft.nbt.CompoundTag();
            plane.addAdditionalSaveData(data);
            t.assertTrue(data.getFloat("Hull") == full, "Wrong new craft health");
            data.remove("HullMax");
            data.putFloat("Hull", bomber ? 32 : 21);
            plane.restoreHull(data);
            plane.addAdditionalSaveData(data);
            t.assertTrue(data.getFloat("Hull") == full / 2f, "Legacy hull migration lost damage");
            plane.restoreHull(data);
            var source = t.getLevel().damageSources().generic();
            plane.hurt(source, full / 2f - 1);
            t.assertTrue(!plane.isRemoved(), "Hull destroyed too early");
            plane.hurt(source, 1);
            t.assertTrue(plane.isRemoved(), "Hull survived zero health");
        }
        t.succeed();
    }

    @GameTest(template = "drift_empty", batch = "air_guns")
    public static void mounts(GameTestHelper t) {
        var level = t.getLevel();
        var pad = sky(t).below();
        t.assertTrue(MountedGun.inArc(false,-45) && !MountedGun.inArc(true,-45)
                && !MountedGun.inArc(false,-46) && MountedGun.inArc(true,-46), "Overlapping firing arcs");
        for (boolean aa : new boolean[]{false,true}) {
            level.setBlockAndUpdate(pad, Blocks.STONE.defaultBlockState());
            var player = player(t);
            var kit = new ItemStack((aa ? ArmoredVehicles.AA_KIT : ArmoredVehicles.FIELD_KIT).get());
            player.setItemInHand(InteractionHand.MAIN_HAND, kit);
            var use = new UseOnContext(player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(pad.getCenter(), Direction.UP, pad, false));
            t.assertTrue(kit.getItem().useOn(use).consumesAction() && kit.isEmpty(), "Could not place gun");
            var gun = level.getEntitiesOfClass(MountedGun.class, new AABB(sky(t)).inflate(2)).get(0);
            var start = gun.position();
            gun.interact(player, InteractionHand.MAIN_HAND);
            gun.positionRider(player);
            t.assertTrue(MountControls.occupied(player), "Operator did not mount");
            player.zza = 1;
            var low = target(t, player.getEyePosition().add(0,-.4,5));
            var high = target(t, player.getEyePosition().add(0,6,0));
            player.setXRot(aa ? 0 : -90);
            gun.controls(player, Aircraft.FIRE);
            gun.tick();
            t.assertTrue(high.getHealth() == 100 && low.getHealth() == 100, "Out-of-arc shot");
            player.setXRot(aa ? -90 : 0);
            gun.tick();
            gun.tick();
            t.assertTrue(aa ? high.getHealth() >= 55 && high.getHealth() <= 62 && low.getHealth() == 100
                    : low.getHealth() == 82 && high.getHealth() == 100, "Mount damage or cooldown "
                    + high.getHealth() + "/" + low.getHealth());
            t.assertTrue(gun.position().equals(start), "Gun moved under throttle");
            low.discard();
            high.discard();
            player.stopRiding();
            level.removeBlock(pad,false);
            gun.tick();
            t.assertTrue(gun.isRemoved(), "Floating gun after losing its base");
        }
        t.succeed();
    }

    @GameTest(template = "drift_empty", batch = "air_motion")
    public static void rollAndPack(GameTestHelper t) {
        var p = player(t);
        var plane = deploy(t,p,false);
        var impostor = player(t);
        plane.controls(impostor, Aircraft.ROLL_RIGHT);
        t.assertTrue(plane.roll(0) == 0, "Remote roll");
        plane.controls(p, Aircraft.ROLL_LEFT);
        t.runAfterDelay(12, () -> t.assertTrue(plane.roll(0) < -120 && plane.roll(0) > -240, "Missing roll"));
        t.runAfterDelay(26, () -> {
            t.assertTrue(plane.roll(0) == 0, "Roll did not level out");
            p.stopRiding();
            t.assertTrue(!VehicleRecovery.recover(plane, impostor), "Non-owner collected aircraft");
            plane.interact(p, InteractionHand.MAIN_HAND);
            t.assertTrue(VehicleRecovery.recover(plane,p) && plane.isRemoved() && !p.isPassenger()
                    && !VehicleRecovery.recover(plane,p), "Aircraft not recovered exactly once");
            t.succeed();
        });
    }

    @GameTest(template = "drift_empty", batch = "air_impact")
    public static void impact(GameTestHelper t) {
        var level = t.getLevel();
        var p = player(t);
        var plane = deploy(t,p,false);
        var start = sky(t);
        var wall = start.south(3);
        level.setBlockAndUpdate(wall, Blocks.OBSIDIAN.defaultBlockState());
        plane.setDeltaMovement(0,0,1.7);
        plane.tick();
        var tag = new net.minecraft.nbt.CompoundTag();
        plane.addAdditionalSaveData(tag);
        float afterWall = tag.getFloat("Hull");
        t.assertTrue(afterWall < 200 && afterWall > 190, "No wall impact damage " + afterWall);
        level.removeBlock(wall,false);
        p.stopRiding();
        var floor = start.below(16);
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        t.runAfterDelay(36, () -> {
            plane.addAdditionalSaveData(tag);
            t.assertTrue(plane.onGround() && tag.getFloat("Hull") <= afterWall - 10, "No hard landing damage");
            plane.discard();
            level.removeBlock(floor,false);
            t.succeed();
        });
    }

    @GameTest(template = "drift_empty", batch = "air_water")
    public static void water(GameTestHelper t) {
        var level = t.getLevel();
        var pos = sky(t).below(6);
        for (var b : BlockPos.betweenClosed(pos.offset(-5,-4,-4),pos.offset(5,0,6)))
            level.setBlock(b, Blocks.WATER.defaultBlockState(), 2);
        var plane = ArmoredVehicles.BOMBER.get().create(level);
        plane.moveTo(pos.west(3), 0, 0);
        level.addFreshEntity(plane);
        var tank = ArmoredVehicles.VEHICLE.get().create(level);
        tank.moveTo(pos.east(3).north(2).below(),0,0);
        level.addFreshEntity(tank);
        var p = player(t);
        tank.interact(p, InteractionHand.MAIN_HAND);
        double startZ = tank.getZ();
        p.zza = 1;
        t.runAfterDelay(17, () -> {
            var tag = new net.minecraft.nbt.CompoundTag();
            plane.addAdditionalSaveData(tag);
            t.assertTrue(tag.getFloat("Hull") == 310 && plane.getY() > pos.getY() + .4,
                    "Plane submerged or wrong water damage " + tag + " " + plane.getY());
            t.assertTrue(tank.getZ() > startZ + .8 && tank.getY() > pos.getY(), "Tank sank " + tank.position());
            t.assertTrue(VehicleRecovery.recover(tank,p) && tank.isRemoved(), "Tank recall failed");
            plane.discard();
            for (var b : BlockPos.betweenClosed(pos.offset(-5,-4,-4),pos.offset(5,0,6)))
                level.setBlock(b, Blocks.AIR.defaultBlockState(), 2);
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
