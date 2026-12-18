package cn.minerealms.ImmersiveAstra.belt.salvage;

import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.util.*;

import static cn.minerealms.ImmersiveAstra.belt.salvage.SalvageBook.*;

/**
 * Dedicated test-world only. Run on the server thread with a free pilot, after the central
 * belt chunks are loaded. No world ticks, no chunk requests and no persistent audit rows.
 */
public final class SalvageStress {
    private static final BlockPos PAD = new BlockPos(8,225,8);
    private static final int WARM = 48, SAMPLES = 320;
    private static final long BUDGET = 54_000_000_000L;

    private static void require(boolean ok,String text) {
        if (!ok) throw new AssertionError("BELT_STRESS " + text);
    }

    // Inspect both the vanilla ticket table and the loader's independent forced-tick table.
    // Ticket.equals ignores refresh time. Short-lived UNKNOWN / light requests are not leases.
    private record Lease(String table,long chunk,Ticket<?> ticket) {}
    private record Tickets(Set<Lease> permanent, LongOpenHashSet forced, int loaded) {
        static Tickets read(ServerLevel l) throws ReflectiveOperationException {
            var source = l.getChunkSource();
            var field = ServerChunkCache.class.getDeclaredField("distanceManager");
            field.setAccessible(true);
            var manager = field.get(source);
            Set<Lease> leases = new HashSet<>();
            for (String name : List.of("tickets", "forcedTickets")) {
                var table = DistanceManager.class.getDeclaredField(name);
                table.setAccessible(true);
                var groups = (Map<?,?>)table.get(manager);
                for (var e : groups.entrySet()) {
                    for (Object value : (Iterable<?>)e.getValue()) {
                        var t = (Ticket<?>)value;
                        if (t.getType().timeout() == 0)
                            leases.add(new Lease(name,(Long)e.getKey(),t));
                    }
                }
            }
            return new Tickets(leases,new LongOpenHashSet(l.getForcedChunks()),source.getLoadedChunksCount());
        }
        void verify(ServerLevel l,String phase) throws ReflectiveOperationException {
            var after = read(l);
            var added = new HashSet<>(after.permanent);
            added.removeAll(permanent);
            require(added.isEmpty(),phase+" permanent tickets added "+added);
            require(forced.equals(after.forced),phase+" forced chunks changed");
            System.out.println("BELT_STRESS TICKETS phase="+phase+" permanent_added=0 forced_delta=0 loaded_delta="+(after.loaded-loaded));
        }
    }

    private static Hull pallet() {
        var cells = new ArrayList<Hull.Cell>();
        for (int y=0;y<4;y++) for (int z=-2;z<=2;z++) for (int x=-2;x<=2;x++) {
            var state = Salvage.pallet(x,y,z);
            if (state!=null) cells.add(new Hull.Cell(new BlockPos(x,y,z),state));
        }
        require(cells.size()==52,"unexpected pallet size "+cells.size());
        return new Hull(cells);
    }

    private static BlockPos lane(int i) {
        return new BlockPos((i%4)*16-24,PAD.getY(),(i/4)*16-8);
    }

    private static void preflight(ServerLevel l) {
        for (int i=0;i<8;i++) {
            var a=lane(i);
            var lo=a.offset(-4,-1,-5);
            var hi=a.offset(4,5,5);
            var zone = new AABB(lo.getX(),lo.getY(),lo.getZ(),hi.getX()+1,hi.getY()+1,hi.getZ()+1);
            require(SalvageMotion.loaded(l,zone),"lane not preloaded "+a);
            require(l.getEntities((Entity)null,zone).isEmpty(),"occupied lane "+a);
            for (var pos : BlockPos.betweenClosed(lo,hi))
                require(l.getBlockState(pos).is(Blocks.AIR) && l.getBlockEntity(pos)==null,"nonempty lane "+pos);
        }
    }

