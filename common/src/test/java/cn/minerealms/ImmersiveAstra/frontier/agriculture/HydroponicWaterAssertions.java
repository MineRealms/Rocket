package cn.minerealms.ImmersiveAstra.frontier.agriculture;

public final class HydroponicWaterAssertions {
    public static void main(String[] args) {
        for (int charges = 0; charges <= 4; charges++) {
            var old = new HydroponicWater(charges);
            check(old.amount() == charges * 250 && old.charges() == charges, "Legacy charge migration");
        }
        var tank = new HydroponicWater(0);
        check(tank.fill(1000, true) == 1000 && tank.amount() == 0, "Simulation changed water");
        check(tank.fill(249, false) == 249 && tank.charges() == 0 && !tank.consumeCharge(), "Partial water grew a crop");
        check(tank.fill(1, false) == 1 && tank.charges() == 1 && tank.consumeCharge() && tank.amount() == 0, "Charge conservation");
        check(tank.fill(Integer.MAX_VALUE, false) == 1000 && tank.amount() == 1000, "Fill overflow");
        check(tank.fill(1, false) == 0 && tank.amount() == 1000, "Full tank accepted water");
        for (int i = 0; i < 4; i++) check(tank.consumeCharge(), "Lost a paid charge");
        check(!tank.consumeCharge() && tank.amount() == 0, "Created a fifth charge");
        tank.load(375);
        check(tank.amount() == 375 && tank.charges() == 1 && tank.consumeCharge() && tank.amount() == 125, "Fractional reload loss");
        check(tank.fill(-1, false) == 0 && tank.amount() == 125, "Negative fill");
        tank.load(Integer.MAX_VALUE);
        check(tank.amount() == 1000, "Oversized save");
        tank.load(-10);
        check(tank.amount() == 0, "Negative save");
        System.out.println("Hydroponic water assertions passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
