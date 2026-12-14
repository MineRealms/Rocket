package cn.minerealms.ImmersiveAstra.hv.gt;

import cn.minerealms.ImmersiveAstra.hv.HvBlocks;
import cn.minerealms.ImmersiveAstra.hv.HvContent;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.server.level.ServerLevel;

import java.util.*;

/** Server-thread-only fixture; outputs are extracted from a real HV assembler. */
public final class HvManufacturingFixture {
    private static final String MODID = "immersiveastra";
    private static final BlockPos POS = new BlockPos(180, 81, 0);
    private static final String[] EXPECTED = {"seal", "tank_panel", "pv_cell", "pv_string", "photovoltaic_panel", "p01_engine", "p01_tank", "p01_avionics", "p01_recovery", "ground_article", "p01_kit", "l10_stage1", "l10_stage2", "l10_payload", "l10_kit", "proto_launch_pad", "light_launch_pad", "hv_test_stand", "hv_telemetry_station", "hv_photovoltaic_station"};
    private static final Set<Item> PROTECTED = Set.of(HvContent.GROUND_CERTIFICATE.get(), HvContent.GUIDANCE_DATA.get(), HvContent.FLIGHT_DATA.get(), HvContent.ORBITAL_DATA.get(), HvContent.THERMAL_SAMPLE.get());
    private final MinecraftServer server;
    private final ServerLevel level;
    private final Map<String, Item> byName = new LinkedHashMap<>();
    private final Map<Item, String> byItem = new HashMap<>();
    private final Map<Item, GTRecipe> producers = new HashMap<>();
    private final List<ItemStack> stock = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();
    private final List<Frame> frames = new ArrayList<>();
    private SimpleTieredMachine machine;
    private JsonObject seeded = new JsonObject();
    private JsonArray executions = new JsonArray();
    private JsonArray expected = new JsonArray();
    private JsonArray protectedHits = new JsonArray();
    private String status = "IDLE";
    private String targetLogical;
    private Item targetItem;
    private ItemStack result = ItemStack.EMPTY;
    private boolean enabled;
    private boolean expectedOk;
    private boolean protectedClean = true;
    private int runTicks;
    private int acceleratedTicks;

    public HvManufacturingFixture(MinecraftServer server) {
        this.server = server;
        this.enabled = Boolean.getBoolean("astra.hv.fixture") && server.isDedicatedServer();
        this.level = enabled ? server.overworld() : null;
        if (!enabled) return;
        level.setChunkForced(POS.getX() >> 4, POS.getZ() >> 4, true);
        level.setBlockAndUpdate(POS, GTMachines.ASSEMBLER[GTValues.HV].getBlock().defaultBlockState());
        MetaMachine mm = MetaMachine.getMachine(level, POS);
        if (!(mm instanceof SimpleTieredMachine m)) {
            errors.add("no HV assembler at fixture");
            return;
        }
        machine = m;
        m.setAutoOutputItems(false);
        m.setAutoOutputFluids(false);
        m.recipeLogic.setWorkingEnabled(false);
        m.recipeLogic.setSuspendAfterFinish(true);
        buildLogical();
        for (String name : EXPECTED) {
            GTRecipe gt = findRecipe(name);
            if (gt != null) producers.put(byName.get(name), gt);
        }
        auditExpected();
        auditProtected();
    }

    public boolean begin(String logical) {
        if (!enabled || machine == null || !expectedOk || !protectedClean) return false;
        Item item = byName.get(logical);
        if (item == null) {
            errors.add("unknown logical " + logical);
            return false;
        }
        if ("RUNNING".equals(status) || !result.isEmpty() || "FAILED".equals(status)) return false;
        frames.clear();
        result = ItemStack.EMPTY;
        targetLogical = logical;
        targetItem = item;
        runTicks = 0;
        acceleratedTicks = 0;
        frames.add(new Frame(item, null, logical));
        status = "RUNNING";
        return true;
    }

    public JsonObject tick() {
        if (enabled && "RUNNING".equals(status)) {
            runTicks++;
            if (runTicks > 6000) fail("global timeout");
            else step();
        }
        return audit();
    }

