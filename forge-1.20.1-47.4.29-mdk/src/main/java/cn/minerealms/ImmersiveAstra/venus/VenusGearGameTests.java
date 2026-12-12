package cn.minerealms.ImmersiveAstra.venus;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

@GameTestHolder(ExampleMod.MODID)
@PrefixGameTestTemplate(false)
public final class VenusGearGameTests {
    @GameTest(template = "venus_underground_base")
    public static void venusTableCombinesRelevantEnchantments(GameTestHelper test) {
        ItemStack blade = VenusUnderground.CAVE_BLADE.get().getDefaultInstance();
        boolean foundCombined = false;
        for (int seed = 0; seed < 256; seed++) {
            var offers = EnchantmentHelper.selectEnchantment(RandomSource.create(seed), blade, 30, false);
            var enchantments = offers.stream().map(offer -> offer.enchantment).toList();
            test.assertTrue(enchantments.stream().noneMatch(enchantment -> enchantment == Enchantments.ALL_DAMAGE_PROTECTION)
                            && enchantments.stream().distinct().count() == offers.size(),
                    "The table rolled an armor enchantment or a duplicate for a Venus blade");
            foundCombined |= enchantments.contains(Enchantments.SHARPNESS) && enchantments.contains(Enchantments.SMITE);
            var vanilla = EnchantmentHelper.selectEnchantment(RandomSource.create(seed), new ItemStack(Items.IRON_SWORD), 30, false);
            test.assertTrue(vanilla.stream().noneMatch(offer -> offer.enchantment == Enchantments.SHARPNESS)
                            || vanilla.stream().noneMatch(offer -> offer.enchantment == Enchantments.SMITE),
                    "The table relaxed enchantment restrictions for a vanilla sword");
        }
        test.assertTrue(foundCombined, "The table did not offer Sharpness together with Smite for a Venus blade");
        test.assertTrue(EnchantmentHelper.getAvailableEnchantmentResults(30, blade, false).stream()
                        .anyMatch(offer -> offer.enchantment == Enchantments.MENDING)
                        && EnchantmentHelper.getAvailableEnchantmentResults(30, new ItemStack(Items.IRON_SWORD), false).stream()
                        .noneMatch(offer -> offer.enchantment == Enchantments.MENDING),
                "The table did not scope treasure enchantments to Venus gear");
        ItemStack axe = VenusUnderground.CAVE_AXE.get().getDefaultInstance();
        test.assertTrue(EnchantmentHelper.getAvailableEnchantmentResults(30, axe, false).stream()
                        .anyMatch(offer -> offer.enchantment == Enchantments.SHARPNESS),
                "The table did not offer an applicable axe enchantment");
        ItemStack pick = VenusUnderground.SURVEY_PICK.get().getDefaultInstance();
        var pickOffers = EnchantmentHelper.getAvailableEnchantmentResults(30, pick, false);
        test.assertTrue(pickOffers.stream().anyMatch(offer -> offer.enchantment == Enchantments.SILK_TOUCH)
                        && pickOffers.stream().anyMatch(offer -> offer.enchantment == Enchantments.BLOCK_FORTUNE)
                        && pickOffers.stream().noneMatch(offer -> offer.enchantment == Enchantments.SHARPNESS),
                "The table did not respect the Venus pickaxe's enchantment type");
        Player player = test.makeMockSurvivalPlayer();
        player.giveExperienceLevels(40);
        var menu = new EnchantmentMenu(0, player.getInventory(),
                ContainerLevelAccess.create(test.getLevel(), test.absolutePos(new BlockPos(1, 1, 1))));
        menu.getSlot(0).set(blade);
        menu.getSlot(1).set(new ItemStack(Items.LAPIS_LAZULI, 3));
        menu.costs[2] = 30;
        test.assertTrue(menu.clickMenuButton(player, 2) && blade.isEnchanted()
                        && menu.getSlot(1).getItem().isEmpty() && player.experienceLevel == 37,
                "The enchanting table did not apply its roll and charge the usual lapis and levels");
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void venusAnvilCombinesRelevantBooks(GameTestHelper test) {
        Player player = test.makeMockSurvivalPlayer();
        player.giveExperienceLevels(40);
        ItemStack book = EnchantedBookItem.createForEnchantment(new EnchantmentInstance(Enchantments.SMITE, 3));
        EnchantedBookItem.addEnchantment(book, new EnchantmentInstance(Enchantments.ALL_DAMAGE_PROTECTION, 2));
        ItemStack blade = VenusUnderground.CAVE_BLADE.get().getDefaultInstance();
        blade.enchant(Enchantments.SHARPNESS, 2);
        var result = EnchantmentHelper.getEnchantments(anvilResult(test, player, blade, book));
        test.assertTrue(result.getOrDefault(Enchantments.SHARPNESS, 0) == 2
                        && result.getOrDefault(Enchantments.SMITE, 0) == 3
                        && !result.containsKey(Enchantments.ALL_DAMAGE_PROTECTION),
                "The anvil did not retain both weapon enchantments or let an armor enchantment through");
        ItemStack protection = EnchantedBookItem.createForEnchantment(new EnchantmentInstance(Enchantments.ALL_DAMAGE_PROTECTION, 2));
        player.getAbilities().instabuild = true;
        test.assertTrue(anvilResult(test, player, blade, protection).isEmpty(),
                "Creative anvil use applied Protection to the Venus blade");
        player.getAbilities().instabuild = false;
        ItemStack helmet = VenusUnderground.SURVEY_HELMET.get().getDefaultInstance();
        helmet.enchant(Enchantments.BLAST_PROTECTION, 2);
        test.assertTrue(EnchantmentHelper.getEnchantments(anvilResult(test, player, helmet, protection)).keySet()
                        .containsAll(List.of(Enchantments.ALL_DAMAGE_PROTECTION, Enchantments.BLAST_PROTECTION)),
                "The anvil rejected two applicable protection enchantments on a Venus helmet");
        ItemStack vanilla = new ItemStack(Items.IRON_SWORD);
        vanilla.enchant(Enchantments.SHARPNESS, 2);
        test.assertTrue(anvilResult(test, player, vanilla, book).isEmpty(),
                "The anvil relaxed enchantment restrictions for a vanilla sword");
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void venusBladeHitsWithoutAttackDelay(GameTestHelper test) {
        var target = test.spawnWithNoFreeWill(EntityType.PIG, 1, 1, 1);
        var player = test.makeMockSurvivalPlayer();
        Player control = test.makeMockSurvivalPlayer();
        control.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        player.setItemInHand(InteractionHand.MAIN_HAND, VenusUnderground.CAVE_BLADE.get().getDefaultInstance());
        test.assertTrue(player.getAttackStrengthScale(0) == 1 && control.getAttackStrengthScale(0) == 0,
                "The blade did not start fully charged or changed the normal sword's attack indicator");
        player.attack(target);
        float healthAfterFirst = target.getHealth();
        player.attack(target);
        test.assertTrue(healthAfterFirst < target.getMaxHealth()
                        && target.getHealth() < healthAfterFirst && player.getAttackStrengthScale(0) == 1,
                "The second immediate Venus blade hit did not deal damage at full attack strength");
        var normalTarget = test.spawnWithNoFreeWill(EntityType.PIG, 2, 1, 1);
        var normalDamage = control.damageSources().playerAttack(control);
        test.assertTrue(normalTarget.hurt(normalDamage, 1) && !normalTarget.hurt(normalDamage, 1),
                "A normal player attack bypassed the target's hit immunity");
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void venusAxeWaitsFortyTicksBetweenAttacks(GameTestHelper test) {
        var player = test.makeMockSurvivalPlayer();
        var target = test.spawnWithNoFreeWill(EntityType.PIG, 1, 1, 1);
        var axe = VenusUnderground.CAVE_AXE.get();
        player.setItemInHand(InteractionHand.MAIN_HAND, axe.getDefaultInstance());
        player.attack(target);
        float healthAfterFirst = target.getHealth();
        test.assertTrue(healthAfterFirst < target.getMaxHealth() && player.getCooldowns().isOnCooldown(axe),
                "The first Venus axe attack failed or did not set a cooldown");
        var weakness = target.getEffect(MobEffects.WEAKNESS);
        var slowness = target.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        test.assertTrue(weakness != null && weakness.getAmplifier() == 1 && weakness.getDuration() == 160
                        && slowness != null && slowness.getAmplifier() == 1 && slowness.getDuration() == 160,
                "An axe hit did not apply Weakness II and Slowness II for eight seconds");
        target.removeEffect(MobEffects.WEAKNESS);
        target.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        for (int tick = 0; tick < 39; tick++) {
            player.getCooldowns().tick();
        }
        target.invulnerableTime = 0;
        player.setItemInHand(InteractionHand.MAIN_HAND, axe.getDefaultInstance());
        player.attack(target);
        test.assertTrue(target.getHealth() == healthAfterFirst && player.getCooldowns().isOnCooldown(axe),
                "At tick 39, swapping axes let the player deal another hit or speed up the cooldown");
        test.assertTrue(!target.hasEffect(MobEffects.WEAKNESS) && !target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                "A blocked attack reapplied axe effects during cooldown");
        player.getCooldowns().tick();
        player.attack(target);
        test.assertTrue(target.getHealth() < healthAfterFirst && player.getCooldowns().isOnCooldown(axe),
                "At tick 40, the next Venus axe attack did not deal damage");
        var level = test.getLevel();
        var recipe = level.getRecipeManager().byKey(ForgeRegistries.ITEMS.getKey(axe)).orElseThrow();
        test.assertTrue(recipe.getResultItem(level.registryAccess()).is(axe)
                        && recipe.getIngredients().stream().anyMatch(ingredient ->
                                ingredient.test(VenusUnderground.PLATE.get().getDefaultInstance())),
                "The Venus axe could not be crafted from an inscribed plate");
        test.succeed();
    }

    private static ItemStack anvilResult(GameTestHelper test, Player player, ItemStack left, ItemStack book) {
        var menu = new AnvilMenu(0, player.getInventory(),
                ContainerLevelAccess.create(test.getLevel(), test.absolutePos(new BlockPos(1, 1, 1))));
        menu.getSlot(0).set(left);
        menu.getSlot(1).set(book);
        return menu.getSlot(2).getItem();
    }

    private VenusGearGameTests() {}
}