    private static int bytes(CompoundTag geometry) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buf.writeNbt(geometry);
            return buf.readableBytes();
        } finally {
            buf.release();
        }
    }

    private static void clean(SalvageBook book,UUID id) throws Exception {
        var r = book.rows.remove(id);
        if (r!=null) r.hide();
        // UUIDs are unique to this run; never enumerate or clean other ledger entries.
        Files.deleteIfExists(book.path(id));
    }

    private static long percentile(long[] times,int rank) {
        return times[(times.length*rank+99)/100-1];
    }

    private static final class Wire implements java.util.function.Consumer<net.minecraft.network.protocol.Packet<?>> {
        int packets,bytes;
        @Override public void accept(net.minecraft.network.protocol.Packet<?> packet){
            if(!(packet instanceof net.minecraft.network.protocol.game.ClientboundMoveEntityPacket))return;
            var buffer=new FriendlyByteBuf(Unpooled.buffer());
            try{
                try{
                    packet.getClass().getMethod("write",FriendlyByteBuf.class).invoke(packet,buffer);
                }catch(NoSuchMethodException modern){
                    var codec=packet.getClass().getField("STREAM_CODEC").get(null);
                    Class.forName("net.minecraft.network.codec.StreamCodec").getMethod("encode",Object.class,Object.class)
                            .invoke(codec,buffer,packet);
                }
                packets++;bytes+=buffer.readableBytes();
            }catch(ReflectiveOperationException e){throw new AssertionError(e);}
            finally{buffer.release();}
        }
    }
    private static void movement(ServerLevel l,ServerPlayer p,int count,long start,boolean crew) throws Exception {
        var book = of(l);
        var riders=new ArrayList<ServerPlayer>();
        var trackers=new ArrayList<net.minecraft.server.level.ServerEntity>();
        var wire=new Wire();
        if(crew)for(int i=0;i<count;i++){
            var pilot=SalvageAudit.make(l,"Deck"+count+"_"+i);
            pilot.setPos(Vec3.atBottomCenterOf(lane(i)).add(1,1,0));
            riders.add(pilot);
        }
        var baseline = Tickets.read(l);
        var rows = new ArrayList<Row>();
        var times = new long[SAMPLES];
        int initialBytes=0;
        try {
            for (int i=0;i<count;i++) {
                var r = new Row(UUID.randomUUID(),l,Vec3.atBottomCenterOf(lane(i)),(crew?riders.get(i):p).getUUID(),pallet());
                rows.add(r);
                require(book.rows.putIfAbsent(r.id,r)==null && Salvage.spawn(l,r),"spawn "+i);
                trackers.add(new net.minecraft.server.level.ServerEntity(l,r.view,2,false,wire));
                var data = r.view.getEntityData();
                var geometry = data.get(MovingBase.DATA);
                require(geometry.equals(r.hull.encode())&&!geometry.contains("Barrel")&&!geometry.contains("Items"),"public palette");
                initialBytes+=bytes(geometry);
                data.packDirty(); // initial sync is measured separately from steady movement
            }
            for (int sample=0;sample<WARM+SAMPLES;sample++) {
                require(System.nanoTime()-start < BUDGET,"motion budget");
                // Ten forward steps, ten back. No lane comes close to an unloaded chunk.
                int sign=sample%20<10 ? 1 : -1;
                for (Row row:rows) row.target=row.pos.add(0,0,sign*3.0);
                long t=System.nanoTime();
                for (Row row:rows) row.view.tick();
                long ns=System.nanoTime()-t;
                if (sample>=WARM) times[sample-WARM]=ns;
                int phase=(sample+1)%20;
                for (int i=0;i<count;i++) {
                    var r=rows.get(i);
                    var expected=Vec3.atBottomCenterOf(lane(i)).add(0,0,.18*Math.min(phase,20-phase));
                    require(r.active()&&r.view!=null&&r.pos.distanceToSqr(expected)<1e-10
                            &&r.pos.equals(r.view.position()),"blocked or divergent movement");
                    if(crew)require(riders.get(i).position().distanceToSqr(expected.add(1,1,0))<1e-9,"lost deck rider");
                    var dirty=r.view.getEntityData().packDirty();
                    if (dirty!=null) for (var v:dirty)
                        require(!(v.value() instanceof CompoundTag),"unexpected geometry resend");
                    trackers.get(i).sendChanges();
                }
            }
            require(wire.packets>0&&wire.bytes>0,"tracker sent no movement");
            System.out.printf(Locale.ROOT,"BELT_STRESS WIRE riders=%d hulls=%d ticks=%d position_packets=%d position_payload_bytes=%d%n",
                riders.size(),count,SAMPLES+WARM,wire.packets,wire.bytes);
            baseline.verify(l,"active-"+count);
            Arrays.sort(times);
            System.out.printf(Locale.ROOT,
                "BELT_STRESS MOTION riders=%d hulls=%d cells=%d boxes=%d samples=%d batch_p50_us=%.3f batch_p95_us=%.3f batch_p99_us=%.3f initial_geometry_nbt_bytes=%d steady_geometry_nbt_bytes=0%n",
                riders.size(),count,rows.get(0).hull.cells.size(),rows.get(0).hull.boxes.size(),SAMPLES,
                percentile(times,50)/1000.,percentile(times,95)/1000.,percentile(times,99)/1000.,initialBytes);
        } finally {
            for (Row row:rows) clean(book,row.id);
            for(var rider:riders)l.removePlayerImmediately(rider,Entity.RemovalReason.DISCARDED);
        }
        baseline.verify(l,"retired-"+count);
    }

    private static BlockState expected(Direction front,int x,int y,int z) {
        // Inverse basis, independent of Hull.turn and its merged boxes.
        var state=Salvage.pallet(x*front.getStepZ()-z*front.getStepX(),y,x*front.getStepX()+z*front.getStepZ());
        return state!=null&&state.is(Blocks.BARREL) ? state.setValue(BarrelBlock.FACING,front) : state;
    }

    private static void geometry(Row r,Direction front) {
        var palette = Hull.decode(r.view.getEntityData().get(MovingBase.DATA));
        require(r.hull.cells.size()==52&&palette.cells.equals(r.hull.cells),"public geometry mismatch");
        for (var cell:palette.cells) {
            var at=cell.pos();
            require(cell.state().equals(expected(front,at.getX(),at.getY(),at.getZ())),"bad rotated cell "+at);
        }
        for (int y=0;y<4;y++) for (int z=-2;z<=2;z++) for (int x=-2;x<=2;x++) {
            var test=new AABB(PAD.offset(x,y,z)).deflate(.001);
            boolean occupied=expected(front,x,y,z)!=null;
            require(r.hull.intersects(r.pos,test)==occupied && palette.intersects(r.pos,test)==occupied,
                "collision mismatch "+front+" "+x+","+y+","+z);
        }
    }

    private static void physical(ServerLevel l,ServerPlayer p,long start) throws Exception {
        var book=of(l);
        var baseline=Tickets.read(l);
        var id=UUID.randomUUID();
        var origin=Vec3.atBottomCenterOf(PAD);
        var r=new Row(id,l,origin,p.getUUID(),pallet());
        var seed=new BarrelBlockEntity(PAD.above(),Blocks.BARREL.defaultBlockState());
        seed.setLevel(l);
        seed.setItem(0,new ItemStack(Items.COPPER_INGOT,47));
        seed.setItem(26,new ItemStack(Items.IRON_NUGGET,13));
        var cargo=SalvagePlatform.save(seed,l);
        var legacy=cargo.copy();
        var other=new net.minecraft.nbt.CompoundTag();
        other.putLong(CargoMetadata.GRACE,123);
        other.putString("other:lock","preserve");
        legacy.put("ForgeData",other);
        require(!SalvagePlatform.matches(seed,legacy,l),"keep unrelated cargo metadata");
        other.remove("other:lock");
        require(SalvagePlatform.matches(seed,legacy,l) && other.contains(CargoMetadata.GRACE),"ignore only placement grace without mutating journal");
        r.cargo=cargo.copy();
        var old=p.position();
        float yaw=p.getYRot(),pitch=p.getXRot();
        var front=Direction.SOUTH;
        int[] cycles=new int[4];
        try {
            require(book.commit(r)&&Salvage.spawn(l,r),"seed module");
            for (int i=0;i<400;i++) {
                require(System.nanoTime()-start<BUDGET,"round-trip budget exceeded at "+i);
                p.setPos(origin.add(front.getStepX()*4.5,0,front.getStepZ()*4.5));
                p.setXRot((float)Math.toDegrees(Math.atan2(p.getEyeY()-origin.y-1.5,4.5)));
                p.setYRot(front.getOpposite().toYRot());
                p.setOldPosAndRot();
                geometry(r,front);
                require(Salvage.land(p,r,false)&&r.state==State.LANDED&&r.view==null,"land "+i);
                for (int y=0;y<4;y++) for (int z=-2;z<=2;z++) for (int x=-2;x<=2;x++) {
                    var want=expected(front,x,y,z);
                    var got=l.getBlockState(PAD.offset(x,y,z));
                    require(want==null?got.isAir():want.equals(got),"world state mismatch "+i+" "+x+","+y+","+z);
                }
                require(l.getBlockEntity(PAD.above()) instanceof BarrelBlockEntity barrel
                        &&barrel.getItem(0).is(Items.COPPER_INGOT)&&barrel.getItem(0).getCount()==47
                        &&barrel.getItem(26).is(Items.IRON_NUGGET)&&barrel.getItem(26).getCount()==13
                        &&SalvagePlatform.matches(barrel,cargo,l),"restored inventory "+i);
                require(Salvage.act(p,"cut"),"cut "+i+" facing "+front);
                r=book.tow(p.getUUID());
                require(r!=null&&r.active()&&r.id.equals(id)&&r.view!=null&&r.view==l.getEntity(id)
                        &&r.cargo.equals(cargo)&&r.pos.equals(origin),"cut inventory or identity "+i);
                for (var cell:r.hull.cells) {
                    var pos=PAD.offset(cell.pos());
                    require(l.getBlockState(pos).isAir()&&l.getBlockEntity(pos)==null,"residue "+pos);
                }
                require(l.getEntities(r.view,new AABB(PAD).inflate(3,4,3)).isEmpty(),"duplicate entity/drop "+i);
                cycles[i%4]++;
                require(Salvage.act(p,"turn"),"quarter turn "+i);
                front=front.getClockWise();
            }
            geometry(r,Direction.SOUTH);
            require(Arrays.equals(cycles,new int[]{100,100,100,100}),"direction count");
        } finally {
            p.setPos(old);
            p.setYRot(yaw);
            p.setXRot(pitch);
            p.setOldPosAndRot();
            var remaining=book.rows.get(id);
            if (remaining!=null) {
                for (var cell:remaining.hull.cells) {
                    var pos=PAD.offset(cell.pos());
                    if (!l.getBlockState(pos).equals(cell.state())) continue;
                    if (l.getBlockEntity(pos) instanceof BarrelBlockEntity barrel) barrel.clearContent();
                    l.setBlock(pos,Blocks.AIR.defaultBlockState(),
                        Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE|Block.UPDATE_SUPPRESS_DROPS);
                }
            }
            clean(book,id);
        }
        baseline.verify(l,"roundtrips");
        System.out.println("BELT_STRESS ROUNDTRIPS south=100 west=100 north=100 east=100 cells=52 cargo=47+13");
    }

    public static void run(ServerLevel l,ServerPlayer p) throws Exception {
        long start=System.nanoTime();
        require(l.getServer().isSameThread()&&p.serverLevel()==l&&!Salvage.towing(p),"requires free server-thread pilot");
        var existing=Set.copyOf(of(l).rows.keySet());
        preflight(l);
        for(boolean crew:new boolean[]{false,true})for (int n:new int[]{1,4,8}) movement(l,p,n,start,crew);
        physical(l,p,start);
        preflight(l);
        require(existing.equals(of(l).rows.keySet())&&!Salvage.towing(p),"ledger cleanup");
        System.out.println("BELT_STRESS PASS elapsed_ms="+(System.nanoTime()-start)/1_000_000L);
    }
}
