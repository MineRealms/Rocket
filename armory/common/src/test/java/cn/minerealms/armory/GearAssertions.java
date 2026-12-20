package cn.minerealms.armory;

import java.util.*;

public final class GearAssertions {
    public static void main(String[] args) {
        List<String> blades = new ArrayList<>();
        for (Gear g : Gear.values()) {
            if (g.kind == Gear.Kind.SABER) blades.add(g.tier + "/" + g.damage);
            if (g.enabled(false) == (g.kind == Gear.Kind.ORBIT) || !g.enabled(true)) throw new AssertionError(g);
        }
        if (!blades.equals(List.of("4/10","5/10","5/20","6/20"))) throw new AssertionError(blades);
        for (int mask = 0; mask < 8; mask++)
            if (Gear.space((mask & 1)!=0, (mask & 2)!=0, (mask & 4)!=0) != (mask==7))
                throw new AssertionError("Bridge " + mask);
    }
}
