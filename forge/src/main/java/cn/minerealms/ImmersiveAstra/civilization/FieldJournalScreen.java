package cn.minerealms.ImmersiveAstra.civilization;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

final class FieldJournalScreen {
    static void open(ItemStack book) {
        List<Component> pages = new ArrayList<>();
        pages.add(Component.translatable("item.immersiveastra.field_journal").append("\n\n")
                .append(Component.translatable("field.immersiveastra.progress", FieldJournal.count(book), FieldSite.values().length))
                .append("\n\n").append(Component.translatable("field.immersiveastra.intro")));
        for (FieldSite site : FieldSite.values()) {
            if (FieldJournal.has(book, site.id)) {
                pages.add(site.title().copy().append("\n\n").append(Component.translatable("field.immersiveastra.notes." + site.id)));
            }
        }
        if (FieldJournal.has(book, FieldJournal.GLYPH)) pages.add(Component.translatable("field.immersiveastra.translation"));
        Minecraft.getInstance().setScreen(new BookViewScreen(new BookViewScreen.BookAccess() {
            public int getPageCount() { return pages.size(); }
            public FormattedText getPageRaw(int page) { return pages.get(page); }
        }));
    }

    private FieldJournalScreen() {}
}
