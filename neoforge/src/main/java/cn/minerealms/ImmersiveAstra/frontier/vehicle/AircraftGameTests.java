package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import net.minecraft.core.registries.Registries;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.planet.PlanetTestPlayer;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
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
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.UUID;

@GameTestHolder(Astra.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AircraftGameTests {
    private static BlockPos sky(GameTestHelper t) {
        return new ChunkPos(t.absolutePos(BlockPos.ZERO)).getMiddleBlockPosition(t.getLevel().getMaxBuildHeight() - 34);
    }

    private static PlanetTestPlayer player(GameTestHelper t) {
        var p = PlanetTestPlayer.create(t.getLevel(), "TestPilot");
        p.moveTo(sky(t).north(4), 0, 0);
        return p;
    }

    private static Aircraft deploy(GameTestHelper t, PlanetTestPlayer p, boolean bomber) {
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

    @GameTest(template = "drift_empty", batch = "air_ceiling")
    public static void ceiling(GameTestHelper t) {
        var level = t.getLevel();
        for (boolean bomber : new boolean[]{false, true}) {
            var p = player(t);
            var craft = deploy(t, p, bomber);
            craft.setPos(craft.getX(), level.getMaxBuildHeight() - .02, craft.getZ());
            craft.controls(p, Aircraft.ASCEND);
            craft.tick();
            t.assertTrue(craft.getY() > level.getMaxBuildHeight(), "Plane stopped at build height");
            var top = new Vec3(craft.getX(), 1000, craft.getZ());
            craft.setPos(top.subtract(0, .05, 0));
            p.zza = 1;
            for (int tick = 0; tick < 6; tick++) craft.tick();
            t.assertTrue(Math.abs(craft.getY() - 1000) < 1e-6 && craft.getZ() > top.z + 1
                    && Math.abs(craft.getDeltaMovement().y) < 1e-6, "Ceiling overshoot, bounce or frozen horizontal motion");
            p.zza = 0;
            craft.controls(p, Aircraft.DESCEND);
            craft.tick();
            t.assertTrue(craft.getY() < 1000 && !craft.getPickResult().has(DataComponents.CUSTOM_DATA), "Cannot descend or ceiling caused damage");
            craft.discard();
            t.assertTrue(AirPatrols.spawn(level, top.add(0, 1, 0), 0, bomber) == null, "Patrol above ceiling");
            var patrol = AirPatrols.spawn(level, top.subtract(0, .01, 0), 0, bomber);
            t.assertTrue(patrol != null, "Failed to spawn high-altitude patrol");
            patrol.setDeltaMovement(0, .7, 0);
            patrol.tick();
            t.assertTrue(patrol.isAlive() && patrol.getY() == 1000, "Patrol bypassed ceiling or vanished");
            patrol.getFirstPassenger().discard();
            patrol.discard();
        }
        t.succeed();
    }

    private static MountedGun antiAir(GameTestHelper t, PlanetTestPlayer gunner) {
        var level = t.getLevel();
        var pad = sky(t).below();
        level.setBlockAndUpdate(pad, Blocks.STONE.defaultBlockState());
        var gun = ArmoredVehicles.AA_GUN.get().create(level);
        gun.moveTo(pad.above(), 0, -90);
        t.assertTrue(level.addFreshEntity(gun) && gunner.startRiding(gun), "Cannot operate AA mount");
        gun.positionRider(gunner);
        gunner.setXRot(-90);
        gunner.getInventory().setItem(5, new ItemStack(ArmoredVehicles.AA_ROUND.get()));
        return gun;
    }

    @GameTest(template = "drift_empty", batch = "air_long_range")
    public static void longRange(GameTestHelper t) {
        var level = t.getLevel();
        var p = player(t);
        var gun = antiAir(t, p);
        var eye = p.getEyePosition();
        var up = p.getLookAngle();
        var craft = ArmoredVehicles.FIGHTER.get().create(level);
        craft.setPos(eye.x, 1000, eye.z);
        t.assertTrue(level.addFreshEntity(craft), "Missing ceiling target");
        var roof = BlockPos.containing(eye.add(0, 9, 0));
        level.setBlockAndUpdate(roof, Blocks.STONE.defaultBlockState());
        var blocked = AirWeapons.aim(level, gun, p, up, gun.range());
        t.assertTrue(blocked.terrain() && blocked.hit() == null, "AA sight looked through roof");
        level.removeBlock(roof, false);
        gun.controls(p, Aircraft.FIRE);
        gun.tick();
        var hull = craft.getPickResult().getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getFloat("Hull");
        t.assertTrue(hull >= 155 && hull <= 162, "AA could not damage aircraft at Y=1000");
        craft.discard();
        var far = target(t, eye.add(0, 1101, 0));
        var miss = AirWeapons.aim(level, gun, p, up, gun.range());
        t.assertTrue(miss.hit() == null && Math.abs(miss.end().distanceTo(eye) - 1100) < .001,
                "AA range not exactly 1100 m");
        var edge = target(t, eye.add(0, 1100, 0));
        t.assertTrue(AirWeapons.aim(level, gun, p, up, gun.range()).hit() == edge, "Missed 1100 m target");
        AirWeapons.shoot(level, gun, p, up, gun.range(), 38);
        t.assertTrue(edge.getHealth() == 62 && far.getHealth() == 100, "AA damage crossed range limit");
        edge.discard();
        far.discard();
        gun.discard();
        level.removeBlock(sky(t).below(), false);
        t.succeed();
    }

    @GameTest(template = "drift_empty", batch = "air_handoff")
    public static void handoff(GameTestHelper t) {
        var level = t.getLevel();
        var pad = sky(t).below();
        level.setBlockAndUpdate(pad, Blocks.STONE.defaultBlockState());
        for (boolean aa : new boolean[]{true, false}) {
            var p = player(t);
            var gun = (aa ? ArmoredVehicles.AA_GUN : ArmoredVehicles.FIELD_GUN).get().create(level);
            gun.moveTo(pad.above(), 0, 0);
            t.assertTrue(level.addFreshEntity(gun) && p.startRiding(gun), "Failed to mount for low pass");
            var round = new ItemStack((aa ? ArmoredVehicles.AA_ROUND : ArmoredVehicles.FIELD_ROUND).get());
            p.setItemInHand(InteractionHand.OFF_HAND, round);
            gun.positionRider(p);
            gun.controls(p, Aircraft.FIRE);
            p.setXRot(aa ? -29.99f : -35.01f);
            gun.tick();
            t.assertTrue(gun.readyAt() == 0 && round.getCount() == 1, "Fired or used ammo outside elevation limit");
            p.setXRot(aa ? -30 : -35);
            var low = target(t, p.getEyePosition().add(p.getLookAngle().scale(8)).add(0, -.4, 0));
            gun.tick();
            t.assertTrue(aa ? low.getHealth() >= 55 && low.getHealth() <= 62 : low.getHealth() == 82,
                    "Missed low pass at elevation limit " + -p.getXRot());
            t.assertTrue(round.isEmpty(), "Offhand ammo was not consumed");
            low.discard();
            gun.discard();
        }
        level.removeBlock(pad, false);
        t.succeed();
    }

    @GameTest(template = "drift_empty", batch = "air_loaded_only")
    public static void loadedOnly(GameTestHelper t) {
        var level = t.getLevel();
        var p = player(t);
        var gun = antiAir(t, p);
        var start = p.getEyePosition();
        var source = level.getChunkSource();
        int cx = gun.chunkPosition().x, cz = gun.chunkPosition().z;
        int firstMissing = cx + 1;
        while (firstMissing <= cx + 47 && source.getChunkNow(firstMissing, cz) != null) firstMissing++;
        t.assertTrue(firstMissing <= cx + 47, "Test needs an unloaded column within the AA firing arc");
        p.setYRot(-90);
        p.setXRot(-30);
        var direction = p.getLookAngle();
        int before = source.getLoadedChunksCount();
        gun.controls(p, Aircraft.FIRE);
        gun.tick();
        t.assertTrue(gun.readyAt() > level.getGameTime(), "AA trigger failed at loaded edge");
        for (int i = 0; i < 40; i++) {
            var aim = AirWeapons.aim(level, gun, p, direction, gun.range());
            t.assertTrue(!aim.terrain() && aim.hit() == null && Math.abs(aim.end().x - firstMissing * 16) < .001,
                    "Shot did not stop at the first missing column");
            if (i != 0) AirWeapons.shoot(level, gun, p, direction, gun.range(), 38);
            var up = new Vec3(0, 1, 0);
            var clear = AirWeapons.aim(level, gun, p, up, gun.range());
            t.assertTrue(clear.end().distanceTo(start) == 1100, "Clear vertical column cut short");
            AirWeapons.shoot(level, gun, p, up, gun.range(), 38);
        }
        int after = source.getLoadedChunksCount();
        t.assertTrue(source.getChunkNow(firstMissing, cz) == null && before == after,
                "AA sight or firing loaded new chunks: " + before + " to " + after);
        System.out.println("AA loaded-only check: 80 sight samples + 80 shots, chunks " + before + " -> " + after
                + ", boundary at " + (firstMissing * 16 - start.x) + " horizontal blocks");
        gun.discard();
        level.removeBlock(sky(t).below(), false);
        t.succeed();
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
        var covered = AirWeapons.aim(level, craft, p, aim, AirWeapons.RANGE);
        t.assertTrue(covered.terrain() && covered.hit() == null, "Sight marked target behind wall");
        t.assertTrue(!craft.fire(player(t), aim), "Non-driver fired cannon");
        t.assertTrue(craft.fire(p, aim) && target.getHealth() == 100 && !craft.fire(p, aim), "Wall or cooldown ignored");
        t.assertTrue(craft.readyAt() == level.getGameTime() + 4, "Wrong cannon reload indication");
        level.removeBlock(block, false);
        t.assertTrue(AirWeapons.aim(level, craft, p, aim, AirWeapons.RANGE).hit() == target
                && target.getHealth() == 100, "Sight missed visible target or applied damage");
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

    /** Drive a real bomb release, including the survival ammo check, without detonating it in the test site. */
    public static void testBombRelease(GameTestHelper t, PlanetTestPlayer pilot, BlockPos at) {
        var level = pilot.serverLevel();
        var craft = ArmoredVehicles.BOMBER.get().create(level);
        craft.moveTo(at.getX() + .95, at.getY(), at.getZ() + .5, -90, 0);
        pilot.setGameMode(GameType.SURVIVAL);
        pilot.setYRot(-90);
        t.assertTrue(level.addFreshEntity(craft) && pilot.startRiding(craft), "Unable to board the bomber");
        try {
            craft.positionRider(pilot);
            t.assertTrue(pilot.blockPosition().equals(at.east()), "Cockpit must be ahead of the release column");
            craft.controls(pilot, Aircraft.FIRE);
            craft.tick();
            t.assertTrue(craft.readyAt() == 0, "Empty bomber fired");
            pilot.getInventory().setItem(8, new ItemStack(Items.TNT, 2));
            craft.controls(pilot, Aircraft.FIRE);
            craft.tick();
            t.assertTrue(craft.readyAt() == level.getGameTime() + 60 && pilot.getInventory().getItem(8).getCount() == 1,
                    "Bomb did not release from the vehicle trigger");
            t.assertTrue(level.getEntitiesOfClass(ImpactBomb.class, craft.getBoundingBox().inflate(3),
                    bomb -> bomb.getOwner() == pilot).size() == 1, "Expected one live bomb from the pilot");
        } finally {
            level.getEntitiesOfClass(ImpactBomb.class, craft.getBoundingBox().inflate(3),
                    bomb -> bomb.getOwner() == pilot).forEach(Entity::discard);
            craft.discard();
        }
    }

    @GameTest(template = "drift_empty", batch = "air_bombs", timeoutTicks = 140)
    public static void bomber(GameTestHelper t) {
        var p = player(t);
        var craft = deploy(t, p, true);
        var level = t.getLevel();
        var floor = sky(t).below(12);
        var deep = floor.below(26);
        level.setBlockAndUpdate(deep, Blocks.STONE.defaultBlockState());
        t.assertTrue(Vec3.atBottomCenterOf(deep.above()).equals(ImpactBomb.predict(craft).impact()),
                "Missed terrain more than two sections below the aircraft");
        level.removeBlock(deep, false);
        level.setBlockAndUpdate(floor, Blocks.DIRT.defaultBlockState());
        t.assertTrue(AirWeapons.bombAmmo(p).isEmpty() && !craft.fire(p, Vec3.ZERO), "Survival bomber ignored missing TNT");
        var ceiling = sky(t).below();
        level.setBlockAndUpdate(ceiling, Blocks.STONE.defaultBlockState());
        t.assertTrue(ImpactBomb.predict(craft).obstructed(), "Sight missed obstructed bomb bay");
        level.removeBlock(ceiling, false);
        var ledge = floor.above(2).east();
        craft.setPos(craft.position().add(.2, 0, 0));
        level.setBlockAndUpdate(ledge, Blocks.STONE_SLAB.defaultBlockState());
        var predicted = ImpactBomb.predict(craft).impact();
        t.assertTrue(predicted != null && Math.abs(predicted.y - ledge.getY() - .5) < .001,
                "Sight missed partial block under edge of bomb");
        level.removeBlock(ledge, false);
        craft.setPos(Vec3.atBottomCenterOf(sky(t)));
        t.assertTrue(Vec3.atBottomCenterOf(floor.above()).equals(ImpactBomb.predict(craft).impact()),
                "Incorrect vertical drop mark");
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TNT, 2));
        t.assertTrue(craft.fire(p, Vec3.ZERO) && !craft.fire(p, Vec3.ZERO)
                && p.getMainHandItem().getCount() == 1, "Bomb consumption or cooldown");
        t.assertTrue(craft.readyAt() == level.getGameTime() + 60, "Wrong bomb reload indication");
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
            t.assertTrue(kit.has(DataComponents.CUSTOM_DATA) && kit.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getFloat("Hull") == 313, "Recovered kit lost hull damage");
            level.removeBlock(pad, false);
            t.succeed();
        });
    }

    @GameTest(template = "drift_empty", batch = "air_workbench")
    public static void workbench(GameTestHelper t) {
        var level = t.getLevel();
        var grid = new TransientCraftingContainer(player(t).inventoryMenu, 3, 3);
        var steel = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("gtceu", "steel_block"));
        t.assertTrue(steel != null && steel != Items.AIR, "Missing steel block");
        for (boolean bomber : new boolean[] {false, true}) {
            var weapon = bomber ? Items.TNT : Items.DISPENSER;
            var engine = Propulsion.P01_ENGINE.get();
            var parts = new net.minecraft.world.item.Item[] {weapon, Items.TINTED_GLASS, weapon,
                    steel, ArmoredVehicles.HULL.get(), steel, engine, Propulsion.P01_AVIONICS.get(), engine};
            for (int i = 0; i < parts.length; ++i) grid.setItem(i, new ItemStack(parts[i]));
            var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid.asCraftInput(), level);
            var kit = (bomber ? ArmoredVehicles.BOMBER_KIT : ArmoredVehicles.FIGHTER_KIT).get();
            t.assertTrue(recipe.isPresent(), "Missing recipe for " + kit);
            var result = recipe.get().value().assemble(grid.asCraftInput(), level.registryAccess());
            t.assertTrue(result.is(kit) && result.getCount() == 1, "Wrong aircraft output " + result);
            grid.setItem(8, ItemStack.EMPTY);
            t.assertTrue(!recipe.get().value().matches(grid.asCraftInput(), level), "Accepted a missing engine");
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

    @GameTest(template = "drift_empty", batch = "air_ammo")
    public static void ammunition(GameTestHelper t) {
        var level = t.getLevel();
        var pad = sky(t).below();
        level.setBlockAndUpdate(pad, Blocks.STONE.defaultBlockState());
        for (boolean aa : new boolean[]{true, false}) {
            var p = player(t);
            var ammo = (aa ? ArmoredVehicles.AA_ROUND : ArmoredVehicles.FIELD_ROUND).get();
            var other = (aa ? ArmoredVehicles.FIELD_ROUND : ArmoredVehicles.AA_ROUND).get();
            for (int size : new int[]{2, 3}) {
                var grid = new TransientCraftingContainer(p.inventoryMenu, size, size);
                grid.setItem(size * size - 1, new ItemStack(aa ? Items.IRON_INGOT : Items.COPPER_INGOT));
                grid.setItem(0, new ItemStack(Items.GUNPOWDER));
                var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid.asCraftInput(), level);
                t.assertTrue(recipe.isPresent(), "Missing cartridge recipe " + ammo);
                var result = recipe.get().value().assemble(grid.asCraftInput(), level.registryAccess());
                t.assertTrue(result.is(ammo) && result.getCount() == (aa ? 2 : 4), "Incorrect output " + result);
                grid.setItem(0, ItemStack.EMPTY);
                t.assertTrue(!recipe.get().value().matches(grid.asCraftInput(), level), "Missing gunpowder was accepted");
            }
            var gun = (aa ? ArmoredVehicles.AA_GUN : ArmoredVehicles.FIELD_GUN).get().create(level);
            gun.moveTo(pad.above(), 0, 0);
            t.assertTrue(level.addFreshEntity(gun) && p.startRiding(gun), "Cannot board");
            gun.positionRider(p);
            p.setXRot(aa ? -60 : 0);
            var wrong = new ItemStack(other, 4);
            p.getInventory().setItem(0, wrong);
            gun.controls(p, Aircraft.FIRE);
            gun.tick();
            t.assertTrue(gun.readyAt() == 0 && wrong.getCount() == 4, "Fired with wrong ammo");
            var supply = new ItemStack(ammo, 3);
            p.getInventory().setItem(30, supply);
            gun.tick();
            gun.tick();
            t.assertTrue(gun.readyAt() > level.getGameTime() && supply.getCount() == 2
                    && wrong.getCount() == 4, "Shot, dry trigger or cooldown took wrong quantity");
            gun.discard();
        }
        level.removeBlock(pad, false);
        t.succeed();
    }

    @GameTest(template = "drift_empty", batch = "ground_range")
    public static void groundRange(GameTestHelper t) {
        var level = t.getLevel();
        var pad = sky(t).below();
        level.setBlockAndUpdate(pad, Blocks.STONE.defaultBlockState());
        // Prepare a loaded firing lane in the fixture. The weapons themselves must never load it.
        for (int i = 0; i <= 128; i += 16) level.getChunkAt(pad.south(i));
        for (var type : java.util.List.of(ArmoredVehicles.FIELD_GUN.get(), ArmoredVehicles.VEHICLE.get(),
                ArmoredVehicles.SPRING_TANK.get())) {
            var mount = type.create(level);
            mount.moveTo(pad.above(), 0, 0);
            var p = player(t);
            var round = new ItemStack(ArmoredVehicles.FIELD_ROUND.get());
            p.getInventory().setItem(6, round);
            t.assertTrue(level.addFreshEntity(mount) && p.startRiding(mount), "Cannot board " + type);
            mount.positionRider(p);
            var start = p.getEyePosition();
            var far = target(t, start.add(0, -.4, 111));
            var aim = AirWeapons.aim(level, mount, p, new Vec3(0, 0, 1), AirWeapons.FIELD_RANGE);
            t.assertTrue(aim.hit() == null && Math.abs(aim.end().distanceTo(start) - 110) < .01,
                    "Incorrect clear range for " + type + " " + start.distanceTo(aim.end()));
            var edge = target(t, start.add(0, -.4, 110));
            if (mount instanceof MountedGun gun) gun.controls(p, Aircraft.FIRE);
            else ((ArmoredVehicle) mount).controls(p, Aircraft.FIRE);
            mount.tick();
            t.assertTrue(edge.getHealth() == 82 && far.getHealth() == 100 && round.isEmpty(),
                    "Expected 18 damage at 110 and none at 111 for " + type);
            edge.discard();
            far.discard();
            mount.discard();
        }
        level.removeBlock(pad, false);
        t.succeed();
    }

    @GameTest(template = "drift_empty", batch = "air_guns")
    public static void mounts(GameTestHelper t) {
        var level = t.getLevel();
        var pad = sky(t).below();
        t.assertTrue(!MountedGun.inArc(true, 0) && !MountedGun.inArc(true,-29.99f)
                && MountedGun.inArc(true,-90), "Invalid anti-air limits");
        t.assertTrue(MountedGun.inArc(false, 90) && MountedGun.inArc(false, 0)
                && !MountedGun.inArc(false,-35.01f), "Invalid field gun limits");
        for (float elevation : new float[]{30, 32.5f, 35})
            t.assertTrue(MountedGun.inArc(true,-elevation) && MountedGun.inArc(false,-elevation),
                    "Low-pass coverage gap at " + elevation);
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
            t.assertTrue(gun.getBbWidth() >= (aa ? 2.1f : 1.75f), "Undersized emplacement");
            var axis = Vec3.directionFromRotation(aa ? -60 : 0, gun.getYRot());
            var pivot = start.add(0, gun.pivot() / 16.0, 0);
            var muzzle = gun.nextMuzzle(axis);
            var second = gun.nextMuzzle(axis);
            t.assertTrue(Math.abs(muzzle.subtract(pivot).dot(axis) - (aa ? 44 : 37) / 16.0) < .001
                    && Math.abs(second.distanceTo(muzzle) - (aa ? .625 : 0)) < .001,
                    "Tracer start does not match gun barrels");
            gun.interact(player, InteractionHand.MAIN_HAND);
            gun.positionRider(player);
            t.assertTrue(MountControls.occupied(player), "Operator did not mount");
            player.setGameMode(GameType.CREATIVE);
            player.getAbilities().instabuild = true;
            player.zza = 1;
            var low = target(t, player.getEyePosition().add(0,-.4,5));
            var high = target(t, player.getEyePosition().add(0,6,0));
            player.setXRot(aa ? 0 : -90);
            gun.controls(player, Aircraft.FIRE);
            gun.tick();
            t.assertTrue(high.getHealth() == 100 && low.getHealth() == 100 && gun.readyAt() == 0
                    && gun.getXRot() == (aa ? -30 : -35), "Out-of-arc shot or unclamped barrel");
            player.setXRot(aa ? -90 : 0);
            gun.tick();
            gun.tick();
            t.assertTrue(aa ? high.getHealth() >= 55 && high.getHealth() <= 62 && low.getHealth() == 100
                    : low.getHealth() == 82 && high.getHealth() == 100, "Mount damage or cooldown "
                    + high.getHealth() + "/" + low.getHealth());
            t.assertTrue(gun.readyAt() == level.getGameTime() + 4 && gun.range() == (aa ? 1100 : 110),
                    "Incorrect gun reload or sight range");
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
        t.assertTrue(afterWall == 112, "Overspeed crash did not scale with lost speed " + afterWall);
        level.removeBlock(wall,false);
        p.stopRiding();
        var floor = start.below(16);
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        t.runAfterDelay(36, () -> {
            plane.addAdditionalSaveData(tag);
            t.assertTrue(plane.onGround() && tag.getFloat("Hull") <= afterWall - 30, "No hard landing damage");
            plane.discard();
            level.removeBlock(floor,false);
            t.succeed();
        });
    }

    @GameTest(template = "drift_empty", batch = "air_pitch")
    public static void fighterElevation(GameTestHelper t) {
        for (boolean bomber : new boolean[]{false, true}) {
            var p = player(t);
            var plane = deploy(t, p, bomber);
            p.setXRot(-90);
            plane.tick();
            t.assertTrue(plane.getXRot() == (bomber ? -6 : -3), "Nose-up response incorrect");
            for (int i = 0; i < 30; i++) plane.tick();
            t.assertTrue(Math.abs(plane.getXRot() + (bomber ? 60 : 30)) < .1, "Pitch limit incorrect");
            if (!bomber) {
                p.setXRot(-30.01f);
                t.assertTrue(!plane.fire(p, p.getLookAngle()) && plane.readyAt() == 0, "Shot above elevation limit");
                p.setXRot(-30);
                t.assertTrue(plane.fire(p, p.getLookAngle()), "Cannot fire at 30 degrees");
            }
            p.setXRot(60);
            for (int i = 0; i < 42; i++) plane.tick();
            t.assertTrue(plane.getXRot() > 59.9, "Dive control lost");
            plane.discard();
        }
        t.succeed();
    }

    @GameTest(template = "drift_empty", batch = "air_crash")
    public static void crashSeverity(GameTestHelper t) {
        var level = t.getLevel();
        var wall = sky(t).south(3);
        var saved = new net.minecraft.nbt.CompoundTag();
        for (boolean bomber : new boolean[]{false, true}) {
            var p = player(t);
            var plane = deploy(t, p, bomber);
            level.setBlockAndUpdate(wall, Blocks.OBSIDIAN.defaultBlockState());
            int full = Aircraft.maxHull(bomber);
            double speed = bomber ? .64 : .92;
            p.zza = 1;
            plane.setDeltaMovement(0, 0, speed);
            plane.tick();
            plane.addAdditionalSaveData(saved);
            t.assertTrue(plane.horizontalCollision && saved.getFloat("Hull") == full * .7f,
                    "Head-on impact should cost 30 percent, remaining " + saved.getFloat("Hull"));
            // Holding forward at rest or sliding parallel to the wall must not keep taking damage.
            plane.tick();
            p.zza = 0;
            plane.setDeltaMovement(.85, 0, .16);
            plane.tick();
            plane.addAdditionalSaveData(saved);
            t.assertTrue(saved.getFloat("Hull") == full * .7f, "Scraping or pushing against a wall damaged hull");
            level.removeBlock(wall, false);
            plane.discard();
            var landing = deploy(t, player(t), bomber);
            var pad = sky(t).below(3);
            level.setBlockAndUpdate(pad, Blocks.STONE.defaultBlockState());
            landing.setDeltaMovement(0, -1.4, 0);
            for (int i = 0; i < 7; i++) landing.tick();
            landing.addAdditionalSaveData(saved);
            t.assertTrue(landing.getY() == pad.getY() + 1 && saved.getFloat("Hull") == full, "Short drop damaged hull");
            level.removeBlock(pad, false);
            landing.discard();
        }
        t.succeed();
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
