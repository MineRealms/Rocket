package cn.minerealms.ImmersiveAstra.belt.asteroid;

import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.core.registries.Registries;
import java.util.function.Supplier;
import net.neoforged.neoforge.registries.DeferredRegister;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class AsteroidPlatform {
    static Consumer<CompoundTag> client=ignored->{};
    private record View(CompoundTag data) implements CustomPacketPayload {
        static final Type<View> TYPE=new Type<>(ResourceLocation.parse("immersiveastra:rock_view"));
        static final StreamCodec<RegistryFriendlyByteBuf,View> CODEC=
            StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG,View::data,View::new);
        @Override public Type<View> type(){return TYPE;}
    }
    private record Input() implements CustomPacketPayload {
        static final Type<Input> TYPE=new Type<>(ResourceLocation.parse("immersiveastra:rock_input"));
        static final StreamCodec<RegistryFriendlyByteBuf,Input> CODEC=StreamCodec.of(
            (b,msg)->{b.writeByte(1);},
            b->{b.readByte();return new Input();});
        @Override public Type<Input> type(){return TYPE;}
    }
    private static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(Registries.ENTITY_TYPE,"immersiveastra");
    static final Supplier<EntityType<AsteroidEntity>> TYPE=TYPES.register("asteroid_body",()->EntityType.Builder
        .<AsteroidEntity>of(Projection::new,MobCategory.MISC).sized(.25f,.25f).noSave().noSummon().fireImmune()
        .clientTrackingRange(2).updateInterval(100).build("immersiveastra:asteroid_body"));
    private static final class Projection extends AsteroidEntity {
        Projection(EntityType<?> type,Level level){super(type,level);}
        @Override protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder){}
    }
    static AsteroidEntity create(Level level){return new Projection(TYPE.get(),level);}
    public static void register(IEventBus bus){
        TYPES.register(bus);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent e)->{
            if(!(e.getLevel() instanceof Level l)||!l.dimension().equals(cn.minerealms.ImmersiveAstra.expedition.Expeditions.BELT))return;
            if(Asteroids.material(l,e.getPos())!=0||e instanceof net.neoforged.neoforge.event.level.BlockEvent.EntityMultiPlaceEvent multi
                    &&multi.getReplacedBlockSnapshots().stream().anyMatch(t->Asteroids.material(l,t.getPos())!=0))e.setCanceled(true);
        });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.PistonEvent.Pre e)->{
            if(!(e.getLevel() instanceof net.minecraft.server.level.ServerLevel l)
                    ||!l.dimension().equals(cn.minerealms.ImmersiveAstra.expedition.Expeditions.BELT))return;
            if(Asteroids.material(l,e.getFaceOffsetPos())!=0){e.setCanceled(true);return;}
            var plan=e.getStructureHelper();
            if(plan.resolve()&&plan.getToPush().stream().anyMatch(at->
                    Asteroids.material(l,at.relative(plan.getPushDirection()))!=0))e.setCanceled(true);
        });
        bus.addListener(AsteroidPlatform::registerPackets);}
    private static void registerPackets(RegisterPayloadHandlersEvent event){
        var registrar=event.registrar("1");
        registrar.playToClient(View.TYPE,View.CODEC,(msg,ctx)->client.accept(msg.data));
        registrar.playToServer(Input.TYPE,Input.CODEC,(msg,ctx)->{
            if(ctx.player() instanceof ServerPlayer p)Asteroids.strike(p);
        });
    }
    static void send(ServerPlayer p,CompoundTag data){PacketDistributor.sendToPlayer(p,new View(data));}
    static void strike(){PacketDistributor.sendToServer(new Input());}
}
