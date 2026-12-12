package cn.minerealms.ImmersiveAstra.client.workflow;

import cn.minerealms.ImmersiveAstra.freight.FreightFilter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

record WorkflowIngredient(String value, Component name, ItemStack item, FluidStack fluid) {
    static WorkflowIngredient from(ItemStack stack) {
        var id = stack.isEmpty() ? null : ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id == null ? null : new WorkflowIngredient(id.toString(), stack.getHoverName(), stack, FluidStack.EMPTY);
    }

    static WorkflowIngredient from(FluidStack stack) {
        var fluid = stack.getFluid();
        if (fluid instanceof FlowingFluid flowing) fluid = flowing.getSource();
        var id = stack.isEmpty() ? null : ForgeRegistries.FLUIDS.getKey(fluid);
        return id == null ? null : new WorkflowIngredient("fluid:" + id, stack.getDisplayName(), ItemStack.EMPTY, stack);
    }

    static WorkflowIngredient resolve(String value) {
        var filter = FreightFilter.parse(value);
        if (filter == null) return null;
        if (filter.tag()) return tagged(filter);
        if (filter.fluid()) {
            var fluid = ForgeRegistries.FLUIDS.getValue(filter.id());
            if (fluid != null && fluid != Fluids.EMPTY) return from(new FluidStack(fluid, 1000));
        } else {
            var item = ForgeRegistries.ITEMS.getValue(filter.id());
            if (item != null) {
                var ingredient = from(item.getDefaultInstance());
                if (ingredient != null) return ingredient;
            }
        }
        return new WorkflowIngredient(value, Component.literal(filter.id().getPath()), ItemStack.EMPTY, FluidStack.EMPTY);
    }

    static List<WorkflowIngredient> catalog(boolean fluids) {
        var results = new ArrayList<WorkflowIngredient>();
        if (fluids) {
            for (var fluid : ForgeRegistries.FLUIDS) {
                if (fluid == Fluids.EMPTY || fluid instanceof FlowingFluid flowing && fluid != flowing.getSource()) continue;
                var ingredient = from(new FluidStack(fluid, 1000));
                if (ingredient != null) results.add(ingredient);
            }
        } else {
            var level = Minecraft.getInstance().level;
            for (var item : ForgeRegistries.ITEMS) {
                if (level != null && !item.isEnabled(level.enabledFeatures())) continue;
                var ingredient = from(item.getDefaultInstance());
                if (ingredient != null) results.add(ingredient);
            }
        }
        results.sort(Comparator.comparing(WorkflowIngredient::nameText, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(WorkflowIngredient::value));
        return results;
    }

    static List<WorkflowIngredient> tags(boolean fluids) {
        var result = new ArrayList<WorkflowIngredient>();
        if (fluids) {
            var tags = ForgeRegistries.FLUIDS.tags();
            if (tags != null) tags.getTagNames().forEach(key ->
                    result.add(tagged(new FreightFilter(key.location(), true, true))));
        } else {
            var tags = ForgeRegistries.ITEMS.tags();
            if (tags != null) tags.getTagNames().forEach(key ->
                    result.add(tagged(new FreightFilter(key.location(), true, false))));
        }
        result.sort(Comparator.comparing(WorkflowIngredient::value));
        return result;
    }

    private static WorkflowIngredient tagged(FreightFilter filter) {
        ItemStack item = ItemStack.EMPTY;
        FluidStack fluid = FluidStack.EMPTY;
        if (filter.fluid()) {
            var tags = ForgeRegistries.FLUIDS.tags();
            if (tags != null) {
                fluid = tags.getTag(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.FLUID, filter.id()))
                        .stream().filter(value -> value != Fluids.EMPTY).findFirst()
                        .map(value -> new FluidStack(value, 1000)).orElse(FluidStack.EMPTY);
            }
        } else {
            var tags = ForgeRegistries.ITEMS.tags();
            if (tags != null) {
                item = tags.getTag(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, filter.id()))
                        .stream().map(net.minecraft.world.item.Item::getDefaultInstance)
                        .filter(value -> !value.isEmpty()).findFirst().orElse(ItemStack.EMPTY);
            }
        }
        return new WorkflowIngredient(filter.toString(), Component.literal("#" + filter.id()), item, fluid);
    }

    static List<WorkflowIngredient> inventory(boolean fluids) {
        var player = Minecraft.getInstance().player;
        if (player == null) return List.of();
        var results = new ArrayList<WorkflowIngredient>();
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var stack = inventory.getItem(i);
            if (stack.isEmpty()) continue;
            var ingredient = fluids ? FluidUtil.getFluidContained(stack).map(WorkflowIngredient::from).orElse(null) : from(stack);
            if (ingredient != null) results.add(ingredient);
        }
        return results;
    }

    String nameText() { return name.getString(); }

    boolean matches(String term) {
        return term.isEmpty() || value.toLowerCase(Locale.ROOT).contains(term)
                || nameText().toLowerCase(Locale.ROOT).contains(term);
    }

    void render(GuiGraphics graphics, int x, int y, boolean showCount) {
        var mc = Minecraft.getInstance();
        if (!item.isEmpty()) {
            graphics.renderItem(item, x, y);
            if (showCount) graphics.renderItemDecorations(mc.font, item, x, y);
            return;
        }
        if (!fluid.isEmpty()) {
            var extension = IClientFluidTypeExtensions.of(fluid.getFluid());
            var still = extension.getStillTexture(fluid);
            if (still != null) {
                var sprite = mc.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(still);
                int tint = extension.getTintColor(fluid);
                graphics.blit(x, y, 0, 16, 16, sprite, ((tint >> 16) & 255) / 255f,
                        ((tint >> 8) & 255) / 255f, (tint & 255) / 255f, 1f);
                return;
            }
        }
        graphics.drawCenteredString(mc.font, value.contains("#") ? "#" : "?", x + 8, y + 4, 0xffaac5cf);
    }
}
