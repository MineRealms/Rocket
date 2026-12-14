package cn.minerealms.ImmersiveAstra.expedition;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

/** Pure world-space sampling. No chunk lookups or shared noise state. */
public final class BeltField {
    public static final int CELL = 256, REACH = 166, CLEARANCE = 96;
    public static final int CARBON = 0, STONE = 1, METAL = 2, ICE = 3, ANOMALY = 4;
    public static final int NONE = 0, RELAY = 1, MINE = 2, VAULT = 3, RAIDERS = 4, LAB = 5;
    private BeltField() {}

    public record Rock(int x, int y, int z, int r, int type, int shape, int site,
                       long key, double cos, double sin, double height, double width) {
        public int range() { return r + r / 6 + 4; }

        /** Negative inside. Clip noise near a structure so the corridor stays connected. */
        public double density(int u, int v, int w) {
            double a = (cos * u + sin * w) / r, b = v / (height * r),
                    c = (-sin * u + cos * w) / (width * r);
            double q = a*a + b*b + c*c;
            if (shape == 2) {
                double left = a + .34, right = a - .48;
                q = Math.min((left*left + b*b + c*c) / .48, (right*right + b*b + c*c) / .32);
            }
            if (shape == 3) q = Math.max(q, (Math.abs(a + b*.53 - c*.4) - .73) * 3 + 1);
            if (q > 1.6 || q < .44) return q - 1;
            double rib = Math.sin(a*6 + c*3 + (key & 31)) * Math.cos(b*5 - c*6);
            double crater = (a-.30)*(a-.30) + (b-.92)*(b-.92) + (c+.17)*(c+.17);
            return q - 1 + rib*.105 + Math.max(0, .14 - crater)*2
                    + ((mix(key ^ u*741103L ^ v*7919L ^ w*9973L) & 255)-128)*.00042;
        }

        public boolean intersects(int minX, int minZ, int maxX, int maxZ) {
            int d = range();
            return x + d >= minX && x - d <= maxX && z + d >= minZ && z - d <= maxZ;
        }
    }

    static long mix(long x) {
        x = (x ^ (x >>> 30)) * 0xbf58476d1ce4e5b9L;
        x = (x ^ (x >>> 27)) * 0x94d049bb133111ebL;
        return x ^ (x >>> 31);
    }

    private static Rock candidate(long seed, int i, int j) {
        long key = mix(mix(seed ^ 0x415354524142454cL) ^ ((long)i << 32) ^ (j & 0xffffffffL));
        var random = new SplittableRandom(key);
        // A known relay, a neighbouring mine and a salvage encounter for the first expedition.
        if (j == 0 && i >= -1 && i <= 1)
            return new Rock(i*CELL, 124, 0, i == 0 ? 46 : 52, i+1, 0,
                    i == 0 ? RELAY : i < 0 ? MINE : RAIDERS, key, 1, 0, .8, .9);
        if (random.nextInt(4) != 0) return null;
        int p = random.nextInt(100);
        int r = p < 45 ? random.nextInt(9,20) : p < 80 ? random.nextInt(20,40)
                : p < 96 ? random.nextInt(40,64) : random.nextInt(64,97);
        int material = random.nextInt(100);
        int type = material < 40 ? CARBON : material < 74 ? STONE : material < 87 ? METAL : material < 97 ? ICE : ANOMALY;
        int form = random.nextInt(100);
        int shape = form < 40 ? 0 : form < 75 ? 1 : form < 90 ? 2 : 3;
        int site = r >= 40 && random.nextInt(10) < 3 ? (type == ANOMALY ? LAB : random.nextInt(1,6)) : 0;
        double angle = random.nextDouble()*Math.PI;
        return new Rock(i*CELL+random.nextInt(-76,77), random.nextInt(r+22,235-r),
                j*CELL+random.nextInt(-76,77), r, type, shape, site, key,
                Math.cos(angle), Math.sin(angle), shape == 0 ? .94 : random.nextDouble(.55,.88),
                shape == 0 ? .97 : random.nextDouble(.62,.90));
    }

    private static Rock original(long seed, int i, int j) {
        var a = candidate(seed,i,j);
        if (a == null || j == 0 && Math.abs(i) <= 1) return a;
        for (int di=-1;di<=1;di++) for (int dj=-1;dj<=1;dj++) {
            if (di==0 && dj==0) continue;
            var b = candidate(seed,i+di,j+dj);
            if (b == null || (j+dj != 0 || Math.abs(i+di)>1) && b.key > a.key) continue;
            int d = a.range()+b.range()+CLEARANCE;
            if (square(a.x-b.x) + square(a.z-b.z) < d*d) return null;
        }
        return a;
    }

    public static final int HEIGHT=512;
    public static final int LARGE=40;
    private static final int NORMAL_GAP=320, LARGE_GAP=1800;
    public static final Layout NEW=new Layout(Set.of());
    public static final Layout LEGACY=new Layout(Set.of(Long.MIN_VALUE));