    public boolean finished() {
        return "FINISHED".equals(status);
    }

    public ItemStack takeResult() {
        ItemStack r = result;
        result = ItemStack.EMPTY;
        return r;
    }

    public JsonObject audit() {
        JsonObject o = new JsonObject();
        o.addProperty("enabled", enabled);
        o.addProperty("status", status);
        o.addProperty("target", targetLogical);
        o.addProperty("position", POS.getX() + "," + POS.getY() + "," + POS.getZ());
        o.addProperty("machine", machine != null);
        o.add("expected", expected.deepCopy());
        o.addProperty("expectedOk", expectedOk);
        o.add("protectedHits", protectedHits.deepCopy());
        o.addProperty("protectedClean", protectedClean);
        o.add("executions", executions.deepCopy());
        o.add("seeded", seeded.deepCopy());
        JsonArray er = new JsonArray();
        for (String e : errors) er.add(e);
        o.add("errors", er);
        o.addProperty("runTicks", runTicks);
        o.addProperty("acceleratedTicks", acceleratedTicks);
        if (!frames.isEmpty()) o.addProperty("waiting", frames.get(frames.size() - 1).waiting);
        o.addProperty("overall", enabled && expectedOk && protectedClean && errors.isEmpty() && "FINISHED".equals(status) && !executions.isEmpty());
        return o;
    }

    public void injectCertificate(ItemStack s) {
        if (!enabled) return;
        if (s != null && !s.isEmpty() && s.getItem() == HvContent.GROUND_CERTIFICATE.get() && hasUuid(s, "AstraGround")) {
            addStock(s.copy());
            s.shrink(s.getCount());
        } else errors.add("invalid certificate");
    }

    public void injectGuidance(ItemStack s) {
        if (!enabled) return;
        if (s != null && !s.isEmpty() && s.getItem() == HvContent.GUIDANCE_DATA.get() && hasUuid(s, "AstraAnalyzedMission")) {
            addStock(s.copy());
            s.shrink(s.getCount());
        } else errors.add("invalid guidance");
    }

    private void step() {
        if (frames.isEmpty()) {
            fail("no active frame");
            return;
        }
        Frame f = frames.get(frames.size() - 1);
        if ("prep".equals(f.phase)) {
            if (!prepare(f) || !ensureInputs(f) || !loadAndStart(f)) return;
        }
        if ("run".equals(f.phase)) runFrame(f);
    }

    private boolean prepare(Frame f) {
        GTRecipe r = f.recipe != null ? f.recipe : findRecipe(f.logical);
        if (r == null) {
            fail("no recipe for " + (f.logical != null ? f.logical : BuiltInRegistries.ITEM.getKey(f.item)));
            return false;
        }
        f.recipe = r;
        f.id = r.id;
        List<Input> ins = new ArrayList<>();
        for (Content c : r.getInputContents(ItemRecipeCapability.CAP)) {
            if (!(c.content instanceof Ingredient ing)) { fail("unsupported input " + f.id); return false; }
            ItemStack[] alts = ing.getItems();
            if (alts.length == 0) { fail("unresolved ingredient " + f.id); return false; }
            int count = ing instanceof SizedIngredient si ? si.getAmount() : alts[0].getCount();
            ins.add(new Input(alts[0], Math.max(1, count), c.chance == 0));
        }
        f.inputs = ins;
        f.maxTicks = Math.max(200, r.duration * 2 + 200);
        return true;
    }

    private boolean ensureInputs(Frame f) {
        f.waiting = null;
        for (Input in : f.inputs) {
            // GT circuit 5 and 22 are reusable assembler settings, not player-earned flight proofs.
            if (!in.circuit.isEmpty()) continue;
            if (PROTECTED.contains(in.item) || in.nonConsumable) {
                if (findProof(in.item) == null) {
                    f.waiting = "awaiting:" + BuiltInRegistries.ITEM.getKey(in.item);
                    return false;
                }
                continue;
            }
            int have = countStock(in.item);
            if (have >= in.count) continue;
            GTRecipe producer = producers.get(in.item);
            if (producer != null) {
                frames.add(new Frame(in.item, producer, null));
                return false;
            }
            if (MODID.equals(BuiltInRegistries.ITEM.getKey(in.item).getNamespace())) {
                fail("no producer for own item " + BuiltInRegistries.ITEM.getKey(in.item));
                return false;
            }
            seed(in.item, in.count - have);
        }
        return true;
    }

