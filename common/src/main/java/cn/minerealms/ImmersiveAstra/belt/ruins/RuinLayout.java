package cn.minerealms.ImmersiveAstra.belt.ruins;

import cn.minerealms.ImmersiveAstra.expedition.BeltField.Rock;
import java.util.List;
import static cn.minerealms.ImmersiveAstra.expedition.BeltField.*;

/** Column-local station plans. Coordinates are relative to the original relay room.
 * No chunk access, loot RNG or neighbouring writes during decoration. */
public final class RuinLayout {
    private RuinLayout() {}
    public static final String FUSE = "belt_grid_coupler", WINCH = "belt_recovery_winch",
            PROBE = "belt_phase_probe", ARRAY = "belt_broken_array", SINK = "belt_radiator",
            RADIO = "belt_transponder", TRUSS = "belt_lattice", CURTAIN = "belt_air_curtain";
    public static final List<String> PARTS = List.of(FUSE, WINCH, PROBE, ARRAY, SINK, RADIO, TRUSS, CURTAIN);
    public static final String CAP = "salvage_bulkhead", FLOOR = "salvage_deck", RIB = "salvage_rib",
            STRIP = "relay_strip", CACHE = "survey_cache", PANEL = "relay_console";
    public record Task(int x, int y, int z, String block, String key) {}
    private static final List<Task> POWER = List.of(new Task(-16,0,0,FUSE,"bus"),
            new Task(16,0,0,RADIO,"air"));
    private static final List<Task> SHAFT = List.of(new Task(4,-8,4,WINCH,"hook"),
            new Task(-16,0,0,WINCH,"haul"));
    private static final List<Task> LOCK = List.of(new Task(-16,0,0,FUSE,"port"),
            new Task(16,0,0,FUSE,"starboard"));
    private static final List<Task> DOCK = List.of(new Task(16,0,0,RADIO,"jammer"),
            new Task(-16,0,0,WINCH,"crane"));
    private static final List<Task> RIFT = List.of(new Task(-16,0,0,PROBE,"alpha"),
            new Task(16,0,0,PROBE,"beta"),new Task(0,0,-17,PROBE,"gamma"));

    public static List<Task> tasks(int site) {
        return switch (site) {
            case RELAY -> POWER;
            case MINE -> SHAFT;
            case VAULT -> LOCK;
            case RAIDERS -> DOCK;
            case LAB -> RIFT;
            default -> List.of();
        };
    }
    public static final int START = 1, TASK = 2, UPPER = 16, LOWER = 32, AIR = 64, SAMPLE = 128;

    public static int required(int site) { return ((1 << tasks(site).size()) - 1) * TASK; }

    /** Pure server state transitions shared by both loaders. Only the mine has ordered steps. */
    public static int advance(int site, int state, int index) {
        if ((state&START)==0 || index<0 || index>=tasks(site).size()
                || site==MINE && index==1 && (state&TASK)==0) return state;
        int next=state | (TASK<<index);
        if (site==RELAY && (next&required(site))==required(site)) next|=AIR;
        return next;
    }

    public static boolean available(int site, int state, int slot) {
        if (slot!=UPPER && !(slot==LOWER && deep(site))) return false;
        return site!=NONE && (state&slot)==0 && (state&START)!=0 && (state&required(site))==required(site);
    }

    public static boolean deep(int site) { return site == VAULT || site == MINE; }
    public static boolean dock(int site) { return site == RELAY || site == MINE || site == RAIDERS; }
    public static boolean doubleDock(Rock r) { return r.site() == RELAY && r.x() == 0 && r.z() == 0; }
    // One 5x4x5 pallet fits entirely inside one chunk. Even at old/new chunk boundaries
    // it is either present in full or absent. Never overwrite a restored pallet in a loaded chunk.
    private static int positiveOffset(int origin, int min) {
        int local = Math.floorMod(origin + min, 16);
        return min + (local < 3 ? 3 - local : local > 12 ? 19 - local : 0);
    }
    public static int palletX(Rock r, int sign) { return sign * positiveOffset(sign*r.x(), 15); }
    public static int palletZ(Rock r) { return positiveOffset(r.z(), r.range() + 11); }
    public static final int PALLET_Y = 1;
    // Single-chunk outboard workshop. Leave one full block clear between the
    // pier and front bulkhead, and keep both training pallets unchanged.
    public static boolean workshop(Rock r, int sign) {
        if (sign != -1 || !dock(r.site()) || r.z()==0 && Math.abs(r.x())<=CELL) return false;
        int x = (r.x()+palletX(r, sign)) & 15;
        return x >= 3 && x <= 12 && palletZ(r) >= r.range()+12;
    }

