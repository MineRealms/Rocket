package cn.minerealms.ImmersiveAstra.hv;

public enum HvMissionPurpose {
    CREW, CONSTRUCTION, UNCREWED_TEST, SUPPLY, REPAIR, FREIGHT;

    public boolean uncrewed() { return this != CREW; }
    public boolean logistics() { return this == SUPPLY || this == REPAIR; }
    public boolean returnsAutomatically() { return this == UNCREWED_TEST || this == FREIGHT || logistics(); }
}
