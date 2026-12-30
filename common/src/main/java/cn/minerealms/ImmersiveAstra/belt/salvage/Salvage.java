package cn.minerealms.ImmersiveAstra.belt.salvage;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import java.util.*;
import net.minecraft.server.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.commands.*;
import net.minecraft.world.InteractionHand;
import com.mojang.brigadier.CommandDispatcher;
import cn.minerealms.ImmersiveAstra.belt.asteroid.Asteroids;
import cn.minerealms.ImmersiveAstra.belt.asteroid.DebrisWork;
import cn.minerealms.ImmersiveAstra.belt.ruins.RuinLayout;
import cn.minerealms.ImmersiveAstra.cargo.CargoMenu;
import cn.minerealms.ImmersiveAstra.expedition.BeltRegions;
import cn.minerealms.ImmersiveAstra.expedition.ExpeditionPlatform;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import static cn.minerealms.ImmersiveAstra.belt.salvage.SalvageBook.*;
import static cn.minerealms.ImmersiveAstra.belt.salvage.SalvageMotion.*;

/** Shared loader-neutral entry points. All edits and permission decisions run on the world thread. */
public final class Salvage {
    private Salvage(){}
    private static final int NATURAL_LIMIT = 128;
    private static final int NATURAL_PER_OWNER = 8;
    private static final String RUIN_MODIFIED = "immersiveastra:ruin_modified";
    static final String[] MATERIALS={"salvage_deck","salvage_rib","salvage_bulkhead","relay_strip","meteoric_iron","silicate_crust","carbon_crust"};
    static BlockState panel(int index){return ExpeditionPlatform.block(MATERIALS[index]).defaultBlockState();}
    static boolean allowed(BlockState state){
        if(state.is(Blocks.BARREL)||state.is(SalvagePlatform.CLAMP.get()))return true;
        for(String key:MATERIALS)if(state.is(ExpeditionPlatform.block(key)))return true;
        return false;
    }
    static boolean frameMaterial(BlockState state) {
        return state.equals(panel(0)) || state.equals(panel(1)) || state.equals(panel(2)) || state.equals(panel(3));
    }
    static boolean naturalMaterial(BlockState state) {
        return state.equals(panel(5)) || state.equals(panel(6));
    }

    // RockStore invokes this once when the asteroid-edit store opens. Historical and
    // blocked rows still own their source cuts, so a parked fragment never regrows.
    public static void replayNatural(ServerLevel level, java.util.function.Predicate<DebrisWork.Detachment> replay) {
        var seen = new HashSet<BlockPos>();
        for (var row : of(level).rows.values()) {
            if (row.naturalBody == null || !row.sourceWorld.equals(dim(level))) continue;
            row.naturalReady = seen.size() < NATURAL_LIMIT && seen.add(row.source) && replay.test(row.detachment());
            if (!row.naturalReady)
                com.mojang.logging.LogUtils.getLogger().warn("Natural salvage {} has an unresolved source at {}",
                        row.id, row.source);
        }
    }