    @FunctionalInterface public interface Column {
        void set(int y, String block);
    }
    public static void write(Rock rock, int x, int z, Column c) {
        int a = Math.abs(x), b = Math.abs(z), site = rock.site();
        if (site == NONE) return;
        if (a <= 8 && b <= 7) {
            hall(rock, x, z, c);
        } else if (a <= 2 && z > 7 && z <= rock.range()) {
            passage(c, a, z);
        } else if (a > 8 && a <= 21 && b <= 5 && (x < 0 || site != MINE)) {
            if (a < 11 && b <= 2) passage(c,b,a);
            else if (a >= 11) wing(site, x, z, c);
        } else if (site == VAULT && a >= 22 && a <= rock.range() && b <= 2) {
            passage(c,b,a);
        } else if (site == LAB && z < -7 && z >= -21 && a <= 5) {
            if (z > -11 && a <= 2) passage(c,a,b);
            else if (z <= -11) wing(LAB,z,x,c);
        } else if (site == RELAY && z < -7 && z >= -15 && a <= 3) {
            shelter(a,z,c);
        }
        if (dock(site) && z >= rock.range() - 3 && z <= rock.range() + 7 && a <= 30)
            pier(rock,x,z - rock.range(),c);
        if (a == 16 && z == 0 || x == 0 && z == -17 || x == 4 && z == 4)
            for (var task : tasks(site)) if (x == task.x && z == task.z) c.set(task.y,task.block);
    }

    private static void hall(Rock rock, int x, int z, Column c) {
        int a = Math.abs(x), b = Math.abs(z), site = rock.site();
        boolean deep = deep(site);
        boolean west = x == -8 && b <= 1;
        boolean east = x == 8 && b <= 1 && site != MINE;
        boolean rear = z == -7 && a <= 1 && (site == RELAY || site == LAB);
        boolean arch = west || east || rear || z == 7 && a <= 1;
        boolean shaft = deep && x>=3 && x<=5 && b<=1;
        c.set(-1, shaft ? null : (a==2 && z%4==0) || (a==4 && z==-4) ? STRIP : FLOOR);
        for (int y=0;y<=6;y++) {
            String state = null;
            if ((a == 8 || b == 7 || y == 6) && !(arch && y < 4))
                state = y==4 && (x+z)%3==0 ? STRIP : CAP;
            if (a==6 && b==5) state = RIB;
            if (a==6 && b<4 && y==5) state = TRUSS;
            if (x==0 && z==-5 && y==0) state = CACHE;
            if (x==0 && z==5 && y==0) state = PANEL;
            if (site==LAB && a==4 && b==3 && y<4) state = y==3 ? STRIP : "void_breccia";
            if (site==RAIDERS && x==-5 && b==3 && y==0) state = SINK;
            if (site==MINE && x>2 && x<6 && b==2 && y==4) state = TRUSS;
            if (site==VAULT && a==2 && z< -3 && z> -7 && y<4) state = y==3 ? STRIP : RIB;
            c.set(y,state);
        }
        if (!deep) return;
        String lens = switch (rock.type()) {
            case CARBON -> "carbon_seam";
            case METAL -> "nickel_seam";
            case ICE -> "ice_seam";
            case ANOMALY -> "resonant_seam";
            default -> "olivine_seam";
        };
        for(int y=-9;y<-1;y++) {
            String state = (y==-9 || a==8 || b==7) ? CAP : null;
            if (y==-8 && x==-5 && z==-4) state=CACHE;
            if (y==-8 && a==6 && z==3) state=STRIP;
            if (a==0 && z<5 && z!=-3 && y<-3 && y>-9) state=RIB;
            if (a==7 && y==-6 && b<4) state=lens;
            if (site==VAULT && y>=-8 && y<-3 && x==-4 && b==2) state=y==-4?STRIP:TRUSS;
            if (site==MINE && x==6 && b==1 && y%2==0) state=TRUSS;
            c.set(y,state);
        }
    }
    private static void passage(Column c, int side, int along) {
        c.set(-1,side==2 && along%4==0 ? STRIP : FLOOR);
        for (int y=0;y<=5;y++) {
            String state = null;
            if (side == 2) state = along%5==0 ? RIB : y==3 && along%4==0 ? STRIP : CAP;
            else if (y==5) state = along%5==0 ? TRUSS : CAP;
            c.set(y,state);
        }
    }
    private static void wing(int site,int x,int z,Column c) {
        int d=Math.abs(x), b=Math.abs(z);
        boolean door = b<=1 && (d==11 || d==21 && site==VAULT);
        c.set(-1, d==16 && b<4 ? STRIP : FLOOR);
        for(int y=0;y<6;y++) {
            String state=null;
            if ((b==5 || d==11 || d==21 || y==5) && !(door && y<4)) state=CAP;
            if (d==16 && b==4 && y<4) state=site==LAB?"void_breccia":RIB;
            if (b==5 && d%3==0 && y==3) state=STRIP;
            if (b==3 && d>=13 && d<=19 && y==4) state=TRUSS;
            if (b==3 && d>=14 && d<=18 && y<2) {
                state = switch (site) {
                    case RAIDERS -> (z>0 && d!=16) ? SINK : null;
                    case RELAY -> x<0 ? ARRAY : SINK;
                    case LAB -> d%2==0 && y==0 ? "void_breccia" : null;
                    case VAULT -> d%2==1 ? TRUSS : null;
                    default -> y==0 ? "meteoric_iron" : null;
                };
            }
            c.set(y,state);
        }
    }

