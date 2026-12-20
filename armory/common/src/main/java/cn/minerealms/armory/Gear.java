package cn.minerealms.armory;

import java.util.Locale;
import static cn.minerealms.armory.Gear.Kind.*;

public enum Gear {
    WORKSHOP(1, MELEE, 5, 0, 12),
    DUMMY(1, BLOCK, 0, 0, 0),
    MINER(2, MELEE, 7, 0, 18),
    RIVET(2, RAY, 5, 128, 24),
    COLOR(2, BURST, 0, 0, 40),
    WATCH(3, MELEE, 8, 256, 12),
    FRONTIER(3, RAY, 6, 256, 12),
    PATROL(3, RAY, 4, 128, 8),
    BEACON(3, BLOCK, 0, 0, 0),
    ECHO(3, BURST, 0, 0, 60),
    DAWN(4, SABER, 10, 1024, 15),
    BEAM(4, RAY, 9, 1024, 18),
    FROST(4, BURST, 0, 0, 80),
    STELLAR(5, SABER, 10, 512, 10),
    ECLIPSE(5, SABER, 20, 4096, 32),
    ARC(5, RAY, 8, 1536, 12),
    PULSE(5, RAY, 14, 3072, 22),
    PHASE(5, BURST, 0, 0, 80),
    STARFALL(5, STORY, 0, 0, 60),
    CORONA(6, SABER, 20, 2048, 16),
    SPECTRUM(6, RAY, 12, 2048, 14),
    ARCHIVE(6, STORY, 0, 0, 60),
    SUNRISE(6, ORBIT, 0, 0, 100),
    TIDE(7, FIELD, 0, 8192, 200),
    AURORA(7, RAY, 16, 4096, 18),
    TRANQUILITY(7, ORBIT, 0, 0, 100),
    HALO(8, FIELD, 0, 16384, 240),
    RING(8, RAY, 18, 8192, 14),
    JUDGEMENT(8, ORBIT, 0, 0, 100),
    // Append only: the legacy assembler assigns circuit numbers in declaration order.
    ARCHIVE_DESK(3, BLOCK, 0, 0, 0),
    SHATTER_CROWN(5, BLOCK, 0, 0, 0),
    AURORA_PAD(3, BLOCK, 0, 0, 0),
    AURORA_MISSILE(3, FLIGHT, 0, 0, 0),
    LASER_CANNON(5, BLOCK, 0, 0, 0),
    LUV_LASER_CANNON(6, BLOCK, 0, 0, 0),
    UV_HELIOSTAT(8, BLOCK, 0, 0, 0);

    public enum Kind { MELEE, SABER, RAY, BLOCK, FIELD, BURST, STORY, ORBIT, FLIGHT }
    public final int tier, damage, eu, cooldown;
    public final Kind kind;

    Gear(int tier, Kind kind, int damage, int eu, int cooldown) {
        this.tier = tier;
        this.kind = kind;
        this.damage = damage;
        this.eu = eu;
        this.cooldown = cooldown;
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }
    public boolean closeRange() { return kind == SABER || kind == MELEE; }
    public boolean enabled(boolean space) { return kind != ORBIT || space; }
    public static boolean space(boolean ia, boolean gcyr, boolean bridge) { return ia && gcyr && bridge; }
}