    public static BlockState pallet(int x,int y,int z){
        if(y<0||y>3||Math.abs(x)>2||Math.abs(z)>2)return null;
        if(x==0&&z==0){
            if(y==0)return SalvagePlatform.CLAMP.get().defaultBlockState();
            if(y==1)return Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING,Direction.SOUTH);
        }
        boolean corner=Math.abs(x)==2&&Math.abs(z)==2;
        if(y==0)return panel(corner?1:0);
        if(corner)return panel(1);
        if(y==3&&(Math.abs(x)==2||Math.abs(z)==2))return panel(x==0?3:2);
        if(y==1&&Math.abs(x)==2&&z==0)return panel(2);
        return null;
    }
    /** Open cargo bay with an accessible clamp, a single sealed manifest and a ribbed roof. */
    public static BlockState workshop(int x,int y,int z) {
        int a=Math.abs(x), b=Math.abs(z);
        if (a>3 || b>3 || y<0 || y>4) return null;
        if (a==0 && b==0 && y<2) return pallet(x,y,z);
        if (y==0) return panel(a==3 || b==3?1:0);
        if (y==4) return panel(a==3 || b==3?1:a==2?3:2);
        if (a==3 && (b==3 || b==0)) return panel(1);
        if (a==3) return y==2?null:panel(y==3?3:2);
        if (b==3 && a>=2) return panel(2);
        return null;
    }

    private static Hull workshopTemplate(){
        var cells=new ArrayList<Hull.Cell>();
        for(int y=0;y<=4;y++)for(int z=-3;z<=3;z++)for(int x=-3;x<=3;x++){
            var state=workshop(x,y,z);
            if(state!=null)cells.add(new Hull.Cell(new BlockPos(x,y,z),state));
        }
        return new Hull(cells);
    }

    private static Hull template(boolean pirate){
        var cells=new ArrayList<Hull.Cell>();
        for(int y=0;y<=3;y++)for(int z=-2;z<=2;z++)for(int x=-2;x<=2;x++){
            var state=pallet(x,y,z);
            if(state!=null)cells.add(new Hull.Cell(new BlockPos(x,y,z),state));
        }
        if(pirate){
            for(int side:new int[]{-1,1})for(int z=-3;z<=3;z++){
                cells.add(new Hull.Cell(new BlockPos(side*3,0,z),panel(z==3?3:2)));
                if(z>=1)cells.add(new Hull.Cell(new BlockPos(side*3,1,z),panel(z==3?3:1)));
            }
            for(int x=-1;x<=1;x++)cells.add(new Hull.Cell(new BlockPos(x,0,-3),panel(x==0?3:0)));
        }
        return new Hull(cells);
    }
    public static boolean isTowOf(Entity e,UUID id){
        return e instanceof MovingHull m&&m.row!=null&&m.row.towing&&id.equals(m.row.owner);
    }
    public static boolean claimed(ServerLevel world,BlockPos pos){return of(world).claim(world,pos)!=null;}
    public static boolean towing(ServerPlayer p){return of(p.serverLevel()).tow(p.getUUID())!=null;}
    public static double towDistance(ServerPlayer p){
        var r=of(p.serverLevel()).tow(p.getUUID());
        return r!=null&&r.towing&&r.active()?p.position().distanceTo(r.pos):0;
    }
    public static boolean heavy(ServerPlayer p){
        var r=of(p.serverLevel()).tow(p.getUUID());
        return r!=null&&r.hull.cells.size()>64;
    }
    static void tell(ServerPlayer p,String key,Object... args){
        p.displayClientMessage(Component.translatable("immersiveastra.salvage."+key,args),true);
    }
    static boolean canWork(ServerPlayer p,BlockPos pos){
        var l=p.serverLevel();
        return p.isAlive()&&!p.isSpectator()&&p.mayBuild()&&l.hasChunkAt(pos)&&l.getWorldBorder().isWithinBounds(pos)
                &&l.mayInteract(p,pos)&&SalvagePlatform.access(p,pos);
    }
    private static boolean visible(ServerPlayer p,BlockPos pos){
        Vec3 eye=p.getEyePosition(),end=Vec3.atCenterOf(pos);
        if(eye.distanceToSqr(end)>36||Asteroids.raycast(p.level(),eye,end)!=null)return false;
        var hit=p.level().clip(new ClipContext(eye,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
        return hit.getType()==HitResult.Type.MISS||hit.getBlockPos().equals(pos);
    }
    public static boolean skiffAdmitted(ServerLevel l,UUID encounter){
        return of(l).rows.containsKey(encounter);
    }
    public static boolean skiff(ServerLevel l,BlockPos start,Vec3 target,UUID encounter){
        if(!l.dimension().equals(Expeditions.BELT)||target.distanceToSqr(Vec3.atBottomCenterOf(start))>96*96)return false;
        var book=of(l);
        if(book.rows.containsKey(encounter))return false;
        var row=new Row(encounter,l,Vec3.atBottomCenterOf(start),null,template(true));
        row.target=target;
        if(!fits(l,row.hull,row.pos,null)||!book.commit(row))return false;
        // The committed UUID reserves this encounter even if its view has to be recreated later.
        spawn(l,row);
        return true;
    }
    public static boolean recordDelivered(ServerLevel l,UUID encounter){
        var row=of(l).rows.get(encounter);
        return row!=null&&row.delivered;
    }
    public static boolean deliverRecord(ServerLevel l,UUID encounter){
        var book=of(l);var r=book.rows.get(encounter);
        if(!book.writable()||r==null||r.hull.natural||!r.active()||r.owner!=null||r.editor!=null||!r.dimension.equals(dim(l)))return false;
        if(r.delivered)return true;
        if(!r.cargo.isEmpty())return false;
        var barrel=new BarrelBlockEntity(r.anchor().offset(r.hull.crate),Blocks.BARREL.defaultBlockState());
        barrel.setItem(0,new net.minecraft.world.item.ItemStack(ExpeditionPlatform.item("survey_record")));
        r.cargo=SalvagePlatform.save(barrel,l);
        r.delivered=true;
        return book.commit(r);
    }
    public static Vec3 skiffPosition(ServerLevel l,UUID id){
        var r=of(l).rows.get(id);
        return r!=null&&r.active()&&r.dimension.equals(dim(l))&&r.owner==null
                &&r.view!=null&&!r.view.isRemoved()?r.pos:null;
    }
    // After an unclean stop the world save can predate the durable manifest.
    // Only verify a source when its copy is about to be used. Never pin any chunk.
    private static boolean sourceClear(ServerLevel l,Row r){
        if(r.hull.natural)return r.readyNatural();
        if(!r.verifySource)return true;
        for(var origin:l.getServer().getAllLevels())if(dim(origin).equals(r.sourceWorld)){
            if(!origin.isInWorldBounds(r.source))return false;
            if(origin.getBlockState(r.source).is(SalvagePlatform.CLAMP.get())
                    ||origin.getBlockEntity(r.source.offset(r.hull.crate)) instanceof BarrelBlockEntity)
                return quarantine(of(l),r);
            r.verifySource=false;return true;
        }
        return false;
    }
    static boolean spawn(ServerLevel l,Row r){
        var bounds=RockPose.of(r).bounds.move(r.pos);
        if(!r.active()||!dim(l).equals(r.dimension)||r.view!=null||!loaded(l,bounds)||!sourceClear(l,r))return false;
        if (r.hull.natural ? !fits(l,r,r.pos,null)
                : ExternalHulls.blocked(l,bounds)||asteroidOverlap(l,r.hull,r.pos))return false;
        var view=new MovingHull(SalvagePlatform.TYPE.get(),l);
        view.setUUID(r.id);
        view.attach(r);
        if(!l.addFreshEntity(view))return false;
        r.view=view;
        return true;
    }
    public static boolean packTow(ServerPlayer p){
        var l=p.serverLevel();var book=of(l);
        Row r=book.tow(p.getUUID());
        if(r==null||r.state==State.STOWED)return true;
        if(r.hull.natural)return false;
        if(!r.active()||!r.dimension.equals(dim(l))||r.view==null||r.pos.distanceToSqr(p.position())>32*32
                ||!canWork(p,r.anchor())||occupied(l,r))return false;
        r.release=p.blockPosition();r.releaseWorld=dim(l);
        r.towing=false;r.target=null;r.state=State.STOWED;
        if(!book.commit(r))return false;
        r.hide();return true;
    }
    private static boolean occupied(ServerLevel l,Row r){
        return !l.getEntities(r.view,RockPose.of(r).bounds.move(r.pos).inflate(.01,.25,.01),SalvageMotion::solid).isEmpty();
    }
    public static void unloadTow(ServerPlayer p){
        var l=p.serverLevel();var book=of(l);var r=book.tow(p.getUUID());
        if(r==null||r.state!=State.STOWED)return;
        if(!SalvagePlatform.destination(p)||!canWork(p,p.blockPosition()))return;
        r.releaseWorld=dim(l);r.release=p.blockPosition();
        if(book.commit(r))retryUnload(p);
    }
    private static boolean retryUnload(ServerPlayer p){
        var l=p.serverLevel();var book=of(l);var r=book.tow(p.getUUID());
        if(r==null||r.state!=State.STOWED||r.release==null||!dim(l).equals(r.releaseWorld)
                ||r.release.distSqr(p.blockPosition())>48*48||!canWork(p,r.release)||!sourceClear(l,r))return false;
        for(int dy:new int[]{0,5,-6,10})for(int[] d:new int[][]{{8,0},{-8,0},{0,8},{0,-8},{10,10},{-10,-10},{10,-10},{-10,10}}){
            var pos=p.blockPosition().offset(d[0],dy,d[1]);
            Vec3 feet=Vec3.atBottomCenterOf(pos);
            if(!fits(l,r.hull,feet,null)||!validTarget(p,r.hull,pos,false))continue;
            r.pos=feet;r.state=State.DRIFT;r.dimension=dim(l);r.target=null;r.towing=false;
            if(!book.commit(r)||!spawn(l,r))return false;
            tell(p,"delivered",pos.toShortString());return true;
        }
        tell(p,"stowed");return true;
    }
    private static boolean validTarget(ServerPlayer p,Hull hull,BlockPos anchor,boolean report){
        var level=p.serverLevel();
        // The hollow centre must remain empty as well. Don't trap a neighbour's bus or chest.
        var volume=hull.bounds.move(Vec3.atBottomCenterOf(anchor)).deflate(1e-6);
        if(!loaded(level,volume)||ExternalHulls.blocked(level,volume)||Asteroids.intersects(level,volume))return false;
        for(var pos:BlockPos.betweenClosed(BlockPos.containing(volume.minX,volume.minY,volume.minZ),
                BlockPos.containing(volume.maxX,volume.maxY,volume.maxZ))){
            if(!level.getBlockState(pos).isAir()||of(level).claim(level,pos)!=null){
                if(report)tell(p,"conflict",pos.toShortString());
                return false;
            }
        }
        for(var cell:hull.cells){
            var pos=anchor.offset(cell.pos());
            if(!canWork(p,pos)||!level.isInWorldBounds(pos)
                    ||level.getBlockEntity(pos)!=null||!level.getEntities((Entity)null,new AABB(pos),e->!(e instanceof MovingBase)&&solid(e)).isEmpty()){
                if(report){
                    tell(p,"conflict",pos.toShortString());
                    level.sendParticles(p,ParticleTypes.ANGRY_VILLAGER,true,pos.getX()+.5,pos.getY()+.6,pos.getZ()+.5,4,.1,.1,.1,0);
                }
                return false;
            }
        }
        return true;
    }
    private static Row anchored(SalvageBook b,ServerLevel l,BlockPos pos){
        var row=b.claim(l,pos);
        return row!=null&&row.anchor().equals(pos)?row:null;
    }
    static boolean mayBreak(ServerPlayer p,BlockPos pos){
        return mayBreak(p.serverLevel(),p,pos);
    }
    static boolean mayBreak(ServerLevel l,ServerPlayer p,BlockPos pos){
        var book=BOOKS.get(l.getServer());
        if(book==null)return true;
        var row=book.claim(l,pos);
        if(row==null)return true;
        if(row.hull.natural)return true;
        if(row.state!=State.LANDED)return false;
        if(row.owner==null||row.owner.equals(p.getUUID())||p.hasPermissions(2))return true;
        return l.hasChunkAt(row.anchor())&&!l.getBlockState(row.anchor()).is(SalvagePlatform.CLAMP.get());
    }
    static boolean obstructs(ServerLevel l,BlockPos pos){
        var b=BOOKS.get(l.getServer());
        if(b==null||b.rows.isEmpty())return false;
        var area=new AABB(pos).deflate(.00001);
        for(var entity:l.getEntitiesOfClass(MovingHull.class,area.inflate(7, 11, 7)))
            if(entity.row!=null&&entity.row.active()&&entity.pose.intersects(entity.position(),area))return true;
        return false;
    }
    static boolean mechanicalConflict(ServerLevel l,BlockPos pos){
        var b=BOOKS.get(l.getServer());
        if(b==null||b.rows.isEmpty())return false;
        var r=b.claim(l,pos);
        return r!=null&&!r.hull.natural&&(r.state!=State.LANDED||!l.hasChunkAt(r.anchor())
                ||l.getBlockState(r.anchor()).is(SalvagePlatform.CLAMP.get()))||obstructs(l,pos);
    }
    private static BlockPos naturalHit(ServerPlayer player) {
        var level = player.serverLevel();
        var eye = player.getEyePosition();
        var end = eye.add(player.getLookAngle().scale(6));
        var area = new AABB(eye, end).inflate(.01);
        if (!level.dimension().equals(Expeditions.BELT) || !loaded(level, area)
                || ExternalHulls.blocked(level, area)) return null;
        var wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player));
        var rock = Asteroids.raycast(level, eye, wall.getLocation());
        return rock != null && select(player, 6) == null ? rock : null;
    }

    static boolean fracture(ServerPlayer player) {
        var level = player.serverLevel();
        if (!level.getServer().isSameThread() || player.isPassenger()
                || cn.minerealms.ImmersiveAstra.expedition.BeltFlights.inTransit(player)) return false;
        var hit = naturalHit(player);
        if (hit == null || !canWork(player, hit) || towing(player)) return false;
        var book = of(level);
        UUID id = UUID.randomUUID();
        boolean cut = DebrisWork.detach(player, hit, () -> player.serverLevel() == level
                && canWork(player, hit) && hit.equals(naturalHit(player)) && !towing(player), fragment -> {
            int total = 0, owned = 0;
            for (var row : book.rows.values()) {
                if (row.naturalBody == null) continue;
                if (row.source.equals(fragment.anchor())) return false;
                total++;
                if (player.getUUID().equals(row.owner)) owned++;
            }
            if (total >= NATURAL_LIMIT || owned >= NATURAL_PER_OWNER) return false;
            var hull = Hull.natural(fragment.offsets().stream()
                    .map(pos -> new Hull.Cell(pos, fragment.state())).toList());
            var row = new Row(id, level, Vec3.atBottomCenterOf(fragment.anchor()),
                    player.getUUID(), hull);
            row.naturalBody = fragment.body();
            row.source = fragment.anchor();
            row.sourceWorld = dim(level);
            row.state = State.CUT;
            return book.commit(row);
        });
        if (!cut) return false;
        var row = book.rows.get(id);
        row.naturalReady = true;
        row.state = State.DRIFT;
        row.towing = true;
        if (!book.commit(row)) return false;
        spawn(level, row);
        return true;
    }

    static BlockPos ruinPalletAt(ServerLevel level, BlockPos pos) {
        if (!level.dimension().equals(Expeditions.BELT)) return null;
        for (var rock : BeltRegions.chunk(level, pos.getX(), pos.getZ())) {
            if (!RuinLayout.dock(rock.site())) continue;
            int lastSide = RuinLayout.doubleDock(rock) ? 1 : -1;
            for (int side = -1; side <= lastSide; side += 2) {
                var anchor = new BlockPos(rock.x() + RuinLayout.palletX(rock, side),
                        rock.y() + RuinLayout.PALLET_Y, rock.z() + RuinLayout.palletZ(rock));
                var local = pos.subtract(anchor);
                int radius = RuinLayout.workshop(rock,side) ? 3 : 2;
                if (Math.abs(local.getX()) <= radius && Math.abs(local.getZ()) <= radius
                        && local.getY() >= 0 && local.getY() <= radius+1)
                    return anchor;
            }
        }
        return null;
    }

    static void markRuinPlacement(ServerLevel level, BlockPos pos) {
        var anchor = ruinPalletAt(level,pos);
        if (anchor == null || claimed(level,pos) || !level.hasChunkAt(anchor)
                || !(level.getBlockEntity(anchor.above()) instanceof BarrelBlockEntity barrel)) return;
        barrel.getPersistentData().putBoolean(RUIN_MODIFIED,true);
        barrel.setChanged();
    }

    static boolean cut(ServerPlayer p,BlockPos anchor){
        var l=p.serverLevel();var book=of(l);
        if(!SalvagePlatform.destination(p)||!book.writable()||towing(p)||!canWork(p,anchor)
                ||!visible(p,anchor)&&!visible(p,anchor.above()))return false;
        for(var pending:book.rows.values())if(pending.verifySource&&anchor.equals(pending.source)
                &&dim(l).equals(pending.sourceWorld)&&!sourceClear(l,pending))return false;
        var prior=anchored(book,l,anchor);
        if(prior!=null&&(prior.state!=State.LANDED||!p.getUUID().equals(prior.owner)))return false;
        if(prior==null&&!l.dimension().equals(Expeditions.BELT))return false;
        boolean generatedRuin = prior == null && anchor.equals(ruinPalletAt(l,anchor));
        if (generatedRuin && book.rows.values().stream().anyMatch(row -> anchor.equals(row.ruinOrigin)
                || anchor.equals(row.source) && dim(l).equals(row.sourceWorld))) return false;
        // Inspect the existing floor, not the current generator. Legacy saves may
        // have a small pallet at a location where a fresh seed builds a workshop.
        boolean workshop=generatedRuin && l.getBlockState(anchor.east(2).south(2)).equals(panel(0));
        var expected=prior!=null?prior.hull:workshop?workshopTemplate():template(false);
        var actual=new ArrayList<Hull.Cell>();
        for(var cell:expected.cells){
            var pos=anchor.offset(cell.pos());
            if(!canWork(p,pos))return false;
            var s=l.getBlockState(pos);
            if (generatedRuin && !s.equals(cell.state())) return false;
            if(s.isAir()&&!cell.pos().equals(expected.crate)&&!cell.pos().equals(expected.pivot))continue;
            if(!s.is(cell.state().getBlock())||!allowed(s)||!SalvagePlatform.breakAllowed(p,pos,s))return false;
            if(!s.is(Blocks.BARREL)&&l.getBlockEntity(pos)!=null)return false;
            actual.add(new Hull.Cell(cell.pos(),s));
        }
        var crate=anchor.offset(expected.crate);
        if(!(l.getBlockEntity(crate) instanceof BarrelBlockEntity barrel)||l.getBlockState(crate).getValue(BarrelBlock.OPEN)
                ||!barrel.canOpen(p)||SalvagePlatform.save(barrel,l).contains("LootTable")
                ||generatedRuin&&barrel.getPersistentData().getBoolean(RUIN_MODIFIED))return false;
        for(var cell:actual)if(!l.getBlockState(anchor.offset(cell.pos())).equals(cell.state()))return false;
        var r=new Row(prior==null?UUID.randomUUID():prior.id,l,Vec3.atBottomCenterOf(anchor),p.getUUID(),new Hull(actual));
        r.delivered=prior!=null&&prior.delivered;
        r.source=anchor.immutable();r.sourceWorld=dim(l);
        if(prior!=null) {
            r.revision=prior.revision;
            r.ruinOrigin=prior.ruinOrigin;
        } else if (generatedRuin) r.ruinOrigin=anchor.immutable();
        r.cargo=SalvagePlatform.save(barrel,l);
        // Unclaimed modules do not accept freight planted by other players.
        if(prior==null&&!barrel.isEmpty()){tell(p,"not_empty");return false;}
        if(occupied(l,r))return false;
        // A hollow module must never be lifted off a connected bus or machine.
        var occupiedCells=new HashSet<BlockPos>();
        for(var c:actual)occupiedCells.add(c.pos());
        var span=r.hull.bounds.move(r.pos).deflate(1e-6);
        if (generatedRuin) span = span.inflate(1, 0, 1).expandTowards(0, 1, 0);
        if(!loaded(l,span)||ExternalHulls.blocked(l,span)||Asteroids.intersects(l,span))return false;
        for(var pos:BlockPos.betweenClosed(BlockPos.containing(span.minX,span.minY,span.minZ),
                BlockPos.containing(span.maxX,span.maxY,span.maxZ)))
            if(!occupiedCells.contains(pos.subtract(anchor))&&!l.getBlockState(pos).isAir())return false;
        r.state=State.CUT;
        if(!book.commit(r))return false;
        // Detach the inventory before the barrel's removal callback can scatter its contents.
        for(var cell:r.hull.cells){
            var pos=anchor.offset(cell.pos());
            if(!l.getBlockState(pos).equals(cell.state()))return quarantine(book,r);
            if(cell.state().is(Blocks.BARREL))l.removeBlockEntity(pos);
            if(!l.setBlock(pos,Blocks.AIR.defaultBlockState(),FLAGS))return quarantine(book,r);
        }
        r.state=State.DRIFT;
        r.towing=true;
        if(!book.commit(r))return false;
        update(l,r);
        spawn(l,r);
        return true;
    }
    private static final int FLAGS=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE|Block.UPDATE_SUPPRESS_DROPS;
    private static boolean quarantine(SalvageBook book,Row r){
        r.state=State.CONFLICT;r.towing=false;r.hide();book.commit(r);
        com.mojang.logging.LogUtils.getLogger().error("Salvage {} frozen at {} / {}. World did not match journal.",r.id,r.dimension,r.anchor());
        return false;
    }
    private static void update(ServerLevel level,Row r){
        for(var c:r.hull.cells){
            var pos=r.anchor().offset(c.pos());
            var state=level.getBlockState(pos);
            level.updateNeighborsAt(pos,c.state().getBlock());
            state.updateNeighbourShapes(level,pos,Block.UPDATE_CLIENTS);
        }
    }
    private static void fill(ServerLevel l,Row r){
        if(!r.cargo.isEmpty()&&l.getBlockEntity(r.anchor().offset(r.hull.crate)) instanceof BarrelBlockEntity barrel){
            SalvagePlatform.load(barrel,r.cargo.copy(),l);
            barrel.setChanged();
        }
    }
    static boolean land(ServerPlayer p,Row r,boolean preview){
        var l=p.serverLevel();var b=of(l);var start=r.pos;
        var at=BlockPos.containing(start.x,Math.floor(start.y+.5),start.z);
        if(!b.writable()||!r.active()||!r.aligned()||r.view==null||!sameOwner(p,r)||r.editor!=null||occupied(l,r)
                ||!validTarget(p,r.hull,at,true)||!fits(l,r.hull,Vec3.atBottomCenterOf(at),r.view))return false;
        if(preview){
            for(var c:r.hull.cells){
                var pos=at.offset(c.pos());
                l.sendParticles(p,ParticleTypes.END_ROD,true,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,1,0,0,0,0);
            }
            tell(p,"preview",r.hull.cells.size(),at.toShortString());return true;
        }
        if (r.hull.natural) {
            // The journal remains the sole owner. Parking changes pose without
            // introducing a second copy in a Minecraft chunk save.
            var shift = Vec3.atBottomCenterOf(at).subtract(r.pos);
            if (shift.lengthSqr() > 0 && !move(l, r, shift)) return false;
            r.towing = false;
            r.spinning = false;
            r.target = null;
            if (!b.commit(r)) return false;
            tell(p, "landed", at.toShortString());
            return true;
        }
        r.pos=Vec3.atBottomCenterOf(at);r.state=State.PLACE;r.towing=false;r.target=null;
        if(!b.commit(r))return false;
        r.hide();
        var staged=new ArrayList<Hull.Cell>();
        boolean permitted=true;
        for(var c:r.hull.cells){
            var pos=at.offset(c.pos());
            if(!l.getBlockState(pos).isAir()||!canWork(p,pos)){permitted=false;break;}
            var snap=SalvagePlatform.snapshot(l,pos,FLAGS);
            if(!l.setBlock(pos,c.state(),FLAGS)){permitted=false;break;}
            staged.add(c);
            if(!SalvagePlatform.placeAllowed(p,snap)||!l.getBlockState(pos).equals(c.state())){permitted=false;break;}
        }
        if(!permitted){
            for(int i=staged.size()-1;i>=0;--i){
                var c=staged.get(i);
                var pos=at.offset(c.pos());
                if(!l.getBlockState(pos).equals(c.state()))return quarantine(b,r);
                if(!l.setBlock(pos,Blocks.AIR.defaultBlockState(),FLAGS))return quarantine(b,r);
            }
            r.pos=start;r.state=State.DRIFT;
            if(b.commit(r))spawn(l,r);
            return false;
        }
        if(!(l.getBlockEntity(at.offset(r.hull.crate)) instanceof BarrelBlockEntity))return quarantine(b,r);
        fill(l,r);
        for(var c:r.hull.cells)if(!l.getBlockState(at.offset(c.pos())).equals(c.state()))return quarantine(b,r);
        r.state=State.LANDED;
        if(!b.commit(r))return false;
        update(l,r);
        tell(p,"landed",at.toShortString());return true;
    }
    static boolean sameOwner(ServerPlayer p,Row r){
        return p.getUUID().equals(r.owner)&&r.dimension.equals(dim(p.serverLevel()))
                &&p.position().distanceToSqr(r.pos)<16*16&&canWork(p,r.anchor());
    }
    /** The caller has already checked read access for BOTH the author and the viewer. */
    public static void readings(cn.minerealms.ImmersiveAstra.board.shared.Readings out,MinecraftServer server,
                                java.util.function.Predicate<UUID> allowed){
        var b=of(server.overworld());
        int drifting=0,secured=0,landed=0,damaged=0;
        for(var r:b.rows.values()){
            if(r.owner==null||!allowed.test(r.owner))continue;
            switch(r.state){
                case DRIFT -> drifting++;
                case STOWED -> secured++;
                case LANDED -> landed++;
                case CONFLICT -> damaged++;
                default -> {}
            }
        }
        out.add("salvage_drift","EVA",drifting);
        out.add("salvage_secured","EVA",secured);
        out.add("salvage_landed","EVA",landed);
        out.add("salvage_conflict","EVA",damaged);
    }
    private static final List<String> ACTIONS = List.of("cut", "ruin", "fracture", "split", "spin", "align", "tow", "hold", "turn",
            "preview", "place", "cargo", "strip", "frame", "unload", "dispatch", "status");

    public static void commands(CommandDispatcher<CommandSourceStack> dispatcher){
        var root=Commands.literal("salvage").executes(ctx->help(ctx.getSource().getPlayerOrException()));
        for(String action:ACTIONS){
            root.then(Commands.literal(action).executes(ctx->{
                var p=ctx.getSource().getPlayerOrException();
                if(!act(p,action)){tell(p,"refused",Component.translatable("ia.actions.do.salvage."+action));return 0;}
                return 1;
            }));
        }
        IaCommands.mount(dispatcher, root);
    }
    static int help(ServerPlayer p){
        p.sendSystemMessage(Component.translatable("immersiveastra.salvage.help"));
        var line=Component.translatable("ia.actions.open").withStyle(style -> style
                .withColor(0x91d5b0).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/ia gui salvage"))).append("  ");
        for(String s:ACTIONS){
            var label = Component.translatable("ia.actions.do.salvage."+s);
            line.append(label.withStyle(style->style
                    .withColor(0x78d9ea).withUnderlined(true).withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,"/ia salvage "+s)))).append("  ");
        }
        p.sendSystemMessage(line);return 1;
    }
    private static Row select(ServerPlayer p) { return select(p, 14); }

    private static Row select(ServerPlayer p, double range){
        Vec3 eye=p.getEyePosition(),end=eye.add(p.getLookAngle().scale(range));
        var l=p.serverLevel();
        var obstruction=l.clip(new ClipContext(eye,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
        double dist=eye.distanceToSqr(obstruction.getLocation())+1e-5;
        var rock=Asteroids.raycast(l,eye,end);
        if(rock!=null){
            var hit=new AABB(rock).clip(eye,end);
            dist=Math.min(dist,hit.map(eye::distanceToSqr).orElse(0.0));
        }
        Row best=null;
        for(var view:l.getEntitiesOfClass(MovingHull.class,new AABB(eye,end).inflate(7, 11, 7))){
            if(view.row==null||!view.row.active())continue;
            double hit = view.pose.rayDistance(view.position(), eye, end);
            if (hit < dist) { best=view.row; dist=hit; }
        }
        return best;
    }
    static boolean shortcut(ServerPlayer p,BlockPos pos,InteractionHand hand){
        if(hand!=InteractionHand.MAIN_HAND||!p.isShiftKeyDown()||!p.getMainHandItem().isEmpty()
                ||!SalvagePlatform.destination(p)||!canWork(p,pos))return false;
        var l=p.serverLevel();
        var anchor=l.getBlockState(pos).is(Blocks.BARREL)?pos.below():pos;
        if(!l.getBlockState(anchor).is(SalvagePlatform.CLAMP.get()))return false;
        IaCommands.panel(p,cn.minerealms.ImmersiveAstra.command.ActionCatalog.SALVAGE);return true;
    }
    static boolean act(ServerPlayer p,String action){
        var l=p.serverLevel();
        var b=of(l);
        if(!b.writable()||!SalvagePlatform.destination(p)||p.isSpectator()||!p.mayBuild()
                ||p.isPassenger()||cn.minerealms.ImmersiveAstra.expedition.BeltFlights.inTransit(p))return false;
        if(action.equals("unload"))return retryUnload(p);
        if(action.equals("fracture"))return fracture(p);
        if(action.equals("cut")||action.equals("ruin")||action.equals("dispatch")){
            var eye=p.getEyePosition();
            var h=l.clip(new ClipContext(eye,eye.add(p.getLookAngle().scale(6)),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
            if(h.getType()!=HitResult.Type.BLOCK||Asteroids.raycast(l,eye,h.getLocation())!=null)return false;
            BlockPos pos=h.getBlockPos();
            if(action.equals("dispatch")){
                var row=anchored(b,l,pos.below());
                if(row==null||row.state!=State.LANDED||!sameOwner(p,row)||!canWork(p,pos)
                        ||!l.getBlockState(row.anchor()).is(SalvagePlatform.CLAMP.get())
                        ||!(l.getBlockEntity(pos) instanceof BarrelBlockEntity barrel)
                        ||l.getBlockState(pos).getValue(BarrelBlock.OPEN))return false;
                int count=cn.minerealms.ImmersiveAstra.freight.SalvageDispatch.transfer(p,barrel);
                if(count<=0)return false;
                tell(p,"sent",count);return true;
            }
            if(l.getBlockState(pos).is(Blocks.BARREL))pos=pos.below();
            if (action.equals("ruin") && !pos.equals(ruinPalletAt(l,pos))) return false;
            return l.getBlockState(pos).is(SalvagePlatform.CLAMP.get())&&cut(p,pos);
        }
        var carried=b.tow(p.getUUID());
        if(action.equals("hold")&&carried!=null&&carried.active()){
            carried.target=null;carried.towing=false;tell(p,"released");
            return b.commit(carried);
        }
        var r=select(p);
        if(r==null||r.editor!=null||!canWork(p,r.anchor()))return false;
        if(action.equals("status")){
            tell(p,"status",r.hull.cells.size(),r.hull.boxes.size(),r.state.name(),r.revision);
            return true;
        }
        if(action.equals("tow")){
            if(carried!=null&&carried!=r||r.target!=null&&!r.towing||occupied(l,r)
                    ||r.owner!=null&&!p.getUUID().equals(r.owner))return false;
            r.owner=p.getUUID();r.towing=true;r.spinning=r.aligning=false;tell(p,"attached");
            return b.commit(r);
        }
        if(!sameOwner(p,r))return false;
        if (r.hull.natural) {
            switch (action) {
                case "turn": return turnNatural(p, r);
                case "spin": return setSpin(p, r, !r.spinning);
                case "align": return setSpin(p, r, !r.aligned(), true);
                case "hold": return setSpin(p, r, false);
                case "frame": return RockFrame.attach(p,r);
                case "split": return splitNatural(p, r);
                case "cargo", "strip": return false;
            }
        }
        if(action.equals("turn")){
            if(occupied(l,r))return false;
            var next=r.hull.turn();
            if(!fits(l,next,r.pos,r.view))return false;
            r.hull=next;r.towing=false;r.target=null;
            if(!b.commit(r))return false;
            r.view.attach(r);tell(p,"turned");return true;
        }
        if(action.equals("preview")||action.equals("place")){
            if(r.towing){r.towing=false;r.target=null;if(!b.commit(r))return false;}
            return land(p,r,action.equals("preview"));
        }
        if(r.towing||r.target!=null)return false;
        if(action.equals("cargo"))return cargo(p,r);
        if(action.equals("strip")){
            Vec3 eye=p.getEyePosition(),end=eye.add(p.getLookAngle().scale(6));
            Hull.Cell first=null;double best=36;
            for(var c:r.hull.cells){
                var hit=new AABB(c.pos()).move(r.pos).move(-.5,0,-.5).clip(eye,end);
                if(hit.isEmpty()||eye.distanceToSqr(hit.get())>=best)continue;
                best=eye.distanceToSqr(hit.get());first=c;
            }
            if(first==null||first.pos().equals(r.hull.pivot)||first.pos().equals(r.hull.crate))return false;
            var cells=new ArrayList<>(r.hull.cells);cells.remove(first);
            r.hull=new Hull(cells);
            if(!b.commit(r))return false;
            r.view.attach(r);
            if(!p.isCreative())p.getInventory().placeItemBackInInventory(new net.minecraft.world.item.ItemStack(first.state().getBlock()));
            return true;
        }
        return false;
    }
    static boolean turnNatural(ServerPlayer player, Row row) {
        var level = player.serverLevel();
        var book = of(level);
        if (!book.writable() || !row.hull.natural || !sameOwner(player, row) || row.towing
                || row.target != null || row.spinning) return false;
        var next = safeTumble(level, row);
        if (next == null) return false;
        var old = row.hull;
        row.hull = next;
        if (!book.commit(row)) {
            row.hull = old;
            return false;
        }
        row.view.attach(row);
        tell(player, "turned");
        return true;
    }

    static boolean setSpin(ServerPlayer player, Row row, boolean spinning) {
        return setSpin(player, row, spinning, false);
    }

    static boolean setSpin(ServerPlayer player, Row row, boolean spinning, boolean align) {
        var book = of(player.serverLevel());
        if (!book.writable() || !row.hull.natural || !row.active() || row.view == null || !sameOwner(player, row)
                || row.towing || row.target != null) return false;
        if (spinning && !rotate(player.serverLevel(), row, false)) return false;
        var previous = row.spinning;
        var aligning = row.aligning;
        row.spinning = spinning;
        row.aligning = spinning && align;
        if (book.commit(row)) return true;
        row.spinning = previous;
        row.aligning = aligning;
        return false;
    }

    static boolean splitNatural(ServerPlayer player, Row row) {
        var level = player.serverLevel();
        var book = of(level);
        if (!book.writable() || !row.hull.natural || !row.readyNatural() || !row.active() || row.view == null
                || !sameOwner(player, row) || row.parent != null || row.subfragment != null
                || row.towing || row.target != null || row.spinning || occupied(level, row)
                || !fits(level, row, row.pos, row.view)) return false;
        var old = row.hull;
        if(old.cells.stream().anyMatch(cell->frameMaterial(cell.state())))return false;
        var first = old.cells.stream().filter(cell -> cell.pos().getX() < 0).toList();
        var second = old.cells.stream().filter(cell -> cell.pos().getX() >= 0).toList();
        if (first.isEmpty() || second.isEmpty()) return false;
        var id = UUID.randomUUID();
        if (book.rows.containsKey(id)) return false;
        var part = new Row(row, id, row.pos, Hull.natural(first));
        row.hull = Hull.natural(second);
        row.subfragment = part;
        if (!book.commit(row)) {
            row.hull = old;
            row.subfragment = null;
            return false;
        }
        // Both pieces retain the old anchor. Their synchronized palettes and
        // collision boxes partition the old volume without moving it.
        row.view.attach(row);
        spawn(level, part);
        return true;
    }

    private static boolean cargo(ServerPlayer p,Row r){
        var l=p.serverLevel();
        if(p.position().distanceToSqr(r.pos)>64)return false;
        var barrel=new BarrelBlockEntity(r.anchor().offset(r.hull.crate),Blocks.BARREL.defaultBlockState());

        if(!r.cargo.isEmpty())SalvagePlatform.load(barrel,r.cargo.copy(),l);
        var b=of(l);
        var inventory=new net.minecraft.world.SimpleContainer(27);
        for(int i=0;i<27;i++)inventory.setItem(i,barrel.getItem(i).copy());
        boolean[] dirty={false};
        inventory.addListener(ignored->dirty[0]=true);
        var menu=p.openMenu(new net.minecraft.world.SimpleMenuProvider((id,inv,player)->
            new CargoMenu(id,inv,inventory){
                @Override public boolean stillValid(net.minecraft.world.entity.player.Player pl){
                    return b.writable()&&r.active()&&pl==p&&sameOwner(p,r)&&r.view!=null&&p.position().distanceToSqr(r.pos)<=64;
                }
                @Override public void broadcastChanges(){
                    super.broadcastChanges();
                    if(r.editor==null||!dirty[0])return;
                    dirty[0]=false;
                    for(int i=0;i<27;i++)barrel.setItem(i,inventory.getItem(i).copy());
                    var tag=SalvagePlatform.save(barrel,l);
                    if(!tag.equals(r.cargo)){r.cargo=tag;b.commit(r);}
                }
                @Override public void removed(net.minecraft.world.entity.player.Player pl){
                    super.removed(pl);
                    for(int i=0;i<27;i++)barrel.setItem(i,inventory.getItem(i).copy());
                    r.editor=null;r.cargo=SalvagePlatform.save(barrel,l);b.commit(r);
                }
            },Component.translatable("immersiveastra.salvage.manifest")));
        if(menu.isPresent())r.editor=p.getUUID();
        return menu.isPresent();
    }
    static void tick(MinecraftServer server){
        if(server.getTickCount()%10!=0)return;
        var book=of(server.overworld());
        if(!book.writable()||book.rows.isEmpty())return;
        var crew=new HashMap<ServerLevel,List<Vec3>>();
        for(var r:book.rows.values()){
            if(r.state==State.CONFLICT||r.state==State.LANDED||r.state==State.STOWED)continue;
            if(r.dirty&&Math.floorMod(r.id.hashCode(),8)==server.getTickCount()/10%8)book.commit(r);
            if(r.view!=null){
                if(!r.view.isRemoved())continue;
                r.view=null;
            }
            for(var level:server.getAllLevels()){
                if(!r.dimension.equals(dim(level))||!loaded(level,RockPose.of(r).bounds.move(r.pos)))continue;
                if(r.state==State.CUT||r.state==State.PLACE)recover(book,level,r);
                if(r.active()&&(level.players().stream().anyMatch(p->p.position().distanceToSqr(r.pos)<128*128)
                        ||crew.computeIfAbsent(level,Asteroids::crewPositions).stream().anyMatch(p->p.distanceToSqr(r.pos)<128*128)))
                    spawn(level,r);
                break;
            }
        }
    }
    // Recovery never invokes an inventory-bearing drop. Ambiguous edits require operator review.
    static void recover(SalvageBook book,ServerLevel l,Row r){
        if (r.hull.natural) {
            if (!r.naturalReady) return;
            r.state = State.DRIFT;
            r.towing = false;
            r.target = null;
            book.commit(r);
            return;
        }
        boolean empty=true,complete=true;
        for(var c:r.hull.cells){
            var state=l.getBlockState(r.anchor().offset(c.pos()));
            empty&=state.isAir();complete&=state.equals(c.state());
        }
        if(empty)r.state=State.DRIFT;
        else if(complete&&l.getBlockEntity(r.anchor().offset(r.hull.crate)) instanceof BarrelBlockEntity barrel
                &&(r.cargo.isEmpty()||SalvagePlatform.matches(barrel,r.cargo,l)))r.state=State.LANDED;
        else {quarantine(book,r);return;}
        r.towing=false;r.target=null;book.commit(r);
    }
}
