package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.planet.PlanetTestPlayer;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.TagKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Astra.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ArmoredVehicleTests {
    @GameTest(template = "drift_empty", batch = "armored_vehicle_recipes")
    public static void steelPartsBuildAndDeployFullSizeVehicle(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var driver = driver(test);
        var steel = level.registryAccess().registryOrThrow(Registries.ITEM)
                .getTag(TagKey.create(Registries.ITEM, ArmoredVehicles.id("vehicle_steel_blocks")))
                .orElseThrow().get(0).value();
        assertRecipe(test, driver, ArmoredVehicles.TRACK.get(),
                steel, Items.IRON_BLOCK, steel, Items.IRON_BLOCK, Items.PISTON, Items.IRON_BLOCK, steel, Items.IRON_BLOCK, steel);
        assertRecipe(test, driver, ArmoredVehicles.HULL.get(),
                steel, steel, steel, steel, Items.IRON_DOOR, steel, steel, steel, steel);
        assertRecipe(test, driver, ArmoredVehicles.KIT.get(), ArmoredVehicles.TRACK.get(), ArmoredVehicles.HULL.get(), ArmoredVehicles.TRACK.get());

        var ground = test.absolutePos(new BlockPos(5, 2, 4));
        driver.setPos(Vec3.atBottomCenterOf(ground.above().north(3)));
        driver.setYRot(0);
        var kit = new ItemStack(ArmoredVehicles.KIT.get());
        driver.setItemInHand(InteractionHand.MAIN_HAND, kit);
        var context = new UseOnContext(driver, InteractionHand.MAIN_HAND,
                new BlockHitResult(ground.getCenter().add(0, .5, 0), Direction.UP, ground, false));
        level.setBlockAndUpdate(ground.above().south(), Blocks.IRON_BLOCK.defaultBlockState());
        test.assertTrue(!kit.useOn(context).consumesAction() && kit.getCount() == 1,
                "Deployment overlapped another block or consumed the kit without spawning");
        level.removeBlock(ground.above().south(), false);
        test.assertTrue(kit.useOn(context).consumesAction() && kit.isEmpty(), "The kit did not deploy on clear ground");
        var vehicles = level.getEntities(ArmoredVehicles.VEHICLE.get(), new AABB(ground).inflate(3), entity -> true);
        test.assertTrue(vehicles.size() == 1, "Deployment must create exactly one physical vehicle");
        var box = vehicles.get(0).getBoundingBox();
        test.assertTrue(box.getXsize() == 2 && box.getYsize() == 2 && box.getZsize() == 3
                && vehicles.get(0).canBeCollidedWith(), "The vehicle has incorrect dimensions or no hull collision");
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "armored_vehicle_terrain", timeoutTicks = 120)
    public static void mountedDriverBreaksWoodAndRockButStopsAtIron(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var driver = driver(test);
        var vehicle = vehicle(test, new BlockPos(5, 3, 3), driver);
        var wood = test.absolutePos(new BlockPos(5, 3, 5));
        var rock = test.absolutePos(new BlockPos(5, 4, 5));
        var deep = test.absolutePos(new BlockPos(5, 3, 7));
        var iron = test.absolutePos(new BlockPos(5, 3, 11));
        level.setBlockAndUpdate(wood, Blocks.OAK_LOG.defaultBlockState());
        level.setBlockAndUpdate(rock, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(deep, Blocks.DEEPSLATE.defaultBlockState());
        level.setBlockAndUpdate(iron, Blocks.IRON_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(iron.above(), Blocks.OBSIDIAN.defaultBlockState());
        test.succeedWhen(() -> {
            driver.setPlayerInput(0, 1, false, false);
            test.assertTrue(level.isEmptyBlock(wood) && level.isEmptyBlock(rock) && level.isEmptyBlock(deep),
                    "The mounted vehicle did not break softer blocks along its route");
            test.assertTrue(vehicle.horizontalCollision && vehicle.getZ() > iron.getZ() - 1.6,
                    "The vehicle did not reach and stop at the hard barrier");
            test.assertTrue(level.getBlockState(iron).is(Blocks.IRON_BLOCK)
                    && level.getBlockState(iron.above()).is(Blocks.OBSIDIAN)
                    && vehicle.getBoundingBox().maxZ <= iron.getZ() + .001,
                    "The vehicle broke or drove through a block at or above iron hardness");
        });
    }

    @GameTest(template = "drift_empty", batch = "armored_vehicle_protection")
    public static void blockedBreakEventsStopTheRam(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var driver = driver(test);
        var vehicle = vehicle(test, new BlockPos(5, 3, 3), driver);
        var protectedBlock = test.absolutePos(new BlockPos(5, 3, 5));
        level.setBlockAndUpdate(protectedBlock, Blocks.OAK_PLANKS.defaultBlockState());
        var permission = new CancelBreak(protectedBlock);
        NeoForge.EVENT_BUS.register(permission);
        try {
            VehicleImpact.breakAhead(vehicle, level, driver, new Vec3(0, 0, .30));
            test.assertTrue(permission.attempted && level.getBlockState(protectedBlock).is(Blocks.OAK_PLANKS),
                    "The ram bypassed the driver's Forge block-break protection");
        } finally {
            NeoForge.EVENT_BUS.unregister(permission);
        }
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "armored_vehicle_crush", timeoutTicks = 110)
    public static void mountedVehicleDealsThirtyCrushDamage(GameTestHelper test) {
        floor(test);
        var driver = driver(test);
        var vehicle = vehicle(test, new BlockPos(5, 3, 3), driver);
        var victim = test.spawnWithNoFreeWill(EntityType.IRON_GOLEM, new BlockPos(5, 3, 9));
        var bystander = test.spawnWithNoFreeWill(EntityType.IRON_GOLEM, new BlockPos(2, 3, 9));
        float health = victim.getHealth();
        float otherHealth = bystander.getHealth();
        test.succeedWhen(() -> {
            driver.setPlayerInput(0, 1, false, false);
            test.assertTrue(victim.getHealth() < health, "A moving armored vehicle did not hit the target");
            test.assertTrue(victim.getHealth() == health - 30 && bystander.getHealth() == otherHealth
                    && vehicle.hasPassenger(driver), "The crash did not deal exactly 30 base damage within its hull");
        });
    }

    @GameTest(template = "drift_empty", batch = "armored_vehicle_climb", timeoutTicks = 140)
    public static void climbingClearsOneBlockAndPreservesTheTerrain(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var driver = driver(test);
        var vehicle = vehicle(test, new BlockPos(5, 3, 3), driver);
        var ramp = test.absolutePos(new BlockPos(5, 3, 5));
        var wall = test.absolutePos(new BlockPos(5, 4, 9));
        for (BlockPos pos : BlockPos.betweenClosed(ramp.west(), ramp.east().south(4))) {
            level.setBlockAndUpdate(pos, Blocks.OAK_PLANKS.defaultBlockState());
        }
        for (BlockPos pos : BlockPos.betweenClosed(wall.west(), wall.above().east())) {
            level.setBlockAndUpdate(pos, Blocks.OAK_LOG.defaultBlockState());
        }

        vehicle.toggleClimbing(driver);
        test.assertTrue(vehicle.climbing(), "The driver could not enable climbing");
        driver.setPlayerInput(0, 1, true, false);
        test.assertTrue(vehicle.climbing(), "Jump input must leave climb mode alone");
        driver.setPlayerInput(0, 1, false, false);
        VehicleImpact.breakAhead(vehicle, level, driver, new Vec3(0, 0, .30));
        test.assertTrue(level.getBlockState(ramp).is(Blocks.OAK_PLANKS), "Climb mode bypassed the block-break restriction");

        test.succeedWhen(() -> {
            test.assertTrue(vehicle.getY() >= ramp.getY() + .99 && vehicle.getZ() >= wall.getZ() - 1.7
                    && vehicle.horizontalCollision, "The vehicle did not climb the step and stop at the tall wall");
            test.assertTrue(vehicle.getBoundingBox().maxZ <= wall.getZ() + .001
                    && level.getBlockState(ramp).is(Blocks.OAK_PLANKS) && level.getBlockState(wall).is(Blocks.OAK_LOG),
                    "Climb mode broke the terrain or clipped through the wall");

            var saved = vehicle.saveWithoutId(new net.minecraft.nbt.CompoundTag());
            var restored = ArmoredVehicles.VEHICLE.get().create(level);
            restored.load(saved);
            test.assertTrue(restored.climbing() && restored.maxUpStep() > 1, "Climb mode did not survive a save/load");
            vehicle.toggleClimbing(driver);
            test.assertTrue(!vehicle.climbing() && vehicle.maxUpStep() < 1, "The next press did not restore drive mode");
        });
    }

    @GameTest(template = "drift_empty", batch = "armored_vehicle_clearance", timeoutTicks = 110)
    public static void riderAndHullStopAtLowCeilings(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var driver = driver(test);
        var vehicle = vehicle(test, new BlockPos(5, 3, 3), driver);
        var ceiling = test.absolutePos(new BlockPos(5, 5, 7));
        for (BlockPos pos : BlockPos.betweenClosed(ceiling.west(), ceiling.east().south(2))) {
            level.setBlockAndUpdate(pos, Blocks.IRON_BLOCK.defaultBlockState());
        }
        test.succeedWhen(() -> {
            test.assertTrue(vehicle.horizontalCollision && vehicle.getZ() > ceiling.getZ() - 1.6,
                    "The driver did not reach the low overhang");
            test.assertTrue(vehicle.getBoundingBox().maxZ <= ceiling.getZ() + .001
                    && vehicle.getBoundingBox().maxY >= driver.getBoundingBox().maxY - .001
                    && level.noCollision(driver, driver.getBoundingBox()), "The chassis or rider clipped into the overhang");
            var safe = vehicle.getDismountLocationForPassenger(driver);
            test.assertTrue(!vehicle.getBoundingBox().contains(safe) && safe.y < vehicle.getBoundingBox().maxY,
                    "Dismount must choose open ground beside the vehicle when available");
        });
    }

    @GameTest(template = "drift_empty", batch = "spring_tank_craft")
    public static void threeSteelSpringsUpgradeTheExistingKit(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var driver = driver(test);
        var steelSpring = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:steel_spring"));
        test.assertTrue(steelSpring != null && steelSpring != Items.AIR, "The GregTech steel spring is missing");
        var grid = new TransientCraftingContainer(new CraftingMenu(0, driver.getInventory()), 3, 3);
        var base = ArmoredVehicles.KIT.get().getDefaultInstance();
        CustomData.update(DataComponents.CUSTOM_DATA, base, tag -> tag.putFloat("HullIntegrity", 49));
        CustomData.update(DataComponents.CUSTOM_DATA, base, tag -> tag.putFloat("HullMaxIntegrity", 300));
        CustomData.update(DataComponents.CUSTOM_DATA, base, tag -> tag.putBoolean("ClimbMode", true));
        grid.setItem(1, base);
        grid.setItem(3, new ItemStack(steelSpring));
        grid.setItem(5, new ItemStack(steelSpring));
        var recipes = level.getRecipeManager();
        test.assertTrue(recipes.getRecipeFor(RecipeType.CRAFTING, grid.asCraftInput(), level).isEmpty(), "Two springs must not upgrade the kit");
        grid.setItem(7, new ItemStack(Items.IRON_INGOT));
        test.assertTrue(recipes.getRecipeFor(RecipeType.CRAFTING, grid.asCraftInput(), level).isEmpty(), "A non-spring ingredient was accepted");
        grid.setItem(7, new ItemStack(steelSpring));
        var recipe = recipes.getRecipeFor(RecipeType.CRAFTING, grid.asCraftInput(), level).orElseThrow();
        var upgraded = recipe.value().assemble(grid.asCraftInput(), level.registryAccess());
        test.assertTrue(upgraded.is(ArmoredVehicles.SPRING_KIT.get()) && upgraded.getCount() == 1
                && upgraded.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getFloat("HullIntegrity") == 49 && upgraded.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getBoolean("ClimbMode"),
                "The upgrade did not produce one spring tank with the original vehicle state");

        var ground = test.absolutePos(new BlockPos(5, 2, 7));
        driver.setPos(Vec3.atBottomCenterOf(ground.above().north(3)));
        driver.setItemInHand(InteractionHand.MAIN_HAND, upgraded);
        var context = new UseOnContext(driver, InteractionHand.MAIN_HAND,
                new BlockHitResult(ground.getCenter().add(0, .5, 0), Direction.UP, ground, false));
        test.assertTrue(upgraded.useOn(context).consumesAction() && upgraded.isEmpty(), "The upgraded kit did not deploy");
        var spawned = level.getEntities(ArmoredVehicles.SPRING_TANK.get(), new AABB(ground).inflate(3), entity -> true);
        test.assertTrue(spawned.size() == 1 && spawned.get(0).springTank() && spawned.get(0).climbing()
                && spawned.get(0).integrity() == 49 && spawned.get(0).getPickResult().is(ArmoredVehicles.SPRING_KIT.get()),
                "Deployment or pickup did not preserve the spring tank variant and saved vehicle state");
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "spring_tank_jump", timeoutTicks = 100)
    public static void onlyTheSpringTankJumpsOnSpace(GameTestHelper test) {
        floor(test);
        var springDriver = driver(test);
        var standardDriver = driver(test);
        var spring = vehicle(test, new BlockPos(3, 3, 5), springDriver, ArmoredVehicles.SPRING_TANK.get());
        var ordinary = vehicle(test, new BlockPos(7, 3, 5), standardDriver);
        var stranger = driver(test);
        double ground = spring.getY();
        springDriver.setPlayerInput(0, 0, false, false);
        standardDriver.setPlayerInput(0, 0, false, false);
        spring.toggleClimbing(stranger);
        test.assertTrue(!spring.climbing(), "A non-driver was able to switch modes");
        spring.toggleClimbing(springDriver);

        test.runAfterDelay(4, () -> {
            test.assertTrue(spring.onGround() && ordinary.onGround(), "The vehicles must start on firm ground");
            springDriver.setPlayerInput(0, 0, true, false);
            standardDriver.setPlayerInput(0, 0, true, false);
        });
        test.runAfterDelay(9, () -> {
            test.assertTrue(spring.getY() > ground + 1.5 && ordinary.getY() == ground,
                    "Space must lift the spring tank and leave the ordinary hull supported");
            test.assertTrue(spring.climbing() && !ordinary.climbing(), "Space changed the climbing mode");
            // Pressing again in midair cannot chain another jump.
            springDriver.setPlayerInput(0, 0, false, false);
            springDriver.setPlayerInput(0, 0, true, false);
        });
        test.runAfterDelay(29, () -> {
            test.assertTrue(spring.onGround() && spring.getY() == ground, "An air press was buffered into a second jump on landing");
            springDriver.setPlayerInput(0, 0, true, false);
        });
        test.runAfterDelay(33, () -> {
            test.assertTrue(spring.getY() == ground, "Holding jump should not keep bouncing");
            springDriver.setPlayerInput(0, 0, false, false);
            springDriver.setPlayerInput(0, 0, true, false);
        });
        test.runAfterDelay(38, () -> {
            test.assertTrue(spring.getY() > ground + 1.5, "The spring tank could not jump again after landing");
            test.succeed();
        });
    }

    @GameTest(template = "drift_empty", batch = "armor_health")
    public static void hullMigrationAndRecovery(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var source = level.damageSources().generic();
        var floor = test.absolutePos(new BlockPos(5, 2, 6));
        for (var type : java.util.List.of(ArmoredVehicles.VEHICLE.get(), ArmoredVehicles.SPRING_TANK.get())) {
            var tank = type.create(level);
            test.assertTrue(tank.integrity() == 300, "Fresh hull must have 300 HP");
            var old = new net.minecraft.nbt.CompoundTag();
            old.putFloat("HullIntegrity", 80);
            tank.readAdditionalSaveData(old);
            test.assertTrue(tank.integrity() == 300, "Legacy full hull was damaged on upgrade");
            old.putFloat("HullIntegrity", 40);
            old.putBoolean("ClimbMode", true);
            tank.readAdditionalSaveData(old);
            test.assertTrue(tank.integrity() == 150 && tank.climbing(), "Legacy hull percentage lost");
            tank.hurt(source, 101);
            var saved = new net.minecraft.nbt.CompoundTag();
            tank.addAdditionalSaveData(saved);
            long weaponReady = level.getGameTime() + 1;
            saved.putLong("WeaponReady", weaponReady);
            tank.readAdditionalSaveData(saved);
            test.assertTrue(tank.integrity() == 49, "Reopening the world healed the tank");
            var owner = driver(test);
            tank.setPos(Vec3.atBottomCenterOf(floor.above()));
            level.addFreshEntity(tank);
            VehicleRecovery.claim(tank, owner);
            owner.setPos(tank.position());
            test.assertTrue(owner.startRiding(tank) && VehicleRecovery.recover(tank, owner),
                    "Owner could not recover the vehicle");
            var kit = owner.getMainHandItem();
            owner.setPos(Vec3.atBottomCenterOf(floor.above().north(3)));
            var context = new UseOnContext(owner, InteractionHand.MAIN_HAND,
                    new BlockHitResult(floor.getCenter().add(0, .5, 0), Direction.UP, floor, false));
            test.assertTrue(kit.useOn(context).consumesAction(), "Could not deploy recovered vehicle");
            var restored = level.getEntities(type, new AABB(floor).inflate(3), e -> true);
            test.assertTrue(restored.size() == 1 && restored.get(0).integrity() == 49 && restored.get(0).climbing(),
                    "Packing or redeploying restored hull points");
            var deployed = restored.get(0);
            test.assertTrue(deployed.readyAt() == weaponReady,
                    "Packing or redeploying bypassed the weapon cooldown");
            deployed.hurt(source, 48);
            test.assertTrue(!deployed.isRemoved() && deployed.integrity() == 1, "Destroyed with one HP remaining");
            var attacker = driver(test);
            attacker.setGameMode(GameType.CREATIVE);
            attacker.getAbilities().instabuild = true;
            deployed.hurt(level.damageSources().playerAttack(attacker), .5f);
            test.assertTrue(!deployed.isRemoved() && deployed.integrity() == .5f, "Creative damage bypassed the hull");
            deployed.hurt(source, .5f);
            test.assertTrue(deployed.isRemoved(), "Vehicle survived zero HP");
        }
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "armor_turret")
    public static void turretFollowsDriverAndStopsAtWalls(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var driver = driver(test);
        var stranger = driver(test);
        var tank = vehicle(test, new BlockPos(5, 3, 4), driver);
        driver.setPlayerInput(0, 0, false, false);
        tank.setYRot(90);
        driver.setYRot(0);
        driver.setXRot(0);
        tank.positionRider(driver);
        tank.tick();
        var box = tank.getBoundingBox();
        var rider = driver.getBoundingBox();
        test.assertTrue(box.contains(rider.minX, rider.minY, rider.minZ)
                && box.contains(rider.maxX, rider.maxY, rider.maxZ)
                && Math.abs(driver.getEyeY() - tank.getY() - ArmoredVehicle.GUN_HEIGHT) < .01,
                "Driver exposed outside armor or sight misaligned");
        var target = test.spawnWithNoFreeWill(EntityType.IRON_GOLEM, new BlockPos(5, 3, 12));
        float hp = target.getHealth();
        tank.controls(stranger, Aircraft.FIRE);
        tank.tick();
        test.assertTrue(tank.readyAt() == 0, "Passenger validation failed");
        var wrong = new ItemStack(ArmoredVehicles.AA_ROUND.get(), 2);
        driver.setItemInHand(InteractionHand.MAIN_HAND, wrong);
        tank.controls(driver, Aircraft.FIRE);
        tank.tick();
        test.assertTrue(tank.readyAt() == 0 && wrong.getCount() == 2 && target.getHealth() == hp,
                "Turret fired with anti-air ammunition");
        var rounds = new ItemStack(ArmoredVehicles.FIELD_ROUND.get(), 2);
        driver.setItemInHand(InteractionHand.OFF_HAND, rounds);
        driver.setXRot(-36);
        tank.controls(driver, Aircraft.FIRE);
        tank.tick();
        test.assertTrue(tank.readyAt() == 0 && !ArmoredVehicle.inArc(13) && ArmoredVehicle.inArc(-35)
                && ArmoredVehicle.inArc(12), "Elevation stops incorrect");
        driver.setXRot(0);
        tank.tick();
        test.assertTrue(target.getHealth() == hp - 18 && tank.getYRot() == 90, "Turret did not fire independently of hull");
        long ready = tank.readyAt();
        tank.tick();
        test.assertTrue(ready == level.getGameTime() + 8 && target.getHealth() == hp - 18
                && wrong.getCount() == 2 && rounds.getCount() == 1, "Reload or wrong ammo consumption");
        var copy = ArmoredVehicles.VEHICLE.get().create(level);
        copy.readAdditionalSaveData(tank.getPickResult().getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag());
        test.assertTrue(copy.readyAt() == ready, "Recovery reset turret reload");
        var wall = test.absolutePos(new BlockPos(5, 5, 5));
        level.setBlockAndUpdate(wall, Blocks.IRON_BLOCK.defaultBlockState());
        test.runAfterDelay(5, () -> {
            test.assertTrue(tank.readyAt() == ready && rounds.getCount() == 1, "Turret fired before 8 ticks");
            tank.controls(driver, Aircraft.FIRE);
        });
        test.runAfterDelay(9, () -> {
            test.assertTrue(tank.readyAt() == ready + 8 && rounds.isEmpty()
                    && target.getHealth() == hp - 18 && level.getBlockState(wall).is(Blocks.IRON_BLOCK),
                    "Turret fired through a wall inside its barrel");
            level.removeBlock(wall, false);
            tank.controls(driver, Aircraft.FIRE);
            driver.stopRiding();
            stranger.setGameMode(GameType.CREATIVE);
            stranger.getAbilities().instabuild = true;
            test.assertTrue(stranger.startRiding(tank), "Could not change drivers");
            stranger.setYRot(0);
            stranger.setXRot(0);
        });
        test.runAfterDelay(18, () -> {
            test.assertTrue(target.getHealth() == hp - 18, "Old trigger input survived handoff");
            tank.controls(stranger, Aircraft.FIRE);
        });
        test.runAfterDelay(20, () -> {
            test.assertTrue(target.getHealth() == hp - 36, "Creative driver cannot fire without ammunition");
            test.succeed();
        });
    }

    @GameTest(template = "drift_empty", batch = "armor_steering")
    public static void steering(GameTestHelper test) {
        floor(test);
        for (var type : java.util.List.of(ArmoredVehicles.VEHICLE.get(), ArmoredVehicles.SPRING_TANK.get())) {
            var driver = driver(test);
            var tank = vehicle(test, new BlockPos(5, 3, 5), driver, type);
            var start = tank.position();
            driver.setPlayerInput(1, 0, false, false);
            for (int i = 0; i < 4; i++) tank.tick();
            float pivot = -tank.getYRot();
            test.assertTrue(pivot > 13 && tank.position().subtract(start).horizontalDistance() < .001,
                    "Pivot should turn without driving forward");
            driver.setPlayerInput(0, 1, false, false);
            for (int i = 0; i < 9; i++) tank.tick();
            var yaw = tank.getYRot();
            driver.setPlayerInput(1, 1, false, false);
            for (int i = 0; i < 4; i++) tank.tick();
            float movingTurn = yaw - tank.getYRot();
            test.assertTrue(movingTurn > 0 && movingTurn < pivot && tank.getZ() > start.z + 2,
                    "High speed steering must turn more gently than a pivot");
            driver.setPlayerInput(0, -1, false, false);
            for (int i = 0; i < 4; i++) tank.tick();
            test.assertTrue(tank.getDeltaMovement().horizontalDistance() < .001, "Reversal did not brake first");
            var stop = tank.position();
            yaw = tank.getYRot();
            driver.setPlayerInput(1, -1, false, false);
            for (int i = 0; i < 4; i++) tank.tick();
            test.assertTrue(tank.getYRot() > yaw && tank.getZ() < stop.z, "Reverse must steer the rear left");
            tank.discard();
        }
        test.succeed();
    }

    private static void assertRecipe(GameTestHelper test, PlanetTestPlayer driver, Item output, Item... ingredients) {
        var level = test.getLevel();
        var grid = new TransientCraftingContainer(new CraftingMenu(0, driver.getInventory()), 3, 3);
        for (int slot = 0; slot < ingredients.length; slot++) grid.setItem(slot, new ItemStack(ingredients[slot]));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid.asCraftInput(), level);
        test.assertTrue(recipe.isPresent() && recipe.orElseThrow().value().assemble(grid.asCraftInput(), level.registryAccess()).is(output),
                "The armored vehicle recipe for " + output + " is missing or incorrect");
    }

    private static PlanetTestPlayer driver(GameTestHelper test) {
        return PlanetTestPlayer.create(test.getLevel(), "VehicleDriver");
    }

    private static ArmoredVehicle vehicle(GameTestHelper test, BlockPos location, PlanetTestPlayer driver) {
        return vehicle(test, location, driver, ArmoredVehicles.VEHICLE.get());
    }

    private static ArmoredVehicle vehicle(GameTestHelper test, BlockPos location, PlanetTestPlayer driver, EntityType<ArmoredVehicle> type) {
        var level = test.getLevel();
        var pos = test.absolutePos(location);
        var vehicle = type.create(level);
        vehicle.setPos(Vec3.atBottomCenterOf(pos));
        test.assertTrue(level.addFreshEntity(vehicle), "Could not spawn the armored vehicle");
        driver.setPos(Vec3.atBottomCenterOf(pos.north(2)));
        test.assertTrue(driver.startRiding(vehicle), "A player could not board the armored vehicle");
        driver.setPlayerInput(0, 1, false, false);
        return vehicle;
    }

    private static void floor(GameTestHelper test) {
        for (var pos : BlockPos.betweenClosed(new BlockPos(1, 2, 1), new BlockPos(8, 2, 15)))
            test.setBlock(pos, Blocks.STONE);
    }

    public static final class CancelBreak {
        private final BlockPos pos;
        private boolean attempted;

        CancelBreak(BlockPos pos) { this.pos = pos; }

        @SubscribeEvent public void deny(BlockEvent.BreakEvent event) {
            if (!pos.equals(event.getPos())) return;
            attempted = true;
            event.setCanceled(true);
        }
    }
}
