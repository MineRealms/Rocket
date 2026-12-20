package cn.minerealms.ImmersiveAstra.civilization;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;

public final class ResidentWeaponLayer<T extends Mob, M extends EntityModel<T> & ArmedModel> extends ItemInHandLayer<T, M> {
    private final boolean weaponFocus;

    public ResidentWeaponLayer(RenderLayerParent<T, M> parent, ItemInHandRenderer renderer) {
        this(parent, renderer, false);
    }

    public ResidentWeaponLayer(RenderLayerParent<T, M> parent, ItemInHandRenderer renderer, boolean weaponFocus) {
        super(parent, renderer);
        this.weaponFocus = weaponFocus;
    }

    public static boolean weaponsDrawn(Mob mob) {
        return mob.isAggressive() || mob.swinging || mob.isUsingItem();
    }

    private boolean weapon(ItemStack stack) {
        if (stack.isEmpty()) return false;
        var item = stack.getItem();
        return weaponFocus || item instanceof SwordItem || item instanceof AxeItem || item instanceof ProjectileWeaponItem
                || item instanceof TridentItem;
    }

    @Override protected void renderArmWithItem(LivingEntity entity, ItemStack stack, ItemDisplayContext perspective,
                                                HumanoidArm arm, PoseStack pose, MultiBufferSource buffers, int light) {
        if (entity instanceof Mob mob && weapon(stack)) {
            if (!weaponsDrawn(mob)) return;
            var hand = arm == mob.getMainArm() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            var other = hand == InteractionHand.MAIN_HAND ? mob.getOffhandItem() : mob.getMainHandItem();
            if (weapon(other)) {
                var active = mob.isUsingItem() ? mob.getUsedItemHand()
                        : mob.swinging && mob.swingingArm != null ? mob.swingingArm : InteractionHand.MAIN_HAND;
                if (hand != active) return;
            }
        }
        super.renderArmWithItem(entity, stack, perspective, arm, pose, buffers, light);
    }
}
