package cn.minerealms.ImmersiveAstra.lunar.village;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.dimension.FlightEnvironment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import cn.minerealms.ImmersiveAstra.space.SpaceDevices;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder(ExampleMod.MODID)
@PrefixGameTestTemplate(false)
public final class LunarVillageGameTests {
    @GameTest(template = "lunar_village")
    public static void lunarVillagePlacesResidentsAndGrowingCrops(GameTestHelper test) {
        test.assertBlockPresent(LunarVillage.PAVING.get(), 21, 5, 20);
        test.assertBlockPresent(LunarVillage.GLOWSTONE.get(), 20, 10, 18);
        test.assertBlockPresent(Blocks.DARK_OAK_DOOR, 14, 6, 9);
        test.assertBlockPresent(Blocks.AIR, 14, 8, 9);
        test.assertBlockPresent(Blocks.CHEST, 6, 6, 12);
        assertGrowing(test, new BlockPos(29, 6, 6), LunarVillage.DUSTROOT_CROP.get());
        assertGrowing(test, new BlockPos(34, 6, 6), LunarVillage.SILVERMOSS_CROP.get());
        var level = test.getLevel();
        var bounds = new AABB(test.absolutePos(BlockPos.ZERO), test.absolutePos(new BlockPos(43, 13, 39)));
        test.succeedWhen(() -> {
            var residents = level.getEntities(LunarVillage.VILLAGER.get(), bounds, LunarVillager::hasRestriction);
            test.assertTrue(residents.size() == 6, "The village did not spawn six residents with local homes");
            var resident = residents.get(0);
            var offers = resident.getOffers();
            test.assertTrue(offers.size() == 1, "The lunar resident should offer only a gravity chip");
            var offer = offers.get(0);
            var payment = new ItemStack(Items.EMERALD, 32);
            test.assertTrue(offer.getResult().is(SpaceDevices.GRAVITY_CHIP.get()) && offer.getResult().getCount() == 1
                            && !offer.satisfiedBy(new ItemStack(Items.EMERALD, 31), ItemStack.EMPTY)
                            && offer.take(payment, ItemStack.EMPTY) && payment.isEmpty(),
                    "The lunar resident did not trade exactly 32 emeralds for one chip");
            for (String tag : new String[]{"ignore_oxygen", "ignore_temperature"}) {
                var immunity = TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath("gcyr", tag));
                test.assertTrue(resident.getType().is(immunity), "The lunar resident lacks environmental protection: " + tag);
            }
        });
    }

    @GameTest(template = "venus_underground_base")
    public static void lunarGravitySupportsReusableAnchors(GameTestHelper test) {
        var server = test.getLevel().getServer();
        var moon = server.getLevel(PlanetRegistry.LUNAR_SURFACE);
        if (moon != null) {
            var field = PlanetRegistry.environment(PlanetRegistry.LUNAR_SURFACE);
            test.assertTrue(field.solidSurface() && Math.abs(field.gravity() - FlightEnvironment.overworld().gravity() / 6) < 1e-9
                            && PlanetRegistry.gravityScale(moon) == 1.0 / 6,
                    "The Moon's surface didn't use one sixth of Earth gravity");
            var visitor = EntityType.PIG.create(moon);
            var nativeResident = LunarVillage.VILLAGER.get().create(moon);
            test.assertTrue(!visitor.isNoGravity() && !nativeResident.isNoGravity(),
                    "A mob floated on the low-gravity Moon surface");
            var earthPig = EntityType.PIG.create(server.overworld());
            for (var falling : List.of(visitor, earthPig)) {
                falling.moveTo(0.5, 300, 0.5, 0, 0);
                falling.setDeltaMovement(Vec3.ZERO);
                falling.travel(Vec3.ZERO);
            }
            test.assertTrue(earthPig.getDeltaMovement().y < 0
                            && Math.abs(visitor.getDeltaMovement().y - earthPig.getDeltaMovement().y / 6.0) < 1e-6,
                    "Actual entity motion did not use one sixth of Earth gravity: lunar " + visitor.getDeltaMovement().y
                            + ", Earth " + earthPig.getDeltaMovement().y);

            var orbitKey = ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("gcyr", "luna_orbit"));
            var orbit = server.getLevel(orbitKey);
            if (orbit != null) {
                test.assertTrue(EntityType.PIG.create(orbit).isNoGravity()
                                && !LunarVillage.VILLAGER.get().create(orbit).isNoGravity(),
                        "Lunar gravity anchors stopped working in lunar orbit");
            }
        }
        test.assertTrue(!EntityType.PIG.create(server.overworld()).isNoGravity(), "Overworld mobs lost gravity");
        test.succeed();
    }

    private static void assertGrowing(GameTestHelper test, BlockPos relative, LunarCrop crop) {
        var pos = test.absolutePos(relative);
        var level = test.getLevel();
        var state = level.getBlockState(pos);
        test.assertTrue(state.is(crop) && state.canSurvive(level, pos), "A lunar crop failed to survive on cultivated regolith");
        var drops = Block.getDrops(crop.getStateForAge(crop.getMaxAge()), level, pos, null);
        test.assertTrue(drops.stream().anyMatch(stack -> stack.is(crop.getBaseSeedId().asItem()))
                        && drops.stream().anyMatch(stack -> !stack.is(crop.getBaseSeedId().asItem())),
                "A mature lunar crop did not provide produce and a seed to replant");
        var sprout = crop.defaultBlockState();
        level.setBlockAndUpdate(pos, sprout);
        crop.performBonemeal(level, level.getRandom(), pos, sprout);
        test.assertTrue(crop.getAge(level.getBlockState(pos)) > 0, "A lunar crop did not grow on cultivated regolith");
    }

    private LunarVillageGameTests() {}
}