    private boolean loadAndStart(Frame f) {
        for (int i = 0; i < machine.importItems.getSlots(); i++) {
            ItemStack s = machine.importItems.extractItemInternal(i, Integer.MAX_VALUE, false);
            if (!s.isEmpty()) addStock(s);
        }
        int slot = 0;
        for (Input in : f.inputs) {
            if (slot >= machine.importItems.getSlots()) {
                fail("too many inputs for " + f.id);
                return false;
            }
            ItemStack s;
            if (!in.circuit.isEmpty()) {
                s = in.circuit.copy();
            } else if (in.nonConsumable || PROTECTED.contains(in.item)) {
                s = takeProof(in.item);
                if (s.isEmpty()) {
                    f.waiting = "awaiting:" + BuiltInRegistries.ITEM.getKey(in.item);
                    return false;
                }
            } else {
                s = takeStock(in.item, in.count);
                if (s.getCount() < in.count) {
                    fail("missing " + in.count + " of " + BuiltInRegistries.ITEM.getKey(in.item));
                    return false;
                }
            }
            machine.importItems.setStackInSlot(slot++, s);
        }
        for (int i = slot; i < machine.importItems.getSlots(); i++) machine.importItems.setStackInSlot(i, ItemStack.EMPTY);
        machine.recipeLogic.resetRecipeLogic();
        machine.recipeLogic.setWorkingEnabled(true);
        machine.recipeLogic.setSuspendAfterFinish(true);
        f.phase = "run";
        f.serverTicks = 0;
        f.initialEnergy = machine.energyContainer.getEnergyStored();
        return true;
    }

    private void runFrame(Frame f) {
        if (pollOutput(f) || !"RUNNING".equals(status)) return;
        long cap = machine.energyContainer.getEnergyCapacity();
        for (int i = 0; i < 20; i++) {
            long stored = machine.energyContainer.getEnergyStored();
            if (stored < cap) f.energyAdded += machine.energyContainer.changeEnergy(cap - stored);
            machine.recipeLogic.serverTick();
            f.serverTicks++;
            acceleratedTicks++;
            if (pollOutput(f) || !"RUNNING".equals(status)) return;
            if (f.serverTicks > f.maxTicks) {
                fail("timeout " + f.id);
                return;
            }
        }
    }

