package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.List;

final class AircraftKit extends Item {
    private final boolean bomber;
    AircraftKit(boolean bomber) {
        super(new Properties().stacksTo(1));
        this.bomber = bomber;
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        var pilot = context.getPlayer();
        if (pilot == null || pilot.isSpectator() || context.getClickedFace() != Direction.UP) return InteractionResult.PASS;
        var pad = context.getClickedPos().above();
        if (pad.getY() > Aircraft.MAX_ALTITUDE) return InteractionResult.FAIL;
        var kit = context.getItemInHand();
        if (!pilot.mayUseItemAt(pad, Direction.UP, kit) || !context.getLevel().mayInteract(pilot, pad))
            return InteractionResult.FAIL;
        if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        var plane = (bomber ? ArmoredVehicles.BOMBER : ArmoredVehicles.FIGHTER).get().create(level);
        if (plane == null) return InteractionResult.FAIL;
        plane.moveTo(pad, Direction.fromYRot(pilot.getYRot()).toYRot(), 0);
        VehicleRecovery.claim(plane, pilot);
        if (kit.has(net.minecraft.core.component.DataComponents.CUSTOM_DATA)) plane.restoreHull(kit.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag());
        var box = plane.getBoundingBox();
        if (!level.getWorldBorder().isWithinBounds(box) || !level.noCollision(plane, box)
                || !level.isUnobstructed(plane) || !level.addFreshEntity(plane)) {
            pilot.displayClientMessage(Component.translatable("aircraft.immersiveastra.space"), true);
            plane.discard();
            return InteractionResult.FAIL;
        }
        if (!pilot.getAbilities().instabuild) kit.shrink(1);
        return InteractionResult.CONSUME;
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flags) {
        lines.add(Component.translatable("aircraft.immersiveastra.hull", Aircraft.maxHull(bomber)));
        lines.add(Component.translatable("aircraft.immersiveastra.ceiling", Aircraft.MAX_ALTITUDE));
        lines.add(Component.translatable("aircraft.immersiveastra.roll", Component.keybind("key.immersiveastra.roll_left"),
                Component.keybind("key.immersiveastra.roll_right"), Component.keybind("key.immersiveastra.recover")));
        lines.add(Component.translatable("aircraft.immersiveastra.controls", Component.keybind("key.jump"),
                Component.keybind("key.sprint"), Component.keybind("key.attack")));
        lines.add(Component.translatable(bomber ? "aircraft.immersiveastra.bomb" : "aircraft.immersiveastra.gun",
                bomber ? ImpactBomb.DAMAGE : AirWeapons.CANNON_DAMAGE));
    }
}
