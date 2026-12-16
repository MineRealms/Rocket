package audit;

import cn.minerealms.ImmersiveAstra.belt.asteroid.AsteroidEntity;
import cn.minerealms.ImmersiveAstra.belt.asteroid.Asteroids;
import cn.minerealms.ImmersiveAstra.belt.life.BeltActor;
import cn.minerealms.ImmersiveAstra.belt.ruins.BeltRuins;
import cn.minerealms.ImmersiveAstra.belt.ruins.RuinLayout;
import cn.minerealms.ImmersiveAstra.belt.salvage.MovingBase;
import cn.minerealms.ImmersiveAstra.belt.salvage.Salvage;
import cn.minerealms.ImmersiveAstra.belt.salvage.SalvageAudit;
import cn.minerealms.ImmersiveAstra.expedition.BeltField;
import cn.minerealms.ImmersiveAstra.expedition.ExpeditionPlatform;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.File;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Tests the ordinary dedicated-server tick and restarts against the same on-disk world. */
@Mod.EventBusSubscriber(modid = "immersiveastra")
public final class AsteroidAudit {
    private static AsteroidAudit run;

    private final MinecraftServer server;
    private final ServerLevel belt;
    private final boolean resume;
    private final File checkpointFile;
    private final BeltField.Rock relay;
    private final BeltField.Rock raid;
    private final BlockPos relayCenter;
    private final BlockPos raidCenter;
    private final ServerPlayer first;
    private ServerPlayer second;
    private CompoundTag checkpoint;
    private int joined;
    private int openedRaid;
    private Set<UUID> raiders;

    private AsteroidAudit(MinecraftServer server, boolean resume) throws Exception {
        this.server = server;
        this.resume = resume;
        belt = Objects.requireNonNull(server.getLevel(Expeditions.BELT), "belt dimension missing");
        relay = BeltField.rock(belt.getSeed(), 0, 0);
        raid = BeltField.rock(belt.getSeed(), 1, 0);
        relayCenter = center(relay);
        raidCenter = center(raid);
        checkpointFile = server.getWorldPath(LevelResource.ROOT).resolve("asteroid-audit.dat").toFile();
        if (resume) {
            require(checkpointFile.isFile(), "checkpoint missing. Run asteroids first");
            checkpoint = NbtIo.readCompressed(checkpointFile);
            require(checkpoint.getLong("Seed") == belt.getSeed(), "checkpoint belongs to a different world");
        } else {
            require(!checkpointFile.exists(), "checkpoint already exists. Use a fresh world");
        }
        server.setDifficulty(Difficulty.NORMAL, true);
        belt.setChunkForced(relayCenter.getX() >> 4, relayCenter.getZ() >> 4, true);
        belt.getChunkAt(relayCenter);
        belt.getChunkAt(relayCenter.north(16));
        belt.getChunkAt(pallet(relay, -1));
        belt.getChunkAt(pallet(relay, 1));
        if (!resume) {
            check(bodies(relayCenter).isEmpty(), "fresh world has no asteroid entity before any player approaches");
        }
        first = player("AsteroidA");
    }

    private ServerPlayer player(String name) {
        var player = SalvageAudit.make(belt, name);
        player.setGameMode(GameType.CREATIVE);
        player.getAbilities().flying = true;
        player.setNoGravity(true);
        player.setPos(Vec3.atBottomCenterOf(relayCenter.south(relay.range() + 14)).add(0, 10, 0));
        return player;
    }

    private static BlockPos center(BeltField.Rock rock) {
        return new BlockPos(rock.x(), rock.y(), rock.z());
    }

    private static BlockPos pallet(BeltField.Rock rock, int side) {
        return center(rock).offset(RuinLayout.palletX(rock, side), RuinLayout.PALLET_Y, RuinLayout.palletZ(rock));
    }

    private List<AsteroidEntity> bodies(BlockPos at) {
        return belt.getEntitiesOfClass(AsteroidEntity.class, new AABB(at).inflate(1), entity ->
                entity.rock() != null && center(entity.rock()).equals(at));
    }

    private static AABB voxel(BlockPos pos) {
        return new AABB(pos).deflate(.1);
    }

