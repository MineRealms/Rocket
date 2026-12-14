package cn.minerealms.ImmersiveAstra.core.celestial;

/** All elapsed times are server ticks. The repeating tariff clock never changes the DE430 epoch. */
public final class TransitPlan {
    public static final int DAY = 12_000, CYCLE = DAY * 26, LIMIT = 18_000;
    public static final int LOCAL = 1200, LUNAR = 2400, WARP = 320;
    public static final String[] ENGINES = {"", "fission_engine_mk1", "fission_engine_mk2",
            "fusion_engine_mk1", "fusion_engine_mk2", "warp_engine"};
    // Best v-infinity sums from docs/research/transfer-study/survey.csv, one sample per navigation day.
    private static final double[] MARS = {28.992,26.4409,25.012,22.3241,19.7312,16.923,14.1882,
            11.2463,8.6915,6.6228,5.6506,7.2623,10.4126,14.4038,17.9309,20.3115,20.8009,
            23.5585,26.5702,30.0899,34.1626,38.711,40.4945,38.5011,35.2059,32.7437};
    // DE430 72 h short arc, J2000 + 50 min. See TransferStudy -Dprofile=true.
    // Replay normalized Earth/Moon clearance in the current local frame.
    private static final double[] LUNAR_RANGE={
            0.000000000, 0.046250402, 0.084731332, 0.117247872, 0.146010845, 0.172107005,
            0.196167396, 0.218600199, 0.239689466, 0.259643534, 0.278621363, 0.296748030,
            0.314124404, 0.330833484, 0.346944722, 0.362517061, 0.377601135, 0.392240903,
            0.406474878, 0.420337081, 0.433857778, 0.447064074, 0.459980384, 0.472628818,
            0.485029496, 0.497200814, 0.509159657, 0.520921585, 0.532500993, 0.543911242,
            0.555164774, 0.566273213, 0.577247452, 0.588097730, 0.598833695, 0.609464471,
            0.619998703, 0.630444611, 0.640810030, 0.651102451, 0.661329052, 0.671496740,
            0.681612175, 0.691681801, 0.701711873, 0.711708488, 0.721677607, 0.731625083,
            0.741556691, 0.751478151, 0.761395162, 0.771313434, 0.781238725, 0.791176881,
            0.801133889, 0.811115932, 0.821129462, 0.831181290, 0.841278704, 0.851429613,
            0.861642760, 0.871927989, 0.882296646, 0.892762153, 0.903340875, 0.914053494,
            0.924927297, 0.936000232, 0.947328767, 0.959004958, 0.971200562, 0.984319618,
            1.000000000
    };
    public static double lunarPhase(double progress, boolean outbound){
        double t=(outbound?progress:1-progress)*72;
        int i=Math.max(0,Math.min(71,(int)t));
        double u=Math.max(0,Math.min(1,t-i));
        double a=LUNAR_RANGE[i],b=LUNAR_RANGE[i+1];
        double m0=i==0?b-a:(b-LUNAR_RANGE[i-1])*.5;
        double m1=i==71?b-a:(LUNAR_RANGE[i+2]-a)*.5;
        double phase=a+(b-a)*u*u*(3-2*u)+u*(1-u)*((1-u)*m0-u*m1);
        return outbound?phase:1-phase;
    }
    private TransitPlan() {}
    public static String body(String id) {
        String key=id.substring(id.indexOf(':')+1);
        return switch(key) { case "luna" -> "moon"; case "overworld" -> "earth"; default -> key; };
    }
    public static int engine(String key) {
        for(int i=1;i<ENGINES.length;i++) if(ENGINES[i].equals(key))return i;
        return 0;
    }
    public static int band(String id) {
        return switch(body(id)) {
            case "earth","moon" -> 0;
            case "mars","venus","mercury","asteroid_belt","ceres" -> 1;
            case "jupiter_orbit","io","europa","ganymede" -> 2;
            case "saturn_rings","titan","enceladus","pluto" -> 3;
            case "proxima_centauri_b","barnarda_c" -> 4;
            default -> 3;
        };
    }
    public static int duration(String from,String to,int engine) {
        if(engine==5)return WARP;
        if(body(from).equals(body(to)))return LOCAL;
        int range=Math.max(band(from),band(to));
        if(range==0)return LUNAR;
        int nominal=switch(range){case 1 -> 6000; case 2 -> 9600; case 3 -> 13200; default -> LIMIT;};
        int factor=switch(engine){case 1 -> 98; case 2 -> 90; case 3 -> 77; case 4 -> 62; default -> 100;};
        return Math.min(LIMIT,nominal*factor/100);
    }
    public static double window(long tick,String from,String to) {
        if(body(from).equals(body(to)))return 0;
        double phase=Math.floorMod(tick,CYCLE)/(double)DAY;
        int i=(int)phase;
        double u=phase-i;
        if ((body(from).equals("earth") && body(to).equals("mars"))
                || (body(to).equals("earth") && body(from).equals("mars"))) {
            double c=MARS[i]+(MARS[(i+1)%MARS.length]-MARS[i])*u;
            return Math.max(0, Math.min(1,Math.log(c/5.6506)/Math.log(40.4945/5.6506)));
        }
        int band=Math.max(band(from),band(to));
        return .5-.5*Math.cos(2*Math.PI*phase*(band==0?26:5-band)/26);
    }
    /** One full GT service batch stores 1000 units. Both legs are escrowed for autonomous routes. */
    public static int charge(int grade,String from,String to,long tick,boolean roundTrip) {
        if(grade==0)return 0;
        int base=80+Math.max(band(from),band(to))*55;
        if(grade==5)base=340;
        int cost=(int)Math.ceil(base*(1+window(tick,from,to)*.25));
        if(roundTrip)cost+=(int)Math.ceil(base*(1+window(tick+duration(from,to,grade),to,from)*.25));
        return cost;
    }
    public static String cartridge(int grade){return grade==5?"warp_cell":grade>=3?"fusion_cartridge":"fission_cartridge";}
    public static int fluid(int grade){return switch(grade){case 1 -> 16000; case 2 -> 24000; case 3 -> 12000; case 4 -> 16000; default -> 8000;};}
    public static int serviceTicks(int grade){return 100+60*grade;}
    public static int power(int grade){return switch(grade){case 1->7680;case 2->30720;case 3->122880;case 4->491520;default->1966080;};}
}
