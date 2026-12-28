package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.belt.salvage.SalvagePlatform;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import java.lang.reflect.Method;
import java.util.function.Supplier;

/** Both Pollution ports already emit at GT mufflers. Never add the same emissions here. */
final class PollutionBridge {
    private static final PollutionBridge INSTANCE = new PollutionBridge();
    private Method read, scrub;
    private Supplier<?> enabled;
    private boolean broken;
    private PollutionBridge() {
        if(!SalvagePlatform.loaded("pollution"))return;
        try {
            Class<?> type=Class.forName("meowmel.pollution.api.pollution.PollutionEngine");
            read=type.getMethod("get",ServerLevel.class,BlockPos.class);
            scrub=type.getMethod("scrub",ServerLevel.class,BlockPos.class,double.class);
            enabled=(Supplier<?>)Class.forName("meowmel.pollution.PollutionConfig").getField("ENABLE_POLLUTION").get(null);
        } catch(ReflectiveOperationException|LinkageError|RuntimeException problem) { disable(problem); }
    }
    private void disable(Throwable problem) {
        broken=true;
        LogUtils.getLogger().warn("IA: Pollution API unavailable, using local industrial emissions",problem);
    }
    static double sample(ServerLevel level,BlockPos pos) {return INSTANCE.exchange(level,pos,0);}
    static double scrub(ServerLevel level,BlockPos pos,double units) {return INSTANCE.exchange(level,pos,units);}
    private double exchange(ServerLevel level, BlockPos pos, double amount) {
        if(broken||read==null)return -1;
        try {
            if(!Boolean.TRUE.equals(enabled.get()))return -1;
            Object value=amount>0?scrub.invoke(null,level,pos,amount):read.invoke(null,level,pos);
            return ((Number)value).doubleValue();
        } catch(ReflectiveOperationException|LinkageError|RuntimeException problem) {
            disable(problem);
            return -1;
        }
    }
}