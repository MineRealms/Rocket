package cn.minerealms.ImmersiveAstra.belt.asteroid;

import cn.minerealms.ImmersiveAstra.belt.salvage.SalvagePlatform;
import cn.minerealms.ImmersiveAstra.belt.vessel.Vessels;
import cn.minerealms.ImmersiveAstra.expedition.*;
import cn.minerealms.ImmersiveAstra.expedition.BeltField.Rock;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;

public final class Asteroids {
    private Asteroids(){}
    static final String[] TYPES={"carbon_crust","silicate_crust","meteoric_iron","frost_breccia","void_breccia",
            "carbon_seam","olivine_seam","nickel_seam","ice_seam","resonant_seam"};
    public static EntityType<AsteroidEntity> type(){return AsteroidPlatform.TYPE.get();}
    public static List<Vec3> crewPositions(ServerLevel level){return Vessels.occupiedOrigins(level);}
    private static long id(Rock r){return BlockPos.asLong(r.x(),r.y(),r.z());}
    static final Map<Long,AsteroidEntity> client=new LinkedHashMap<>();
    record Dig(long tick,BlockPos pos,float progress,ItemStack tool){}
    static final class World {
        final Map<Long,AsteroidShape.Edits> mined=new HashMap<>();
        final LinkedHashMap<Long,AsteroidShape> cache=new LinkedHashMap<>(32,.75f,true);
        // Reuse the sparse layout within each 64 m square, including for crew sharing a ship.
        // Actual 3D subscription distance is still checked on every update.
        final LinkedHashMap<Long,List<Rock>> observers=new LinkedHashMap<>(32,.75f,true);
        List<Rock> candidates(ServerLevel level,Vec3 at){
            int x=(int)Math.floor(at.x)&~63,z=(int)Math.floor(at.z)&~63;
            long key=BlockPos.asLong(x,0,z);
            var cached=observers.get(key);
            if(cached!=null)return cached;
            var rocks=BeltRegions.nearby(level,x+32,z+32,240+32);
            rocks.removeIf(r->!BeltRegions.virtual(level,r));
            if(observers.size()>=128)observers.remove(observers.keySet().iterator().next());
            observers.put(key,rocks);
            return rocks;
        }
        final Map<Long,AsteroidEntity> active=new HashMap<>();
        final Map<ServerPlayer,Set<Long>> subscriptions=new WeakHashMap<>();
        final Set<ServerPlayer> aboard=new HashSet<>();
        final Map<ServerPlayer,Dig> progress=new WeakHashMap<>();
        final Runnable dirty;
        World(Runnable dirty){this.dirty=dirty;}
        void load(CompoundTag tag){
            for(String name:tag.getAllKeys()){
                var edits=new AsteroidShape.Edits();
                edits.read(tag.getCompound(name));mined.put(Long.parseLong(name),edits);
            }
        }
        CompoundTag save(CompoundTag tag){
            mined.forEach((key,edits)->tag.put(Long.toString(key),edits.save()));return tag;
        }
        AsteroidShape shape(Rock r){
            long key=id(r);
            var entity=active.get(key);
            if(entity!=null)return entity.shape();
            var body=cache.get(key);
            if(body==null){
                var holes=mined.get(key);
                body=new AsteroidShape(AsteroidShape.external(r),holes==null?new AsteroidShape.Edits():holes);
                if(cache.size()>=96)cache.remove(cache.keySet().iterator().next());
                cache.put(key,body);
            }
            return body;
        }
        void change(AsteroidShape body,BlockPos pos){
            long key=id(body.rock());
            mined.put(key,body.edits);dirty.run();
            var message=new CompoundTag();message.putLong("at",key);message.putLong("cut",pos.asLong());
            subscriptions.forEach((p,set)->{if(set.contains(key)&&!p.isRemoved())AsteroidPlatform.send(p,message);});
        }
        void changedSections(AsteroidShape body,CompoundTag sections){
            long key=id(body.rock());
            mined.put(key,body.edits);
            dirty.run();
            subscriptions.forEach((p,set)->{
                if(set.contains(key)&&!p.isRemoved())sendEdits(p,key,sections);
            });
        }
        private void open(ServerPlayer p,AsteroidShape s){
            var tag=s.describe();
            AsteroidPlatform.send(p,tag);
            // Bound the uncompressed size of each initial edit packet.
            s.edits.batches(batch->sendEdits(p,id(s.rock()),batch));
        }
        private void sendEdits(ServerPlayer p,long key,CompoundTag batch){
            var packet=new CompoundTag();packet.putLong("at",key);packet.put("edits",batch);
            AsteroidPlatform.send(p,packet);
        }
        void observe(ServerLevel level,Vec3 at,ServerPlayer player,Map<Long,Vec3> wanted){
            Set<Long> next=new HashSet<>();
            for(var rock:candidates(level,at)){
                int reach=rock.range()+44+192;
                if(at.distanceToSqr(rock.x()+.5,rock.y()+.5,rock.z()+.5)>reach*reach)continue;
                long key=id(rock);
                var body=shape(rock);
                wanted.putIfAbsent(key,at);
                next.add(key);
                if(!subscriptions.getOrDefault(player,Set.of()).contains(key))open(player,body);
            }
            var old=subscriptions.put(player,next);
            if(old!=null)for(long key:old)if(!next.contains(key))close(player,key);
        }
        void close(ServerPlayer player,long key){
            var tag=new CompoundTag();tag.putLong("at",key);tag.putBoolean("remove",true);
            AsteroidPlatform.send(player,tag);
        }
        void update(ServerLevel level){
            var crew=Vessels.crewViews(level);
            subscriptions.entrySet().removeIf(entry->{
                var p=entry.getKey();
                if(p.isRemoved())return true;
                if(p.level()!=level&&!crew.containsKey(p)){
                    if(aboard.contains(p))for(long key:entry.getValue())close(p,key);
                    return true;
                }
                // A dimension switch clears the client cache, even for the same rock.
                return aboard.contains(p)!=crew.containsKey(p);
            });
            aboard.clear();aboard.addAll(crew.keySet());
            var wanted=new HashMap<Long,Vec3>();
            for(var player:level.players())observe(level,player.position(),player,wanted);
            crew.forEach((p,origin)->observe(level,origin,p,wanted));
            active.entrySet().removeIf(entry->{
                if(wanted.containsKey(entry.getKey())&&!entry.getValue().isRemoved()
                    &&level.hasChunkAt(entry.getValue().blockPosition())){
                    var center=BlockPos.of(entry.getKey());
                    var view=entry.getValue();
                    if(!view.blockPosition().equals(center)&&level.hasChunkAt(center))
                        view.bind(view.shape(),center.getX()+.5,center.getY()+.5,center.getZ()+.5);
                    return false;
                }
                entry.getValue().discard();return true;
            });
            for(var entry:wanted.entrySet()){
                long key=entry.getKey();if(active.containsKey(key))continue;
                var center=BlockPos.of(key);
                var body=cache.get(key);
                if(body==null)body=find(level,center);
                if(body==null)continue;
                var anchor=level.hasChunkAt(center)?center:BlockPos.containing(entry.getValue());
                if(!level.hasChunkAt(anchor))continue;
                var entity=AsteroidPlatform.create(level);
                entity.setUUID(UUID.nameUUIDFromBytes(("ia:asteroid/"+key+"/"+body.rock().key()).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                entity.bind(body,anchor.getX()+.5,center.getY()+.5,anchor.getZ()+.5);
                if(level.addFreshEntity(entity))active.put(key,entity);
            }
        }
    }
    public static void tick(MinecraftServer server){
        if(server.getTickCount()%5!=0)return;
        var level=server.getLevel(Expeditions.BELT);
        if(level!=null)RockStore.get(level).update(level);
    }
    private static AsteroidShape find(ServerLevel level,BlockPos pos){
        for(var r:BeltRegions.chunk(level,pos.getX(),pos.getZ()))
            if(id(r)==pos.asLong()&&BeltRegions.virtual(level,r))return RockStore.get(level).shape(r);
        return null;
    }
    // The loose fragments rise at most 23 blocks. Arc chips are bounded by
    // ceil(.21 * (range + 33)) + 3 + 11, which fits max(range, 32).
    private static boolean overlapsHeight(Rock rock,double min,double max){
        int d=Math.max(32,rock.range());
        return min<rock.y()+d+1&&max>rock.y()-d;
    }
    static boolean bodies(Level level,AABB area,Predicate<AsteroidShape> test){
        if(!level.dimension().equals(Expeditions.BELT)||area.maxY<=0||area.minY>=BeltField.HEIGHT)return false;
        if(level.isClientSide){
            for(var e:client.values())if(e.level()==level&&test.test(e.shape()))return true;
            return false;
        }
        if(!(level instanceof ServerLevel server))return false;
        int x=(int)Math.floor(area.minX),z=(int)Math.floor(area.minZ);
        int maxX=(int)Math.floor(area.maxX),maxZ=(int)Math.floor(area.maxZ);
        // Sweeps often straddle a chunk edge. Reuse the per-worker tile index instead of
        // running the sparse layout's neighbour competition for every boundary crossing.
        if(maxX-x<=128&&maxZ-z<=128){
            Set<Long> seen=null;
            boolean multiple=(x>>4)!=(maxX>>4)||(z>>4)!=(maxZ>>4);
            for(int i=x&~15;i<=maxX;i+=16)for(int j=z&~15;j<=maxZ;j+=16){
                for(var rock:BeltRegions.chunk(server,i,j)){
                    if(!overlapsHeight(rock,area.minY,area.maxY))continue;
                    if(multiple){
                        if(seen==null)seen=new HashSet<>();
                        if(!seen.add(id(rock)))continue;
                    }
                    if(BeltRegions.virtual(server,rock)&&test.test(RockStore.get(server).shape(rock)))return true;
                }
            }
        }else{
            var rocks=BeltRegions.nearby(server,(int)Math.floor(area.getCenter().x),(int)Math.floor(area.getCenter().z),
                    (int)Math.ceil(Math.max(area.getXsize(),area.getZsize())*.5)+1);
            for(var r:rocks)if(overlapsHeight(r,area.minY,area.maxY)&&BeltRegions.virtual(server,r)&&test.test(RockStore.get(server).shape(r)))return true;
        }
        return false;
    }
    private static AsteroidShape containing(Level level,BlockPos at){
        if(!level.dimension().equals(Expeditions.BELT))return null;
        if(level.isClientSide){
            for(var e:client.values())if(e.level()==level&&value(e.shape(),at)!=0)return e.shape();
        }else if(level instanceof ServerLevel server){
            for(var r:BeltRegions.chunk(server,at.getX(),at.getZ())){
                if(!overlapsHeight(r,at.getY(),at.getY()+1)||!BeltRegions.virtual(server,r))continue;
                var body=RockStore.get(server).shape(r);
                if(value(body,at)!=0)return body;
            }
        }
        return null;
    }
    private static int value(AsteroidShape s,BlockPos at){
        Rock r=s.rock();return s.material(at.getX()-r.x(),at.getY()-r.y(),at.getZ()-r.z());
    }
    public static int material(Level level,BlockPos at){
        var shape=containing(level,at);return shape==null?0:value(shape,at);
    }
    public static BlockPos raycast(Level level,Vec3 from,Vec3 to){
        if(!level.dimension().equals(Expeditions.BELT)||!Double.isFinite(from.distanceToSqr(to)))return null;
        return BlockGetter.traverseBlocks(from,to,level,(l,p)->containing(l,p)!=null?p.immutable():null,l->null);
    }
    public static boolean intersects(Level level,AABB box){return visit(level,box,b->true);}
    /** Visit merged X runs instead of allocating a shape per solid voxel. */
    public static boolean visit(Level level,AABB box,Predicate<AABB> stop){
        return bodies(level,box,s->{
            var r=s.rock();int d=s.extent();
            int x0=Math.max(-d,(int)Math.floor(box.minX)-r.x()),x1=Math.min(d,(int)Math.ceil(box.maxX)-1-r.x());
            int y0=Math.max(-d,(int)Math.floor(box.minY)-r.y()),y1=Math.min(d,(int)Math.ceil(box.maxY)-1-r.y());
            int z0=Math.max(-d,(int)Math.floor(box.minZ)-r.z()),z1=Math.min(d,(int)Math.ceil(box.maxZ)-1-r.z());
            if(x1<x0||y1<y0||z1<z0||!s.mayContain(x0,y0,z0,x1,y1,z1))return false;
            for(int y=y0;y<=y1;y++)for(int z=z0;z<=z1;z++){
                int run=x0;
                for(int x=x0;x<=x1+1;x++){
                    if(x<=x1&&s.material(x,y,z)!=0)continue;
                    if(x>run&&stop.test(new AABB(r.x()+run,r.y()+y,r.z()+z,r.x()+x,r.y()+y+1,r.z()+z+1)))return true;
                    run=x+1;
                }
            }
            return false;
        });
    }
    public static List<VoxelShape> collisions(List<VoxelShape> current,Entity e,Vec3 motion,AABB box,Level level){
        if(!level.dimension().equals(Expeditions.BELT)||e!=null&&(e.noPhysics||e.isSpectator())||motion.lengthSqr()<1e-16)return current;
        var extra=new ArrayList<VoxelShape>();
        visit(level,box.expandTowards(motion).inflate(1e-7),b->{extra.add(Shapes.create(b));return false;});
        if(extra.isEmpty())return current;
        extra.addAll(current);
        return extra;
    }
    public static BlockPos target(Player p){
        if(!p.level().dimension().equals(Expeditions.BELT))return null;
        Vec3 eye=p.getEyePosition(),end=eye.add(p.getLookAngle().scale(5));
        var hit=p.level().clip(new ClipContext(eye,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
        if(hit.getType()!=HitResult.Type.MISS)end=hit.getLocation().subtract(p.getLookAngle().scale(.0001));
        var pos=raycast(p.level(),eye,end);
        if(pos==null)return null;
        var pt=new AABB(pos).clip(eye,end).orElse(end);
        for(var other:p.level().getEntities(p,new AABB(eye,pt).inflate(.1),e->!e.isSpectator()&&e.isPickable()))
            if(other.getBoundingBox().clip(eye,pt).isPresent())return null;
        return pos;
    }
    static void strike(ServerPlayer p){
        var level=p.serverLevel();
        if(!level.dimension().equals(Expeditions.BELT))return;
        var world=RockStore.get(level);
        if(!p.isAlive()||p.isSpectator()||!p.mayBuild()||p.isPassenger()){
            world.progress.remove(p);
            return;
        }
        var old=world.progress.get(p);long now=level.getGameTime();
        if(old!=null&&now-old.tick<3)return;
        var pos=target(p);
        var held=p.getMainHandItem();
        if(pos==null||!level.hasChunkAt(pos)||!level.getWorldBorder().isWithinBounds(pos)
                ||!level.mayInteract(p,pos)||!level.getBlockState(pos).isAir()){
            world.progress.remove(p);
            return;
        }
        int material=material(level,pos);
        if(material==0){world.progress.remove(p);return;}
        var state=ExpeditionPlatform.block(TYPES[material-1]).defaultBlockState();
        if(!p.isCreative()&&(!held.is(net.minecraft.tags.ItemTags.PICKAXES)||!p.hasCorrectToolForDrops(state))){
            world.progress.remove(p);
            return;
        }
        boolean continuing=old!=null && now-old.tick<=4 && pos.equals(old.pos) && ItemStack.matches(held,old.tool);
        float n=(continuing?old.progress:0)+3*state.getDestroyProgress(p,level,pos);
        if(p.isCreative()||n>=1){mine(p,pos);n=0;}
        else p.displayClientMessage(net.minecraft.network.chat.Component.literal((int)(100*n)+" %"),true);
        world.progress.put(p,new Dig(now,pos,n,continuing?old.tool:held.copy()));
    }
    /** Same authoritative edit as a hand pick. No machine output or damage before a successful cut. */
    public static boolean drill(ServerLevel level, ServerPlayer owner, BlockPos at, BarrelBlockEntity barrel,
                                java.util.function.BooleanSupplier authorized) {
        if (!level.getServer().isSameThread() || !level.dimension().equals(Expeditions.BELT)
                || !owner.isAlive() || owner.isSpectator() || !owner.mayBuild() || owner.isPassenger()
                || barrel.isRemoved() || barrel.getLevel()==null || !authorized.getAsBoolean()
                || !level.hasChunkAt(at) || !level.getWorldBorder().isWithinBounds(at)
                || !level.getBlockState(at).isAir() || !level.mayInteract(owner,at)
                || !level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)) return false;
        var body=containing(level,at);
        if (body==null || body.rock().site()!=BeltField.NONE || body.rock().r()>=BeltField.LARGE) return false;
        var tool=barrel.getItem(0).copy();
        if (!(tool.is(Items.DIAMOND_PICKAXE) || tool.is(Items.NETHERITE_PICKAXE))
                || !tool.isDamageableItem() || tool.isEnchanted() || tool.getCount()!=1) return false;
        var state=ExpeditionPlatform.block(TYPES[value(body,at)-1]).defaultBlockState();
        if (!SalvagePlatform.breakAllowed(level,owner,at,state)) return false;
        var drops=Block.getDrops(state,level,at,null,owner,tool.copy());
        // A custom loot table with multiple results needs a transactional inventory adapter.
        if (drops.size()!=1 || drops.get(0).isEmpty() || !authorized.getAsBoolean()
                || !owner.isAlive() || owner.isSpectator() || !owner.mayBuild() || owner.isPassenger()
                || barrel.isRemoved() || barrel.getLevel()==null
                || !level.hasChunkAt(at) || !level.getWorldBorder().isWithinBounds(at)
                || !level.getBlockState(at).isAir() || !level.mayInteract(owner,at)
                || !level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)
                || containing(level,at)!=body || !ItemStack.matches(tool,barrel.getItem(0))) return false;
        var drop=drops.get(0);
        int empty=-1;
        for (int i=1;i<barrel.getContainerSize();i++) {
            var existing=barrel.getItem(i);
            if (existing.isEmpty()) {
                if (empty<0) empty=i;
            } else if (existing.getCount()+drop.getCount()<=Math.min(barrel.getMaxStackSize(),drop.getMaxStackSize())
                    && ItemStack.matches(existing.copyWithCount(1),drop.copyWithCount(1))) {
                drop=drop.copyWithCount(existing.getCount()+drop.getCount());
                empty=i;
                break;
            }
        }
        if (empty<0 || drop.getCount()>Math.min(barrel.getMaxStackSize(),drop.getMaxStackSize())) return false;
        var r=body.rock();
        if (!body.edits.cut(at.getX()-r.x(),at.getY()-r.y(),at.getZ()-r.z())) return false;
        RockStore.get(level).change(body,at);
        barrel.setItem(empty,drop);
        tool.setDamageValue(tool.getDamageValue()+1);
        barrel.setItem(0,tool.getDamageValue()>=tool.getMaxDamage()?ItemStack.EMPTY:tool);
        barrel.setChanged();
        level.levelEvent(2001,at,Block.getId(state));
        return true;
    }

    public static boolean mine(ServerPlayer p,BlockPos at){
        var level=p.serverLevel();
        if(!level.getServer().isSameThread()||!level.dimension().equals(Expeditions.BELT)||!p.isAlive()||p.isSpectator()||!p.mayBuild()
                ||p.isPassenger()||!level.hasChunkAt(at)||!level.mayInteract(p,at)||!level.getWorldBorder().isWithinBounds(at)
                ||p.getEyePosition().distanceToSqr(Vec3.atCenterOf(at))>34||!level.getBlockState(at).isAir()
                ||!at.equals(target(p)))return false;
        var body=containing(level,at);
        if(body==null)return false;
        int index=value(body,at);
        var state=ExpeditionPlatform.block(TYPES[index-1]).defaultBlockState();
        var before=p.getMainHandItem().copy();
        boolean creative=p.isCreative();
        if(!creative&&(!before.is(net.minecraft.tags.ItemTags.PICKAXES)||!p.hasCorrectToolForDrops(state)))return false;
        // A protection handler can move the player, exchange the pick or perform the cut itself.
        if(!SalvagePlatform.breakAllowed(p,at,state) || p.level()!=level || !p.isAlive() || p.isSpectator()
                || !p.mayBuild() || p.isPassenger() || p.isCreative()!=creative || !ItemStack.matches(before,p.getMainHandItem())
                || !level.hasChunkAt(at) || !level.getWorldBorder().isWithinBounds(at)
                || !level.mayInteract(p,at) || !level.getBlockState(at).isAir()
                || !at.equals(target(p)) || containing(level,at)!=body)return false;
        var r=body.rock();
        if(!body.edits.cut(at.getX()-r.x(),at.getY()-r.y(),at.getZ()-r.z()))return false;
        RockStore.get(level).change(body,at);
        level.levelEvent(2001,at,Block.getId(state));
        if(!p.isCreative()){
            var tool=p.getMainHandItem();var lootTool=tool.copy();
            tool.mineBlock(level,state,at,p);
            Block.dropResources(state,level,at,null,p,lootTool);
            p.causeFoodExhaustion(.005f);
        }
        return true;
    }
}
