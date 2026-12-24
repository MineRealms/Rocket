package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.station.interior.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import java.util.UUID;

/** Every command re-resolves the physical terminal and its current station. */
public final class TerminalService {
    record HabitatStatus(String name, boolean online, int energy, int capacity, int oxygen, int docked) {}

    /** Read only; the desktop terminal cannot invoke the wall terminal's station commands. */
    public static void reportHabitat(ServerPlayer player, BlockPos pos) {
        if (!player.isAlive() || player.isSpectator() || player.distanceToSqr(Vec3.atCenterOf(pos)) > 36) return;
        var status = TerminalPlatform.habitatStatus(player, pos);
        String key = "message.immersiveastra.hab_terminal.";
        var message = status == null ? Component.translatable(key + "unavailable")
                : Component.translatable(key + "status", status.name(),
                        Component.translatable(key + (status.online() ? "online" : "offline")),
                        status.energy(), status.capacity(), status.oxygen(), status.docked());
        player.displayClientMessage(message, false);
    }

    record Power(int load, int eu20, int budget) {}
    record Link(UUID id,String name,int energy,int capacity,int oxygen,int heat,int wings,int docks,
                String body,int sun,int solar,boolean online,Power power) {
        String[] lines(int k) {
            if(!online)return new String[0];
            return switch(k) {
                case 0 -> power.budget()>0 ? new String[]{"WALL BUS",power.load()+" EU/t",
                        String.format(java.util.Locale.ROOT,"AVG %.1f",power.eu20()/20.0)}
                        : new String[]{"POWER",energy/1000+" kEU",solar+" PV"};
                case 1 -> new String[]{"LIFE SUPPORT","O2 "+oxygen,"HEAT "+heat};
                case 2 -> new String[]{"OBSERVATION",body.toUpperCase(java.util.Locale.ROOT),"SUN "+sun+"%"};
                case 3 -> new String[]{"BERTH",docks+" DOCKED",docks>0?"LOCKED":"STANDBY"};
                case 4 -> new String[]{"LOGISTICS","BAYS "+wings,"PORT "+docks};
                default -> new String[]{"PROCESS","HEAT "+heat,energy/1000+" kEU"};
            };
        }
    }
    public static String[] read(ServerLevel level,BlockPos pos,BlockState state) {
        Link link=TerminalPlatform.link(level,pos.relative(state.getValue(InteriorTerminal.FACING).getOpposite()));
        return link==null ? new String[0] : link.lines(state.getValue(InteriorTerminal.KIND));
    }
    public static void open(ServerPlayer player,BlockPos p) {
        interact(player,p,null);
    }
    static void handle(ServerPlayer player,CompoundTag t) {
        if(t.hasUUID("Site"))interact(player,BlockPos.of(t.getLong("Terminal")),t);
    }
    private static void interact(ServerPlayer player,BlockPos p,CompoundTag request) {
        var level=player.serverLevel();
        if(!player.isAlive() || player.isSpectator() || player.distanceToSqr(Vec3.atCenterOf(p))>36 ||
                !level.hasChunkAt(p) || !(level.getBlockEntity(p) instanceof TerminalEntity te))return;
        var state=te.getBlockState();
        var face=state.getValue(InteriorTerminal.FACING);
        var point=Vec3.atCenterOf(p).relative(face,-.32);
        var hit=level.clip(new ClipContext(player.getEyePosition(),point,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,player));
        if(hit.getType()!=HitResult.Type.BLOCK || !hit.getBlockPos().equals(p))return;
        var link=TerminalPlatform.link(level,p.relative(face.getOpposite()));
        if(link==null || !TerminalPlatform.access(player,link.id())) {
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("请检查舱壁连接和访问权限"),true);
            return;
        }
        int kind=state.getValue(InteriorTerminal.KIND);
        if(request!=null && (!link.id.equals(request.getUUID("Site")) || request.getInt("Kind")!=kind))return;
        int action=request==null ? 0 : request.getInt("Command");
        if(action!=0 && !link.online)return;
        if(action==2){CabinPlatform.open(player);return;}
        String message=action==1 ? TerminalPlatform.perform(player,kind) : "";
        var out=new CompoundTag();
        out.putLong("Terminal",p.asLong());
        out.putUUID("Site",link.id);
        out.putString("Name",link.name);
        out.putInt("Kind",kind);
        out.putBoolean("Poll",request!=null);
        out.putBoolean("Active",link.online);
        out.putInt("EU",link.energy);
        out.putInt("Cap",link.capacity);
        out.putInt("O2",link.oxygen);
        out.putInt("Heat",link.heat);
        out.putInt("Wings",link.wings);
        out.putInt("Ships",link.docks);
        out.putString("Body",link.body);
        out.putInt("Sun",link.sun);
        out.putInt("PV",link.solar);
        out.putInt("Load",link.power.load());
        out.putInt("Sum20",link.power.eu20());
        out.putInt("Budget",link.power.budget());
        out.putString("Action",TerminalPlatform.action(kind));
        out.putString("Result",message);
        CabinPlatform.send(player,out);
    }
}
