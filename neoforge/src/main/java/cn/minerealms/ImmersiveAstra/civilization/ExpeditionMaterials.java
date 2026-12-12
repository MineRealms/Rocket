package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.Astra;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ExpeditionMaterials {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Astra.MOD_ID);
    private static final DeferredRegister<RecipeSerializer<?>> RECIPES = DeferredRegister.create(Registries.RECIPE_SERIALIZER, Astra.MOD_ID);
    private static final DeferredRegister<MapCodec<? extends IGlobalLootModifier>> LOOT = DeferredRegister.create(
            net.neoforged.neoforge.registries.NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, Astra.MOD_ID);

    public static final DeferredHolder<Item, Item> CORE_SAMPLER = ITEMS.register("core_sampler", CoreSampler::new);
    public static final DeferredHolder<Item, Item> LUNAR_ROCK_FLOUR = material("lunar_rock_flour");
    public static final DeferredHolder<Item, Item> MARTIAN_ROCK_FLOUR = material("martian_rock_flour");
    public static final DeferredHolder<Item, Item> SINTERED_REGOLITH_BINDER = material("sintered_regolith_binder");
    public static final DeferredHolder<Item, Item> GROUND_OPTICAL_GLASS = material("ground_optical_glass");
    public static final DeferredHolder<Item, Item> ETCHED_RESONANCE_PLATE = material("etched_resonance_plate");
    public static final DeferredHolder<Item, Item> FERRIC_HEAD_BLANK = material("ferric_head_blank");
    public static final DeferredHolder<Item, Item> FIRED_FERRIC_HEAD = material("fired_ferric_head");
    static final DeferredHolder<net.minecraft.world.item.crafting.RecipeSerializer<?>, FerricMoldRecipe.Serializer> FERRIC_MOLD = RECIPES.register("ferric_mold", FerricMoldRecipe.Serializer::new);

    private static DeferredHolder<Item, Item> material(String id) {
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
