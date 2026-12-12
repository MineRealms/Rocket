package cn.minerealms.ImmersiveAstra.frontier.orbit;

import static cn.minerealms.ImmersiveAstra.frontier.orbit.OrbitalSalvage.*;

import cn.minerealms.ImmersiveAstra.civilization.Civilization;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;

/** Positive Z is aft, clear of the negative-Z dock approach and service berths. */
final class DerelictStation {
    static final BlockPos PORT = new BlockPos(-7, 1, 19);
    static final BlockPos STARBOARD = new BlockPos(23, 1, 19);
    static final BlockPos PAD = new BlockPos(8, 2, 23);
    private static final int[][] ZONES = {{7,0,9,8}, {-10,9,26,28}};

    private DerelictStation() {}

    static Map<BlockPos,Block> plan(BlockPos anchor) {
        var blocks = new LinkedHashMap<BlockPos,Block>();
        Block hull = HULL.get(), guide = TREAD.get(), array = ARRAY.get();
        // Guide rail to the south edge of the existing dock, then a split barrel vault.
        for (int z=0; z<=22; z++) for (int x=7; x<=9; x++)
            blocks.put(anchor.offset(x,0,z), x==8 ? guide : hull);
        for (int z=9; z<=27; z++) {
            int half = z<12 || z>24 ? 3 : 6;
            for (int x=-half; x<=half; x++) {
                if (z>23 && x>=2 && (x+2*z)%4==0) continue;
                blocks.putIfAbsent(anchor.offset(x+8,0,z), hull);
                if (z==9 || z==13 || z==17 || z==21 || z==25 || z==27) {
                    int roof = Math.min(6, half+4-Math.abs(x));
                    if (z!=21 || x<1) blocks.put(anchor.offset(x+8,roof,z), Math.abs(x)==1 ? guide : hull);
                    if (Math.abs(x)==half && (z!=21 || x<0)) for (int y=1; y<roof; y++)
                        blocks.put(anchor.offset(x+8,y,z), y==3 ? guide : hull);
                } else if (z<=20 && Math.abs(x)<=2) blocks.put(anchor.offset(x+8,6,z), hull);
            }
            if (z<18 || z>20) for (int side : new int[] {-1,1})
                blocks.put(anchor.offset(8+side*half,1,z), hull);
        }
        // A broken aft dome, raised service cradle and twin shielded instrument banks.
        for (int x=5; x<=11; x++) for (int y=1; y<=3; y++) if (x+y<13)
            blocks.put(anchor.offset(x,y,27), y==2 ? array : hull);
        for (int x=7; x<=9; x++) for (int z=23; z<=24; z++)
            blocks.put(anchor.offset(x,1,z), x==8 ? guide : hull);
        for (int side : new int[]{-1,1}) {
            for (int z=14; z<=16; z++) {
                blocks.put(anchor.offset(8+side*4,1,z), array);
                blocks.put(anchor.offset(8+side*5,2,z), hull);
            }
            for (int i=0; i<=14; i++) for (int z=18; z<=20; z++)
                blocks.put(anchor.offset(8+side*i,0,z), z==19 ? guide : hull);
        }
        // Inclined, clipped PV wing on port, ripped open cargo ring to starboard.
        for (int x=-10; x<=-4; x++) for (int z=12; z<=26; z++) {
            if (z>=18 && z<=20) {
                blocks.putIfAbsent(anchor.offset(x,0,z), hull);
            } else if (x+z>3 && z-x<35 && !(x>-6 && z>23)) {
                blocks.put(anchor.offset(x,(x+10)/3,z), x==-7 || z%6==0 ? hull : array);
            }
        }
        for (int x=20; x<=26; x++) for (int z=15; z<=23; z++) {
            blocks.putIfAbsent(anchor.offset(x,0,z), hull);
            if (z==15 || z==23) for (int y=1; y<=3; y++) {
                if (x+y<28 || z==15) blocks.put(anchor.offset(x,y,z), y==2 ? guide : hull);
            }
            if (x==21 || x==25) blocks.put(anchor.offset(x,4,z), hull);
            if (x==26 && z<21) blocks.put(anchor.offset(x,1,z), hull);
        }
        blocks.put(anchor.offset(PORT), RELAY.get());
        blocks.put(anchor.offset(STARBOARD), RELAY.get());
        return blocks;
    }

    private static boolean clear(ServerLevel level, Player player, BlockPos anchor) {
        for (int[] area : ZONES) {
            var min = anchor.offset(area[0],0,area[1]);
            var max = anchor.offset(area[2],6,area[3]);
            for (BlockPos pos : BlockPos.betweenClosed(min,max)) {
                if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)
                        || !level.isEmptyBlock(pos) || !level.mayInteract(player,pos)) return false;
            }
            if (!level.getEntities((Entity)null,new AABB(min,max.offset(1,1,1))).isEmpty()) return false;
        }
        return true;
    }

    static boolean dock(ServerLevel level, Player player, BlockPos anchor, UUID station, SalvageData data) {
        if (data.find(station)!=null || !clear(level,player,anchor)) return false;
        var drone = Civilization.MENDER.get().create(level);
        var guard = Civilization.SENTRY.get().create(level);
        var jelly = JELLY.get().create(level);
        if (drone==null || guard==null || jelly==null) return false;
        place(drone, station, anchor.offset(PAD));
        drone.setNoAi(true);
        drone.setGlowingTag(true);
        drone.setCustomName(label("idle"));
        place(guard,station,anchor.offset(8,1,15));
        guard.setCustomName(label("guard"));
        place(jelly,station,anchor.offset(22,1,18));

        var snapshots = new ArrayList<BlockSnapshot>();
        var spawned = new ArrayList<Mob>();
        boolean complete = false;
        try {
            for (var cell : plan(anchor).entrySet()) {
                BlockPos pos = cell.getKey();
                if (!level.isEmptyBlock(pos)) return false;
                snapshots.add(BlockSnapshot.create(level.dimension(),level,pos));
                if (!level.setBlock(pos,cell.getValue().defaultBlockState(),Block.UPDATE_CLIENTS)) return false;
            }
            if (ForgeEventFactory.onMultiBlockPlace(player,snapshots,Direction.UP)) return false;
            for (var mob : List.<Mob>of(drone,guard,jelly)) {
                if (!level.addFreshEntity(mob)) return false;
                spawned.add(mob);
            }
            complete = data.dock(station, drone.getUUID());
            return complete;
        } finally {
            if (!complete) {
                spawned.forEach(Entity::discard);
                for (int i=snapshots.size()-1; i>=0; i--) snapshots.get(i).restore(true,false);
            }
        }
    }

    private static void place(Mob mob, UUID station, BlockPos pos) {
        mob.setPersistenceRequired();
        mob.moveTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5,180,0);
        mob.getPersistentData().putUUID(STATION,station);
        mob.getPersistentData().putLong(HOME,pos.asLong());
    }
}
