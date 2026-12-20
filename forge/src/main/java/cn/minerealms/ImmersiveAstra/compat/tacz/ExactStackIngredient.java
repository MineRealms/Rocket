package cn.minerealms.ImmersiveAstra.compat.tacz;

import cn.minerealms.ImmersiveAstra.IA;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.common.crafting.AbstractIngredient;
import net.minecraftforge.common.crafting.IIngredientSerializer;

import java.util.stream.Stream;

final class ExactStackIngredient extends AbstractIngredient {
    static final ResourceLocation TYPE = ResourceLocation.fromNamespaceAndPath(IA.MODID, "tacz_retrofit_stack");
    static final IIngredientSerializer<ExactStackIngredient> SERIALIZER = new IIngredientSerializer<>() {
        @Override
        public ExactStackIngredient parse(FriendlyByteBuf buffer) {
            CompoundTag tag = buffer.readNbt();
            return new ExactStackIngredient(tag == null ? ItemStack.EMPTY : ItemStack.of(tag));
        }

        @Override
        public ExactStackIngredient parse(JsonObject json) {
            try {
                return new ExactStackIngredient(ItemStack.of(TagParser.parseTag(json.get("stack").getAsString())));
            } catch (CommandSyntaxException e) {
                throw new JsonSyntaxException("Invalid TaCZ retrofit stack", e);
            }
        }

        @Override
        public void write(FriendlyByteBuf buffer, ExactStackIngredient ingredient) {
            buffer.writeNbt(ingredient.snapshot);
        }
    };

    private final CompoundTag snapshot;

    ExactStackIngredient(ItemStack stack) {
        super(Stream.of(new Ingredient.ItemValue(stack.copy())));
        snapshot = stack.save(new CompoundTag());
    }

    @Override
    public boolean test(ItemStack stack) {
        return stack != null && !stack.isEmpty() && snapshot.equals(stack.save(new CompoundTag()));
    }

    @Override
    public boolean isSimple() {
        return false;
    }

    @Override
    public IIngredientSerializer<? extends Ingredient> getSerializer() {
        return SERIALIZER;
    }

    @Override
    public JsonElement toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("type", TYPE.toString());
        json.addProperty("stack", snapshot.toString());
        return json;
    }
}