    private boolean pollOutput(Frame f) {
        boolean any = false;
        for (int i = 0; i < machine.exportItems.getSlots(); i++) {
            if (!machine.exportItems.getStackInSlot(i).isEmpty()) {
                any = true;
                break;
            }
        }
        if (!any) return false;
        GTRecipe last = machine.recipeLogic.getLastOriginRecipe();
        if (last == null) last = machine.recipeLogic.getLastRecipe();
        if (last == null || !Objects.equals(last.id, f.id)) {
            fail("recipe mismatch expected " + f.id + " got " + (last == null ? "null" : last.id));
            return false;
        }
        JsonArray outs = new JsonArray();
        int produced = 0;
        int wanted = outputCount(f.recipe);
        for (int i = 0; i < machine.exportItems.getSlots(); i++) {
            ItemStack s = machine.exportItems.getStackInSlot(i);
            if (!s.isEmpty() && s.getItem() != f.item) { fail("unexpected output " + f.id); return false; }
            produced += s.getCount();
        }
        if (produced != wanted) { fail("output count mismatch " + f.id); return false; }
        for (int i = 0; i < machine.exportItems.getSlots(); i++) {
            ItemStack s = machine.exportItems.extractItemInternal(i, Integer.MAX_VALUE, false);
            if (!s.isEmpty()) {
                outs.add(stackJson(s));
                addStock(s);
            }
        }
        for (int i = 0; i < machine.importItems.getSlots(); i++) {
            ItemStack s = machine.importItems.extractItemInternal(i, Integer.MAX_VALUE, false);
            if (!s.isEmpty()) addStock(s);
        }
        JsonObject ex = new JsonObject();
        ex.addProperty("recipe", String.valueOf(f.id));
        long energy = f.initialEnergy + f.energyAdded - machine.energyContainer.getEnergyStored();
        if (energy <= 0) { fail("no energy consumed " + f.id); return false; }
        ex.addProperty("energy", energy);
        ex.addProperty("energyAdded", f.energyAdded);
        ex.addProperty("nominalEnergy", f.recipe.getInputEUt().getTotalEU() * f.recipe.duration);
        ex.addProperty("duration", f.recipe.duration);
        ex.addProperty("serverTicks", f.serverTicks);
        ex.addProperty("extraRecipeTicksPerFixtureTick", 20);
        JsonArray ins = new JsonArray();
        for (Input in : f.inputs) {
            JsonObject io = new JsonObject();
            io.addProperty("item", String.valueOf(BuiltInRegistries.ITEM.getKey(in.item)));
            io.addProperty("count", in.count);
            io.addProperty("nonConsumable", in.nonConsumable);
            ins.add(io);
        }
        ex.add("inputs", ins);
        ex.add("outputs", outs);
        executions.add(ex);
        machine.recipeLogic.resetRecipeLogic();
        machine.recipeLogic.setWorkingEnabled(false);
        frames.remove(frames.size() - 1);
        if (frames.isEmpty()) {
            result = takeStock(targetItem, wanted);
            if (result.isEmpty()) fail("target output missing");
            else status = "FINISHED";
        }
        return true;
    }

    private void seed(Item item, int count) {
        if (PROTECTED.contains(item) || MODID.equals(BuiltInRegistries.ITEM.getKey(item).getNamespace())) {
            fail("refused to seed " + BuiltInRegistries.ITEM.getKey(item)); return;
        }
        addStock(new ItemStack(item, count));
        String key = BuiltInRegistries.ITEM.getKey(item).toString();
        seeded.addProperty(key, (seeded.has(key) ? seeded.get(key).getAsInt() : 0) + count);
    }

    private int countStock(Item item) {
        int n = 0;
        for (ItemStack s : stock) if (s.getItem() == item) n += s.getCount();
        return n;
    }

    private ItemStack takeStock(Item item, int count) {
        if (count <= 0) return ItemStack.EMPTY;
        ItemStack taken = ItemStack.EMPTY;
        Iterator<ItemStack> it = stock.iterator();
        while (it.hasNext() && count > 0) {
            ItemStack s = it.next();
            if (s.getItem() != item) continue;
            int take = Math.min(count, s.getCount());
            if (taken.isEmpty()) taken = s.copyWithCount(take);
            else taken.grow(take);
            if (take == s.getCount()) it.remove();
            else s.shrink(take);
            count -= take;
        }
        return taken;
    }

    private void addStock(ItemStack s) {
        if (s == null || s.isEmpty()) return;
        for (ItemStack t : stock) {
            if (ItemStack.isSameItemSameTags(t, s) && t.getCount() < t.getMaxStackSize()) {
                int move = Math.min(s.getCount(), t.getMaxStackSize() - t.getCount());
                t.grow(move);
                s.shrink(move);
                if (s.isEmpty()) return;
            }
        }
        while (!s.isEmpty()) stock.add(s.split(Math.min(s.getCount(), s.getMaxStackSize())));
    }

    private ItemStack findProof(Item item) {
        for (ItemStack s : stock) if (s.getItem() == item && validProof(s)) return s;
        return null;
    }

    private ItemStack takeProof(Item item) {
        Iterator<ItemStack> it = stock.iterator();
        while (it.hasNext()) {
            ItemStack s = it.next();
            if (s.getItem() == item && validProof(s)) {
                it.remove();
                return s;
            }
        }
        return ItemStack.EMPTY;
    }

    private static boolean validProof(ItemStack s) {
        if (s.getItem() == HvContent.GROUND_CERTIFICATE.get()) return hasUuid(s, "AstraGround");
        if (s.getItem() == HvContent.GUIDANCE_DATA.get()) return hasUuid(s, "AstraAnalyzedMission");
        return true;
    }

