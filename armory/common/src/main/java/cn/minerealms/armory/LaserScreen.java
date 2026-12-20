package cn.minerealms.armory;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

final class LaserScreen extends AbstractContainerScreen<LaserMenu> {
    private static final int CYAN=0xff75dac7, WHITE=0xffe1e7ed, DIM=0xff9db0bc, GOLD=0xffefb15f;
    private static final String[] KEYS = {"route","area","guard","charge"};
    private final ItemStack advanced = new ItemStack(Armory.item(Gear.LUV_LASER_CANNON));
    private final ItemStack icon = new ItemStack(Armory.item(Gear.LASER_CANNON));

    LaserScreen(LaserMenu menu, Inventory inv, Component title) {
        super(menu,inv,title);
        imageWidth=252;
        imageHeight=171;
    }

    private boolean enabled(int i) { return i==2 || (i==3 ? !menu.ship() : menu.ship()); }
    private boolean over(int i,double x,double y) {
        int top = topPos+33+25*i;
        return x>=leftPos+111 && x<leftPos+240 && y>=top && y<top+21;
    }
    @Override protected void renderLabels(GuiGraphics g,int x,int y) {}
    @Override protected void renderBg(GuiGraphics g,float partial,int mx,int my) {
        g.pose().pushPose();
        g.pose().translate(leftPos,topPos,0);
        g.fill(0,0,252,171,0xff53626b);
        g.fill(1,1,251,170,0xff101a21);
        g.fill(1,1,251,24,0xff293b47);
        g.fill(1,1,5,24,GOLD);
        g.drawString(font,title,12,9,WHITE,false);
        g.drawString(font,LaserStation.label(menu.ship()?"ship":"local"),172,9,CYAN,false);
        g.fill(12,33,101,104,0xff1c2d36);
        for(int i=0;i<7;i++)g.fill(15,38+10*i,98,39+10*i,0xff293b47);
        g.pose().pushPose();
        g.pose().translate(24,36,0);
        g.pose().scale(4,4,1);
        g.renderItem(menu.luv()?advanced:icon,0,0);
        g.pose().popPose();
        g.drawString(font,menu.luv()?"LuV  /  EU":"IV  /  EU",12,111,DIM,false);
        g.drawString(font,Integer.toString(menu.energy()),12,122,WHITE,false);
        for(int i=0;i<4;i++) {
            int y=33+i*25;
            int color=!enabled(i)?0xff637480:i==3?GOLD:menu.active(1<<i)?CYAN:WHITE;
            g.fill(111,y,240,y+21,enabled(i)&&over(i,mx,my)?0xff375668:0xff23343f);
            g.fill(111,y,114,y+21,color);
            g.drawString(font,LaserStation.label(KEYS[i]),120,y+7,color,false);
            String state=!enabled(i)?"--":i==3?"+":menu.active(1<<i)?"ON":"OFF";
            g.drawString(font,state,233-font.width(state),y+7,color,false);
        }
        g.fill(12,139,240,140,0xff445662);
        g.drawString(font,LaserStation.label("status."+menu.status()),12,149,menu.status()>=3&&menu.status()!=5&&menu.status()!=6?GOLD:CYAN,false);
        g.pose().popPose();
    }

    @Override public boolean mouseClicked(double x,double y,int button) {
        if (button==0 && minecraft!=null && minecraft.gameMode!=null)
            for(int i=0;i<4;i++) if(enabled(i)&&over(i,x,y)) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId,1<<i);
                return true;
            }
        return super.mouseClicked(x,y,button);
    }
}
