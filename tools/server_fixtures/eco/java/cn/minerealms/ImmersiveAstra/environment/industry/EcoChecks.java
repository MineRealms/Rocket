package cn.minerealms.ImmersiveAstra.environment.industry;

import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

public final class EcoChecks {
    interface Probe { void run(ServerLevel world, ServerPlayer player, BlockPos site) throws Exception; }
    static int failed;
    static void check(String name, ServerLevel world, ServerPlayer player, int x, Probe test) {
        try {
            BlockPos site = new BlockPos(x,180,88);
            for(int a=-1;a<=1;a++)for(int b=-1;b<=1;b++)world.getChunkAt(site.offset(a*16,0,b*16));
            test.run(world,player,site);
            System.out.println("IA_ECO_PASS " + name);
        } catch(Throwable error) {
            failed++;
            System.err.println("IA_ECO_FAIL " + name);
            error.printStackTrace();
        }
    }
    public static void run(MinecraftServer server, Function<ServerLevel,ServerPlayer> fake) {
        try {
            FacilityAudit.check();
            var world = server.overworld();
            var player = fake.apply(world);
            if(java.nio.file.Files.isRegularFile(java.nio.file.Path.of("eco-restart-check"))) {
                check("disk",world,player,-88,(l,p,pos)-> {
                    if(EcoGrid.remove(l,pos,"dust",1000,true)!=160
                            || EcoGrid.remove(l,pos,"water",1000,true)!=200
                            || EcoGrid.authorized(l,pos,p.getUUID()))
                        throw new AssertionError("world save did not preserve stock and mixed attribution");
                    var away=new BlockPos(1500000,120,-1500000);
                    if(l.hasChunkAt(away))throw new AssertionError("bad remote site");
                    EcoGrid.emit(l,away,p.getUUID(),"dust",20);
                    if(l.hasChunkAt(away)||EcoGrid.surface(l,away,"dust")!=0)
                        throw new AssertionError("unloaded column became active");
                });
                check("saved_batch",world,player,536,PlantTest::restore);
                check("scheduling",world,player,8,GridTest::sampleCost);
                check("correct-tier",world,player,344,AbatementTest::run);
                System.out.println("IA_ECO_COMPLETE failures="+failed);
                return;
            }
            check("grid",world,player,-88,GridTest::run);
            check("plant",world,player,152,AbatementTest::run);
            check("room",world,player,216,RoomTest::run);
            var mars = server.getLevel(net.minecraft.resources.ResourceKey.create(
                    net.minecraft.core.registries.Registries.DIMENSION, net.minecraft.resources.ResourceLocation.parse("gcyr:mars")));
            if (mars == null) throw new AssertionError("IA_ECO_FAIL Mars dimension unavailable");
            check("mars",mars,fake.apply(mars),280,BiosphereTest::run);
            for (var kind : TreatmentPlant.values()) if (kind.industrial())
                check("works_"+kind.id,world,player,600+kind.ordinal()*32,
                        (w,actor,site)->PlantTest.industrial(w,actor,site,kind));
            check("works",world,player,408,PlantTest::run);
            check("contention",world,player,472,PlantTest::contention);
            check("save_batch",world,player,536,PlantTest::save);
            check("atmosphere",mars,fake.apply(mars),408,PlantTest::climate);
            var moon = server.getLevel(net.minecraft.resources.ResourceKey.create(
                    net.minecraft.core.registries.Registries.DIMENSION, net.minecraft.resources.ResourceLocation.parse("gcyr:luna")));
            if (moon == null) throw new AssertionError("IA_ECO_FAIL Luna unavailable");
            check("reserve",moon,fake.apply(moon),-88,GridTest::reserve);
            System.out.println("IA_ECO_COMPLETE failures="+failed);
        } finally { server.halt(false); }
    }
}
