package cn.minerealms.ImmersiveAstra.belt.asteroid;

import net.minecraft.core.BlockPos;

/** Client-independent CPU geometry and subscription round trip on a real mined rock. */
public final class AsteroidMeshAudit {
    public static void passage(net.minecraft.server.level.ServerLevel level,
                               net.minecraft.server.level.ServerPlayer crew,BlockPos rock){
        var world=RockStore.get(level);
        long key=rock.asLong();
        var view=world.active.get(key);
        if(view==null)throw new AssertionError("missing subscribed asteroid");
        var origin=net.minecraft.world.phys.Vec3.atCenterOf(rock);
        double edge=view.extent()+192;
        var wanted=new java.util.HashMap<Long,net.minecraft.world.phys.Vec3>();
        for(int i=0;i<5;i++){
            world.observe(level,origin.add(edge+1,0,0),crew,wanted);
            if(world.subscriptions.get(crew).contains(key))throw new AssertionError("stale edge");
            world.observe(level,origin.add(edge-1,0,0),crew,wanted);
            if(!world.subscriptions.get(crew).contains(key))throw new AssertionError("missed edge");
        }
        world.update(level);
        if(!world.aboard.contains(crew)||!world.subscriptions.get(crew).contains(key)
                ||world.active.get(key)!=view)throw new AssertionError("aboard subscription");
        System.out.println("ASTEROID_AUDIT PASS edge resubscription and cabin observation");
    }
    /** Trace only the production candidate queries. This does not simulate network or players. */
    public static void benchmark(net.minecraft.server.level.ServerLevel level,BlockPos at) {
        // One subscription update per 5 ticks. Replay positions on the calling thread,
        // without sleeping between samples, without issuing actual player chunk tickets.
        for(int run=1;run<=3;run++)for(int players:new int[]{1,4,16})for(boolean split:new boolean[]{false,true}) {
            var world=new Asteroids.World(()->{});
            long signature=0;
            int warmup=5*60*4, rounds=15*60*4, measured=0;
            long[] samples=new long[rounds];
            for(int t=-warmup;t<rounds;t++) {
                long start=System.nanoTime();
                for(int i=0;i<players;i++) {
                    int x=at.getX()+(t+warmup)/3+(split?2048*i:i);
                    int z=at.getZ()+(split?i*413:i*2);
                    var pos=new net.minecraft.world.phys.Vec3(x,at.getY(),z);
                    var cached=world.candidates(level,pos);
                    if(t%120==0) {
                        var direct=cn.minerealms.ImmersiveAstra.expedition.BeltRegions.nearby(level,x,z,236);
                        for(var r:direct) {
                            int reach=r.range()+44+192;
                            if(pos.distanceToSqr(r.x()+.5,r.y()+.5,r.z()+.5)<=reach*reach
                                    && cn.minerealms.ImmersiveAstra.expedition.BeltRegions.virtual(level,r)
                                    && !cached.contains(r))throw new AssertionError("cache miss for in-range rock");
                        }
                    }
                    for(var r:cached)signature+=r.key();
                }
                if(t>=0 && t%120!=0)samples[measured++]=System.nanoTime()-start;
            }
            java.util.Arrays.sort(samples,0,measured);
            if(world.observers.size()>128)throw new AssertionError("observer cache unbounded");
            System.out.println("ASTEROID_QUERY run="+run+" observers="+players+" split="+split+" p50_ns="+samples[measured/2]
                    +" p95_ns="+samples[measured*95/100]+" tiles="+world.observers.size()+" digest="+signature);
        }
        var sparse=new AsteroidShape.Edits();
        for(int i=0;i<65536;i++)sparse.cut(i%64-32,i/64%32-16,i/2048-16);
        var snapshot=sparse.save();
        var restored=new AsteroidShape.Edits();
        sparse.batches(restored::read);
        var spread=new AsteroidShape.Edits();
        for(int i=0;i<193;i++)spread.cut(i*16,0,0);
        var pages=new java.util.ArrayList<net.minecraft.nbt.CompoundTag>();
        spread.batches(pages::add);
        if(pages.size()!=3 || pages.get(0).size()!=96 || pages.get(1).size()!=96 || pages.get(2).size()!=1)
            throw new AssertionError("subscription packet exceeds its section limit");
        if(!restored.save().equals(snapshot) || snapshot.size()!=16 || restored.cut(-32,-16,-16))
            throw new AssertionError("long edit snapshot mismatch");
        System.out.println("ASTEROID_AUDIT PASS 65536 edits in 16 sections reload without duplicate claim");
        editPressure();
    }

