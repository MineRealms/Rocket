package cn.minerealms.ImmersiveAstra.hv;

import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import com.google.gson.Gson;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.UUID;

public final class FlightRocket extends Entity {
    private static final Gson JSON = new Gson();
    private static final TicketType<UUID> FLIGHT =
            TicketType.create("astra_uncrewed", Comparator.<UUID>naturalOrder(), 80);
    private static final EntityDataAccessor<Integer> MODEL = SynchedEntityData.defineId(FlightRocket.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ENGINE = SynchedEntityData.defineId(FlightRocket.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> LANDED = SynchedEntityData.defineId(FlightRocket.class, EntityDataSerializers.BOOLEAN);
    private HvFlightComputer computer;
    private BlockPos home;
    private UUID owner;
    private int crossings;

    public FlightRocket(EntityType<? extends FlightRocket> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        data.define(MODEL, 0).define(ENGINE, 0).define(LANDED, false);
    }

    public HvVehicle vehicle() { return HvVehicle.values()[entityData.get(MODEL)]; }
    public HvPropulsion propulsion() { return HvPropulsion.values()[entityData.get(ENGINE)]; }
    public boolean landed() { return entityData.get(LANDED); }
    @Override public boolean isPickable() { return landed(); }

    void launch(ServerPlayer pilot, BlockPos pad, HvVehicle vehicle, HvPropulsion profile) {
        home = pad.immutable();
        owner = pilot.getUUID();
        computer = new HvFlightComputer(vehicle, profile);
        computer.begin();
        setPos(Vec3.atBottomCenterOf(home));
        sync();
    }

    private void sync() {
        entityData.set(MODEL, computer.vehicle().ordinal());
        entityData.set(ENGINE, computer.propulsion().ordinal());
        entityData.set(LANDED, computer.phase() == HvFlightComputer.Phase.LANDED);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) return;
        if (computer == null || owner == null || home == null) { discard(); return; }
        if (landed()) return;
        if (tickCount % 40 == 1)
            level.getChunkSource().addRegionTicket(FLIGHT, chunkPosition(), 2, getUUID());
        // Keep the same 50 ms integration steps even during unmanned time acceleration.
        for (int step = 0; step < 20 && !computer.terminal(); step++) {
            computer.step(.05);
            boolean up = computer.altitude() >= 100_000;
            if (up != SpaceRuntime.inSpace(level)) {
                var destination = level.getServer().getLevel(up ? SpaceRuntime.SPACE : Level.OVERWORLD);
                if (destination == null || crossings != (up ? 0 : 1)) { fail(level); return; }
                Vec3 arrival = positionFor(up);
                var moved = changeDimension(new DimensionTransition(destination, arrival, Vec3.ZERO,
                        0, 0, DimensionTransition.PLACE_PORTAL_TICKET));
                if (moved instanceof FlightRocket next && next.level() == destination) {
                    next.crossings++;
                    destination.getChunkSource().addRegionTicket(FLIGHT, next.chunkPosition(), 2, next.getUUID());
                } else fail(level);
                return;
            }
        }
        if (computer.phase() == HvFlightComputer.Phase.FAILED) { fail(level); return; }
        setPos(positionFor(SpaceRuntime.inSpace(level)));
        if (computer.terminal()) {
            sync();
            notifyOwner(level, "returned");
        }
    }

    // Scale the physical trajectory into the two playable vertical ranges.
    private Vec3 positionFor(boolean space) {
        double altitude = Math.max(0, computer.altitude());
        double y = space ? SpaceRuntime.SPACE_ENTRY_HEIGHT + (altitude - 100_000) / 1500
                : home.getY() + Math.min(1, altitude / 100_000) * 200;
        return new Vec3(home.getX() + .5, y, home.getZ() + .5);
    }

    private void notifyOwner(ServerLevel level, String key) {
        ServerPlayer pilot = level.getServer().getPlayerList().getPlayer(owner);
        if (pilot != null) pilot.displayClientMessage(Component.translatable("astra.flight." + key,
                vehicle().display, home.toShortString()), false);
    }

    private void fail(ServerLevel level) {
        notifyOwner(level, "failed");
        discard();
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!landed()) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer pilot) || !pilot.getUUID().equals(owner) || isRemoved()
                || level().dimension() != Level.OVERWORLD || crossings != 2 || !computer.verifiedFlight())
            return InteractionResult.FAIL;
        boolean orbital = vehicle() == HvVehicle.L10;
        if (orbital && !computer.verifiedOrbit()) return InteractionResult.FAIL;
        if (orbital) {
            var data = pilot.getPersistentData();
            var persisted = data.getCompound(Player.PERSISTED_NBT_TAG);
            persisted.putBoolean(FlightKitItem.ORBITAL, true);
            data.put(Player.PERSISTED_NBT_TAG, persisted);
            if (propulsion().qualifiesForAlfheim()) AlfheimTravel.recordFlight(pilot, propulsion().name());
        }
        var proof = new ItemStack((orbital ? Propulsion.ORBITAL_DATA : Propulsion.FLIGHT_DATA).get());
        discard();
        if (!pilot.addItem(proof)) pilot.drop(proof, false);
        return InteractionResult.CONSUME;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (computer == null) return;
        tag.putUUID("Pilot", owner);
        tag.putLong("Pad", home.asLong());
        tag.putInt("Crossings", crossings);
        tag.putString("Flight", JSON.toJson(computer.snapshot()));
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (!tag.hasUUID("Pilot") || !tag.contains("Flight")) return;
        owner = tag.getUUID("Pilot");
        home = BlockPos.of(tag.getLong("Pad"));
        crossings = tag.getInt("Crossings");
        computer = HvFlightComputer.restore(JSON.fromJson(tag.getString("Flight"), HvFlightComputer.Snapshot.class));
        sync();
    }
}
