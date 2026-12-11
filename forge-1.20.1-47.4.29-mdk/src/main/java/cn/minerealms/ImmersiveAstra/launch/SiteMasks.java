package cn.minerealms.ImmersiveAstra.launch;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Tracks where a ready foundation mesh replaces the visible steel shell. */
@Mod.EventBusSubscriber(modid=ExampleMod.MODID)
public final class SiteMasks {
    private record Site(UUID id,BlockPos corner,Direction front,Block casing,cn.minerealms.ImmersiveAstra.hv.HvVehicle hv) {
        boolean contains(BlockPos pos) {
            int dx=pos.getX()-corner.getX(),dz=pos.getZ()-corner.getZ(),y=pos.getY()-corner.getY();
            Direction right=front.getClockWise(),back=front.getOpposite();
            int x=dx*right.getStepX()+dz*right.getStepZ(),z=dx*back.getStepX()+dz*back.getStepZ();
            if(hv!=null){var layout=cn.minerealms.ImmersiveAstra.hv.gt.HvLayout.pad(hv);return x>=0&&x<layout.width()&&z>=0&&z<layout.depth()&&y>=0&&y<layout.height()&&layout.symbol(x,y,z)=='C';}
            return x>=0&&x<64&&z>=0&&z<56&&y>=0&&y<8&&FoundationLayout.symbolAt(x,y,z)=='C';
        }
    }
    private static final Map<Level,Map<UUID,Site>> SITES=Collections.synchronizedMap(new WeakHashMap<>());
    // Meshing views are not Level instances. Positions map to immutable snapshots per dimension view.
    private static volatile Level clientLevel;
    private SiteMasks() {}
    public static void clientLevel(Level level) { clientLevel=level; }
    private static Map<UUID,Site> sites(Level level) {
        synchronized(SITES) { return SITES.computeIfAbsent(level,k->new ConcurrentHashMap<>()); }
    }
    public static boolean hidden(BlockGetter view,BlockPos pos,BlockState state) {
        Level level=view instanceof Level l?l:clientLevel;
        if(level==null) return false;
        for(Site site:sites(level).values()) if(state.getBlock()==site.casing&&site.contains(pos)) return true;
        return false;
    }
    public static boolean covers(BlockGetter view, BlockPos pos) {
        Level level = view instanceof Level real ? real : clientLevel;
        if (level == null) return false;
        for (var site : sites(level).values()) if (site.contains(pos)) return true;
        return false;
    }

    public static boolean activate(Level level,UUID id,BlockPos corner,Direction front) {
        if(level.isClientSide)clientLevel=level;
        Site value=new Site(id,corner.immutable(),front,level.getBlockState(corner).getBlock(),null);
        Site previous=sites(level).put(id,value);
        return !value.equals(previous);
    }
    public static boolean activateHv(Level level,UUID id,BlockPos center,Direction front,cn.minerealms.ImmersiveAstra.hv.HvVehicle vehicle){
        if(level.isClientSide)clientLevel=level;
        var layout=cn.minerealms.ImmersiveAstra.hv.gt.HvLayout.pad(vehicle);
        BlockPos corner=center.relative(front.getClockWise(),-layout.width()/2).relative(front.getOpposite(),-layout.depth()/2);
        Site value=new Site(id,corner,front,level.getBlockState(corner).getBlock(),vehicle);
        return !value.equals(sites(level).put(id,value));
    }
    public static boolean remove(Level level,UUID id) { return sites(level).remove(id)!=null; }
    public static BlockPos corner(BlockPos controller,Direction front) {
        return controller.relative(front.getClockWise(),-31).below(6);
    }
    public static Vec local(BlockPos corner,Direction front,BlockPos pos) {
        Direction right=front.getClockWise(),back=front.getOpposite();
        int dx=pos.getX()-corner.getX(),dz=pos.getZ()-corner.getZ();
        return new Vec(dx*right.getStepX()+dz*right.getStepZ(),pos.getY()-corner.getY(),dx*back.getStepX()+dz*back.getStepZ());
    }
    public record Vec(int x,int y,int z) {}
    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        synchronized(SITES) { SITES.remove(event.getLevel()); }
        if(clientLevel==event.getLevel()) clientLevel=null;
    }
}
