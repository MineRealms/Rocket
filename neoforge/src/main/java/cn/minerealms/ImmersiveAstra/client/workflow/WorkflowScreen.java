package cn.minerealms.ImmersiveAstra.client.workflow;

import cn.minerealms.ImmersiveAstra.workflow.WorkflowNetwork;
import cn.minerealms.ImmersiveAstra.workflow.WorkflowGraph;
import com.google.gson.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import java.nio.file.*;
import java.util.*;

public final class WorkflowScreen extends Screen implements WorkflowPicker.Host {
    private CompoundTag view;
    private JsonObject graph;
    private String savedGraph, pendingGraph;
    private String pendingConfirmation = "";
    private final Map<String,CompoundTag> specs = new LinkedHashMap<>();
    private final Deque<String> history = new ArrayDeque<>();
    private final Deque<String> redoHistory = new ArrayDeque<>();
    private String selected="", palette="", source="", output="", status="";
    private double panX=12, panY=12, zoom=1, grabX, grabY;
    private boolean moving, moveRecorded, panning;
    private int scroll;
    private Rect2i editor = new Rect2i(0, 0, 0, 0), canvas, library, settings;
    private final WorkflowInspector inspector = new WorkflowInspector(this);
    private WorkflowPicker picker;
    private boolean buildingPicker;
    private final List<AbstractWidget> pickerWidgets = new ArrayList<>();
    private String hint = "";

    record GhostSlot(String node, String key, Rect2i area) {}
    private EditBox paletteSearch;
    private String search = "";
    private long nextProgressPoll;
    private boolean fitOnInit = true;
    private WorkflowScreen(CompoundTag data) {
        super(Component.translatable("astra.workflow.editor"));
        load(data);
    }
    public static void open(CompoundTag data) { Minecraft.getInstance().setScreen(new WorkflowScreen(data)); }
    public static void update(CompoundTag data) {
        Screen current = Minecraft.getInstance().screen;
        if (data.getBoolean("Progress")) {
            if (current instanceof WorkflowScreen screen) screen.updateProgress(data);
            if (current instanceof WorkflowScreen.Details details) details.updateProgress(data);
        } else if (current instanceof WorkflowScreen screen) {
            screen.load(data);
            screen.rebuildWidgets();
        }
    }
    private final java.util.Map<String,String> destinations = new java.util.HashMap<>();