    private static boolean hasUuid(ItemStack s, String key) {
        return s.hasTag() && s.getTag().hasUUID(key);
    }

    private static JsonObject stackJson(ItemStack s) {
        JsonObject o = new JsonObject();
        o.addProperty("item", String.valueOf(BuiltInRegistries.ITEM.getKey(s.getItem())));
        o.addProperty("count", s.getCount());
        return o;
    }

    private void fail(String msg) {
        errors.add(msg);
        status = "FAILED";
        if (machine != null) machine.recipeLogic.setWorkingEnabled(false);
    }

    private void buildLogical() {
        alias("seal", HvContent.SEAL.get());
        alias("tank_panel", HvContent.TANK_PANEL.get());
        alias("pv_cell", HvContent.PV_CELL.get());
        alias("pv_string", cn.minerealms.ImmersiveAstra.station.StationBlocks.STRING.get());
        alias("photovoltaic_panel", HvBlocks.PHOTOVOLTAIC_PANEL_ITEM.get());
        alias("p01_engine", HvContent.P01_ENGINE.get());
        alias("p01_tank", HvContent.P01_TANK.get());
        alias("p01_avionics", HvContent.P01_AVIONICS.get());
        alias("p01_recovery", HvContent.P01_RECOVERY.get());
        alias("ground_article", HvContent.GROUND_ARTICLE.get());
        alias("p01_kit", HvContent.P01_KIT.get());
        alias("l10_stage1", HvContent.L10_STAGE1.get());
        alias("l10_stage2", HvContent.L10_STAGE2.get());
        alias("l10_payload", HvContent.L10_PAYLOAD.get());
        alias("l10_kit", HvContent.L10_KIT.get());
        alias("proto_launch_pad", machineItem(HvMachines.LP0));
        alias("light_launch_pad", machineItem(HvMachines.LP1));
        alias("hv_test_stand", machineItem(HvMachines.TEST_STAND));
        alias("hv_telemetry_station", machineItem(HvMachines.TELEMETRY));
        alias("hv_photovoltaic_station", machineItem(HvMachines.PHOTOVOLTAIC));
    }

    private static Item machineItem(com.gregtechceu.gtceu.api.machine.MachineDefinition def) {
        if (def == null) return null;
        try {
            return def.getBlock().asItem();
        } catch (Throwable t) {
            return null;
        }
    }

    private void alias(String name, Item item) {
        if (item == null) return;
        byName.put(name, item);
        byItem.put(item, name);
    }

    private void auditExpected() {
        JsonArray arr = new JsonArray();
        boolean ok = errors.isEmpty();
        for (int i = 0; i < EXPECTED.length; i++) {
            String name = EXPECTED[i];
            GTRecipe r = findRecipe(name);
            JsonObject o = new JsonObject();
            o.addProperty("name", name);
            o.addProperty("expectedId", MODID + ":assembler/hv/" + name);
            if (r == null) {
                o.addProperty("found", false);
                ok = false;
                arr.add(o);
                continue;
            }
            o.addProperty("found", true);
            o.addProperty("id", String.valueOf(r.id));
            Item out = firstOutputItem(r);
            o.addProperty("output", out == null ? "?" : String.valueOf(BuiltInRegistries.ITEM.getKey(out)));
            o.addProperty("outputCount", outputCount(r));
            int eut = (int) r.getInputEUt().getTotalEU();
            int expectedEut = i < 2 ? 120 : 480;
            o.addProperty("eut", eut);
            o.addProperty("expectedEUt", expectedEut);
            Item exp = byName.get(name);
            var outputs = r.getOutputContents(ItemRecipeCapability.CAP);
            boolean itemOk = exp != null && exp == out && outputs.size() == 1
                    && outputs.get(0).chance == outputs.get(0).maxChance && outputCount(r) > 0;
            boolean eutOk = eut == expectedEut;
            o.addProperty("outputOk", itemOk);
            o.addProperty("eutOk", eutOk);
            o.addProperty("ok", itemOk && eutOk);
            if (!(itemOk && eutOk)) ok = false;
            arr.add(o);
        }
        expected = arr;
        expectedOk = ok;
    }

