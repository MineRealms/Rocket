package cn.minerealms.ImmersiveAstra.telemetry;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.network.*;
import java.util.function.Consumer;

public final class WallFeed {
    private static final net.minecraftforge.network.simple.SimpleChannel NET = NetworkRegistry.newSimpleChannel(
        TelemetryCenter.id("telemetry_wall_feed"),()->"1","1"::equals,"1"::equals);
    public static Consumer<CompoundTag> receiver=t->{};
    private record Packet(CompoundTag data){}
    static void register(){
        NET.messageBuilder(Packet.class,0,NetworkDirection.PLAY_TO_CLIENT).encoder((p,b)->b.writeNbt(p.data))
            .decoder(b->new Packet(b.readNbt())).consumerMainThread((p,c)->{if(p.data!=null) receiver.accept(p.data);}).add();
        MinecraftForge.EVENT_BUS.addListener(WallFeed::tick);
    }
    private static void tick(TickEvent.LevelTickEvent e){
        if(e.phase!=TickEvent.Phase.END || !(e.level instanceof ServerLevel l) || l.getGameTime()%20!=0 || l.players().isEmpty()) return;
        var assets=TelemetryAssets.get(l.getServer());
        for(var wall:TelemetryWall.get(l).walls.values()){
            var a=BlockPos.of(wall.getLong("anchor"));
            if(!l.hasChunkAt(a)) continue;
            var viewers=l.players().stream().filter(p->p.blockPosition().closerThan(a,56)).toList();
            if(viewers.isEmpty()) continue;
            var data=wall.copy(); var lines=new ListTag();
            String category=TelemetryWall.PAGES.get(wall.getInt("page"));
            add(lines,Component.translatable("ia.outreach.wall.title",TelemetryAssets.status(category)));
            var ref=wall.hasUUID("center")?assets.registered(wall.getUUID("center")):null;
            var source=ref==null?null:l.getServer().getLevel(ref.dimension());
            if(ref==null) add(lines,Component.translatable("ia.outreach.wall.awaiting"));
            else if(source==null || !source.hasChunkAt(ref.pos()) || !(MetaMachine.getMachine(source,ref.pos()) instanceof TelemetryCenterMachine m) || !m.powered()) add(lines,TelemetryAssets.status("offline"));
            else {
                var asset=assets.at(m.address()); int focus=wall.getInt("focus");
                if(category.equals("flight")){
                    var tasks=assets.tasks(l.getServer(),asset,asset.owner);
                    if(!tasks.isEmpty()){
                        var task=tasks.get(Math.floorMod(focus,tasks.size())); add(lines,Component.translatable("ia.outreach.wall.time",task.name(),(long)task.elapsed())); add(lines,task.height());
                        var flow=task.procedure(); for(int i=0;i<flow.steps().size();i++) add(lines,Component.empty().append(flow.steps().get(i).label()).append("  ").append(flow.at(i).label()));
                    }else add(lines,TelemetryAssets.status("no_task"));
                }else{
                    var rows=assets.rows(l.getServer(),asset,asset.owner).stream().filter(r->r.category().equals(category)).toList();
                    if(rows.isEmpty()) add(lines,Component.translatable("ia.outreach.wall.empty"));
                    for(int i=0;i<Math.min(3,rows.size());i++){
                        var row=rows.get(Math.floorMod((long)focus+i,rows.size())); add(lines,row.label());add(lines,row.status());
                    }
                }
            }
            data.put("lines",lines); data.putString("dimension",l.dimension().location().toString());
            for(var p:viewers) if(ref==null || assets.canView(ref.id(),p.getUUID())) NET.send(PacketDistributor.PLAYER.with(()->p),new Packet(data));
        }
    }
    private static void add(ListTag l,Component c){l.add(StringTag.valueOf(Component.Serializer.toJson(c)));}
}
