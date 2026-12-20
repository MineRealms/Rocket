package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.Vec3;

final class VehicleKitItem extends Item {
    private final boolean spring;

    VehicleKitItem(boolean spring) {
        super(new Properties().stacksTo(1));
        this.spring = spring;
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        var player = context.getPlayer();
        if (player == null || player.isSpectator() || context.getClickedFace() != Direction.UP) return InteractionResult.PASS;
        var pos = context.getClickedPos().above();
        var stack = context.getItemInHand();
        var level = context.getLevel();
        if (!player.mayUseItemAt(pos, Direction.UP, stack) || !level.mayInteract(player, pos)) return InteractionResult.FAIL;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;

        var vehicle = (spring ? ArmoredVehicles.SPRING_TANK.get() : ArmoredVehicles.VEHICLE.get()).create(server);
        if (vehicle == null) return InteractionResult.FAIL;
        vehicle.setYRot(Direction.fromYRot(player.getYRot()).toYRot());
        vehicle.setPos(Vec3.atBottomCenterOf(pos));
        vehicle.setIntegrity(stack.has(DataComponents.CUSTOM_DATA) && stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().contains("HullIntegrity")
                ? stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getFloat("HullIntegrity") : ArmoredVehicle.MAX_INTEGRITY);
        vehicle.setClimbing(stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getBoolean("ClimbMode"));
        var box = vehicle.getBoundingBox();
        if (!server.getWorldBorder().isWithinBounds(box) || !server.noCollision(vehicle, box)
                || !server.isUnobstructed(vehicle) || !server.addFreshEntity(vehicle)) {
            player.displayClientMessage(Component.translatable("vehicle.immersiveastra.no_space"), true);
            vehicle.discard();
            return InteractionResult.FAIL;
        }
        VehicleMaintenance.claim(vehicle,player);
        if (!player.getAbilities().instabuild) stack.shrink(1);
        return InteractionResult.CONSUME;
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("vehicle.immersiveastra.controls", Component.keybind("key.immersiveastra.armored_climb")));
        if (spring) lines.add(Component.translatable("vehicle.immersiveastra.spring_jump", Component.keybind("key.jump")));
    }
}
