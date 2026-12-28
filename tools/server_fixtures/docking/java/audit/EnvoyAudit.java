package cn.minerealms.ImmersiveAstra.diplomacy;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import static cn.minerealms.ImmersiveAstra.diplomacy.Envoys.*;

/** Two actual server dimensions. Only the network clients and elapsed time are substituted. */
public final class EnvoyAudit {
    private static void check(boolean ok,String error) {
        if (!ok) throw new AssertionError(error);
    }

    private static ServerPlayer pilot(ServerLevel level,UUID id,boolean neo,BlockPos pos) throws Exception {
        String type=neo ? "cn.minerealms.ImmersiveAstra.frontier.vehicle.FrontierTestPlayer"
                : "net.minecraftforge.common.util.FakePlayer";
        var pilot=(ServerPlayer)Class.forName(type).getConstructor(ServerLevel.class,GameProfile.class)
                .newInstance(level,new GameProfile(id,"EnvoyFixture"));
        pilot.setPos(pos.getX()+.5,pos.getY(),pos.getZ()+.5);
        pilot.getAbilities().mayBuild=true;
        return pilot;
    }

    private static Mob port(ServerLevel level, BlockPos pos) {
        level.getChunkAt(pos);
        check(level.isEmptyBlock(pos.below()),"Fixture site occupied");
        check(level.setBlockAndUpdate(pos.below(),Blocks.COPPER_BLOCK.defaultBlockState()),"Cannot install pad");
        var agent=(Mob)EntityType.byString("immersiveastra:lunar_villager").orElseThrow().create(level);
        agent.setPos(pos.getX()+3.5,pos.getY(),pos.getZ()+.5);
        check(level.addFreshEntity(agent),"Could not create resident");
        return agent;
    }

    public static boolean ready(MinecraftServer server) {
        for (var level:server.getAllLevels()) if (level==server.overworld()
                || level.dimension().location().toString().equals("immersiveastra:titan"))
            if (!level.isPositionEntityTicking(new BlockPos(104,level.getMaxBuildHeight()-38,104))) return false;
        return true;
    }

    public static void prepare(MinecraftServer server, boolean keep) {
        for (var level:server.getAllLevels()) if (level==server.overworld()
                || level.dimension().location().toString().equals("immersiveastra:titan")) {
            // Fixture worlds are disposable. Let the entity manager start tracking before adding delegates.
            level.setChunkForced(6,6,keep);
            if (keep) level.getChunk(6,6);
        }
    }

    private static void inspect(ServerPlayer player,BlockPos pos,Mob host) {
        var level=player.serverLevel();
        System.out.println("ENVOY_PORT "+level.dimension().location()+" clear="+clear(level,pos)
                +" mayBuild="+player.mayBuild()+" mayInteract="+level.mayInteract(player,pos.below())
                +" resident="+level.getEntity(host.getUUID())+" ai="+!host.isNoAi()
                +" tracked="+level.getEntitiesOfClass(Mob.class,new net.minecraft.world.phys.AABB(pos).inflate(12)).size()
                +" orbital="+MissionLog.orbital(level)+" alive="+player.isAlive()+" spectator="+player.isSpectator());
    }

    public static void run(MinecraftServer server, boolean neo) throws Exception {
        ServerLevel target=null;
        for (var world:server.getAllLevels())
            if (world.dimension().location().toString().equals("immersiveastra:titan")) target=world;
        check(target!=null,"No Titan");
        UUID owner=UUID.randomUUID(), stranger=UUID.randomUUID();
        var source=server.overworld();
        var a=new BlockPos(104,source.getMaxBuildHeight()-38,104);
        var b=new BlockPos(104,target.getMaxBuildHeight()-38,104);
        var resident=port(source,a);
        var host=port(target,b);
        try {
            var p=pilot(source,owner,neo,a);
            var q=pilot(target,owner,neo,b);
            var peer=pilot(target,stranger,neo,b);
            inspect(p,a,resident);
            inspect(q,b,host);
            check(command(p,"origin")==1 && command(q,"destination")==1,"Registration failed");
            check(command(p,"dispatch")==1 && command(p,"dispatch")==0,"Duplicate dispatch");
            var data=book(server).find(owner);
            long clock=server.overworld().getGameTime();
            clock+=10-clock%10;
            Delegation.advance(p,clock);
            Delegation.advance(p,clock+LEG);
            check(data.getInt(PHASE)==TRANSIT,"Departure failed");
            var saved=book(server).write(new CompoundTag());
            var restored=new MissionBook(() -> {});
            restored.read(saved);
            check(restored.find(owner).equals(data) && restored.find(stranger)==null,"Ledger lost or aliased");
            clock+=LEG+CRUISE;
            q.getAbilities().mayBuild=false;
            Delegation.advance(q,clock);
            check(data.getInt(PHASE)==TRANSIT,"Adventurer bypassed docking permission");
            q.getAbilities().mayBuild=true;
            Delegation.advance(q,clock);
            check(data.getInt(PHASE)==VISIT && !Delegation.present(q),"Inbound ferry skipped descent");
            Delegation.advance(q,clock+LEG);
            check(Delegation.present(q),"No pilot onboard after landing");
            peer.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(Items.COPPER_INGOT,8));
            q.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(Items.COPPER_INGOT,16));
            check(command(peer,"claim")==0 && peer.getMainHandItem().getCount()==8,"Other sponsor could claim");
            q.getAbilities().mayBuild=false;
            check(command(q,"claim")==0 && q.getMainHandItem().getCount()==16,"Revoked claim charged inventory");
            q.getAbilities().mayBuild=true;
            check(command(q,"claim")==1 && command(q,"claim")==0,"Settlement did not commit exactly once");
            check(q.getInventory().countItem(Items.IRON_INGOT)==2 && q.getInventory().countItem(Items.COPPER_INGOT)==8
                    && !Delegation.present(q),"Unbalanced payment or orphan pilot");
            check(command(p,"dispatch")==1,"Second flight rejected");
            assault(p,resident);
            check(data.getInt(PHASE)==IDLE && command(p,"dispatch")==0,"Hostilities did not ground ferry");
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(Items.GOLD_INGOT,4));
            check(command(p,"ceasefire")==1 && command(p,"dispatch")==1,"Ceasefire failed");
            System.out.println("ENVOY_AUDIT PASS transit,reload,authorization,peer,conservation,war,ceasefire");
        } finally {
            Delegation.clear(server,owner);
            book(server).remove(owner);
            book(server).remove(stranger);
            resident.discard();
            host.discard();
            source.removeBlock(a.below(),false);
            target.removeBlock(b.below(),false);
        }
    }
}
