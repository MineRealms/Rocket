package cn.minerealms.ImmersiveAstra.space;

import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import cn.minerealms.ImmersiveAstra.station.StationBulkhead;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;


/** Input and collision rules shared by client prediction and the server's authoritative player pose. */
public final class MicrogravityMotion {
    private static final int INPUT_TIMEOUT = 12;
    private static final double LOOK_AHEAD = .45;

    private MicrogravityMotion() {}

    public interface User {
        Input astra$microgravityInput();
    }

    public static final class Input {
        private Level level;
        private int lastInput;
        private int lastTransition = Integer.MIN_VALUE;
        private boolean held;
        private final ForwardTaps taps = new ForwardTaps();

        private void clear(Level current) {
            level = current;
            held = false;
            lastTransition = Integer.MIN_VALUE;
            taps.reset();
        }

        private void accept(Player player, boolean forward) {
            if (level != player.level()) clear(player.level());
            lastInput = player.tickCount;
            held = forward;
            taps.update(forward, lastInput);
        }
    }

    public static boolean permitted(Player p) {
        return orbital(p.level())
                && p.isAlive() && !p.isPassenger() && !p.isSleeping() && !p.isSpectator()
                && !p.getAbilities().flying && !p.isFallFlying() && !p.isInWater() && !p.isInLava()
                && !p.isAutoSpinAttack();
    }

    public static boolean orbital(Level level) { return SpaceRuntime.inSpace(level) || PlanetRegistry.weightless(level); }

    private static boolean weightless(Player p) { return orbital(p.level()) && !SpaceRuntime.hasGravityField(p); }

    private static Input input(Player player) { return ((User) player).astra$microgravityInput(); }

    public static void sampleLocal(Player player, boolean forward) {
        Input input = input(player);
        if (!permitted(player)) input.clear(player.level());
        else input.accept(player, forward);
    }

    public static void receive(ServerPlayer player, ResourceLocation dimension, boolean forward) {
        if (!dimension.equals(player.level().dimension().location())) return;
        Input input = input(player);
        if (!permitted(player)) {
            input.clear(player.level());
            return;
        }
        expire(player, input);
        boolean changed = forward != input.held;
        boolean wasManual = manual(input);
        input.accept(player, forward);
        // The following vanilla movement packet can already be entering the opening.
        if (manual(input) && !wasManual || (changed || forward) && input.lastTransition != player.tickCount) {
            input.lastTransition = player.tickCount;
            updatePose(player);
        }
    }

    private static void expire(Player player, Input input) {
        if (input.level != player.level() || player.tickCount - input.lastInput > INPUT_TIMEOUT)
            input.clear(player.level());
    }

    public static boolean updatePose(Player player) {
        if (player.level().isClientSide && !player.isLocalPlayer()) return false;
        Input input = input(player);
        if (!permitted(player)) {
            input.clear(player.level());
            return false;
        }
        expire(player, input);
        if (!fits(player, Pose.SWIMMING, Vec3.ZERO)) return false;
        boolean upright = fits(player, Pose.STANDING, Vec3.ZERO);
        if (!upright || manual(input) || input.held && lowOpeningAhead(player) != null) {
            player.setPose(Pose.SWIMMING);
            return true;
        }
        return false;
    }

    public static Vec3 travel(Player player, Vec3 movement) {
        if (!player.isLocalPlayer() || !permitted(player)) return movement;
        Input input = input(player);
        if (!input.held || !updatePose(player)) return movement;
        player.setSprinting(false);
        if (!weightless(player)) return movement;
        Vec3 horizontal = Vec3.directionFromRotation(0, player.getYRot());
        Vec3 tunnel = lowOpeningAhead(player);
        var velocity = player.getDeltaMovement();
        Vec3 look = player.getLookAngle();
        Vec3 probe = player.position().add(0, .3, 0);
        boolean vertical = Math.abs(look.y) > .7 && (widePassage(player, probe, Direction.Axis.Y)
                || widePassage(player, probe.add(look.scale(LOOK_AHEAD)), Direction.Axis.Y));
        if (vertical) {
            velocity = velocity.add(look.scale(.055));
        } else if (tunnel != null || !fits(player, Pose.STANDING, Vec3.ZERO)) {
            // Keep motion level inside a low passage, and steer toward its clearance at the entrance.
            double shift = tunnel == null ? 0 : tunnel.y;
            velocity = new Vec3(velocity.x, Math.max(-.12, Math.min(.12, shift * .4)), velocity.z)
                    .add(horizontal.scale(.055));
        } else {
            velocity = velocity.add(look.scale(.055));
        }
        if (!vertical && Math.abs(movement.x) < .001 && movement.z >= 0 && Math.abs(look.y) < .5) {
            Direction.Axis axis = Math.abs(horizontal.x) > Math.abs(horizontal.z) ? Direction.Axis.X : Direction.Axis.Z;
            if (Math.max(Math.abs(horizontal.x), Math.abs(horizontal.z)) > .97) {
                Vec3 ahead = probe.add(horizontal.scale(LOOK_AHEAD));
                if (widePassage(player, ahead, axis)) {
                    Vec3 center = Vec3.atCenterOf(BlockPos.containing(ahead));
                    velocity = velocity.add(axis == Direction.Axis.X
                            ? new Vec3(0, 0, (center.z - ahead.z) * .045)
                            : new Vec3((center.x - ahead.x) * .045, 0, 0));
                }
            }
        }
        if (velocity.lengthSqr() > .28 * .28) velocity = velocity.normalize().scale(.28);
        player.setDeltaMovement(velocity);
        return Vec3.ZERO;
    }

    private static boolean widePassage(Player player, Vec3 probe, Direction.Axis axis) {
        return StationBulkhead.corridor(player.level(), BlockPos.containing(probe), axis);
    }

    private static boolean manual(Input input) { return input.held && input.taps.active(); }

    private static Vec3 lowOpeningAhead(Player player) {
        Vec3 offset = Vec3.directionFromRotation(0, player.getYRot()).scale(LOOK_AHEAD);
        double shift = LowPassage.entryShift(y -> fits(player, Pose.STANDING, offset.add(0, y, 0)),
                y -> fits(player, Pose.SWIMMING, offset.add(0, y, 0)),
                y -> fits(player, Pose.SWIMMING, new Vec3(0, y, 0)));
        return Double.isNaN(shift) ? null : offset.add(0, shift, 0);
    }

    private static boolean fits(Player player, Pose pose, Vec3 offset) {
        return player.level().noCollision(player, player.getDimensions(pose)
                .makeBoundingBox(player.position().add(offset)).deflate(1e-7));
    }
}