    private void realPallet(BeltField.Rock rock, int side) {
        var clamp = pallet(rock, side);
        var barrel = clamp.above();
        var deck = new AABB(clamp.east()).deflate(.05);
        check(belt.getBlockState(clamp).equals(Salvage.pallet(0, 0, 0))
                        && belt.getBlockEntity(barrel) instanceof BarrelBlockEntity
                        && !Asteroids.intersects(belt, deck.move(0, 1, 0)),
                "pallet retains its real clamp and barrel and has room to stand " + clamp);
        var falling = Entity.collideBoundingBox(first, new Vec3(0, -2, 0), deck.move(0, 1.5, 0), belt, List.of());
        check(Math.abs(falling.y + .55) < .01, "original pallet deck still supports moving entities " + clamp);
    }

    private void generatedRelay() {
        var panel = relayCenter.south(5);
        check(belt.getBlockState(panel).is(ExpeditionPlatform.block(RuinLayout.PANEL))
                        && Asteroids.material(belt, relayCenter.south(3)) == 0,
                "relay instrument is a block and its hallway remains clear of asteroid voxels");
        realPallet(relay, -1);
        realPallet(relay, 1);
    }

    private BlockPos findSurface() {
        for (int x = 10; x <= 14; x++) {
            for (int z = -14; z <= -10; z++) {
                for (int y = relay.range() + 2; y > 12; y--) {
                    var pos = relayCenter.offset(x, y, z);
                    if (Asteroids.material(belt, pos) == 0) continue;
                    if (Asteroids.material(belt, pos.below()) != 0 && belt.getBlockState(pos).isAir()) {
                        return pos;
                    }
                    break;
                }
            }
        }
        throw new AssertionError("could not find a mineable exposed wall above the relay");
    }

