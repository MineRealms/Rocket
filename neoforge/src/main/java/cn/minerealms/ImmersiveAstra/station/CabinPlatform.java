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
import com.gregtechceu.gtceu.data.block.GTBlocks;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.gregtechceu.gtceu.data.item.GTItems;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;


public final class CabinPlatform {
    final StationService s;
    final ServerLevel level;
    final BlockPos root;
    final CabinYard yard;
    final List<StationAnnex> wings;
    final UUID id;
    final String name;
    CabinPlatform(ServerLevel level, StationService station){
        this.level=level;
        s=station;
        root=StationWing.anchor(s);
        id=s.id;
        name=s.name;
        wings=s.annexes;
        yard=s.cabins;
    }
    int energy(){return (int)s.energy;}
    int capacity(){return s.capacity();}
    void pay(int eu){s.energy-=eu;}
    void dirty(){s.index.setDirty();}
    boolean ready(){return s.deck>=0 && s.backbone && s.online && !s.sealed && !s.orbit.moving();}
    static CabinPlatform current(ServerPlayer player){
        var s=StationSystems.stationAt(player.serverLevel(),player.blockPosition());
        if(s==null || !s.canBuild(player.getUUID()) || !player.mayBuild() || player.isSpectator()) return null;
        return new CabinPlatform(player.serverLevel(),s);
    }
    static void open(ServerPlayer player){
        var site=current(player);
        if(site==null) player.displayClientMessage(Component.translatable("ia.ui.yard.station_access"),true);
        else CabinYard.show(player,site,null,false);
    }
    List<Port> ports(){
        var list=new ArrayList<Port>(StationTopology.phased().freePorts());
        for(var a:wings)list.addAll(a.exits());
        list.removeIf(p->!p.equals(StationWing.freePort(s,p.lower())));
        if(s.deck>=0) for(var socket:CabinYard.STARTER)
            if(wings.stream().noneMatch(a->a.parent().equals(socket)))list.add(socket);
        return list;
    }
    boolean protectedCell(BlockPos at) {
        return StationWing.reserved(at);
    }
    boolean mayMoveArm(ServerPlayer builder,BlockPos p){
        return level.mayInteract(builder,p) && !net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.BreakEvent(level,p,level.getBlockState(p),builder)).isCanceled();
    }
    boolean place(ServerPlayer builder,BlockPos p,BlockState state){
        if(!level.mayInteract(builder,p) || !builder.mayUseItemAt(p,Direction.UP,new ItemStack(state.getBlock())))return false;
        var old=net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(),level,p);
        if(!level.setBlock(p,state,Block.UPDATE_CLIENTS))return false;
        if(net.neoforged.neoforge.event.EventHooks.onBlockPlace(builder,old,Direction.UP)){
            old.restore(Block.UPDATE_CLIENTS);
            return false;
        }
        return true;
    }
    long[] hull(){
        var out=java.util.stream.LongStream.builder();
        for(int i=0;i<=s.deck;i++)for(var p:StationPlan.deck(s,i).walls().keySet())out.add(p.asLong());
        for(var m:StationModule.values())if(StationWing.has(s,m))
            for(var p:StationPlan.MODULES.get(m).walls().keySet())out.add(p.asLong());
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
            if (local.equals(port.lower()) ? !actual.is(StationSystems.WINDOW.get()) : !(StationSkin.panel(actual)
                    || StationSkin.rib(actual) || actual.is(StationSystems.WINDOW.get()))) return false;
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

        wings.add(annex);
        if (s.openPassages) StationWing.cyclePhysical(level, s, annex, StationWing.physicalGate(s, annex), true);
        s.inspectedAt=Long.MIN_VALUE;
        dirty();
    }
    static boolean matchesFrame(BlockState state, char role) {
        return state.is(StationSystems.LOCK.get()) && state.getValue(StationBulkhead.FRAME) == CabinDesign.frameIndex(role);
    }

    static Block block(char role){
        if (CabinDesign.frameIndex(role) != 0) return StationSystems.LOCK.get();
        return switch(role){
            case 'M' -> StationEngineering.MANIPULATOR.get();
            case 'V' -> net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.ResourceLocation.parse("immersiveastra:hv_photovoltaic_panel")).orElseThrow();
            case '0','1','2','3','4','5' -> cn.minerealms.ImmersiveAstra.station.lighting.StationLighting.PANEL.get();
            case 'C' -> StationSystems.HULL.get();
            case 'P' -> StationSystems.LOCK.get();
            case 'W' -> StationSystems.WINDOW.get();
            case 'D' -> StationSystems.DECK.get();
            case 'B' -> StationSystems.RIB.get();
            case 'T' -> StationSystems.THERMAL.get();
            case 'Z' -> StationSystems.SHIELD.get();
            case 'R' -> GTBlocks.CASING_STEEL_SOLID.get();
            case 't' -> GTBlocks.CASING_TITANIUM_STABLE.get();
            case 'u' -> GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get();
            case 'v' -> GTBlocks.CASING_HSSE_STURDY.get();
            case 'a','b','c' -> GTMachines.ASSEMBLER[4+role-'a'].getBlock();
            default -> throw new IllegalArgumentException("Unknown hull part "+role);
        };
    }
    static BlockState state(char role,Direction axis){
        if (role == 'P' || CabinDesign.frameIndex(role) != 0)
            return StationBulkhead.panel(axis.getAxis()).setValue(StationBulkhead.FRAME, CabinDesign.frameIndex(role));
        if(role=='t')return StationEngineering.RIB_T.get().defaultBlockState();
        if(role=='u')return StationEngineering.RIB_U.get().defaultBlockState();
        if(role=='v')return StationEngineering.RIB_V.get().defaultBlockState();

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
    static Item blank(){return StationEngineering.NODE_KIT.get();}
    static Item core(){return StationEngineering.CABIN_CORE.get();}
    public static CompoundTag data(ItemStack stack){
        return stack.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag().getCompound(CabinDesign.KEY);
    }
    static ItemStack write(CompoundTag tag){
        ItemStack stack=new ItemStack(core());
        var data=new CompoundTag(); data.put(CabinDesign.KEY,tag);
        stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(data));
        return stack;
    }

    static final class Ledger extends SavedData {
        final Map<UUID,CabinDesign> outstanding=new HashMap<>();
        static Ledger get(ServerLevel level){
            return level.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(Ledger::new,Ledger::load),"ia_cabin_cores");
        }
        static Ledger load(CompoundTag tag, HolderLookup.Provider registries){
            var data=new Ledger();
            for(String key:tag.getAllKeys())data.outstanding.put(UUID.fromString(key),CabinDesign.read(tag.getCompound(key)));
            return data;
        }
        @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries){
            outstanding.forEach((id,d)->tag.put(id.toString(),d.save()));
            return tag;
        }
    }
    static void send(ServerPlayer player,CompoundTag tag){ PacketDistributor.sendToPlayer(player,new View(tag)); }
    static void request(CompoundTag tag){PacketDistributor.sendToServer(new Edit(tag));}
    static void register(RegisterPayloadHandlersEvent e){
        var channel=e.registrar("1");
        channel.playToServer(Edit.TYPE,Edit.CODEC,(pkt,ctx)->{
            if(ctx.player() instanceof ServerPlayer player)CabinYard.handle(player,pkt.data());
        });
        channel.playToClient(Yard.TYPE,Yard.CODEC,(pkt,ctx)->
                cn.minerealms.ImmersiveAstra.shipyard.YardVisuals.receive(ctx.player().level(),pkt.data()));
        channel.playToClient(View.TYPE,View.CODEC,(pkt,ctx)->CabinScreen.receive(pkt.data()));
    }
    public static void sendYard(ServerLevel level, BlockPos pos, CompoundTag tag){
        PacketDistributor.sendToPlayersTrackingChunk(level,new net.minecraft.world.level.ChunkPos(pos),new Yard(tag));
    }
    record Yard(CompoundTag data) implements CustomPacketPayload {
        static final Type<Yard> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("immersiveastra","shipyard/view"));
        static final StreamCodec<RegistryFriendlyByteBuf,Yard> CODEC=StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG,Yard::data,Yard::new);
        public Type<Yard> type(){return TYPE;}
    }
    record Edit(CompoundTag data) implements CustomPacketPayload {
        static final Type<Edit> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("immersiveastra","cabin/edit"));
        static final StreamCodec<RegistryFriendlyByteBuf,Edit> CODEC=StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG,Edit::data,Edit::new);
        public Type<Edit> type(){return TYPE;}
    }
    record View(CompoundTag data) implements CustomPacketPayload {
        static final Type<View> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("immersiveastra","cabin/view"));
        static final StreamCodec<RegistryFriendlyByteBuf,View> CODEC=StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG,View::data,View::new);
        public Type<View> type(){return TYPE;}
    }

}
