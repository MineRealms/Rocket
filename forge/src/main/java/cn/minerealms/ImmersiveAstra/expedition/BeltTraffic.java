package cn.minerealms.ImmersiveAstra.expedition;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Short local scenes only. No terrain preloading, inventory, or saved display entities. */
final class BeltTraffic {
    private BeltTraffic() {}
    private static final Map<MinecraftServer,List<Pass>> passes=new WeakHashMap<>();
    private record Pass(Hull hull, Vec3 base, long birth) {}
    static void clear(MinecraftServer server) { passes.remove(server); }

    static void approach(ServerLevel level, BlockPos at, boolean pirate) {
        if (pirate) return; // Actual crewed skiffs are handled by BeltEncounters.
        var server=level.getServer();
        var queue=passes.computeIfAbsent(server,k->new ArrayList<>());
        if(queue.size()>=24) return;
        var base=Vec3.atBottomCenterOf(at);
        if(queue.stream().anyMatch(f->f.hull.level()==level && f.base.distanceToSqr(base)<100)) return;
        var hull=new Hull(level);
        hull.setPos(base.add(new Vec3(0,16,0)));
        if(level.addFreshEntity(hull)) queue.add(new Pass(hull,base,level.getGameTime()));
    }

    static void tick(MinecraftServer server) {
        cn.minerealms.ImmersiveAstra.belt.life.BeltEncounters.tick(server);
        var queue=passes.get(server);
        if(queue==null) return;
        queue.removeIf(pass->{
            var hull=pass.hull;
            var world=(ServerLevel)hull.level();
            int age=(int)(world.getGameTime()-pass.birth);
            if(hull.isRemoved()) return true;
            if(age<0 || age>=240) {hull.discard();return true;}
            if(age%2!=0) return false;
            double t=Math.max(0,1.0-age/70.0);
            double u=Math.max(0,(age-150)/90.0);
            Vec3 target=pass.base.add(0,16*t*t+30*u*u,0).add(8*u*u,0,0);
            if(!world.hasChunkAt(BlockPos.containing(target))) {hull.discard();return true;}
            hull.setPos(target);
            if((u>0 || t>0) && age%4==0)
                world.sendParticles(ParticleTypes.END_ROD,target.x,target.y,target.z,5,.45,.2,.45,.04);
            return false;
        });
    }

    private static ListTag vec(float... numbers) {
        var list=new ListTag();
        for(float n:numbers) list.add(FloatTag.valueOf(n));
        return list;
    }
    private static final class Hull extends Display.BlockDisplay {
        Hull(ServerLevel level) {
            super(EntityType.BLOCK_DISPLAY,level);
            float scale=3;
            var tag=new CompoundTag();
            var pose=new CompoundTag();
            pose.put("translation",vec(-scale/2,0,-scale/2));
            pose.put("scale",vec(scale,scale,scale));
            pose.put("left_rotation",vec(0,0,0,1));
            pose.put("right_rotation",vec(0,0,0,1));
            tag.put("transformation",pose);
            tag.putFloat("width",12);tag.putFloat("height",8);
            tag.putInt("teleport_duration",2);
            tag.put("block_state",NbtUtils.writeBlockState(
                    ExpeditionPlatform.block("transfer_pod").defaultBlockState()));
            readAdditionalSaveData(tag);
        }
        @Override public boolean shouldBeSaved() {return false;}
    }
}