    private String destination(JsonObject node) {
        for (var field : node.getAsJsonObject("params").entrySet()) {
            var value = field.getValue();
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) continue;
            var label = destinations.get(value.getAsString());
            if (label != null) return label;
        }
        return "";
    }

    private void load(CompoundTag data) {
        view=data.copy(); specs.clear();
        destinations.clear();
        for (Tag entry : list("Assets")) {
            var asset = (CompoundTag) entry;
            if (Set.of("station", "route", "elevator").contains(asset.getString("Kind")))
                destinations.put(asset.getString("Id"), asset.getString("Title"));
        }
        for(String key:List.of("Palette","Unavailable")) for(Tag t:list(key)) {
            CompoundTag s=(CompoundTag)t; specs.put(s.getString("Type"),s);
        }
        String retained = selected;
        try { graph=parse(data.getString("Graph")); }
        catch(RuntimeException ex) { graph=parse("{\"schema\":1,\"name\":\"Workflow\",\"nodes\":[],\"links\":[]}"); }
        savedGraph = graph.toString();
        pendingGraph = null;
        history.clear();
        redoHistory.clear();
        selected = node(retained) == null ? "" : retained;
        source = palette = hint = "";
        picker = null;
        status = message(data.getString("Status"));
    }
    private boolean updateProgress(CompoundTag data) {
        if (data.contains("Status") && !data.hasUUID("Workflow") && !view.hasUUID("Workflow")) {
            status = message(data.getString("Status"));
        }
        if (!data.hasUUID("Workflow") || !view.hasUUID("Workflow")
                || !data.getUUID("Workflow").equals(view.getUUID("Workflow"))) return false;
        view.put("Active", data.getList("Active", Tag.TAG_COMPOUND));
        view.put("Log", data.getList("Log", Tag.TAG_STRING));
        if (data.contains("Status")) status = message(data.getString("Status"));
        String update = data.getString("Update");
        if (data.contains("Revision") && !update.equals("preview")) {
            view.putLong("Revision", data.getLong("Revision"));
            view.putBoolean("Enabled", data.getBoolean("Enabled"));
        }
        if (update.equals("rejected")) pendingGraph = null;
        if (update.equals("saved") && pendingGraph != null) {
            savedGraph = pendingGraph;
            pendingGraph = null;
        }
        for (String key : List.of("Locked", "Assets", "Palette", "Unavailable", "Workflows")) {
            if (data.contains(key)) view.put(key, data.getList(key, Tag.TAG_COMPOUND));
        }
        return true;
    }

    private void pollProgress() {
        if (!view.hasUUID("Center") || !view.hasUUID("Workflow")) return;
        long now = net.minecraft.Util.getMillis();
        if (now < nextProgressPoll) return;
        nextProgressPoll = now + 2000;
        CompoundTag request = new CompoundTag();
        request.putUUID("Center", view.getUUID("Center"));
        request.putUUID("Workflow", view.getUUID("Workflow"));
        request.putString("Action", "observe");
        WorkflowNetwork.edit(request);
    }

    @Override public void tick() {
        pollProgress();
    }

    private static String message(String value){
        if(value.startsWith("{"))try{
            var component=Component.Serializer.fromJson(value, Minecraft.getInstance().level.registryAccess());
            if(component!=null)return component.getString();
        }catch(RuntimeException ignored){}
        return value;
    }
    private static JsonObject parse(String raw) {
        JsonObject g=JsonParser.parseString(raw).getAsJsonObject();
        if(g.get("schema").getAsInt()!=1) throw new IllegalArgumentException("Unsupported schema");
        Set<String> ids=new HashSet<>();
        for(JsonElement e:g.getAsJsonArray("nodes")) {
            JsonObject n=e.getAsJsonObject();
            if(!ids.add(str(n,"id")) || !Double.isFinite(num(n,"x")) || !Double.isFinite(num(n,"y"))) throw new IllegalArgumentException("Invalid node");
            n.get("type").getAsString(); n.get("params").getAsJsonObject();
        }
        for(JsonElement e:g.getAsJsonArray("links")) for(String k:List.of("from","out","to","in")) e.getAsJsonObject().get(k).getAsString();
        return g;
    }
    ListTag list(String k){return view.getList(k,Tag.TAG_COMPOUND);}
    boolean edit(){return view.getBoolean("CanEdit");}
    private static String str(JsonObject o,String k){return o.get(k).getAsString();}
    private static double num(JsonObject o,String k){return o.get(k).getAsDouble();}
    private JsonArray nodes(){return graph.getAsJsonArray("nodes");}
    private JsonArray links(){return graph.getAsJsonArray("links");}
    private JsonObject node(String id){for(JsonElement e:nodes()) if(str(e.getAsJsonObject(),"id").equals(id)) return e.getAsJsonObject(); return null;}
    private void remember(){
        if(history.size()==64)history.removeLast();
        history.push(graph.toString());
        redoHistory.clear();
    }
    private void undo(){
        if(!edit()||history.isEmpty())return;
        redoHistory.push(graph.toString());
        graph=parse(history.pop());
        source="";
        refreshWidgets();
    }
    private void redo(){
        if(!edit()||redoHistory.isEmpty())return;
        history.push(graph.toString());
        graph=parse(redoHistory.pop());
        source="";
        refreshWidgets();
    }
    private void send(String action,UUID slot){
        if (pendingGraph != null && List.of("save", "publish", "select", "refresh", "new", "delete").contains(action)) return;
        boolean destructive = action.equals("delete") || action.equals("cancel");
        boolean replacesDraft = List.of("select", "refresh", "new").contains(action);
        if (destructive || replacesDraft && !graph.toString().equals(savedGraph)) {
            String choice = action + ":" + slot + ":" + graph;
            if (!choice.equals(pendingConfirmation)) {
                pendingConfirmation = choice;
                status = tr(destructive ? "confirm_" + action : "confirm_discard");
                return;
            }
        }
        pendingConfirmation = "";
        if (!hint.isEmpty() && List.of("save","preview","publish").contains(action)) return;
        if(List.of("save","preview","publish").contains(action))try{WorkflowGraph.read(graph.toString());}catch(RuntimeException ex){status=ex.getMessage();return;}
        CompoundTag r=new CompoundTag(); if(view.hasUUID("Center"))r.putUUID("Center",view.getUUID("Center"));
        if(slot!=null)r.putUUID("Workflow",slot); else if(view.hasUUID("Workflow"))r.putUUID("Workflow",view.getUUID("Workflow"));
        if (action.equals("save") || action.equals("publish")) pendingGraph = graph.toString();
        r.putLong("Revision",view.getLong("Revision"));r.putString("Graph",graph.toString());r.putString("Action",action);WorkflowNetwork.edit(r);
    }
    String tr(String key){return Component.translatableWithFallback("astra.workflow."+key,key.equals("canvas_help")?"Drag a node from the palette. Right-click a node to edit.":key.replace('_',' ')).getString();}
    String title(CompoundTag s){return Component.translatable(s.getString("Title")).getString();}
    private List<CompoundTag> paletteRows(){
        String filter=search.strip().toLowerCase(Locale.ROOT);
        var rows=new ArrayList<CompoundTag>();
        for(Tag entry:list("Palette")) {
            var spec=(CompoundTag)entry;
            if(filter.isEmpty()||title(spec).toLowerCase(Locale.ROOT).contains(filter)
                    ||spec.getString("Type").contains(filter))rows.add(spec);
        }
        return rows;
    }
    @Override protected void init() {
        int jeiSpace = hasJei() ? Math.min(165, Math.max(66, width / 6)) : 0;
        int available = width - jeiSpace;
        int panelWidth = Math.min(930, available - 16);
        int panelHeight = Math.min(590, height - 24);
        int x = (available - panelWidth) / 2, y = (height - panelHeight) / 2;
        editor = new Rect2i(x, y, panelWidth, panelHeight);

        String[] actions = {"save", "publish", "run", "pause", "preview", "refresh", "undo", "files", "slots", "log"};
        int perRow = panelWidth < 460 && height >= 215 ? 5 : actions.length;
        int start = y + 22;
        for (int i = 0; i < actions.length; i++) {
            String action = actions[i];
            int column = i % perRow;
            int l = x + 6 + column * (panelWidth - 12) / perRow;
            int r = x + 6 + (column + 1) * (panelWidth - 12) / perRow;
            var button = button(Component.literal(tr(action)), l, start + i / perRow * 20, r - l - 3, 17, () -> {
                switch (action) {
                    case "undo" -> undo();
                    case "files", "slots", "log" -> dialog(action);
                    default -> send(action, null);
                }
            });
            button.active = switch (action) {
                case "publish" -> view.getBoolean("CanPublish");
                case "run", "pause" -> view.getBoolean("CanOperate");
                case "save", "undo" -> edit();
                default -> true;
            };
        }

        int top = start + (actions.length / perRow) * 20 + 2;
        int bodyHeight = bottom(editor) - 22 - top;
        int libraryWidth = Math.min(143, Math.max(65, panelWidth / 5));
        int settingsWidth = Math.min(220, Math.max(92, panelWidth / 3));
        library = new Rect2i(x + 5, top, libraryWidth, bodyHeight);
        settings = new Rect2i(right(editor) - settingsWidth - 5, top, settingsWidth, bodyHeight);
        canvas = new Rect2i(right(library) + 3, top, settings.getX() - right(library) - 6, bodyHeight);

        paletteSearch = field(Component.translatable("astra.workflow.search"), x + 10, top + 18, libraryWidth - 12);
        paletteSearch.setMaxLength(64);
        paletteSearch.setValue(search);
        paletteSearch.setHint(Component.translatable("astra.workflow.search"));
        paletteSearch.setResponder(value -> { search = value; scroll = 0; });
        button(Component.literal(tr("fit")), right(editor) - 74, bottom(editor) - 19, 67, 15, this::frameGraph);
        inspector.build(settings, picker == null);
        pickerWidgets.clear();
        if (picker != null) {
            buildingPicker = true;
            picker.build(editor);
            buildingPicker = false;
        }
        if (fitOnInit) {
            fitOnInit = false;
            frameGraph();
            if (!nodes().isEmpty() && zoom < .56) {
                zoom = .67;
                panX = 12 - nodes().asList().stream().mapToDouble(n -> num(n.getAsJsonObject(), "x")).min().orElse(0) * zoom;
                panY = 12 - nodes().asList().stream().mapToDouble(n -> num(n.getAsJsonObject(), "y")).min().orElse(0) * zoom;
            }
        }
    }

    private void frameGraph() {
        if (nodes().isEmpty()) { panX = panY = 12; zoom = 1; return; }
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (JsonElement entry : nodes()) {
            JsonObject n = entry.getAsJsonObject();
            double x = num(n, "x"), y = num(n, "y");
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            maxX = Math.max(maxX, x + 132);
            maxY = Math.max(maxY, y + 20 + rows(n) * 14);
        }
        zoom = Math.max(.18, Math.min(1.25, Math.min((canvas.getWidth() - 20) / (maxX - minX),
                (canvas.getHeight() - 20) / (maxY - minY))));
        panX = (canvas.getWidth() - (maxX - minX) * zoom) / 2 - minX * zoom;
        panY = (canvas.getHeight() - (maxY - minY) * zoom) / 2 - minY * zoom;
    }

    Font font() { return font; }
    @Override public boolean hasJei() { return net.neoforged.fml.ModList.get().isLoaded("jei"); }
    Rect2i editorBounds() { return editor; }
    JsonObject selectedNode() { return node(selected); }

    static int right(Rect2i area) { return area.getX() + area.getWidth(); }
    static int bottom(Rect2i area) { return area.getY() + area.getHeight(); }
    static boolean contains(Rect2i area, double x, double y) {
        return x >= area.getX() && x < right(area) && y >= area.getY() && y < bottom(area);
    }

    @Override public WorkflowSkin.CommandButton button(Component text, int x, int y, int width, int height, Runnable action) {
        var button = WorkflowSkin.button(text, b -> action.run()).bounds(x, y, width, height).build();
        return place(button);
    }

    @Override public WorkflowSkin.Field field(Component name, int x, int y, int width) {
        var field = new WorkflowSkin.Field(font, x, y, width, 17, name);
        field.setMaxLength(256);
        return place(field);
    }

    private <T extends AbstractWidget> T place(T widget) {
        if (!buildingPicker) return addRenderableWidget(widget);
        pickerWidgets.add(widget);
        return addWidget(widget);
    }

    void hint(String text) { hint = text; }
    void clearHint(String text) { if (hint.equals(text)) hint = ""; }
    @Override public void refreshWidgets() {
        clearHint("invalid_parameter");
        rebuildWidgets();
    }

    void openPicker(WorkflowPicker value) {
        picker = value;
        refreshWidgets();
        picker.focusSearch();
    }

    @Override public void closePicker() {
        picker = null;
        refreshWidgets();
    }

    @Override public void focusPicker(EditBox field) {
        setFocused(field);
        field.setFocused(true);
    }

    GhostSlot ingredientTarget() {
        if (!edit()) return null;
        GhostSlot target = inspector.ingredientTarget();
        if (target == null || picker == null) return target;
        Rect2i popupSlot = picker.ingredientSlot();
        return popupSlot == null ? null : new GhostSlot(target.node(), target.key(), popupSlot);
    }

    void acceptIngredient(GhostSlot target, WorkflowIngredient value) {
        GhostSlot current = ingredientTarget();
        if (current == null || !current.node().equals(target.node()) || !current.key().equals(target.key())
                || current.area().getX() != target.area().getX() || current.area().getY() != target.area().getY()) return;
        changeParameter(target.node(), target.key(), new JsonPrimitive(value.value()), true);
        closePicker();
    }

    void changeParameter(String nodeId, String key, JsonElement value, boolean rememberChange) {
        JsonObject target = node(nodeId);
        if (!edit() || target == null) return;
        JsonObject params = target.getAsJsonObject("params");
        if (Objects.equals(params.get(key), value)) return;
        if (rememberChange) remember();
        if (value == null) params.remove(key);
        else params.add(key, value);
    }

    private void select(String id) {
        if (selected.equals(id)) return;
        selected = id;
        hint = "";
        inspector.reset();
        refreshWidgets();
    }


    CompoundTag spec(JsonObject n){return specs.getOrDefault(str(n,"type"),new CompoundTag());}
    private String[] pins(JsonObject n,boolean out){
        String key=out?"Outputs":"Inputs",raw=spec(n).getString(key);
        if(!spec(n).isEmpty())return raw.isBlank()?new String[0]:raw.split(",");
        Set<String> names=new LinkedHashSet<>();
        for(JsonElement e:links()){JsonObject l=e.getAsJsonObject();if(str(l,out?"from":"to").equals(str(n,"id")))names.add(str(l,out?"out":"in"));}
        return names.toArray(String[]::new);
    }
    String lock(String id){
        JsonObject selectedNode=node(id);
        if(selectedNode==null)return "";
        CompoundTag definition=spec(selectedNode);
        if(definition.isEmpty())return "immersiveastra.workflow.status.unknown_node";
        if(str(selectedNode,"type").equals("cargo_handoff"))return "immersiveastra.workflow.status.physical_transport_required";
        if(list("Unavailable").contains(definition))return "immersiveastra.workflow.status.not_unlocked";
        JsonObject fields=JsonParser.parseString(definition.getString("Parameters")).getAsJsonObject();
        JsonObject params=selectedNode.getAsJsonObject("params");
        for(var field:fields.entrySet()){
            String type=field.getValue().getAsString();
            if(!Set.of("pad","station","location","route","signal","elevator","asset","bus","machine","pipe","gate").contains(type))continue;
            var value=params.get(field.getKey());
            if(value==null||!value.isJsonPrimitive()||value.getAsString().isBlank())continue;
            boolean found=false;
            for(Tag t:list("Assets")){
                CompoundTag a=(CompoundTag)t;
                if(a.getString("Id").equals(value.getAsString())){found=true;break;}
            }
            if(!found)return "immersiveastra.workflow.status.asset_unavailable";
        }
        for(Tag t:list("Locked")){CompoundTag l=(CompoundTag)t;if(l.getString("Node").equals(id)&&!l.getString("Reason").endsWith("asset_unavailable"))return l.getString("Reason");}
        return "";
    }
    private int x(JsonObject n){return canvas.getX()+(int)(panX+num(n,"x")*zoom);}
    private int y(JsonObject n){return canvas.getY()+(int)(panY+num(n,"y")*zoom);}
    private int z(double size){return (int)Math.round(size*zoom);}
    private int rows(JsonObject n){return Math.max(1,Math.max(pins(n,true).length,pins(n,false).length));}
    private void line(GuiGraphics g,int a,int b,int c,int d,int color){
        if(Math.max(a,c)<canvas.getX()||Math.min(a,c)>right(canvas)||Math.max(b,d)<canvas.getY()||Math.min(b,d)>bottom(canvas))return;
        int dx=c-a, dy=d-b;
        g.pose().pushPose();
        g.pose().translate(a,b,0);
        g.pose().mulPose(com.mojang.math.Axis.ZP.rotation((float)Math.atan2(dy,dx)));
        g.fill(0,-1,(int)Math.ceil(Math.hypot(dx,dy)),1,color);
        g.pose().popPose();
    }
    private void wire(GuiGraphics g,int x0,int y0,int x1,int y1,int color){
        if(Math.max(x0,x1)+54<canvas.getX()||Math.min(x0,x1)-54>right(canvas)
                ||Math.max(y0,y1)<canvas.getY()||Math.min(y0,y1)>bottom(canvas))return;
        double reach=Math.min(54,Math.max(18,Math.abs(x0-x1)*.42));
        int lastX=x0,lastY=y0;
        for(int segment=1;segment<=8;segment++){
            double t=segment/8.0, one=1-t;
            int x=(int)Math.round(one*one*one*x0+3*one*one*t*(x0+reach)+3*one*t*t*(x1-reach)+t*t*t*x1);
            int y=(int)Math.round((one*one*one+3*one*one*t)*y0+(3*one*t*t+t*t*t)*y1);
            line(g,lastX,lastY,x,y,color);
            lastX=x;lastY=y;
        }
    }
    void label(GuiGraphics g,String s,int x,int y,int w,int color){g.drawString(font,font.plainSubstrByWidth(s,Math.max(0,w)),x,y,color,false);}
    // Screen.render invokes renderBackground before its widgets. The graph is already painted.
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float tick) {}

    @Override public void render(GuiGraphics g,int mx,int my,float tick){
        g.fill(0, 0, width, height, 0x80101620);
        WorkflowSkin.panel(g, editor, WorkflowSkin.BACKGROUND);
        g.fill(library.getX(), library.getY(), right(library), bottom(library), 0xff182b38);
        g.fill(settings.getX(), settings.getY(), right(settings), bottom(settings), 0xff182b38);
        g.enableScissor(canvas.getX(), canvas.getY(), right(canvas), bottom(canvas));
        int grid = Math.max(8, z(24));
        for (int i = canvas.getX() + Math.floorMod((int) panX, grid); i < right(canvas); i += grid)
            for (int j = canvas.getY() + Math.floorMod((int) panY, grid); j < bottom(canvas); j += grid)
                g.fill(i, j, i+1, j+1, 0xff354553);
        for (JsonElement entry : links()) {
            JsonObject link = entry.getAsJsonObject(), origin = node(str(link, "from")), target = node(str(link, "to"));
            if (origin == null || target == null) continue;
            int outputIndex = Arrays.asList(pins(origin, true)).indexOf(str(link, "out"));
            int inputIndex = Arrays.asList(pins(target, false)).indexOf(str(link, "in"));
            if (outputIndex < 0 || inputIndex < 0) continue;
            wire(g, x(origin) + z(132), y(origin) + z(23 + 14 * outputIndex),
                    x(target), y(target) + z(23 + 14 * inputIndex), pinColor(type(origin, true, outputIndex)));
        }
        String hoverDestination = "";
        for(JsonElement e:nodes()){
            JsonObject n=e.getAsJsonObject();String id=str(n,"id");int x=x(n),y=y(n);
            if (mx >= x && mx < x+z(132) && my >= y && my < y+z(20+rows(n)*14))
                hoverDestination = destination(n);
            g.pose().pushPose();g.pose().translate(x,y,0);g.pose().scale((float)zoom,(float)zoom,1);
            boolean locked=!lock(id).isEmpty()||!specs.containsKey(str(n,"type"))||list("Unavailable").contains(spec(n));
            g.fill(0,0,132,20+rows(n)*14,locked?0xff383c42:0xff203545);
            boolean active=false;
            for(Tag marker:list("Active"))if(((CompoundTag)marker).getString("Node").equals(id)){active=true;break;}
            g.fill(0,0,132,16,id.equals(selected)?0xff347877:locked?0xff505156:active?0xff27635b:0xff315068);
            if(active)g.fill(0,0,3,16,0xff8de3c2);
            String caption = spec(n).isEmpty() ? str(n,"type") : title(spec(n));
            String target = destination(n);
            if (target.isEmpty()) label(g,caption,5,4,123,0xffedf4f5);
            else {
                label(g,caption,5,4,59,0xffedf4f5);
                label(g,target,67,4,61,0xff9df4e9);
            }
            for(boolean out:new boolean[]{false,true}){String[] names=pins(n,out);for(int i=0;i<names.length;i++){
                int yy=20+i*14;g.fill(out?128:0,yy,out?132:4,yy+6,locked?0xff939699:pinColor(type(n,out,i)));
                String name=font.plainSubstrByWidth(Component.translatableWithFallback("astra.workflow.pin."+names[i],names[i]).getString(),56);label(g,name,out?125-font.width(name):7,yy-1,57,0xffcad6de);
            }}
            g.pose().popPose();
        }
        JsonObject a=node(source);if(a!=null)wire(g,x(a)+z(132),y(a)+z(23+14*Arrays.asList(pins(a,true)).indexOf(output)),mx,my,0xffffc777);
        g.disableScissor();

        String name = graph.has("name") ? str(graph, "name") : tr("editor");
        label(g, name, editor.getX() + 8, editor.getY() + 8, editor.getWidth() - 16, WorkflowSkin.TEXT);
        label(g, tr("palette"), library.getX() + 7, library.getY() + 6, library.getWidth() - 12, 0xff8de3d6);
        List<CompoundTag> cards = paletteRows();
        int visible = paletteCount();
        scroll = Math.max(0, Math.min(scroll, cards.size() - visible));
        for (int i = 0; i < visible && scroll + i < cards.size(); i++) {
            int y = paletteTop() + i * 18;
            boolean hover = mx >= library.getX() && mx < right(library) && my >= y && my < y + 16 && picker == null;
            g.fill(library.getX() + 5, y, right(library) - 10, y + 16, hover ? 0xff315461 : 0xff243c4a);
            label(g, title(cards.get(scroll + i)), library.getX() + 9, y + 4, library.getWidth() - 21, WorkflowSkin.TEXT);
        }
        WorkflowSkin.scrollbar(g, right(library) - 6, paletteTop(), visible * 18, scroll, visible, cards.size());
        inspector.render(g, mx, my);
        String footer = !hint.isEmpty() ? tr(hint) : status.isBlank() ? tr("canvas_help") : status;
        if (picker == null && hint.isEmpty() && !hoverDestination.isEmpty()) footer = hoverDestination;
        label(g, footer, editor.getX() + 8, bottom(editor) - 13, editor.getWidth() - 88,
                hint.isEmpty() ? 0xffbcd0d5 : 0xffffab96);

        super.render(g, picker == null ? mx : -1, my, tick);
        if (picker != null) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 340);
            picker.render(g, mx, my);
            for (var widget : pickerWidgets) widget.render(g, mx, my, tick);
            g.pose().popPose();
        }
        if (!palette.isEmpty()) {
            String title = title(specs.get(palette));
            int w = Math.min(145, font.width(title) + 12);
            g.fill(mx + 6, my + 6, mx + 6 + w, my + 23, 0xff347877);
            label(g, title, mx + 11, my + 10, w - 8, WorkflowSkin.TEXT);
        }
    }

    private int paletteTop() { return library.getY() + 40; }
    private int paletteCount() { return Math.max(0, (bottom(library) - paletteTop() - 4) / 18); }

    @Override public boolean mouseScrolled(double mx, double my, double horizontal, double delta) {
        if (picker != null) {
            if (!picker.contains(mx, my)) return false;
            picker.scroll(delta);
            return true;
        }
        if (contains(settings, mx, my)) return inspector.scroll(delta);
        if (contains(library, mx, my)) {
            scroll = Math.max(0, Math.min(Math.max(0, paletteRows().size() - paletteCount()),
                    scroll - (int) Math.signum(delta) * 2));
            return true;
        }
        if (!contains(canvas, mx, my)) return false;
        double old = zoom;
        zoom = Math.max(.18, Math.min(2, zoom * Math.pow(1.12, delta)));
        panX = mx - canvas.getX() - (mx - canvas.getX() - panX) * zoom / old;
        panY = my - canvas.getY() - (my - canvas.getY() - panY) * zoom / old;
        return true;
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (picker != null) {
            if (picker.contains(mx, my)) {
                for (var widget : List.copyOf(pickerWidgets)) {
                    if (!widget.mouseClicked(mx, my, button)) continue;
                    if (pickerWidgets.contains(widget)) {
                        setFocused(widget);
                        if (button == 0) setDragging(true);
                    }
                    return true;
                }
                return button == 0 && picker.click(mx, my);
            }
            if (!contains(editor, mx, my)) return false;
            closePicker();
            return true;
        }
        if (super.mouseClicked(mx, my, button)) return true;
        if (contains(settings, mx, my)) return button == 0 && inspector.click(mx, my);
        if (contains(library, mx, my)) {
            int row = (int) ((my - paletteTop()) / 18);
            var cards = paletteRows();
            if (edit() && button == 0 && my >= paletteTop() && row < paletteCount() && scroll + row < cards.size())
                palette = cards.get(scroll + row).getString("Type");
            return true;
        }
        if (!contains(canvas, mx, my)) return false;
        if (button != 2 && pickNode(mx, my, button)) return true;
        source = "";
        if (button != 1) panning = true;
        return true;
    }

    private boolean pickNode(double mx, double my, int button) {
        for (int j = nodes().size() - 1; j >= 0; j--) {
            JsonObject n = nodes().get(j).getAsJsonObject();
            double dx = (mx - x(n)) / zoom, dy = (my - y(n)) / zoom;
            if (dx < -4 || dx > 136 || dy < 0 || dy > 20 + 14 * rows(n)) continue;
            select(str(n, "id"));
            String lock = lock(selected);
            if (!lock.isEmpty()) status = Component.translatable(lock).getString();
            if (!edit()) return true;
            int row = (int) ((dy - 16) / 14);
            boolean out = dx >= 121;
            String[] endpoints = pins(n, out);
            if (dy >= 16 && (dx <= 11 || out) && row < endpoints.length) {
                String pin = endpoints[row];
                if (button == 1 && !out) {
                    remember();
                    links().asList().removeIf(e -> str(e.getAsJsonObject(), "to").equals(selected)
                            && str(e.getAsJsonObject(), "in").equals(pin));
                } else if (button == 0) {
                    if (out) { source = selected; output = pin; }
                    else if (!source.isEmpty()) connect(n, pin, row);
                }
                return true;
            }
            if (button == 0) {
                moving = true;
                moveRecorded = false;
                grabX = dx;
                grabY = dy;
            }
            return true;
        }
        return false;
    }

    private static int pinColor(String type) {
        return switch (type) {
            case "exec" -> 0xffe8cb84;
            case "number" -> 0xff83b8f2;
            case "boolean" -> 0xffd895bd;
            case "item" -> 0xffad9de9;
            default -> 0xff70d9bc;
        };
    }

    private String type(JsonObject n,boolean out,int i){
        String[] types=spec(n).getString(out?"OutputTypes":"InputTypes").split(",");return i>=0&&i<types.length?types[i]:"";
    }
    private void connect(JsonObject n,String pin,int i){
        JsonObject a=node(source);if(a==null)return;
        String t=type(a,true,Arrays.asList(pins(a,true)).indexOf(output)),u=type(n,false,i);
        if(!t.equals(u)&&!t.equals("any")&&!u.equals("any")){status=tr("incompatible_pins");return;}
        JsonObject l=new JsonObject();
        l.addProperty("from",source);l.addProperty("out",output);l.addProperty("to",selected);l.addProperty("in",pin);
        if(!links().contains(l)){
            remember();
            if(!u.equals("exec"))links().asList().removeIf(e->str(e.getAsJsonObject(),"to").equals(selected)&&str(e.getAsJsonObject(),"in").equals(pin));
            links().add(l);
        }
        source="";
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (moving && selectedNode() != null) {
            if (!moveRecorded) { remember(); moveRecorded = true; }
            selectedNode().addProperty("x", (x - canvas.getX() - panX) / zoom - grabX);
            selectedNode().addProperty("y", (y - canvas.getY() - panY) / zoom - grabY);
            return true;
        }
        if (panning) {
            panX += dx;
            panY += dy;
            return true;
        }
        return super.mouseDragged(x,y,button,dx,dy);
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (!source.isEmpty() && button == 0 && contains(canvas, x, y)) {
            for (int j = nodes().size() - 1; j >= 0; j--) {
                JsonObject n = nodes().get(j).getAsJsonObject();
                double dx = (x - x(n)) / zoom, dy = (y - y(n)) / zoom;
                int i = (int) ((dy - 16) / 14);
                String[] inputs = pins(n, false);
                if (dx >= -5 && dx <= 11 && dy >= 16 && i < inputs.length) {
                    select(str(n, "id"));
                    connect(n, inputs[i], i);
                    break;
                }
            }
        }
        if (!palette.isEmpty() && button == 0 && contains(canvas, x, y)) {
            remember();
            JsonObject n = new JsonObject();
            String id = UUID.randomUUID().toString();
            n.addProperty("id", id);
            n.addProperty("type", palette);
            n.addProperty("x", (x - canvas.getX() - panX) / zoom);
            n.addProperty("y", (y - canvas.getY() - panY) / zoom);
            String defaults = specs.get(palette).getString("Defaults");
            n.add("params", defaults.isBlank() ? new JsonObject() : JsonParser.parseString(defaults));
            nodes().add(n);
            select(id);
        }
        palette = "";
        moving = panning = false;
        return super.mouseReleased(x, y, button);
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == 256 && picker != null) { closePicker(); return true; }
        if (key == 70 && hasControlDown() && picker == null) {
            setFocused(paletteSearch);
            paletteSearch.setFocused(true);
            return true;
        }
        if (picker != null) {
            if (key == 70 && hasControlDown()) {
                picker.focusSearch();
                return true;
            }
            if (key == 258) { picker.focusSearch(); return true; }
            return pickerWidgets.contains(getFocused()) && super.keyPressed(key, scan, mods);
        }
        if (getFocused() instanceof EditBox box && box.isFocused()) return super.keyPressed(key, scan, mods);
        if (key == 90 && hasControlDown()) { if (hasShiftDown()) redo(); else undo(); return true; }
        if (key == 89 && hasControlDown()) { redo(); return true; }
        if (key == 261 && edit() && selectedNode() != null) {
            remember();
            nodes().remove(selectedNode());
            links().asList().removeIf(e -> str(e.getAsJsonObject(), "from").equals(selected) || str(e.getAsJsonObject(), "to").equals(selected));
            select("");
            source = "";
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    private void dialog(String mode) { Minecraft.getInstance().setScreen(new Details(mode)); }


    private final class Details extends Screen {
        final String mode;EditBox field;int page;String message="";List<String> entries=new ArrayList<>();

        @Override public boolean isPauseScreen() { return false; }

        @Override public void tick() {
            if (mode.equals("log")) WorkflowScreen.this.pollProgress();
        }

        void updateProgress(CompoundTag data) {
            if (mode.equals("log") && !data.getList("Log",Tag.TAG_STRING).equals(list("Log"))
                    && WorkflowScreen.this.updateProgress(data)) rebuildWidgets();
        }
        final Path folder=Minecraft.getInstance().gameDirectory.toPath().resolve("astra-workflows");
        Details(String mode){super(Component.literal(tr(mode)));this.mode=mode;}
        void back(){Minecraft.getInstance().setScreen(WorkflowScreen.this);}
        @Override public void onClose(){back();}
        void button(int x,int y,int w,String name,Runnable action){addRenderableWidget(WorkflowSkin.button(Component.literal(name),b->action.run()).bounds(x,y,w,18).build());}
        String value(){return field.getValue().trim();}
        Path path(){if(!value().matches("[\\p{L}\\p{N}_ -]{1,64}"))throw new IllegalArgumentException(tr("invalid_filename"));return folder.resolve(value()+".json");}
        @Override protected void init(){
            entries.clear();int w=Math.min(340,width-20),x=(width-w)/2;
            field=addRenderableWidget(new WorkflowSkin.Field(font,x,30,w,18,title));field.setMaxLength(32767);
            try{
                if(mode.equals("files")){
                    Files.createDirectories(folder);try(var files=Files.list(folder)){files.map(p->p.getFileName().toString()).filter(s->s.endsWith(".json")).map(s->s.substring(0,s.length()-5)).sorted().forEach(entries::add);}
                    field.setValue(graph.has("name")?str(graph,"name"):"Workflow");
                    button(x,52,w/2,tr("import"),()->{try{if(!edit())return;Path p=path();if(Files.size(p)>1048576)throw new IllegalArgumentException(tr("file_too_large"));String raw=Files.readString(p);WorkflowGraph.read(raw);JsonObject imported=parse(raw);remember();graph=imported;selected=source="";back();frameGraph();}catch(Exception e){message=e.getMessage();}});
                    button(x+w/2,52,w-w/2,tr("export"),()->{try{Files.writeString(path(),new GsonBuilder().setPrettyPrinting().create().toJson(graph),StandardOpenOption.CREATE_NEW);back();}catch(Exception e){message=e.toString();}});
                }else if(mode.equals("log")){
                    for(Tag line:view.getList("Log",Tag.TAG_STRING))entries.add(line.getAsString());
                    Collections.reverse(entries);
                    field.visible=false;
                }else{
                    for(Tag t:list("Workflows"))entries.add(WorkflowScreen.message(((CompoundTag)t).getString("Title")));
                    field.setValue(graph.has("name")?str(graph,"name"):"Workflow");
                    if (edit() || view.getBoolean("CanOperate")) {
                        int quarter = w / 4;
                        if (edit()) {
                            button(x,52,quarter,tr("new"),()->{back();send("new",null);});
                            button(x+quarter,52,quarter,tr("rename"),()->{if(!value().isEmpty()){remember();graph.addProperty("name",value());back();}});
                        }
                        if (view.getBoolean("CanOperate"))
                            button(x+2*quarter,52,quarter,tr("cancel_runs"),()->{back();send("cancel",null);});
                        if (view.getBoolean("CanDelete"))
                            button(x+3*quarter,52,w-3*quarter,tr("delete"),()->{back();send("delete",null);});
                    }
                }
            }catch(Exception e){message=e.toString();}
            int count=Math.max(1,(height-115)/19);page=Math.max(0,Math.min(page,(entries.size()+count-1)/count-1));
            for(int j=page*count;j<Math.min(entries.size(),(page+1)*count);j++){
                int i=j;button(x,76+19*(i%count),w,font.plainSubstrByWidth(entries.get(i),w-8),()->{
                    if(mode.equals("slots")){CompoundTag slot=list("Workflows").getCompound(i);UUID id=slot.hasUUID("Id")?slot.getUUID("Id"):UUID.fromString(slot.getString("Id"));back();send("select",id);}
                    else if(mode.equals("files"))field.setValue(entries.get(i));
                                    });
            }
            button(x,height-22,32,"<",()->turn(-1));button(x+34,height-22,32,">",()->turn(1));button(x+w-70,height-22,70,tr("back"),this::back);
        }
        void turn(int delta){String saved=field.getValue();page+=delta;rebuildWidgets();field.setValue(saved);}
        @Override public void renderBackground(GuiGraphics g, int mx, int my, float tick) {}

        @Override public void render(GuiGraphics g,int x,int y,float t){WorkflowSkin.dialog(g,width,height,Math.min(340,width-20));g.drawCenteredString(font,title,width/2,12,-1);super.render(g,x,y,t);if(message!=null)label(g,message,8,height-34,width-16,0xffffb997);}
    }
    @Override public void onClose() {
        if (!graph.toString().equals(savedGraph) && !pendingConfirmation.equals("close:" + graph)) {
            pendingConfirmation = "close:" + graph;
            status = tr("confirm_discard");
            return;
        }
        super.onClose();
    }
    @Override public boolean isPauseScreen(){return false;}
}
