package cn.minerealms.ImmersiveAstra.environment.industry;

import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeCapabilityHolder;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.recipe.ActionResult;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static cn.minerealms.ImmersiveAstra.environment.industry.ServiceStation.*;

/** Disposable dedicated-server fixture. Use GT's live machine inventories and transaction handlers. */
public final class AbatementTest {
    private AbatementTest() {}

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("Abatement: " + label);
        LogUtils.getLogger().info("IA ABATEMENT PASS {}", label);
    }

    private static Object recipe(ServerLevel level, String machine, String path) throws ReflectiveOperationException {
        var id = ResourceLocation.parse("immersiveastra:" + machine + "/environmental_service/" + path);
        Object entry = level.getRecipeManager().byKey(id).orElseThrow(() -> new AssertionError(id));
        // Forge returns a GTRecipe directly. NeoForge uses RecipeHolder and a different GTRecipe package.
        return entry.getClass().getSimpleName().equals("RecipeHolder")
                ? entry.getClass().getMethod("value").invoke(entry) : entry;
    }

    private static ItemStack make(ServerLevel level, BlockPos pos, String machine, String path, Item expected,
                                  int count, ItemStack residue, int water) throws ReflectiveOperationException {
        Object recipe = recipe(level, machine, path);
        Class<?> type = recipe.getClass();
        String tier = switch(path) {
            case "backfill_pump" -> "iv";
            case "captured_silt" -> "mv";
            case "alkaline_charge" -> "lv";
            default -> "hv";
        };
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("gtceu:"+tier+"_" + machine));
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        var gt = (SimpleTieredMachine) MetaMachine.getMachine(level, pos);
        // The fixture executes inside one server tick, before NeoForge dispatches newly placed tile loads.
        if (!gt.hasCapabilityProxies()) level.getBlockEntity(pos).onLoad();
        var ingredients = (List<?>) RecipeHelper.class.getMethod("getInputContents", type, RecipeCapability.class)
                .invoke(null, recipe, ItemRecipeCapability.CAP);
        int slot = 0;
        for (Object ingredient : ingredients) {
            var choices = (ItemStack[]) ingredient.getClass().getMethod("getItems").invoke(ingredient);
            ItemStack input = choices[0].copy();
            if (!residue.isEmpty() && residue.is(input.getItem())) {
                check(input.getCount() == residue.getCount(), path + " exact waste bill");
                input = residue;
            }
            gt.importItems.setStackInSlot(slot++, input);
        }
        var match = RecipeHelper.class.getMethod("matchRecipe", IRecipeCapabilityHolder.class, type);
        var matched = (ActionResult) match.invoke(null, gt, recipe);
        check(matched.isSuccess(), path + " GT match " + matched.reason() + " " + gt.importItems.getContents());
        var io = RecipeHelper.class.getMethod("handleRecipeIO", IRecipeCapabilityHolder.class, type, IO.class, Map.class);
        var chances = new HashMap<>();
        check(((ActionResult) io.invoke(null, gt, recipe, IO.IN, chances)).isSuccess()
                && gt.importItems.isEmpty(), path + " input consumed");
        check(!((ActionResult) match.invoke(null, gt, recipe)).isSuccess(), path + " no free repeat");

        long power = gt.energyContainer.getEnergyCapacity();
        long charged = gt.energyContainer.changeEnergy(power);
        int duration = type.getField("duration").getInt(recipe);
        var tick = gt.getRecipeLogic().getClass().getMethod("handleTickRecipe", type);
        for (int i = 0; i < duration; i++) {
            charged += gt.energyContainer.changeEnergy(power - gt.energyContainer.getEnergyStored());
            if (!((ActionResult) tick.invoke(gt.getRecipeLogic(), recipe)).isSuccess())
                throw new AssertionError(path + " power at tick " + i);
        }
        long consumed = charged - gt.energyContainer.getEnergyStored();
        long rate = switch(tier) { case "iv" -> 7680; case "mv" -> 120; case "lv" -> 30; default -> 480; };
        check(consumed == rate * duration, path + " " + tier + " GT energy consumed " + consumed + " EU");
        check(((ActionResult) io.invoke(null, gt, recipe, IO.OUT, chances)).isSuccess(), path + " GT output");
        ItemStack result = gt.exportItems.extractItem(0, 64, false);
        check(result.is(expected) && result.getCount() == count && gt.exportItems.isEmpty(), path + " exact product");
        if (water > 0) {
            var fluid = gt.exportFluids.getFluidInTank(0);
            check(fluid.getAmount() == water && fluid.getFluid() == net.minecraft.world.level.material.Fluids.WATER,
                    path + " water recovered");
        }
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        return result;
    }

    private static ItemStack module(ServerLevel world, BlockPos pos, String name, Item item)
            throws ReflectiveOperationException {
        return make(world, pos, "assembler", name, item, 1, ItemStack.EMPTY, 0);
    }

    private static void install(ServerLevel level, ServerPlayer player, ServiceStation station, ItemStack part) {
        ItemStack original = player.getOffhandItem();
        Item expected = part.getItem();
        try {
            player.setItemInHand(InteractionHand.OFF_HAND, part);
            station.interact(level, player, InteractionHand.OFF_HAND);
            check(station.inventory.getStackInSlot(MODULE).is(expected), "upgrade " + expected);
        } finally {
            player.setItemInHand(InteractionHand.OFF_HAND, original);
        }
    }

    private static void reload(ServerLevel level, ServiceStation station) throws ReflectiveOperationException {
        var copy = new ServiceTile(station.getBlockPos(), station.getBlockState());
        var type = station.getClass();
        CompoundTag saved;
        try {
            saved = (CompoundTag) type.getMethod("saveWithoutMetadata").invoke(station);
            type.getMethod("load", CompoundTag.class).invoke(copy, saved);
        } catch (NoSuchMethodException neo) {
            Class<?> provider = net.minecraft.core.HolderLookup.Provider.class;
            saved = (CompoundTag) type.getMethod("saveWithoutMetadata", provider).invoke(station, level.registryAccess());
            type.getMethod("loadWithComponents", CompoundTag.class, provider).invoke(copy, saved, level.registryAccess());
        }
        check(copy.storedEu() == station.storedEu() && copy.owner.equals(station.owner)
                && copy.plant.save().equals(station.plant.save()) && copy.count(MODULE) == 1
                && copy.count(FILTER) == station.count(FILTER) && copy.count(WASTE) == station.count(WASTE)
                && copy.inventory.getSlots() == SLOTS, "station saved and reloaded");
    }

    private static CompoundTag status(ServerPlayer player) {
        CompoundTag out = new CompoundTag();
        Abatement.describe(player, out);
        return out.getCompound("plant");
    }

    public static void run(ServerLevel level, ServerPlayer player, BlockPos site) {
        var original = player.position();
        var before = new LinkedHashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
        for (var pos : List.of(site, site.above(), site.above(2), site.west(2))) {
            before.put(pos, level.getBlockState(pos));
        }
        try {
            exercise(level, player, site);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        } finally {
            player.setPos(original);
            before.forEach((pos, state) -> level.setBlockAndUpdate(pos, state));
        }
    }

    private static void exercise(ServerLevel level, ServerPlayer player, BlockPos site) throws ReflectiveOperationException {
        var owner = player.getUUID();
        player.setPos(site.getX() + 0.5, site.getY(), site.getZ() + 2.5);
        var source = site.east();
        var machine = site.west(2);
        var cyclone = module(level, machine, "cyclone_separator", ServiceBlocks.CYCLONE.get());
        var scrubber = module(level, machine, "wet_scrubber", ServiceBlocks.SCRUBBER.get());
        var press = module(level, machine, "filter_press", ServiceBlocks.PRESS.get());
        var exchanger = module(level, machine, "heat_exchanger", ServiceBlocks.EXCHANGER.get());
        var pump = module(level, machine, "backfill_pump", ServiceBlocks.PUMP.get());
        var alkali = make(level, machine, "assembler", "alkaline_charge", ServiceBlocks.ALKALI.get(), 4, ItemStack.EMPTY, 0);
        level.setBlockAndUpdate(site, ServiceBlocks.STATION.get().defaultBlockState());
        ServiceStation station = (ServiceStation) level.getBlockEntity(site);
        station.place(owner);
        station.tick(level);
        install(level, player, station, cyclone);
        var power = GTCapabilityHelper.getEnergyContainer(level, site, Direction.UP);
        var stock = GTCapabilityHelper.getItemHandler(level, site, Direction.UP);
        check(stock != null && power != null && stock.getSlots() == SLOTS, "GT capabilities");
        check(stock.insertItem(FILTER, new ItemStack(ServiceBlocks.FILTER.get(), 9), false).isEmpty()
                && !stock.insertItem(WASTE, new ItemStack(ServiceBlocks.SILT.get()), false).isEmpty()
                && stock.extractItem(FILTER, 1, false).isEmpty(), "automation restrictions");
        check(Abatement.intercept(level, source, owner, "dust", 2) == 2 && station.count(FILTER) == 9,
                "unpowered source untouched");
        check(power.acceptEnergyFromNetwork(Direction.UP, 512, 1) == 1, "GT cable input");
        for (int i = 1; i < 125; i++) power.changeEnergy(512);
        check(station.storedEu() == 64_000 && Abatement.intercept(level, source, UUID.randomUUID(), "dust", 1) == 1,
                "foreign source refused");
        Industry.record(level, source, owner, false, true, 0, 2);
        var worked = Industry.map(level).get(source, owner);
        EcoGrid.source(level, worked, false);
        worked.clearSample();
        check(EcoGrid.value(level, source, "dust") == 0 && station.count(FILTER) == 7
                && station.storedEu() == 60_800 && station.count(WASTE) == 2, "capture dust once");
        var silt = stock.extractItem(WASTE, 2, false);
        var cake = make(level, machine, "forming_press", "captured_silt", ServiceBlocks.CAKE.get(), 1, silt, 0);

        station.inventory.insertItem(WASTE, new ItemStack(ServiceBlocks.SILT.get(), 64), false);
        check(Abatement.intercept(level, source, owner, "dust", 1) == 1 && station.storedEu() == 60_800
                && station.count(FILTER) == 7 && station.count(WASTE) == 64, "full output stalls");
        check(status(player).getString("status").equals("full"), "full bin reported");
        stock.extractItem(WASTE, 64, false);
        check(Abatement.intercept(level, source, owner, "dust", 1) == 0 && station.count(WASTE) == 1,
                "resumes after unloading");
        stock.extractItem(WASTE, 1, false);
        cyclone = station.inventory.extractItem(MODULE, 1, false);
        install(level, player, station, scrubber);
        stock.insertItem(ALKALI, alkali, false);
        check(Abatement.intercept(level, source, owner, "acid", 1) == 1 && station.count(ALKALI) == 4,
                "missing coolant cannot consume alkali");
        stock.insertItem(COOLANT, new ItemStack(ServiceBlocks.COOLANT.get(), 8), false);
        check(Abatement.intercept(level, source, owner, "acid", 2) == 0 && station.count(ALKALI) == 2
                && station.count(COOLANT) == 6 && station.count(WASTE) == 2, "acid neutralization");
        var sludge = stock.extractItem(WASTE, 2, false);
        var recycled = make(level, machine, "centrifuge", "saline_sludge", ServiceBlocks.CAKE.get(), 1, sludge, 1500);
        station.inventory.extractItem(MODULE, 1, false);
        install(level, player, station, press);
        check(Abatement.intercept(level, source, owner, "water", 2) == 0 && station.count(FILTER) == 4
                && station.count(COOLANT) == 4 && station.count(WASTE) == 2, "wet treatment");
        stock.extractItem(WASTE, 2, false);
        press = station.inventory.extractItem(MODULE, 1, false);
        install(level, player, station, exchanger);
        check(Abatement.intercept(level, source, owner, "heat", 2) == 1 && station.count(COOLANT) == 3,
                "one shared eight-unit throughput cap");
        station.plant.cycle(level);
        check(Abatement.intercept(level, source, owner, "heat", 1) == 0 && station.count(COOLANT) == 2,
                "heat removed after next cycle");
        station.inventory.extractItem(MODULE, 1, false);
        install(level, player, station, pump);
        stock.insertItem(CAKE, cake, false);
        stock.insertItem(CAKE, recycled, false);
        stock.insertItem(KIT, new ItemStack(ServiceBlocks.KIT.get(), 2), false);
        check(Abatement.intercept(level, source, owner, "stress", 2) == 0 && station.count(CAKE) == 0
                && station.count(KIT) == 0 && station.storedEu() == 30_400, "recycled backfill, exact energy bill");
        station.inventory.extractItem(MODULE, 1, false);
        install(level, player, station, cyclone);
        check(status(player).getLong("total") == 11, "console tracks actual throughput");
        Abatement.action(player, "plant_pause");
        check(Abatement.intercept(level, source, owner, "dust", 1) == 1 && status(player).getBoolean("paused"),
                "owner pause");
        reload(level, station);
        Abatement.action(player, "plant_resume");
        Abatement.action(player, "plant_bypass");
        check(Abatement.intercept(level, source, owner, "dust", 1) == 1 && status(player).getBoolean("bypass"),
                "explicit bypass");
        Abatement.action(player, "plant_seal");
        level.setBlockAndUpdate(site.above(), Blocks.COPPER_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(site.above(2), cn.minerealms.ImmersiveAstra.environment.HabitatBlocks.PYLON.get().defaultBlockState());
        Abatement.action(player, "plant_outlet");
        check(status(player).getBoolean("outlet") && Abatement.intercept(level, source, owner, "dust", 1) == 0
                && EcoGrid.surface(level, site, "dust") == 1 && station.count(FILTER) == 4, "powered outlet to surface");
        level.setBlockAndUpdate(site.above(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(site.above(2), Blocks.AIR.defaultBlockState());
        check(Abatement.intercept(level, source, owner, "dust", 1) == 1 && status(player).getString("status").equals("outlet"),
                "blocked outlet");
        Abatement.action(player, "plant_seal");
        EcoGrid.emit(level, site, owner, "dust", 1);
        station.plant.cycle(level);
        check(EcoGrid.value(level, site, "dust") == 0 && station.count(WASTE) == 2
                && station.count(FILTER) == 2, "grid cleanup and output");
        station.plant.cycle(level);
        check(station.count(WASTE) == 2 && station.count(FILTER) == 2, "no replay");
        EcoGrid.emit(level, site, owner, "dust", 1);
        EcoGrid.emit(level, site, UUID.randomUUID(), "dust", 1);
        station.plant.cycle(level);
        check(station.count(WASTE) == 2 && EcoGrid.value(level, site, "dust") == 2, "mixed grid cannot issue waste");
        level.setBlockAndUpdate(site.above(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        check(Abatement.intercept(level, source, owner, "dust", 1) == 1, "redstone stop");
        level.setBlockAndUpdate(site.above(), Blocks.AIR.defaultBlockState());
        EcoGrid.remove(level, site, "dust", 2, false);
        station.inventory.extractItem(MODULE, 1, false);
        install(level, player, station, press);
        stock.extractItem(WASTE, 64, false);
        stock.insertItem(FILTER, new ItemStack(ServiceBlocks.FILTER.get(), 8), false);
        stock.insertItem(COOLANT, new ItemStack(ServiceBlocks.COOLANT.get(), 8), false);
        for (int i = 0; i < 16; i++) power.changeEnergy(512);
        int before = station.storedEu();
        EcoGrid.emit(level, site, owner, "water", 3);
        EcoGrid.emit(level, site, owner, "soil", 7);
        station.plant.cycle(level);
        check(EcoGrid.value(level, site, "water") == 0 && EcoGrid.value(level, site, "soil") == 2
                && station.count(WASTE) == 8 && station.count(COOLANT) == 2 && station.count(FILTER) == 2
                && station.storedEu() == before - 25_600, "water first, then sediment under the same limit");
        EcoGrid.emit(level, site, UUID.randomUUID(), "soil", 1);
        station.plant.cycle(level);
        check(EcoGrid.value(level, site, "soil") == 3 && station.count(WASTE) == 8
                && station.storedEu() == before - 25_600 && station.count(FILTER) == 2
                && station.count(COOLANT) == 2, "mixed soil cannot be treated");
        EcoGrid.remove(level, site, "soil", 3, false);
        EcoGrid.emit(level, site, UUID.randomUUID(), "soil", 1);
        station.plant.cycle(level);
        check(EcoGrid.value(level, site, "soil") == 1 && station.count(WASTE) == 8
                && station.storedEu() == before - 25_600, "foreign soil cannot be treated");
        EcoGrid.remove(level, site, "soil", 1, false);
        level.setBlockAndUpdate(site, Blocks.AIR.defaultBlockState());
    }
}
