package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ExampleMod.MODID)
@PrefixGameTestTemplate(false)
public final class IcePackBeastTests {
    @GameTest(template = "martian_ice_exchange", rotationSteps = 1)
    public static void iceCaravanCargo(GameTestHelper test) {
        for (int step = 0; step < 10; step++) {
            test.assertBlockPresent(Civilization.HOOFPRINTS.get(), new BlockPos(15 + step % 2, 10, 3 + 2 * step));
        }
        var area = new AABB(test.absolutePos(new BlockPos(15, 11, 14))).inflate(10, 3, 10);
        var level = test.getLevel();
        var herd = level.getEntities(Civilization.ICE_PACK_BEAST.get(), area, beast -> true);
        test.assertTrue(herd.size() == 2 && herd.stream().filter(IcePackBeast::isBaby).count() == 1,
                "Loading trail must generate an adult and calf");
        var porters = level.getEntities(Civilization.PORTER.get(), area, porter -> true);
        test.assertTrue(porters.size() == 1, "Loading trail has no dedicated surface porter");
        var adult = herd.stream().filter(beast -> !beast.isBaby()).findFirst().orElseThrow();
        var calf = herd.stream().filter(IcePackBeast::isBaby).findFirst().orElseThrow();
        var player = test.makeMockPlayer();
        player.getAbilities().instabuild = false;
        porters.get(0).mobInteract(player, InteractionHand.MAIN_HAND);
        test.assertTrue(porters.get(0).hasRestriction()
                && level.getBlockState(porters.get(0).getRestrictCenter()).is(Civilization.HOOFPRINTS.get()),
                "Trail porter did not bind to a hoofprint");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.ICE, 2));
        calf.mobInteract(player, InteractionHand.MAIN_HAND);
        test.assertTrue(!calf.isLaden() && player.getMainHandItem().getCount() == 2, "Calf accepted cargo");
        adult.mobInteract(player, InteractionHand.MAIN_HAND);
        adult.mobInteract(player, InteractionHand.MAIN_HAND);
        test.assertTrue(adult.isLaden() && player.getMainHandItem().getCount() == 1, "Incorrect ice load count");
        var saved = new CompoundTag();
        adult.addAdditionalSaveData(saved);
        var restored = Civilization.ICE_PACK_BEAST.get().create(level);
        restored.readAdditionalSaveData(saved);
        test.assertTrue(restored.isLaden(), "Loading the save lost the ice pack");
        player.setShiftKeyDown(true);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        restored.mobInteract(player, InteractionHand.MAIN_HAND);
        test.assertTrue(!restored.isLaden() && player.getMainHandItem().is(Items.ICE)
                && player.getMainHandItem().getCount() == 1, "Unloading did not return the stored ice");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        restored.mobInteract(player, InteractionHand.MAIN_HAND);
        test.assertTrue(player.getMainHandItem().isEmpty(), "An empty pack produced more ice");
        test.succeed();
    }

    @GameTest(template = "martian_root_cellar")
    public static void defendCellarCalf(GameTestHelper test) {
        var level = test.getLevel();
        var area = new AABB(test.absolutePos(new BlockPos(12, 2, 15))).inflate(5);
        var adults = level.getEntities(Civilization.ICE_PACK_BEAST.get(), area, beast -> !beast.isBaby());
        var calves = level.getEntities(Civilization.ICE_PACK_BEAST.get(), area, IcePackBeast::isBaby);
        test.assertTrue(adults.size() == 1 && calves.size() == 1, "Cellar herd missing");
        var adult = adults.get(0);
        var calf = calves.get(0);
        var attacker = EntityType.HUSK.create(level);
        attacker.moveTo(calf.getX(), calf.getY(), calf.getZ() + 1);
        test.assertTrue(!adult.isGuarding() && adult.getTarget() == null, "Idle adult attacked without provocation");
        calf.hurt(level.damageSources().mobAttack(attacker), 1);
        if (level.getDifficulty() == Difficulty.PEACEFUL) {
            test.assertTrue(!adult.isGuarding(), "Peaceful world started a herd fight");
        } else {
            test.assertTrue(adult.isGuarding() && adult.getTarget() == attacker, "Adult did not defend its calf");
            attacker.discard();
            adult.customServerAiStep();
            test.assertTrue(!adult.isGuarding() && adult.getTarget() == null, "Adult continued guarding a vanished attacker");
        }
        test.succeed();
    }
}
