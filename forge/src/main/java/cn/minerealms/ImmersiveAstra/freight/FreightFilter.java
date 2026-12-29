package cn.minerealms.ImmersiveAstra.freight;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

/** Exact item IDs and item tags select cargo while the manifest retains the original stacks. */
public record FreightFilter(ResourceLocation id, boolean tag, boolean fluid, java.util.UUID serial, String spec) {
    public FreightFilter(ResourceLocation id, boolean tag, boolean fluid, java.util.UUID serial) {
        this(id,tag,fluid,serial,null);
    }
    public FreightFilter(ResourceLocation id, boolean tag, boolean fluid) { this(id, tag, fluid, null); }
    public static FreightFilter parse(String text) {
        String value = text.strip();
        if (value.startsWith("spec:")) {
            if (!value.matches("spec:[1-4][3-8][0-9a-f]{3}")) return null;
            int bits=Integer.parseInt(value.substring(5),16);
            int kind=bits>>3&3;
            if ((bits>>7&31)<7 || (bits>>5&3)>2 || kind>2 || (bits&4)!=0
                    || (bits>>16)<4 && ((bits&1)!=0)!=(kind==1)) return null;
            return new FreightFilter(ResourceLocation.parse("immersiveastra:cabin_core"),false,false,null,value);
        }
        if (value.startsWith("core:")) {
            try {
                return new FreightFilter(ResourceLocation.parse("immersiveastra:cabin_core"),false,false,
                        java.util.UUID.fromString(value.substring(5)));
            } catch (IllegalArgumentException invalid) { return null; }
        }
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
        if (spec != null) return spec.equals(cn.minerealms.ImmersiveAstra.station.CabinYard.specKey(stack));
        if (serial != null) {
            if (!id.equals(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()))) return false;
            var data=cn.minerealms.ImmersiveAstra.station.CabinPlatform.data(stack);
            return data.hasUUID("coreId") && serial.equals(data.getUUID("coreId"));
        }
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
        if (spec != null) return spec;
        if (serial != null) return "core:"+serial;
        return (fluid ? "fluid:" : "") + (tag ? "#" : "") + id;
    }
}
