package cn.minerealms.ImmersiveAstra.venus;

import cn.minerealms.ImmersiveAstra.Astra;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class VenusUnderground {
    private static final TagKey<Biome> CAVES = TagKey.create(Registries.BIOME, VenusContent.id("venus_cave_biomes"));
    private static final DeferredRegister<MapCodec<? extends BiomeSource>> BIOME_SOURCES =
            DeferredRegister.create(Registries.BIOME_SOURCE, Astra.MOD_ID);
    private static final DeferredRegister<Feature<?>> FEATURES =
            DeferredRegister.create(Registries.FEATURE, Astra.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Astra.MOD_ID);

    static final DeferredHolder<Item, Item> LENS = ITEMS.register("venus_sulfur_lens", () -> new Item(new Item.Properties()));
    static final DeferredHolder<Item, Item> PLATE = ITEMS.register("venus_inscribed_plate", () -> new Item(new Item.Properties()));
    static final DeferredHolder<Item, Item> CALIBRATOR = ITEMS.register("venus_nickel_calibrator", () -> new Item(new Item.Properties()));
    static final DeferredHolder<Item, PickaxeItem> SURVEY_PICK = ITEMS.register("venus_survey_pick",
            () -> new PickaxeItem(Tiers.IRON, new Item.Properties().durability(190).attributes(DiggerItem.createAttributes(Tiers.IRON, 0, -2.8f))));
    static final DeferredHolder<Item, SwordItem> CAVE_BLADE = ITEMS.register("venus_cave_blade",
            () -> new SwordItem(Tiers.IRON, new Item.Properties().durability(180).attributes(net.minecraft.world.item.SwordItem.createAttributes(Tiers.IRON, 2, 0))));
    static final DeferredHolder<Item, AxeItem> CAVE_AXE = ITEMS.register("venus_cave_axe",
            () -> new AxeItem(Tiers.IRON, new Item.Properties().durability(185).attributes(DiggerItem.createAttributes(Tiers.IRON, 5.5f, -3.5f))));
    static final DeferredHolder<Item, ArmorItem> SURVEY_HELMET = ITEMS.register("venus_survey_helmet",
            () -> new ArmorItem(ArmorMaterials.IRON, ArmorItem.Type.HELMET, new Item.Properties().durability(132)) {
                @Override public ResourceLocation getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, net.minecraft.world.item.ArmorMaterial.Layer layer, boolean inner) {
                    return ResourceLocation.parse("immersiveastra:textures/models/armor/venus_survey_layer_1.png");
                }
            });

    static {
        BIOME_SOURCES.register("venus_strata", () -> VenusStrataBiomeSource.CODEC);
        FEATURES.register("venus_cave_site", VenusCaveFeature::new);
        FEATURES.register("venus_well_chamber", WellChamber::new);
    }

    static void register(IEventBus bus) {
        BIOME_SOURCES.register(bus);
        FEATURES.register(bus);
        ITEMS.register(bus);
    }

    static void displayItems(CreativeModeTab.Output output) {
        output.accept(LENS.get());
        output.accept(PLATE.get());
        output.accept(CALIBRATOR.get());
        output.accept(SURVEY_PICK.get());
        output.accept(CAVE_BLADE.get());
        output.accept(CAVE_AXE.get());
        output.accept(SURVEY_HELMET.get());
    }

    public static boolean isCave(Holder<Biome> biome) {
        return biome.is(CAVES);
    }

    private VenusUnderground() {}
}
