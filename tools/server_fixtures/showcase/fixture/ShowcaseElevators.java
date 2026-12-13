package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import com.google.gson.JsonObject;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameType;
import net.minecraftforge.common.util.FakePlayerFactory;
import com.mojang.authlib.GameProfile;
import java.util.UUID;

/** Uses the real construction queues, not a replacement elevator implementation. */
public final class ShowcaseElevators {
    private static StationData.Station normal, heavy;
    private static HeavyElevatorGroundStructure groundStructure;
    private static java.lang.reflect.Method groundBuild;
    private static java.lang.reflect.Field cursors;
    private static int groundCells;

    public static void begin(MinecraftServer server, UUID owner, BlockPos standard, BlockPos large) throws Exception {
        var level = server.overworld();
        var orbit = server.getLevel(StationService.host(server));
        if (orbit == null) throw new IllegalStateException("Missing orbital level");
        var actor = FakePlayerFactory.get(level, new GameProfile(owner, "RocketTest"));
        actor.setGameMode(GameType.CREATIVE);
        normal = StationData.get(server).reserveElevator(owner, standard, false);
        heavy = StationData.get(server).reserveElevator(owner, large, true);
        actor.setPos(standard.getX(), standard.getY(), standard.getZ()-2);
        ((ElevatorTerminalMachine)MetaMachine.getMachine(level, standard)).activate(actor);
        if (!HeavyElevatorConstruction.commissionStandard(level, normal, actor)) throw new IllegalStateException("Standard commissioning rejected");
        actor.setPos(large.getX(), large.getY(), large.getZ()-2);
        ((ElevatorTerminalMachine)MetaMachine.getMachine(level, large)).activate(actor);
        var orbitalActor = FakePlayerFactory.get(orbit, new GameProfile(owner, "RocketTest"));
        orbitalActor.setGameMode(GameType.CREATIVE);
        if (!HeavyElevatorConstruction.request(orbit, heavy, orbitalActor)) throw new IllegalStateException("Heavy commissioning rejected");
        groundStructure = level.getDataStorage().computeIfAbsent(tag -> {
            try { var method=HeavyElevatorGroundStructure.class.getDeclaredMethod("load", net.minecraft.nbt.CompoundTag.class); method.setAccessible(true); return (HeavyElevatorGroundStructure)method.invoke(null, tag); }
            catch (Exception e) { throw new IllegalStateException(e); }
        }, HeavyElevatorGroundStructure::new, "immersiveastra_heavy_ground_structure");
        groundBuild = HeavyElevatorGroundStructure.class.getDeclaredMethod("build", net.minecraft.server.level.ServerLevel.class, UUID.class, BlockPos.class);
        groundBuild.setAccessible(true);
        cursors = HeavyElevatorGroundStructure.class.getDeclaredField("progress"); cursors.setAccessible(true);
        var plan=Class.forName(HeavyElevatorGroundStructure.class.getName()+"$Plan").getDeclaredField("CELLS"); plan.setAccessible(true);
        groundCells=((int[])plan.get(null)).length;
        var datum=ElevatorTerminalLayout.heavyGroundDatum(large);
        for(int x=(datum.getX()-112)>>4;x<=(datum.getX()+112)>>4;x++) for(int z=(datum.getZ()-112)>>4;z<=(datum.getZ()+112)>>4;z++) {
            level.getChunk(x,z); level.setChunkForced(x,z,true);
        }
    }

    public static void tick(MinecraftServer server) throws Exception {
        if(heavy!=null && groundCursor()<groundCells) groundBuild.invoke(groundStructure,server.overworld(),heavy.id,ElevatorTerminalLayout.heavyGroundDatum(heavy.elevatorGround()));
    }

    @SuppressWarnings("unchecked") private static int groundCursor() throws Exception {
        return heavy==null?0:((java.util.Map<UUID,Integer>)cursors.get(groundStructure)).getOrDefault(heavy.id,0);
    }

    public static JsonObject status(MinecraftServer server) throws Exception {
        var out=new JsonObject();
        if(heavy==null){out.addProperty("ready",false);return out;}
        var orbit=server.getLevel(StationService.host(server));
        out.addProperty("standard",HeavyElevatorConstruction.progress(orbit,normal));
        out.addProperty("heavy",HeavyElevatorConstruction.progress(orbit,heavy));
        out.addProperty("groundCells",groundCells); out.addProperty("groundBuilt",groundCursor());
        out.addProperty("standardStatus",normal.status.name()); out.addProperty("heavyStatus",heavy.status.name());
        out.addProperty("standardAnchor",normal.anchor().toShortString()); out.addProperty("heavyAnchor",heavy.anchor().toShortString());
        var blocked=HeavyElevatorConstruction.obstruction(orbit,heavy);
        out.addProperty("obstruction",blocked==null?"":blocked.toShortString());
        out.addProperty("ready",HeavyElevatorConstruction.complete(orbit,normal)&&HeavyElevatorConstruction.complete(orbit,heavy)&&groundCursor()>=groundCells);
        return out;
    }
}
