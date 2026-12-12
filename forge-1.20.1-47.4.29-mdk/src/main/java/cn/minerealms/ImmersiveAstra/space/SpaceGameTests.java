package cn.minerealms.ImmersiveAstra.space;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.dimension.SpaceDimension;
import cn.minerealms.ImmersiveAstra.environment.PlanetClimate;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationBlocks;
import cn.minerealms.ImmersiveAstra.station.StationService;
import cn.minerealms.ImmersiveAstra.station.airlock.StationPressure;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.forge.GTCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(ExampleMod.MODID)
@PrefixGameTestTemplate(false)
public final class SpaceGameTests {
    @GameTest(template = "venus_underground_base")
    public static void heaterProtectsOnlyLoadedOverlappingFields(GameTestHelper test) {
        var orbit = orbit(test);
        var heater = new BlockPos(16, 288, 16);
        var second = heater.offset(4, 0, 0);
        var liquid = heater.offset(-3, 4, -3);
        var beyond = heater.offset(-4, 4, -3);
        var flame = heater.offset(4, -3, 4);
        var coldFlame = flame.south();
        var campfire = heater.east();
        var exposedSlab = beyond.west();
        var fire = Blocks.FIRE.defaultBlockState();
        var bucket = (BucketItem) Items.WATER_BUCKET;
        orbit.setBlockAndUpdate(heater, SpaceDevices.HEATER.get().defaultBlockState());
        power(orbit, heater);
        orbit.setBlockAndUpdate(second, SpaceDevices.HEATER.get().defaultBlockState());
        power(orbit, second);
        try {
            test.assertTrue(SpaceFields.heated(orbit, liquid) && SpaceFields.heated(orbit, flame)
                            && !SpaceFields.heated(orbit, beyond) && !SpaceFields.heated(orbit, coldFlame),
                    "The heater did not cover exactly eight blocks on each axis");
            test.assertTrue(bucket.emptyContents(null, orbit, liquid, null) && orbit.getBlockState(liquid).is(Blocks.WATER),
                    "Water froze inside a heater field");
            test.assertTrue(bucket.emptyContents(null, orbit, beyond, null) && orbit.getBlockState(beyond).is(Blocks.ICE),
                    "Water poured outside the heater did not freeze");
            orbit.setBlockAndUpdate(exposedSlab, Blocks.STONE_SLAB.defaultBlockState());
            test.assertTrue(!bucket.emptyContents(null, orbit, exposedSlab, null)
                            && !orbit.getBlockState(exposedSlab).getValue(BlockStateProperties.WATERLOGGED),
                    "A cold slab accepted a water bucket");
            for (var pos : List.of(flame, coldFlame)) orbit.setBlockAndUpdate(pos.below(), Blocks.NETHERRACK.defaultBlockState());
            test.assertTrue(BaseFireBlock.canBePlacedAt(orbit, flame, Direction.UP)
                            && orbit.setBlockAndUpdate(flame, fire) && orbit.getBlockState(flame).is(Blocks.FIRE),
                    "Fire could not burn in the heater field");
            test.assertTrue(!BaseFireBlock.canBePlacedAt(orbit, coldFlame, Direction.UP)
                            && !orbit.setBlockAndUpdate(coldFlame, fire),
                    "Fire ignited outside a heater field");
            orbit.setBlockAndUpdate(campfire, Blocks.CAMPFIRE.defaultBlockState());
            test.assertTrue(orbit.getBlockState(campfire).getValue(BlockStateProperties.LIT), "Warm campfire was not lit");
            orbit.removeBlock(heater, false);
            test.assertTrue(orbit.getBlockState(liquid).is(Blocks.ICE), "Existing water did not freeze after removing its heater");
            test.assertTrue(orbit.getBlockState(flame).is(Blocks.FIRE), "Removing one heater extinguished an overlapping field");
            orbit.removeBlock(second, false);
            test.assertTrue(orbit.getBlockState(flame).isAir() && !orbit.getBlockState(campfire).getValue(BlockStateProperties.LIT),
                    "Exposed fire or campfire stayed lit after removing the last heater");
        } finally {
            for (var pos : List.of(heater, second, liquid, beyond, flame, coldFlame, flame.below(), coldFlame.below(), campfire, exposedSlab)) {
                orbit.removeBlock(pos, false);
            }
        }
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void orbitalFurnacesPauseAndResumeWithHeat(GameTestHelper test) {
        var orbit = orbit(test);
        var heater = new BlockPos(50, 288, 16);
        var furnaces = List.of(Blocks.FURNACE, Blocks.BLAST_FURNACE, Blocks.SMOKER);
        try {
            for (int i = 0; i < furnaces.size(); i++) {
                var pos = heater.offset(1, 0, i);
                orbit.setBlockAndUpdate(pos, furnaces.get(i).defaultBlockState());
                var furnace = (AbstractFurnaceBlockEntity) orbit.getBlockEntity(pos);
                furnace.setItem(0, new ItemStack(i == 2 ? Items.BEEF : Items.RAW_IRON));
                furnace.setItem(1, new ItemStack(Items.COAL));
                AbstractFurnaceBlockEntity.serverTick(orbit, pos, orbit.getBlockState(pos), furnace);
                test.assertTrue(furnace.getItem(1).is(Items.COAL), "Cold furnace consumed fuel");
            }
            orbit.setBlockAndUpdate(heater, SpaceDevices.HEATER.get().defaultBlockState());
            power(orbit, heater);
            for (int i = 0; i < furnaces.size(); i++) {
                var pos = heater.offset(1, 0, i);
                var furnace = (AbstractFurnaceBlockEntity) orbit.getBlockEntity(pos);
                AbstractFurnaceBlockEntity.serverTick(orbit, pos, orbit.getBlockState(pos), furnace);
                test.assertTrue(furnace.getItem(1).isEmpty() && orbit.getBlockState(pos).getValue(BlockStateProperties.LIT),
                        "A heated furnace did not start");
            }
            orbit.removeBlock(heater, false);
            for (int i = 0; i < furnaces.size(); i++) {
                var pos = heater.offset(1, 0, i);
                var furnace = (AbstractFurnaceBlockEntity) orbit.getBlockEntity(pos);
                var before = furnace.saveWithoutMetadata();
                AbstractFurnaceBlockEntity.serverTick(orbit, pos, orbit.getBlockState(pos), furnace);
                var during = furnace.saveWithoutMetadata();
                test.assertTrue(!orbit.getBlockState(pos).getValue(BlockStateProperties.LIT)
                                && during.getShort("BurnTime") == before.getShort("BurnTime")
                                && during.getShort("CookTime") == before.getShort("CookTime"),
                        "A cold furnace did not preserve its burn and cook progress");
            }
            orbit.setBlockAndUpdate(heater, SpaceDevices.HEATER.get().defaultBlockState());
            power(orbit, heater);
            for (int i = 0; i < furnaces.size(); i++) {
                var pos = heater.offset(1, 0, i);
                var furnace = (AbstractFurnaceBlockEntity) orbit.getBlockEntity(pos);
                var before = furnace.saveWithoutMetadata();
                AbstractFurnaceBlockEntity.serverTick(orbit, pos, orbit.getBlockState(pos), furnace);
                test.assertTrue(orbit.getBlockState(pos).getValue(BlockStateProperties.LIT)
                                && furnace.saveWithoutMetadata().getShort("CookTime") > before.getShort("CookTime"),
                        "Restoring heat did not resume furnace progress");
            }
        } finally {
            orbit.removeBlock(heater, false);
            for (int i = 0; i < furnaces.size(); i++) {
                var pos = heater.offset(1, 0, i);
                ((AbstractFurnaceBlockEntity) orbit.getBlockEntity(pos)).clearContent();
                orbit.removeBlock(pos, false);
            }
        }
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void evaAndHeaterPreventOrbitalFrost(GameTestHelper test) {
        var orbit = orbit(test);
        var heater = new BlockPos(80, 288, 16);
        var player = new FakePlayer(orbit, new GameProfile(UUID.randomUUID(), "OrbitalProbe"));
        player.setPos(Vec3.atBottomCenterOf(heater.east()));
        player.tickCount = 10;
        try {
            climateTick(player);
            test.assertTrue(player.isFullyFrozen(), "An exposed unsuited player did not develop powder-snow frost");
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(LunarContent.EVA_KIT.get()));
            climateTick(player);
            test.assertTrue(player.getTicksFrozen() == 0, "The EVA suit did not protect a cold player");
            var gcyrSuit = ForgeRegistries.ITEMS.getValue(ResourceLocation.fromNamespaceAndPath("gcyr", "space_chestplate"));
            if (gcyrSuit != null && gcyrSuit != Items.AIR) {
                player.setTicksFrozen(player.getTicksRequiredToFreeze());
                player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(gcyrSuit));
                climateTick(player);
                test.assertTrue(player.getTicksFrozen() == 0, "The GCYR space suit did not prevent orbital frost");
            }
            player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            climateTick(player);
            orbit.setBlockAndUpdate(heater, SpaceDevices.HEATER.get().defaultBlockState());
            power(orbit, heater);
            climateTick(player);
            test.assertTrue(player.getTicksFrozen() == 0, "The heater did not clear orbital frost");
            player.setPos(Vec3.atBottomCenterOf(heater.above(5)));
            climateTick(player);
            test.assertTrue(player.isFullyFrozen(), "The heater warmed a player outside its vertical boundary");
        } finally {
            orbit.removeBlock(heater, false);
        }
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void gravityGeneratorRestoresGravityOnlyInsideItsField(GameTestHelper test) {
        var orbit = orbit(test);
        var generator = new BlockPos(114, 288, 16);
        var pig = EntityType.PIG.create(orbit);
        var warm = generator.offset(-3, 4, 4);
        var outside = warm.south();
        orbit.setBlockAndUpdate(generator, SpaceDevices.GRAVITY_GENERATOR.get().defaultBlockState());
        power(orbit, generator);
        try {
            pig.setPos(Vec3.atBottomCenterOf(outside));
            test.assertTrue(pig.isNoGravity(), "An orbital entity had gravity outside the active field");
            var outsideSave = pig.saveWithoutId(new CompoundTag());
            test.assertTrue(!outsideSave.getBoolean("NoGravity"), "Orbital physics was incorrectly saved as permanent");
            pig.load(outsideSave);
            pig.setPos(Vec3.atBottomCenterOf(warm));
            test.assertTrue(!pig.isNoGravity(), "An orbital entity still floated inside the active field");
            pig.setNoGravity(true);
            test.assertTrue(pig.isNoGravity() && pig.saveWithoutId(new CompoundTag()).getBoolean("NoGravity"),
                    "The gravity generator ignored an explicit NoGravity flag");
            pig.setNoGravity(false);
            pig.setDeltaMovement(Vec3.ZERO);
            pig.travel(Vec3.ZERO);
            test.assertTrue(pig.getDeltaMovement().y < 0, "The restored field did not produce real downward movement");

            var blockEntity = orbit.getBlockEntity(generator);
            blockEntity.onChunkUnloaded();
            test.assertTrue(pig.isNoGravity(), "An unloaded generator still affected the field");
            blockEntity.onLoad();
            test.assertTrue(pig.isNoGravity(), "A reloaded generator restored gravity before paying");
            ((FieldDevice) blockEntity).tick();
            test.assertTrue(!pig.isNoGravity(), "A reloaded generator did not restore its field");
            orbit.removeBlock(generator, false);
            test.assertTrue(pig.isNoGravity(), "Gravity persisted after removing the generator");
            var recipes = orbit.getRecipeManager().getRecipes();
            test.assertTrue(recipes.stream().noneMatch(recipe -> recipe.getResultItem(orbit.registryAccess()).is(SpaceDevices.GRAVITY_CHIP.get())),
                    "A gravity chip was registered as recipe output");
        } finally {
            orbit.removeBlock(generator, false);
        }
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void overlappingGravityFieldsSurviveChangesAcrossSectionEdges(GameTestHelper test) {
        var orbit = orbit(test);
        var first = new BlockPos(-16, 288, -16);
        var second = first.offset(4, 0, 0);
        var shared = first.offset(3, -3, -3);
        var firstOnly = first.offset(-3, 4, 4);
        var secondOnly = second.offset(4, 4, 4);
        var outside = firstOnly.west();
        var gravity = SpaceDevices.GRAVITY_GENERATOR.get().defaultBlockState();

        orbit.setBlockAndUpdate(first, gravity);
        power(orbit, first);
        orbit.setBlockAndUpdate(second, gravity);
        power(orbit, second);
        try {
            test.assertTrue(SpaceFields.gravity(orbit, firstOnly) && SpaceFields.gravity(orbit, secondOnly)
                            && SpaceFields.gravity(orbit, shared) && !SpaceFields.gravity(orbit, outside),
                    "A gravity field leaked or ended early at a section boundary");
            test.assertTrue(!SpaceFields.gravity(test.getLevel(), shared) && !SpaceFields.heated(orbit, shared),
                    "Gravity coverage leaked to another level or affected heat");

            orbit.removeBlock(first, false);
            test.assertTrue(SpaceFields.gravity(orbit, shared) && SpaceFields.gravity(orbit, secondOnly)
                            && !SpaceFields.gravity(orbit, firstOnly),
                    "Removing one generator cleared another generator's overlapping field");

            var device = orbit.getBlockEntity(second);
            device.onChunkUnloaded();
            test.assertTrue(!SpaceFields.gravity(orbit, shared), "An unloaded generator left stale gravity coverage");
            device.onLoad();
            ((FieldDevice) device).tick();
            test.assertTrue(SpaceFields.gravity(orbit, shared) && SpaceFields.gravity(orbit, secondOnly),
                    "Reloading a generator did not rebuild its gravity coverage");
        } finally {
            orbit.removeBlock(first, false);
            orbit.removeBlock(second, false);
        }
        test.assertTrue(!SpaceFields.gravity(orbit, shared), "Removing the last generator left stale coverage");
        test.succeed();
    }

    private static void power(ServerLevel level, BlockPos pos) {
        var device = (FieldDevice) level.getBlockEntity(pos);
        device.energy = device.tier.capacity();
        device.tick();
    }

    @GameTest(template = "venus_underground_base")
    public static void fieldVoltageControlsAndRestart(GameTestHelper test) {
        var level = orbit(test);
        var pos = new BlockPos(158, 288, 16);
        level.setBlockAndUpdate(pos, SpaceDevices.GRAVITY_EV.get().defaultBlockState());
        try {
            var device = (FieldDevice) level.getBlockEntity(pos);
            var port = device.getCapability(GTCapability.CAPABILITY_ENERGY_CONTAINER,
                    Direction.NORTH).orElseThrow(IllegalStateException::new);
            device.tick();
            test.assertTrue(!SpaceFields.gravity(level, pos), "A new controller generated free gravity");
            test.assertTrue(port.acceptEnergyFromNetwork(Direction.NORTH, 8192, 1) == 0
                    && port.acceptEnergyFromNetwork(Direction.NORTH, 2048, 8) == 1
                    && port.acceptEnergyFromNetwork(Direction.SOUTH, 2048, 1) == 0, "Voltage or total amperage bypass");
            device.command(2);
            device.command(2);
            device.tick();
            test.assertTrue(device.energy == 1792 && SpaceFields.gravityPercent(level, pos.offset(-7, 8, 8)) == 50
                    && !SpaceFields.gravity(level, pos.west(8)), "EV bounds, strength or debit incorrect");
            var animal = EntityType.PIG.create(level);
            animal.setPos(Vec3.atBottomCenterOf(pos.above()));
            animal.travel(Vec3.ZERO);
            test.assertTrue(animal.getDeltaMovement().y < -.035 && animal.getDeltaMovement().y > -.045,
                    "Half gravity did not reach living entity movement");
            var saved = device.saveWithoutMetadata();
            device.command(0);
            test.assertTrue(!SpaceFields.gravity(level, pos), "Disabled machine retained output");
            device.load(saved);
            device.tick();
            test.assertTrue(device.energy == 1536 && device.percent == 50, "EU or setting lost on reload");
            level.setBlockAndUpdate(pos.east(), Blocks.REDSTONE_BLOCK.defaultBlockState());
            device.tick();
            test.assertTrue(device.status == FieldDevice.Status.SIGNAL && device.energy == 1536
                    && !SpaceFields.gravity(level, pos), "Redstone shutdown still charged EU");
            level.removeBlock(pos.east(), false);
            port.removeEnergy(port.getEnergyStored());
            device.tick();
            test.assertTrue(device.status == FieldDevice.Status.EMPTY && !SpaceFields.gravity(level, pos), "Free output after blackout");
        } finally {
            level.removeBlock(pos.east(), false);
            level.removeBlock(pos, false);
        }
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void fieldProductionHasNoCraftingBypass(GameTestHelper test) {
        var level = test.getLevel();
        var recipes = level.getRecipeManager().getRecipes();
        for (var item : List.of(SpaceDevices.PHASE_ARRAY.get(), SpaceDevices.THERMAL_BUS.get(),
                SpaceDevices.HEATER_LUV.get().asItem(), SpaceDevices.GRAVITY_LUV.get().asItem(),
                SpaceDevices.HEATER.get().asItem(), SpaceDevices.GRAVITY_GENERATOR.get().asItem())) {
            test.assertTrue(recipes.stream().noneMatch(r -> r instanceof CraftingRecipe
                    && r.getResultItem(level.registryAccess()).is(item)), "Workbench bypass for " + item);
        }
        var line = GTRecipeTypes.ASSEMBLY_LINE_RECIPES;
        var assembler = GTRecipeTypes.ASSEMBLER_RECIPES;
        var expected = java.util.Map.ofEntries(
                java.util.Map.entry("phase_array", SpaceDevices.PHASE_ARRAY.get()),
                java.util.Map.entry("thermal_bus", SpaceDevices.THERMAL_BUS.get()),
                java.util.Map.entry("control_matrix", SpaceDevices.CONTROL_MATRIX.get()),
                java.util.Map.entry("gravity_hv", SpaceDevices.GRAVITY_GENERATOR.get().asItem()),
                java.util.Map.entry("gravity_ev", SpaceDevices.GRAVITY_EV.get().asItem()),
                java.util.Map.entry("gravity_iv", SpaceDevices.GRAVITY_IV.get().asItem()),
                java.util.Map.entry("gravity_luv", SpaceDevices.GRAVITY_LUV.get().asItem()),
                java.util.Map.entry("heater_hv", SpaceDevices.HEATER.get().asItem()),
                java.util.Map.entry("heater_ev", SpaceDevices.HEATER_EV.get().asItem()),
                java.util.Map.entry("heater_iv", SpaceDevices.HEATER_IV.get().asItem()),
                java.util.Map.entry("heater_luv", SpaceDevices.HEATER_LUV.get().asItem()));
        var cap = ItemRecipeCapability.CAP;
        for (var entry : expected.entrySet()) {
            var name = entry.getKey();
            boolean high = name.endsWith("_luv") || name.equals("phase_array") || name.equals("thermal_bus");
            var recipe = recipes.stream().filter(r -> r.getType() == (high ? line : assembler)
                    && r.getId().getPath().endsWith("station/fields/" + name)).findFirst().orElseThrow();
            var gt = (GTRecipe) recipe;
            int count = name.equals("control_matrix") ? 4 : name.endsWith("_luv") ? 6 : 5;
            test.assertTrue(gt.getInputContents(cap).size() == count && gt.getInputContents(cap).stream()
                    .allMatch(c -> c.content instanceof Ingredient ing && ing.getItems().length > 0),
                    "Missing GT ingredient for " + name);
            test.assertTrue(gt.getOutputContents(cap).stream().anyMatch(c ->
                    c.content instanceof Ingredient ing
                    && java.util.Arrays.stream(ing.getItems()).anyMatch(stack -> stack.is(entry.getValue()))),
                    "Wrong GT output for " + name);
        }
        for (var recipe : recipes) {
            if (!(recipe instanceof GTRecipe gt)
                    || !recipe.getId().getNamespace().equals(ExampleMod.MODID)) continue;
            String path = recipe.getId().getPath();
            long voltage = com.gregtechceu.gtceu.api.recipe.RecipeHelper.getRealEUt(gt).voltage();
            if (voltage > FieldTier.IV.voltage && voltage <= FieldTier.LuV.voltage
                    && gt.getType() != GTRecipeTypes.SCANNER_RECIPES) {
                test.assertTrue(gt.getType() == line, "Non-assembly LuV recipe " + path);
            }
            if (path.endsWith("orbital/astral/observatory_pollution") || path.endsWith("orbital/rift_gate")
                    || path.endsWith("orbital/rift_reagent")) {
                test.assertTrue(gt.getType() == line && !gt.getOutputContents(cap).isEmpty(), "LuV bypass " + path);
            }
        }
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void centralFieldFollowsSealsAndReserve(GameTestHelper test) {
        var server = test.getLevel().getServer();
        var level = server.getLevel(StationService.host(server));
        var data = StationData.get(server);
        var owner = UUID.randomUUID();
        var station = data.reserve(owner, "Field Lab");
        station.status = StationData.Status.READY;
        station.energy = FieldDevice.RESERVE + 50_000;
        var base = station.anchor();
        var pos = base.offset(2, 6, 3);
        var shell = StationBlocks.CASING.get().defaultBlockState();
        var cells = new java.util.ArrayList<BlockPos>();
        try {
            for (var entry : cn.minerealms.ImmersiveAstra.station.StationTemplate.cells(station)) {
                var p = base.offset(entry.local());
                cells.add(p);
                level.setBlockAndUpdate(p, shell);
            }
            level.setBlockAndUpdate(pos, SpaceDevices.GRAVITY_LUV.get().defaultBlockState());
            var device = (FieldDevice) level.getBlockEntity(pos);
            device.tick();
            test.assertTrue(device.status == FieldDevice.Status.LINK, "Unowned core drew station EU");
            device.assign(owner);
            device.tick();
            var network = StationPressure.sealedCells(level, station);
            int expected = FieldTier.LuV.demand(false, 100, network.size());
            test.assertTrue(device.status == FieldDevice.Status.STATION && device.demand == expected
                    && station.energy == FieldDevice.RESERVE + 50_000 - expected
                    && SpaceFields.gravity(level, base.offset(1, 1, 1)) && !SpaceFields.gravity(level, pos),
                    "Central core charged incorrectly or reached the exterior");
            var snapshot = new CompoundTag();
            SpaceFields.writeStation(level, base, snapshot);
            var remote = snapshot.getList("CentralFields", 10);
            test.assertTrue(remote.size() == 1 && remote.getCompound(0).getInt("Strength") == 100
                    && SpaceFields.Field.readCells(remote.getCompound(0)).equals(network),
                    "Station snapshot lost its sealed rooms");
            station.energy = FieldDevice.RESERVE + 1;
            device.tick();
            test.assertTrue(device.active == null && station.energy == FieldDevice.RESERVE + 1,
                    "Core consumed emergency power or left a stale field");
            station.energy += 50_000;
            device.tick();
            test.assertTrue(device.active != null, "Station power did not recover");
            level.removeBlock(base.offset(-1, 2, 3), false);
            StationPressure.invalidate(level, station);
            device.command(2);
            device.tick();
            test.assertTrue(!SpaceFields.gravity(level, base.offset(1, 1, 1))
                    && SpaceFields.gravity(level, base.offset(1, 1, 24)), "Breach crossed a sealed bulkhead");
        } finally {
            level.removeBlock(pos, false);
            cells.forEach(p -> level.removeBlock(p, false));
            station.status = StationData.Status.DAMAGED;
        }
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void mixedTierOverlapAndThermalShutdown(GameTestHelper test) {
        var level = orbit(test);
        var pos = new BlockPos(192, 288, 16);
        var heater = pos.east();
        var smaller = pos.west();
        try {
            level.setBlockAndUpdate(pos, SpaceDevices.GRAVITY_IV.get().defaultBlockState());
            level.setBlockAndUpdate(smaller, SpaceDevices.GRAVITY_GENERATOR.get().defaultBlockState());
            level.setBlockAndUpdate(heater, SpaceDevices.HEATER_IV.get().defaultBlockState());
            var core = (FieldDevice) level.getBlockEntity(pos);
            core.command(2);
            power(level, pos);
            power(level, smaller);
            power(level, heater);
            test.assertTrue(SpaceFields.gravityPercent(level, pos) == 100
                    && SpaceFields.gravityPercent(level, pos.offset(-15, 16, 16)) == 75
                    && !SpaceFields.gravity(level, pos.west(16)), "Mixed field boundary or strength incorrect");
            level.removeBlock(smaller, false);
            var heat = (FieldDevice) level.getBlockEntity(heater);
            test.assertTrue(SpaceFields.gravityPercent(level, pos) == 75 && SpaceFields.heated(level, pos)
                    && heat.demand == 1024 && !heat.command(3), "Heating changed local gravity");
            heat.energy = 0;
            heat.tick();
            test.assertTrue(!SpaceFields.heated(level, pos) && SpaceFields.gravityPercent(level, pos) == 75,
                    "Thermal shutdown lost gravity or retained heat");
        } finally {
            level.removeBlock(smaller, false);
            level.removeBlock(heater, false);
            level.removeBlock(pos, false);
        }
        test.succeed();
    }

    private static void climateTick(FakePlayer player) {
        PlanetClimate.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, player));
    }

    private static ServerLevel orbit(GameTestHelper test) {
        var level = test.getLevel().getServer().getLevel(SpaceDimension.SPACE_DIMENSION);
        if (level == null) throw new IllegalStateException("Builtin orbital test dimension unavailable");
        return level;
    }

    private SpaceGameTests() {}
}
