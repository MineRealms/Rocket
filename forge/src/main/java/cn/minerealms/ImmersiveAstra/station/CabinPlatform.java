package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.core.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.network.chat.Component;
import cn.minerealms.ImmersiveAstra.station.StationTopology.Port;
import java.util.*;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTItems;


public final class CabinPlatform {
    final StationData.Station s;
    final ServerLevel level;
    final BlockPos root;
    final CabinYard yard;
    final List<StationAnnex> wings;
    final UUID id;
    final String name;
    CabinPlatform(ServerLevel level, StationData.Station station){
        this.level=level;
        s=station;
        root=s.anchor();
        id=s.id;
        name=s.name;
        wings=s.annexes;
        yard=s.cabins;
    }
    int energy(){return (int)s.energy;}
    int capacity(){return s.capacity();}
    void pay(int eu){s.energy-=eu;}
    void dirty(){StationData.get(level.getServer()).setDirty();}
    boolean ready(){return s.phased() && s.status==StationData.Status.READY && s.travel==StationData.Travel.IDLE && s.expansionJob==0 && !s.archived;}
    static CabinPlatform current(ServerPlayer player){
        var s=StationService.current(player);
        if(s==null || !s.canBuild(player.getUUID()) || !player.mayBuild() || player.isSpectator()) return null;
        return new CabinPlatform(player.serverLevel(),s);
    }
    static void open(ServerPlayer player){
        var site=current(player);
        if(site==null) player.displayClientMessage(Component.translatable("ia.ui.yard.station_access"),true);
        else CabinYard.show(player,site,null,false);
    }
    List<Port> ports(){
        var list=new ArrayList<Port>(StationTopology.sockets(s));
        for(var a:wings)list.addAll(a.exits());
        list.removeIf(p->!p.equals(StationTopology.freePort(level,s,root.offset(p.lower()))));
        if(s.phased()) for(var socket:CabinYard.STARTER)
            if(wings.stream().noneMatch(a->a.parent().equals(socket)))list.add(socket);
        return list;
    }
    private Set<BlockPos> reserved;
    boolean protectedCell(BlockPos at) {
        if(reserved==null){
            reserved=new HashSet<>();
            for(int deck=1;deck<=2;deck++)for(var cell:StationTemplate.expansionCells(deck))reserved.add(cell.local());
        }
        return reserved.contains(at);
    }
    boolean mayMoveArm(ServerPlayer builder,BlockPos p){
        return level.mayInteract(builder,p) && !net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new net.minecraftforge.event.level.BlockEvent.BreakEvent(level,p,level.getBlockState(p),builder));
    }
    boolean place(ServerPlayer builder,BlockPos p,BlockState state){
        if(!level.mayInteract(builder,p) || !builder.mayUseItemAt(p,Direction.UP,new ItemStack(state.getBlock())))return false;
        var old=net.minecraftforge.common.util.BlockSnapshot.create(level.dimension(),level,p);
        if(!level.setBlock(p,state,Block.UPDATE_CLIENTS))return false;
        if(net.minecraftforge.event.ForgeEventFactory.onBlockPlace(builder,old,Direction.UP)){
            old.restore(true,false);
            return false;
        }
        return true;
    }
    long[] hull(){
        var out=java.util.stream.LongStream.builder();
        for(var c:StationTemplate.cells(s))out.add(c.local().asLong());
        var layout=s.layout();
        for(var m:StationModule.values())if(StationModules.formedAtPort(level,s,m)){
            for(int z=m.startDepth(layout);z<m.length(layout);z++)
                for(int x=m.min(layout);x<=m.max(layout);x++)for(int y=m.min(layout);y<=m.max(layout);y++){
                    char role=m.symbol(x,y,z,layout);
                    if(role!='A' && role!=' ')out.add(m.cell(BlockPos.ZERO,x,y,z,layout).asLong());
                }
        }
        return out.build().toArray();
    }
    static boolean wideStarter(StationAnnex annex) {
        return annex.design.wide() && CabinYard.STARTER.contains(annex.parent());
    }

    boolean installStarter(ServerPlayer builder, Port port) {
        var replacements = CabinDesign.starterAdapter(port);
        var original = new LinkedHashMap<BlockPos,BlockState>();
        for (var local : replacements.keySet()) {
            var pos = root.offset(local);
            if (!level.hasChunkAt(pos) || !level.getEntities((net.minecraft.world.entity.Entity)null,
                    new net.minecraft.world.phys.AABB(pos), e -> !e.isSpectator()).isEmpty()) return false;
            var actual = level.getBlockState(pos);
            if (local.equals(port.lower()) ? !actual.is(StationBlocks.WINDOW.get()) : !(StationSkin.panel(actual)
                    || StationSkin.rib(actual) || actual.is(StationBlocks.WINDOW.get()))) return false;
            original.put(pos, actual);
        }
        var placed = new ArrayList<BlockPos>();
        for (var part : replacements.entrySet()) {
            var pos = root.offset(part.getKey());
            if (!place(builder, pos, state(part.getValue(), port.outward()))) {
                for (var previous : placed) level.setBlock(previous, original.get(previous), Block.UPDATE_CLIENTS);
                return false;
            }
            placed.add(pos);
        }
        return true;
    }

    void finish(StationAnnex annex){
        StationService.keep(level.getServer(),s,false);
        wings.add(annex);
        s.revision++; StationService.keep(level.getServer(),s,true);
        var gate=StationTopology.gate(s,root.offset(annex.parent().lower()));
        if(gate!=null && s.openPassages && s.oxygen>0)StationTopology.cycle(level,s,gate,true);
        cn.minerealms.ImmersiveAstra.station.airlock.StationPressure.invalidate(level,s);
        dirty();
    }
    static boolean matchesFrame(BlockState state, char role) {
        return state.is(StationBlocks.BULKHEAD.get()) && state.getValue(StationBulkhead.FRAME) == CabinDesign.frameIndex(role);
    }

    static Block block(char role){
        if (CabinDesign.frameIndex(role) != 0) return StationBlocks.BULKHEAD.get();
        return switch(role){
            case 'M' -> StationEquipment.MANIPULATOR.get();
            case 'V' -> net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.ResourceLocation.parse("immersiveastra:hv_photovoltaic_panel")).orElseThrow();
            case '0','1','2','3','4','5' -> cn.minerealms.ImmersiveAstra.station.lighting.StationLighting.PANEL.get();
            case 'C' -> StationBlocks.CASING.get();
            case 'P' -> StationBlocks.BULKHEAD.get();
            case 'W' -> StationBlocks.WINDOW.get();
            case 'D' -> StationBlocks.FLOOR.get();
            case 'B' -> StationBlocks.RIB.get();
            case 'T' -> StationBlocks.THERMAL.get();
            case 'Z' -> StationBlocks.SHIELD.get();
            case 'R' -> GTBlocks.CASING_STEEL_SOLID.get();
            case 't' -> GTBlocks.CASING_TITANIUM_STABLE.get();
            case 'u' -> GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get();
            case 'v' -> GTBlocks.CASING_HSSE_STURDY.get();
            case 'a','b','c' -> GTMachines.ASSEMBLER[4+role-'a'].getBlock();
            default -> throw new IllegalArgumentException("Unknown hull part "+role);
        };
    }
    static BlockState state(char role,Direction axis){
        if(role=='t')return StationEquipment.RIB_T.get().defaultBlockState();
        if(role=='u')return StationEquipment.RIB_U.get().defaultBlockState();
        if(role=='v')return StationEquipment.RIB_V.get().defaultBlockState();
        if(role=='P' || CabinDesign.frameIndex(role) != 0)
            return StationBulkhead.panel(axis.getAxis()).setValue(StationBulkhead.FRAME, CabinDesign.frameIndex(role));
        if(role=='M')return block(role).defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.EXTENDED,true);
        if(role>='0' && role<='5')return cn.minerealms.ImmersiveAstra.station.lighting.StationLighting.PANEL.get().facing(Direction.values()[role-'0']);
        return block(role).defaultBlockState();
    }
    static Item arm(int tier){return switch(tier){
        case 0->GTItems.ROBOT_ARM_EV.get(); case 1->GTItems.ROBOT_ARM_IV.get(); default->GTItems.ROBOT_ARM_LuV.get();
    };}
    static Item sensor(int tier){return switch(tier){
        case 0->GTItems.SENSOR_EV.get(); case 1->GTItems.SENSOR_IV.get(); default->GTItems.SENSOR_LuV.get();
    };}
    static Item battery(){return GTItems.BATTERY_HV_LITHIUM.get();}
    static Item blank(){return StationEquipment.NODE_KIT.get();}
    static Item core(){return StationEquipment.CABIN_CORE.get();}
    public static CompoundTag data(ItemStack stack){
        return stack.hasTag()?stack.getTag().getCompound(CabinDesign.KEY):new CompoundTag();
    }
    static ItemStack write(CompoundTag tag){
        ItemStack stack=new ItemStack(core());
        stack.getOrCreateTag().put(CabinDesign.KEY,tag);
        return stack;
    }

    static final class Ledger extends SavedData {
        final Map<UUID,CabinDesign> outstanding=new HashMap<>();
        static Ledger get(ServerLevel level){
            return level.getServer().overworld().getDataStorage().computeIfAbsent(Ledger::load,Ledger::new,"ia_cabin_cores");
        }
        static Ledger load(CompoundTag tag){
            var data=new Ledger();
            for(String key:tag.getAllKeys())data.outstanding.put(UUID.fromString(key),CabinDesign.read(tag.getCompound(key)));
            return data;
        }
        @Override public CompoundTag save(CompoundTag tag){
            outstanding.forEach((id,d)->tag.put(id.toString(),d.save()));
            return tag;
        }
    }
    static void send(ServerPlayer player,CompoundTag tag){ StationNetwork.planner(player,tag); }
    static void request(CompoundTag tag){StationNetwork.edit(tag);}
}
