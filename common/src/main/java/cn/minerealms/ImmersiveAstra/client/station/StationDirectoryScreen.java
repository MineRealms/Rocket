package cn.minerealms.ImmersiveAstra.client.station;

import cn.minerealms.ImmersiveAstra.core.station.StationDirectory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import java.util.ArrayList;
import java.util.List;

/** The directory never fabricates a travel request or teleports the player. */
public final class StationDirectoryScreen extends Screen {
    private static final int W = 312, H = 224;
    private static final int WHITE = 0xffe2edf2, BLUE = 0xff78dfec, DIM = 0xff95b0be, GOLD = 0xffffbf68;
    private static final String[] ROLES = {"visitor", "crew", "engineer", "cargo"};
    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean inside(double mx, double my) { return mx >= x && mx < x+w && my >= y && my < y+h; }
    }
    private final List<Hit> hits = new ArrayList<>();
    private final CompoundTag snapshot;
    private final ListTag rows;
    private final boolean neo, freight;
    private int left, top, mx, my, selected, role;
    private String dialog = "";
    private boolean chart;
    private EditBox input;

    public static void show(CompoundTag tag, boolean neo) {
        var client = Minecraft.getInstance();
        if (client.player == null) return;
        if (tag.getBoolean("Update")) {
            if (!(client.screen instanceof StationDirectoryScreen old) || old.freight) return;
            var updated = new StationDirectoryScreen(tag,neo);
            updated.chart = old.chart;
            if (!old.rows.isEmpty()) {
                var id = old.rows.getCompound(old.selected).getUUID("Id");
                for (int i=0;i<updated.rows.size();i++) {
                    if (id.equals(updated.rows.getCompound(i).getUUID("Id"))) updated.selected = i;
                }
            }
            client.setScreen(updated);
        } else client.setScreen(new StationDirectoryScreen(tag,neo));
    }

    private StationDirectoryScreen(CompoundTag tag, boolean neo) {
        super(tr("stations"));
        snapshot = tag;
        rows = tag.getList("Rows", Tag.TAG_COMPOUND);
        freight = tag.hasUUID("Station");
        this.neo = neo;
    }

    private static Component tr(String key) { return Component.translatable("ia.directory." + key); }
    private static String text(String key) { return tr(key).getString(); }
    @Override public boolean isPauseScreen() { return false; }

    @Override protected void init() {
        left = (width-W)/2;
        top = (height-H)/2;
        input = addWidget(new EditBox(font, left+15, top+151, W-30, 16, tr("name")));
        input.setBordered(false);
        input.setTextColor(WHITE);
        input.setVisible(false);
        dialog = "";
    }

    private void run(String command) {
        if (minecraft.getConnection() != null) minecraft.getConnection().sendCommand(command);
        onClose();
    }

    private void page(int n) {
        run(freight ? "ia station directory freight " + snapshot.getUUID("Station") + " " + n : "ia station directory " + n);
    }

    private void prompt(String action) {
        dialog = action;
        boolean edit = switch (action) {
            case "rename", "transfer", "grant", "revoke", "retire", "relocate", "strip" -> true;
            default -> false;
        };
        input.setVisible(edit);
        input.setMaxLength(action.equals("rename") ? 40 : 16);
        input.setValue(action.equals("rename") ? rows.getCompound(selected).getString("Name") : "");
        setFocused(edit ? input : null);
    }

    private String prefix(CompoundTag row) {
        return "ia station " + row.getUUID("Id") + " ";
    }

    private void confirm(CompoundTag row) {
        String value = input.getValue().strip();
        if (dialog.equals("type")) return;
        if (dialog.equals("retire") || dialog.equals("relocate") || dialog.equals("strip")) {
            if (!value.equalsIgnoreCase(code(row))) return;
            run(prefix(row) + (!dialog.equals("retire") ? dialog : neo ? "decommission" : "retire") + " confirm");
        } else if (dialog.equals("rename")) {
            if (!value.isBlank()) run(prefix(row) + "rename " + value);
        } else if (dialog.equals("grant") || dialog.equals("revoke") || dialog.equals("transfer")) {
            if (value.matches("[a-zA-Z0-9_]{1,16}"))
                run(prefix(row) + dialog + " " + (dialog.equals("transfer") ? "" : ROLES[role] + " ") + value);
        } else if (dialog.equals("teamown")) {
            run(prefix(row) + "team own");
        } else if (dialog.equals("refit")) {
            run(prefix(row) + "refit");
        } else if (dialog.equals("team")) {
            run(prefix(row) + "team " + (row.getBoolean("Team") ? "off" : "on"));
        } else if (dialog.equals("archive")) {
            run(prefix(row) + (row.getBoolean("Archived") ? (neo ? "unseal" : "restore") : (neo ? "seal" : "archive")));
        }
    }

    private static String code(CompoundTag row) { return row.getUUID("Id").toString().substring(0,8); }
    private void label(GuiGraphics g, String s, int x, int y, int w, int color) {
        g.drawString(font, font.plainSubstrByWidth(s,w), x,y,color,false);
    }

    private void button(GuiGraphics g, int x, int y, int w, String name, int color, Runnable action) {
        Hit hit = new Hit(x,y,w,16,action);
        hits.add(hit);
        boolean hot = hit.inside(mx,my);
        g.fill(x,y,x+w,y+16,hot ? 0xff2b4b59 : 0xff192e3a);
        g.fill(x,y+15,x+w,y+16,hot ? color : 0xff365361);
        String s = font.plainSubstrByWidth(name,w-4);
        label(g,s,x+(w-font.width(s))/2,y+4,w-2,color);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        mx = mouseX-left;
        my = mouseY-top;
        hits.clear();
        g.fill(0,0,width,height,0xa000060c);
        g.pose().pushPose();
        g.pose().translate(left,top,0);
        g.fill(0,0,W,H,0xff0c1923);
        g.fill(0,0,W,2,BLUE);
        g.fill(0,2,W,26,0xff172e3b);
        label(g, "IA  /  " + text(freight ? "freight" : "stations"), 9,10,168,WHITE);
        if (!freight) button(g,111,6,62,text(chart ? "list" : "map"),BLUE,() -> chart=!chart);
        int page = snapshot.getInt("Page"), last = snapshot.getInt("Last");
        if (page > 0) button(g,178,6,18,"<",BLUE,() -> page(page-1));
        label(g,(page+1) + " / " + (last+1),202,10,52,DIM);
        if (page < last) button(g,254,6,18,">",BLUE,() -> page(page+1));
        button(g,278,6,26,"X",GOLD,this::onClose);
        if (chart && !rows.isEmpty()) {
            chart(g);
        } else {
        label(g,freight ? snapshot.getString("Name") : text("name"),10,32,128,DIM);
        label(g,text(freight ? "pending" : "type"),143,32,60,DIM);
        label(g,text(freight ? "trips" : "orbit"),205,32,44,DIM);
        label(g,text("status"),253,32,50,DIM);
        if (rows.isEmpty()) label(g,text(freight ? "no_routes" : "empty"),10,74,290,DIM);
        for (int i=0; i<rows.size(); i++) {
            final int index = i;
            var row = rows.getCompound(i);
            int y = 45 + i*18;
            Hit hit = new Hit(7,y,298,17,() -> selected=index);
            hits.add(hit);
            boolean active = selected == i;
            g.fill(7,y,305,y+17,active ? 0xff204353 : hit.inside(mx,my) ? 0xff1b3440 : 0xff122430);
            if (active) g.fill(7,y,9,y+17,BLUE);
            label(g,code(row),12,y+4,52,DIM);
            label(g,row.getString("Name"),66,y+4,74,WHITE);
            label(g,freight ? "" + row.getInt("Pending") : text(row.getString("Type")),143,y+4,59,BLUE);
            label(g,freight ? "" + row.getLong("Trips") : text(row.getString("Orbit")),205,y+4,45,WHITE);
            label(g,freight ? row.getString("Status") : text(row.getString("Status")),253,y+4,50,GOLD);
        }
        }
        button(g,8,200,69,text("refresh"),DIM,() -> page(page));
        if (freight) button(g,81,200,70,text("back"),WHITE,() -> run("ia station directory"));
        if (!rows.isEmpty()) {
            var row = rows.getCompound(selected);
            if (!dialog.isEmpty()) {
                hits.clear();
                g.fill(6,136,306,220,0xff102734);
                modal(g,row);
            } else if (freight) {
                label(g,row.getString("Name") + "   /   " + row.getString("Status"),10,145,292,WHITE);
                boolean on = row.getBoolean("Enabled");
                button(g,156,200,147,text(on ? "pause" : "enable"),on ? GOLD : BLUE,() ->
                        run("ia station directory route " + snapshot.getUUID("Station") + " " + row.getUUID("Id") + " " + !on));
            } else actions(g,row);
        }
        g.pose().popPose();
        if (input.isVisible()) input.render(g,mouseX,mouseY,partial);
        if (!chart && dialog.isEmpty() && mx >= 7 && mx < 305 && my >= 45 && my < 45 + rows.size()*18) {
            var row = rows.getCompound((my-45)/18);
            g.renderComponentTooltip(font,tooltip(row),mouseX,mouseY);
        }
    }

    private List<Component> tooltip(CompoundTag row) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(row.getString("Name") + " [" + code(row) + "]"));
        if (freight) return lines;
        if (row.getBoolean("Owner")) lines.add(tr(row.getBoolean("TeamOwned") ? "captain" : "own"));
        int mask = row.getInt("PersonalRoles");
        List<String> personal = new ArrayList<>();
        for (int i=0;i<ROLES.length;i++) if ((mask & (1 << i)) != 0) personal.add(text(ROLES[i]));
        if (!personal.isEmpty()) lines.add(Component.translatable("ia.directory.personal_roles",String.join(", ",personal)));
        if (row.getBoolean("TeamCrew")) {
            lines.add(Component.translatable("ia.directory.inherited_role",tr("crew")));
        }
        return lines;
    }

    // Schematic deliberately receives no world coordinates. A visitor only sees authorized rows.
    private void chart(GuiGraphics g) {
        g.fill(7,29,305,135,0xff09131e);
        for (int i=0;i<48;i++) {
            int x=10+(i*83)%120,y=34+(i*i*47)%94;
            g.fill(x,y,x+1,y+1,0xff325165);
        }
        for (int ring=0;ring<2;ring++) {
            int cx=ring==0?48:105,cy=ring==0?78:57;
            int r=ring==0?35:22;
            for (int i=0;i<128;i++) {
                double angle=i*Math.PI/64.0;
                int x=cx+(int)Math.round(r*Math.cos(angle));
                int y=cy+(int)Math.round(.73*r*Math.sin(angle));
                g.fill(x,y,x+1,y+1,0xff365464);
            }
            int size=ring==0?10:6;
            for(int y=-size;y<=size;y++) {
                int span=(int)Math.sqrt(size*size-y*y);
                g.fill(cx-span,cy+y,cx+span+1,cy+y+1,ring==0?0xff357d98:0xff93999e);
                if(span>2)g.fill(cx-span,cy+y,cx-span+2,cy+y+1,ring==0?0xff7ddae4:0xffd0d8dd);
            }
        }
        for(int i=0;i<rows.size();i++) {
            final int index=i;
            var row=rows.getCompound(i);
            boolean moon="moon".equals(row.getString("Orbit"));
            double angle=(i*2*Math.PI/5)-Math.PI*.5;
            int x=(moon?105:48)+(int)Math.round((moon?22:35)*Math.cos(angle));
            int y=(moon?57:78)+(int)Math.round((moon?16:26)*Math.sin(angle));
            int hue=i==selected?GOLD:row.getBoolean("Archived")?DIM:BLUE;
            Hit dot=new Hit(x-6,y-6,13,13,()->selected=index);
            int top=32+i*16;
            Hit line=new Hit(135,top,166,15,()->selected=index);
            hits.add(dot);hits.add(line);
            if(line.inside(mx,my)||dot.inside(mx,my)||i==selected) {
                g.fill(135,top,302,top+15,0xff204353);
                g.fill(x-5,y-5,x+6,y+6,0xff274653);
            }
            label(g,""+(i+1),x-3,y-4,8,hue);
            label(g,(i+1)+"  "+row.getString("Name"),138,top+4,104,hue);
            label(g,code(row),245,top+4,54,DIM);
        }
        var row=rows.getCompound(selected);
        label(g,text(row.getString("Orbit"))+" / "+text(row.getBoolean("Owner")?"own":
                row.getBoolean("Dock")?"crew":row.getBoolean("Cargo")?"cargo":"visitor"),11,119,121,BLUE);
        var ports=row.getString("PortClaims");
        label(g,ports.isEmpty()?text("unreserved"):text("reserved")+" "+ports,136,119,165,GOLD);
    }

    private void actions(GuiGraphics g, CompoundTag row) {
        boolean owner = row.getBoolean("Owner"), archived = row.getBoolean("Archived");
        label(g,row.getString("Name"),9,139,185,WHITE);
        label(g,text(owner ? "own" : "shared") + "  /  " + text("deck") + " " + (1+row.getInt("Deck")),197,139,106,DIM);
        if (row.getBoolean("Dock")) button(g,8,154,69,text("select"),BLUE,() -> run(prefix(row)+"select"));
        if (row.getBoolean("Cargo")) button(g,81,154,70,text("freight"),BLUE,() -> run("ia station directory freight "+row.getUUID("Id")+" 0"));
        if (row.getBoolean("PendingCaptain")) {
            button(g,8,175,147,text("confirm_captain"),GOLD,() -> run(prefix(row)+"team confirm"));
        }
        if (!owner) return;
        if (!(neo && archived)) button(g,155,154,72,text("rename"),WHITE,() -> prompt("rename"));
        if (!archived) button(g,231,154,73,text("type"),WHITE,() -> prompt("type"));
        button(g,8,175,69,text("grant"),WHITE,() -> prompt("grant"));
        button(g,81,175,70,text("revoke"),WHITE,() -> prompt("revoke"));
        button(g,155,175,72,text(row.getBoolean("Team") ? "teamoff" : "teamon"),WHITE,() -> prompt("team"));
        button(g,231,175,73,text("transfer"),GOLD,() -> prompt("transfer"));
        if (neo && archived) {
            button(g,81,200,70,text("relocate"),GOLD,() -> prompt("relocate"));
            button(g,155,154,72,text("strip"),GOLD,() -> prompt("strip"));
        } else if (!neo && row.getBoolean("Legacy") && !archived) {
            button(g,81,200,70,text("refit"),GOLD,() -> prompt("refit"));
        } else if (!archived && !row.getBoolean("TeamOwned")) {
            button(g,81,200,70,text("teamown"),GOLD,() -> prompt("teamown"));
        }
        button(g,155,200,72,text(archived ? "restore" : "archive"),GOLD,() -> prompt("archive"));
        if (!neo || archived) button(g,231,200,73,text("retire"),GOLD,() -> prompt("retire"));
    }

    private void modal(GuiGraphics g, CompoundTag row) {
        if (dialog.equals("type")) {
            for (int i=0;i<StationDirectory.TYPES.size();i++) {
                String type = StationDirectory.TYPES.get(i);
                button(g,10+i%3*99,140+i/3*19,94,text(type),WHITE,
                        () -> run("ia station directory type " + row.getUUID("Id") + " " + type));
            }
        } else {
            String title = switch (dialog) {
                case "archive" -> text(row.getBoolean("Archived") ? "restore" : "archive");
                case "team" -> text(row.getBoolean("Team") ? "teamoff" : "teamon");
                case "retire", "relocate", "strip" -> text(dialog) + "  /  " + text("code") + " " + code(row);
                case "transfer","grant","revoke" -> text(dialog) + "  /  " + text("player");
                default -> text(dialog);
            };
            if (input.isVisible()) g.fill(11,146,300,164,0xff08151c);
            label(g,title,12,169,186,GOLD);
            if (dialog.equals("grant") || dialog.equals("revoke"))
                button(g,201,166,98,text(ROLES[role])+" >",BLUE,() -> role=(role+1)%ROLES.length);
            button(g,201,199,98,text("confirm"),GOLD,() -> confirm(row));
        }
        button(g,11,199,90,text("cancel"),WHITE,() -> prompt(""));
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == 0) for (var hit : hits) {
            if (hit.inside(x-left,y-top)) { hit.action.run(); return true; }
        }
        return super.mouseClicked(x,y,button);
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == 257 && input.isVisible() && !dialog.isEmpty()) { confirm(rows.getCompound(selected)); return true; }
        if (key == 256 && !dialog.isEmpty()) { prompt(""); return true; }
        return super.keyPressed(key,scan,mods);
    }
}
