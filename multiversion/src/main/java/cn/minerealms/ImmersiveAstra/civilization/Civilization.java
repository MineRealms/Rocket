package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class Civilization {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, Astra.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Astra.MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, Astra.MOD_ID);

    private static final DeferredRegister<StructureProcessorType<?>> PROCESSORS = DeferredRegister.create(Registries.STRUCTURE_PROCESSOR, Astra.MOD_ID);
    static final DeferredHolder<StructureProcessorType<?>, StructureProcessorType<LunarMasonry>> LUNAR_MASONRY = PROCESSORS.register("lunar_masonry", () -> () -> LunarMasonry.CODEC);

    public static final DeferredHolder<Block, Block> TABLET = fieldStation(FieldSite.CLOISTER);
    public static final DeferredHolder<Block, Block> SEISMOMETER = fieldStation(FieldSite.SEISMIC);
    public static final DeferredHolder<Block, Block> MANIFEST = fieldStation(FieldSite.ICE);
    public static final DeferredHolder<Block, Block> GOVERNOR = fieldStation(FieldSite.VENT);
    public static final DeferredHolder<Item, Item> RANGEFINDER = ITEMS.register("drift_rangefinder", DriftRangefinder::new);
    public static final DeferredHolder<Item, Item> JOURNAL = ITEMS.register("field_journal", FieldJournal::new);

    public static final DeferredHolder<Block, Block> MIRROR = BLOCKS.register("mirror_dial", () -> new DialBlock());
    public static final DeferredHolder<Block, Block> VALVE = BLOCKS.register("pump_valve", () -> new DialBlock());
    public static final DeferredHolder<Block, Block> ARCHIVE = BLOCKS.register("lunar_archive", () -> new SiteConsole(false));
    public static final DeferredHolder<Block, Block> PUMP = BLOCKS.register("martian_pump", PumpConsole::new);
    public static final DeferredHolder<Block, Block> HOOFPRINTS = BLOCKS.register("martian_hoofprints", () -> new Block(
            BlockBehaviour.Properties.ofFullCopy(Blocks.TERRACOTTA)));
    private static final DeferredHolder<Item, Item> HOOFPRINT_ITEM = ITEMS.register("martian_hoofprints",
            () -> new BlockItem(HOOFPRINTS.get(), new Item.Properties()));
    public static final DeferredHolder<Item, Item> READER = ITEMS.register("survey_reader", SurveyReader::new);
    public static final DeferredHolder<Item, Item> STANDARD = ITEMS.register("optical_standard", () -> new OpticalStandard(new Item.Properties()));
    public static final DeferredHolder<Item, Item> MEMBRANE = ITEMS.register("ceramic_membrane", () -> new Item(new Item.Properties()));
    public static final DeferredHolder<Item, Item> ARCHIVE_CHART = ITEMS.register("archive_chart", () -> new Item(new Item.Properties().stacksTo(1)));
    public static final DeferredHolder<EntityType<?>, EntityType<SaltSwarm>> SALT_SWARM = ENTITIES.register("salt_swarm",
            () -> EntityType.Builder.of(SaltSwarm::new, MobCategory.MONSTER).sized(.44f, .26f)
                    .clientTrackingRange(8).build(Astra.MOD_ID + ":salt_swarm"));
    public static final DeferredHolder<EntityType<?>, EntityType<IcePackBeast>> ICE_PACK_BEAST = ENTITIES.register("ice_pack_beast",
            () -> EntityType.Builder.of(IcePackBeast::new, MobCategory.CREATURE).sized(1.25f, 1.45f)
                    .clientTrackingRange(8).build(Astra.MOD_ID + ":ice_pack_beast"));
    public static final DeferredHolder<EntityType<?>, EntityType<ArchiveGuardian>> ARCHIVE_GUARDIAN = ENTITIES.register("archive_guardian",
            () -> EntityType.Builder.of(ArchiveGuardian::new, MobCategory.MONSTER).sized(1.45f, 1.8f)
                    .clientTrackingRange(8).build(Astra.MOD_ID + ":archive_guardian"));

    public static final DeferredHolder<EntityType<?>, EntityType<SiteInhabitant>> ENGINEER = inhabitant("pump_engineer", MobCategory.CREATURE, 0.6f, 1.8f);
    public static final DeferredHolder<EntityType<?>, EntityType<SiteInhabitant>> PORTER = inhabitant("ice_porter", MobCategory.CREATURE, 0.7f, 1.7f);
    public static final DeferredHolder<EntityType<?>, EntityType<SiteInhabitant>> MENDER = inhabitant("seam_mender", MobCategory.CREATURE, 0.75f, 0.65f);
    public static final DeferredHolder<EntityType<?>, EntityType<SiteInhabitant>> SENTRY = inhabitant("mirror_sentry", MobCategory.MONSTER, 0.85f, 1.25f);
    public static final DeferredHolder<EntityType<?>, EntityType<SiteInhabitant>> LURKER = inhabitant("fissure_lurker", MobCategory.MONSTER, 0.85f, 0.7f);

    public static final DeferredHolder<EntityType<?>, EntityType<SiteInhabitant>> ICE_FACTOR = inhabitant("ice_factor", MobCategory.CREATURE, 0.6f, 1.8f);
    public static final DeferredHolder<EntityType<?>, EntityType<SiteInhabitant>> VENT_MECHANIC = inhabitant("vent_mechanic", MobCategory.CREATURE, 0.6f, 1.8f);
    public static final DeferredHolder<EntityType<?>, EntityType<LunarWard>> LUNAR_WARD = ENTITIES.register("lunar_ward",
            () -> EntityType.Builder.of(LunarWard::new, MobCategory.MONSTER).sized(1.0f, 1.45f)
                    .clientTrackingRange(8).build(Astra.MOD_ID + ":lunar_ward"));

    private static DeferredHolder<Block, Block> fieldStation(FieldSite site) {
        return BLOCKS.register(site.station, () -> new FieldStation(site));
    }

    private static DeferredHolder<EntityType<?>, EntityType<SiteInhabitant>> inhabitant(String id, MobCategory category, float width, float height) {
        return ENTITIES.register(id, () -> EntityType.Builder.of(SiteInhabitant::new, category)
                .sized(width, height).clientTrackingRange(8).build(Astra.MOD_ID + ":" + id));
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
