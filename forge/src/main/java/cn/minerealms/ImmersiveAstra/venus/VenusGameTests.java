package cn.minerealms.ImmersiveAstra.venus;

import argent_matter.gcyr.common.data.tag.GCYRTags;
import argent_matter.gcyr.common.entity.data.EntityOxygenSystem;
import argent_matter.gcyr.common.entity.data.EntityTemperatureSystem;
import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.environment.PlanetClimate;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitPower;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import cn.minerealms.ImmersiveAstra.lunar.LunarEVA;
import com.mojang.authlib.GameProfile;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class VenusGameTests {
    @GameTest(template = "venus_underground_base", batch = "offworld_thief_survival")
    public static void planetaryThievesSurviveTheirLocalAtmospheres(GameTestHelper test) {
        if (!ModList.get().isLoaded("astrathief") || !ModList.get().isLoaded("gcyr")) {
            test.succeed();
            return;
        }

        var server = test.getLevel().getServer();
        var mars = Objects.requireNonNull(server.getLevel(ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.fromNamespaceAndPath("gcyr", "mars"))));
        var venus = Objects.requireNonNull(server.getLevel(ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.fromNamespaceAndPath("gcyr", "venus"))));
        assertThiefProtection(test, mars, "martian_thief");
        assertThiefProtection(test, venus, "venusian_thief");
        test.succeed();
    }

    private static void assertThiefProtection(GameTestHelper test, ServerLevel level, String kind) {
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("astrathief", kind)).orElseThrow();
        var thief = (LivingEntity) Objects.requireNonNull(type.create(level));
        var outside = new BlockPos(8, level.getMaxBuildHeight() - 16, 8);
        level.getChunkAt(outside);
        thief.setPos(Vec3.atBottomCenterOf(outside));
        test.assertTrue(!EntityOxygenSystem.levelHasOxygen(level), "The " + kind + " test requires an unbreathable atmosphere");
        test.assertTrue(type.is(GCYRTags.EntityTypes.IGNORE_OXYGEN) && type.is(GCYRTags.EntityTypes.IGNORE_TEMPERATURE),
                kind + " lost its native environmental protection tags");
        float health = thief.getHealth();
        EntityOxygenSystem.oxygenTick(thief, level);
        EntityTemperatureSystem.temperatureTick(thief, level);
        test.assertTrue(thief.getHealth() == health && !thief.isOnFire() && thief.getTicksFrozen() == 0
                        && thief.getAirSupply() == thief.getMaxAirSupply(),
                kind + " was harmed by its home atmosphere");
    }

    @GameTest(template = "venus_underground_base", batch = "venus_resident_aid", timeoutTicks = 350)
    public static void venusResidentsArmAndTreatEachOtherFromLocalStorage(GameTestHelper test) {
        var pos = new BlockPos(7, 45, 7);
        for (var block : BlockPos.betweenClosed(pos.offset(-5, -1, -4), pos.offset(5, 3, 4))) {
            test.setBlock(block, block.getY() == pos.getY() - 1 || block.getY() == pos.getY() + 3 ? Blocks.STONE : Blocks.AIR);
        }
        var resident = test.spawn(VenusContent.RESIDENT.get(), pos);
        // Residents receive a kit when they join the world. This one has lost it.
        for (var slot : EquipmentSlot.values()) resident.setItemSlot(slot, ItemStack.EMPTY);
        var patient = test.spawnWithNoFreeWill(VenusContent.RESIDENT.get(), pos.south(3));
        var outsider = test.spawnWithNoFreeWill(VenusContent.RESIDENT.get(), pos.east(3));
        var trappedPos = pos.offset(2, 0, -2);
        for (var side : Direction.Plane.HORIZONTAL) {
            for (int y = 0; y <= 2; y++) {
                test.setBlock(trappedPos.relative(side).above(y), Blocks.STONE);
            }
        }
        var trapped = test.spawnWithNoFreeWill(VenusContent.RESIDENT.get(), trappedPos);
        trapped.setNoAi(true);
        var home = test.absolutePos(pos);
        resident.restrictTo(home, 12);
        patient.restrictTo(home, 12);
        outsider.restrictTo(home.east(40), 12);
        trapped.restrictTo(home, 12);
        patient.setHealth(4);
        outsider.setHealth(2);
        trapped.setHealth(2);
        var chestPos = pos.west(3);
        test.setBlock(chestPos, Blocks.CHEST);
        var chest = (ChestBlockEntity) test.getBlockEntity(chestPos);
        chest.setItem(0, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 2));
        chest.setItem(1, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HEALING));
        chest.setItem(2, new ItemStack(Items.IRON_SWORD));
        chest.setItem(3, new ItemStack(Items.IRON_CHESTPLATE));
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(patient.getHealth() == 8 && trapped.getHealth() == 2
                                && outsider.getHealth() == 2 && chest.getItem(1).isEmpty(),
                        "Venus resident failed to carry medicine to its own settlement's patient"))
                .thenWaitUntil(() -> test.assertTrue(resident.getMainHandItem().is(Items.IRON_SWORD)
                                && resident.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE)
                                && chest.getItem(2).isEmpty() && chest.getItem(3).isEmpty(),
                        "Venus resident failed to arm from the nearby chest. Holding " + resident.getMainHandItem() + ", wearing "
                                + resident.getItemBySlot(EquipmentSlot.CHEST) + ", chest " + chest.getItem(2) + " " + chest.getItem(3)
                                + ", at " + resident.position().subtract(Vec3.atBottomCenterOf(home))))
                .thenExecute(() -> {
                    chest.setItem(4, new ItemStack(Items.BREAD));
                    patient.setHealth(patient.getMaxHealth());
                    resident.setHealth(8);
                })
                .thenWaitUntil(() -> test.assertTrue(resident.getHealth() == 10.5F && chest.getItem(4).isEmpty()
                                && chest.getItem(0).is(Items.ENCHANTED_GOLDEN_APPLE) && chest.getItem(0).getCount() == 2,
                        "Venus resident failed to recover with ordinary food. Health " + resident.getHealth()
                                + ", bread " + chest.getItem(4) + ", apple " + chest.getItem(0)))
                .thenSucceed();
    }

    @GameTest(template = "venus_underground_base")
    public static void venusResidentsIgnoreFireLavaAndMagma(GameTestHelper test) {
        var resident = test.spawnWithNoFreeWill(VenusContent.RESIDENT.get(), new BlockPos(4, 2, 11));
        var damage = test.getLevel().damageSources();
        float health = resident.getHealth();
        test.assertTrue(resident.fireImmune() && !resident.hurt(damage.inFire(), 4)
                        && !resident.hurt(damage.onFire(), 4) && !resident.hurt(damage.lava(), 4)
                        && !resident.hurt(damage.hotFloor(), 4) && resident.getHealth() == health,
                "A Venus resident took damage from fire, lava or magma");
        test.succeed();
    }

    @GameTest(template = "venus_underground_base", batch = "venus_native_environment")
    public static void venusResidentsTolerateHeatAndAnoxia(GameTestHelper test) {
        if (!ModList.get().isLoaded("gcyr")) {
            test.succeed();
            return;
        }

        var venus = Objects.requireNonNull(test.getLevel().getServer().getLevel(VenusContent.VENUS));
        var surface = new BlockPos(8, venus.getMaxBuildHeight() - 16, 8);
        venus.getChunkAt(surface);
        test.assertTrue(!EntityOxygenSystem.levelHasOxygen(venus)
                        && !EntityOxygenSystem.inDistributorBubble(venus, surface),
                "The Venus exposure site should have no breathable atmosphere");

        var heatControl = Objects.requireNonNull(EntityType.COW.create(venus));
        var airControl = Objects.requireNonNull(EntityType.COW.create(venus));
        heatControl.setPos(Vec3.atBottomCenterOf(surface));
        airControl.setPos(Vec3.atBottomCenterOf(surface));
        test.assertTrue(!EntityOxygenSystem.entityHasOxygen(venus, airControl),
                "The oxygen control needs to stand in the loaded, unpressurized Venus environment");
        EntityTemperatureSystem.temperatureTick(heatControl, venus);
        EntityOxygenSystem.oxygenTick(airControl, venus);
        test.assertTrue(heatControl.getRemainingFireTicks() > 0, "The unprotected animal did not experience Venus heat");
        test.assertTrue(airControl.getAirSupply() < airControl.getMaxAirSupply(),
                "The unprotected animal did not lose air in the Venus atmosphere");

        var resident = Objects.requireNonNull(VenusContent.RESIDENT.get().create(venus));
        resident.setPos(Vec3.atBottomCenterOf(surface));
        test.assertTrue(resident.getType().is(GCYRTags.EntityTypes.IGNORE_TEMPERATURE)
                        && resident.getType().is(GCYRTags.EntityTypes.IGNORE_OXYGEN),
                "The Venus resident needs both native environmental exemptions");
        float health = resident.getHealth();
        EntityTemperatureSystem.temperatureTick(resident, venus);
        EntityOxygenSystem.oxygenTick(resident, venus);
        test.assertTrue(resident.getHealth() == health && !resident.isOnFire()
                        && resident.getAirSupply() == resident.getMaxAirSupply(),
                "Venus heat or lack of oxygen hurt an unarmored native");
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void venusResidentOpensAndClosesSupplyBarrel(GameTestHelper test) {
        var pos = new BlockPos(4, 2, 11);
        test.setBlock(pos, Blocks.BARREL);
        var barrel = (BarrelBlockEntity) test.getBlockEntity(pos);
        var resident = test.spawnWithNoFreeWill(VenusContent.RESIDENT.get(), pos.west());
        resident.getInventory().addItem(new ItemStack(Items.EMERALD, 3));
        new VenusResidentSupplies(resident).accessStore(test.getLevel(), barrel);
        var worldPos = test.absolutePos(pos);
        test.assertTrue(barrel.getItem(0).getCount() == 3
                        && test.getLevel().getBlockState(worldPos).getValue(BarrelBlock.OPEN),
                "The Venus resident did not open the barrel to put away supplies");
        test.runAfterDelay(19, () -> {
            test.assertTrue(!test.getLevel().getBlockState(worldPos).getValue(BarrelBlock.OPEN),
                    "The Venus resident left the supply barrel open");
            test.succeed();
        });
    }

    @GameTest(template = "venus_underground_base")
    public static void venusResidentEggSpawnsResident(GameTestHelper test) {
        var floor = new BlockPos(7, 0, 11);
        var pos = test.absolutePos(floor);
        var player = test.makeMockSurvivalPlayer();
        var egg = VenusContent.RESIDENT_SPAWN_EGG.get().getDefaultInstance();
        player.setItemInHand(InteractionHand.MAIN_HAND, egg);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false);
        var result = egg.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        test.assertTrue(result.consumesAction() && egg.isEmpty(), "The Venus resident spawn egg was not consumed");
        test.assertEntityPresent(VenusContent.RESIDENT.get(), floor.above());
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void existingVenusResidentsReceiveCombatTuning(GameTestHelper test) {
        var type = VenusContent.RESIDENT.get();
        var savedResident = Objects.requireNonNull(type.create(test.getLevel()));
        savedResident.getAttribute(Attributes.MAX_HEALTH).setBaseValue(22);
        savedResident.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(3);
        var oldSave = new CompoundTag();
        oldSave.put("Attributes", savedResident.getAttributes().save());
        oldSave.putFloat("Health", 15);

        var resident = Objects.requireNonNull(type.create(test.getLevel()));
        resident.readAdditionalSaveData(oldSave);
        test.assertTrue(resident.getMaxHealth() == 24 && resident.getHealth() == 15,
                "The old resident did not gain the new max health while retaining its current health");
        test.assertTrue(resident.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) == 3.5,
                "The old resident did not gain the new base attack damage");
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void venusMarketUsesEarthExports(GameTestHelper test) {
        test.assertEntityPresent(VenusContent.RESIDENT.get());
        var bounds = new AABB(test.absolutePos(BlockPos.ZERO), test.absolutePos(new BlockPos(17, 17, 15)));
        var trader = test.getLevel().getEntities(VenusContent.RESIDENT.get(), bounds, entity -> true).get(0);
        var offer = trader.getOffers().get(0);
        test.assertTrue(!offer.take(new ItemStack(Items.APPLE, 64), ItemStack.EMPTY),
                "The Venus merchant accepted an item outside the export contract");
        var samples = new ItemStack(VenusContent.EARTH_SAMPLE.get(), 4);
        test.assertTrue(offer.take(samples, ItemStack.EMPTY) && samples.isEmpty()
                        && offer.assemble().is(VenusContent.EXCHANGE_VOUCHER.get()),
                "Default Venus trade did not exchange four Earth samples for one voucher");
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void venusResidentSellsBasaltPlateForEightyEmeralds(GameTestHelper test) {
        var trader = Objects.requireNonNull(VenusContent.RESIDENT.get().create(test.getLevel()));
        var offer = trader.getOffers().stream().filter(trade -> trade.getResult().is(VenusUnderground.PLATE.get()))
                .findFirst().orElseThrow();
        var first = new ItemStack(Items.EMERALD, 64);
        var second = new ItemStack(Items.EMERALD, 16);
        test.assertTrue(offer.getBaseCostA().is(Items.EMERALD) && offer.getBaseCostA().getCount() == 64
                        && offer.getCostB().is(Items.EMERALD) && offer.getCostB().getCount() == 16
                        && !offer.take(first.copy(), second.copyWithCount(15)),
                "The basalt plate offer did not require exactly eighty emeralds in two valid stacks");
        test.assertTrue(offer.take(first, second) && first.isEmpty() && second.isEmpty()
                        && offer.assemble().is(VenusUnderground.PLATE.get()) && offer.assemble().getCount() == 1,
                "The Venus resident did not exchange eighty emeralds for one basalt plate");
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void evaThermalRefitPreservesOxygenAndPower(GameTestHelper test) {
        var suit = new ItemStack(LunarContent.EVA_KIT.get());
        suit.getOrCreateTag().putInt("UsedSeconds", 245);
        EvaSuitPower.receive(suit, 23000, false);
        assertRefit(test, suit, "heat_eva_suit", Items.NETHER_BRICK.getDefaultInstance(), Items.MAGMA_CREAM.getDefaultInstance(),
                LunarContent.HEAT_EVA_SUIT.get().getDefaultInstance());
        assertRefit(test, suit, "cold_eva_suit", Items.WHITE_WOOL.getDefaultInstance(), Items.POWDER_SNOW_BUCKET.getDefaultInstance(),
                LunarContent.COLD_EVA_SUIT.get().getDefaultInstance());
        test.succeed();
    }

    private static void assertRefit(GameTestHelper test, ItemStack suit, String id, ItemStack template, ItemStack addition,
                                    ItemStack expected) {
        var recipe = (SmithingRecipe)test.getLevel().getRecipeManager().byKey(VenusContent.id(id)).orElseThrow();
        var result = recipe.assemble(new SimpleContainer(template, suit, addition), test.getLevel().registryAccess());
        test.assertTrue(result.is(expected.getItem()) && LunarEVA.remainingSeconds(result) == LunarEVA.CAPACITY_SECONDS - 245
                        && EvaSuitPower.get(result) == 23000,
                "Thermal EVA refit reset the cartridge or power state");
    }

    @GameTest(template = "venus_underground_base")
    public static void planetTemperatureRequiresMatchingProtection(GameTestHelper test) {
        var home = exposedPlayer(test.getLevel());
        apply(home);
        test.assertTrue(home.getRemainingFireTicks() <= 0 && home.getTicksFrozen() == 0,
                "Temperate overworld required protective gear");
        if (ModList.get().isLoaded("gcyr")) {
            var server = test.getLevel().getServer();
            var venus = exposedPlayer(Objects.requireNonNull(server.getLevel(VenusContent.VENUS)));
            apply(venus);
            test.assertTrue(venus.getRemainingFireTicks() > 0 && venus.getTicksFrozen() == 0,
                    "Unprotected Venus surface did not set the player on fire");
            venus.clearFire();
            venus.setItemSlot(EquipmentSlot.CHEST, new ItemStack(LunarContent.COLD_EVA_SUIT.get()));
            apply(venus);
            test.assertTrue(venus.getRemainingFireTicks() > 0, "Cold armor prevented Venus heat");
            venus.clearFire();
            venus.setItemSlot(EquipmentSlot.CHEST, new ItemStack(LunarContent.HEAT_EVA_SUIT.get()));
            apply(venus);
            test.assertTrue(venus.getRemainingFireTicks() <= 0, "Heat armor did not prevent ignition");

            var lunaKey = ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("gcyr", "luna"));
            var luna = exposedPlayer(Objects.requireNonNull(server.getLevel(lunaKey)));
            apply(luna);
            test.assertTrue(luna.getTicksFrozen() >= luna.getTicksRequiredToFreeze(), "Unprotected lunar cold did not cause freezing");
            luna.setTicksFrozen(0);
            luna.setItemSlot(EquipmentSlot.CHEST, new ItemStack(LunarContent.COLD_EVA_SUIT.get()));
            apply(luna);
            test.assertTrue(luna.getTicksFrozen() == 0, "Cold armor did not prevent lunar freezing");
        }
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void heatSuitBlocksFireSources(GameTestHelper test) {
        var player = exposedPlayer(test.getLevel());
        var damage = player.damageSources();
        for (var source : java.util.List.of(damage.lava(), damage.inFire(), damage.onFire(), damage.hotFloor())) {
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(LunarContent.COLD_EVA_SUIT.get()));
            var unprotected = new LivingAttackEvent(player, source, 4);
            PlanetClimate.preventFireDamage(unprotected);
            test.assertTrue(!unprotected.isCanceled(), "Cold suit blocked fire damage");
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(LunarContent.HEAT_EVA_SUIT.get()));
            player.setSecondsOnFire(5);
            var protectedAttack = new LivingAttackEvent(player, source, 4);
            PlanetClimate.preventFireDamage(protectedAttack);
            test.assertTrue(protectedAttack.isCanceled() && player.getRemainingFireTicks() <= 0,
                    "Heat suit failed to stop damage and extinguish " + source.getMsgId());
        }
        var villager = test.spawnWithNoFreeWill(EntityType.VILLAGER, 6, 1, 11);
        villager.setItemSlot(EquipmentSlot.CHEST, new ItemStack(LunarContent.COLD_EVA_SUIT.get()));
        var coldSuitVillager = new LivingAttackEvent(villager, damage.lava(), 4);
        PlanetClimate.preventFireDamage(coldSuitVillager);
        test.assertTrue(!coldSuitVillager.isCanceled(), "Cold suit shielded a villager from lava");
        villager.setItemSlot(EquipmentSlot.CHEST, new ItemStack(LunarContent.HEAT_EVA_SUIT.get()));
        villager.setSecondsOnFire(5);
        var heatSuitVillager = new LivingAttackEvent(villager, damage.lava(), 4);
        PlanetClimate.preventFireDamage(heatSuitVillager);
        test.assertTrue(heatSuitVillager.isCanceled() && villager.getRemainingFireTicks() <= 0,
                "A villager's heat suit failed to stop lava damage and extinguish the fire");
        var drowning = new LivingAttackEvent(player, damage.drown(), 4);
        PlanetClimate.preventFireDamage(drowning);
        test.assertTrue(!drowning.isCanceled(), "Heat suit blocked drowning damage");
        player.setSecondsOnFire(5);
        player.tickCount = 11;
        apply(player);
        test.assertTrue(player.getRemainingFireTicks() <= 0, "Heat suit left the player burning between climate checks");
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void venusNativesWithstandLavaAndFire(GameTestHelper test) {
        var resident = test.spawnWithNoFreeWill(VenusContent.RESIDENT.get(), 6, 1, 11);
        var glider = test.spawnWithNoFreeWill(VenusContent.GLIDER.get(), 6, 2, 11);
        for (var mob : java.util.List.of(resident, glider)) {
            float health = mob.getHealth();
            var damage = mob.damageSources();
            for (var source : java.util.List.of(damage.lava(), damage.inFire(), damage.onFire(), damage.hotFloor())) {
                test.assertTrue(!mob.hurt(source, 4) && mob.getHealth() == health,
                        "Venus native took damage from " + source.getMsgId());
            }
        }
        test.succeed();
    }

    @GameTest(template = "venus_underground_base", batch = "venus_resident_defense", timeoutTicks = 140)
    public static void venusResidentDefendsAndRecovers(GameTestHelper test) {
        var level = test.getLevel();
        // Neighbours are found through the entity lookup, which a freshly loaded chunk does not serve yet.
        test.startSequence().thenWaitUntil(() -> {
            for (var corner : new BlockPos[]{BlockPos.ZERO, new BlockPos(9, 1, 11), new BlockPos(16, 1, 14)})
                test.assertTrue(level.isPositionEntityTicking(test.absolutePos(corner)), "The base is not ticking at " + corner);
        }).thenExecute(() -> defendAndRecover(test, level));
    }

    private static void defendAndRecover(GameTestHelper test, net.minecraft.server.level.ServerLevel level) {
        var residents = level.getEntities(VenusContent.RESIDENT.get(),
                new AABB(test.absolutePos(BlockPos.ZERO), test.absolutePos(new BlockPos(17, 17, 15))), entity -> true);
        for (var templateResident : residents) templateResident.discard();
        var resident = test.spawn(VenusContent.RESIDENT.get(), 7, 1, 11);
        var neighbor = test.spawnWithNoFreeWill(VenusContent.RESIDENT.get(), 9, 1, 11);
        resident.getInventory().addItem(Items.ENCHANTED_GOLDEN_APPLE.getDefaultInstance());
        resident.getInventory().addItem(Items.COOKED_BEEF.getDefaultInstance());
        var neutral = test.makeMockSurvivalPlayer();
        neutral.setPos(resident.getX() + 1, resident.getY(), resident.getZ());
        test.assertTrue(resident.getTarget() == null, "Resident attacked an unprovoking player");

        test.assertTrue(resident.canPickUpLoot() && resident.wantsToPickUp(Items.IRON_SWORD.getDefaultInstance())
                        && resident.wantsToPickUp(Items.EMERALD.getDefaultInstance()),
                "Resident did not accept equipment and valuables");
        resident.setItemSlot(EquipmentSlot.MAINHAND, Items.IRON_SWORD.getDefaultInstance());
        var threat = test.spawnWithNoFreeWill(EntityType.ZOMBIE, 7, 1, 12);
        // Only a neighbour who sees the attacker helps. The initial yaw is random and leaves it at the edge of view.
        neighbor.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, threat.getEyePosition());
        neighbor.setYHeadRot(neighbor.getYRot());
        resident.hurt(resident.damageSources().mobAttack(threat), 7);
        test.assertTrue(resident.getTarget() == threat && neighbor.getTarget() == threat,
                "Attack did not trigger individual defense and local assistance");
        float injuredHealth = resident.getHealth();
        int previousTick = resident.tickCount;
        resident.tickCount = 20;
        try {
            resident.customServerAiStep();
        } finally {
            resident.tickCount = previousTick;
        }
        test.assertTrue(resident.getHealth() > injuredHealth && !resident.getInventory()
                .hasAnyMatching(stack -> stack.is(Items.COOKED_BEEF)),
                "Resident did not recover using a meal at " + injuredHealth + " health. After recovery: " + resident.getHealth());
        test.assertTrue(resident.getInventory().hasAnyMatching(stack -> stack.is(Items.ENCHANTED_GOLDEN_APPLE)),
                "Resident ate an enchanted golden apple");
        test.runAfterDelay(65, () -> {
            test.assertTrue(!threat.isAlive() || threat.getHealth() < threat.getMaxHealth(),
                    "Resident did not land a melee strike");
            test.succeed();
        });
    }

    @GameTest(template = "venus_underground_base", batch = "venus_player_sleep")
    public static void playersUseBedsOnVenus(GameTestHelper test) {
        if (!ModList.get().isLoaded("gcyr")) {
            test.succeed();
            return;
        }

        var overworld = test.getLevel().getServer().overworld();
        var venus = Objects.requireNonNull(overworld.getServer().getLevel(VenusContent.VENUS));
        test.assertTrue(venus.dimensionType().bedWorks() && !venus.dimensionType().hasFixedTime(),
                "Venus needs working beds and a daylight cycle");

        var head = new BlockPos(8, venus.getMaxBuildHeight() - 7, 8);
        var foot = head.south();
        var bed = Blocks.WHITE_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        venus.setBlockAndUpdate(head.below(), Blocks.STONE.defaultBlockState());
        venus.setBlockAndUpdate(foot.below(), Blocks.STONE.defaultBlockState());
        venus.setBlockAndUpdate(head, bed.setValue(BedBlock.PART, BedPart.HEAD));
        venus.setBlockAndUpdate(foot, bed.setValue(BedBlock.PART, BedPart.FOOT));

        var player = new FakePlayer(venus, new GameProfile(UUID.randomUUID(), "VenusSleeper"));
        player.setPos(foot.getX() + 0.5, foot.getY(), foot.getZ() + 1.5);
        var hit = new BlockHitResult(Vec3.atCenterOf(foot), Direction.UP, foot, false);
        long savedTime = venus.getDayTime();
        long earthTime = overworld.getDayTime();
        BlockPos originalSpawn = overworld.getSharedSpawnPos();
        player.setRespawnPosition(overworld.dimension(), originalSpawn, 0, false, false);
        try {
            venus.setDayTime(1000);
            venus.updateSkyBrightness();
            venus.getBlockState(foot).use(venus, player, InteractionHand.MAIN_HAND, hit);
            test.assertTrue(!player.isSleeping() && originalSpawn.equals(player.getRespawnPosition())
                            && overworld.dimension().equals(player.getRespawnDimension()),
                    "A Venus bed must preserve the player's existing respawn point");

            venus.setDayTime(18000);
            venus.updateSkyBrightness();
            venus.getBlockState(foot).use(venus, player, InteractionHand.MAIN_HAND, hit);
            test.assertTrue(player.isSleeping() && player.getSleepingPos().orElseThrow().equals(head)
                            && venus.getBlockState(head).is(Blocks.WHITE_BED)
                            && venus.getBlockState(foot).is(Blocks.WHITE_BED),
                    "A player could not sleep without destroying the Venus bed");

            venus.setDayTime(ForgeEventFactory.onSleepFinished(venus, 24000, 18000));
            venus.updateSkyBrightness();
            test.assertTrue(venus.getDayTime() == 24000 && venus.isDay() && overworld.getDayTime() == earthTime,
                    "Completing Venus sleep should advance only Venus to dawn");
        } finally {
            if (player.isSleeping()) player.stopSleepInBed(true, false);
            venus.setDayTime(savedTime);
            venus.updateSkyBrightness();
            for (BlockPos part : new BlockPos[]{head, foot}) {
                venus.removeBlock(part, false);
                venus.removeBlock(part.below(), false);
            }
        }
        test.succeed();
    }

    @GameTest(template = "venus_underground_base", batch = "venus_resident_rest", timeoutTicks = 240)
    public static void venusResidentsUseSeparateBeds(GameTestHelper test) {
        var level = test.getLevel();
        var bounds = new AABB(test.absolutePos(BlockPos.ZERO), test.absolutePos(new BlockPos(17, 17, 15)));
        var residents = level.getEntities(VenusContent.RESIDENT.get(), bounds, entity -> true);
        test.assertTrue(residents.size() == 2, "Expected the underground base's two residents");
        long originalTime = level.getDayTime();
        level.setDayTime(13000);
        test.runAfterDelay(145, () -> {
            level.setDayTime(originalTime);
            test.assertTrue(residents.stream().allMatch(VenusResident::isSleeping)
                            && !residents.get(0).getSleepingPos().equals(residents.get(1).getSleepingPos()),
                    "Both residents must reach and occupy different beds");
            level.setDayTime(1000);
            test.runAfterDelay(10, () -> {
                level.setDayTime(originalTime);
                test.assertTrue(residents.stream().noneMatch(VenusResident::isSleeping), "Residents did not get up at daybreak");
                test.succeed();
            });
        });
    }

    private static FakePlayer exposedPlayer(ServerLevel level) {
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ThermalProbe"));
        player.setPos(0.5, level.getMaxBuildHeight() - 1.0, 0.5);
        player.tickCount = 10;
        return player;
    }

    private static void apply(FakePlayer player) {
        PlanetClimate.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, player));
    }

    private VenusGameTests() {}
}
