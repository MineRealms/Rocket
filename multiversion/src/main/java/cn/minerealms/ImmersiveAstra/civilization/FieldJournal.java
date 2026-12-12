package cn.minerealms.ImmersiveAstra.civilization;

import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class FieldJournal extends Item {
    private static final String NOTES = "PlanetaryFieldNotes";
    static final String GLYPH = "cloister_lens_reading";

    FieldJournal() {
        super(new Properties().stacksTo(1));
    }

    static boolean has(ItemStack book, String entry) {
        CompoundTag notes = book.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(NOTES);
        return notes != null && notes.getBoolean(entry);
    }

    static int count(ItemStack book) {
        int count = 0;
        for (FieldSite site : FieldSite.values()) if (has(book, site.id)) count++;
        return count;
    }

    @Override public InteractionResult onItemUseFirst(ItemStack book, UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        var state = level.getBlockState(context.getClickedPos());
        var site = FieldSite.forStation(state);
        if (site == null || player == null) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        String message;
        if (!state.getValue(BlockStateProperties.LIT) && site.instrument != FieldSite.CLOISTER) {
            message = "hint." + site.instrument.id;
        } else {
            message = has(book, site.id) ? "already" : "recorded";
            var entries = book.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(NOTES);
            entries.putBoolean(site.id, true);
            var otherHand = context.getHand() == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            if (site.instrument == FieldSite.CLOISTER && !entries.getBoolean(GLYPH) && FieldStation.hasLens(player.getItemInHand(otherHand))) {
                entries.putBoolean(GLYPH, true);
                message = "decoded";
            }
            CustomData.update(DataComponents.CUSTOM_DATA, book,
                    data -> data.put(NOTES, entries));
        }
        player.displayClientMessage(Component.translatable("field.immersiveastra." + message, site.title()), true);
        return InteractionResult.CONSUME;
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            FieldJournalScreen.open(stack);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flags) {
        lines.add(Component.translatable("field.immersiveastra.progress", count(stack), FieldSite.values().length));
    }
}
