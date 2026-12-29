package cn.minerealms.ImmersiveAstra.hv;

public enum HvMissionPurpose {
    CREW, CONSTRUCTION, UNCREWED_TEST, SUPPLY, REPAIR, FREIGHT, TANKER;

    public boolean uncrewed() { return this != CREW; }
    public boolean logistics() { return this == SUPPLY || this == REPAIR || this == TANKER; }
    public boolean returnsAutomatically() { return this == UNCREWED_TEST || this == FREIGHT || logistics(); }
}
