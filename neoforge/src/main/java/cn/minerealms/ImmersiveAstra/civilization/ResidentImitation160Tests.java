package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.storage.NpcSupplyLesson;
import cn.minerealms.ImmersiveAstra.storage.NpcLifeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("immersiveastra")
@PrefixGameTestTemplate(false)
public final class ResidentImitation160Tests {
    @GameTest(template="drift_empty",batch="resident160_supply",timeoutTicks=400)
    public static void witnessDelivery(GameTestHelper t) {
        var level=t.getLevel();
        var center=t.absolutePos(new BlockPos(18,3,15)).atY(251);
        var site=center.offset(6-Math.floorMod(center.getX(),16),0,7-Math.floorMod(center.getZ(),16));
        var chunk=new ChunkPos(site);
        boolean forced=level.setChunkForced(chunk.x,chunk.z,true);
        t.startSequence().thenWaitUntil(()->t.assertTrue(level.isPositionEntityTicking(site)
                && level.areEntitiesLoaded(chunk.toLong()),"Delivery section not ticking"))
            .thenExecute(()->{
                try {
                    for (var p:BlockPos.betweenClosed(site.offset(-2,-1,-2),site.offset(4,-1,2))) {
                        level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
                        for (int h=1;h<=4;h++) level.setBlockAndUpdate(p.above(h),Blocks.AIR.defaultBlockState());
                    }
                    verify(t,site);
                } finally {
                    if (forced) level.setChunkForced(chunk.x,chunk.z,false);
                }
            }).thenSucceed();
    }

    private static void deposit(FakePlayer p,Container barrel,boolean matched) {
        barrel.clearContent();
        p.getInventory().setItem(1,new ItemStack(Items.BREAD,2));
        var chest=ChestMenu.threeRows(11,p.getInventory(),barrel);
        p.containerMenu=chest;
        NeoForge.EVENT_BUS.post(new PlayerContainerEvent.Open(p,chest));
        barrel.setItem(0,p.getInventory().removeItem(1,2));
        if (!matched) barrel.removeItem(0,1);
        NeoForge.EVENT_BUS.post(new PlayerContainerEvent.Close(p,chest));
        p.containerMenu=p.inventoryMenu;
    }

    private static void verify(GameTestHelper t,BlockPos site) {
        var l=t.getLevel();
        var p=new FakePlayer(l,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"Steward"));
        p.moveTo(site,-90,0);
        var at=site.west();
        l.setBlockAndUpdate(at,Blocks.BARREL.defaultBlockState());
        var barrel=(Container)l.getBlockEntity(at);
        int total=0,venus=0;
        for (var type:BuiltInRegistries.ENTITY_TYPE) {
            var id=BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if (!id.getNamespace().equals("immersiveastra") || !DefaultAttributes.hasSupplier(type)
                    || !(type.create(l) instanceof PathfinderMob m) || ResidentBehavior.social(m)==null) continue;
            m.moveTo(site.east(2),-90,0);
            m.setYHeadRot(-90);
            m.setOnGround(true);
            t.assertTrue(l.addFreshEntity(m),"Could not index "+id);
            try {
                deposit(p,barrel,true);
                t.assertTrue(NpcSupplyLesson.rank(m,at,true)==0,"Saw backwards "+id);
                m.setYHeadRot(90);
                deposit(p,barrel,false);
                t.assertTrue(NpcSupplyLesson.rank(m,at,true)==0,"Unmatched stock "+id);
                deposit(p,barrel,true);
                double watched=NpcSupplyLesson.rank(m,at,true);
                t.assertTrue(watched<0 && NpcSupplyLesson.rank(m,at.north(),true)==0,"Wrong address "+id);
                t.assertTrue(barrel.getItem(0).getCount()==2 && p.getInventory().getItem(1).isEmpty(),"Observation moved stock");
                NpcSupplyLesson.blocked(m,at);
                t.assertTrue(NpcSupplyLesson.rank(m,at,true)>0,"Blocked box "+id);
                int before=NpcSupplyLesson.amount(m,at,barrel);
                double previous=NpcLifeMap.cost(m,"HAUL");
                if (m instanceof cn.minerealms.ImmersiveAstra.venus.VenusResident citizen) {
                    cn.minerealms.ImmersiveAstra.venus.VenusDelivery160Tests.consume(t,citizen,
                            (net.minecraft.world.level.block.entity.BarrelBlockEntity)barrel);
                    venus++;
                } else {
                    var ration=barrel.removeItem(0,1);
                    NpcSupplyLesson.arrived(m,at,barrel,before,!ration.isEmpty(),25);
                }
                t.assertTrue(NpcSupplyLesson.rank(m,at,true)<watched && NpcLifeMap.cost(m,"HAUL")<previous,"Failed to adapt "+id);
                barrel.clearContent();
                NpcSupplyLesson.arrived(m,at,barrel,0,false,30);
                t.assertTrue(NpcSupplyLesson.rank(m,at,true)>0 && barrel.isEmpty(),"Empty stock "+id);
                total++;
            } finally {m.discard();}
        }
        t.assertTrue(total>=33 && venus>0,"Missing residents "+total);
        System.out.println("RESIDENT160_SUPPLIES count="+total+" venus="+venus+" seen=true corrected=true revokedByEmptiness=true");
    }
}
