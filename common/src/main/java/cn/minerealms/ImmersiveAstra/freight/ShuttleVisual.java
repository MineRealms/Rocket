package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardMachine;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Local, non-interactive render pieces. The order ledger is the only cargo holder. */
final class ShuttleVisual {
    private static final Map<MinecraftServer, Map<UUID, Scene>> SCENES = new WeakHashMap<>();
    private static final List<Part> HULL = List.of(
            new Part(Blocks.IRON_BLOCK, -2.8, .18, -1.1, 3.9, 1.15, 2.2, false),
            new Part(Blocks.LIGHT_GRAY_CONCRETE, .75, .26, -.8, 1.25, .85, 1.6, false),
            new Part(Blocks.BLACK_CONCRETE, 1.8, .43, -.55, .45, .45, 1.1, false),
            new Part(Blocks.WAXED_COPPER_BLOCK, -1.55, 1.18, -.74, 2.06, .7, 1.48, false),
            new Part(Blocks.CYAN_CONCRETE, -.9, .28, -1.46, 1.75, .3, 2.92, false),
            new Part(Blocks.GRAY_CONCRETE, -2.75, .32, -1.55, 1.49, .67, .5, false),
            new Part(Blocks.GRAY_CONCRETE, -2.75, .32, 1.05, 1.49, .67, .5, false),
            new Part(Blocks.SEA_LANTERN, -2.85, .44, -1.49, .19, .43, .38, true),
            new Part(Blocks.SEA_LANTERN, -2.85, .44, 1.11, .19, .43, .38, true),
            new Part(Blocks.OCHRE_FROGLIGHT, 1.62, .58, -.74, .35, .3, .18, true),
            new Part(Blocks.PEARLESCENT_FROGLIGHT, 1.62, .58, .56, .35, .3, .18, true)
    );

    private record Part(Block block, double x, double y, double z, double width, double height, double depth,
                        boolean lamp) {}

    private static final class HullPart extends Display.BlockDisplay {
        HullPart(ServerLevel level, Part part, double size) {
            super(EntityType.BLOCK_DISPLAY, level);
            var tag = new CompoundTag();
            var pose = new CompoundTag();
            pose.put("translation", vector(0, 0, 0));
            pose.put("left_rotation", vector(0, 0, 0, 1));
            pose.put("right_rotation", vector(0, 0, 0, 1));
            pose.put("scale", vector(part.width * size, part.height * size, part.depth * size));
            tag.put("transformation", pose);
            tag.put("block_state", NbtUtils.writeBlockState(part.block.defaultBlockState()));
            tag.putFloat("width", 16);
            tag.putFloat("height", 10);
            tag.putFloat("view_range", 1.5f);
            tag.putInt("teleport_duration", 2);
            if (part.lamp) {
                var light = new CompoundTag();
                light.putInt("block", 15);
                light.putInt("sky", 10);
                tag.put("brightness", light);
            }
            readAdditionalSaveData(tag);
        }

        @Override public boolean shouldBeSaved() { return false; }
    }

    private static final class Scene {
        final ServerLevel level;
        final Vec3 dock;
        final boolean heavy;
        final boolean vertical;
        final OrbitalFreight.Stage stage;
        final List<HullPart> parts = new ArrayList<>();
        long updated;
        double progress;
        boolean thrust;

        Scene(ServerLevel level, Vec3 dock, boolean heavy, boolean vertical, OrbitalFreight.Stage stage) {
            this.level = level;
            this.dock = dock;
            this.heavy = heavy;
            this.vertical = vertical;
            this.stage = stage;
        }

        void remove() {
            parts.forEach(HullPart::discard);
            parts.clear();
        }

