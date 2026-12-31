package cn.minerealms.ImmersiveAstra.space;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.dimension.FlightGravity;
import cn.minerealms.ImmersiveAstra.environment.settlement.HabitatCivic;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.BlockHitResult;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.dimension.SpaceDimension;
import cn.minerealms.ImmersiveAstra.environment.PlanetClimate;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitPower;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import cn.minerealms.ImmersiveAstra.lunar.LunarEVA;
import cn.minerealms.ImmersiveAstra.lunar.SpaceTransit;
import cn.minerealms.ImmersiveAstra.rocket.RocketRegistry;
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
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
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

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class SpaceGameTests {
    @GameTest(template = "drift_empty", batch = "expedition_hazards")
    public static void expeditionAtmospheresDamageUnprotectedPlayers(GameTestHelper test) {
        var earth = test.getLevel().getServer().overworld();
        for (var id : List.of("asteroid_belt", "ceres", "jupiter_orbit", "europa", "ganymede", "saturn_rings",
                "enceladus", "titan", "pluto", "barnarda_c", "io")) {
            var level = testDimension(earth, "immersiveastra:" + id);
            test.assertTrue(PlanetClimate.managesExpeditionHazards(level) && PlanetClimate.lacksOxygen(level),
                    id + " did not have a managed vacuum atmosphere");
            var expected = id.equals("io") ? PlanetClimate.Regime.HOT : PlanetClimate.Regime.COLD;
            test.assertTrue(PlanetClimate.waterClimate(level) == expected, id + " had the wrong temperature regime");
        }
        test.assertTrue(!PlanetClimate.managesExpeditionHazards(earth), "The Overworld was assigned expedition hazards");

        var ceres = testDimension(earth, "immersiveastra:ceres");
        var heater = new BlockPos(256, ceres.getMaxBuildHeight() - 8, 256);
        var explorer = survivalExplorer(ceres, heater.east());
        tickExplorer(explorer, 10);
        test.assertTrue(explorer.isFullyFrozen() && explorer.getHealth() == 19,
                "Ceres cold expected 19 health and full frost, got " + explorer.getHealth() + " and " + explorer.getTicksFrozen());

        ceres.setBlockAndUpdate(heater, SpaceDevices.HEATER.get().defaultBlockState());
        try {
            power(ceres, heater);
            tickExplorer(explorer, 20);
            test.assertTrue(!explorer.isFullyFrozen() && explorer.getHealth() == 19
                            && explorer.getAirSupply() == explorer.getMaxAirSupply() - 30,
                    "The heater did not remove frost while leaving the vacuum intact");
        } finally {
            ceres.removeBlock(heater, false);
        }

        var coldSuit = new ItemStack(LunarContent.COLD_EVA_SUIT.get());
        explorer.setItemSlot(EquipmentSlot.CHEST, coldSuit);
        tickExplorer(explorer, 269);
        test.assertTrue(explorer.getHealth() == 19 && explorer.getAirSupply() == 1,
                "An unpowered cold suit should block cold and leave the air reserve counting down");
        tickExplorer(explorer, 1);
        test.assertTrue(explorer.getAirSupply() == 0 && explorer.getHealth() == 17,
                "Depleted air should cost two health points");
        EvaSuitPower.receive(coldSuit, 2048, false);
        tickExplorer(explorer, 20);
        test.assertTrue(explorer.getHealth() == 17 && explorer.getAirSupply() == explorer.getMaxAirSupply()
                        && LunarEVA.remainingSeconds(coldSuit) == LunarEVA.CAPACITY_SECONDS - 1
                        && EvaSuitPower.get(coldSuit) == 1536,
                "A supplied suit should restore air and spend one cartridge second and 512 EU");

        var io = testDimension(earth, "immersiveastra:io");
        var visitor = survivalExplorer(io, heater.east());
        tickExplorer(visitor, 10);
        test.assertTrue(visitor.isOnFire() && visitor.getHealth() == 19, "Io did not inflict direct heat damage");
        visitor.setItemSlot(EquipmentSlot.CHEST, new ItemStack(LunarContent.HEAT_EVA_SUIT.get()));
        tickExplorer(visitor, 20);
        test.assertTrue(!visitor.isOnFire() && visitor.getHealth() == 19
                        && visitor.getAirSupply() == visitor.getMaxAirSupply() - 30,
                "The heat suit should stop heat damage while an unpowered suit stays without air");

        var cabin = RocketRegistry.ELEVATOR_CABIN.get().create(io);
        cabin.setPos(Vec3.atBottomCenterOf(heater.east()));
        visitor.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        test.assertTrue(visitor.startRiding(cabin, true), "Could not board the test cabin");
        tickExplorer(visitor, 20);
        test.assertTrue(visitor.getHealth() == 19 && visitor.getAirSupply() == visitor.getMaxAirSupply(),
                "A pressurized cabin should supply air and protect against heat");
        SpaceTransit.authorized(visitor::stopRiding);

        var exposed = survivalExplorer(io, heater.east(2));
        exposed.setAirSupply(1);
        tickExplorer(exposed, 10);
        test.assertTrue(exposed.getHealth() == 19 && exposed.getAirSupply() == 0,
                "Expected heat injury and depleted air, got " + exposed.getHealth() + " health and " + exposed.getAirSupply() + " air");
        tickExplorer(exposed, 10);
        test.assertTrue(exposed.getHealth() == 17,
                "Suffocation should also injure a heat-damaged player, got " + exposed.getHealth() + " health");
        tickExplorer(exposed, 10);
        test.assertTrue(exposed.getHealth() == 16,
                "Heat should also injure a suffocating player, got " + exposed.getHealth() + " health");
        test.succeed();
    }

    private static ServerPlayer survivalExplorer(ServerLevel level, BlockPos pos) {
        var profile = new GameProfile(UUID.randomUUID(), "ClimateProbe");
        var player = new ServerPlayer(level.getServer(), level, profile);
        player.connection = new FakePlayer(level, profile).connection;
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(Vec3.atBottomCenterOf(pos));
        player.setNoGravity(true);
        player.getFoodData().setFoodLevel(6);
        level.getChunkAt(pos);
        // Run the normal server-side join immunity down before simulating exposure.
        for (int tick = 0; tick < 60; tick++) player.tick();
        return player;
    }

    private static void tickExplorer(ServerPlayer player, int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            player.tickCount++;
            player.tick();
            player.doTick();
        }
    }

    @GameTest(template = "drift_empty", batch = "planet_climate")
    public static void planetaryWaterAndSnowFollowLocalClimate(GameTestHelper test) {
        var server = test.getLevel().getServer();
        var earth = server.overworld();
        var cold = testDimension(earth, "gcyr:mars");
        var moon = testDimension(earth, "gcyr:luna");
        var hot = testDimension(earth, "immersiveastra:io");
        var hotVacuum = testDimension(earth, "gcyr:venus");
        checkClimateBlock(test, earth, Blocks.WATER, Blocks.WATER);
        checkClimateBlock(test, cold, Blocks.WATER, Blocks.ICE);
        checkClimateBlock(test, moon, Blocks.WATER, Blocks.ICE);
        checkClimateBlock(test, hot, Blocks.PACKED_ICE, Blocks.WATER);
        checkClimateBlock(test, hotVacuum, Blocks.ICE, Blocks.AIR);

        var snow = Biome.Precipitation.SNOW;
        test.assertTrue(SpaceEnvironment.precipitation(earth, snow) == snow, "Overworld snow is still allowed");
        test.assertTrue(SpaceEnvironment.precipitation(cold, snow) == Biome.Precipitation.NONE
                && SpaceEnvironment.precipitation(cold, Biome.Precipitation.RAIN) == Biome.Precipitation.RAIN,
                "Alien snowfall should be suppressed without turning rain into snow");
        var biome = server.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.SNOWY_PLAINS).value();
        var pos = new BlockPos(8, cold.getMaxBuildHeight() - 5, 8);
        test.assertTrue(!biome.shouldSnow(cold, pos), "Natural snowfall must not place snow layers on an alien surface");
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "zero_gravity_controls")
    public static void zeroGravityThrustReversesDrift(GameTestHelper test) {
        var earth = test.getLevel().getServer().overworld();
        var orbit = testDimension(earth, "immersiveastra:saturn_rings");
        var pilot = new FakePlayer(orbit, new GameProfile(UUID.randomUUID(), "MicrogravityProbe"));
        pilot.setPos(.5, 200, .5);
        test.assertTrue(pilot.isNoGravity() && PlanetRegistry.weightless(pilot), "No downwards pull should be added");
        double speed = 0;
        for (int i = 0; i < 4; i++) speed = FlightGravity.verticalThrust(speed, true, false);
        test.assertTrue(speed > .18, "Jump must steer upward");
        for (int i = 0; i < 4; i++) speed = FlightGravity.verticalThrust(speed, false, true);
        test.assertTrue(speed < -.18, "Sneak must reverse upward drift and steer down");
        for (int i = 0; i < 4; i++) speed = FlightGravity.verticalThrust(speed, true, true);
        test.assertTrue(speed == 0, "Holding both vertical controls must brake");
        test.succeed();
    }

    private static ServerLevel testDimension(ServerLevel earth, String id) {
        return java.util.Objects.requireNonNull(earth.getServer().getLevel(
                ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(id))));
    }

    private static void checkClimateBlock(GameTestHelper test, ServerLevel level, net.minecraft.world.level.block.Block placed,
                                          net.minecraft.world.level.block.Block expected) {
        BlockPos pos = new BlockPos(8, level.getMaxBuildHeight() - 5, 8);
        var original = level.getBlockState(pos);
        try {
            level.setBlockAndUpdate(pos, placed.defaultBlockState());
            test.assertTrue(level.getBlockState(pos).is(expected), "Incorrect phase change in " + level.dimension().location());
        } finally {
            level.setBlockAndUpdate(pos, original);
        }
    }

    @GameTest(template = "drift_empty", batch = "sleeping_bag")
    public static void sleepingBagPreservesSpawnOnCeres(GameTestHelper test) {
        var server = test.getLevel().getServer();
        var earth = server.overworld();
        var ceres = java.util.Objects.requireNonNull(server.getLevel(ResourceKey.create(
                Registries.DIMENSION, ResourceLocation.parse("immersiveastra:ceres"))));
        test.assertTrue(!ceres.dimensionType().natural() && !ceres.dimensionType().bedWorks(),
                "The fixture must use a dimension that normally refuses beds");
        BlockPos head = new BlockPos(8, ceres.getMaxBuildHeight() - 7, 8);
        BlockPos foot = head.south();
        var bag = HabitatCivic.SLEEPING_BAG.get();
        var state = bag.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        ceres.setBlockAndUpdate(head.below(), Blocks.STONE.defaultBlockState());
        ceres.setBlockAndUpdate(foot.below(), Blocks.STONE.defaultBlockState());
        ceres.setBlockAndUpdate(head, state.setValue(BedBlock.PART, BedPart.HEAD));
        ceres.setBlockAndUpdate(foot, state.setValue(BedBlock.PART, BedPart.FOOT));

        var player = new FakePlayer(ceres, new GameProfile(UUID.randomUUID(), "CeresSleeper"));
        player.setPos(foot.getX() + .5, foot.getY(), foot.getZ() + 1.5);
        BlockPos originalSpawn = earth.getSharedSpawnPos();
        player.setRespawnPosition(earth.dimension(), originalSpawn, 0, false, false);
        long originalTime = ceres.getDayTime();
        try {
            ceres.setDayTime(18000);
            ceres.updateSkyBrightness();
            ceres.getBlockState(foot).use(ceres, player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(foot), Direction.UP, foot, false));
            test.assertTrue(player.isSleeping() && ceres.getBlockState(head).getValue(BedBlock.OCCUPIED),
                    "Sleeping bag did not start real sleep in a dimension that forbids beds");
            test.assertTrue(originalSpawn.equals(player.getRespawnPosition())
                    && earth.dimension().equals(player.getRespawnDimension()), "Sleeping bag replaced the respawn point");
            test.assertTrue(ceres.getBlockState(head).is(bag) && ceres.getBlockState(foot).is(bag),
                    "The sleeping bag must never explode");
            player.stopSleepInBed(true, false);
            test.assertTrue(!ceres.getBlockState(head).getValue(BedBlock.OCCUPIED), "Waking must free the bag");
        } finally {
            if (player.isSleeping()) player.stopSleepInBed(true, false);
            ceres.setDayTime(originalTime);
            ceres.updateSkyBrightness();
            ceres.removeBlock(head, false);
            ceres.removeBlock(foot, false);
            ceres.removeBlock(head.below(), false);
            ceres.removeBlock(foot.below(), false);
        }
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "expedition_calendar", timeoutTicks = 180)
    public static void planetCalendarsAdvanceIndependently(GameTestHelper test) {
        var server = test.getLevel().getServer();
        var earth = server.overworld();
        var ceres = java.util.Objects.requireNonNull(server.getLevel(ResourceKey.create(
                Registries.DIMENSION, ResourceLocation.parse("immersiveastra:ceres"))));
        test.assertTrue(!ceres.dimensionType().hasFixedTime(), "Ceres must have a running sky");

        long earthStart = earth.getDayTime();
        long ceresStart = ceres.getDayTime();
        var daylightRule = earth.getGameRules().getRule(GameRules.RULE_DAYLIGHT);
        boolean originalDaylight = daylightRule.get();
        daylightRule.set(true, null);
        ceres.setDayTime(17000);
        test.assertTrue(ceres.dayTime() == 17000, "Ceres sky must read its local clock");
        test.assertTrue(earth.getDayTime() == earthStart, "Changing Ceres also changed Earth");
        long tickStart = earth.getGameTime();

        test.runAfterDelay(80, () -> {
            long elapsed = earth.getGameTime() - tickStart;
            long earthTime = earth.getDayTime();
            long ceresTime = ceres.getDayTime();
            daylightRule.set(false, null);
            test.runAfterDelay(20, () -> {
                try {
                    test.assertTrue(earthTime - earthStart == 2 * elapsed, "Earth needs two calendar units per server tick");
                    long expectedCeres = Math.round(elapsed * 24000.0 / 4538);
                    test.assertTrue(Math.abs(ceresTime - 17000 - expectedCeres) <= 1, "Ceres advances at its own solar-day rate");
                    test.assertTrue(earth.getDayTime() == earthTime && ceres.getDayTime() == ceresTime,
                            "Disabling the daylight cycle should stop both calendars");
                } finally {
                    daylightRule.set(originalDaylight, null);
                    earth.setDayTime(earthStart);
                    ceres.setDayTime(ceresStart);
                }
                test.succeed();
            });
        });
    }
    @GameTest(template = "drift_empty", batch = "expedition_gravity", timeoutTicks = 120)
    public static void expeditionGravityScalesEntityMotion(GameTestHelper test) {
        var server = test.getLevel().getServer();
        var earth = gravitySample(server.overworld());
        test.assertTrue(earth.x < 0 && earth.y < 0 && earth.z < 0, "The Earth gravity reference did not fall");
        var expected = Map.ofEntries(
                Map.entry("asteroid_belt", 0.0), Map.entry("jupiter_orbit", 0.0), Map.entry("saturn_rings", 0.0),
                Map.entry("ceres", 0.0), Map.entry("enceladus", 0.0), Map.entry("io", 0.20),
                Map.entry("europa", 0.20), Map.entry("ganymede", 0.20), Map.entry("titan", 0.20),
                Map.entry("pluto", 0.0632), Map.entry("barnarda_c", 1.0));
        for (var entry : expected.entrySet()) {
            var id = ResourceLocation.fromNamespaceAndPath(IA.MODID, entry.getKey());
            var level = server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
            test.assertTrue(level != null, "Missing expedition dimension " + id);
            double scale = entry.getValue();
            test.assertTrue(PlanetRegistry.gravityScale(level) == scale, "Incorrect gravity setting for " + id);
            var measured = gravitySample(level);
            test.assertTrue(measured.distanceToSqr(earth.scale(scale)) < 1e-10,
                    "Mob, item or projectile had incorrect gravity in " + id + ": " + measured
                            + ", expected " + earth.scale(scale));
        }
        test.succeed();
    }

    private static Vec3 gravitySample(ServerLevel level) {
        double y = level.getMaxBuildHeight() - 4;
        var pig = EntityType.PIG.create(level);
        pig.moveTo(0.5, y, 0.5, 0, 0);
        pig.travel(Vec3.ZERO);
        var item = new ItemEntity(level, 0.5, y, 0.5, new ItemStack(Items.STONE));
        item.setDeltaMovement(Vec3.ZERO);
        item.tick();
        var snowball = new Snowball(level, 0.5, y, 0.5);
        snowball.tick();
        return new Vec3(pig.getDeltaMovement().y, item.getDeltaMovement().y, snowball.getDeltaMovement().y);
    }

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
        if (!net.minecraftforge.fml.ModList.get().isLoaded("gtceu")) { test.succeed(); return; }
        FieldRecipes.check(test);
    }

    private static final class FieldRecipes {
        static void check(GameTestHelper test) {
            var recipes = test.getLevel().getRecipeManager().getRecipes();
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
                        || !recipe.getId().getNamespace().equals(IA.MODID)) continue;
                String path = recipe.getId().getPath();
                long voltage = com.gregtechceu.gtceu.api.recipe.RecipeHelper.getRealEUt(gt).voltage();
                if (voltage > FieldTier.IV.voltage && voltage <= FieldTier.LuV.voltage
                        && gt.getType() != GTRecipeTypes.SCANNER_RECIPES) {
                    // Launch kits and planetary process chains may use ordinary machines at this tier.
                    boolean field = gt.getOutputContents(cap).stream().anyMatch(c -> c.content instanceof Ingredient ing
                            && java.util.Arrays.stream(ing.getItems()).anyMatch(stack -> expected.containsValue(stack.getItem())));
                    test.assertTrue(!field || gt.getType() == line, "Non-assembly LuV field recipe " + path);
                }
                if (path.endsWith("orbital/astral/observatory_pollution") || path.endsWith("orbital/rift_gate")
                        || path.endsWith("orbital/rift_reagent")) {
                    test.assertTrue(gt.getType() == line && !gt.getOutputContents(cap).isEmpty(), "LuV bypass " + path);
                }
            }
            test.succeed();
        }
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
            // Decks are connected by default. Close the narrowest passage between the two rooms by hand.
            var passage = network.stream().filter(p -> p.getZ() > 4 && p.getZ() < 24)
                    .collect(java.util.stream.Collectors.groupingBy(BlockPos::getZ)).values().stream()
                    .min(java.util.Comparator.comparingInt(List::size)).orElseThrow();
            for (var p : passage) {
                cells.add(base.offset(p));
                level.setBlockAndUpdate(base.offset(p), shell);
            }
            level.removeBlock(base.offset(-1, 2, 3), false);
            StationPressure.invalidate(level, station);
            device.command(2);
            device.tick();
            test.assertTrue(!SpaceFields.gravity(level, base.offset(1, 1, 1))
                    && SpaceFields.gravity(level, base.offset(1, 1, 24)), "Breach crossed a sealed bulkhead at " + passage
                            + ", front " + SpaceFields.gravity(level, base.offset(1, 1, 1)) + ", rear "
                            + SpaceFields.gravity(level, base.offset(1, 1, 24)));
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
