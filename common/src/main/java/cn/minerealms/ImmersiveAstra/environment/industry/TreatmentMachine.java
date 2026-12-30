package cn.minerealms.ImmersiveAstra.environment.industry;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;
import java.util.Map;

import static cn.minerealms.ImmersiveAstra.environment.industry.TreatmentPlant.*;

/** GT owns the in-flight recipe, power and inventories. The environment is settled on the server thread. */
public class TreatmentMachine extends WorkableElectricMultiblockMachine {
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(TreatmentMachine.class,
            WorkableElectricMultiblockMachine.MANAGED_FIELD_HOLDER);
    private final TreatmentPlant kind;

    TreatmentMachine(IMachineBlockEntity holder, TreatmentPlant kind) {
        super(holder);
        this.kind = kind;
    }

    public boolean abatement() { return !kind.industrial(); }

    public int thrust() {
        return kind.engine() && isFormed() && getRecipeLogic().isWorking() ? kind.tierIndex() * 2 : 0;
    }

    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }
    @Override protected RecipeLogic createRecipeLogic(Object... args) { return new Logic(this); }
    @Override public boolean keepSubscribing() { return true; }

    private static Component message(String key, Object... args) {
        return Component.translatable("ia.treatment." + key, args);
    }

    @Override public void addDisplayText(List<Component> text) {
        super.addDisplayText(text);
        if (!isFormed() || !(getLevel() instanceof ServerLevel level)) return;
        text.add(message(kind.id));
        if (kind.industrial()) {
            String fault = check(level, "", false);
            if (fault != null) text.add(message(fault));
            return;
        }
        var point = sample(level);
        if (TreatmentMachines.maintenance()) {
            for (var part : getParts()) {
                if (part instanceof com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine maintenance
                        && maintenance.hasMaintenanceProblems()) text.add(message("maintenance"));
            }
        }
        if (point == null) {
            text.add(message("well"));
        } else if (!level.hasChunkAt(point)) {
            text.add(message("unloaded"));
        } else if (kind == CLIMATE) {
            var plot = BiosphereData.of(level).at(point);
            text.add(message("batches", plot == null ? 0 : plot.batches, BiosphereStore.MAX_BATCHES));
        } else {
            text.add(message("sample", point.toShortString()));
            if (kind == GROUT) text.add(message("stress", EcoGrid.value(level, point, "stress")));
            else if (kind == PRESS) text.add(message("sediment", EcoGrid.value(level, point, "water"),
                    EcoGrid.value(level, point, "soil")));
            else text.add(message("gases", EcoGrid.value(level, point, "dust"), EcoGrid.value(level, point, "acid")));
        }
        if (getRecipeLogic().isIdle()) {
            String reason = check(level, "", false);
            if (reason != null) text.add(message(reason));
        }
    }

    private BlockPos sample(ServerLevel level) {
        if (kind == CLIMATE) return getPos();
        if (kind != GROUT) return getPos().relative(getFrontFacing());
        var cap = kind.cell(getPos(), getFrontFacing(), 2, 0, 2);
        if (!level.hasChunkAt(cap)) return null;
        var pipe = TreatmentMachines.part(kind, 'T');
        int depth = 0;
        while (depth <= 64 && level.getBlockState(cap.below(depth + 1)).is(pipe)) depth++;
        return depth < 3 || depth > 64 ? null : cap.below(depth);
    }

    // A null result means the operation may proceed. Never bill external instruments or approximate display values.
    private String check(ServerLevel level, String path, boolean commit) {
        var owner = getOwnerUUID();
        if (!isFormed() || owner == null) return "owner";
        if (kind.industrial()) {
            if (!kind.receiver().isEmpty()) {
                var pos = getPos().above();
                if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof PlantReceiver receiver)
                        || !receiver.acceptBatch(owner, kind, commit)) return "receiver";
            } else if (kind.engine() || kind == DEFENSE) {
                if (!cn.minerealms.ImmersiveAstra.belt.vessel.VesselWork.supplyPlant(
                        level, getPos(), getFrontFacing(), owner, kind.tierIndex(), commit)) return "vessel";
            } else if (kind == ASTRAL || kind == RIFT) {
                if (!TreatmentMachines.ownsSite(level, getPos(), owner)) return "orbit";
                if (kind == ASTRAL) {
                    var lens = kind.cell(getPos(), getFrontFacing(), kind.width/2, kind.height-1, kind.depth/2);
                    if (!level.hasChunkAt(lens) || level.getHeight(Heightmap.Types.MOTION_BLOCKING, lens.getX(), lens.getZ()) > lens.getY()+1) return "vent";
                }
            }
            return null;
        }
        var point = sample(level);
        if (point == null) return "well";
        if (!level.hasChunkAt(point)) return "unloaded";
        if (kind == CLIMATE) {
            if (!level.dimension().location().toString().equals("gcyr:mars")) return "world";
            var state = BiosphereData.of(level);
            var plot = state.at(point);
            if (!state.enabled || state.paused || state.baseline >= 100 || plot == null || !plot.certified
                    || plot.nativeReserve || plot.protect || !plot.vote || !plot.owner.equals(owner)) return "vote";
            if (plot.batches >= BiosphereStore.MAX_BATCHES) return "full";
            if (commit) {
                plot.batches++;
                state.setDirty();
            }
            return null;
        }
        if (kind == PRESS && (path.endsWith("/brine") || path.isEmpty())) return null;
        if (kind == SCRUBBER) {
            var vent = kind.cell(getPos(), getFrontFacing(), 2, 6, 2).above();
            if (!level.hasChunkAt(vent) || !level.isEmptyBlock(vent)
                    || level.getHeight(Heightmap.Types.MOTION_BLOCKING, vent.getX(), vent.getZ()) > vent.getY()) return "vent";
        }
        if (!EcoGrid.authorized(level, point, owner)) return "owner";
        if (kind == PRESS) {
            int water = EcoGrid.remove(level, point, "water", 16, true);
            if (EcoGrid.remove(level, point, "soil", 16 - water, true) < 16 - water) return "source";
            if (commit) {
                EcoGrid.remove(level, point, "water", water, false);
                EcoGrid.remove(level, point, "soil", 16 - water, false);
            }
            return null;
        }
        if (kind == SCRUBBER && path.isEmpty())
            return EcoGrid.remove(level, point, "dust", 16, true) >= 16 ||
                    EcoGrid.remove(level, point, "acid", 8, true) >= 8 ? null : "source";
        String channel = kind == GROUT ? "stress" : path.endsWith("/acid") ? "acid" : "dust";
        int amount = kind == GROUT ? 24 : channel.equals("dust") ? 16 : 8;
        if (EcoGrid.remove(level, point, channel, amount, true) < amount) return "source";
        if (commit) EcoGrid.remove(level, point, channel, amount, false);
        return null;
    }

    private static final class Logic extends RecipeLogic {
        private final TreatmentMachine unit;
        private long nextScan;

        Logic(TreatmentMachine unit) {
            super(unit);
            this.unit = unit;
        }

        @Override public void findAndHandleRecipe() {
            if (!(unit.getLevel() instanceof ServerLevel level) || !unit.isFormed()) return;
            nextScan = level.getGameTime() + 20;
            lastRecipe = null;
            lastOriginRecipe = null;
            lastFailedMatches = null;
            failureReasonMap.clear();
            var it = searchRecipe();
            while (it.hasNext()) {
                var recipe = it.next();
                if (recipe != null && unit.check(level, recipe.id.getPath(), false) == null && checkMatchedRecipeAvailable(recipe)) return;
            }
        }

        @Override public void serverTick() {
            if (isIdle() && unit.getLevel() instanceof ServerLevel world && world.getGameTime() < nextScan) return;
            if (!isSuspend() && !isIdle() && lastRecipe != null && unit.getLevel() instanceof ServerLevel level) {
                String reason = unit.check(level, lastRecipe.id.getPath(), false);
                if (reason != null) {
                    setWaiting(message(reason));
                    return;
                }
            }
            super.serverTick();
        }

        @Override public void onRecipeFinish() {
            if (lastRecipe == null || !(unit.getLevel() instanceof ServerLevel level)) return;
            if (!RecipeHelper.handleRecipe(unit, lastRecipe, IO.OUT, lastRecipe.outputs, Map.of(), false, true).isSuccess()) {
                setWaiting(message("blocked"));
                return;
            }
            String reason = unit.check(level, lastRecipe.id.getPath(), true);
            if (reason != null) {
                setWaiting(message(reason));
                return;
            }
            // Never let GT repeat the last match without checking source stock and permissions again.
            markLastRecipeDirty();
            super.onRecipeFinish();
        }

        @Override protected void regressRecipe() { /* retain GT's reserved input on power loss */ }
    }
}