    private static void aimAt(ServerPlayer player, BlockPos pos, double lift) {
        player.setPos(Vec3.atBottomCenterOf(pos).add(0, lift, 0));
        player.setDeltaMovement(Vec3.ZERO);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(pos));
    }

    private void setUpMiners(BlockPos pos) {
        for (var player : List.of(first, second)) {
            player.setGameMode(GameType.SURVIVAL);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.NETHERITE_PICKAXE));
        }
        aimAt(first, pos, 1.25);
        aimAt(second, pos.east(8), 5);
    }

    private void mine(AsteroidEntity asteroid) {
        var representative = asteroid.rock();
        var chips = BeltField.arc(representative);
        check(chips.stream().anyMatch(chip -> {
            var at = new BlockPos(chip.x(), chip.y(), chip.z());
            belt.getChunkAt(at);
            return belt.getBlockState(at).isAir() && Asteroids.material(belt, at) > 0
                    && Asteroids.intersects(belt, voxel(at));
        }), "asteroid fragments collide through entity voxels in otherwise empty chunks");

        var pos = findSurface();
        var probe = new cn.minerealms.ImmersiveAstra.belt.vessel.VesselDynamics();
        probe.rebuild(java.util.Map.of(BlockPos.ZERO,net.minecraft.world.level.block.Blocks.IRON_BLOCK.defaultBlockState()));
        var pose = new org.joml.Quaternionf().rotateY(.2f);
        var above = Vec3.atCenterOf(pos.above(5));
        check(probe.free(belt, null, above, pose) && !probe.free(belt, null, Vec3.atCenterOf(pos), pose)
                        && !probe.clearPath(belt, null, above, Vec3.atCenterOf(pos.below(2)), pose),
                "a rotating vessel is free above the wall but cannot overlap or sweep through it");
        var standingOn = voxel(pos).move(0, 2, 0);
        var drop = new Vec3(0, -3, 0);
        var clipped = Entity.collideBoundingBox(first, drop, standingOn, belt, List.of());
        check(belt.getBlockState(pos).isAir() && Asteroids.intersects(belt, voxel(pos))
                        && Math.abs(clipped.y + 1.1) < .01,
                "vanilla movement stops on an asteroid voxel at " + pos + " movement=" + clipped);

        setUpMiners(pos);
        aimAt(first, pos, 9);
        check(!Asteroids.mine(first, pos), "out-of-reach mining is rejected");
        aimAt(first, pos, 1.25);
        var tool = first.getMainHandItem();
        first.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        check(!Asteroids.mine(first, pos), "empty-hand mining is rejected");
        first.setItemInHand(InteractionHand.MAIN_HAND, tool);
        var dropArea = new AABB(pos).inflate(2);
        check(belt.getEntitiesOfClass(ItemEntity.class, dropArea).isEmpty(), "mining site starts without item drops");
        check(Asteroids.mine(first, pos), "equipped player mines one exposed voxel");
        var drops = belt.getEntitiesOfClass(ItemEntity.class, dropArea);
        check(drops.size() == 1 && drops.get(0).getItem().getCount() == 1, "one mined voxel drops a single item");
        check(!Asteroids.mine(first, pos), "first player cannot claim the same voxel again");
        aimAt(first, pos.east(8), 5);
        aimAt(second, pos, 1.25);
        check(!Asteroids.mine(second, pos) && Asteroids.material(belt, pos) == 0
                        && !Asteroids.intersects(belt, voxel(pos)),
                "repeat attempts by both players leave one hole");
        check(belt.getEntitiesOfClass(ItemEntity.class, dropArea).equals(drops)
                        && drops.get(0).getItem().getCount() == 1,
                "repeat attempts pay neither player a duplicate item");
        var opened = Entity.collideBoundingBox(first, drop, standingOn, belt, List.of());
        check(Math.abs(opened.y + 2.1) < .01 && Asteroids.material(belt, pos.below()) > 0,
                "movement drops through the mined voxel and stops at the next layer " + opened);
        cn.minerealms.ImmersiveAstra.belt.asteroid.AsteroidMeshAudit.verify(asteroid.shape(),pos);
        checkpoint.putLong("Mined", pos.asLong());
        checkpoint.putInt("AdjacentMaterial", Asteroids.material(belt, pos.below()));
    }

    private AABB raidArea() {
        return new AABB(raidCenter).inflate(36, 24, 115);
    }

    private Set<UUID> actorIds() {
        return belt.getEntitiesOfClass(BeltActor.class, raidArea()).stream()
                .filter(Entity::isAlive).map(Entity::getUUID).collect(Collectors.toSet());
    }

    private void openRaid(int tick) {
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 6; z++) {
                var chunk = raidCenter.offset(x * 16, 0, z * 16);
                if (z >= 4) belt.setChunkForced(chunk.getX() >> 4, chunk.getZ() >> 4, true);
                belt.getChunkAt(chunk);
            }
        }
        belt.setChunkForced(raidCenter.getX() >> 4, raidCenter.getZ() >> 4, true);
        belt.getChunkAt(pallet(raid, -1));
        for (var player : List.of(first, second)) {
            player.setGameMode(GameType.CREATIVE);
            player.getAbilities().flying = true;
        }
        var console = raidCenter.south(5);
        first.setPos(Vec3.atBottomCenterOf(console.east(2)));
        // One player at the hall and one within 58 blocks of the outer hatch.
        // Both can still reach the console at Z+5.
        second.setPos(Vec3.atBottomCenterOf(raidCenter.south(8)));
        check(BeltRuins.use(first, console, InteractionHand.MAIN_HAND)
                        && BeltRuins.use(second, console, InteractionHand.MAIN_HAND),
                "both players can operate the eastern raid console");
        var actors = belt.getEntitiesOfClass(BeltActor.class, raidArea());
        long boarders = actors.stream().filter(actor -> kind(actor, "eva_boarder")).count();
        long porters = actors.stream().filter(actor -> kind(actor, "salvage_porter")).count();
        if (!resume) {
            check(boarders == 2 && porters == 1 && actors.size() == 3,
                    "the raid admits two boarders and one porter " + actors);
            raiders = actorIds();
        } else {
            raiders = checkpoint.getAllKeys().stream().filter(k -> k.startsWith("actor."))
                    .map(k -> UUID.fromString(k.substring(6))).collect(Collectors.toSet());
        }
        openedRaid = tick;
    }

    private static boolean kind(Entity entity, String path) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath().equals(path);
    }

    private boolean finishRaid(int tick) throws Exception {
        var hulls = belt.getEntitiesOfClass(MovingBase.class, raidArea());
        if (tick - openedRaid < 50) return false;
        if ((hulls.isEmpty() || bodies(raidCenter).isEmpty()) && tick - openedRaid < 160) return false;
        check(bodies(raidCenter).size() == 1 && hulls.size() == 1 && actorIds().containsAll(raiders),
                "raid bodies=" + bodies(raidCenter).size() + " skiffs=" + hulls.size() + " crew=" + actorIds() + " initial=" + raiders);
        realPallet(raid, -1);
        if (resume) {
            check(checkpoint.getUUID("Skiff").equals(hulls.get(0).getUUID()) && raiders.size()==3
                    && actorIds().equals(raiders), "same skiff and same initial crew after restart");
            return true;
        }
        checkpoint.putUUID("Skiff",hulls.get(0).getUUID());
        for (UUID id : raiders) checkpoint.putBoolean("actor." + id,true);
        require(server.saveEverything(false, true, true), "server did not flush the checkpoint world");
        NbtIo.writeCompressed(checkpoint, checkpointFile);
        System.out.println("ASTEROID_AUDIT CHECKPOINT " + checkpointFile);
        return true;
    }

    private boolean advance(int tick) throws Exception {
        if (openedRaid != 0) return finishRaid(tick);
        var bodies = bodies(relayCenter);
        if (bodies.isEmpty() && tick < 160) return false;
        require(bodies.size() == 1, "expected one relay asteroid, found " + bodies.size());
        var asteroid = bodies.get(0);
        if (second == null) {
            if (!resume) {
                checkpoint = new CompoundTag();
                checkpoint.putLong("Seed", belt.getSeed());
                checkpoint.putUUID("Asteroid", asteroid.getUUID());
            }
            second = player("AsteroidB");
            joined = tick;
            return false;
        }
        if (tick - joined < 20) return false;
        check(checkpoint.getUUID("Asteroid").equals(asteroid.getUUID()) && belt.players().containsAll(List.of(first, second)),
                "two players sharing the field see the same single relay asteroid " + asteroid.getUUID());
        generatedRelay();
        cn.minerealms.ImmersiveAstra.belt.vessel.VesselWorkAudit.run(belt,checkpoint,resume);
        if (resume) {
            var pos = BlockPos.of(checkpoint.getLong("Mined"));
            belt.getChunkAt(pos);
            setUpMiners(pos);
            aimAt(first, pos.east(8), 5);
            aimAt(second, pos, 1.25);
            check(Asteroids.material(belt, pos) == 0 && !Asteroids.intersects(belt, voxel(pos))
                            && Asteroids.material(belt, pos.below()) == checkpoint.getInt("AdjacentMaterial")
                            && !Asteroids.mine(second, pos),
                    "restart restores the mined hole, preserves its adjoining voxel and rejects another claim");
            System.out.println("ASTEROID_AUDIT RESTORED " + asteroid.getUUID());
            openRaid(tick);
            return false;
        }
        mine(asteroid);
        openRaid(tick);
        return false;
    }

    private static void require(boolean result, String label) {
        if (!result) throw new AssertionError(label);
    }

    private static void check(boolean result, String label) {
        require(result, label);
        System.out.println("ASTEROID_AUDIT PASS " + label);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(TickEvent.ServerTickEvent event) {
        var mode = System.getProperty("astra.audit.mode", "");
        if (event.phase != TickEvent.Phase.END || !mode.equals("asteroids") && !mode.equals("asteroidsResume")) return;
        var server = event.getServer();
        int tick = server.getTickCount();
        if (tick < 24 || server.isStopped()) return;
        try {
            if (run == null) run = new AsteroidAudit(server, mode.equals("asteroidsResume"));
            if (!run.advance(tick)) return;
            System.out.println("ASTEROID_AUDIT COMPLETE " + mode);
        } catch (Throwable error) {
            System.out.println("ASTEROID_AUDIT FAIL " + mode + " " + error);
            error.printStackTrace();
        }
        server.halt(false);
    }
}
