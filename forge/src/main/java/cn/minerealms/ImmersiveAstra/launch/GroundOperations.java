package cn.minerealms.ImmersiveAstra.launch;

import cn.minerealms.ImmersiveAstra.rocket.LaunchPadEntity;
import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import java.util.*;

/** Optional GT host boundary; flight and collision code never resolve GT classes. */
public final class GroundOperations {
    public interface Site {
        UUID siteId();
        boolean commissioned();
        LaunchPadEntity pad();
        boolean requestLaunch(RocketEntity rocket);
        void action(int action);
    }
    private static final Map<Level,Map<BlockPos,Site>> SITES=new WeakHashMap<>();
    private GroundOperations() {}
    public static synchronized void register(Level level,BlockPos pos,Site site) {
        SITES.computeIfAbsent(level,k->new HashMap<>()).put(pos.immutable(),site);
    }
    public static synchronized void remove(Level level,BlockPos pos,Site site) {
        var sites=SITES.get(level);if(sites!=null)sites.remove(pos,site);
    }
    public static synchronized Site get(Level level,BlockPos pos) {
        var sites=SITES.get(level);return sites==null?null:sites.get(pos);
    }
}
