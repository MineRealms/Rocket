package cn.minerealms.ImmersiveAstra.hv;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.ground.GroundSystems;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

public final class FlightKitItem extends Item {
    static final String ORBITAL = "immersiveastra:orbital";
    private final HvVehicle vehicle;
    private final HvPropulsion profile;

    public FlightKitItem(HvVehicle vehicle, HvPropulsion profile) {
        super(new Properties().stacksTo(1));
        this.vehicle = vehicle;
        this.profile = profile;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getClickedFace() != Direction.UP) return InteractionResult.FAIL;
        if (context.getLevel().isClientSide) return InteractionResult.SUCCESS;
        if (!(context.getPlayer() instanceof ServerPlayer player)) return InteractionResult.FAIL;
        ServerLevel level = player.serverLevel();
        var pad = context.getClickedPos();
        if (level.dimension() != Level.OVERWORLD || !SpaceRuntime.rocketTravelEnabled()
                || player.server.getLevel(SpaceRuntime.host()) == null)
            return deny(player, "dimension");
        if (profile.arcane() && (!Propulsion.enabled(profile.name().startsWith("THAUMIC"))
                || !player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getBoolean(ORBITAL)))
            return deny(player, "orbit");
        if (!GroundSystems.ready(level, pad, vehicle)) return deny(player, "pad");
        if (!level.mayInteract(player, pad) || !player.mayBuild()
                || !level.getBlockState(pad).isFaceSturdy(level, pad, Direction.UP))
            return deny(player, "clear");
        var rocket = new FlightRocket(Astra.ROCKET.get(), level);
        rocket.prepare(player, pad.above(), vehicle, profile);
        var column = rocket.getBoundingBox().expandTowards(0, level.getMaxBuildHeight() - pad.getY(), 0);
        if (!level.getWorldBorder().isWithinBounds(column) || !level.noCollision(rocket, column)
                || !level.getEntitiesOfClass(FlightRocket.class, column).isEmpty())
            return deny(player, "clear");
        if (!level.addFreshEntity(rocket)) return InteractionResult.FAIL;
        if (!player.hasInfiniteMaterials()) context.getItemInHand().shrink(1);
        player.displayClientMessage(Component.translatable("astra.flight.staged", vehicle.display), false);
        return InteractionResult.CONSUME;
    }

    private static InteractionResult deny(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("astra.flight." + key), true);
        return InteractionResult.FAIL;
    }
}
