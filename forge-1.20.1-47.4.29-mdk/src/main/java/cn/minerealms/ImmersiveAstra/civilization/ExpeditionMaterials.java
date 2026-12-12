package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import com.mojang.serialization.Codec;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ExpeditionMaterials {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ExampleMod.MODID);
    private static final DeferredRegister<RecipeSerializer<?>> RECIPES = DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, ExampleMod.MODID);
    private static final DeferredRegister<Codec<? extends IGlobalLootModifier>> LOOT = DeferredRegister.create(
            ForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, ExampleMod.MODID);

    public static final RegistryObject<Item> CORE_SAMPLER = ITEMS.register("core_sampler", CoreSampler::new);
    public static final RegistryObject<Item> LUNAR_ROCK_FLOUR = material("lunar_rock_flour");
    public static final RegistryObject<Item> MARTIAN_ROCK_FLOUR = material("martian_rock_flour");
    public static final RegistryObject<Item> SINTERED_REGOLITH_BINDER = material("sintered_regolith_binder");
    public static final RegistryObject<Item> GROUND_OPTICAL_GLASS = material("ground_optical_glass");
    public static final RegistryObject<Item> ETCHED_RESONANCE_PLATE = material("etched_resonance_plate");
    public static final RegistryObject<Item> FERRIC_HEAD_BLANK = material("ferric_head_blank");
    public static final RegistryObject<Item> FIRED_FERRIC_HEAD = material("fired_ferric_head");
    static final RegistryObject<FerricMoldRecipe.Serializer> FERRIC_MOLD = RECIPES.register("ferric_mold", FerricMoldRecipe.Serializer::new);

    private static RegistryObject<Item> material(String id) {
        return ITEMS.register(id, () -> new Item(new Item.Properties()));
    }

    public static void register(IEventBus bus) {
        LOOT.register("core_sample", () -> CoreSampler.SampleLoot.CODEC);
        ITEMS.register(bus);
        RECIPES.register(bus);
        LOOT.register(bus);
    }

    public static void displayItems(CreativeModeTab.Output output) {
        ITEMS.getEntries().forEach(entry -> output.accept(entry.get()));
    }

    private ExpeditionMaterials() {}
}
