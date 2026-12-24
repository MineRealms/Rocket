package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/** Bounded travel estimates, not visibility into a destination's inventory.
 * New evidence may change a route. Revalidation at the actual dock is mandatory. */
final class DockRoute {
    private DockRoute() {}

    static int oxygenSeconds(double outward,double onward,double back,int waitTicks) {
        return 20+(int)Math.ceil((outward+onward+back)/2.5+Math.max(0,waitTicks)/20.0);
    }

    private static BlockPos middle(BlockPos a,BlockPos b) {
        return new BlockPos((a.getX()+b.getX())>>1,(a.getY()+b.getY())>>1,(a.getZ()+b.getZ())>>1);
    }

    // Unknown intermediate chunks are never acquired for an estimate. Existing
    // route and point-of-use checks are still responsible for executing a leg.
    static boolean safe(ServerLevel level,HandEntity h,BlockPos at,BlockPos delivery,int waiting) {
        if (level.dimension().equals(Level.OVERWORLD) || !net.minecraftforge.fml.ModList.get().isLoaded("immersiveastra"))
            return true;
        var start=h.blockPosition();
        var drop=delivery==null?start:delivery;
        if (Response.safe(level,start.above(),null) && Response.safe(level,at.above(),null)
                && Response.safe(level,drop.above(),null) && Response.safe(level,middle(start,at).above(),null)
                && Response.safe(level,middle(at,drop).above(),null) && Response.safe(level,middle(start,drop).above(),null))
            return true;
        var suit=CrewSpace.call("suit",level,start,h,h.commander());
        return suit.getBoolean("Protected") && suit.getInt("Seconds")>=oxygenSeconds(Math.sqrt(start.distSqr(at)),
                Math.sqrt(at.distSqr(drop)),Math.sqrt(drop.distSqr(start)),waiting);
    }

    static double cost(ServerLevel level,HandEntity h,BlockPos at,BlockPos drop,int waiting) {
        double walk=Math.sqrt(at.distToCenterSqr(h.position()));
        double onward=drop==null?0:Math.sqrt(at.distSqr(drop));
        return walk+onward*.7+waiting*.23+Math.abs(at.getY()-h.getY())*.5
                +(walk<2.75 && HandStorage.inReach(level,h,at)?0:h.mind.lessons.routeCost(h.blockPosition(),at));
    }

    static double inspection(ServerLevel level,HandEntity h,BlockPos at,BlockPos drop) {
        if (!level.hasChunkAt(at) || !CrewSpace.mayUse(level,at,h.commander()) || h.brain.routeDeferred(at))
            return Double.POSITIVE_INFINITY;
        int waiting=HandJobs.delay(level,at,h);
        return safe(level,h,at,drop,waiting)?cost(level,h,at,drop,waiting):Double.POSITIVE_INFINITY;
    }
}
