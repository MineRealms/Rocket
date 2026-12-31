package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;

final class CrewHandbookScreen {
    private CrewHandbookScreen() {}

    static void open(BandScreen ledger) {
        var pages = CrewHandbook.pages();
        Minecraft.getInstance().setScreen(new BookViewScreen(new BookViewScreen.BookAccess(pages)));
    }
}
