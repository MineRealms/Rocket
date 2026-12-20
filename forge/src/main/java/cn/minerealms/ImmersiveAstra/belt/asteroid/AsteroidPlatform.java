package cn.minerealms.ImmersiveAstra.belt.asteroid;

import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.core.registries.Registries;
import java.util.function.Supplier;
import net.minecraftforge.registries.DeferredRegister;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;

public final class AsteroidPlatform {
    static Consumer<CompoundTag> client=ignored->{};
    private static final SimpleChannel LINK=NetworkRegistry.newSimpleChannel(
        ResourceLocation.parse("immersiveastra:rock_console"),()->"1","1"::equals,"1"::equals);
    private record View(CompoundTag data){}
    private record Input(){}
    private static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(Registries.ENTITY_TYPE,"immersiveastra");
    static final Supplier<EntityType<AsteroidEntity>> TYPE=TYPES.register("asteroid_body",()->EntityType.Builder
        .<AsteroidEntity>of(Projection::new,MobCategory.MISC).sized(.25f,.25f).noSave().noSummon().fireImmune()
        .clientTrackingRange(2).updateInterval(100).build("immersiveastra:asteroid_body"));
    private static final class Projection extends AsteroidEntity {
        Projection(EntityType<?> type,Level level){super(type,level);}
        @Override protected void defineSynchedData(){ }
        @Override public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getAddEntityPacket(){
            return net.minecraftforge.network.NetworkHooks.getEntitySpawningPacket(this);
        }
    }
    static AsteroidEntity create(Level level){return new Projection(TYPE.get(),level);}
    public static void register(IEventBus bus){
        TYPES.register(bus);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.level.BlockEvent.EntityPlaceEvent e)->{
            if(!(e.getLevel() instanceof Level l)||!l.dimension().equals(cn.minerealms.ImmersiveAstra.expedition.Expeditions.BELT))return;
            if(Asteroids.material(l,e.getPos())!=0||e instanceof net.minecraftforge.event.level.BlockEvent.EntityMultiPlaceEvent multi
                    &&multi.getReplacedBlockSnapshots().stream().anyMatch(t->Asteroids.material(l,t.getPos())!=0))e.setCanceled(true);
        });
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.level.PistonEvent.Pre e)->{
            if(!(e.getLevel() instanceof net.minecraft.server.level.ServerLevel l)
                    ||!l.dimension().equals(cn.minerealms.ImmersiveAstra.expedition.Expeditions.BELT))return;
            if(Asteroids.material(l,e.getFaceOffsetPos())!=0){e.setCanceled(true);return;}
            var plan=e.getStructureHelper();
            if(plan.resolve()&&plan.getToPush().stream().anyMatch(at->
                    Asteroids.material(l,at.relative(plan.getPushDirection()))!=0))e.setCanceled(true);
        });

        LINK.messageBuilder(View.class,0,NetworkDirection.PLAY_TO_CLIENT)
            .encoder((msg,b)->b.writeNbt(msg.data)).decoder(b->new View(b.readNbt()))
            .consumerMainThread((msg,ctx)->{if(msg.data!=null)client.accept(msg.data);}).add();
        LINK.messageBuilder(Input.class,1,NetworkDirection.PLAY_TO_SERVER)
            .encoder((msg,b)->{b.writeByte(1);})
            .decoder(b->{b.readByte();return new Input();})
            .consumerMainThread((msg,ctx)->{
                var p=ctx.get().getSender();
                if(p!=null)Asteroids.strike(p);
            }).add();
    }
    static void send(ServerPlayer p,CompoundTag data){LINK.send(PacketDistributor.PLAYER.with(()->p),new View(data));}
    static void strike(){LINK.sendToServer(new Input());}
}
