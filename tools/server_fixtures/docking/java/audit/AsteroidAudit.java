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
    private static ServerPlayer protectedMiner;
    private static BlockPos protectedVoxel;
    private static int callbacks;
    private static Runnable race;

    @SubscribeEvent
    public static void miningProtection(net.minecraftforge.event.level.BlockEvent.BreakEvent event) {
        if (protectedMiner == null || event.getPlayer() != protectedMiner || !event.getPos().equals(protectedVoxel)) return;
        if (race!=null){
            var action=race;
            race=null;
            action.run();
            return;
        }
        if (++callbacks == 1) event.setCanceled(true);
        else protectedMiner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }

    private final MinecraftServer server;
    private final ServerLevel belt;
    private final boolean resume;
    private final File checkpointFile;
    private final BeltField.Rock relay;
    private final BeltField.Rock raid;
    private final BlockPos relayCenter;
    private final BlockPos raidCenter;
    private final BlockPos small;
    private final boolean projectedRelay;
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
        projectedRelay=cn.minerealms.ImmersiveAstra.expedition.BeltRegions.virtual(belt,relay);
        // An upgraded test world can still own its original projected relay and edits.
        var sample=projectedRelay?relay:cn.minerealms.ImmersiveAstra.expedition.BeltRegions.nearby(belt,0,0,4800).stream()
                .filter(r->r.r()>=24&&r.r()<BeltField.LARGE&&r.site()==BeltField.NONE
                        &&cn.minerealms.ImmersiveAstra.expedition.BeltRegions.virtual(belt,r))
                .min(java.util.Comparator.comparingDouble(r->center(r).distSqr(relayCenter))).orElseThrow();
        small=center(sample);
        belt.setChunkForced(small.getX()>>4,small.getZ()>>4,true);
        belt.getChunkAt(small);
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
        player.setPos(Vec3.atBottomCenterOf(small.south(65)).add(0, 10, 0));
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
        var wall=relayCenter.offset(10,14,-10);
        belt.getChunkAt(wall);
        check(projectedRelay ? Asteroids.material(belt,wall)!=0&&belt.getBlockState(wall).isAir()
                : Asteroids.material(belt,wall)==0&&!belt.getBlockState(wall).isAir()&&bodies(relayCenter).isEmpty(),
                "relay wall belongs to exactly one representation, legacy projection="+projectedRelay);
        check(belt.getBlockState(panel).is(ExpeditionPlatform.block(RuinLayout.PANEL))
                        && Asteroids.material(belt, relayCenter.south(3)) == 0,
                "relay instrument is a block and its hallway remains clear of asteroid voxels");
        realPallet(relay, -1);
        realPallet(relay, 1);
    }

    private BlockPos findSurface() {return findSurface(null);}

    private BlockPos findSurface(BlockPos excludeColumn) {
        for (int x = 4; x <= 12; x++) {
            for (int z = -9; z <= -4; z++) {
                for (int y = 50; y > 2; y--) {
                    var pos = small.offset(x, y, z);
                    if (excludeColumn!=null && pos.getX()==excludeColumn.getX() && pos.getZ()==excludeColumn.getZ()) break;
                    belt.getChunkAt(pos);
                    if (Asteroids.material(belt, pos) == 0) continue;
                    if (Asteroids.material(belt, pos.below()) != 0 && belt.getBlockState(pos).isAir()) {
                        return pos;
                    }
                    break;
                }
            }
        }
        throw new AssertionError("could not find a mineable exposed wall on small asteroid");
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

    private void competingCuts(BlockPos pos) {
        var base=pos.above(5);
        require(belt.getBlockState(base).isAir()&&Asteroids.material(belt,base)==0,"drill fixture space");
        belt.setBlockAndUpdate(base,net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState());
        var barrel=(BarrelBlockEntity)belt.getBlockEntity(base);
        barrel.setItem(0,new ItemStack(Items.DIAMOND_PICKAXE));
        var drops=new AABB(pos).inflate(2);
        var initial=belt.getEntitiesOfClass(ItemEntity.class,drops).size();
        protectedMiner=second;
        protectedVoxel=pos;
        try {
            var allowed=new java.util.concurrent.atomic.AtomicBoolean(true);
            race=()->allowed.set(false);
            check(!Asteroids.drill(belt,second,pos,barrel,allowed::get)&&race==null
                    &&Asteroids.material(belt,pos)!=0&&barrel.getItem(0).getDamageValue()==0
                    &&barrel.getItem(1).isEmpty(),"drill authorization revoked in protection callback");
            aimAt(first,pos,1.25);
            int wear=first.getMainHandItem().getDamageValue();
            race=()->require(Asteroids.mine(first,pos),"hand pick wins in-flight drill claim");
            check(!Asteroids.drill(belt,second,pos,barrel,()->true)&&race==null
                    &&Asteroids.material(belt,pos)==0&&first.getMainHandItem().getDamageValue()==wear+1
                    &&barrel.getItem(0).getDamageValue()==0&&barrel.getItem(1).isEmpty()
                    &&belt.getEntitiesOfClass(ItemEntity.class,drops).size()==initial+1,"hand and drill share one claim");
            checkpoint.putLong("RaceCut",pos.asLong());
        } finally {
            protectedMiner=null;
            protectedVoxel=null;
            race=null;
            barrel.clearContent();
            belt.removeBlock(base,false);
        }
    }

    private void placement(BlockPos surface){
        var up=net.minecraft.core.Direction.UP;
        var down=net.minecraft.core.Direction.DOWN;
        var stone=net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        var base=surface.above(2);
        var piston=net.minecraft.world.level.block.Blocks.PISTON.defaultBlockState()
                .setValue(net.minecraft.world.level.block.piston.PistonBaseBlock.FACING,down);
        try{
            belt.setBlockAndUpdate(base,piston);
            belt.setBlockAndUpdate(base.below(),stone);
            belt.setBlockAndUpdate(base.above(),net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK.defaultBlockState());
            check(!piston.triggerEvent(belt,base,0,down.get3DDataValue())&&belt.getBlockState(surface).isAir()
                    &&belt.getBlockState(base.below()).equals(stone),"piston cannot push into projected rock");
        }finally{
            belt.removeBlock(base.above(),false);belt.removeBlock(base,false);belt.removeBlock(base.below(),false);
        }
        var ceiling=new BlockPos(surface.getX(),small.getY()-50,surface.getZ());
        while(ceiling.getY()<surface.getY()&&Asteroids.material(belt,ceiling)==0)ceiling=ceiling.above();
        base=ceiling.below(2);
        first.setGameMode(GameType.SURVIVAL);
        first.setPos(Vec3.atCenterOf(base.east(2)));
        first.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.IRON_DOOR));
        try{
            belt.setBlockAndUpdate(base,stone);
            var hit=new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(base).add(0,.5,0),up,base,false);
            first.getMainHandItem().useOn(new net.minecraft.world.item.context.UseOnContext(first,InteractionHand.MAIN_HAND,hit));
            check(belt.getBlockState(ceiling.below()).isAir()&&belt.getBlockState(ceiling).isAir()
                    &&first.getMainHandItem().is(Items.IRON_DOOR),"upper door rejected without partial placement or debit");
        }finally{belt.removeBlock(base,false);}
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
        cn.minerealms.ImmersiveAstra.belt.vessel.VesselWorkAudit.checkRock(belt,pos);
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
        var fast=Entity.collideBoundingBox(first,new Vec3(0,-64,0),standingOn,belt,List.of());
        check(Math.abs(fast.y-clipped.y)<.01,"high-speed sweep stops at the same virtual surface");
        check(belt.getBlockState(pos).isAir() && Asteroids.intersects(belt, voxel(pos))
                        && Math.abs(clipped.y + 1.1) < .01,
                "vanilla movement stops on an asteroid voxel at " + pos + " movement=" + clipped);

        // Ensure vanilla and projected surfaces participate in the same axis sweep.
        boolean corner=false;
        for(var side:net.minecraft.core.Direction.Plane.HORIZONTAL){
            var wall=pos.relative(side).above();
            if(Asteroids.material(belt,wall)!=0||!belt.getBlockState(wall).isAir())continue;
            belt.setBlockAndUpdate(wall,net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            try{
                var result=Entity.collideBoundingBox(first,new Vec3(side.getStepX(),-3,side.getStepZ()),standingOn,belt,List.of());
                check(!standingOn.move(result).intersects(new AABB(wall)),"landing beside real wall cannot clip through it");
                corner=true;
            }finally{belt.removeBlock(wall,false);}
            break;
        }
        require(corner,"missing mixed corner sample");
        var arrow=net.minecraft.world.entity.EntityType.ARROW.create(belt);
        var start=Vec3.atCenterOf(pos.above(2));
        var hit=belt.clip(new net.minecraft.world.level.ClipContext(start,start.add(0,-4,0),
                net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,arrow));
        check(hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK&&hit.getBlockPos().equals(pos),"projectile blocked by virtual surface");
        placement(pos);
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
        int beforeDamage = tool.getDamageValue();
        protectedMiner = first;
        protectedVoxel = pos;
        callbacks = 0;
        try {
            check(!Asteroids.mine(first, pos) && callbacks == 1, "revocation by block protection prevents a claim");
            check(!Asteroids.mine(first, pos) && callbacks == 2 && first.getMainHandItem().isEmpty(),
                    "switching tools in the break callback invalidates the pending claim");
            check(tool.getDamageValue() == beforeDamage && Asteroids.material(belt, pos) != 0
                            && belt.getEntitiesOfClass(ItemEntity.class, dropArea).isEmpty(),
                    "revocation and tool switch leave rock, drops and durability untouched");
        } finally {
            protectedMiner = null;
            protectedVoxel = null;
            first.setItemInHand(InteractionHand.MAIN_HAND, tool);
        }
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
        if (!projectedRelay) {
            // Keep the first hole's support voxel intact for the restart check.
            competingCuts(findSurface(pos));
            check(Asteroids.material(belt,pos.below())==checkpoint.getInt("AdjacentMaterial"),
                    "competing drill preserves support voxel");
            aimAt(second,pos.east(8),5);
            cn.minerealms.ImmersiveAstra.belt.vessel.VesselWorkAudit.drill(belt,small,checkpoint);
        }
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
        if ((hulls.isEmpty() || projectedRelay&&bodies(raidCenter).isEmpty()) && tick - openedRaid < 160) return false;
        check(bodies(raidCenter).size() == (projectedRelay?1:0) && hulls.size() == 1 && actorIds().containsAll(raiders),
                "raid bodies=" + bodies(raidCenter).size() + " skiffs=" + hulls.size() + " crew=" + actorIds() + " initial=" + raiders);
        realPallet(raid, -1);
        if (resume) {
            // After another restart the skiff can finish its approach. Only its unique pilot
            // is then allowed in addition to the original two boarders and porter.
            var charset=java.nio.charset.StandardCharsets.UTF_8;
            var site=UUID.nameUUIDFromBytes(("immersiveastra:belt:"+raid.key()+"/"+raid.x()+"/"+raid.z()).getBytes(charset));
            var pilot=UUID.nameUUIDFromBytes((site+"/2").getBytes(charset));
            var expected=new java.util.HashSet<>(raiders);
            if(actorIds().contains(pilot)){
                check(belt.getEntity(pilot) instanceof BeltActor actor&&kind(actor,"skiff_pilot"),
                        "late crew member is the deterministic skiff pilot "+pilot);
                expected.add(pilot);
            }
            check(checkpoint.getUUID("Skiff").equals(hulls.get(0).getUUID()) && raiders.size()==3
                    && actorIds().equals(expected), "same skiff and same initial crew after restart");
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
        var bodies = bodies(small);
        if (bodies.isEmpty() && tick < 160) return false;
        require(bodies.size() == 1, "expected one small asteroid, found " + bodies.size());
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
                "two players sharing the field see the same single small asteroid " + asteroid.getUUID());
        generatedRelay();
        if ("asteroidsUpgrade".equals(System.getProperty("astra.audit.mode"))) {
            check(resume && projectedRelay && checkpoint.contains("Mined") && !checkpoint.contains("ModuleChip"),
                    "pre-hybrid save uses original relay and predates module checkpoints");
            var outside = cn.minerealms.ImmersiveAstra.expedition.BeltRegions.nearby(belt, 8192, 8192, 4608);
            check(outside.stream().anyMatch(r -> r.r() >= BeltField.LARGE &&
                            !cn.minerealms.ImmersiveAstra.expedition.BeltRegions.virtual(belt,r))
                    && outside.stream().anyMatch(r -> r.r() < BeltField.LARGE && r.site() == BeltField.NONE
                            && cn.minerealms.ImmersiveAstra.expedition.BeltRegions.virtual(belt,r)),
                    "outside the legacy snapshot new bodies use mixed representation");
        } else {
            cn.minerealms.ImmersiveAstra.belt.vessel.VesselWorkAudit.run(belt,checkpoint,resume);
        }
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
            if (checkpoint.contains("DrillCut")) {
                var cut=BlockPos.of(checkpoint.getLong("DrillCut"));
                belt.getChunkAt(cut);
                check(Asteroids.material(belt,cut)==0,"same ship drill hole after restart");
            }
            if(checkpoint.contains("RaceCut")){
                var cut=BlockPos.of(checkpoint.getLong("RaceCut"));
                check(Asteroids.material(belt,cut)==0,"competing claim survives restart");
            }
            System.out.println("ASTEROID_AUDIT RESTORED " + asteroid.getUUID());
            openRaid(tick);
            return false;
        }
        mine(asteroid);
        cn.minerealms.ImmersiveAstra.belt.asteroid.AsteroidMeshAudit.benchmark(belt,small);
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
        if (event.phase != TickEvent.Phase.END || !mode.equals("asteroids") && !mode.equals("asteroidsResume") && !mode.equals("asteroidsUpgrade")) return;
        var server = event.getServer();
        int tick = server.getTickCount();
        if (tick < 24 || server.isStopped()) return;
        try {
            if (run == null) run = new AsteroidAudit(server, !mode.equals("asteroids"));
            if (!run.advance(tick)) return;
            System.out.println("ASTEROID_AUDIT COMPLETE " + mode);
        } catch (Throwable error) {
            System.out.println("ASTEROID_AUDIT FAIL " + mode + " " + error);
            error.printStackTrace();
        }
        server.halt(false);
    }
}
