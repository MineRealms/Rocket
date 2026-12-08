package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import java.util.function.Consumer;

/** Only the current owner's station summaries are sent; escrow and other owners stay server-side. */
public final class StationNetwork {
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID,"station"),()->"1","1"::equals,"1"::equals);
    private static volatile Consumer<CompoundTag> receiver=t->{};
    private StationNetwork(){}
    public static void register(){CHANNEL.messageBuilder(Snapshot.class,0,NetworkDirection.PLAY_TO_CLIENT).encoder((m,b)->b.writeNbt(m.tag)).decoder(b->new Snapshot(b.readNbt())).consumerMainThread((m,c)->{if(m.tag!=null)receiver.accept(m.tag);}).add();}
    public static void receiver(Consumer<CompoundTag> next){receiver=next;}
    public static void sync(ServerPlayer player){
        CompoundTag root=new CompoundTag();ListTag list=new ListTag();
        for(var s:StationData.get(player.server).owned(player.getUUID())){
            CompoundTag t=s.save();t.remove("Escrow");t.remove("Docked");list.add(t);
        }
        root.put("Stations",list);var current=StationService.current(player);
        if(current!=null&&current.accessible(player.getUUID()))root.putUUID("Current",current.id);
        root.putString("Host",StationService.host(player.server).location().toString());
        CHANNEL.send(PacketDistributor.PLAYER.with(()->player),new Snapshot(root));
    }
    private record Snapshot(CompoundTag tag){}
}
