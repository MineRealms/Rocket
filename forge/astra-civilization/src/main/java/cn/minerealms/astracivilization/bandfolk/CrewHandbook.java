package cn.minerealms.astracivilization.bandfolk;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

final class CrewHandbook extends Item {
    private static final List<String> TOPICS = List.of("hire", "follow", "combat", "pay", "orders",
            "farm", "sort", "road", "team", "help", "extra", "gather");

    CrewHandbook() {
        super(new Properties().stacksTo(1));
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide)
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> CrewHandbookScreen.open(null));
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    @Override public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flags) {
        lines.add(Component.translatable("handbook.bandfolk.hint").withStyle(ChatFormatting.GRAY));
    }

    private static MutableComponent link(MutableComponent label, int page) {
        return label.withStyle(style -> style.withColor(ChatFormatting.DARK_BLUE).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.CHANGE_PAGE, Integer.toString(page))));
    }

    static List<Component> pages() {
        var pages = new ArrayList<Component>();
        var contents = Component.empty()
                .append(Component.translatable("item.bandfolk.handbook").withStyle(ChatFormatting.DARK_GREEN, ChatFormatting.BOLD))
                .append("\n").append(Component.translatable("handbook.bandfolk.contents").withStyle(ChatFormatting.DARK_GRAY));
        pages.add(contents);
        for (String topic : TOPICS) {
            String key = "handbook.bandfolk." + topic;
            var title = Component.translatable(key + ".title");
            contents.append("\n").append(link(Component.literal(pages.size() + ". ").append(title), pages.size() + 1));
            var text = topic.equals("combat")
                    ? Component.translatable(key + ".body", Component.keybind("key.bandfolk.ceasefire"))
                    : Component.translatable(key + ".body");
            pages.add(Component.empty().append(title.copy().withStyle(ChatFormatting.DARK_GREEN, ChatFormatting.BOLD))
                    .append("\n\n").append(text).append("\n\n")
                    .append(link(Component.translatable("handbook.bandfolk.back"), 1)));
        }
        return List.copyOf(pages);
    }
}
