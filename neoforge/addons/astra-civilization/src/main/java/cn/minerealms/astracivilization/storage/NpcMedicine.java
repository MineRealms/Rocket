package cn.minerealms.astracivilization.storage;

import java.util.function.Predicate;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.alchemy.PotionContents;

public final class NpcMedicine {
    private NpcMedicine() {}

    public static boolean safeFood(ItemStack stack, Mob patient) {
        return NpcFood.safeConsumable(stack, patient);
    }

    public static boolean healingPotion(ItemStack stack) {
        if (!(stack.getItem() instanceof PotionItem) || stack.getUseAnimation() != UseAnim.DRINK
                || !NpcFood.ordinary(stack)) return false;
        var effects = stack.getOrDefault(net.minecraft.core.component.DataComponents.POTION_CONTENTS, PotionContents.EMPTY).getAllEffects();
        return java.util.stream.StreamSupport.stream(effects.spliterator(), false).noneMatch(effect -> effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL)
                && java.util.stream.StreamSupport.stream(effects.spliterator(), false).anyMatch(effect -> effect.getEffect() == MobEffects.HEAL
                        || effect.getEffect() == MobEffects.REGENERATION);
    }

    public static int treatmentSlot(Container supply, Mob patient, boolean hungry) {
        int bestSlot = -1;
        double bestScore = 0;
        for (int i = 0; i < supply.getContainerSize(); i++) {
            double score = treatmentScore(supply.getItem(i), patient, hungry);
            if (score > bestScore) {
                bestScore = score;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    public static double treatmentScore(ItemStack stack, Mob patient, boolean hungry) {
        float missing = patient.getMaxHealth() - patient.getHealth();
        boolean regenerating = patient.hasEffect(MobEffects.REGENERATION);
        if ((hungry || missing >= 2 && !regenerating) && safeFood(stack, patient)) {
            int nutrition = stack.getFoodProperties(patient).nutrition();
            double score = Math.min(missing, nutrition * 0.5) + (hungry ? nutrition * 0.5 : 0);
            return stack.is(Items.GOLDEN_APPLE) && patient.getHealth() > patient.getMaxHealth() * 0.35F
                    ? score * 0.5 : score;
        }
        if (missing < 4 || regenerating || !healingPotion(stack)) return 0;
        double potency = 0;
        boolean instant = false;
        for (var effect : stack.getOrDefault(net.minecraft.core.component.DataComponents.POTION_CONTENTS, PotionContents.EMPTY).getAllEffects()) {
            if (effect.getEffect() == MobEffects.HEAL) {
                potency += Math.scalb(4.0, Math.min(10, effect.getAmplifier()));
                instant = true;
            }
            if (effect.getEffect() == MobEffects.REGENERATION)
                potency += effect.getDuration() / (double) Math.max(1, 50 >> Math.min(6, effect.getAmplifier()));
        }
        return Math.min(missing, potency) - (hungry ? 0.5 : 0)
                + (instant && patient.getHealth() <= patient.getMaxHealth() * 0.5F ? 1 : 0);
    }

    public static int administer(ItemStack dose, Mob patient) {
        return administer(dose, patient, null);
    }

    public static int administer(ItemStack dose, Mob patient, net.minecraft.world.SimpleContainer returnsTo) {
        if (dose.getFoodProperties(patient) != null) {
            int nutrition = NpcFood.finishDose(dose, patient, returnsTo);
            if (nutrition > 0) patient.heal(Math.max(1, nutrition * .5F));
            return nutrition;
        }
        var item = dose.getItem();
        var food = dose.getFoodProperties(patient);
        var leftover = dose.finishUsingItem(patient.level(), patient);
        if (item instanceof PotionItem && (leftover.isEmpty() || leftover.is(item)))
            leftover = Items.GLASS_BOTTLE.getDefaultInstance();
        if (!leftover.isEmpty() && !leftover.is(item)) patient.spawnAtLocation(leftover);
        if (food == null) return 0;
        patient.heal(Math.max(1, food.nutrition() * 0.5F));
        return food.nutrition();
    }

    public static boolean needsGear(Mob mob, Predicate<ItemStack> gear) {
        if (!gear.test(mob.getMainHandItem())) return true;
        for (var slot : EquipmentSlot.values()) {
            if (slot.isArmor() && mob.getItemBySlot(slot).isEmpty()) return true;
        }
        return false;
    }

    public static int gearSlot(Container source, Mob mob, Predicate<ItemStack> gear, Predicate<ItemStack> canStow) {
        int bestSlot = -1;
        double bestScore = -1;
        for (int i = 0; i < source.getContainerSize(); i++) {
            var stack = source.getItem(i);
            if (stack.isEmpty() || !gear.test(stack)) continue;
            var slot = mob.getEquipmentSlotForItem(stack);
            var worn = mob.getItemBySlot(slot);
            boolean weapon = slot == EquipmentSlot.MAINHAND;
            if (!worn.isEmpty() && (!weapon || gear.test(worn) || !canStow.test(worn))) continue;
            var attribute = weapon ? Attributes.ATTACK_DAMAGE : Attributes.ARMOR;
            double[] total = {0};
            stack.forEachModifier(slot, (key, modifier) -> {
                if (key.equals(attribute)) total[0] += modifier.amount();
            });
            double score = (weapon ? 100 : 0) + total[0]
                    + (stack.isEnchanted() ? 1 : 0);
            if (score > bestScore) {
                bestScore = score;
                bestSlot = i;
            }
        }
        return bestSlot;
    }
}
