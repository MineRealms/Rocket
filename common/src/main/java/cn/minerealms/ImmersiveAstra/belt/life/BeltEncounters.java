package cn.minerealms.ImmersiveAstra.belt.life;

import cn.minerealms.ImmersiveAstra.belt.asteroid.Asteroids;
import cn.minerealms.ImmersiveAstra.belt.salvage.Salvage;
import cn.minerealms.ImmersiveAstra.expedition.BeltField;
import cn.minerealms.ImmersiveAstra.expedition.BeltField.Rock;
import cn.minerealms.ImmersiveAstra.expedition.BeltRegions;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import static cn.minerealms.ImmersiveAstra.belt.life.BeltSpecies.*;

/**
 * One record per visited landmark, not per player. The masks describe what has ever been
 * admitted. Chunk unload, a dead mob, a recovered ship or a newly placed console must not
 * trigger another grant. No actor holds tickets and no encounter mutates player cargo.
 */
public final class BeltEncounters {
    private static final int RECORD = 1 << 11, ALERT = 1 << 12, SAFE = 1 << 13, SHIP = 1 << 14, CONTACT = 1 << 15;
    private static final Map<ServerPlayer, Long> STATIC = new WeakHashMap<>();

    private BeltEncounters() {}

    static final class Sites {
        private final Map<UUID, Integer> flags = new HashMap<>();
        private final Runnable dirty;
        Sites(Runnable dirty) { this.dirty = dirty; }
        boolean has(UUID id, int bits) { return (flags.getOrDefault(id, 0) & bits) != 0; }
        void mark(UUID id, int bit) {
            int old = flags.getOrDefault(id, 0);
            if ((old | bit) == old) return;
            flags.put(id, old | bit);
            dirty.run();
        }
        void read(CompoundTag tag) {
            for (Tag row : tag.getList("Sites", Tag.TAG_COMPOUND)) {
                var data = (CompoundTag) row;
                if (data.hasUUID("Site")) flags.merge(data.getUUID("Site"), data.getInt("Mask"), (a,b) -> a | b);
            }
        }
        CompoundTag write(CompoundTag tag) {
            var rows = new ListTag();
            flags.forEach((id, mask) -> {
                var row = new CompoundTag();
                row.putUUID("Site", id);
                row.putInt("Mask", mask);
                rows.add(row);
            });
            tag.put("Sites", rows);
            return tag;
        }
    }

    private static UUID key(Rock r) {
        return UUID.nameUUIDFromBytes(("immersiveastra:belt:" + r.key() + "/" + r.x() + "/" + r.z())
                .getBytes(StandardCharsets.UTF_8));
    }

    static void interfere(ServerPlayer player) {
        long now = player.serverLevel().getGameTime();
        Long until = STATIC.get(player);
        // Explicit immunity after a pulse, even if several wisps attack the same pilot.
        if (until != null && now < until + 120) return;
        STATIC.put(player, now + 60);
        jammed(player);
    }

    public static boolean jammed(ServerPlayer player) {
        Long until = STATIC.get(player);
        if (until == null || !player.serverLevel().dimension().equals(Expeditions.BELT)) return false;
        long remaining = until - player.serverLevel().getGameTime();
        if (remaining <= 0) return false;
        player.displayClientMessage(Component.translatable("immersiveastra.belt.interference", (remaining+19)/20), true);
        return true;
    }

    private static boolean safe(Rock r) { return r.x() == 0 && r.z() == 0; }
    static boolean pacified(ServerLevel level, UUID site) {
        return BeltLog.sites(level).has(site, SAFE);
    }

    static boolean accounted(ServerLevel world, UUID site) {
        if (site == null) return true;
        var sites = BeltLog.sites(world);
        if (sites.has(site, RECORD)) return true;
        if (!Salvage.recordDelivered(world, site)) return false;
        // A ship commit may have reached disk before the containing entity chunk.
        sites.mark(site, RECORD);
        return true;
    }

