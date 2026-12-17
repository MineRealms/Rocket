package cn.minerealms.armory;

import java.lang.reflect.Method;
import java.util.EnumMap;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;

final class Armory {
    static final String ID = "mrarmory";
    static final EnumMap<Gear, Supplier<? extends Item>> ITEMS = new EnumMap<>(Gear.class);
    static final EnumMap<Gear, Supplier<? extends Block>> BLOCKS = new EnumMap<>(Gear.class);

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ID, path); }
    static Item item(Gear gear) { return ITEMS.get(gear).get(); }
    static Item create(Gear gear) {
        if (gear == Gear.SHATTER_CROWN) return new CrownItem(BLOCKS.get(gear).get());
        if (gear.kind == Gear.Kind.BLOCK) return new BlockItem(BLOCKS.get(gear).get(), new Item.Properties());
        return new GearItem(gear);
    }

    static CreativeModeTab tab() {
        return CreativeModeTab.builder().title(Component.translatable("tab.mrarmory"))
                .icon(() -> new ItemStack(item(Gear.DAWN)))
                .displayItems((params, output) -> {
                    boolean space = space();
                    for (Gear gear : Gear.values()) if (gear.enabled(space)) output.accept(item(gear));
                }).build();
    }

    static void describe(ItemStack stack, java.util.List<Component> lines) {
        Gear gear;
        if (stack.getItem() instanceof GearItem item) gear = item.gear;
        else if (stack.getItem() instanceof BlockItem item && item.getBlock() instanceof WorkshopBlock block)
            gear = block.gear;
        else return;
        if (gear.damage > 0) lines.add(Component.translatable("mrarmory.power", gear.damage, gear.cooldown)
                .withStyle(net.minecraft.ChatFormatting.AQUA));
        if (gear.eu > 0) lines.add(Component.translatable("mrarmory.cell", gear.eu)
                .withStyle(net.minecraft.ChatFormatting.GRAY));
        if (gear.kind == Gear.Kind.BURST || gear.kind == Gear.Kind.ORBIT || gear.kind == Gear.Kind.STORY
                || gear.kind == Gear.Kind.BLOCK || gear.kind == Gear.Kind.FIELD || gear.kind == Gear.Kind.FLIGHT || gear == Gear.SPECTRUM) {
            lines.add(Component.translatable("mrarmory.hint." + gear.id()).withStyle(net.minecraft.ChatFormatting.GOLD));
        }
    }

    static boolean calibrated(ItemStack stack) {
        if (stack.isEmpty()) return false;
        boolean gregic = Platform.loaded("gregic_tinkering") && Platform.loaded("mantle") && Platform.loaded("tconstruct");
        String mod = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace();
        if (!gregic && !mod.equals("gtceu")) return false;
        return stack.is(TagKey.create(Registries.ITEM, ResourceLocation.parse("gtceu:tools/crafting_files")))
                || stack.is(TagKey.create(Registries.ITEM, ResourceLocation.parse("forge:tools/wrenches")))
                || stack.is(TagKey.create(Registries.ITEM, ResourceLocation.parse("c:tools/wrench")));
    }

    private static final class Bridge {
        static final Method METHOD = resolve();
        private static Method resolve() {
            try {
                return Class.forName("cn.minerealms.ImmersiveAstra.belt.vessel.BeltWeather", false,
                        Armory.class.getClassLoader()).getMethod("support", ServerPlayer.class, String.class);
            } catch (ReflectiveOperationException | LinkageError unavailable) { return null; }
        }
    }

    static boolean space() {
        boolean ia = Platform.loaded("immersiveastra"), gcyr = Platform.loaded("gcyr");
        return Gear.space(ia, gcyr, ia && gcyr && Bridge.METHOD != null);
    }

    static boolean support(ServerPlayer player, Gear gear) {
        if (!space() || gear.kind != Gear.Kind.ORBIT) return false;
        try { return Boolean.TRUE.equals(Bridge.METHOD.invoke(null, player, gear.id())); }
        catch (ReflectiveOperationException | LinkageError failed) {
            com.mojang.logging.LogUtils.getLogger().warn("IA event unavailable", failed);
            return false;
        }
    }

    private Armory() {}
}