        void advance(UUID id, long now) {
            double delta = !thrust ? 0 : switch (stage) {
                case APPROACH, RETURN_APPROACH -> -(now - updated) / (double) OrbitalFreight.APPROACH;
                default -> (now - updated) / (double) OrbitalFreight.DEPARTURE;
            };
            double fraction = Math.min(1, Math.max(0, progress + delta));
            double travel = fraction * fraction * (3 - 2 * fraction);
            var center = vertical ? dock.add(0, 18 * travel, 0) : dock.add(-18 * travel, 2 * travel, 0);
            if (!level.hasChunkAt(BlockPos.containing(center))
                    || level.players().stream().noneMatch(player -> player.position().distanceToSqr(center) < 100 * 100)) {
                remove();
                return;
            }
            double size = heavy ? 1.8 : 1;
            if (parts.stream().anyMatch(HullPart::isRemoved)) remove();
            boolean spawn = parts.isEmpty();
            for (int i = 0; i < HULL.size(); i++) {
                var part = HULL.get(i);
                var entity = spawn ? new HullPart(level, part, size) : parts.get(i);
                entity.setPos(center.x + part.x * size, center.y + part.y * size, center.z + part.z * size);
                if (spawn) {
                    if (i == 3) {
                        entity.setCustomName(Component.literal((heavy ? "H1" : "F1") + " · " + id.toString().substring(0, 8)));
                        entity.setCustomNameVisible(true);
                    }
                    parts.add(entity);
                    level.addFreshEntity(entity);
                }
            }
            if (thrust && now % 3 == 0) {
                if (!vertical) level.sendParticles(ParticleTypes.END_ROD, center.x - 2.9 * size, center.y + .67 * size,
                        center.z, 4, .8 * size, .12, size, .02);
                else level.sendParticles(ParticleTypes.END_ROD, center.x - 1, center.y - .4, center.z,
                        4, .7, .65, .7, .02);
            }
        }
    }

    static void show(ServerLevel level, UUID order, Vec3 dock, boolean heavy, boolean vertical, OrbitalFreight.Stage stage,
                     double progress, boolean thrust) {
        var scenes = SCENES.computeIfAbsent(level.getServer(), ignored -> new HashMap<>());
        var scene = scenes.get(order);
        if (scene == null || scene.level != level || !scene.dock.equals(dock)) {
            if (scene != null) scene.remove();
            scene = new Scene(level, dock, heavy, vertical, stage);
            scenes.put(order, scene);
        } else if (scene.stage != stage) {
            var next = new Scene(level, dock, heavy, vertical, stage);
            next.parts.addAll(scene.parts);
            scene = next;
            scenes.put(order, next);
        }
        scene.updated = level.getServer().overworld().getGameTime();
        scene.progress = progress;
        scene.thrust = thrust;
    }

    static void advance(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        advanceFreighters(server, now);
        var scenes = SCENES.get(server);
        if (scenes == null) return;
        scenes.entrySet().removeIf(entry -> {
            if (now - entry.getValue().updated <= 22) {
                entry.getValue().advance(entry.getKey(), now);
                return false;
            }
            entry.getValue().remove();
            return true;
        });
    }

    private static final Map<MinecraftServer, Map<UUID, FreighterScene>> FREIGHTERS = new WeakHashMap<>();
    static final int PORT_TICKS = 100;

    private static final class FreighterScene {
        final ServerLevel level;
        int engine;
        OrbitalFerry visual;
        Vec3 dock, direction;
        float yaw;
        long updated, legStart;
        int movement;

        FreighterScene(ServerLevel level) { this.level = level; }

        void discard() {
            if (visual != null) {
                visual.discard();
                visual = null;
            }
        }

        Vec3 positionAt(long now) {
            double fraction = Math.max(0, Math.min(1, (now - legStart) / (double) PORT_TICKS));
            double offset = movement == 0 ? 0 : movement > 0 ? fraction : 1 - fraction;
            offset = offset * offset * (3 - 2 * offset);
            return dock.add(direction.scale(offset * 48)).add(0, 16 * offset * offset, 0);
        }

        void advance(long now) {
            var point = positionAt(now);
            if (!level.hasChunkAt(BlockPos.containing(point)) || !level.getWorldBorder().isWithinBounds(BlockPos.containing(point))) {
                discard();
                return;
            }
            var hull = AABB.ofSize(point, 18, 6, 18);
            var min = BlockPos.containing(hull.minX, hull.minY, hull.minZ);
            var max = BlockPos.containing(hull.maxX, hull.maxY, hull.maxZ);
            if (min.getY() < level.getMinBuildHeight() || max.getY() >= level.getMaxBuildHeight()
                    || !collisionAreaReady(level,min,max) || !level.getWorldBorder().isWithinBounds(hull)
                    || level.getBlockCollisions(null, hull).iterator().hasNext()
                    || !level.getEntitiesOfClass(OrbitalFerry.class, hull, ship -> ship != visual && ship.isAlive()).isEmpty()) {
                discard();
                return;
            }
            if (visual == null || visual.isRemoved()) {
                visual = new OrbitalFerry(level);
                visual.freighter(true);
                visual.engine(engine);
                visual.setPos(point.x, point.y, point.z);
                visual.setYRot(yaw);
                if (!level.addFreshEntity(visual)) discard();
            } else {
                visual.setPos(point.x, point.y, point.z);
                visual.setYRot(yaw);
            }
        }
    }

