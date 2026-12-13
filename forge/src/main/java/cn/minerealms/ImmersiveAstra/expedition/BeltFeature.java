package cn.minerealms.ImmersiveAstra.expedition;

import java.util.SplittableRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

import static cn.minerealms.ImmersiveAstra.expedition.BeltField.*;

/** A placed feature per chunk. Every test is local to this chunk, even for a 192 m asteroid. */
public final class BeltFeature extends Feature<NoneFeatureConfiguration> {
    private static final String[] ROCK = {"carbon_crust","silicate_crust","meteoric_iron","frost_breccia","void_breccia"};
    private static final String[] LENS = {"carbon_seam","olivine_seam","nickel_seam","ice_seam","resonant_seam"};

    public BeltFeature() { super(NoneFeatureConfiguration.CODEC); }

    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        if (!level.getLevel().dimension().equals(Expeditions.BELT)) return false;
        int x = context.origin().getX() & ~15, z = context.origin().getZ() & ~15;
        var out = new Slice(level,x,z);
        for (var rock : nearby(level.getSeed(),x+8,z+8,8)) {
            if (rock.intersects(x,z,x+15,z+15)) {
                out.sculpt(rock);
                if (rock.site()!=0) out.ruin(rock);
            }
            out.debris(rock);
        }
        return out.changed;
    }

    private static final class Slice {
        final WorldGenLevel world;
        final int x0,z0;
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean changed;
        Slice(WorldGenLevel world,int x,int z) { this.world=world; x0=x; z0=z; }

        void block(int x,int y,int z,String id) {
            if (x<x0 || x>=x0+16 || z<z0 || z>=z0+16 || y<1 || y>254) return;
            var state = id==null ? Blocks.AIR.defaultBlockState() : ExpeditionPlatform.block(id).defaultBlockState();
            world.setBlock(pos.set(x,y,z),state,2);
            changed=true;
        }

        void sculpt(Rock r) {
            int d=r.range();
            for(int x=x0;x<x0+16;x++) for(int z=z0;z<z0+16;z++) {
                int u=x-r.x(), w=z-r.z();
                if(Math.abs(u)>d || Math.abs(w)>d) continue;
                for(int v=-d;v<=d;v++) {
                    double q=r.density(u,v,w);
                    if(q>0) continue;
                    if(r.r()>32 && q<-.42 && Math.abs(v+Math.sin(w*.12)*5)<3 && Math.abs(u-w/3)<5) continue;
                    long lens=mix(r.key() ^ (Math.floorDiv(u,5)*75617L) ^ (Math.floorDiv(v,3)*104729L) ^ Math.floorDiv(w,4));
                    boolean ore = (lens & 127) < (r.type()==ANOMALY ? 1 : 3) && q<-.04;
                    block(x,r.y()+v,z,ore ? LENS[r.type()] : ROCK[r.type()]);
                }
            }
        }

        void debris(Rock r) {
            var random=new SplittableRandom(r.key());
            int n=random.nextInt(4);
            for(int i=0;i<n;i++) {
                int d=r.range()+random.nextInt(10,38);
                double a=random.nextDouble()*Math.PI*2;
                int cx=r.x()+(int)(d*Math.sin(a)), cz=r.z()+(int)(d*Math.cos(a)), cy=r.y()+random.nextInt(-17,18);
                int rad=random.nextInt(1,7);
                if(cx+rad<x0 || cx-rad>=x0+16 || cz+rad<z0 || cz-rad>=z0+16) continue;
                for(int x=-rad;x<=rad;x++) for(int z=-rad;z<=rad;z++) for(int y=-rad;y<=rad;y++)
                    if(x*x+2*y*y+z*z<=rad*rad) block(cx+x,cy+y,cz+z,ROCK[r.type()]);
            }
        }

        // Local room coordinates. The entrance tunnel always intersects the outside of the rock.
        void ruin(Rock r) {
            int h=r.y(), sx=r.x(), sz=r.z();
            boolean deep=r.site()==VAULT || r.site()==MINE;
            for(int x=x0;x<x0+16;x++) for(int z=z0;z<z0+16;z++) {
                int u=x-sx,w=z-sz, a=Math.abs(u), b=Math.abs(w);
                boolean hall=a<=8 && b<=7;
                boolean tunnel=a<=2 && w>=7 && w<=r.range();
                if(!hall && !tunnel) continue;
                for(int y=-1;y<=6;y++) {
                    String id=null;
                    if(y==-1) id=(a==2 && w%4==0) ? "relay_strip":"salvage_deck";
                    else if(hall && (a==8 || b==7 || y==6) && !(tunnel && a<2 && y<4))
                        id = (y==4 && (u+w)%3==0) ? "relay_strip":"salvage_bulkhead";
                    else if(tunnel && (a==2 || y==5) && w%6==0) id="salvage_bulkhead";
                    if (hall && a==6 && b==5) id="salvage_rib";
                    if (u==0 && w==-5 && y==0) id="survey_cache";
                    if (u==0 && w==5 && y==0) id="relay_console";
                    if (a==4 && w==-4 && y==0) id="relay_strip";
                    if (r.site()==LAB && a==4 && b==3 && y<4 && y>=0) id="void_breccia";
                    if (r.site()==RAIDERS && a<3 && w==-1 && y==0) id=a==0?"corsair_skiff":"salvage_deck";
                    if (deep && u>=3 && u<=5 && b<=1 && y==-1) id=null;
                    block(x,h+y,z,id);
                }
                if(deep && hall) for(int y=-9;y<-1;y++) {
                    String id = (y==-9 || a==8 || b==7) ? "salvage_bulkhead":null;
                    if(y==-8 && u==-5 && w==-4) id="survey_cache";
                    if(y==-8 && a==6 && w==3) id="relay_strip";
                    if(a==0 && w<5 && w!=-3 && y<-3) id="salvage_rib";
                    if(a==7 && y==-6 && b<4) id=LENS[r.type()];
                    block(x,h+y,z,id);
                }
            }
        }
    }
}
