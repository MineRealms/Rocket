package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.fml.ModList;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class SiteGameTests {
    @GameTest(template = "lunar_mirror_array")
    public static void decodeArchive(GameTestHelper test) {
        operateSite(test, false);
    }

    @GameTest(template = "martian_pumping_station", rotationSteps = 1)
    public static void repairRotatedPump(GameTestHelper test) {
        operateSite(test, true);
    }

    private static void operateSite(GameTestHelper test, boolean pump) {
        var level = test.getLevel();
        var player = test.makeMockPlayer();
        // GameTest coordinates include the structure block one block below the template.
        test.assertEntityPresent(pump ? Civilization.LURKER.get() : Civilization.SENTRY.get());
        test.assertEntityPresent(pump ? Civilization.ENGINEER.get() : Civilization.MENDER.get());
        if (pump) test.assertEntityPresent(Civilization.PORTER.get());
        var console = test.absolutePos(new BlockPos(7, 2, 9));
        var reward = pump ? Civilization.MEMBRANE.get() : Civilization.STANDARD.get();
        use(test, player, console);
        test.assertTrue(!level.getBlockState(console).getValue(BlockStateProperties.LIT), "Misaligned site activated");
        for (int x : new int[]{4, 10}) {
            var dial = test.absolutePos(new BlockPos(x, 2, 9));
            var target = Direction.getNearest(console.getX() - dial.getX(), 0, console.getZ() - dial.getZ());
            for (int turn = 0; turn < 4 && level.getBlockState(dial).getValue(DialBlock.FACING) != target; turn++)
                use(test, player, dial);
        }
        if (pump) {
            use(test, player, console);
            test.assertTrue(!level.getBlockState(console).getValue(BlockStateProperties.LIT), "Pump accepted missing seal");
            player.getAbilities().instabuild = false;
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COPPER_INGOT, 2));
        }
        use(test, player, console);
        test.assertTrue(level.getBlockState(console).getValue(BlockStateProperties.LIT), "Console failed to activate");
        use(test, player, console);
        test.assertTrue(player.getInventory().countItem(reward) == 1, "Expected exactly one reward");
        if (pump) {
            test.assertTrue(player.getInventory().countItem(Items.COPPER_INGOT) == 1, "Expected one consumed seal");
            var outlet = new BlockPos(7, 2, 10);
            test.setBlock(outlet, Blocks.CAULDRON);
            use(test, player, console);
            var basin = test.getBlockState(outlet);
            test.assertTrue(player.getInventory().countItem(reward) == 1, "Refilling dispensed another membrane");
            var porter = level.getEntities(Civilization.PORTER.get(), new net.minecraft.world.phys.AABB(console).inflate(8), mob -> true).get(0);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CLAY_BALL, 3));
            porter.mobInteract(player, InteractionHand.MAIN_HAND);
            test.assertTrue(player.getInventory().countItem(Items.BREAD) == 1 && player.getInventory().countItem(Items.CLAY_BALL) == 0,
                    "Porter failed to trade after the repair");
            test.assertTrue(basin.is(Blocks.WATER_CAULDRON) && basin.getValue(LayeredCauldronBlock.LEVEL) == 3, "Empty outlet");
        }
        test.succeed();
    }

    @GameTest(template = "lunar_mirror_array")
    public static void findPlanetarySites(GameTestHelper test) {
        if (ModList.get().isLoaded("gcyr")) {
            verifyNaturalSite(test, "luna", "lunar_mirror_array", Civilization.ARCHIVE.get());
            verifyNaturalSite(test, "mars", "martian_pumping_station", Civilization.PUMP.get());
            verifyNaturalSite(test, "luna", "lunar_interferometer", Civilization.SEISMOMETER.get());
            verifyNaturalSite(test, "luna", "lunar_occult_cloister", Civilization.TABLET.get());
            verifyNaturalSite(test, "mars", "martian_ice_exchange", Civilization.MANIFEST.get());
            verifyNaturalSite(test, "mars", "martian_ventilation_works", Civilization.GOVERNOR.get());
            verifyNaturalSite(test, "luna", "lunar_shadow_scriptorium", Civilization.TABLET.get());
            verifyNaturalSite(test, "luna", "lunar_beacon_foundry", Civilization.ARCHIVE.get());
            verifyNaturalSite(test, "mars", "martian_courtyard_habitat", Civilization.GOVERNOR.get());
            verifyNaturalSite(test, "mars", "martian_root_cellar", Civilization.MANIFEST.get());
        }
        test.succeed();
    }

    private static void verifyNaturalSite(GameTestHelper test, String planet, String site, Block console) {
        var dimension = ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.fromNamespaceAndPath("gcyr", planet));
        var level = test.getLevel().getServer().getLevel(dimension);
        test.assertTrue(level != null, "Missing GCYR dimension " + planet);
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var key = ResourceKey.create(Registries.STRUCTURE,
                ResourceLocation.fromNamespaceAndPath(IA.MODID, site));
        var holder = registry.getHolderOrThrow(key);
        var generator = level.getChunkSource().getGenerator();
        String grid = planet.equals("luna") ? "lunar_mirror_array" : "martian_pumping_station";
        var set = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).get(ResourceLocation.fromNamespaceAndPath(IA.MODID, grid));
        test.assertTrue(set != null && set.structures().size() == 5 && set.structures().stream().anyMatch(entry -> entry.structure().is(key)),
                "Sites on the same planet must share one weighted placement grid");
        if (!level.getServer().getWorldData().worldGenOptions().generateStructures()) {
            // Vanilla's isolated GameTest server can disable automatic structure placement.
            var spread = (net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement) set.placement();
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    var pos = spread.getPotentialStructureChunk(level.getSeed(), x * spread.spacing(), z * spread.spacing());
                    var candidate = holder.value().generate(level.registryAccess(), generator, generator.getBiomeSource(),
                            level.getChunkSource().randomState(), level.getStructureManager(), level.getSeed(), pos, 0, level,
                            holder.value().biomes()::contains);
                    if (candidate.isValid()) {
                        return;
                    }
                }
            }
            test.fail("No valid structure pieces in eligible planetary chunks: " + site);
            return;
        }
        var match = generator.findNearestMapStructure(level,
                HolderSet.direct(holder), BlockPos.ZERO, 20, false);
        test.assertTrue(match != null, "No natural placement for " + site);
        var start = level.getChunkAt(match.getFirst()).getStartForStructure(holder.value());
        test.assertTrue(start != null && start.isValid(), "Missing start for " + site);
        var box = start.getBoundingBox();
        boolean found = false;
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            var state = level.getBlockState(pos);
            if (state.is(console) && FieldSite.forStation(state) == FieldSite.forStructure(key.location())) {
                var resident = Civilization.PORTER.get().create(level);
                resident.restrictTo(pos, 6);
                var claim = AlienTerritory.choose(level, resident);
                test.assertTrue(claim != null && key.location().equals(claim.structure()) && claim.contains(pos)
                                && !claim.contains(new BlockPos(pos.getX(), box.minY()
                                - cn.minerealms.ImmersiveAstra.storage.NpcSettlementFootprint.EDGE - 1, pos.getZ())),
                        "Resident did not bind to the actual structure and its underground boundary: " + site + " at " + pos + " in " + box
                                + ", claim " + claim);
                resident.discard();
                found = true;
                break;
            }
        }
        test.assertTrue(found, "Generated site lacks console: " + site);
    }

    @GameTest(template = "lunar_interferometer", rotationSteps = 3)
    public static void calibrateSeismicStation(GameTestHelper test) {
        var player = test.makeMockPlayer();
        var book = new ItemStack(Civilization.JOURNAL.get());
        var pos = test.absolutePos(new BlockPos(20, 2, 11));
        record(test, player, pos, book);
        test.assertTrue(FieldJournal.count(book) == 0, "Recorded an uncalibrated trace");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Civilization.STANDARD.get()));
        use(test, player, pos);
        test.assertTrue(player.getMainHandItem().is(Civilization.STANDARD.get()), "Recorder consumed its standard");
        record(test, player, pos, book);
        record(test, player, pos, book);
        var copy = ItemStack.of(book.save(new net.minecraft.nbt.CompoundTag()));
        test.assertTrue(FieldJournal.has(copy, FieldSite.SEISMIC.id) && FieldJournal.count(copy) == 1, "Journal lost or duplicated its record");
        test.succeed();
    }

    @GameTest(template = "lunar_occult_cloister")
    public static void interpretCloister(GameTestHelper test) {
        var player = test.makeMockPlayer();
        var book = new ItemStack(Civilization.JOURNAL.get());
        var pos = test.absolutePos(new BlockPos(17, 3, 7));
        test.assertEntityPresent(Civilization.LUNAR_WARD.get());
        record(test, player, pos, book);
        test.assertTrue(FieldJournal.has(book, FieldSite.CLOISTER.id) && !FieldJournal.has(book, FieldJournal.GLYPH), "Ordinary rubbing failed");
        var marker = new net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo(
                pos, Blocks.CHISELED_STONE_BRICKS.defaultBlockState(), null);
        var result = LunarMasonry.INSTANCE.process(test.getLevel(), pos, pos, marker, marker,
                new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings(), null);
        if (ModList.get().isLoaded("thaumcraft")) {
            var lens = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("thaumcraft:thaumometer"));
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(lens));
            record(test, player, pos, book);
            test.assertTrue(FieldJournal.has(book, FieldJournal.GLYPH), "Lens did not reveal the second inscription");
            var block = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(result.state().getBlock());
            test.assertTrue(ResourceLocation.parse("thaumcraft:arcane_stone_bricks").equals(block), "Inlay did not resolve to arcane bricks");
        } else {
            test.assertTrue(result.state().is(Blocks.CHISELED_STONE_BRICKS), "Missing-mod fallback replaced the stone");
        }
        test.succeed();
    }

    @GameTest(template = "martian_ice_exchange")
    public static void validateIceCargo(GameTestHelper test) {
        var player = test.makeMockPlayer();
        player.getAbilities().instabuild = false;
        var pos = test.absolutePos(new BlockPos(15, 2, 9));
        use(test, player, pos);
        test.assertTrue(!test.getLevel().getBlockState(pos).getValue(BlockStateProperties.LIT), "Validated without a sample");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SNOWBALL, 2));
        use(test, player, pos);
        use(test, player, pos);
        test.assertTrue(player.getMainHandItem().getCount() == 1, "Repeat validation used more than one sample");
        checkSpecialist(test, player, pos, FieldSite.ICE, Civilization.ICE_FACTOR.get(), Items.BAKED_POTATO, 1);
        test.succeed();
    }

    @GameTest(template = "martian_ventilation_works", rotationSteps = 1)
    public static void restartVentilation(GameTestHelper test) {
        var player = test.makeMockPlayer();
        player.getAbilities().instabuild = false;
        var pos = test.absolutePos(new BlockPos(19, 2, 15));
        use(test, player, pos);
        test.assertTrue(!test.getLevel().getBlockState(pos).getValue(BlockStateProperties.LIT), "Unpowered governor started");
        use(test, player, test.absolutePos(new BlockPos(18, 2, 15)));
        use(test, player, pos);
        checkSpecialist(test, player, pos, FieldSite.VENT, Civilization.VENT_MECHANIC.get(), Items.TORCH, 4);
        test.succeed();
    }

    @GameTest(template = "martian_root_cellar", rotationSteps = 1)
    public static void recordRootCellar(GameTestHelper test) {
        var player = test.makeMockPlayer();
        player.getAbilities().instabuild = false;
        // Forge places template Y=0 one block above the GameTest structure block.
        var manifest = test.absolutePos(new BlockPos(10, 2, 21));
        test.assertTrue(FieldSite.forStation(test.getLevel().getBlockState(manifest)) == FieldSite.CELLAR,
                "Root cellar template is missing its own cargo manifest");
        var book = new ItemStack(Civilization.JOURNAL.get());
        book.getOrCreateTagElement("PlanetaryFieldNotes").putBoolean(FieldSite.ICE.id, true);
        record(test, player, manifest, book);
        test.assertTrue(!FieldJournal.has(book, FieldSite.CELLAR.id), "Unvalidated cargo was recorded");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SNOWBALL));
        use(test, player, manifest);
        record(test, player, manifest, book);
        record(test, player, manifest, book);
        var saved = ItemStack.of(book.save(new net.minecraft.nbt.CompoundTag()));
        test.assertTrue(FieldJournal.has(saved, FieldSite.ICE.id) && FieldJournal.has(saved, FieldSite.CELLAR.id)
                && FieldJournal.count(saved) == 2, "Root cellar and ice exchange records must survive independently");
        test.succeed();
    }

    @GameTest(template = "martian_pumping_station")
    public static void expeditionEquipment(GameTestHelper test) {
        var player = test.makeMockPlayer();
        var level = test.getLevel();
        var point = new BlockPos(6, 3, 6);
        var pos = test.absolutePos(point);
        var louver = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(ResourceLocation.parse("immersiveastra:vent_louver"));
        test.setBlock(point, louver);
        level.setBlockAndUpdate(pos.above(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        test.assertTrue(level.getBlockState(pos).getValue(BlockStateProperties.OPEN), "Louver failed to open under power");
        level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
        test.assertTrue(!level.getBlockState(pos).getValue(BlockStateProperties.OPEN), "Louver failed to close after power loss");

        var rangefinder = new ItemStack(Civilization.RANGEFINDER.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, rangefinder);
        player.setShiftKeyDown(true);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        rangefinder.getItem().onItemUseFirst(rangefinder, new net.minecraft.world.item.context.UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        var mark = rangefinder.getTagElement("SurveyBenchmark");
        test.assertTrue(mark != null && mark.getLong("Pos") == pos.asLong()
                && mark.getString("Dimension").equals(level.dimension().location().toString()), "Rangefinder lost its benchmark");

        if (ModList.get().isLoaded("gcyr")) {
            var rock = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(ResourceLocation.parse("gcyr:martian_rock"));
            var drops = Block.getDrops(rock.defaultBlockState(), level, pos, null, player, new ItemStack(ExpeditionMaterials.CORE_SAMPLER.get()));
            test.assertTrue(drops.size() == 1 && drops.get(0).is(ExpeditionMaterials.MARTIAN_ROCK_FLOUR.get())
                    && drops.get(0).getCount() == 1, "One Martian rock should give one sample");
        }
        var pick = new ItemStack(ExpeditionGear.GUARD_PICK.get());
        var baton = new ItemStack(ExpeditionGear.BATON.get());
        test.assertTrue(pick.getItem().isValidRepairItem(pick, new ItemStack(ExpeditionMaterials.FIRED_FERRIC_HEAD.get())), "Wrong pick repair stock");
        test.assertTrue(baton.getItem().isValidRepairItem(baton, new ItemStack(ExpeditionMaterials.ETCHED_RESONANCE_PLATE.get())), "Wrong baton repair stock");
        test.succeed();
    }

    private static void checkSpecialist(GameTestHelper test, Player player, BlockPos pos, FieldSite site,
            net.minecraft.world.entity.EntityType<SiteInhabitant> specialist, net.minecraft.world.item.Item result, int count) {
        var book = new ItemStack(Civilization.JOURNAL.get());
        record(test, player, pos, book);
        test.assertTrue(FieldJournal.has(book, site.id), "Could not record repaired instrument");
        test.assertEntityPresent(specialist);
        if (ModList.get().isLoaded("gcyr")) {
            var stone = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("gcyr:cobbled_martian_rock"));
            var resident = test.getLevel().getEntities(specialist, new net.minecraft.world.phys.AABB(pos).inflate(8), mob -> true).get(0);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(stone, 4));
            resident.mobInteract(player, InteractionHand.MAIN_HAND);
            test.assertTrue(player.getInventory().countItem(result) == count && player.getInventory().countItem(stone) == 0,
                    "Unexpected payment or supplies");
        }
    }

    private static void record(GameTestHelper test, Player player, BlockPos pos, ItemStack journal) {
        player.setItemInHand(InteractionHand.MAIN_HAND, journal);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var context = new net.minecraft.world.item.context.UseOnContext(player, InteractionHand.MAIN_HAND, hit);
        journal.getItem().onItemUseFirst(journal, context);
    }

    private static void use(GameTestHelper test, Player player, BlockPos pos) {
        var level = test.getLevel();
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        level.getBlockState(pos).use(level, player, InteractionHand.MAIN_HAND, hit);
    }
}
