package cn.minerealms.ImmersiveAstra.civilization;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifier;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.List;

final class CoreSampler extends PickaxeItem {
    private static final ResourceLocation LUNAR = ResourceLocation.fromNamespaceAndPath("gcyr", "lunar_stone");
    private static final ResourceLocation MARTIAN = ResourceLocation.fromNamespaceAndPath("gcyr", "martian_rock");

    CoreSampler() { super(Tiers.IRON, 0, -2.8F, new Properties().durability(96)); }

    private static Item sample(BlockState state) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        if (LUNAR.equals(id)) return ExpeditionMaterials.LUNAR_ROCK_FLOUR.get();
        if (MARTIAN.equals(id)) return ExpeditionMaterials.MARTIAN_ROCK_FLOUR.get();
        return null;
    }

    @Override public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
        return !player.isCreative() && sample(state) != null;
    }

    @Override public void appendHoverText(ItemStack stack, Level level, List<Component> text, TooltipFlag flag) {
        text.add(Component.translatable("item.immersiveastra.core_sampler.hint"));
    }

    // Use the normal harvest pipeline so cancelled/protected breaks never create samples.
    static final class SampleLoot extends LootModifier {
        static final Codec<SampleLoot> CODEC = RecordCodecBuilder.create(instance -> codecStart(instance).apply(instance, SampleLoot::new));

        SampleLoot(LootItemCondition[] conditions) { super(conditions); }

        @Override protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> drops, LootContext ctx) {
            BlockState state = ctx.getParamOrNull(LootContextParams.BLOCK_STATE);
            if (state == null || !ctx.getQueriedLootTableId().equals(state.getBlock().getLootTable())) return drops;
            Item flour = sample(state);
            if (flour != null) {
                drops.clear();
                drops.add(new ItemStack(flour));
            }
            return drops;
        }

        @Override public Codec<? extends IGlobalLootModifier> codec() { return CODEC; }
    }
}