    static boolean transferRecord(ServerLevel world, UUID site, boolean intoShip) {
        if (accounted(world, site)) return false;
        if (intoShip && !Salvage.deliverRecord(world, site)) return false;
        BeltLog.sites(world).mark(site, RECORD);
        return true;
    }

    public static void pacify(ServerLevel level, Rock rock) {
        if (!level.dimension().equals(Expeditions.BELT)) return;
        BeltLog.sites(level).mark(key(rock), SAFE);
    }

    public static void activate(ServerPlayer player, Rock rock) {
        var level = player.serverLevel();
        if (!level.dimension().equals(Expeditions.BELT) || safe(rock) || player.isSpectator()) return;
        var sites = BeltLog.sites(level);
        UUID id = key(rock);
        if (sites.has(id, SAFE)) return;
        if (level.getDifficulty() == Difficulty.PEACEFUL) {
            sites.mark(id, SAFE);
            player.displayClientMessage(Component.translatable("immersiveastra.belt.quiet"), false);
            return;
        }
        if (!sites.has(id, ALERT)) {
            sites.mark(id, ALERT);
            player.displayClientMessage(Component.translatable("immersiveastra.belt.contact." + rock.site()), false);
        }
        visit(level, rock, id, observers(level));
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 40 != 0) return;
        var level = server.getLevel(Expeditions.BELT);
        if (level == null) return;
        var observers = observers(level);
        if (level.players().isEmpty() && !observers.isEmpty()) level.resetEmptyTime();
        var seen = new HashSet<UUID>();
        if (server.getTickCount()%1800==0 && level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) {
            var sectors = new HashSet<UUID>();
            for (var observer : observers) {
                var id = patrolSector(observer);
                if (sectors.add(id)) wander(level,observer,id);
            }
        }
        for (var pos : observers) {
            var block = BlockPos.containing(pos);
            // Sample the active layout without loading the encounter's chunks.
            for (var rock : BeltRegions.nearby(level, block.getX(), block.getZ(), 24)) {
                if (safe(rock) || (rock.site() == 0 && rock.type() != BeltField.ICE)) continue;
                var center = new BlockPos(rock.x(), rock.y(), rock.z());
                double reach = rock.range() + 58;
                if (pos.distanceToSqr(Vec3.atCenterOf(center)) >= reach * reach) continue;
                var id = key(rock);
                if (seen.add(id)) visit(level, rock, id, observers);
            }
        }
    }

    private static UUID patrolSector(Vec3 pos) {
        var cell=BlockPos.containing(pos);
        return UUID.nameUUIDFromBytes(("ia:patrol/"+(cell.getX()>>9)+"/"+(cell.getY()>>8)+"/"+(cell.getZ()>>9))
                .getBytes(StandardCharsets.UTF_8));
    }

    // Budget by sector, not player. A sector grants a maximum of two recoverable pirate hulls.
    static void wander(ServerLevel world, Vec3 near, UUID sector) {
        if (world.getRandom().nextInt(3)!=0) return;
        var at=BlockPos.containing(near).offset(world.random.nextBoolean()?31:-31,world.random.nextInt(23)-11,0);
        var area=new AABB(at).inflate(6);
        if (!loaded(world,area) || !world.noCollision(null,area) || Asteroids.intersects(world,area)
                || !world.getEntitiesOfClass(LivingEntity.class,area).isEmpty()
                || world.getEntitiesOfClass(BeltActor.class,area.inflate(70)).size()>=6) return;
        int roll=world.random.nextInt(10);
        if (world.getDifficulty()!=Difficulty.PEACEFUL && roll==0 && !BeltLog.sites(world).has(sector,SHIP)) {
            var sites=BeltLog.sites(world);
            for(int wing=0;wing<2;wing++){
                UUID id=UUID.nameUUIDFromBytes((sector+"/wing/"+wing).getBytes(StandardCharsets.UTF_8));
                // Parallel approach lanes must not intersect the other pilot at the departure end.
                var end=at.offset(wing==0?-9:9,0,0);
                var start=end.offset(0,3,18);
                var sweep=new AABB(Vec3.atCenterOf(start),Vec3.atCenterOf(end)).inflate(5);
                if (!loaded(world,sweep) || Asteroids.intersects(world,sweep) || !world.noCollision(null,sweep)
                        || !world.getEntities((Entity)null,sweep,e->!e.isSpectator()).isEmpty()) continue;
                if(!Salvage.skiff(world,start,Vec3.atBottomCenterOf(end),id))continue;
                sites.mark(sector,SHIP);
                spawn(world,sites,id,2,PILOT,start.above(2),end);
                spawn(world,sites,id,0,BOARDER,end.above(2),end);
            }
            return;
        }
        if(world.getDifficulty()!=Difficulty.PEACEFUL && roll<4) {
            if(!world.getEntitiesOfClass(cn.minerealms.ImmersiveAstra.fauna.OuterMob.class,area.inflate(96)).isEmpty())return;
            var mob=cn.minerealms.ImmersiveAstra.fauna.OuterLife.type(
                    cn.minerealms.ImmersiveAstra.fauna.OuterKind.LEVIATHAN).create(world);
            if(mob!=null) {
                mob.moveTo(at.getX()+.5,at.getY(),at.getZ()+.5,0,0);
                world.addFreshEntity(mob);
            }
            return;
        }
        for(int i=-1;i<=1;i++){
            var ray=BeltLife.type(RAY).create(world);
            if(ray==null)break;
            ray.moveTo(at.getX()+i*3,at.getY()+i,at.getZ()+.5,0,0);
            ray.migrate();
            world.addFreshEntity(ray);
        }
    }

    private static List<Vec3> observers(ServerLevel level) {
        var points = new ArrayList<>(Asteroids.crewPositions(level));
        for (var player : level.players()) {
            if (player.isAlive() && !player.isSpectator()) points.add(player.position());
        }
        return points;
    }

    private static boolean close(List<Vec3> observers, BlockPos pos, int radius) {
        var center = Vec3.atCenterOf(pos);
        return observers.stream().anyMatch(point -> point.distanceToSqr(center) < radius * radius);
    }

    private static void visit(ServerLevel level, Rock rock, UUID id, List<Vec3> observers) {
        var sites = BeltLog.sites(level);
        var hall = new BlockPos(rock.x(), rock.y(), rock.z());
        var mouth = hall.south(rock.range());
        boolean outside = close(observers, mouth, 58);
        boolean ambient = level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING);
        if (outside && ambient && rock.type() == BeltField.ICE) {
            spawn(level, sites, id, 6, RAY, mouth.offset(-5, 8, 4), mouth);
            spawn(level, sites, id, 7, RAY, mouth.offset(5, 6, 3), mouth);
        }
        if (sites.has(id, SAFE) || level.getDifficulty() == Difficulty.PEACEFUL) return;
        boolean alarm = sites.has(id, ALERT);
        if (outside && (alarm || ambient)) {
            if (rock.site() == BeltField.RAIDERS) {
                if (!sites.has(id, CONTACT)) {
                    boolean notified = false;
                    for (var p : level.players()) {
                        if (p.isAlive() && !p.isSpectator() && p.blockPosition().closerThan(mouth, 64)) {
                            p.displayClientMessage(Component.translatable("immersiveastra.belt.inbound"), false);
                            notified = true;
                        }
                    }
                    if (notified) sites.mark(id, CONTACT);
                }
                if (!sites.has(id, SHIP)) {
                    var start = mouth.offset(0, 2, 25);
                    var end = mouth.offset(0, 2, 7);
                    var corridor = new AABB(Vec3.atLowerCornerOf(end.offset(-4, 0, -4)), Vec3.atLowerCornerOf(start.offset(5, 4, 5)));
                    if (Salvage.skiffAdmitted(level, id) || (loaded(level, corridor)
                            && !Asteroids.intersects(level, corridor) && level.noCollision(null, corridor)
                            && level.getEntities((Entity) null, corridor, e -> e.isAlive() && !e.isSpectator()).isEmpty()
                            && Salvage.skiff(level, start, Vec3.atBottomCenterOf(end), id))) {
                        sites.mark(id, SHIP);
                    }
                }
                if (sites.has(id, SHIP) && !sites.has(id, 1 << 2)) {
                    Vec3 ship = Salvage.skiffPosition(level, id);
                    if (ship != null && ship.distanceToSqr(Vec3.atBottomCenterOf(mouth.offset(0, 2, 7))) < 2)
                        spawn(level, sites, id, 2, PILOT, BlockPos.containing(ship.add(1, 1.2, 0)), mouth);
                }
                spawn(level, sites, id, 3, BOARDER, mouth.offset(-2, 1, 1), mouth);
            } else if (rock.site() == BeltField.RELAY || rock.site() == BeltField.VAULT) {
                spawn(level, sites, id, 3, DRONE, mouth.offset(3, 3, 3), mouth);
            } else if (rock.site() == BeltField.LAB) {
                spawn(level, sites, id, 3, WISP, mouth.offset(3, 3, 3), mouth);
            }
        }
        if (!alarm || !close(observers, hall, 50)) return;
        switch (rock.site()) {
            case BeltField.MINE -> {
                spawn(level, sites, id, 0, MITE, hall.offset(-4, 0, 0), hall);
                spawn(level, sites, id, 1, MITE, hall.offset(4, 0, 2), hall);
                spawn(level, sites, id, 2, DRONE, hall.offset(-4, -7, 0), hall);
            }
            case BeltField.RAIDERS -> {
                spawn(level, sites, id, 0, BOARDER, hall.offset(-4, 0, 0), hall);
                spawn(level, sites, id, 1, PORTER, hall.offset(4, 0, 2), mouth);
            }
            case BeltField.LAB, BeltField.RELAY, BeltField.VAULT -> {
                spawn(level, sites, id, 0, rock.site() == BeltField.LAB ? WISP : DRONE, hall.offset(4, 1, 0), hall);
                spawn(level, sites, id, 1, rock.site() == BeltField.RELAY ? MITE : DRONE, hall.offset(-4, 1, 0), hall);
            }
        }
    }

    static boolean loaded(ServerLevel level, AABB box) {
        if (box.minY < level.getMinBuildHeight() || box.maxY > level.getMaxBuildHeight()
                || !level.getWorldBorder().isWithinBounds(box)) return false;
        for (int x = (int)Math.floor(box.minX) >> 4; x <= (int)Math.floor(box.maxX) >> 4; x++)
            for (int z = (int)Math.floor(box.minZ) >> 4; z <= (int)Math.floor(box.maxZ) >> 4; z++)
                if (!level.getChunkSource().hasChunk(x, z)) return false;
        return true;
    }

    private static void spawn(ServerLevel level, Sites sites, UUID id, int slot, BeltSpecies species,
                              BlockPos center, BlockPos home) {
        int flag = 1 << slot;
        if (sites.has(id, flag) || !level.hasChunkAt(center)) return;
        var actor = BeltLife.type(species).create(level);
        if (actor == null) return;
        actor.setUUID(UUID.nameUUIDFromBytes((id + "/" + slot).getBytes(StandardCharsets.UTF_8)));
        if (level.getEntity(actor.getUUID()) != null) {
            sites.mark(id, flag);
            return;
        }
        actor.assign(id, home);
        for (int i = 0; i < 5; i++) {
            var at = center.offset(i == 1 ? -1 : i == 2 ? 1 : 0, i == 3 ? 1 : 0, i == 4 ? 1 : 0);
            actor.moveTo(at.getX() + .5, at.getY() + .05, at.getZ() + .5, slot*71, 0);
            var box = actor.getBoundingBox();
            if (loaded(level, box) && !Asteroids.intersects(level, box)
                    && level.noCollision(actor, box) && !level.containsAnyLiquid(box)
                    && level.getEntitiesOfClass(LivingEntity.class, box.inflate(.12, 0, .12), e -> e.isAlive() && !e.isSpectator()).isEmpty()
                    && level.addFreshEntity(actor)) {
                sites.mark(id, flag);
                return;
            }
        }
    }
}