    private void auditProtected() {
        JsonArray hits = new JsonArray();
        for (Recipe<?> rec : server.getRecipeManager().getRecipes()) {
            if (!(rec instanceof GTRecipe gt)) continue;
            for (Content c : gt.getOutputContents(ItemRecipeCapability.CAP)) {
                if (c.content instanceof Ingredient ingredient) for (ItemStack alternative : ingredient.getItems())
                    if (PROTECTED.contains(alternative.getItem())) hits.add(protectedHit(String.valueOf(gt.id), alternative.getItem()));
            }
        }
        for (Recipe<?> rec : server.getRecipeManager().getRecipes()) {
            if (rec instanceof GTRecipe) continue;
            ItemStack res = rec.getResultItem(server.registryAccess());
            if (!res.isEmpty() && PROTECTED.contains(res.getItem())) hits.add(protectedHit(String.valueOf(rec.getId()), res.getItem()));
        }
        protectedHits = hits;
        protectedClean = hits.size() == 0;
    }

    private static JsonObject protectedHit(String recipe, Item item) {
        JsonObject h = new JsonObject();
        h.addProperty("recipe", recipe);
        h.addProperty("item", String.valueOf(BuiltInRegistries.ITEM.getKey(item)));
        return h;
    }

    private GTRecipe findRecipe(String logical) {
        GTRecipe r = lookup(ResourceLocation.fromNamespaceAndPath(MODID, "assembler/hv/" + logical));
        GTRecipe plain = lookup(ResourceLocation.fromNamespaceAndPath(MODID, "hv/" + logical));
        if (r != null && plain != null) { fail("duplicate recipe IDs for " + logical); return null; }
        return r != null ? r : plain;
    }

    private GTRecipe lookup(ResourceLocation id) {
        Optional<? extends Recipe<?>> o = server.getRecipeManager().byKey(id);
        if (o.isPresent() && o.get() instanceof GTRecipe gt && gt.recipeType == GTRecipeTypes.ASSEMBLER_RECIPES) return gt;
        return null;
    }

    private static int outputCount(GTRecipe recipe) {
        var outputs = recipe.getOutputContents(ItemRecipeCapability.CAP);
        if (outputs.size() != 1 || !(outputs.get(0).content instanceof Ingredient ingredient)) return 0;
        ItemStack[] alternatives = ingredient.getItems();
        if (alternatives.length == 0) return 0;
        return ingredient instanceof SizedIngredient sized ? sized.getAmount() : alternatives[0].getCount();
    }

    private static Item firstOutputItem(GTRecipe r) {
        List<Content> outs = r.getOutputContents(ItemRecipeCapability.CAP);
        if (outs.isEmpty()) return null;
        return ingredientItem(outs.get(0).content);
    }

    private static Item ingredientItem(Object c) {
        if (c instanceof Ingredient ing) {
            ItemStack[] items = ing.getItems();
            if (items.length > 0) return items[0].getItem();
        }
        return null;
    }

    private static final class Input {
        final Item item;
        final int count;
        final boolean nonConsumable;

        final ItemStack circuit;

        Input(ItemStack sample, int count, boolean nonConsumable) {
            this.item = sample.getItem();
            this.circuit = nonConsumable && sample.is(com.gregtechceu.gtceu.common.data.GTItems.PROGRAMMED_CIRCUIT.get())
                    ? sample.copyWithCount(1) : ItemStack.EMPTY;
            this.count = count;
            this.nonConsumable = nonConsumable;
        }
    }

    private static final class Frame {
        final Item item;
        final String logical;
        GTRecipe recipe;
        ResourceLocation id;
        List<Input> inputs;
        String phase = "prep";
        String waiting;
        int serverTicks;
        int maxTicks;
        long initialEnergy, energyAdded;

        Frame(Item item, GTRecipe recipe, String logical) {
            this.item = item;
            this.recipe = recipe;
            this.logical = logical;
        }
    }
}
