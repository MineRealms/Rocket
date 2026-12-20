package cn.minerealms.ImmersiveAstra.rocket;

public final class RocketParts {
    public static final String[] NAMES = {"s1", "interstage12", "s2", "interstage23", "s3", "iu", "adapter", "sm", "cm", "cabin", "les", "hatch", "chute_drogue", "chute_pilot", "chute_main", "recovery", "adapter1", "adapter2", "adapter3", "adapter4"};
    public static final int S1 = 1, INTER12 = 2, S2 = 4, INTER23 = 8, S3 = 16, IU = 32, ADAPTER = 64, SM = 128, CM = 256, CABIN = 512, LES = 1024, HATCH = 2048, DROGUE = 4096, PILOT = 8192, MAIN = 16384, RECOVERY = 32768;
    public static final int ADAPTER1 = 1 << 16, ADAPTER2 = 1 << 17, ADAPTER3 = 1 << 18, ADAPTER4 = 1 << 19;
    public static final int PANELS = ADAPTER1 | ADAPTER2 | ADAPTER3 | ADAPTER4;
    public static final int STACK = S1 | INTER12 | S2 | INTER23 | S3 | IU | ADAPTER | SM | CM | CABIN | LES | HATCH | PANELS;
    public static final int CSM = SM | CM | CABIN | HATCH;
    public static final int CAPSULE = CM | CABIN | HATCH;
    private RocketParts() {}
    public static int bit(String name) {
        for (int i = 0; i < NAMES.length; i++) if (NAMES[i].equals(name)) return 1 << i;
        return 0;
    }
}