    // Rescue alcove. The live pressure check reads this exact shell, including the field door.
    public static String seal(int a,int y,int z) {
        if (z == -9 && a==0 && (y==0 || y==1)) return CURTAIN;
        if (a == 3 || z == -9 || z == -15 || y == -1 || y == 4) {
            if (a==2 && z==-15 && y==2) return STRIP;
            if (a==0 && z==-15 && y==1) return SINK;
            return y==-1 ? FLOOR : CAP;
        }
        return null;
    }
    private static void shelter(int a,int z,Column c) {
        if (z==-8) {passage(c,a,0);return;}
        for (int y=-1;y<=4;y++) c.set(y,seal(a,y,z));
    }

    private static void pier(Rock r,int x,int offset,Column c) {
        int a = Math.abs(x), site = r.site();
        if (offset>=-3 && offset<=4 && a<=4) {
            c.set(-1,a==4 ? STRIP:FLOOR);
            for (int y=0;y<=5;y++) c.set(y,a==4 && offset<=0 || y==5 && offset<0 ? TRUSS:null);
        }
        if (offset>=1 && offset<=4 && (x<0 || doubleDock(r)) && a>=5 && a<=20) {
            c.set(-1,(offset==1 || offset==4) && a%3==0 ? STRIP:FLOOR);
            if (offset==1 && a%4==0) for (int y=0;y<3;y++) c.set(y,TRUSS);
            if (offset==4 && a==20) c.set(0,STRIP);
        }
        if (a<9) return;
        switch (site) {
            case RELAY -> {
                if (a>(x<0 ? 28 : 19) || offset<0 || offset>6) return;
                if (a%8==1 && offset==3) for(int y=0;y<4;y++) c.set(y,TRUSS);
                if (offset==3) c.set(4,RIB);
                else if (offset>0 && offset<6 && (x<0 || a+offset<21))
                    c.set(4, a%7==0 ? SINK:ARRAY);
            }
            case MINE -> {
                if (x>=-10 || a>20 || offset!=2) return;
                if (a==11 || a==20) for(int y=0;y<7;y++) c.set(y,RIB);
                c.set(7, a==16?STRIP:TRUSS);
            }
            case RAIDERS -> {
                if (x>=-10 || a>20 || offset!=1) return;
                if (a%4==0) for(int y=0;y<4;y++) c.set(y,TRUSS);
                c.set(4,a%2==0 ? STRIP : RIB);
            }
            default -> {}
        }
    }
}
