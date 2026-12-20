package cn.minerealms.ImmersiveAstra.compat.tacz;

import cn.minerealms.ImmersiveAstra.Astra;
import com.mojang.serialization.MapCodec;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.crafting.ICustomIngredient;
import net.neoforged.neoforge.common.crafting.IngredientType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;
import java.util.stream.Stream;

final class ExactStackIngredient implements ICustomIngredient {
    private static final DeferredRegister<IngredientType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.INGREDIENT_TYPES, Astra.MOD_ID);
    private static final MapCodec<ExactStackIngredient> CODEC = ItemStack.CODEC.fieldOf("stack")
            .xmap(ExactStackIngredient::new, ingredient -> ingredient.snapshot);
    private static final Supplier<IngredientType<?>> TYPE =
            TYPES.register("tacz_retrofit_stack", () -> new IngredientType<>(CODEC));

    private final ItemStack snapshot;

    ExactStackIngredient(ItemStack stack) {
        snapshot = stack.copy();
    }

    static void register(IEventBus bus) {
        TYPES.register(bus);
    }

    @Override
    public boolean test(ItemStack stack) {
        return stack != null && !stack.isEmpty() && ItemStack.matches(snapshot, stack);
    }

    @Override
    public Stream<ItemStack> getItems() {
        return Stream.of(snapshot.copy());
    }

    @Override
    public boolean isSimple() {
        return false;
    }

    @Override
    public IngredientType<?> getType() {
        return TYPE.get();
    }
}
