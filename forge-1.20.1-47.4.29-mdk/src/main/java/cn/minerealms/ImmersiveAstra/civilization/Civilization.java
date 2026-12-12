package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.fml.ModList;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class Civilization {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ExampleMod.MODID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ExampleMod.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ExampleMod.MODID);

    private static final DeferredRegister<StructureProcessorType<?>> PROCESSORS = DeferredRegister.create(Registries.STRUCTURE_PROCESSOR, ExampleMod.MODID);
    static final RegistryObject<StructureProcessorType<LunarMasonry>> LUNAR_MASONRY = PROCESSORS.register("lunar_masonry", () -> () -> LunarMasonry.CODEC);

    public static final RegistryObject<Block> TABLET = fieldStation(FieldSite.CLOISTER);
    public static final RegistryObject<Block> SEISMOMETER = fieldStation(FieldSite.SEISMIC);
    public static final RegistryObject<Block> MANIFEST = fieldStation(FieldSite.ICE);
    public static final RegistryObject<Block> GOVERNOR = fieldStation(FieldSite.VENT);
    public static final RegistryObject<Item> RANGEFINDER = ITEMS.register("drift_rangefinder", DriftRangefinder::new);
    public static final RegistryObject<Item> JOURNAL = ITEMS.register("field_journal", FieldJournal::new);

    public static final RegistryObject<Block> MIRROR = BLOCKS.register("mirror_dial", DialBlock::new);
    public static final RegistryObject<Block> VALVE = BLOCKS.register("pump_valve", DialBlock::new);
    public static final RegistryObject<Block> ARCHIVE = BLOCKS.register("lunar_archive", () -> new SiteConsole(false));
    public static final RegistryObject<Block> PUMP = BLOCKS.register("martian_pump", PumpConsole::new);
    public static final RegistryObject<Block> HOOFPRINTS = BLOCKS.register("martian_hoofprints", () -> new Block(
            BlockBehaviour.Properties.copy(Blocks.TERRACOTTA)));
    private static final RegistryObject<Item> HOOFPRINT_ITEM = ITEMS.register("martian_hoofprints",
            () -> new BlockItem(HOOFPRINTS.get(), new Item.Properties()));
    public static final RegistryObject<Item> READER = ITEMS.register("survey_reader", SurveyReader::new);
    public static final RegistryObject<Item> STANDARD = ITEMS.register("optical_standard", () -> new OpticalStandard(new Item.Properties()));
    public static final RegistryObject<Item> MEMBRANE = ITEMS.register("ceramic_membrane", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> ARCHIVE_CHART = ITEMS.register("archive_chart", () -> new Item(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<EntityType<SaltSwarm>> SALT_SWARM = ENTITIES.register("salt_swarm",
            () -> EntityType.Builder.of(SaltSwarm::new, MobCategory.MONSTER).sized(.44f, .26f)
                    .clientTrackingRange(8).build(ExampleMod.MODID + ":salt_swarm"));
    public static final RegistryObject<EntityType<IcePackBeast>> ICE_PACK_BEAST = ENTITIES.register("ice_pack_beast",
            () -> EntityType.Builder.of(IcePackBeast::new, MobCategory.CREATURE).sized(1.25f, 1.45f)
                    .clientTrackingRange(8).build(ExampleMod.MODID + ":ice_pack_beast"));
    public static final RegistryObject<EntityType<ArchiveGuardian>> ARCHIVE_GUARDIAN = ENTITIES.register("archive_guardian",
            () -> EntityType.Builder.of(ArchiveGuardian::new, MobCategory.MONSTER).sized(1.45f, 1.8f)
                    .clientTrackingRange(8).build(ExampleMod.MODID + ":archive_guardian"));

    public static final RegistryObject<EntityType<SiteInhabitant>> ENGINEER = inhabitant("pump_engineer", MobCategory.CREATURE, 0.6f, 1.8f);
    public static final RegistryObject<EntityType<SiteInhabitant>> PORTER = inhabitant("ice_porter", MobCategory.CREATURE, 0.7f, 1.7f);
    public static final RegistryObject<EntityType<SiteInhabitant>> MENDER = inhabitant("seam_mender", MobCategory.CREATURE, 0.75f, 0.65f);
    public static final RegistryObject<EntityType<SiteInhabitant>> SENTRY = inhabitant("mirror_sentry", MobCategory.MONSTER, 0.85f, 1.25f);
    public static final RegistryObject<EntityType<SiteInhabitant>> LURKER = inhabitant("fissure_lurker", MobCategory.MONSTER, 0.85f, 0.7f);

    public static final RegistryObject<EntityType<SiteInhabitant>> ICE_FACTOR = inhabitant("ice_factor", MobCategory.CREATURE, 0.6f, 1.8f);
    public static final RegistryObject<EntityType<SiteInhabitant>> VENT_MECHANIC = inhabitant("vent_mechanic", MobCategory.CREATURE, 0.6f, 1.8f);
    public static final RegistryObject<EntityType<LunarWard>> LUNAR_WARD = ENTITIES.register("lunar_ward",
            () -> EntityType.Builder.of(LunarWard::new, MobCategory.MONSTER).sized(1.0f, 1.45f)
                    .clientTrackingRange(8).build(ExampleMod.MODID + ":lunar_ward"));

    private static RegistryObject<Block> fieldStation(FieldSite site) {
        return BLOCKS.register(site.station, () -> new FieldStation(site));
    }

    private static RegistryObject<EntityType<SiteInhabitant>> inhabitant(String id, MobCategory category, float width, float height) {
        return ENTITIES.register(id, () -> EntityType.Builder.of(SiteInhabitant::new, category)
                .sized(width, height).clientTrackingRange(8).build(ExampleMod.MODID + ":" + id));
    }

    public static void register(IEventBus bus) {
        PROCESSORS.register(bus);
        SiteMaterials.register(bus);
        ExpeditionMaterials.register(bus);
        ExpeditionGear.register(bus);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener(Civilization::attributes);
        bus.addListener(FieldHabitats::register);
    }

    public static void displayItems(CreativeModeTab.Output output) {
        if (!ModList.get().isLoaded("gcyr")) return;
        SiteMaterials.displayItems(output);
        ExpeditionMaterials.displayItems(output);
        ExpeditionGear.displayItems(output);
        output.accept(RANGEFINDER.get());
        output.accept(JOURNAL.get());
        output.accept(STANDARD.get());
        output.accept(MEMBRANE.get());
        output.accept(ARCHIVE_CHART.get());
        output.accept(HOOFPRINT_ITEM.get());
        if (ModList.get().isLoaded("gtceu")) output.accept(READER.get());
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        for (var entry : java.util.List.of(ENGINEER, PORTER, MENDER, SENTRY, LURKER, ICE_FACTOR, VENT_MECHANIC)) {
            var type = entry.get();
            event.put(type, SiteInhabitant.attributes(type).build());
        }
        event.put(LUNAR_WARD.get(), LunarWard.attributes().build());
        event.put(SALT_SWARM.get(), SaltSwarm.attributes().build());
        event.put(ICE_PACK_BEAST.get(), IcePackBeast.attributes().build());
        event.put(ARCHIVE_GUARDIAN.get(), ArchiveGuardian.attributes().build());
    }

    private Civilization() {}
}
