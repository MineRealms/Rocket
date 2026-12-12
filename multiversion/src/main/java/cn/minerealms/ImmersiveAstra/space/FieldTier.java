package cn.minerealms.ImmersiveAstra.space;

public enum FieldTier {
    HV(8, 128), EV(16, 512), IV(32, 2048), LuV(0, 4096);

    public final int width, voltage, baseEU;

    FieldTier(int width, int baseEU) {
        this.width = width;
        this.voltage = (int)com.gregtechceu.gtceu.api.GTValues.V[com.gregtechceu.gtceu.api.GTValues.HV + ordinal()];
        this.baseEU = baseEU;
    }

    public int demand(boolean heating, int percent, int volume) {
        int load = baseEU;
        if (this == LuV) load += Math.min(24576, (volume + 63) / 64);
        return heating ? (load + 1) / 2 : (load * percent + 99) / 100;
    }

    public int capacity() { return voltage * 32; }
}
