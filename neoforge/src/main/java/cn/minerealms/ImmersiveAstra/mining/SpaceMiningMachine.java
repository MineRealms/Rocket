package cn.minerealms.ImmersiveAstra.mining;

import cn.minerealms.ImmersiveAstra.elevator.ElevatorSystems;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.material.ChemicalHelper;
import com.gregtechceu.gtceu.api.tag.TagPrefix;
import com.gregtechceu.gtceu.api.worldgen.bedrockfluid.BedrockFluidVeinSavedData;
import com.gregtechceu.gtceu.api.worldgen.bedrockore.BedrockOreVeinSavedData;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.kind.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.List;
import java.util.Map;

public final class SpaceMiningMachine extends WorkableElectricMultiblockMachine {
    @Override public void onLoad() { super.onLoad(); ElevatorSystems.track(this); }
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(SpaceMiningMachine.class,
            WorkableElectricMultiblockMachine.MANAGED_FIELD_HOLDER);
    private final MiningRig rig;
    @Persisted private boolean pumping;

    SpaceMiningMachine(IMachineBlockEntity holder, MiningRig rig) {
        super(holder);
        this.rig = rig;
    }

    public MiningRig rig() { return rig; }
    boolean isPumping() { return pumping; }
    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }

    @Override protected RecipeLogic createRecipeLogic(Object... args) { return new ExtractionLogic(this); }

    @Override public boolean keepSubscribing() {
        // A hatch can be filled before the next scheduled scan.
        return true;
    }

    @Override protected ItemInteractionResult onScrewdriverClick(Player player, InteractionHand hand, ItemStack tool, Direction face, BlockHitResult hit) {
        if (player.isShiftKeyDown()) return super.onScrewdriverClick(player, hand, tool, face, hit);
        if (!isRemote()) {
            if (recipeLogic.getProgress() > 0 || recipeLogic.isWorking() || recipeLogic.isWaiting()) {
                player.displayClientMessage(message("busy"), true);
            } else {
                pumping = !pumping;
                ((ExtractionLogic)recipeLogic).nextScan = 0;
                markDirty();
                player.displayClientMessage(mode(), true);
            }
        }
        return ItemInteractionResult.sidedSuccess(isRemote());
    }

    private Component mode() { return message(pumping ? "fluid" : "ore"); }
    private static Component message(String key, Object... args) {
        return Component.translatable("immersiveastra.space_mining." + key, args);
    }

    private record Batch(GTRecipe recipe, Runnable reserve) {}

    private Batch batch(ServerLevel level, ChunkPos chunk) {
        var recipe = com.gregtechceu.gtceu.common.recipe.builder.GTRecipeBuilder.of(SpaceMining.id(rig.id + (pumping ? "_fluid" : "_ore")), SpaceMining.recipes)
                .inputFluids(GTMaterials.DrillingFluid.getFluid(rig.mud)).duration(rig.duration).EUt(GTValues.VA[rig.tier]);
        if (pumping) {
            var data = BedrockFluidVeinSavedData.getOrCreate(level);
            var entry = data.getFluidVeinWorldEntry(chunk.x, chunk.z);
            var definition = entry == null ? null : entry.getDefinition();
            if (definition == null || entry.getOperationsRemaining() <= 0
                    || rig.tier < MiningDeposits.tier(definition.unwrapKey().map(net.minecraft.resources.ResourceKey::location).orElse(null))) return null;
            int cost = Math.min(entry.getOperationsRemaining(), Math.max(1, definition.value().getDepletionAmount()));
            int amount = (int)Math.min(16_000, Math.max(0, (long)entry.getFluidYield() * rig.yieldMultiplier));
            var output = new FluidStack(definition.value().getStoredFluid(), amount);
            if (output.isEmpty()) return null;
            return new Batch(recipe.outputFluids(output).build(), () -> {
                entry.decreaseOperations(cost);
                data.setDirty();
            });
        }
        if (MiningDeposits.isGasCollectionSite(level.dimension().location())) return null;
        var data = BedrockOreVeinSavedData.getOrCreate(level);
        var entry = data.getOreVeinWorldEntry(chunk.x, chunk.z);
        var definition = entry == null ? null : entry.getDefinition();
        if (definition == null || entry.getOperationsRemaining() <= 0
                || rig.tier < MiningDeposits.tier(definition.unwrapKey().map(net.minecraft.resources.ResourceKey::location).orElse(null))) return null;
        int count = (int)Math.min(64, Math.max(0, (long)entry.getOreYield() * rig.yieldMultiplier));
        ItemStack ore = rollOre(level, chunk, entry.getOperationsRemaining(), definition.value().materials(), count);
        if (ore.isEmpty()) return null;
        int cost = Math.min(entry.getOperationsRemaining(), Math.max(1, definition.value().depletionAmount()));
        return new Batch(recipe.outputItems(ore).build(), () -> {
            entry.decreaseOperations(cost);
            data.setDirty();
        });
    }

    private static ItemStack rollOre(ServerLevel level, ChunkPos chunk, int remaining,
                                    List<com.gregtechceu.gtceu.api.worldgen.bedrockore.WeightedMaterial> materials, int count) {
        int total = materials.stream().mapToInt(entry -> Math.max(0, entry.weight())).sum();
        if (total <= 0 || count <= 0) return ItemStack.EMPTY;
        int roll = RandomSource.create(level.getSeed() ^ chunk.toLong() ^ remaining).nextInt(total);
        for (var entry : materials) {
            roll -= Math.max(0, entry.weight());
            if (roll >= 0) continue;
            var raw = ChemicalHelper.get(TagPrefix.rawOre, entry.material(), count);
            return raw.isEmpty() ? ChemicalHelper.get(TagPrefix.crushed, entry.material(), count) : raw;
        }
        return ItemStack.EMPTY;
    }

    private void showReserve(List<Component> text, ResourceLocation id, int remaining) {
        text.add(message("reserve", String.valueOf(id), remaining));
        if (rig.tier < MiningDeposits.tier(id)) text.add(message("required_tier", GTValues.VN[MiningDeposits.tier(id)]));
        else if (remaining <= 0) text.add(message("depleted"));
    }

    private boolean canMine(ServerLevel level) {
        var world = level.dimension().location();
        if (!isFormed()) return false;
        if (MiningDeposits.isExpeditionSite(world)) return true;
        if (world.toString().equals("immersiveastra:space")) return rig.tier >= GTValues.IV;
        return world.getNamespace().equals("gcyr") && switch (world.getPath()) {
            case "luna", "luna_orbit" -> true;
            case "overworld_orbit", "mars", "mars_orbit" -> rig.tier >= GTValues.IV;
            case "mercury", "mercury_orbit", "venus", "venus_orbit" -> rig.tier >= GTValues.LuV;
            case "proxima_centauri_b", "proxima_centauri_b_orbit" -> rig.tier >= GTValues.ZPM;
            default -> false;
        };
    }

    @Override public void addDisplayText(List<Component> text) {
        super.addDisplayText(text);
        text.add(mode());
        text.add(message("controls", rig.mud));
        if (!(getLevel() instanceof ServerLevel level)) return;
        if (!canMine(level)) {
            text.add(message("site"));
            return;
        }
        var chunk = new ChunkPos(getPos());
        if (pumping) {
            var entry = BedrockFluidVeinSavedData.getOrCreate(level).getFluidVeinWorldEntry(chunk.x, chunk.z);
            if (entry != null && entry.getDefinition() != null) {
                showReserve(text, entry.getDefinition().unwrapKey().map(net.minecraft.resources.ResourceKey::location).orElse(null), entry.getOperationsRemaining());
                return;
            }
        } else if (!MiningDeposits.isGasCollectionSite(level.dimension().location())) {
            var entry = BedrockOreVeinSavedData.getOrCreate(level).getOreVeinWorldEntry(chunk.x, chunk.z);
            if (entry != null && entry.getDefinition() != null) {
                showReserve(text, entry.getDefinition().unwrapKey().map(net.minecraft.resources.ResourceKey::location).orElse(null), entry.getOperationsRemaining());
                return;
            }
        }
        text.add(message("no_vein"));
    }

    private static final class ExtractionLogic extends RecipeLogic {
        private final SpaceMiningMachine rig;
        private long nextScan;

        ExtractionLogic(SpaceMiningMachine rig) {
            super(rig);
            this.rig = rig;
        }

        @Override public void findAndHandleRecipe() {
            if (!(rig.getLevel() instanceof ServerLevel level) || level.getGameTime() < nextScan) return;
            nextScan = level.getGameTime() + 20;
            if (!rig.canMine(level)) return;
            lastRecipe = null;
            lastOriginRecipe = null;
            failureReasonMap.clear();
            var batch = rig.batch(level, new ChunkPos(rig.getPos()));
            if (batch != null && checkMatchedRecipeAvailable(batch.recipe())) batch.reserve().run();
        }

        @Override public void onRecipeFinish() {
            if (lastRecipe != null && !RecipeHelper.handleRecipe(rig, lastRecipe, IO.OUT, lastRecipe.outputs,
                    Map.of(), false, true).isSuccess()) {
                setWaiting(message("output_full"));
                return;
            }
            markLastRecipeDirty();
            if (rig.getLevel() instanceof ServerLevel level)
                nextScan = Math.max(nextScan,level.getGameTime()+cn.minerealms.ImmersiveAstra.environment.industry.Industry.delay(
                        level,rig.getPos(),rig.getOwnerUUID()));
            super.onRecipeFinish();
        }

        @Override public void serverTick() {
            if (!isSuspend() && !isIdle() && lastRecipe != null && rig.getLevel() instanceof ServerLevel level && !rig.canMine(level)) {
                setWaiting(message("site"));
                return;
            }
            super.serverTick();
        }

        @Override protected void regressRecipe() {
            // Keep the reserved batch through a temporary power outage.
        }
    }
}
