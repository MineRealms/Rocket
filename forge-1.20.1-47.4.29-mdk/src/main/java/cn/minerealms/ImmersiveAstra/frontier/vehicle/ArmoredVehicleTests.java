package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.TagKey;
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

@GameTestHolder(ExampleMod.MODID)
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
        var level = test.getLevel();
        var pos = test.absolutePos(location);
        var vehicle = ArmoredVehicles.VEHICLE.get().create(level);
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
