package cn.minerealms.astracivilization.bandfolk;

import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.FormattedText;

final class CrewHandbookScreen {
    private CrewHandbookScreen() {}

    static void open(@Nullable BandScreen ledger) {
        var pages = CrewHandbook.pages();
        Minecraft.getInstance().setScreen(new BookViewScreen(new BookViewScreen.BookAccess() {
            @Override public int getPageCount() { return pages.size(); }
            @Override public FormattedText getPageRaw(int page) { return pages.get(page); }
        }) {
            @Override public void onClose() {
                if (ledger != null && minecraft != null && minecraft.player != null
                        && minecraft.player.containerMenu == ledger.getMenu()) minecraft.setScreen(ledger);
                else super.onClose();
            }
        });
    }
}
