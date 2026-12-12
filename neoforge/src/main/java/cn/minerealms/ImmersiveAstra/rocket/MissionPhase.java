package cn.minerealms.ImmersiveAstra.rocket;

public enum MissionPhase {
    PAD, COUNTDOWN, ASCENT1, ASCENT2, ASCENT3, COAST, ORBIT, DEORBIT, REENTRY, CHUTES, LANDED, DEBRIS,
    SEPARATION12, SEPARATION23, THIRD_STAGE_COAST, SLA_DEPLOY, CSM_SEPARATION, SPS_SETTLE, SM_SEPARATION;

    public boolean thrusting() {
        return this == ASCENT1 || this == ASCENT2 || this == ASCENT3 || this == DEORBIT;
    }
}
