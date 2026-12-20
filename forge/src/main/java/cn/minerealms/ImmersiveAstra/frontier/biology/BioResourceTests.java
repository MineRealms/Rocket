package cn.minerealms.ImmersiveAstra.frontier.biology;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.civilization.Civilization;
import cn.minerealms.ImmersiveAstra.venus.VenusContent;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class BioResourceTests {
    @GameTest(template = "drift_empty")
    public static void repairKeepsExistingItemData(GameTestHelper test) {
        var level = test.getLevel();
        var player = test.makeMockSurvivalPlayer();
        var grid = new TransientCraftingContainer(new CraftingMenu(0, player.getInventory()), 3, 3);
        var pickaxe = new ItemStack(Items.DIAMOND_PICKAXE);
        pickaxe.setDamageValue(350);
        pickaxe.enchant(Enchantments.BLOCK_EFFICIENCY, 5);
        pickaxe.getOrCreateTag().putString("CustomData", "preserved");
        grid.setItem(0, pickaxe);
        grid.setItem(1, new ItemStack(BioResources.COMPOUND.get()));
        var match = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level);
        test.assertTrue(match.isPresent(), "Repair recipe is missing");
        var repaired = match.orElseThrow().assemble(grid, level.registryAccess());
        test.assertTrue(repaired.getDamageValue() == 150 && pickaxe.getDamageValue() == 350
                && repaired.getEnchantmentLevel(Enchantments.BLOCK_EFFICIENCY) == 5
                && repaired.getTag().getString("CustomData").equals("preserved"),
                "Repair changed the original or discarded data");
        test.assertTrue(match.orElseThrow().getRemainingItems(grid).stream().allMatch(ItemStack::isEmpty),
                "The repair recipe leaves ingredient remainders and can duplicate reusable tools");
        pickaxe.setDamageValue(40);
        test.assertTrue(match.orElseThrow().assemble(grid, level.registryAccess()).getDamageValue() == 0,
                "Repair overshot the item's maximum durability");
        grid.setItem(2, new ItemStack(Items.IRON_INGOT));
        test.assertTrue(level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).isEmpty(),
                "Repair accepted an unrelated ingredient");
        if (net.minecraftforge.fml.ModList.get().isLoaded("gtceu")) {
            var tool = com.gregtechceu.gtceu.api.item.tool.ToolHelper.get(
                    com.gregtechceu.gtceu.api.item.tool.GTToolType.PICKAXE, com.gregtechceu.gtceu.common.data.GTMaterials.Steel);
            var toolData = com.gregtechceu.gtceu.api.item.tool.ToolHelper.getToolTag(tool);
            toolData.putInt("Damage", 350);
            grid.setItem(0, tool);
            grid.setItem(2, ItemStack.EMPTY);
            var recipe = match.orElseThrow();
            test.assertTrue(recipe.matches(grid, level) && recipe.assemble(grid, level.registryAccess()).getDamageValue() == 150
                    && toolData.getInt("Damage") == 350, "Legacy GregTech tool durability was changed during a preview");
        }
        test.succeed();
    }

    @GameTest(template = "drift_empty")
    public static void clonerUsesOneCellAndOneMatchingDonor(GameTestHelper test) {
        var player = test.makeMockSurvivalPlayer();
        var inventory = player.getInventory();
        var level = test.getLevel();
        var gliderMob = VenusContent.GLIDER.get().create(level);
        var glider = drops(test, gliderMob).stream()
                .filter(item -> item.is(BioResources.SULFUR.get())).findFirst().orElseThrow();
        var moth = drops(test, VenusContent.mirrorMoth().create(level)).stream()
                .filter(item -> item.is(BioResources.SULFUR.get())).findFirst().orElseThrow();
        test.assertTrue(CloningMachine.eggFor(glider) == BioResources.GLIDER_EGG.get()
                && CloningMachine.eggFor(moth) == BioResources.MOTH_EGG.get(),
                "Real sulfur drops did not preserve their species for cloning");
        test.assertTrue(CloningMachine.eggFor(new ItemStack(BioResources.SULFUR.get())) == null
                && CloningMachine.eggFor(new ItemStack(Items.BLAZE_POWDER)) == null,
                "An ambiguous ingredient was accepted");
        test.assertTrue(CloningMachine.eggFor(new ItemStack(Items.COOKED_BEEF)) == Items.COW_SPAWN_EGG
                && CloningMachine.eggFor(new ItemStack(Items.ENDER_EYE)) == Items.ENDERMAN_SPAWN_EGG
                && CloningMachine.eggFor(new ItemStack(Items.SPIDER_EYE)) == Items.SPIDER_SPAWN_EGG
                && CloningMachine.eggFor(new ItemStack(Items.COOKED_SALMON)) == Items.SALMON_SPAWN_EGG
                && CloningMachine.eggFor(new ItemStack(BioResources.FAT.get())) == BioResources.ICE_EGG.get(),
                "A species-specific drop produced the wrong egg");
        var pos = test.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(pos, BioResources.CLONER.get().defaultBlockState());
        player.setPos(Vec3.atBottomCenterOf(pos.north()));
        var machine = (CloningMachine) level.getBlockEntity(pos);
        var menu = machine.createMenu(1, inventory, player);
        player.setItemInHand(InteractionHand.MAIN_HAND, glider);
        inventory.add(new ItemStack(BioResources.CELL.get()));
        inventory.add(new ItemStack(BioResources.FAT.get()));
        inventory.add(new ItemStack(Items.ENDER_EYE));
        inventory.add(new ItemStack(Items.SPIDER_EYE));
        test.assertTrue(!menu.clickMenuButton(player, CloningMenu.CLONE_BUTTON)
                && inventory.countItem(BioResources.CELL.get()) == 1
                && inventory.countItem(BioResources.GLIDER_EGG.get()) == 0,
                "The machine cloned from items still in the player's inventory");
        var grid = new TransientCraftingContainer(new CraftingMenu(2, inventory), 3, 3);
        grid.setItem(0, glider.copy());
        grid.setItem(1, new ItemStack(BioResources.CELL.get()));
        grid.setItem(2, new ItemStack(BioResources.FAT.get()));
        grid.setItem(3, new ItemStack(Items.ENDER_EYE));
        grid.setItem(4, new ItemStack(Items.SPIDER_EYE));
        test.assertTrue(level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).isEmpty(),
                "The ordinary crafting grid accepted cloner materials");
        int hotbar = CloningMachine.SIZE + 27;
        test.assertTrue(!menu.quickMoveStack(player, hotbar + 1).isEmpty()
                        && !menu.clickMenuButton(player, CloningMenu.CLONE_BUTTON)
                        && machine.contents.getStackInSlot(CloningMachine.CELL).is(BioResources.CELL.get()),
                "An incomplete recipe consumed its cell");
        test.assertTrue(!menu.quickMoveStack(player, hotbar).isEmpty(), "The donor did not move into the machine");
        test.assertTrue(!menu.getSlot(CloningMachine.OUTPUT).mayPlace(new ItemStack(Items.IRON_INGOT))
                && menu.clickMenuButton(player, CloningMenu.CLONE_BUTTON)
                && !menu.clickMenuButton(player, CloningMenu.CLONE_BUTTON)
                && machine.contents.getStackInSlot(CloningMachine.OUTPUT).is(BioResources.GLIDER_EGG.get()),
                "The machine duplicated a batch or did not produce a matching egg");
        var saved = machine.saveWithoutMetadata();
        var restored = new CloningMachine(pos, level.getBlockState(pos));
        restored.load(saved);
        test.assertTrue(restored.contents.getStackInSlot(CloningMachine.OUTPUT).is(BioResources.GLIDER_EGG.get()),
                "The machine did not save its output");
        test.assertTrue(!menu.quickMoveStack(player, CloningMachine.OUTPUT).isEmpty()
                && inventory.countItem(BioResources.GLIDER_EGG.get()) == 1
                && inventory.countItem(BioResources.MOTH_EGG.get()) == 0
                && inventory.countItem(BioResources.CELL.get()) == 0
                && inventory.countItem(BioResources.FAT.get()) == 1
                && inventory.countItem(Items.ENDER_EYE) == 1 && inventory.countItem(Items.SPIDER_EYE) == 1,
                "Cloner consumed the wrong materials or dispensed the wrong egg");
        var legacy = new net.minecraftforge.items.ItemStackHandler(6);
        legacy.setStackInSlot(0, new ItemStack(BioResources.CELL.get()));
        legacy.setStackInSlot(1, new ItemStack(BioResources.FAT.get(), 2));
        legacy.setStackInSlot(2, new ItemStack(Items.ENDER_EYE, 3));
        legacy.setStackInSlot(3, new ItemStack(Items.SPIDER_EYE, 4));
        legacy.setStackInSlot(4, new ItemStack(Items.CHICKEN));
        legacy.setStackInSlot(5, new ItemStack(Items.CHICKEN_SPAWN_EGG));
        var oldData = new net.minecraft.nbt.CompoundTag();
        oldData.put("Items", legacy.serializeNBT());
        restored.load(oldData);
        restored.load(restored.saveWithoutMetadata());
        test.assertTrue(restored.contents.getStackInSlot(CloningMachine.DONOR).is(Items.CHICKEN)
                        && restored.contents.getStackInSlot(CloningMachine.OUTPUT).is(Items.CHICKEN_SPAWN_EGG),
                "A pre-update machine lost its donor or its output");
        restored.createMenu(2, inventory, player);
        restored.createMenu(3, inventory, player);
        test.assertTrue(inventory.countItem(BioResources.FAT.get()) == 3
                        && inventory.countItem(Items.ENDER_EYE) == 4 && inventory.countItem(Items.SPIDER_EYE) == 5,
                "The legacy catalysts were lost or refunded more than once");
        level.removeBlock(pos, false);
        test.assertTrue(!menu.stillValid(player) && !menu.clickMenuButton(player, CloningMenu.CLONE_BUTTON),
                "A menu remained usable after removal of its machine");
        test.assertTrue(drops(test, Civilization.SALT_SWARM.get().create(level)).stream()
                .anyMatch(item -> item.is(BioResources.SALT_SAMPLE.get()))
                && drops(test, BioResources.CRYSTAL_BUG.get().create(level)).stream()
                .anyMatch(item -> item.is(BioResources.CRYSTAL.get())),
                "Salt swarm or crystal bug donor drop is missing");
        var beast = Civilization.ICE_PACK_BEAST.get().create(level);
        test.assertTrue(drops(test, beast).stream().anyMatch(item -> item.is(BioResources.FAT.get())),
                "Adult pack beasts do not drop biofat");
        beast.setAge(-24000);
        test.assertTrue(drops(test, beast).stream().noneMatch(item -> item.is(BioResources.FAT.get())),
                "A juvenile pack beast dropped biofat");
        if (net.minecraftforge.fml.ModList.get().isLoaded("gtceu")) {
            var oreDrops = new java.util.ArrayList<net.minecraft.world.entity.item.ItemEntity>();
            BioResources.sulfurOre(new net.minecraftforge.event.entity.living.LivingDropsEvent(gliderMob,
                    level.damageSources().playerAttack(player), oreDrops, 0, true));
            test.assertTrue(oreDrops.size() == 1, "Venus kill did not produce the linked GregTech sulfur ore");
        }
        test.succeed();
    }

    @GameTest(template = "drift_empty")
    public static void biofatStoresEnergyAndDrinkRestoresVis(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(pos, BioResources.GENERATOR.get().defaultBlockState());
        var generator = (BiofuelGenerator) level.getBlockEntity(pos);
        test.assertTrue(generator.addFuel()
                && BioResources.FAT.get().getBurnTime(new ItemStack(BioResources.FAT.get()), RecipeType.SMELTING) == 6400,
                "Biofat did not work as generator and furnace fuel");
        var energy = generator.getCapability(ForgeCapabilities.ENERGY, Direction.UP).orElseThrow(IllegalStateException::new);
        test.assertTrue(energy.getEnergyStored() == 32000 && energy.extractEnergy(512, true) == 512
                && energy.getEnergyStored() == 32000 && energy.extractEnergy(512, false) == 512,
                "Incorrect generator output or simulation modified storage");
        var data = generator.saveWithoutMetadata();
        var copy = new BiofuelGenerator(pos, level.getBlockState(pos));
        copy.load(data);
        test.assertTrue(copy.getCapability(ForgeCapabilities.ENERGY, null).orElseThrow(IllegalStateException::new)
                .getEnergyStored() == 31488, "Generator lost its energy across save and load");

        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "BiofuelTester"));
        player.setGameMode(GameType.SURVIVAL);
        if (net.minecraftforge.fml.ModList.get().isLoaded("gtceu")) {
            var cell = new ItemStack(com.gregtechceu.gtceu.common.data.GTItems.BATTERY_LV_SODIUM.get());
            int spent = BiofuelGtCharge.charge(cell, 512);
            var electric = com.gregtechceu.gtceu.api.capability.GTCapabilityHelper.getElectricItem(cell);
            test.assertTrue(spent > 0 && electric.getCharge() * 4 == spent,
                    "Biofuel did not charge a GregTech battery at the declared conversion ratio");
        }
        if (net.minecraftforge.fml.ModList.get().isLoaded("thaumcraft")) verifyWand(test, player);
        var result = BioResources.SULFUR_DRINK.get().finishUsingItem(new ItemStack(BioResources.SULFUR_DRINK.get()), level, player);
        test.assertTrue(result.is(Items.GLASS_BOTTLE) && player.totalExperience == 16,
                "The drink did not return the bottle and experience");
        test.succeed();
    }

    private static void verifyWand(GameTestHelper test, FakePlayer player) {
        var wand = dev.tc4port.thaumcraft.api.wand.WandApi.create(
                dev.tc4port.thaumcraft.api.wand.WandMaterialId.WOOD, dev.tc4port.thaumcraft.api.wand.WandMaterialId.IRON);
        player.setItemInHand(InteractionHand.OFF_HAND, wand);
        int restored = ThaumWandCharge.restore(player);
        test.assertTrue(restored == 8000, "Expected exactly 80 Vis, got " + restored / 100.0);
    }

    private static java.util.List<ItemStack> drops(GameTestHelper test, Mob creature) {
        var level = test.getLevel();
        var origin = test.absolutePos(new BlockPos(2, 2, 2)).getCenter();
        var params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, origin)
                .withParameter(LootContextParams.THIS_ENTITY, creature)
                .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
                .create(LootContextParamSets.ENTITY);
        return level.getServer().getLootData().getLootTable(creature.getType().getDefaultLootTable()).getRandomItems(params);
    }
}
