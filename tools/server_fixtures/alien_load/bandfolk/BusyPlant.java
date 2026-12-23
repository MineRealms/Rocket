package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Optional dedicated-server drill. Run once on an isolated flat resident-trial server. */
public final class BusyPlant {
    private BusyPlant() {}

    private static ParallelPlantChecks plant;
    private static int ticks;
    private static boolean done;

    public static boolean step(ServerLevel level) {
        if (!Boolean.getBoolean("astra.residentTrial") || !level.getServer().isSameThread())
            throw new IllegalStateException("BusyPlant requires the isolated resident trial server");
        if (done) return true;
        try {
            if (plant==null) {
                plant=new ParallelPlantChecks(level,new BlockPos(184,245,184));
                plant.open();
                com.mojang.logging.LogUtils.getLogger().info("ALIEN_PLANT_BEGIN lanes=8 pos=184,245,184");
            }
            if (++ticks>2200) throw new AssertionError("Busy plant timeout: "+plant.report());
            if (!plant.step()) return false;
            done=true;
        } catch (RuntimeException | Error failure) {
            if (plant!=null) plant.release();
            plant=null;
            throw failure;
        }
        plant.release();
        plant=null;
        com.mojang.logging.LogUtils.getLogger().info("ALIEN_PLANT_OK elapsed={} released=true delivered=8",ticks);
        return true;
    }
}
