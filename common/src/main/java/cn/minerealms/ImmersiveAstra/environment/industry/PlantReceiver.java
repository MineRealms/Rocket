package cn.minerealms.ImmersiveAstra.environment.industry;

import java.util.UUID;

/** Runs on the server thread. A rejected batch stays reserved in GT. */
public interface PlantReceiver {
    boolean acceptBatch(UUID operator, TreatmentPlant kind, boolean commit);
}
