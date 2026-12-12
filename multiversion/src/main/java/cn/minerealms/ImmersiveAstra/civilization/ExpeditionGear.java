package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.Astra;
import java.util.List;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ExpeditionGear {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Astra.MOD_ID);
    public static final DeferredHolder<Item, Item> BATON = ITEMS.register("eclipse_resonance_baton", Baton::new);
    public static final DeferredHolder<Item, Item> GUARD_PICK = ITEMS.register("ferric_guard_pick", GuardPick::new);

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
    }

    public static void displayItems(CreativeModeTab.Output output) {
        if (!ModList.get().isLoaded("gcyr")) return;
        if (ModList.get().isLoaded("gtceu")) output.accept(BATON.get());
        output.accept(GUARD_PICK.get());
    }

    private static boolean hostile(LivingEntity entity) {
        return entity.isAlive() && (entity instanceof Enemy || entity.getType().getCategory() == MobCategory.MONSTER);
    }

    private static final class Baton extends SwordItem {
        Baton() {
            super(Tiers.IRON, new Item.Properties().durability(208).attributes(net.minecraft.world.item.SwordItem.createAttributes(Tiers.IRON, 1, -2.0f)));
        }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack baton = player.getItemInHand(hand);
            if (level instanceof ServerLevel world && !player.getCooldowns().isOnCooldown(this)) {
                for (Mob target : world.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(8),
                        mob -> hostile(mob) && player.distanceToSqr(mob) <= 64)) {
                    target.addEffect(new MobEffectInstance(MobEffects.GLOWING, 80), player);
                    world.sendParticles(ParticleTypes.END_ROD, target.getX(), target.getEyeY(), target.getZ(),
                            4, 0.18, 0.12, 0.18, 0.02);
                }
                world.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8f, 1.4f);
                player.getCooldowns().addCooldown(this, 160);
                baton.hurtAndBreak(3, player, LivingEntity.getSlotForHand(hand));
            }
            return InteractionResultHolder.sidedSuccess(baton, level.isClientSide);
        }

        @Override public boolean isValidRepairItem(ItemStack item, ItemStack ingredient) {
            return ingredient.is(ExpeditionMaterials.ETCHED_RESONANCE_PLATE.get());
        }

        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("gear.immersiveastra.baton_hint"));
        }
    }

    private static final class GuardPick extends PickaxeItem {
        GuardPick() {
            super(Tiers.IRON, new Item.Properties().durability(384).attributes(DiggerItem.createAttributes(Tiers.IRON, 4, -3.15f)));
        }

        @Override public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
            if (!attacker.level().isClientSide && attacker instanceof Player player && player.isShiftKeyDown()
                    && hostile(target) && !player.getCooldowns().isOnCooldown(this)) {
                target.knockback(0.8, player.getX()-target.getX(), player.getZ()-target.getZ());
                player.getCooldowns().addCooldown(this, 60);
                player.level().playSound(null, target.blockPosition(), SoundEvents.IRON_GOLEM_ATTACK, SoundSource.PLAYERS, 0.45f, 0.8f);
                stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(InteractionHand.MAIN_HAND));
            }
            return super.hurtEnemy(stack, target, attacker);
        }

        @Override public boolean isValidRepairItem(ItemStack item, ItemStack ingredient) {
            return ingredient.is(ExpeditionMaterials.FIRED_FERRIC_HEAD.get());
        }

        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("gear.immersiveastra.pick_hint"));
        }
    }

    private ExpeditionGear() {}
}
