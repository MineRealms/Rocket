package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.IA;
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
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(IA.MODID)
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
        MinecraftForge.EVENT_BUS.register(permission);
        try {
            VehicleImpact.breakAhead(vehicle, level, driver, new Vec3(0, 0, .30));
            test.assertTrue(permission.attempted && level.getBlockState(protectedBlock).is(Blocks.OAK_PLANKS),
                    "The ram bypassed the driver's Forge block-break protection");
        } finally {
            MinecraftForge.EVENT_BUS.unregister(permission);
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
        var steelSpring = ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("gtceu:steel_spring"));
        test.assertTrue(steelSpring != null && steelSpring != Items.AIR, "The GregTech steel spring is missing");
        var grid = new TransientCraftingContainer(new CraftingMenu(0, driver.getInventory()), 3, 3);
        var base = ArmoredVehicles.KIT.get().getDefaultInstance();
        base.getOrCreateTag().putFloat("HullIntegrity", 49);
        base.getOrCreateTag().putBoolean("ClimbMode", true);
        grid.setItem(1, base);
        grid.setItem(3, new ItemStack(steelSpring));
        grid.setItem(5, new ItemStack(steelSpring));
        var recipes = level.getRecipeManager();
        test.assertTrue(recipes.getRecipeFor(RecipeType.CRAFTING, grid, level).isEmpty(), "Two springs must not upgrade the kit");
        grid.setItem(7, new ItemStack(Items.IRON_INGOT));
        test.assertTrue(recipes.getRecipeFor(RecipeType.CRAFTING, grid, level).isEmpty(), "A non-spring ingredient was accepted");
        grid.setItem(7, new ItemStack(steelSpring));
        var recipe = recipes.getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow();
        var upgraded = recipe.assemble(grid, level.registryAccess());
        test.assertTrue(upgraded.is(ArmoredVehicles.SPRING_KIT.get()) && upgraded.getCount() == 1
                && upgraded.getTag().getFloat("HullIntegrity") == 49 && upgraded.getTag().getBoolean("ClimbMode"),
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

    private static void assertRecipe(GameTestHelper test, FakePlayer driver, Item output, Item... ingredients) {
        var level = test.getLevel();
        var grid = new TransientCraftingContainer(new CraftingMenu(0, driver.getInventory()), 3, 3);
        for (int slot = 0; slot < ingredients.length; slot++) grid.setItem(slot, new ItemStack(ingredients[slot]));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level);
        test.assertTrue(recipe.isPresent() && recipe.orElseThrow().assemble(grid, level.registryAccess()).is(output),
                "The armored vehicle recipe for " + output + " is missing or incorrect");
    }

    private static FakePlayer driver(GameTestHelper test) {
        var player = new FakePlayer(test.getLevel(), new GameProfile(UUID.randomUUID(), "VehicleDriver"));
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static ArmoredVehicle vehicle(GameTestHelper test, BlockPos location, FakePlayer driver) {
        return vehicle(test, location, driver, ArmoredVehicles.VEHICLE.get());
    }

    private static ArmoredVehicle vehicle(GameTestHelper test, BlockPos location, FakePlayer driver, EntityType<ArmoredVehicle> type) {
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
