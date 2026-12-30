package cn.minerealms.ImmersiveAstra.expedition;

import java.util.SplittableRandom;
import cn.minerealms.ImmersiveAstra.belt.ruins.RuinLayout;
import cn.minerealms.ImmersiveAstra.belt.ruins.RuinPlatform;
import cn.minerealms.ImmersiveAstra.belt.salvage.Salvage;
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
        var candidates=BeltTiles.chunk(BeltRegions.of(level.getLevel()),level.getSeed(),x,z);
        if(candidates.isEmpty())return false;
        var out = new Slice(level,x,z);
        for (var rock : candidates) {
            if (!BeltRegions.virtual(level.getLevel(),rock)) {
                if (rock.intersects(x,z,x+15,z+15)) out.sculpt(rock);
                out.debris(rock);
            }
            if (rock.site()!=0) out.ruin(rock);
        }
        return out.changed;
    }

    private static final class Slice {
        final WorldGenLevel world;
        final int x0,z0;
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        final java.util.Map<String,net.minecraft.world.level.block.state.BlockState> palette=new java.util.HashMap<>();
        boolean changed;
        Slice(WorldGenLevel world,int x,int z) { this.world=world; x0=x; z0=z; }

        void block(int x,int y,int z,String id) {
            if (x<x0 || x>=x0+16 || z<z0 || z>=z0+16 || y<1 || y>=world.getMaxBuildHeight()-1) return;
            var state = id==null ? Blocks.AIR.defaultBlockState()
                    : palette.computeIfAbsent(id,k->k.startsWith("belt_") ? RuinPlatform.block(k).defaultBlockState()
                            : ExpeditionPlatform.block(k).defaultBlockState());
            world.setBlock(pos.set(x,y,z),state,2);
            changed=true;
        }

        void sculpt(Rock r) {
            int d=r.range();
            // The density test rejects q > 1.6 unconditionally. In every shape
            // q >= (v / (height*r))^2, including the two lobes.
            int dy=Math.min(d,(int)Math.ceil(1.265*r.height()*r.r()));
            for(int x=x0;x<x0+16;x++) for(int z=z0;z<z0+16;z++) {
                int u=x-r.x(), w=z-r.z();
                if(Math.abs(u)>d || Math.abs(w)>d) continue;
                for(int v=-dy;v<=dy;v++) {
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
                if (r.site()!=NONE && cz>r.z() && Math.abs(cx-r.x())<35+rad) continue;
                if (r.site()==VAULT && Math.abs(cz-r.z())<6+rad) continue;
                debris(cx,cy,cz,rad,r.type());
            }
            for (var chip : arc(r)) debris(chip.x(),chip.y(),chip.z(),chip.radius(),chip.type());
        }

        void debris(int cx,int cy,int cz,int rad,int type) {
            if(cx+rad<x0 || cx-rad>=x0+16 || cz+rad<z0 || cz-rad>=z0+16) return;
            int loX=Math.max(x0-cx,-rad), hiX=Math.min(x0+15-cx,rad);
            int loZ=Math.max(z0-cz,-rad), hiZ=Math.min(z0+15-cz,rad);
            for(int x=loX;x<=hiX;x++) for(int z=loZ;z<=hiZ;z++) {
                int sq=rad*rad-x*x-z*z;
                if(sq<0) continue;
                int h=(int)Math.sqrt(sq*.5);
                for(int y=-h;y<=h;y++) block(cx+x,cy+y,cz+z,ROCK[type]);
            }
        }

        void ruin(Rock r) {
            int extent = r.site()==VAULT ? r.range():30;
            if (x0<=r.x()+extent && x0+15>=r.x()-extent && z0<=r.z()+r.range()+7 && z0+15>=r.z()-21) {
                for(int x=x0;x<=x0+15;x++) for(int z=z0;z<=z0+15;z++) {
                    int px=x,pz=z;
                    RuinLayout.write(r,x-r.x(),z-r.z(),(y,t)->block(px,r.y()+y,pz,t));
                }
            }
            if (RuinLayout.dock(r.site())) pallet(r,-1);
            if (RuinLayout.doubleDock(r)) pallet(r,1);
        }

        void pallet(Rock r,int side) {
            int px=r.x()+RuinLayout.palletX(r,side), pz=r.z()+RuinLayout.palletZ(r);
            if ((px & ~15)!=x0 || (pz & ~15)!=z0) return;
            boolean workshop=RuinLayout.workshop(r,side);
            int d=workshop?3:2;
            for(int dx=-d;dx<=d;dx++) for(int dz=-d;dz<=d;dz++) for(int dy=0;dy<=d+1;dy++) {
                var state=workshop?Salvage.workshop(dx,dy,dz):Salvage.pallet(dx,dy,dz);
                if(state!=null) world.setBlock(pos.set(px+dx,r.y()+RuinLayout.PALLET_Y+dy,pz+dz),state,2);
            }
            changed=true;
        }
    }
}
