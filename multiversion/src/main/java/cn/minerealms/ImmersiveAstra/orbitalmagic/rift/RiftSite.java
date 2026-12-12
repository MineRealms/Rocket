package cn.minerealms.ImmersiveAstra.orbitalmagic.rift;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.List;

/** Deterministic small ruin, separated from other explorers by a void gap. */
final class RiftSite {
    static final List<BlockPos> SEALS=List.of(new BlockPos(-14,1,0),new BlockPos(14,1,0),new BlockPos(0,1,-14));
    private static final BlockPos EXIT=new BlockPos(0,1,8);
    private static final BlockPos SAMPLE=new BlockPos(0,1,-20);
    private static final BlockPos SPAWN=new BlockPos(0,1,10);

    private RiftSite() {}

    static BlockPos center(int slot) { return new BlockPos(512+(slot%64)*96,64,512+(slot/64)*96); }
    static BlockPos spawn(int slot) { return center(slot).offset(SPAWN); }
    static boolean inside(int slot,Player player) {
        BlockPos center=center(slot);
        return Math.abs(player.getX()-center.getX())<=20&&player.getZ()>=center.getZ()-24
                &&player.getZ()<=center.getZ()+16&&player.getY()>=44&&player.getY()<=90;
    }
    static int sealAt(int slot,BlockPos pos) {
        for(int i=0;i<SEALS.size();i++)if(center(slot).offset(SEALS.get(i)).equals(pos))return i;
        return -1;
    }
    static boolean isExit(int slot,BlockPos pos) { return center(slot).offset(EXIT).equals(pos); }
    static boolean isSample(int slot,BlockPos pos) { return center(slot).offset(SAMPLE).equals(pos); }

    static void build(ServerLevel level,int slot) {
        BlockPos site=center(slot);
        platform(level,site,-5,5,-5,5);
        platform(level,site,-2,2,6,12);
        platform(level,site,-17,-6,-1,1);
        platform(level,site,6,17,-1,1);
        platform(level,site,-1,1,-21,-6);
        platform(level,site,-17,-11,-3,3);
        platform(level,site,11,17,-3,3);
        platform(level,site,-3,3,-22,-12);

        arch(level,site,0,6,Blocks.CRYING_OBSIDIAN);
        arch(level,site,0,-10,Blocks.POLISHED_BLACKSTONE_BRICKS);
        shrine(level,site,SEALS.get(0),Blocks.ORANGE_STAINED_GLASS);
        shrine(level,site,SEALS.get(1),Blocks.PURPLE_STAINED_GLASS);
        shrine(level,site,SEALS.get(2),Blocks.CYAN_STAINED_GLASS);
        for(int x:new int[]{-4,4})for(int z:new int[]{-4,4})
            pillar(level,site,x,z,Blocks.CRYING_OBSIDIAN);
        put(level,site.offset(EXIT),OrbitalRift.EXIT.get());
        put(level,site.offset(SAMPLE),OrbitalRift.SAMPLE.get());
        put(level,site.offset(-1,1,-20),Blocks.AMETHYST_BLOCK);
        put(level,site.offset(1,1,-20),Blocks.AMETHYST_BLOCK);
        put(level,site.offset(0,2,-22),Blocks.SEA_LANTERN);
    }

    private static void platform(ServerLevel level,BlockPos site,int minX,int maxX,int minZ,int maxZ) {
        for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++){
            Block floor=(x+z)%7==0?Blocks.POLISHED_BLACKSTONE_BRICKS:Blocks.POLISHED_BLACKSTONE;
            put(level,site.offset(x,0,z),floor);
        }
    }

    private static void shrine(ServerLevel level,BlockPos site,BlockPos seal,Block glass) {
        put(level,site.offset(seal),OrbitalRift.SEAL.get());
        for(int x:new int[]{-1,1}){
            put(level,site.offset(seal.offset(x,0,0)),glass);
            put(level,site.offset(seal.offset(x,-1,0)),Blocks.SEA_LANTERN);
        }
    }

    private static void pillar(ServerLevel level,BlockPos site,int x,int z,Block shell) {
        put(level,site.offset(x,1,z),shell);
        put(level,site.offset(x,2,z),shell);
        put(level,site.offset(x,3,z),Blocks.SEA_LANTERN);
    }

    private static void arch(ServerLevel level,BlockPos site,int x,int z,Block shell) {
        for(int side:new int[]{-2,2})pillar(level,site,x+side,z,shell);
        for(int side=-1;side<=1;side++)put(level,site.offset(x+side,3,z),shell);
        put(level,site.offset(x,4,z),Blocks.CRYING_OBSIDIAN);
    }

    private static void put(ServerLevel level,BlockPos pos,Block block) {
        level.setBlock(pos,block.defaultBlockState(),Block.UPDATE_CLIENTS);
    }
}
