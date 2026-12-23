package cn.minerealms.ImmersiveAstra.frontier.agriculture;

public final class HydroponicWater {
    public static final int CAPACITY = 1000;
    public static final int PER_CHARGE = 250;
    private int amount;

    public HydroponicWater(int legacyCharges) {
        amount = Math.max(0, Math.min(4, legacyCharges)) * PER_CHARGE;
    }

    public int amount() { return amount; }
    public int charges() { return amount / PER_CHARGE; }

    public void load(int stored) { amount = Math.max(0, Math.min(CAPACITY, stored)); }

    public int fill(int offered, boolean simulate) {
        int accepted = Math.min(CAPACITY - amount, Math.max(0, offered));
        if (!simulate) amount += accepted;
        return accepted;
    }

    public boolean consumeCharge() {
        if (amount < PER_CHARGE) return false;
        amount -= PER_CHARGE;
        return true;
    }
}
