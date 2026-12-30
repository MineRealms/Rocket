package cn.minerealms.ImmersiveAstra.client.eco;

import cn.minerealms.ImmersiveAstra.station.DirectoryBridge;
import cn.minerealms.ImmersiveAstra.client.gui.TerminalSkin;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import static cn.minerealms.ImmersiveAstra.client.gui.TerminalSkin.*;

/** Server-owned survey. Every operation is re-checked against the current player and equipment. */
public final class EnvironmentScreen extends Screen {
    private static final int W=478,H=282, AQUA=0xff68e5df, LINE=0xff244354, DARK=0xff0b1a26;
    private static final String[] CHANNELS={"dust","heat","acid","water","soil","stress"};
    private static final String[] PAGES={"map","plant","room","bio","planet"};
    private record Hit(int x,int y,int w,int h,String action){}
    private final List<Hit> hits=new ArrayList<>();
    private CompoundTag data;
    private byte[] map;
    private int[] readings;
    private BlockPos at;
    private int page, layer, mx,my,x0,y0, since, age, wait;
    private float scale;
    private String note="", tip="", confirm="";
    private int confirmation;
    private EnvironmentScreen(CompoundTag tag) {super(tr("title"));update(tag);}
    public static void accept(CompoundTag tag) {
        var mc=Minecraft.getInstance();
        if(mc.player==null||!mc.level.dimension().location().toString().equals(tag.getString("world")))return;
        if(tag.getBoolean("EcoPanel"))mc.setScreen(new EnvironmentScreen(tag));
        else if(mc.screen instanceof EnvironmentScreen current) current.update(tag);
    }
    private void update(CompoundTag tag) {
        if(data!=null && (!data.getString("world").equals(tag.getString("world")) ||
                data.getLong("at")!=tag.getLong("at") ||
                !java.util.Objects.equals(data.get("agreement"),tag.get("agreement")) ||
                !data.getCompound("plant").getString("pos").equals(tag.getCompound("plant").getString("pos")) ||
                !data.getCompound("plant").getString("mode").equals(tag.getCompound("plant").getString("mode")) ||
                !data.getCompound("room").getString("pos").equals(tag.getCompound("room").getString("pos"))))confirm="";
        data=tag; map=tag.getByteArray("map");readings=tag.getIntArray("readings");
        at=BlockPos.of(tag.getLong("at"));since=wait=0;
        if(tag.contains("notice")) {
            note=DirectoryBridge.ecoResult(tag.getString("notice"),Minecraft.getInstance().level);
            age=120;
        }
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init() {
        scale=Math.min(1.3f,Math.min((width-8f)/W,(height-8f)/H));
        x0=(int)((width-W*scale)/2);y0=(int)((height-H*scale)/2);
    }
    @Override public void tick() {
        if(age>0)age--;
        if(confirmation>0 && --confirmation==0)confirm="";
        if(wait>0)wait--;
        if(++since>=50 && wait==0 && confirm.isEmpty() && since%50==0)send("read");
    }
    private void send(String action) {
        DirectoryBridge.eco(action,data.getLong("nonce"));
        wait=12;
    }
    private static Component tr(String key,Object...args){return Component.translatable("ia.eco."+key,args);}
    private static String t(String key,Object...args){return tr(key,args).getString();}
    private static String loc(String key){return key.isEmpty()?"—":Component.translatable(key).getString();}
    private int n(String k){return data.getInt(k);}
    private boolean yes(String k){return data.getBoolean(k);}
    private boolean over(int x,int y,int w,int h){return mx>=x&&mx<x+w&&my>=y&&my<y+h;}
    private void text(GuiGraphics g,String s,int x,int y,int w,int color) {
        if(font.width(s)>w){
            if(over(x,y-2,w,13))tip=s;
            s=font.plainSubstrByWidth(s,Math.max(1,w-7))+"…";
        }
        g.drawString(font,s,x,y,color,false);
    }
    private void right(GuiGraphics g,String s,int x,int y,int color){text(g,s,x-font.width(s),y,font.width(s)+1,color);}
    private void bar(GuiGraphics g,int x,int y,int w,int v,int max,int color) {
        g.fill(x,y,x+w,y+4,LINE);
        int filled=Math.min(w, Math.max(0,(int)((long)w*v/Math.max(1,max))));
        if(filled>0)g.fill(x,y,x+filled,y+4,color);
        for(int i=1;i<10;i++)g.fill(x+w*i/10,y,x+w*i/10+1,y+4,DARK);
    }
    private void action(GuiGraphics g,int x,int y,int w,String id,String label,boolean active) {
        boolean on=active && !yes("observer") && wait==0;
        boolean hot=over(x,y,w,21);
        TerminalSkin.button(g,x,y,w,21,on,hot,id.equals(confirm));
        String value=confirm.equals(id)?t("confirm"):label;
        text(g,value,x+Math.max(6,(w-font.width(value))/2),y+7,w-11,on?(hot?AQUA:TEXT):MUTED);
        if(on)hits.add(new Hit(x,y,w,21,id));
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(button!=0)return false;
        int a=(int)((x-x0)/scale),b=(int)((y-y0)/scale);
        for(Hit h:hits)if(a>=h.x&&b>=h.y&&a<h.x+h.w&&b<h.y+h.h){
            String id=h.action;
            if(id.equals("x"))onClose();
            else if(id.startsWith("page")){page=id.charAt(4)-'0';confirm="";age=0;}
            else if(id.startsWith("layer"))layer=id.charAt(5)-'0';
            else if(wait==0) {
                if(!confirm.equals(id) && !id.equals("report")){confirm=id;confirmation=80;return true;}
                confirm="";send(id);
            }
            return true;
        }
        return super.mouseClicked(x,y,button);
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial) {
        mx=(int)((mouseX-x0)/scale);my=(int)((mouseY-y0)/scale);hits.clear();tip="";
        g.pose().pushPose();g.pose().translate(x0,y0,0);g.pose().scale(scale,scale,1);
        shell(g,0,0,W,H);header(g,6,6,W-12,26);
        for(int i=0;i<4;i++)g.fill(14+i*4,22-i*3,16+i*4,25,AQUA);
        text(g,t("title"),37,15,155,TEXT);
        String name=data.getString("world");name=name.substring(name.indexOf(':')+1);
        right(g,name.toUpperCase(java.util.Locale.ROOT)+"   /   "+at.toShortString(),436,15,MUTED);
        text(g,"×",456,14,12,over(447,9,21,20)?RED:TEXT); hits.add(new Hit(447,9,21,20,"x"));
        for(int i=0;i<PAGES.length;i++){
            int x=10+i*92;
            boolean hot=over(x,35,90,21);
            g.fill(x,35,x+90,56,page==i?0xff204051:hot?LINE:0xff132636);
            if(i==page)g.fill(x,54,x+90,56,AQUA);
            text(g,"0"+(i+1),x+6,42,14,page==i?AQUA:MUTED);
            text(g,t(PAGES[i]),x+23,42,65,page==i?TEXT:MUTED);
            hits.add(new Hit(x,35,90,21,"page"+i));
        }
        if(page==0)survey(g);
        else if(page==1)plant(g,data.getCompound("plant"));
        else if(page==2)room(g,data.getCompound("room"));
        else biosphere(g,page==4);
        g.fill(12,256,466,257,LINE);
        String footer=age>0?note:t("help."+PAGES[page]);
        text(g,footer,15,264,387,age>0?AMBER:MUTED);
        right(g,since>100?t("stale"):t("live"),462,264,since>100?RED:GREEN);
        g.pose().popPose();
        if(!tip.isEmpty())g.renderTooltip(font,font.split(Component.literal(tip),Math.min(width-20,248)),mouseX,mouseY);
    }

    private static int mix(float t,int a,int b){
        int rgb=0xff000000;
        for(int shift=0;shift<=16;shift+=8)rgb|=(int)((a>>shift&255)*(1-t)+(b>>shift&255)*t)<<shift;
        return rgb;
    }
    private static int tone(int v){return v>=65?RED:v>=30?AMBER:AQUA;}
    private void survey(GuiGraphics g){
        inset(g,10,60,187,191);inset(g,201,60,267,191);
        text(g,t("surface"),20,70,105,AQUA);
        right(g,t("wind")+" "+new String[]{"→","↓","←","↑"}[n("wind")&3],188,70,MUTED);
        for(int i=0;i<121 && map.length>=847;i++){
            int x=21+i%11*15,y=82+i/11*15;
            int v=map[i+layer*121],height=map[726+i];
            int gray=Math.max(0,Math.min(32,height-35));
            int color=v<0?0xff0a1722:0xff163441+gray*0x010101;
            if(v>0)color=mix(Math.min(1f,.22f+v*.01f),color,tone(v));
            g.fill(x,y,x+14,y+14,color);
            if(v>0)g.fill(x+2,y+11-Math.min(9,v/10),x+4,y+12,0xffdfefe8);
            if(i==60||over(x,y,15,15)) {
                g.renderOutline(x,y,14,14,i==60?TEXT:AMBER);
                if(over(x,y,15,15)){
                    tip=t("cell",(at.getX()>>4)+i%11-5,(at.getZ()>>4)+i/11-5)+" · "+t(CHANNELS[layer])+"  "+(v<0?t("unknown"):v+"%");
                }
            }
        }
        text(g,t(yes("underground")?"depth":"local"),211,70,139,TEXT);
        right(g,t("sun",n("light")),458,70,AMBER);
        for(int i=0;i<6;i++){
            int y=83+i*18,v=readings.length==6?readings[i]:0;
            if(layer==i || over(209,y,252,17))g.fill(208,y,461,y+16,LINE);
            text(g,t(CHANNELS[i]),214,y+4,89,layer==i?AQUA:TEXT);
            bar(g,303,y+6,111,v,100,tone(v));
            right(g,v+"%",455,y+4,tone(v));
            hits.add(new Hit(209,y,252,17,"layer"+i));
        }
        String provider=t("source."+n("provider"));
        text(g,provider+(n("external")>=0?"   "+n("external")+"%":""),212,197,148,MUTED);
        right(g,t("risk",n("env_threat")<0?"—":n("env_threat")),457,197,MUTED);
        int worst=0;
        for(int i=1;i<readings.length;i++)if(readings[i]>readings[worst])worst=i;
        text(g,yes("conflict")?t("conflict"):readings.length==6&&readings[worst]>=15?
                t("fix."+CHANNELS[worst]):t("stable"),212,214,242,yes("conflict")?AMBER:GREEN);
        if(data.hasUUID("agreement")){
            boolean signed=yes("signed");
            action(g,211,225,136,signed?"revoke":"consent",t(signed?"revoke":"consent",n("signatures"),n("parties")),true);
            if(over(211,225,136,21))tip=t("contract");
        }else if(n("parties")!=0)text(g,t("restricted"),212,233,137,AMBER);
        else text(g,t("alert",n("weather"),n("eta")<0?"—":n("eta")+"s"),212,233,137,TEXT);
        action(g,352,225,106,"report",t("report"),true);
    }
    private void card(GuiGraphics g,int i,String label,String value,int color,int v,int max){
        int x=10+153*i;
        inset(g,x,60,151,52);text(g,label,x+9,69,134,MUTED);
        text(g,value,x+9,85,134,color);bar(g,x+9,100,132,v,max,color);
    }
    private void row(GuiGraphics g,int x,int y,String key,String val,int color){
        text(g,t(key),x,y,89,MUTED);
        text(g,val,x+91,y,key.equals("input")||key.equals("reagent")||key.equals("waste")?99:120,color);
    }
    private void columns(GuiGraphics g){
        inset(g,10,116,227,109);inset(g,241,116,227,109);
    }
    private void empty(GuiGraphics g,String key) {
        inset(g,10,61,458,188);
        for(int i=0;i<3;i++){
            int y=79+i*54;
            g.fill(31,y,33,y+35,i==0?AQUA:LINE);
            text(g,"0"+(i+1),41,y+3,18,AQUA);
            text(g,t(key+"."+i),69,y+3,379,TEXT);
            text(g,t(key+".hint."+i),69,y+19,379,MUTED);
        }
    }
    private void plant(GuiGraphics g,CompoundTag p){
        if(!p.getBoolean("present")){empty(g,"factory");return;}
        String mode=p.getString("mode"),status=p.getString("status");
        int eu=p.getInt("eu"),stock=p.getInt("stock"),rate=p.getInt("rate");
        card(g,0,t("power"),eu+" EU",AQUA,eu,64000);
        card(g,1,t("throughput"),rate+" / 8",GREEN,rate,8);
        card(g,2,t("stock"),stock+"  /  "+p.getInt("seconds")+" s",AMBER,stock,64);
        columns(g);
        row(g,20,127,"module",loc("ia.abatement.mode."+mode),TEXT);
        row(g,20,145,"state",loc("ia.abatement.status."+status),status.equals("active")?GREEN:AMBER);
        row(g,20,163,"cost",p.getInt("cost")+" EU",TEXT);
        row(g,20,181,"total",""+p.getLong("total"),AQUA);
        if(mode.equals("heat"))row(g,20,199,"recovered",""+p.getLong("recovered"),AQUA);
        else row(g,20,199,"location",p.getString("pos"),TEXT);
        row(g,251,127,"input",loc(p.getString("input")),TEXT);
        row(g,251,145,"reagent",loc(p.getString("reagent")),TEXT);
        row(g,251,163,"waste",loc(p.getString("product")),AMBER);
        row(g,251,181,"buffer",p.getInt("output")+" / 64",TEXT);
        row(g,251,199,"route",t(p.getBoolean("bypass")?"bypass":p.getBoolean("outlet")?"venting":"capture"),GREEN);
        for(int j=0;j<3;j++) {
            String item=p.getString(j==0?"input":j==1?"reagent":"product");
            if(!item.startsWith("item.immersiveastra."))continue;
            var id=net.minecraft.resources.ResourceLocation.parse("immersiveastra:"+item.substring("item.immersiveastra.".length()));
            net.minecraft.world.item.ItemStack stack=net.minecraft.core.registries.BuiltInRegistries.ITEM
                    .getOptional(id).map(net.minecraft.world.item.Item::getDefaultInstance).orElse(net.minecraft.world.item.ItemStack.EMPTY);
            if(!stack.isEmpty())g.renderItem(stack,442,123+j*18);
        }
        int i=0;
        for(String key:new String[]{p.getBoolean("paused")?"resume":"pause",p.getBoolean("bypass")?"seal":"bypass","outlet","unload"}){
            action(g,11+i++*115,229,111,"plant_"+key,loc("ia.abatement.button."+key),
                    !key.equals("outlet") || mode.equals("acid") || mode.equals("dust") || mode.equals("heat"));
        }
    }
    private void room(GuiGraphics g,CompoundTag p){
        if(!p.getBoolean("present")){empty(g,"hab");return;}
        int press=p.getInt("pressure"),oxy=p.getInt("oxygen"),temp=p.getInt("temperature");
        card(g,0,t("pressure"),press+" kPa",press>=65?AQUA:RED,press,100);
        card(g,1,t("oxygen"),oxy+" kPa",oxy>=13?GREEN:RED,oxy,22);
        card(g,2,t("temperature"),temp+" °C",temp>=5&&temp<=36?AMBER:RED,temp+40,100);
        columns(g);
        row(g,20,127,"state",loc(p.getString("status")),p.getBoolean("breathable")?GREEN:RED);
        row(g,20,145,"volume",p.getInt("volume")+" m³",TEXT);
        row(g,20,163,"moisture",p.getInt("moisture")+"%",TEXT);
        row(g,20,181,"air",p.getInt("dust")+" / "+p.getInt("acid")+" / "+p.getInt("heat"),AMBER);
        row(g,20,199,"reserve",p.getInt("seconds")+" s",AQUA);
        row(g,251,127,"outlet",loc(p.getString("ventStatus")),TEXT);
        row(g,251,145,"transfer",loc(p.getString("exchangeStatus")),TEXT);
        row(g,251,163,"flow",p.getInt("flow")+" / "+p.getInt("transfer"),GREEN);
        row(g,251,181,"stores",p.getInt("air")+" / "+p.getInt("water")+" mB",TEXT);
        row(g,251,199,p.getBoolean("sealed")?"location":"breach",p.getString(p.getBoolean("sealed")?"pos":"breach"),AMBER);
        int i=0;
        for(String key:new String[]{"enable","vent","exchange"}) {
            String label=loc("ia.room."+key)+"  ·  "+t(p.getBoolean(i==0?"enabled":key)?"on":"off");
            action(g,11+153*i++,229,149,"room_"+key,label,p.getBoolean("owner"));
        }
    }

    private void biosphere(GuiGraphics g,boolean planet) {
        boolean nativeZone=yes("bioNative"), mars=data.getString("world").equals("gcyr:mars");
        if(!nativeZone&&!mars){empty(g,"space");return;}
        if(planet&&!mars){empty(g,"preserve");return;}
        int stage=n("bioStage");
        if(planet){
            card(g,0,t("atmosphere"),n("bioGlobal")+"%",AQUA,n("bioGlobal"),100);
            card(g,1,t("votes"),n("bioVotes")+" / 2",GREEN,n("bioVotes"),2);
            card(g,2,t("supply"),n("bioOxygen")/1000+" / 10",AMBER,n("bioOxygen"),10000);
        }else{
            card(g,0,t("seeds"),""+n("bioSeeds"),AMBER,n("bioSeeds"),8);
            card(g,1,t("cover"),n("bioCover")+"%",GREEN,n("bioCover"),100);
            card(g,2,t("fertility"),n("bioFertility")+"%",AQUA,n("bioFertility"),100);
        }
        columns(g);
        row(g,20,127,"stage",t("stage."+stage),AQUA);
        row(g,20,145,"habitable",t(yes("bioSafe")?"yes":"no"),TEXT);
        row(g,20,163,"liquid",t(yes("bioLiquid")?"yes":"no"),TEXT);
        row(g,20,181,"orbit",n("bioOrbit")+" s",TEXT);
        row(g,20,199,"cert",n("bioSeconds")+" / "+n("bioCycle")+" s",AMBER);
        if(planet){
            row(g,251,127,"project",t(!yes("bioEnabled")?"off":yes("bioPaused")?"paused":"on"),GREEN);
            row(g,251,145,"protected",t(yes("bioProtected")?"yes":"no"),TEXT);
            row(g,251,163,"airWater",n("bioOxygen")+" / "+n("bioWater")+" mB",TEXT);
            row(g,251,181,"energy",n("bioHeat")+" FE",TEXT);
            row(g,251,199,"owner",t(yes("bioMine")?"yes":"no"),AQUA);
            int i=0;
            for(String k:new String[]{"enable","pause","protect","revert"})
                action(g,11+115*i++,229,111,"bio_"+k,loc("ia.biosphere.action."+k),yes("admin"));
        }else{
            text(g,t("next"),251,127,202,AQUA);
            int y=145;
            for(var line:font.split(tr(nativeZone?"native":"guide."+stage),203)){
                g.drawString(font,line,251,y,TEXT,false);y+=12;
                if(y>212)break;
            }
            if(nativeZone)action(g,11,229,455,"bio_reserve",loc("ia.biosphere.action.reserve"),true);
            else {
                int i=0;
                for(String k:new String[]{"seed","orbit","vote","supply"})
                    action(g,11+115*i++,229,111,"bio_"+k,loc("ia.biosphere.action."+k),true);
            }
        }
    }
}