    private static void editPressure(){
        var world=new Asteroids.World(()->{});
        for(int i=0;i<1024;i++){
            var edits=new AsteroidShape.Edits();
            for(int j=0;j<256;j++)edits.cut(j%16-8,j/16-8,j%8);
            world.mined.put(BlockPos.asLong(i*256,124,0),edits);
        }
        var snapshot=world.save(new net.minecraft.nbt.CompoundTag());
        var restored=new Asteroids.World(()->{});
        restored.load(snapshot);
        if(!restored.save(new net.minecraft.nbt.CompoundTag()).equals(snapshot))
            throw new AssertionError("large edit history mismatch");
        var bytes=new java.io.ByteArrayOutputStream();
        long begin=System.nanoTime();
        try(var out=new java.io.DataOutputStream(bytes)){
            net.minecraft.nbt.NbtIo.write(snapshot,out);
        }catch(java.io.IOException failure){throw new AssertionError(failure);}
        long save=System.nanoTime()-begin;
        int packets=0;
        long total=0;
        for(var entry:restored.mined.entrySet()){
            var pages=new java.util.ArrayList<net.minecraft.nbt.CompoundTag>();
            entry.getValue().batches(pages::add);
            for(var data:pages){
                var packet=new net.minecraft.nbt.CompoundTag();
                packet.putLong("at",entry.getKey());
                packet.put("edits",data);
                bytes.reset();
                try(var out=new java.io.DataOutputStream(bytes)){
                    net.minecraft.nbt.NbtIo.write(packet,out);
                }catch(java.io.IOException failure){throw new AssertionError(failure);}
                packets++;
                total+=bytes.size();
            }
        }
        System.out.println("ASTEROID_EDITS rocks=1024 holes=262144 uncompressed_save_ns="+save
                +" edit_packets="+packets+" uncompressed_edit_bytes="+total);
    }

    public static void verify(AsteroidShape original, BlockPos mined) {
        var copy = AsteroidShape.from(original.describe());
        var rock = copy.rock();
        int x = mined.getX()-rock.x(), y = mined.getY()-rock.y(), z = mined.getZ()-rock.z();
        if (copy.material(x,y,z)==0) throw new AssertionError("missing surface before edits");
        var mesh = AsteroidMesh.bake(copy,copy.extent());
        var section = mesh.sections.stream().filter(s -> s.x==(x>>4) && s.y==(y>>4) && s.z==(z>>4)).findFirst().orElseThrow();
        Object revision = copy.sectionRevision(section.x,section.y,section.z);
        copy.edits.read(original.edits.save());
        var grid = AsteroidMesh.Grid.bake(copy,section,1);
        if (revision==grid.sectionRevision() || copy.material(x,y,z)!=0 || grid.faces().length==0)
            throw new AssertionError("stale edited section");
        section.active=grid;
        section.invalidateLighting();
        var first=section.lighting(1,grid.faces());
        if(first.length!=grid.faces().length || first!=section.lighting(1,grid.faces()))
            throw new AssertionError("lighting rebuilt without a change");
        boolean open=false,occluded=false;
        for(short mask:first){open|=(mask&63)!=0;occluded|=(mask>>6)!=0;}
        if(!open||!occluded)throw new AssertionError("flat exposure across excavated surface");
        section.invalidateLighting();
        var again=section.lighting(1,grid.faces());
        if(again==first || !java.util.Arrays.equals(again,first))
            throw new AssertionError("lighting cache invalidation");
        System.out.println("ASTEROID_AUDIT PASS directional exposure and edit invalidation");
        for (int i=-16;i<=16;i++) for(int j=-16;j<=16;j++) for(int k=-16;k<=16;k++) {
            if (copy.material(x+i,y+j,z+k)!=original.material(x+i,y+j,z+k))
                throw new AssertionError("client and server disagree on material");
        }
        System.out.println("ASTEROID_AUDIT PASS transmitted shape and edits agree at 35937 positions and invalidate the mined mesh");
    }
}
