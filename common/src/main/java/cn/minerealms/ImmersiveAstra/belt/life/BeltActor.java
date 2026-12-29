package cn.minerealms.ImmersiveAstra.belt.life;

import cn.minerealms.ImmersiveAstra.belt.asteroid.Asteroids;
import cn.minerealms.ImmersiveAstra.belt.salvage.Salvage;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

import static cn.minerealms.ImmersiveAstra.belt.life.BeltSpecies.*;

/** Short-range three-dimensional steering. Never calls ground navigation or dig goals. */
public final class BeltActor extends BeltActorRig {
    static final int REST = 0, TRACK = 1, WINDUP = 2, SAFE = 3, HAUL = 4, LUNGE = 5;

    final BeltSpecies kind;
    private UUID encounter;
    private BlockPos home;
    private int cool, windup, lunge, retreat;
    private int simulationTicks;
    private boolean carrying, migrating;
    private long departure;
    void migrate(){ migrating=true; departure=level().getGameTime()+1200; home=blockPosition(); }
    private Vec3 nest;
    private ServerPlayer contact;
    private Vec3 course = Vec3.ZERO;

    BeltActor(EntityType<? extends BeltActor> type, Level level, BeltSpecies kind) {
        super(type, level);
        this.kind = kind;
        setNoGravity(true);
        setCanPickUpLoot(false);
    }

    void assign(UUID id, BlockPos anchor) {
        encounter = id;
        home = anchor.immutable();
        carrying = kind == PORTER;
        setPersistenceRequired();
        cool = 20 + random.nextInt(15);
    }

    @Override protected SoundEvent getHurtSound(DamageSource source) {
        return kind == DRONE ? SoundEvents.IRON_GOLEM_HURT : kind == MITE ? SoundEvents.SILVERFISH_HURT
                : kind.crew() ? SoundEvents.PLAYER_HURT : SoundEvents.ALLAY_HURT;
    }

    @Override protected SoundEvent getDeathSound() {
        return kind == DRONE ? SoundEvents.IRON_GOLEM_DEATH : kind == MITE ? SoundEvents.SILVERFISH_DEATH
                : kind.crew() ? SoundEvents.PLAYER_DEATH : SoundEvents.ALLAY_DEATH;
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (encounter != null) tag.putUUID("ExpeditionSite", encounter);
        if (home != null) tag.putLong("Anchor", home.asLong());
        tag.putInt("Rearm", cool);
        tag.putInt("ContactTime", simulationTicks);
        tag.putBoolean("Haul", carrying);
        tag.putBoolean("Migrating",migrating);
        if(migrating) tag.putLong("Departure",departure);
        if (nest != null) {
            tag.putDouble("NestX", nest.x);
            tag.putDouble("NestY", nest.y);
            tag.putDouble("NestZ", nest.z);
        }
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        encounter = tag.hasUUID("ExpeditionSite") ? tag.getUUID("ExpeditionSite") : null;
        home = tag.contains("Anchor") ? BlockPos.of(tag.getLong("Anchor")) : null;
        migrating=kind==RAY && tag.getBoolean("Migrating");
        departure=tag.getLong("Departure");
        cool = Math.max(15, tag.getInt("Rearm"));
        simulationTicks = tag.getInt("ContactTime");
        carrying = kind == PORTER && tag.getBoolean("Haul");
        if (tag.contains("NestY")) nest = new Vec3(tag.getDouble("NestX"),tag.getDouble("NestY"),tag.getDouble("NestZ"));
    }

