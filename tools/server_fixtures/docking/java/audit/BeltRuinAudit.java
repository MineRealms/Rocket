package audit;

import cn.minerealms.ImmersiveAstra.belt.ruins.*;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import cn.minerealms.ImmersiveAstra.expedition.BeltField;
import cn.minerealms.ImmersiveAstra.expedition.ExpeditionPlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import java.util.Map;
import java.util.HashMap;

/** Server-side relay room recovery. Does not touch either generated salvage pallet. */
public final class BeltRuinAudit {
    private static void check(boolean passed,String description) {
        if (!passed) throw new AssertionError(description);
        System.out.println("BELT_RUIN PASS "+description);
    }

    private static void use(ServerPlayer player, BlockPos position) {
        player.setPos(Vec3.atBottomCenterOf(position.east(2)));
        if (!BeltRuins.use(player,position,InteractionHand.MAIN_HAND))
            throw new AssertionError("Interaction failed at "+position+" with "+player.level().getBlockState(position));
    }

    @SuppressWarnings("unchecked")
    private static Runnable preserve(Object target,String field) throws Exception {
        var f=target.getClass().getDeclaredField(field);
        f.setAccessible(true);
        var map=(Map<Object,Object>)f.get(target);
        var before=new HashMap<>(map);
        return () -> {map.clear(); map.putAll(before);};
    }

    public static void run(ServerLevel belt,ServerPlayer owner,ServerPlayer guest) throws Exception {
        var rock=BeltField.rock(belt.getSeed(),0,0);
        var center=new BlockPos(rock.x(),rock.y(),rock.z());
        for(int x=-2;x<=1;x++) for(int z=-1;z<=0;z++) belt.getChunkAt(center.offset(x*16,0,z*16));
        var posA=owner.position(); var posB=guest.position();
        var invA=owner.getInventory().save(new ListTag()); var invB=guest.getInventory().save(new ListTag());
        var key=RuinPlatform.class.getDeclaredMethod("ledger",ServerLevel.class);
        key.setAccessible(true);
        var ledger=(RuinPlatform)key.invoke(null,belt);
        var contacts=Class.forName("cn.minerealms.ImmersiveAstra.belt.life.BeltLog").getDeclaredMethod("sites",ServerLevel.class);
        contacts.setAccessible(true);
        var restore=preserve(contacts.invoke(null,belt),"flags");
        var before=ledger.save(new CompoundTag());
        var load=RuinPlatform.class.getDeclaredMethod("read",CompoundTag.class);
        load.setAccessible(true);
        var console=center.south(5); var cache=center.north(5);
        var port=center.west(16); var starboard=center.east(16);
        var room=center.north(12).above(); var hole=center.north(15).above();
        var barrier=console.east();
        var west=belt.getBlockState(port); var east=belt.getBlockState(starboard);
        var wall=belt.getBlockState(hole); var air=belt.getBlockState(barrier); var store=belt.getBlockState(cache);
        try {
            owner.getInventory().clearContent(); guest.getInventory().clearContent();
            var record=ExpeditionPlatform.item("survey_record");
            check(belt.getBlockState(console).is(ExpeditionPlatform.block(RuinLayout.PANEL))
                    && store.is(ExpeditionPlatform.block(RuinLayout.CACHE))
                    && belt.getBlockState(port).is(RuinPlatform.block(RuinLayout.FUSE))
                    && belt.getBlockState(starboard).is(RuinPlatform.block(RuinLayout.RADIO)), "generated relay hall and both wings");
            check(!BeltRuins.oxygen(belt,room), "shelter starts offline");
            use(owner,cache);
            check(owner.getInventory().countItem(record)==0 && belt.getBlockState(cache).equals(store),"early cache access denied");
            owner.setPos(Vec3.atBottomCenterOf(console.east(3)));
            belt.setBlockAndUpdate(barrier,Blocks.STONE.defaultBlockState());
            check(!BeltRuins.use(owner,console,InteractionHand.MAIN_HAND),"cannot operate console through a wall");
            belt.setBlockAndUpdate(barrier,air);
            use(owner,console);use(owner,port);use(owner,port);
            check(!BeltRuins.oxygen(belt,room),"repeated west switch cannot power east wing");
            use(guest,starboard);
            check(belt.getBlockState(port).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)
                    &&belt.getBlockState(starboard).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT),
                    "both physical instrument panels reflect power");
            check(BeltRuins.oxygen(belt,room)&&Habitats.local(belt,room)!=null&&Habitats.local(belt,room).breathable(),
                    "crew shared repair grants actual shelter air");
            check(!BeltRuins.oxygen(belt,center),"no oxygen outside the air curtain");
            belt.removeBlock(hole,false);
            check(!BeltRuins.oxygen(belt,room),"live breach revokes shelter air");
            belt.setBlockAndUpdate(hole,wall);
            check(BeltRuins.oxygen(belt,room),"reseal restores shelter air");
            use(guest,cache);
            check(guest.getInventory().countItem(record)==1 && BeltRuins.exhausted(belt,rock),"first successful claim removes radar target");
            var saved=ledger.save(new CompoundTag());
            belt.getDataStorage().set("immersiveastra_belt_salvage_sites",(RuinPlatform)load.invoke(null,saved));
            check(BeltRuins.exhausted(belt,rock)&&BeltRuins.oxygen(belt,room),"ledger reload preserves oxygen and cache flags");
            belt.setBlockAndUpdate(cache,store);
            use(owner,cache);
            check(owner.getInventory().countItem(record)==0,"restored cache cannot pay another player twice");
        } finally {
            belt.setBlockAndUpdate(port,west);belt.setBlockAndUpdate(starboard,east);
            belt.setBlockAndUpdate(hole,wall);belt.setBlockAndUpdate(cache,store);belt.setBlockAndUpdate(barrier,air);
            belt.getDataStorage().set("immersiveastra_belt_salvage_sites",(RuinPlatform)load.invoke(null,before));
            restore.run();
            owner.setPos(posA);guest.setPos(posB);
            owner.getInventory().load(invA);guest.getInventory().load(invB);
        }
    }
}
