package cn.minerealms.ImmersiveAstra.venus;

import cn.minerealms.ImmersiveAstra.Astra;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class VenusGear {
    private static final int AXE_COOLDOWN_TICKS = 40;

    public static boolean isVenusGear(ItemStack stack) {
        return isWeapon(stack) || stack.is(VenusUnderground.SURVEY_PICK.get())
                || stack.is(VenusUnderground.SURVEY_HELMET.get());
    }

    public static boolean isWeapon(ItemStack stack) {
        return isRapidWeapon(stack) || stack.is(VenusUnderground.CAVE_AXE.get());
    }

    public static boolean isRapidWeapon(ItemStack stack) {
        return stack.is(VenusUnderground.CAVE_BLADE.get());
    }

    public static boolean acceptsEnchantment(ItemStack stack, Holder<Enchantment> enchantment) {
        return stack.supportsEnchantment(enchantment) || stack.isPrimaryItemFor(enchantment);
    }

    public static List<EnchantmentInstance> enchantmentOffers(ItemStack stack, int power, Stream<Holder<Enchantment>> pool) {
        var offers = new ArrayList<EnchantmentInstance>();
        var server = ServerLifecycleHooks.getCurrentServer();
        // Venus relics also roll treasure enchantments from the active data-pack registry.
        if (server != null) pool = server.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .holders().map(holder -> holder);
        for (var holder : pool.toList()) {
            var enchantment = holder.value();
            if (!acceptsEnchantment(stack, holder)) continue;
            for (int level = enchantment.getMaxLevel(); level >= enchantment.getMinLevel(); level--) {
                if (power >= enchantment.getMinCost(level) && power <= enchantment.getMaxCost(level)) {
                    offers.add(new EnchantmentInstance(holder, level));
                    break;
                }
            }
        }
        return offers;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void axeCooldown(AttackEntityEvent event) {
        Player player = event.getEntity();
        if (!player.getMainHandItem().is(VenusUnderground.CAVE_AXE.get())) {
            return;
        }
        var axe = VenusUnderground.CAVE_AXE.get();
        if (player.getCooldowns().isOnCooldown(axe)) {
            event.setCanceled(true);
        } else if (!player.level().isClientSide()) {
            player.getCooldowns().addCooldown(axe, AXE_COOLDOWN_TICKS);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void axeDebuffs(LivingDamageEvent.Post event) {
        var source = event.getSource();
        if (event.getNewDamage() <= 0 || !(source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK))
                || !(source.getDirectEntity() instanceof LivingEntity attacker)
                || !attacker.getMainHandItem().is(VenusUnderground.CAVE_AXE.get())) {
            return;
        }
        LivingEntity target = event.getEntity();
        target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 160, 1), attacker);
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 160, 1), attacker);
    }

    @SubscribeEvent
    public static void describeCooldown(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (isRapidWeapon(stack)) {
            event.getToolTip().add(Component.translatable("item.immersiveastra.venus_cave_blade.cooldown"));
        } else if (stack.is(VenusUnderground.CAVE_AXE.get())) {
            event.getToolTip().add(Component.translatable("item.immersiveastra.venus_cave_axe.cooldown"));
            event.getToolTip().add(Component.translatable("item.immersiveastra.venus_cave_axe.debuffs"));
        }
    }

    private VenusGear() {}
}
