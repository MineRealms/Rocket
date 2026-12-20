package cn.minerealms.armory;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** All controls are drawn in GUI pixels, including the live clearance indicator. */
final class AuroraScreen extends AbstractContainerScreen<AuroraMenu> {
    private static final int CYAN = 0xff6de9df, PAPER = 0xffe1ebef, DIM = 0xff91a7b9, AMBER = 0xffffb562;
    private static final int LEFT = 12, RIGHT = 133, ROW = 132;

    AuroraScreen(AuroraMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 252;
        imageHeight = 166;
    }

    @Override protected void renderLabels(GuiGraphics g, int x, int y) {}

    @Override protected void renderBg(GuiGraphics g, float delta, int x, int y) {
        g.pose().pushPose();
        g.pose().translate(leftPos, topPos, 0);
        g.fill(0,0,252,166,0xff52687b);
        g.fill(1,1,251,165,0xff0d1822);
        g.fill(1,1,251,24,0xff233848);
        g.fill(1,1,5,24,CYAN);
        g.drawString(font,title,12,9,PAPER,false);
        g.drawString(font,"HV  /  01",186,9,CYAN,false);
        g.fill(12,32,87,123,0xff152733);
        for (int i = 0; i < 7; i++) g.fill(16,40+i*12,83,41+i*12,0xff213744);
        for (int i = 0; i < 5; i++) g.fill(25+i*12,36,26+i*12,119,0xff213744);
        for (int side : new int[]{-1,1}) {
            int edge = 49+side*26;
            g.fill(edge-1,42,edge+1,114,0xff506a7c);
            for (int k = 0; k < 9; k++) g.fill(edge-2,44+k*8,edge+3,45+k*8,DIM);
        }
        for (int i = 0; i < 5; i++) g.fill(47-i,40+i*3,51+i,43+i*3,PAPER);
        g.fill(41,55,57,104,PAPER);
        g.fill(51,55,57,104,0xff8599ac);
        g.fill(41,60,57,65,0xff288789);
        g.fill(46,72,52,88,0xff163341);
        g.fill(48,74,50,86,CYAN);
        g.fill(41,92,57,95,AMBER);
        g.fill(36,99,41,110,DIM);
        g.fill(57,99,62,110,DIM);
        g.fill(43,104,55,108,0xff597787);
        g.fill(44,108,54,110,CYAN);
        g.fill(32,113,66,116,DIM);
        g.drawString(font,"AURORA   /   MK I",98,37,DIM,false);
        int status = menu.ready() ? CYAN : AMBER;
        g.fill(98,55,104,61,status);
        g.drawString(font,AuroraMissile.text(menu.ready() ? "ready" : "low"),110,54,status,false);
        g.fill(98,71,240,72,0xff334959);
        g.drawString(font,AuroraMissile.text("field"),98,81,PAPER,false);
        g.drawString(font,AuroraMissile.text("duration"),98,96,DIM,false);
        g.drawString(font,AuroraMissile.text("pve"),98,111,DIM,false);
        button(g,LEFT,"remove",DIM,x,y,true);
        button(g,RIGHT,"start",CYAN,x,y,menu.ready());
        g.pose().popPose();
    }

    private boolean over(int left, double x, double y) {
        return x >= leftPos+left && x < leftPos+left+107 && y >= topPos+ROW && y < topPos+ROW+23;
    }

    private void button(GuiGraphics g, int left, String key, int tint, int x, int y, boolean enabled) {
        int color = enabled ? tint : 0xff495865;
        boolean hot = enabled && over(left,x,y);
        g.fill(left,ROW,left+107,ROW+23,color);
        if (!hot) g.fill(left+1,ROW+1,left+106,ROW+22,0xff172b37);
        var label = AuroraMissile.text(key);
        g.drawString(font,label,left+(107-font.width(label))/2,ROW+8,hot ? 0xff10202a : color,false);
    }

    @Override public boolean mouseClicked(double x, double y, int key) {
        if (key == 0 && (over(LEFT,x,y) || over(RIGHT,x,y))) {
            boolean start = over(RIGHT,x,y);
            if ((!start || menu.ready()) && minecraft != null && minecraft.gameMode != null)
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, start ? AuroraMenu.START : AuroraMenu.REMOVE);
            return true;
        }
        return super.mouseClicked(x,y,key);
    }
}
