package cn.minerealms.ImmersiveAstra.compat.tacz;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.ring;

public final class TaczRetrofitChecks {
    private TaczRetrofitChecks() {}

    public static void verify(GameTestHelper test) {
        test.assertTrue(TaczIntegration.retrofitEnabled(), "TaCZ retrofit must be enabled for this fixture");
        var pos = new BlockPos(2, 2, 2);
        test.setBlock(pos, GTMachines.ASSEMBLER[GTValues.EV].getBlock().defaultBlockState());
        var machine = (SimpleTieredMachine) MetaMachine.getMachine(test.getLevel(), test.absolutePos(pos));
        test.assertTrue(machine != null, "EV Assembler did not load");
        machine.setAutoOutputItems(false);
        machine.getCircuitInventory().setStackInSlot(0, IntCircuitIngredient.of(31).getItems()[0].copy());

        ItemStack first = gun("Patrol", 3);
        ItemStack second = gun("Reserve", 7);
        test.assertTrue(TaczIntegration.isGun(first), "The TaCZ default M4A1 definition did not load");
        supply(machine, first);
        machine.importItems.setStackInSlot(6, second.copy());
        tick(machine);
        test.assertTrue(!machine.recipeLogic.isWorking(), "Two guns matched one retrofit");
        machine.importItems.setStackInSlot(6, ItemStack.EMPTY);

        var matches = machine.recipeLogic.searchRecipe();
        test.assertTrue(matches.hasNext(), "Assembler recipe search did not find a retrofit");
        var recipe = matches.next();
        test.assertTrue(TaczRetrofit.isRetrofitRecipe(recipe) && recipe.getTotalRuns() == 1,
                "Unexpected dynamic recipe " + recipe.getId() + " runs=" + recipe.getTotalRuns());
        test.assertTrue(recipe.getInputContents(ItemRecipeCapability.CAP).size() == 6
                        && recipe.getOutputContents(ItemRecipeCapability.CAP).size() == 1
                        && TaczRetrofit.canStart(recipe, machine),
                "Built dynamic recipe is missing its exact input, output or materials");
        var match = RecipeHelper.matchContents(machine, recipe);
        test.assertTrue(match.isSuccess(), "GT could not match the dynamic recipe " + match);
        tick(machine);
        test.assertTrue(TaczRetrofit.isRetrofitRecipe(machine.recipeLogic.getLastRecipe())
                        && machine.recipeLogic.isWorking() && machine.importItems.getStackInSlot(0).isEmpty(),
                "EV Assembler did not start the retrofit and consume the input gun");

        machine.exportItems.setStackInSlot(0, new ItemStack(Items.DIAMOND));
        for (int i = 0; i < 220; i++) tick(machine);
        test.assertTrue(machine.recipeLogic.isWaiting() && machine.exportItems.getStackInSlot(0).is(Items.DIAMOND),
                "Blocked output did not retain the in-flight gun");
        machine.exportItems.setStackInSlot(0, ItemStack.EMPTY);
        tick(machine);
        ItemStack upgraded = machine.exportItems.extractItem(0, 1, false);
        checkOutput(test, first, upgraded);

        supply(machine, upgraded);
        tick(machine);
        test.assertTrue(!machine.recipeLogic.isWorking() && ItemStack.matches(upgraded, machine.importItems.getStackInSlot(0)),
                "An already upgraded gun was accepted");
        machine.importItems.setStackInSlot(0, second.copy());
        for (int i = 0; i < 220; i++) tick(machine);
        checkOutput(test, second, machine.exportItems.extractItem(0, 1, false));
        test.assertTrue(machine.exportItems.getStackInSlot(0).isEmpty() && machine.importItems.getStackInSlot(0).isEmpty(),
                "The second retrofit left an extra gun");
    }

    public static void verifySeal(GameTestHelper test) {
        var pos = new BlockPos(2, 2, 2);
        test.setBlock(pos, GTMachines.ASSEMBLER[GTValues.HV].getBlock().defaultBlockState());
        var machine = (SimpleTieredMachine) MetaMachine.getMachine(test.getLevel(), test.absolutePos(pos));
        machine.setAutoOutputItems(false);
        machine.getCircuitInventory().setStackInSlot(0, IntCircuitIngredient.of(30).getItems()[0].copy());
        var gun = gun("Orbital", 5);
        test.assertTrue(!VacuumFire.sealed(gun), "A stock gun counts as sealed");
        supplySeal(machine, gun);
        tick(machine);
        test.assertTrue(machine.recipeLogic.isWorking() && machine.importItems.getStackInSlot(0).isEmpty(),
                "The HV assembler did not start the vacuum seal");
        machine.exportItems.setStackInSlot(0, new ItemStack(Items.DIAMOND));
        for (int i = 0; i < 220; i++) tick(machine);
        test.assertTrue(machine.recipeLogic.isWaiting(), "A blocked output did not hold the gun");
        machine.exportItems.setStackInSlot(0, ItemStack.EMPTY);
        tick(machine);
        var result = machine.exportItems.extractItem(0, 1, false);
        var restored = result.copy();
        restored.removeTagKey("immersiveastra:vacuum");
        test.assertTrue(VacuumFire.sealed(result) && !TaczRetrofit.isRetrofitted(result) && ItemStack.matches(gun, restored),
                "The seal changed the gun or is missing: " + result.getTag());
        supplySeal(machine, result);
        tick(machine);
        test.assertTrue(!machine.recipeLogic.isWorking(), "A sealed gun was accepted again");
    }