    /** Freeze the original field within reach of old region files, including cross-edge debris. */
    public record Layout(Set<Long> oldRegions) {
        public Layout {oldRegions=Set.copyOf(oldRegions);}
        public static long region(int x,int z){return ((long)x<<32) | (z&0xffffffffL);}
        boolean frozen(int i,int j){
            if(oldRegions.isEmpty())return false;
            if(oldRegions.contains(Long.MIN_VALUE))return true;
            int span=REACH+76;
            for(int x=(i*CELL-span)>>9;x<=(i*CELL+span)>>9;x++)
                for(int z=(j*CELL-span)>>9;z<=(j*CELL+span)>>9;z++)
                    if(oldRegions.contains(region(x,z)))return true;
            return false;
        }
        private Rock sparse(long seed,int i,int j){
            var a=original(seed,i,j);
            if(a==null||starter(i,j)||frozen(i,j))return a;
            var rng=new SplittableRandom(mix(a.key^0x3342414e4453L));
            if(rng.nextInt(100)>=(a.r>=LARGE?23:45))return null;
            int pad=Math.max(32,a.range()+7);
            int y=rng.nextInt(pad,HEIGHT-pad);
            return new Rock(a.x,y,a.z,a.r,a.type,a.shape,a.site,a.key,a.cos,a.sin,a.height,a.width);
        }
        private static boolean starter(int i,int j){return j==0&&Math.abs(i)<=1;}
        public Rock at(long seed,int i,int j){
            var a=sparse(seed,i,j);
            if(a==null||starter(i,j)||frozen(i,j))return a;
            int reach=a.r>=LARGE?(LARGE_GAP+152)/CELL:1;
            for(int dx=-reach;dx<=reach;dx++)for(int dz=-reach;dz<=reach;dz++){
                if(dx==0&&dz==0)continue;
                int x=i+dx,z=j+dz;
                // Cheap first pass before clearance tests in the wider large-object neighbourhood.
                var b=candidate(seed,x,z);
                if(b==null)continue;
                int gap=a.r>=LARGE&&b.r>=LARGE?LARGE_GAP:NORMAL_GAP;
                int horizontal=square(a.x-b.x)+square(a.z-b.z);
                if(horizontal>=gap*gap)continue;
                if(!starter(x,z)&&!frozen(x,z)&&Long.compareUnsigned(a.key,b.key)<0)continue;
                b=sparse(seed,x,z);
                if(b!=null&&horizontal+square(a.y-b.y)<gap*gap)return null;
            }
            return a;
        }
        public List<Rock> nearby(long seed,int x,int z,int distance){
            return sample(this,seed,x,z,distance);
        }
    }

    public static Rock rock(long seed, int i,int j){return NEW.at(seed,i,j);}

    private static int square(int v) { return v*v; }

    /** The old candidate stream never changes. Secondary debris has a separate seed so
     *  upgrading a world cannot move a landing pad, seam or survey marker. */
    public record Chip(int x, int y, int z, int radius, int type) {}

    public static List<Chip> arc(Rock rock) {
        int radius = rock.range();
        var rand = new SplittableRandom(mix(rock.key() ^ 0x535749524cL));
        int count = 5 + rand.nextInt(6) + (rock.r() >> 4);
        var chips = new ArrayList<Chip>(count + 1);
        double first = rand.nextDouble(-Math.PI, Math.PI);
        double tilt = rand.nextDouble(-.21, .21);
        double drift = rand.nextDouble(.65, 1.75) / count;
        // Keep the entry corridor and departure approach clear even on the western mine.
        for (int i = 0; i < count; i++) {
            double angle = first + i * drift + rand.nextDouble(-.025, .025);
            int d = radius + 17 + rand.nextInt(17);
            int size = rand.nextInt(1, 4);
            if (i == 0 && rock.r() >= 64 && rand.nextInt(3) == 0) size = 8 + rand.nextInt(4);
            int x = (int) Math.round(Math.cos(angle) * d);
            int z = (int) Math.round(Math.sin(angle) * d);
            int y = (int) Math.round(tilt * x) + rand.nextInt(-3, 4);
            if (rock.site() != NONE && z > 0 && Math.abs(x) < 35 + size) continue;
            if (rock.site() == VAULT && Math.abs(z) < 6 + size) continue;
            // Smaller chips have no high-value ore. Exposed ice is mixed with a dark rind.
            int type = rock.type() == ICE && rand.nextBoolean() ? CARBON : rock.type();
            chips.add(new Chip(rock.x() + x, rock.y() + y, rock.z() + z, size, type));
        }
        return chips;
    }

    public static List<Rock> nearby(long seed, int x, int z, int distance) {
        return NEW.nearby(seed,x,z,distance);
    }

    private static List<Rock> sample(Layout layout,long seed,int x,int z,int distance) {
        var rocks = new ArrayList<Rock>();
        int margin = distance + REACH + 76;
        for(int i=Math.floorDiv(x-margin,CELL);i<=Math.floorDiv(x+margin,CELL);i++)
            for(int j=Math.floorDiv(z-margin,CELL);j<=Math.floorDiv(z+margin,CELL);j++) {
                var rock = layout.at(seed,i,j);
                if (rock != null && Math.abs(rock.x-x)<=distance+REACH && Math.abs(rock.z-z)<=distance+REACH)
                    rocks.add(rock);
            }
        return rocks;
    }
}
