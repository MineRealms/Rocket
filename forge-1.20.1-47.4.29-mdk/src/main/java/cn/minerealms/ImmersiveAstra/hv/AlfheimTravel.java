package cn.minerealms.ImmersiveAstra.hv;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.rocket.CapsuleSafety;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** The navigator hands off to the actual Pollution dimension; its flight permits live in the world ledger. */
@Mod.EventBusSubscriber(modid=ExampleMod.MODID)
public final class AlfheimTravel {
    private static final ResourceKey<Level> ALFHEIM=ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse("pollution:alfheim"));
    private static final TicketType<UUID> ARRIVAL=TicketType.create("immersiveastra_alfheim_arrival",Comparator.<UUID>naturalOrder(),440);
    private static final Set<UUID> PENDING=new HashSet<>();

    private AlfheimTravel() {}

    private static boolean qualified(ServerPlayer player) {
        var archive=HvProgramData.get(player.server);
        return archive.hasAlfheimFlight(player.getUUID(),HvPropulsion.THAUMIC_IV_V1)
                &&archive.hasAlfheimFlight(player.getUUID(),HvPropulsion.STARLIGHT_IV_V1);
    }

    public static boolean request(ServerPlayer player,boolean returnCommand) {
        var source=player.serverLevel();
        boolean returning=source.dimension().equals(ALFHEIM);
        if(returnCommand&&!returning)return false;
        if(!player.isAlive()||player.isPassenger()||player.isSleeping())return message(player,"dismount");
        if(!returning){
            if(!ArcaneContent.alfheimEnabled()||!source.dimension().equals(Level.OVERWORLD))return message(player,"unavailable");
            if(!qualified(player))return message(player,"qualify");
        }

        var target=player.server.getLevel(returning?Level.OVERWORLD:ALFHEIM);
        if(target==null)return message(player,"unavailable");
        UUID id=player.getUUID();
        if(!PENDING.add(id))return message(player,"preparing");

        var data=HvProgramData.get(player.server);
        BlockPos savedOrigin=returning?data.progress(id).alfheimOrigin:null;
        BlockPos anchor=returning?(savedOrigin==null?target.getSharedSpawnPos():savedOrigin):BlockPos.ZERO;
        BlockPos origin=player.blockPosition();
        Vec3 departure=player.position();
        ChunkPos center=new ChunkPos(anchor);
        target.getChunkSource().addRegionTicket(ARRIVAL,center,3,id);
        List<CompletableFuture<?>> chunks=new ArrayList<>();
        for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)chunks.add(
                target.getChunkSource().getChunkFuture(center.x+x,center.z+z,ChunkStatus.FULL,true)
                        .thenAccept(result->result.left().orElseThrow(()->new IllegalStateException("Alfheim route chunk unavailable"))));
        message(player,"preparing");
        CompletableFuture.allOf(chunks.toArray(CompletableFuture[]::new)).orTimeout(20,TimeUnit.SECONDS)
                .whenCompleteAsync((unused,error)->{
                    try{
                        if(player.server.getPlayerList().getPlayer(id)!=player||!player.isAlive()
                                ||player.serverLevel()!=source||player.isPassenger()||player.isSleeping())return;
                        if(player.distanceToSqr(departure)>64){message(player,"moved");return;}
                        if(error!=null){message(player,"unavailable");return;}
                        Vec3 destination=findLanding(target,player,anchor,returning);
                        if(destination==null){message(player,"unsafe");return;}
                        player.teleportTo(target,destination.x,destination.y,destination.z,player.getYRot(),player.getXRot());
                        if(player.serverLevel()!=target)return;
                        player.setDeltaMovement(Vec3.ZERO);player.fallDistance=0;
                        data.progress(id).alfheimOrigin=returning?null:origin;
                        data.setDirty();
                    }finally{
                        PENDING.remove(id);
                        target.getChunkSource().removeRegionTicket(ARRIVAL,center,3,id);
                    }
                },player.server);
        return true;
    }

    private static Vec3 findLanding(ServerLevel level,ServerPlayer player,BlockPos anchor,boolean trySavedHeight) {
        var saved=Vec3.atBottomCenterOf(anchor);
        if(trySavedHeight&&safe(level,player,saved))return saved;
        for(BlockPos column:BlockPos.spiralAround(anchor,24,Direction.EAST,Direction.SOUTH)){
            if(!level.hasChunkAt(column))continue;
            int y=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,column.getX(),column.getZ());
            var feet=Vec3.atBottomCenterOf(column.atY(y));
            if(safe(level,player,feet))return feet;
        }
        return null;
    }

    private static boolean safe(ServerLevel level,ServerPlayer player,Vec3 feet) {
        BlockPos pos=BlockPos.containing(feet);
        return level.hasChunkAt(pos)&&level.getFluidState(pos.below()).isEmpty()&&CapsuleSafety.clearExit(level,player,feet,true);
    }

    private static boolean message(ServerPlayer player,String key) {
        player.displayClientMessage(Component.translatable("immersiveastra.alfheim."+key),true);
        return false;
    }

    @SubscribeEvent public static void gate(EntityTravelToDimensionEvent event) {
        if(ALFHEIM.equals(event.getDimension())&&event.getEntity() instanceof ServerPlayer player
                &&ArcaneContent.alfheimEnabled()&&!qualified(player)){
            event.setCanceled(true);
            message(player,"qualify");
        }
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        if(ArcaneContent.alfheimEnabled())event.getDispatcher().register(Commands.literal("astra").then(Commands.literal("alfheim")
                .then(Commands.literal("return").executes(c->request(c.getSource().getPlayerOrException(),true)?1:0))));
    }

    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { PENDING.clear(); }
}
