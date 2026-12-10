package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.station.airlock.StationPressure;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.ForgeMod;

import java.util.UUID;

public final class StationGravity {
    private static final UUID FIELD = UUID.fromString("8cc24a28-faab-4cd6-84ef-52dbbc9e52cc");
    private static final double[] SCALES = {0, .35, 1, 1.5};
    private static final int[] RADII = {3, 6, 9};

    private StationGravity() {}

    public static boolean hasField(LivingEntity entity) {
        var gravity = entity.getAttribute(ForgeMod.ENTITY_GRAVITY.get());
        return gravity != null && gravity.getModifier(FIELD) != null;
    }

    static double scale(LivingEntity entity) {
        var gravity = entity.getAttribute(ForgeMod.ENTITY_GRAVITY.get());
        var modifier = gravity == null ? null : gravity.getModifier(FIELD);
        return modifier == null ? 0 : 1 + modifier.getAmount();
    }

    static BlockPos panel(StationData.Station station) {
        return StationModule.GRAVITY_CONTROL.cell(station.anchor(), 0, 1, 6, station.layout());
    }

    static double requestedScale(ServerLevel level, StationData.Station station, Player player) {
        if (station == null || !station.phased() || station.gravityMode == 0
                || (station.status != StationData.Status.READY || station.travel != StationData.Travel.IDLE)
                || player.isPassenger() || player.isSpectator() || player.getAbilities().flying) return 0;
        var pos = panel(station);
        int radius = RADII[station.gravityRadius];
        if (!pos.closerThan(player.blockPosition(), radius + .001)) return 0;
        var module = StationModule.GRAVITY_CONTROL;
        var layout = station.layout();
        var local = module.toLocal(station.anchor(), BlockPos.containing(player.getEyePosition()), layout);
        if (local.getZ() <= 0 || local.getZ() >= module.length(layout) - 1
                || module.symbol(local.getX(), local.getY(), local.getZ(), layout) != 'A'
                || !StationPressure.habitable(level, station, player.getEyePosition())) return 0;
        var service = StationModules.at(level, station, module, StationServiceModule.class);
        if (service == null || !level.getBlockState(pos).is(StationEquipment.FIELD_PANEL.get())) return 0;
        long tick = level.getGameTime();
        if (station.gravityPowerTick != tick) {
            if (StationUtilities.restriction(station, 32, 1) != null || !service.supply(false)) return 0;
            StationUtilities.draw(station, 32, 1);
            station.gravityPowerTick = tick;
        }
        return SCALES[station.gravityMode];
    }

    static void tick(ServerPlayer player) {
        var gravity = player.getAttribute(ForgeMod.ENTITY_GRAVITY.get());
        if (gravity == null) return;
        var station = StationService.current(player);
        double requested = requestedScale(player.serverLevel(), station, player);
        var current = gravity.getModifier(FIELD);
        if (current != null && requested > 0 && current.getAmount() == requested - 1) return;
        if (current != null) gravity.removeModifier(FIELD);
        if (requested > 0) gravity.addTransientModifier(new AttributeModifier(FIELD, "S-0 gravity field", requested - 1,
                AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    static final class Panel extends Block {
        Panel() { super(StationEquipment.metal()); }

        @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                                InteractionHand hand, BlockHitResult hit) {
            if (hand != InteractionHand.MAIN_HAND || !player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
            if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
            var station = StationModules.station(server, pos);
            if (station == null || !station.phased() || !station.canBuild(player.getUUID()) || player.isSpectator()
                    || !pos.equals(panel(station)) || !StationModules.formedAtPort(server, station, StationModule.GRAVITY_CONTROL)) {
                return InteractionResult.FAIL;
            }
            if (player.isShiftKeyDown()) station.gravityRadius = (station.gravityRadius + 1) % RADII.length;
            else station.gravityMode = (station.gravityMode + 1) % SCALES.length;
            StationData.get(server.getServer()).setDirty();
            player.displayClientMessage(Component.translatable("immersiveastra.station.gravity.setting",
                    SCALES[station.gravityMode], RADII[station.gravityRadius]), true);
            return InteractionResult.CONSUME;
        }
    }
}