    private static void supplySeal(SimpleTieredMachine machine, ItemStack gun) {
        machine.importItems.setStackInSlot(0, gun.copy());
        machine.importItems.setStackInSlot(1, ChemicalHelper.get(plate, GTMaterials.StainlessSteel, 2));
        machine.importItems.setStackInSlot(2, ChemicalHelper.get(ring, GTMaterials.Rubber, 2));
        machine.importItems.setStackInSlot(3, new ItemStack(BuiltInRegistries.ITEM.getTag(CustomTags.HV_CIRCUITS).orElseThrow().get(0).value()));
    }

    public static void runAmmoBatch(GameTestHelper test) {
        var pos = new BlockPos(2, 2, 2);
        test.setBlock(pos, GTMachines.ASSEMBLER[GTValues.EV].getBlock().defaultBlockState());
        var machine = (SimpleTieredMachine) MetaMachine.getMachine(test.getLevel(), test.absolutePos(pos));
        machine.setAutoOutputItems(false);
        machine.getCircuitInventory().setStackInSlot(0, IntCircuitIngredient.of(15).getItems()[0].copy());
        var dust = com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust;
        machine.importItems.setStackInSlot(0, ChemicalHelper.get(dust, GTMaterials.Uranium238, 1));
        machine.importItems.setStackInSlot(1, ChemicalHelper.get(plate, GTMaterials.TungstenSteel, 1));
        machine.importItems.setStackInSlot(2, ChemicalHelper.get(plate, GTMaterials.Brass, 2));
        machine.importItems.setStackInSlot(3, ChemicalHelper.get(dust, GTMaterials.RedAlloy, 1));
        for (int i = 0; i < 220; i++) tick(machine);
        var product = machine.exportItems.getStackInSlot(0);
        test.assertTrue(product.getCount() == 10 && product.hasTag()
                && TaczIntegration.ROUND.equals(product.getTag().getString("AmmoId")), "Expected 10 DU rounds");
        System.out.println("IA_TACZ_AMMO_PASS " + product);
    }

    private static ItemStack gun(String name, int rounds) {
        var item = ForgeRegistries.ITEMS.getValue(ResourceLocation.fromNamespaceAndPath("tacz", "modern_kinetic_gun"));
        var stack = new ItemStack(item);
        var tag = stack.getOrCreateTag();
        tag.putString("GunId", "tacz:m4a1");
        tag.putInt("GunCurrentAmmoCount", rounds);
        tag.putBoolean("HasBulletInBarrel", true);
        tag.putString("TestForeignData", name);
        stack.setHoverName(Component.literal(name));
        return stack;
    }

    private static void supply(SimpleTieredMachine machine, ItemStack gun) {
        var circuit = BuiltInRegistries.ITEM.getTag(CustomTags.EV_CIRCUITS).orElseThrow().get(0).value();
        machine.importItems.setStackInSlot(0, gun.copy());
        machine.importItems.setStackInSlot(1, ChemicalHelper.get(plate, GTMaterials.Titanium, 2));
        machine.importItems.setStackInSlot(2, ChemicalHelper.get(plate, GTMaterials.Polytetrafluoroethylene, 1));
        machine.importItems.setStackInSlot(3, new ItemStack(circuit));
        machine.importItems.setStackInSlot(4, GTItems.SENSOR_EV.asStack());
    }

    private static void tick(SimpleTieredMachine machine) {
        var energy = machine.energyContainer;
        energy.changeEnergy(energy.getEnergyCapacity() - energy.getEnergyStored());
        machine.recipeLogic.serverTick();
    }

    private static void checkOutput(GameTestHelper test, ItemStack original, ItemStack result) {
        test.assertTrue(result.getCount() == 1 && TaczRetrofit.isRetrofitted(result),
                "Expected one upgraded copy of " + original.getHoverName().getString());
        var restored = result.copy();
        restored.removeTagKey("immersiveastra:tacz_space_retrofit");
        test.assertTrue(ItemStack.matches(original, restored),
                "Retrofit changed the original gun data for " + original.getHoverName().getString());
    }
}
