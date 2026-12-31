package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Optional dedicated-server drill. Run once on an isolated flat resident-trial server. */
public final class BusyPlant {
    private BusyPlant() {}

    private static final int LANES=Integer.getInteger("astra.plantLanes",8);
    private static final int ROUNDS=Boolean.getBoolean("astra.repeatPlant")
            ? Math.max(1,Math.min(120,Integer.getInteger("astra.residentSoakSeconds",0)/180)):1;
    private static final ParallelPlantChecks[] lines=new ParallelPlantChecks[LANES/8];
    private static int ticks,round,age;

    public static boolean step(ServerLevel level) {
        if (!Boolean.getBoolean("astra.residentTrial") || !level.getServer().isSameThread())
            throw new IllegalStateException("BusyPlant requires the isolated resident trial server");
        if (round>=ROUNDS) return true;
        // Keep all groups present concurrently, but spread allocation of the
        // fixture pads and teardown over different ticks. No shared forced chunk.
        if (++age<round*3600) return false;
        try {
            ++ticks;
            boolean ready=true;
            for (int i=0;i<lines.length;i++) {
                if (ticks==1+5*i) {
                    lines[i]=new ParallelPlantChecks(level,new BlockPos(184+32*i,245,184));
                    lines[i].open();
                }
                var plant=lines[i];
                if (plant==null) {
                    if (ticks<=5*i) ready=false;
                    continue;
                }
                if (ticks>2450) throw new AssertionError("Plant "+i+" timeout: "+plant.report());
                if (plant.step()) {
                    plant.release();
                    lines[i]=null;
                } else ready=false;
            }
            if (!ready) return false;
            com.mojang.logging.LogUtils.getLogger().info("ALIEN_PLANT_OK elapsed={} released=true delivered={} round={}/{}",
                    ticks,LANES,++round,ROUNDS);
            ticks=0;
            return round>=ROUNDS;
        } catch (RuntimeException | Error failure) {
            for (var plant:lines) if (plant!=null) plant.release();
            throw failure;
        }
    }
}
