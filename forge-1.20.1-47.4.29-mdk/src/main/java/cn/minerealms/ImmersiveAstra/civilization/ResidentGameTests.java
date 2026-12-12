package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.lunar.village.LunarVillage;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.FillBucketEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(ExampleMod.MODID)
@PrefixGameTestTemplate(false)
public final class ResidentGameTests {
    @GameTest(template = "drift_empty")
    public static void onlyWitnessedActionsInAnAlienClaimAlert(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(5, 3, 5));
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var porter = test.spawn(Civilization.PORTER.get(), new BlockPos(6, 3, 5));
        porter.restrictTo(post, 10);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "StationVisitor"));
        player.setGameMode(GameType.SURVIVAL);
        var box = post.offset(2, 0, 2);
        level.setBlockAndUpdate(box, Blocks.CHEST.defaultBlockState());
        var neighbor = post.offset(7, 0, 0);
        player.setPos(neighbor.getX() + .5, neighbor.getY(), neighbor.getZ() + .5);
        test.assertTrue(!breaking(test, player, neighbor), "An action outside the selected claim was blocked");

        var hidden = post.offset(2, -2, 2);
        player.setPos(hidden.getX() + .5, hidden.getY() - .7, hidden.getZ() + .5);
        test.assertTrue(!breaking(test, player, hidden), "A solid floor did not prevent a witness");
        test.assertTrue(!porter.residentBehavior().reportedPlayer(player), "The resident recorded an unseen trespasser");

        player.setPos(box.getX() + .5, box.getY(), box.getZ() - .5);
        var click = new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, box, hit(box));
        AlienTerritory.openBox(click);
        test.assertTrue(click.isCanceled() && porter.residentBehavior().reportedPlayer(player),
                "A resident failed to register a witnessed chest opening");
        test.assertTrue(breaking(test, player, box), "A witnessed break inside the claim succeeded");

        var placed = post.offset(2, 0, 1);
        var snapshot = BlockSnapshot.create(level.dimension(), level, placed);
        level.setBlockAndUpdate(placed, Blocks.OAK_PLANKS.defaultBlockState());
        var place = new BlockEvent.EntityPlaceEvent(snapshot, Blocks.AIR.defaultBlockState(), player);
        AlienTerritory.placeBlock(place);
        test.assertTrue(place.isCanceled(), "Witnessed placement in the claim succeeded");
        for (var bucket : new ItemStack[]{ new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.LAVA_BUCKET) }) {
            var pour = new FillBucketEvent(player, bucket, level, hit(placed));
            AlienTerritory.bucket(pour);
            test.assertTrue(pour.isCanceled(), "Witnessed pouring in the claim succeeded");
        }
        level.removeBlock(placed, false);
        var farm = post.offset(1, 0, 1);
        level.setBlockAndUpdate(farm, Blocks.FARMLAND.defaultBlockState());
        level.setBlockAndUpdate(farm.above(), Blocks.WHEAT.defaultBlockState());
        var trample = new BlockEvent.FarmlandTrampleEvent(level, farm, level.getBlockState(farm), 2, player);
        AlienTerritory.trample(trample);
        test.assertTrue(trample.isCanceled() && breaking(test, player, farm.above()), "Witnessed crop damage in the claim succeeded");

        porter.discard();
        var moon = test.spawn(LunarVillage.VILLAGER.get(), new BlockPos(6, 3, 5));
        moon.restrictTo(post, 10);
        test.assertTrue(moon.hasLineOfSight(player) && moon.residentBehavior().claim(level).contains(box),
                "The moon villager exemption must be tested with sight and a valid claim");
        test.assertTrue(!breaking(test, player, box) && !moon.residentBehavior().reportedPlayer(player),
                "A lunar villager enforced territory");
        moon.discard();
        level.removeBlock(post, false);
        var unassigned = test.spawn(Civilization.PORTER.get(), new BlockPos(6, 3, 5));
        unassigned.restrictTo(post, 10);
        test.assertTrue(!breaking(test, player, box), "A loose NPC claimed the player's storage without a site or bed");
        unassigned.discard();
        test.succeed();
    }

    @GameTest(template = "drift_empty", timeoutTicks = 260)
    public static void marsNeighborsShareSupplies(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(5, 3, 5));
        level.setBlockAndUpdate(post, Civilization.PUMP.get().defaultBlockState());
        var supplies = post.offset(2, 0, 1);
        level.setBlockAndUpdate(supplies, Blocks.BARREL.defaultBlockState());
        var box = (Container) level.getBlockEntity(supplies);
        box.setItem(0, new ItemStack(Items.IRON_SWORD));
        box.setItem(1, new ItemStack(Items.IRON_CHESTPLATE));
        box.setItem(2, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
        var engineer = test.spawn(Civilization.ENGINEER.get(), new BlockPos(6, 3, 6));
        engineer.restrictTo(post, 8);
        var guild = spawn(test, "mars_city_grower", new BlockPos(7, 3, 5));
        guild.restrictTo(post, 8);
        guild.setNoAi(true);
        guild.setHealth(8);
        var mercury = spawn(test, "mercury_solar_clerk", new BlockPos(4, 3, 6));
        mercury.restrictTo(post, 8);
        mercury.setNoAi(true);
        mercury.setHealth(10);
        var behavior = engineer.residentBehavior();
        behavior.inventory().addItem(new ItemStack(Items.BREAD, 1));
        test.succeedWhen(() -> {
            test.assertTrue(guild.getHealth() > 8, "An engineer did not treat their injured Martian guild neighbor");
            test.assertTrue(mercury.getHealth() == 10, "A Martian gave organic medicine to an unrelated Mercury machine");
            test.assertTrue(engineer.getMainHandItem().is(Items.IRON_SWORD)
                    && engineer.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE),
                    "The engineer did not arm and equip from their own store");
            test.assertTrue(box.getItem(2).is(Items.ENCHANTED_GOLDEN_APPLE), "The engineer used an enchanted golden apple");
        });
    }

    private static PathfinderMob spawn(GameTestHelper test, String id, BlockPos relative) {
        var type = ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, id));
        return (PathfinderMob) test.spawn(type, relative);
    }

    private static boolean breaking(GameTestHelper test, FakePlayer player, BlockPos pos) {
        var level = test.getLevel();
        var event = new BlockEvent.BreakEvent(level, pos, level.getBlockState(pos), player);
        AlienTerritory.breakBlock(event);
        return event.isCanceled();
    }

    private static BlockHitResult hit(BlockPos pos) {
        return new BlockHitResult(Vec3.atCenterOf(pos).add(0, .5, 0), Direction.UP, pos, false);
    }

    private static void floor(GameTestHelper test) {
        for (var pos : BlockPos.betweenClosed(new BlockPos(1, 2, 1), new BlockPos(13, 2, 12)))
            test.setBlock(pos, Blocks.STONE);
    }
}
