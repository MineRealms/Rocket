package cn.minerealms.ImmersiveAstra.freight;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

/** Exact item IDs and item tags select cargo while the manifest retains the original stacks. */
public record FreightFilter(ResourceLocation id, boolean tag, boolean fluid) {
    public static FreightFilter parse(String text) {
        String value = text.strip();
        if (value.isEmpty() || value.length() > 128) return null;
        boolean fluid = value.startsWith("fluid:");
        if (fluid) value = value.substring(6);
        boolean tag = value.startsWith("#");
        var id = ResourceLocation.tryParse(tag ? value.substring(1) : value);
        return id == null ? null : new FreightFilter(id, tag, fluid);
    }

    public boolean registered() {
        if (fluid) {
            if (!tag) {
                var value = ForgeRegistries.FLUIDS.getValue(id);
                return value != null && value != net.minecraft.world.level.material.Fluids.EMPTY;
            }
            var tags = ForgeRegistries.FLUIDS.tags();
            return tags != null && tags.getTagNames().anyMatch(key -> key.location().equals(id));
        }
        if (!tag) {
            var value = ForgeRegistries.ITEMS.getValue(id);
            return value != null && value != net.minecraft.world.item.Items.AIR;
        }
        var tags = ForgeRegistries.ITEMS.tags();
        return tags != null && tags.getTagNames().anyMatch(key -> key.location().equals(id));
    }

    public boolean matches(ItemStack stack) {
        if (fluid || stack.isEmpty()) return false;
        return tag ? stack.is(TagKey.create(Registries.ITEM, id))
                : id.equals(ForgeRegistries.ITEMS.getKey(stack.getItem()));
    }

    public boolean matches(FluidStack stack) {
        if (!fluid || stack.isEmpty()) return false;
        return tag ? stack.getFluid().builtInRegistryHolder().is(TagKey.create(Registries.FLUID, id))
                : id.equals(ForgeRegistries.FLUIDS.getKey(stack.getFluid()));
    }

    @Override
    public String toString() {
        return (fluid ? "fluid:" : "") + (tag ? "#" : "") + id;
    }
}
