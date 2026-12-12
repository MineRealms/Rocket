package cn.minerealms.ImmersiveAstra.venus;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class VenusUnderground {
    private static final TagKey<Biome> CAVES = TagKey.create(Registries.BIOME, VenusContent.id("venus_cave_biomes"));
    private static final DeferredRegister<Codec<? extends BiomeSource>> BIOME_SOURCES =
            DeferredRegister.create(Registries.BIOME_SOURCE, ExampleMod.MODID);
    private static final DeferredRegister<Feature<?>> FEATURES =
            DeferredRegister.create(Registries.FEATURE, ExampleMod.MODID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ExampleMod.MODID);

    static final RegistryObject<Item> LENS = ITEMS.register("venus_sulfur_lens", () -> new Item(new Item.Properties()));
    static final RegistryObject<Item> PLATE = ITEMS.register("venus_inscribed_plate", () -> new Item(new Item.Properties()));
    static final RegistryObject<Item> CALIBRATOR = ITEMS.register("venus_nickel_calibrator", () -> new Item(new Item.Properties()));
    static final RegistryObject<PickaxeItem> SURVEY_PICK = ITEMS.register("venus_survey_pick",
            () -> new PickaxeItem(Tiers.IRON, 0, -2.8f, new Item.Properties().durability(190)));
    static final RegistryObject<SwordItem> CAVE_BLADE = ITEMS.register("venus_cave_blade",
            () -> new SwordItem(Tiers.IRON, 2, 0, new Item.Properties().durability(180)));
    static final RegistryObject<AxeItem> CAVE_AXE = ITEMS.register("venus_cave_axe",
            () -> new AxeItem(Tiers.IRON, 5.5f, -3.5f, new Item.Properties().durability(185)));
    static final RegistryObject<ArmorItem> SURVEY_HELMET = ITEMS.register("venus_survey_helmet",
            () -> new ArmorItem(ArmorMaterials.IRON, ArmorItem.Type.HELMET, new Item.Properties().durability(132)) {
                @Override public String getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, String layer) {
                    return "immersiveastra:textures/models/armor/venus_survey_layer_1.png";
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
