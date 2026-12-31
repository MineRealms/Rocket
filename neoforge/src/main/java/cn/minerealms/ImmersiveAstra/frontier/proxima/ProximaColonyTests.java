package cn.minerealms.ImmersiveAstra.frontier.proxima;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.planet.PlanetTestPlayer;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Astra.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ProximaColonyTests {
    @GameTest(template = "proxima_ant_nest", batch = "proxima_ant_nest")
    public static void nestPassagesAndRoles(GameTestHelper test) {
        test.assertBlockPresent(Blocks.MUD_BRICKS, 11, 17, 16);
        for (int z = 16; z <= 17; z++) {
            for (int y = 18; y <= 19; y++) test.assertBlockPresent(Blocks.AIR, 11, y, z);
        }
        test.assertBlockPresent(Blocks.PACKED_MUD, 11, 20, 16);
        test.assertBlockPresent(Blocks.PACKED_MUD, 11, 18, 15);
        test.assertBlockPresent(Blocks.PACKED_MUD, 11, 18, 18);
        test.assertBlockPresent(Blocks.ROOTED_DIRT, 3, 17, 15);
        test.assertBlockPresent(Blocks.ROOTED_DIRT, 11, 5, 48);
        test.assertBlockPresent(Blocks.BARREL, 53, 6, 53);
        test.assertBlockPresent(Blocks.MUD_BRICK_STAIRS, 19, 13, 32);
        test.assertBlockPresent(Blocks.MUD_BRICK_STAIRS, 55, 13, 29);
        for (int start : new int[]{5, 47}) assertEntranceClearance(test, start);
        test.assertEntityPresent(ProximaFrontier.ANT_QUEEN.get());
        test.assertEntityPresent(ProximaFrontier.ANT_GROWER.get());
        test.assertEntityPresent(ProximaFrontier.ANT_SCOUT.get());
        test.assertEntityPresent(ProximaFrontier.ANT_WATCH.get());
        var level = test.getLevel();
        var bounds = new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(test.absolutePos(BlockPos.ZERO)), net.minecraft.world.phys.Vec3.atLowerCornerOf(test.absolutePos(new BlockPos(62, 37, 62))));
        test.succeedWhen(() -> {
            var watchers = level.getEntities(ProximaFrontier.ANT_WATCH.get(), bounds, ProximaColonist::hasRestriction);
            test.assertTrue(watchers.size() == 4 && watchers.stream()
                    .allMatch(watch -> watch.getRestrictCenter().getY() >= test.absolutePos(new BlockPos(0, 31, 0)).getY()),
                    "The surface watch gave up its surface posts");
        });
    }

    @GameTest(template = "proxima_ant_nest", batch = "proxima_nest_navigation")
    public static void bothNestStairsAreWalkableInBothDirections(GameTestHelper test) {
        for (int lane : new int[]{6, 48}) {
            var surface = new BlockPos(lane, 31, 36);
            var chamber = new BlockPos(lane, 18, 22);
            var walker = test.spawn(ProximaFrontier.ANT_SCOUT.get(), surface);
            walker.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(48);
            walker.setOnGround(true);
            var down = walker.getNavigation().createPath(test.absolutePos(chamber), 0);
            test.assertTrue(down != null && down.canReach(), "A surface ramp traps residents outside the nest");
            walker.setPos(Vec3.atBottomCenterOf(test.absolutePos(chamber)));
            walker.setOnGround(true);
            var up = walker.getNavigation().createPath(test.absolutePos(surface), 0);
            test.assertTrue(up != null && up.canReach(), "A surface ramp traps residents underground");
            walker.discard();
        }
        test.succeed();
    }

    private static void assertEntranceClearance(GameTestHelper test, int startX) {
        for (int z = 23; z <= 35; z++) {
            int floor = 18 + z - 23;
            for (int x = startX; x < startX + 3; x++) {
                test.assertBlockPresent(Blocks.MUD_BRICK_STAIRS, x, floor, z);
                for (int rise = 1; rise <= 4; rise++) test.assertBlockPresent(Blocks.AIR, x, floor + rise, z);
            }
        }
    }

    @GameTest(template = "proxima_fungal_colony", batch = "proxima_fungal_colony")
    public static void mushroomColonyHasKingAndConnectedCellar(GameTestHelper test) {
        test.assertBlockPresent(Blocks.RED_MUSHROOM_BLOCK, 14, 31, 14);
        test.assertBlockPresent(Blocks.MUSHROOM_STEM, 10, 15, 10);
        test.assertBlockPresent(Blocks.DARK_OAK_STAIRS, 13, 4, 23);
        test.assertBlockPresent(Blocks.AIR, 13, 4, 9);
        test.assertEntityPresent(ProximaFrontier.FUNGAL_KING.get());
        test.assertEntityPresent(ProximaFrontier.FUNGAL_GUARD.get());
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "proxima_colony_fight", timeoutTicks = 100)
    public static void coloniesFightAndFungiBlindEnemies(GameTestHelper test) {
        floor(test);
        var ant = test.spawn(ProximaFrontier.ANT_SCOUT.get(), new BlockPos(4, 3, 5));
        var fungi = test.spawn(ProximaFrontier.FUNGAL_GUARD.get(), new BlockPos(7, 3, 5));
        var colony = test.absolutePos(new BlockPos(5, 3, 5));
        ant.restrictTo(colony, 8);
        fungi.restrictTo(colony, 8);
        test.assertTrue(ant.recognizesEnemy(fungi) && fungi.recognizesEnemy(ant), "The colonies did not recognize their rival");
        test.succeedWhen(() -> test.assertTrue(fungi.getTarget() == ant && ant.getTarget() == fungi
                && ant.hasEffect(MobEffects.BLINDNESS), "The rival scouts did not fight or use blinding spores"));
    }

    @GameTest(template = "drift_empty", batch = "proxima_control", timeoutTicks = 220)
    public static void controllerProtectsItsUserAndExpires(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var controller = visitor(test, new BlockPos(4, 3, 5));
        var cow = test.spawn(EntityType.COW, new BlockPos(5, 3, 5));
        var victim = test.spawn(EntityType.PIG, new BlockPos(6, 3, 5));
        controller.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ProximaFrontier.CONTROLLER.get()));
        var click = new PlayerInteractEvent.EntityInteract(controller, InteractionHand.MAIN_HAND, cow);
        MindController.interact(click);
        test.assertTrue(click.isCanceled() && MindController.controlled(cow) && controller.getCooldowns().isOnCooldown(ProximaFrontier.CONTROLLER.get()),
                "Could not control an ordinary animal and start the cooldown");
        test.startSequence().thenWaitUntil(() -> {
            test.assertTrue(cow.getTarget() == victim && victim.getHealth() < victim.getMaxHealth(),
                    "The controlled animal did not attack another creature");
            test.assertTrue(!controller.hurt(level.damageSources().mobAttack(cow), 2),
                    "The controlled animal harmed its controller");
        }).thenExecute(victim::discard).thenIdle(10).thenExecute(() ->
                test.assertTrue(cow.getTarget() == null && MindController.controlled(cow),
                        "The animal kept a target after the other creatures left"))
                .thenWaitUntil(() -> test.assertTrue(!MindController.controlled(cow), "Control did not expire"))
                .thenSucceed();
    }

    @GameTest(template = "drift_empty", batch = "proxima_mushroom_reward")
    public static void royalLootAndMushroomOwnership(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var player = visitor(test, new BlockPos(4, 3, 5));
        var ant = test.spawn(ProximaFrontier.ANT_QUEEN.get(), new BlockPos(8, 3, 5));
        var fungi = test.spawn(ProximaFrontier.FUNGAL_KING.get(), new BlockPos(9, 3, 5));
        test.assertTrue(ant.getMaxHealth() == 90 && ant.getAttributeValue(Attributes.ATTACK_DAMAGE) == 7
                && ant.getArmorValue() == 4 && ant.standsGround(), "The ant queen did not receive her combat upgrade");
        ant.hurt(level.damageSources().playerAttack(player), 200);
        fungi.hurt(level.damageSources().playerAttack(player), 200);
        test.assertTrue(!ant.isAlive() && !fungi.isAlive(), "The bosses did not die after a lethal attack");
        var drops = level.getEntitiesOfClass(ItemEntity.class, ant.getBoundingBox().inflate(6));
        test.assertTrue(drops.stream().anyMatch(drop -> drop.getItem().is(ProximaFrontier.CONTROLLER.get())),
                "The ant queen did not drop her mind controller");
        test.assertTrue(drops.stream().anyMatch(drop -> drop.getItem().is(ProximaFrontier.SCEPTER.get())),
                "The fungal king did not drop his scepter");
        var pos = test.absolutePos(new BlockPos(6, 3, 5));
        var wand = ProximaFrontier.SCEPTER.get();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(wand));
        level.setBlockAndUpdate(pos.below(), Blocks.MYCELIUM.defaultBlockState());
        level.setBlockAndUpdate(pos, Blocks.RED_MUSHROOM.defaultBlockState());
        var context = new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        test.assertTrue(wand.useOn(context).consumesAction() && level.isEmptyBlock(pos), "Mushroom conversion failed");
        var followers = level.getEntities(ProximaFrontier.MUSHROOM_FOLLOWER.get(), new AABB(pos).inflate(3), mob -> true);
        test.assertTrue(followers.size() == 1 && player.getUUID().equals(followers.get(0).getOwnerUUID()),
                "Converted mushroom did not bind to its creator");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        var mushroom = followers.get(0);
        mushroom.mobInteract(player, InteractionHand.MAIN_HAND);
        test.assertTrue(mushroom.isOrderedToSit(), "The mushroom ignored its owner's wait command");
        mushroom.mobInteract(player, InteractionHand.MAIN_HAND);
        test.assertTrue(!mushroom.isOrderedToSit(), "The mushroom ignored its owner's follow command");
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "proxima_queen_upgrade")
    public static void existingQueensGainCombatStatsWithoutLosingInjuries(GameTestHelper test) {
        var level = test.getLevel();
        var original = ProximaFrontier.ANT_QUEEN.get().create(level);
        original.getAttribute(Attributes.MAX_HEALTH).setBaseValue(52);
        original.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(4);
        original.getAttribute(Attributes.ARMOR).setBaseValue(0);
        original.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0);
        original.setHealth(26);
        var old = original.saveWithoutId(new CompoundTag());
        old.remove("ProximaQueenCombatUpgraded");
        var restored = ProximaFrontier.ANT_QUEEN.get().create(level);
        restored.load(old);
        test.assertTrue(restored.getMaxHealth() == 90 && restored.getHealth() == 45
                        && restored.getAttributeValue(Attributes.ATTACK_DAMAGE) == 7 && restored.getArmorValue() == 4
                        && restored.standsGround(),
                "An existing queen failed to gain the new combat values while keeping her injury percentage");
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "proxima_tracker", timeoutTicks = 60)
    public static void surveyTrackerReadsOreSamples(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var visitor = visitor(test, new BlockPos(4, 3, 5));
        var tracker = new ItemStack(ProximaFrontier.SURVEYOR.get());
        visitor.setItemInHand(InteractionHand.MAIN_HAND, tracker);
        visitor.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.RAW_IRON));
        var vein = test.absolutePos(new BlockPos(6, 2, 5));
        level.setBlockAndUpdate(vein, Blocks.DEEPSLATE_IRON_ORE.defaultBlockState());
        ProximaFrontier.SURVEYOR.get().use(level, visitor, InteractionHand.MAIN_HAND);
        test.succeedWhen(() -> test.assertTrue(tracker.has(net.minecraft.core.component.DataComponents.CUSTOM_DATA)
                && tracker.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA).copyTag().getLong("ProximaTrackerDestination") == vein.asLong(),
                "The tracker did not locate deep iron ore from a raw iron sample"));
    }

    @GameTest(template = "drift_empty", batch = "proxima_thaumcraft")
    public static void scepterSpendsThaumcraftVisToCastSpores(GameTestHelper test) {
        if (ModList.get().isLoaded("thaumcraft")) checkSporeCasting(test);
        test.succeed();
    }

    private static void checkSporeCasting(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var player = visitor(test, new BlockPos(4, 3, 5));
        var target = test.spawn(EntityType.ZOMBIE, new BlockPos(6, 3, 5));
        var wand = dev.tc4port.thaumcraft.api.wand.WandApi.createFullyCharged(
                dev.tc4port.thaumcraft.api.wand.WandMaterialId.WOOD, dev.tc4port.thaumcraft.api.wand.WandMaterialId.IRON);
        var terra = dev.tc4port.thaumcraft.api.aspect.BuiltinAspects.TERRA;
        var perditio = dev.tc4port.thaumcraft.api.aspect.BuiltinAspects.PERDITIO;
        int before = wand.getCapability(dev.tc4port.thaumcraft.api.wand.WandCapabilities.TOOL).view().orElseThrow().visCentivis().get(terra);
        int entropyBefore = wand.getCapability(dev.tc4port.thaumcraft.api.wand.WandCapabilities.TOOL).view().orElseThrow().visCentivis().get(perditio);
        player.setItemInHand(InteractionHand.OFF_HAND, wand);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ProximaFrontier.SCEPTER.get()));
        player.setShiftKeyDown(true);
        var result = ProximaFrontier.SCEPTER.get().use(level, player, InteractionHand.MAIN_HAND);
        var after = wand.getCapability(dev.tc4port.thaumcraft.api.wand.WandCapabilities.TOOL).view().orElseThrow().visCentivis();
        int earthSpent = before - after.get(terra);
        int entropySpent = entropyBefore - after.get(perditio);
        test.assertTrue(result.getResult().consumesAction() && earthSpent == 300 && entropySpent == 200
                        && target.hasEffect(MobEffects.BLINDNESS),
                "Spore cast result " + result.getResult() + ", Terra spent " + earthSpent + ", Perditio spent "
                        + entropySpent + ", blind " + target.hasEffect(MobEffects.BLINDNESS)
                        + ", line of sight " + player.hasLineOfSight(target));
    }

    private static PlanetTestPlayer visitor(GameTestHelper test, BlockPos relative) {
        var visitor = PlanetTestPlayer.create(test.getLevel(), "ProximaVisitor");
        visitor.setPos(Vec3.atBottomCenterOf(test.absolutePos(relative)));
        return visitor;
    }

    private static void floor(GameTestHelper test) {
        for (var pos : BlockPos.betweenClosed(new BlockPos(1, 2, 1), new BlockPos(12, 2, 12)))
            test.setBlock(pos, Blocks.STONE);
    }
}