    @Override protected void releaseCrate() {
        if (carrying && level() instanceof ServerLevel world
                && BeltEncounters.transferRecord(world, encounter, false)) {
            carrying = false;
            spawnAtLocation(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("immersiveastra", "survey_record")));
        }
    }

    @Override protected void customServerAiStep() {
        var world = (ServerLevel) level();
        if (home == null) home = blockPosition();
        if (!world.dimension().equals(Expeditions.BELT)) {
            // Do not follow a player to another dimension or raid an orbital station.
            if (encounter != null) discard();
            return;
        }
        if (kind != RAY && world.getDifficulty() == Difficulty.PEACEFUL) {
            discard();
            return;
        }
        if ((tickCount + getId()) % 8 == 0 || tickCount <= 1) {
            if (!nearby(world)) {
                contact = null;
                course = Vec3.ZERO;
                posture(REST);
                setDeltaMovement(Vec3.ZERO);
                return;
            }
            course = choose(world);
        }
        if (isRemoved()) return;
        Vec3 v = getDeltaMovement().scale(.58).add(course.scale(.42));
        if (lunge > 0) {
            lunge--;
            v = course;
            if (eligible(contact) && getBoundingBox().inflate(.35).intersects(contact.getBoundingBox())
                    && visible(world, contact) && (encounter == null || !BeltEncounters.pacified(world, encounter))) {
                contact.hurt(damageSources().mobAttack(this), kind.damage);
                lunge = 0;
                course = v = Vec3.ZERO;
            }
        }
        if (v.lengthSqr() > .001) {
            var swept = getBoundingBox().expandTowards(v).deflate(.001);
            if (!BeltEncounters.loaded(world, swept) || Asteroids.intersects(world, swept)) {
                v = Vec3.ZERO;
                course = Vec3.ZERO;
            } else {
                float yaw = (float) Math.toDegrees(Math.atan2(-v.x, v.z));
                setYRot(Mth.approachDegrees(getYRot(), yaw, 22));
                yBodyRot = yHeadRot = getYRot();
                setXRot(Mth.clamp((float)-Math.toDegrees(Math.atan2(v.y, v.horizontalDistance())), -52, 52));
            }
        }
        setDeltaMovement(v);
        if (cool > 0) cool--;
        if (windup > 0 && --windup == 0) strike(world);
    }

    private boolean nearby(ServerLevel level) {
        for (var p : level.players()) if (!p.isSpectator() && p.isAlive() && distanceToSqr(p) < 80*80) return true;
        return Asteroids.crewPositions(level).stream().anyMatch(point -> point.distanceToSqr(position()) < 80*80);
    }

    /** Active encounter only. Porters carry a unique quest record. */
    public ServerPlayer threatenedCrew() {
        if (!(level() instanceof ServerLevel level) || kind == RAY || kind == PORTER
                || level.getDifficulty() == Difficulty.PEACEFUL || !eligible(contact)
                || encounter != null && BeltEncounters.pacified(level, encounter)) return null;
        return contact;
    }

    private boolean eligible(ServerPlayer player) {
        return player != null && player.isAlive() && !player.isRemoved() && player.level() == level()
                && !player.isCreative() && !player.isSpectator() && !player.isInvulnerable()
                && !player.isPassenger() && player.blockPosition().closerThan(home, 44);
    }

    private ServerPlayer nearest(ServerLevel world) {
        double range = kind == MITE ? 9 : kind == PILOT ? 11 : 26;
        double best = range*range;
        ServerPlayer result = null;
        for (var p : world.players()) {
            if (!eligible(p)) continue;
            double d = distanceToSqr(p);
            if (d >= best || kind == MITE && d > 2.5*2.5 && p.getDeltaMovement().lengthSqr() < .2
                    && p != getLastHurtByMob()) continue;
            if (!BeltEncounters.loaded(world, getBoundingBox().minmax(p.getBoundingBox())) || !visible(world, p)) continue;
            best = d;
            result = p;
        }
        return result;
    }

    private Vec3 choose(ServerLevel world) {
        simulationTicks += 8;
        Vec3 anchor = Vec3.atBottomCenterOf(home);
        double theta = simulationTicks * .025 + getId() * 1.76;
        if (kind == MITE) {
            if (nest == null) nest = ledge(world);
            anchor = nest;
        }
        if (kind == RAY) {
            if(migrating) {
                if(simulationTicks>1200 || world.getGameTime()>=departure) { discard(); return Vec3.ZERO; }
                double wave=world.getGameTime()*.035;
                return steer(world,anchor.add(6*Math.sin(wave),3*Math.cos(wave),simulationTicks*.16),kind.speed);
            }
            // School dives toward the lee of the rock together, then fans out.
            double wave = Math.floorMod(world.getGameTime() + home.asLong(), 600) / 600.0;
            double retreat = Math.max(0, 1 - 14*Math.abs(wave - .5));
            Vec3 arc = anchor.add(9*Math.sin(theta), 5 + 2*Math.sin(theta*2),
                    5 + 3*Math.cos(theta) - 5*retreat);
            posture(retreat > 0 ? TRACK : REST);
            return steer(world, arc, kind.speed + retreat*.16);
        }
        if (encounter != null && BeltEncounters.pacified(world, encounter)) {
            windup = lunge = 0;
            contact = null;
            posture(SAFE);
            return steer(world, anchor.add(0, kind == MITE ? .06 : 1, 0), .08);
        }
        if (kind == PORTER && carrying && BeltEncounters.accounted(world, encounter)) carrying = false;
        if (kind == PORTER && carrying) {
            posture(HAUL);
            // Follow the open passage before turning toward the docked boat.
            Vec3 ship = encounter == null ? null : Salvage.skiffPosition(world, encounter);
            boolean outside = getZ() > anchor.z - 1;
            boolean docked = ship != null && ship.distanceToSqr(anchor.add(0,2,7)) < .04;
            Vec3 destination = anchor.add(-1, 1.18, 1);
            if (!outside && Math.abs(destination.x - getX()) > .3)
                destination = new Vec3(destination.x, destination.y, getZ());
            if (outside && docked) {
                destination = ship.add(-1, 1.06, 0);
                if (getY() < destination.y - .1) destination = new Vec3(destination.x, destination.y, anchor.z + 1);
                else if (destination.distanceToSqr(position()) < .28
                        && BeltEncounters.transferRecord(world, encounter, true)) {
                    carrying = false;
                    posture(REST);
                    return Vec3.ZERO;
                }
            }
            return steer(world, destination, kind.speed);
        }
        if ((kind == PILOT || kind == PORTER) && encounter != null) {
            var ship = Salvage.skiffPosition(world, encounter);
            if (ship != null && ship.distanceToSqr(anchor) < 40*40) anchor = ship.add(kind == PILOT ? 1 : -1, 1.06, 0);
        }
        if (windup > 0 || lunge > 0) return lunge > 0 ? course : Vec3.ZERO;
        if (retreat > 0) {
            retreat -= 8;
            posture(REST);
            return steer(world, anchor.add(0,.12,0), .24);
        }
        contact = nearest(world);
        if (contact == null) {
            posture(REST);
            if (kind == MITE || kind == PILOT || kind == PORTER) return steer(world, anchor.add(0,.07,0), kind.speed);
            double radius = kind == WISP ? 3.5 : 2.5;
            Vec3 patrol = anchor.add(radius*Math.sin(theta), .8+.55*Math.cos(theta*1.5),
                    radius*Math.cos(theta));
            return steer(world, patrol, kind.speed*.65);
        }
        double dist = distanceTo(contact);
        if (cool == 0 && dist <= attackRange()) {
            posture(WINDUP);
            windup = kind == WISP ? 24 : kind == DRONE ? 16 : 8;
            playSound(kind.crew() ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.NOTE_BLOCK_CHIME.value(), .6f, 1.2f);
            return Vec3.ZERO;
        }
        posture(TRACK);
        Vec3 chase = contact.position().add(0,contact.getBbHeight()*.45,0);
        if (kind == WISP || kind == DRONE) {
            if (dist < 5) chase = position().add(position().subtract(chase).normalize().scale(2)).add(0, .3, 0);
            else chase = chase.add(1.5*Math.cos(theta), .4*Math.sin(theta), 1.5*Math.sin(theta));
        }
        return steer(world, chase, kind.speed);
    }

    private Vec3 ledge(ServerLevel world) {
        // A narrow body can crawl up either side of the shaft. Keep the full hitbox
        // on the near side of the wall; an excavated wall never teleports its occupant.
        int side = getX() < home.getX()+.5 ? -1 : 1;
        for (int step = 1; step <= 5; step++) {
            var wall = blockPosition().offset(step*side, 1, 0);
            if (!world.hasChunkAt(wall)) break;
            if (!world.getBlockState(wall).isCollisionShapeFullBlock(world, wall)
                    && !Asteroids.intersects(world, new AABB(wall))) continue;
            var perch = Vec3.atBottomCenterOf(wall).add(-side*.91,.20,0);
            if (clear(world, perch.subtract(position()))) return perch;
            break;
        }
        return position();
    }

    private double attackRange() {
        return switch (kind) {
            case WISP -> 10;
            case DRONE -> 7;
            case MITE -> 4;
            default -> 1.9;
        };
    }

    private boolean visible(ServerLevel level, ServerPlayer player) {
        return hasLineOfSight(player) && Asteroids.raycast(level, getEyePosition(), player.getEyePosition()) == null;
    }

    private void strike(ServerLevel level) {
        posture(TRACK);
        if (!eligible(contact) || distanceTo(contact) > attackRange() + .25
                || !BeltEncounters.loaded(level, getBoundingBox().minmax(contact.getBoundingBox()))
                || !visible(level, contact) || encounter != null && BeltEncounters.pacified(level, encounter)) return;
        Vec3 delta = contact.getEyePosition().subtract(getEyePosition());
        if (kind == DRONE || kind == WISP) {
            cool = kind == WISP ? 140 : 60;
            for (int i = 1; i < 9; i++) {
                Vec3 p = getEyePosition().add(delta.scale(i / 9d));
                level.sendParticles(kind == WISP ? ParticleTypes.REVERSE_PORTAL : ParticleTypes.ELECTRIC_SPARK,
                        p.x, p.y, p.z, 1, .035,.035,.035,0);
            }
            if (kind == WISP) BeltEncounters.interfere(contact);
        } else if (kind == MITE) {
            cool = 40;
            course = steer(level, contact.position().add(0, .45, 0), .55);
            lunge = 7;
            retreat = 24;
            posture(LUNGE);
            return;
        } else cool = 28;
        contact.hurt(damageSources().mobAttack(this), kind.damage);
    }

    /** Sweep the entire local hull over upcoming travel, then probe alternate axes in 3D.
     * Actual translation remains vanilla collision movement, including moving supports. */
    private Vec3 steer(ServerLevel world, Vec3 goal, double limit) {
        Vec3 delta = goal.subtract(position());
        double d = delta.length();
        if (d < .14) return Vec3.ZERO;
        Vec3 dir = delta.scale(1/d);
        double speed = Math.min(limit, d/6);
        double probe = Math.min(1.7, Math.min(d, speed*8));
        if (clear(world, dir.scale(probe))) return dir.scale(speed);
        Vec3 side = new Vec3(dir.z, 0, -dir.x);
        if (side.lengthSqr() < .001) side = new Vec3(1,0,0);
        side = side.normalize();
        if ((getId() & 1) == 0) side = side.scale(-1);
        Vec3 up = side.cross(dir);
        for (int i = 0; i < 8; i++) {
            Vec3 axis = (i & 2) == 0 ? side : up;
            if ((i & 1) == 1) axis = axis.scale(-1);
            Vec3 alt = i < 4 ? dir.scale(.5).add(axis).normalize() : axis;
            if (clear(world, alt.scale(probe))) return alt.scale(speed*.8);
        }
        return Vec3.ZERO;
    }

    private boolean clear(ServerLevel level, Vec3 offset) {
        var volume = getBoundingBox().expandTowards(offset).deflate(.001);
        return BeltEncounters.loaded(level, volume) && !Asteroids.intersects(level, volume) && level.noCollision(this, volume);
    }
}
