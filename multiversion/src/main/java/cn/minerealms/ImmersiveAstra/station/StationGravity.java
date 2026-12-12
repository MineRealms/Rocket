package cn.minerealms.ImmersiveAstra.station;


import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import static cn.minerealms.ImmersiveAstra.station.StationModule.GRAVITY_CONTROL;

final class StationGravity {
    private static final ResourceLocation FIELD = ResourceLocation.parse("immersiveastra:station_gravity");
    private static final ResourceLocation ANNEX = ResourceLocation.parse("immersiveastra:annex_gravity");
    static boolean inAnnex(net.minecraft.world.entity.LivingEntity actor) {
        var value = actor.getAttribute(Attributes.GRAVITY);
        return value != null && value.getModifier(ANNEX) != null;
    }

    static final double[] SCALES = {0, .35, 1, 1.5};
    static final int[] RADII = {3, 6, 9};

    static double scale(ServerPlayer player) {
        var attribute = player.getAttribute(Attributes.GRAVITY);
        var modifier = attribute == null ? null : attribute.getModifier(FIELD);
        return modifier == null ? (cn.minerealms.ImmersiveAstra.space.SpaceRuntime.hasGravityField(player) ? 1 : 0)
                : 1 + modifier.amount();
    }

    static boolean change(ServerPlayer player, StationService s) {
        if (player.isShiftKeyDown()) s.radius = (s.radius + 1) % RADII.length;
        else s.gravity = (s.gravity + 1) % SCALES.length;
        s.index.setDirty();
        player.displayClientMessage(Component.translatable("astra.station.field", SCALES[s.gravity], RADII[s.radius]),true);
        return true;
    }

    private static double requested(ServerLevel level, ServerPlayer player) {
        if (player.isPassenger() || player.isSpectator() || player.getAbilities().flying) return 1;
        var s = StationWing.find(level,player.blockPosition());
        if (s == null || s.gravity == 2 || !StationWing.has(s,GRAVITY_CONTROL)) return 1;
        var anchor = StationWing.anchor(s);
        var panel = GRAVITY_CONTROL.cell(anchor,0,1,6,StationLayout.PHASED);
        if (!panel.closerThan(player.blockPosition(),RADII[s.radius] + .001)
                || !StationPlan.MODULES.get(GRAVITY_CONTROL).rooms().contains(player.blockPosition().subtract(anchor))) return 1;
        if (!(StationMachines.at(level,s,GRAVITY_CONTROL) instanceof StationServiceModule controller)
                || !controller.supply(false)) return 1;
        return SCALES[s.gravity];
    }

    static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var attribute = player.getAttribute(Attributes.GRAVITY);
        if (attribute == null) return;
        var station = StationWing.find(player.serverLevel(),player.blockPosition());
        boolean annex = station != null && station.online && station.backbone && station.annexes.stream()
                .anyMatch(a -> a.plan().rooms().contains(player.blockPosition().subtract(StationWing.anchor(station))));
        if (annex && !inAnnex(player)) attribute.addTransientModifier(new AttributeModifier(ANNEX,0,AttributeModifier.Operation.ADD_VALUE));
        else if (!annex && inAnnex(player)) attribute.removeModifier(ANNEX);
        var current = attribute.getModifier(FIELD);
        double target = requested(player.serverLevel(),player);
        if (current != null && current.amount() == target - 1) return;
        if (current != null) attribute.removeModifier(FIELD);
        if (target != 1) attribute.addTransientModifier(new AttributeModifier(FIELD,target-1,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }
}