    // BlockCollisions probes one cell beyond the AABB, including either side
    // of an exact chunk edge. A ticket may exist before a full chunk is ready.
    // Never let a collision query synchronously generate a neighbouring chunk.
    private static boolean collisionAreaReady(ServerLevel level, BlockPos min, BlockPos max) {
        var source=level.getChunkSource();
        for (int x=(min.getX()-2)>>4;x<=(max.getX()+2)>>4;x++)
            for (int z=(min.getZ()-2)>>4;z<=(max.getZ()+2)>>4;z++)
                if (source.getChunkNow(x,z)==null) return false;
        return true;
    }

    static boolean placeFreighter(MinecraftServer server, UUID ship, FreightAddress yard, FreightAddress terminal,
                              long now, long legStart, int movement) {
        var level = terminal.level(server);
        if (level == null || !level.hasChunkAt(terminal.pos())) return false;
        var port = level.getBlockState(terminal.pos());
        Direction heading = port.hasProperty(HorizontalDirectionalBlock.FACING)
                ? port.getValue(HorizontalDirectionalBlock.FACING) : Direction.SOUTH;
        var dock = Vec3.atCenterOf(terminal.pos().relative(heading, 16)).add(0, 19, 0);
        if (yard != null && yard.dimension().equals(terminal.dimension())
                && level.hasChunkAt(yard.pos())
                && dock.subtract(Vec3.atCenterOf(yard.pos())).horizontalDistanceSqr() < 128 * 128
                && MetaMachine.getMachine(level, yard.pos()) instanceof OrbitalShipyardMachine machine) {
            // Route the transfer past the side of the construction and commissioning corridor.
            heading = machine.getFrontFacing().getOpposite();
            var side = Vec3.atLowerCornerOf(heading.getClockWise().getNormal());
            double offset = dock.subtract(Vec3.atCenterOf(yard.pos())).dot(side);
            double clearance = machine.yard().width() * .5 + 12;
            if (Math.abs(offset) < clearance) {
                dock = dock.add(side.scale((offset < 0 ? -clearance : clearance) - offset));
            }
        }
        var scenes = FREIGHTERS.computeIfAbsent(server, ignored -> new HashMap<>());
        var scene = scenes.get(ship);
        if (scene == null || scene.level != level) {
            if (scene != null) scene.discard();
            scene = new FreighterScene(level);
            scenes.put(ship, scene);
        }
        scene.dock = dock;
        scene.direction = new Vec3(heading.getStepX(), 0, heading.getStepZ());
        scene.yaw = heading.toYRot();
        scene.updated = now;
        scene.legStart = legStart;
        scene.movement = movement;
        scene.engine=cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels.drive(level,ship);
        var position = BlockPos.containing(scene.positionAt(now));
        if (level.getWorldBorder().isWithinBounds(position)) {
            FreightData.lease(server, ship, new FreightAddress(level, position), 2);
        }
        scene.advance(now);
        return scene.visual != null && scene.visual.isAlive() && scene.visual.position().distanceToSqr(dock) < .01;
    }

    static void clearFreighters(MinecraftServer server) {
        var scenes = FREIGHTERS.remove(server);
        if (scenes != null) scenes.values().forEach(FreighterScene::discard);
    }

    private static void advanceFreighters(MinecraftServer server, long now) {
        var scenes = FREIGHTERS.get(server);
        if (scenes == null) return;
        scenes.entrySet().removeIf(entry -> {
            var scene = entry.getValue();
            if (now - scene.updated > 22) { scene.discard(); return true; }
            scene.advance(now);
            return false;
        });
    }

    private static ListTag vector(double... values) {
        var vector = new ListTag();
        for (double value : values) vector.add(FloatTag.valueOf((float) value));
        return vector;
    }

    private ShuttleVisual() {}
}
