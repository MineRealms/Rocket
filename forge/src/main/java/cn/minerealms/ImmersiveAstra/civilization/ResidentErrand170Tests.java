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
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("immersiveastra")
@PrefixGameTestTemplate(false)
public final class ResidentErrand170Tests {
    @GameTest(template="drift_empty",batch="resident268_aid",timeoutTicks=400)
    public static void residentMedicalRelay268(GameTestHelper t) {
        ResidentCare268Checks.run(t);
    }

    @GameTest(template="drift_empty",batch="resident170_transfers",timeoutTicks=400)
    public static void recognizeRepeatedTransfer(GameTestHelper t) {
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

    private static void move(FakePlayer p, Container from,Container to,Item item,boolean loseOne) {
        from.clearContent();
        to.clearContent();
        from.setItem(0,new ItemStack(item,3));
        var menu=ChestMenu.threeRows(40,p.getInventory(),from);
        p.containerMenu=menu;
        MinecraftForge.EVENT_BUS.post(new PlayerContainerEvent.Open(p,menu));
        p.getInventory().setItem(1,from.removeItem(0,3));
        MinecraftForge.EVENT_BUS.post(new PlayerContainerEvent.Close(p,menu));
        if (loseOne) p.getInventory().removeItem(1,1);
        var sink=ChestMenu.threeRows(41,p.getInventory(),to);
        p.containerMenu=sink;
        MinecraftForge.EVENT_BUS.post(new PlayerContainerEvent.Open(p,sink));
        to.setItem(0,p.getInventory().removeItem(1,3));
        MinecraftForge.EVENT_BUS.post(new PlayerContainerEvent.Close(p,sink));
        p.containerMenu=p.inventoryMenu;
    }

    private static void transferLeg(FakePlayer p,Container box,boolean deposit,int slot,int amount) {
        var menu=ChestMenu.threeRows(42,p.getInventory(),box);
        p.containerMenu=menu;
        MinecraftForge.EVENT_BUS.post(new PlayerContainerEvent.Open(p,menu));
        if (deposit) {
            var delivered=p.getInventory().removeItem(slot,amount);
            if (box.getItem(slot).isEmpty()) box.setItem(slot,delivered);
            else box.getItem(slot).grow(delivered.getCount());
        } else {
            var taken=box.removeItem(slot,amount);
            var held=p.getInventory().getItem(slot);
            if (held.isEmpty()) p.getInventory().setItem(slot,taken);
            else if (held.is(taken.getItem())) held.grow(taken.getCount());
            else throw new IllegalStateException("Different cargo in test slot");
        }
        MinecraftForge.EVENT_BUS.post(new PlayerContainerEvent.Close(p,menu));
        p.containerMenu=p.inventoryMenu;
    }

    private static void mixedLoad(FakePlayer p,Container box,boolean deposit,boolean mismatch) {
        var menu=ChestMenu.threeRows(43,p.getInventory(),box);
        p.containerMenu=menu;
        MinecraftForge.EVENT_BUS.post(new PlayerContainerEvent.Open(p,menu));
        for (int i=4;i<=5;i++) {
            if (deposit) box.setItem(i,p.getInventory().removeItem(i,2));
            else p.getInventory().setItem(i,box.removeItem(i,2));
        }
        if (mismatch) p.getInventory().removeItem(5,1);
        MinecraftForge.EVENT_BUS.post(new PlayerContainerEvent.Close(p,menu));
        p.containerMenu=p.inventoryMenu;
    }

    private static void verifyOverflow(GameTestHelper t,PathfinderMob m,FakePlayer p,Container source,
                                       Container primary,Container overflow,BlockPos first,BlockPos backup) {
        // Two matching top-ups, then an equally balanced split with room
        // left in the first shelf. A shortcut based on quantities alone fails.
        var cargo=new ItemStack(Items.DARK_OAK_LOG,7);
        var layout=java.util.List.of(backup,first);
        var rotated=first.east(2);
        var end=rotated.east(2);
        var turned=java.util.List.of(end,rotated);
        var l=t.getLevel();
        var relay=first.north().west(2).above();
        var staging=(Container)l.getBlockEntity(relay);
        var moved=(Container)l.getBlockEntity(rotated);
        var extra=(Container)l.getBlockEntity(end);
        java.util.function.Function<BlockPos,Container> local=pos->(Container)l.getBlockEntity(pos);
        moved.setItem(0,cargo.copyWithCount(60));
        for (int i=1;i<moved.getContainerSize();i++) moved.setItem(i,new ItemStack(Items.STONE,64));
        java.util.function.Function<BlockPos,Container> available=pos->pos.equals(first)?primary:overflow;
        for (var sample:java.util.List.of(Items.OAK_LOG,Items.BIRCH_LOG,Items.ACACIA_LOG)) {
            source.clearContent();
            primary.clearContent();
            overflow.clearContent();
            int fill=sample==Items.ACACIA_LOG?3:2;
            source.setItem(0,new ItemStack(sample,5));
            primary.setItem(0,new ItemStack(sample,64-fill));
            if (sample!=Items.ACACIA_LOG) {
                for (int slot=1;slot<primary.getContainerSize();slot++) primary.setItem(slot,new ItemStack(Items.STONE,64));
            }
            transferLeg(p,source,false,0,5);
            if (sample!=Items.ACACIA_LOG) {
                transferLeg(p,staging,true,0,5);
                transferLeg(p,staging,false,0,5);
            }
            transferLeg(p,primary,true,0,fill);
            if (sample==Items.BIRCH_LOG) {
                transferLeg(p,extra,true,0,2);
                transferLeg(p,extra,false,0,1);
                t.assertTrue(extra.getItem(0).getCount()==1 && NpcSupplyLesson.nextShelf(m,turned,cargo,p.getUUID(),local)==null,
                        "Partial rollback was already credited");
                transferLeg(p,extra,false,0,1);
                t.assertTrue(extra.isEmpty(),"overflow correction not reversed");
                transferLeg(p,overflow,true,0,1);
                t.assertTrue(NpcSupplyLesson.nextShelf(m,turned,cargo,p.getUUID(),local)==null,
                        "Partial remainder counted as a complete lesson "+m.getType());
                transferLeg(p,overflow,true,0,2);
            } else transferLeg(p,overflow,true,0,5-fill);
            primary.setItem(0,cargo.copyWithCount(60));
            var next=NpcSupplyLesson.nextShelf(m,layout,cargo,p.getUUID(),available);
            if (sample==Items.BIRCH_LOG) {
                int chained=0;
                for (var raw:m.getPersistentData().getList("AstraShelves",10)) {
                    var shelf=(net.minecraft.nbt.CompoundTag)raw;
                    if (shelf.getLong("Overflow")==backup.asLong() && shelf.contains("Origin")
                            && shelf.getLong("Origin")==first.north().west().asLong()
                            && java.util.Arrays.equals(shelf.getLongArray("Via"),new long[]{relay.asLong()})) chained++;
                }
                t.assertTrue(chained==2,"lost staging shelf during a split "+m.getType()+" "+chained);
                t.assertTrue(first.equals(next),"Did not learn first shelf "+m.getType());
                t.assertTrue(rotated.equals(NpcSupplyLesson.nextShelf(m,turned,cargo,null,local))
                        && NpcSupplyLesson.nextShelf(m,turned,cargo,UUID.randomUUID(),local)==null
                        && NpcSupplyLesson.nextShelf(m,turned,cargo,null,pos->pos.equals(end)?null:moved)==null,
                        "Rotation or ownership failed "+m.getType());
                moved.setItem(0,cargo.copyWithCount(64));
                t.assertTrue(end.equals(NpcSupplyLesson.nextShelf(m,turned,cargo,null,local))
                        && extra.isEmpty(),"Rotated spill failed or modified stock "+m.getType());
                var upper=end.above(3);
                var levels=java.util.List.of(upper,rotated);
                t.assertTrue(upper.equals(NpcSupplyLesson.nextShelf(m,levels,cargo,null,local))
                        && NpcSupplyLesson.nextShelf(m,levels,cargo,null,pos->pos.equals(upper)?null:moved)==null
                        && NpcSupplyLesson.nextShelf(m,java.util.List.of(rotated,end,upper),cargo,null,local)==null,
                        "Floor ambiguous or not authorized "+m.getType());
                primary.setItem(0,cargo.copyWithCount(64));
                t.assertTrue(backup.equals(NpcSupplyLesson.nextShelf(m,layout,cargo,p.getUUID(),available)),
                        "No overflow after filling the primary "+m.getType());
                t.assertTrue(NpcSupplyLesson.nextShelf(m,layout,cargo,p.getUUID(),
                        pos->pos.equals(backup)?null:primary)==null,"Permission loss ignored "+m.getType());
            } else t.assertTrue(next==null && NpcSupplyLesson.nextShelf(m,turned,cargo,null,local)==null,
                    "Unverified or contradicted rule "+m.getType());
        }
        moved.clearContent();
        source.clearContent();
        primary.clearContent();
        overflow.clearContent();
    }

    private static void verify(GameTestHelper t,BlockPos site) {
        var l=t.getLevel();
        var p=new FakePlayer(l,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"Steward"));
        p.moveTo(site,-90,0);
        var at=site.west();
        l.setBlockAndUpdate(at,Blocks.BARREL.defaultBlockState());
        var barrel=(Container)l.getBlockEntity(at);
        var dest=site.south();
        l.setBlockAndUpdate(dest,Blocks.BARREL.defaultBlockState());
        var other=(Container)l.getBlockEntity(dest);
        var extra=site.north();
        l.setBlockAndUpdate(extra,Blocks.BARREL.defaultBlockState());
        var secondSource=(Container)l.getBlockEntity(extra);
        for (var pos:java.util.List.of(dest.east(2),dest.east(4),dest.east(4).above(3),site.west(2).above()))
            l.setBlockAndUpdate(pos,Blocks.BARREL.defaultBlockState());
        int total=0;
        for (var type:BuiltInRegistries.ENTITY_TYPE) {
            var id=BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if (!id.getNamespace().equals("immersiveastra") || !DefaultAttributes.hasSupplier(type)
                    || !(type.create(l) instanceof PathfinderMob m) || ResidentBehavior.social(m)==null) continue;
            m.moveTo(site.east(2),-90,0);
            m.setYHeadRot(-90);
            m.setOnGround(true);
            t.assertTrue(l.addFreshEntity(m),"Could not index "+id);
            try {
                m.setYHeadRot(90);
                var oak=new ItemStack(Items.OAK_LOG);
                var birch=new ItemStack(Items.BIRCH_LOG);
                var spruce=new ItemStack(Items.SPRUCE_LOG);
                var actor=p.getUUID();
                move(p,barrel,other,Items.OAK_LOG,true);
                t.assertTrue(NpcSupplyLesson.destination(m,dest,oak,actor)==0,"Changed cargo was accepted "+id);
                move(p,barrel,other,Items.OAK_LOG,false);
                t.assertTrue(NpcSupplyLesson.destination(m,dest,oak,actor)<0
                        && NpcSupplyLesson.destination(m,dest,birch,actor)==0
                        && NpcSupplyLesson.destination(m,dest,oak,UUID.randomUUID())==0,"Invalid inference "+id);
                move(p,barrel,other,Items.BIRCH_LOG,false);
                t.assertTrue(NpcSupplyLesson.destination(m,dest,spruce,actor)<0
                        && NpcSupplyLesson.destination(m,dest,new ItemStack(Items.OAK_PLANKS),actor)==0,
                        "Inapplicable category "+id);
                t.assertTrue(other.countItem(Items.BIRCH_LOG)==3 && barrel.isEmpty() && p.getInventory().getItem(1).isEmpty(),
                        "Observation changed the transfer");
                barrel.setItem(2,new ItemStack(Items.ACACIA_LOG,3));
                barrel.setItem(3,new ItemStack(Items.JUNGLE_LOG,2));
                transferLeg(p,barrel,false,2,3);
                transferLeg(p,barrel,false,3,2);
                transferLeg(p,other,true,2,1);
                var acacia=new ItemStack(Items.ACACIA_LOG);
                t.assertTrue(NpcSupplyLesson.destination(m,dest,acacia,actor)==-2,"Short load taken as proof "+id);
                transferLeg(p,other,true,3,2);
                transferLeg(p,other,true,2,2);
                t.assertTrue(NpcSupplyLesson.destination(m,dest,acacia,actor)==-5
                        && NpcSupplyLesson.destination(m,dest,new ItemStack(Items.JUNGLE_LOG),actor)==-5
                        && other.countItem(Items.ACACIA_LOG)==3 && other.countItem(Items.JUNGLE_LOG)==2
                        && barrel.isEmpty(),"Lost an interleaved load "+id);
                for (boolean mismatch:new boolean[]{true,false}) {
                    barrel.setItem(4,new ItemStack(Items.IRON_INGOT,2));
                    barrel.setItem(5,new ItemStack(Items.GOLD_INGOT,2));
                    other.setItem(4,ItemStack.EMPTY);
                    other.setItem(5,ItemStack.EMPTY);
                    mixedLoad(p,barrel,false,mismatch);
                    mixedLoad(p,other,true,false);
                    double iron=NpcSupplyLesson.destination(m,dest,new ItemStack(Items.IRON_INGOT),actor);
                    double copper=NpcSupplyLesson.destination(m,dest,new ItemStack(Items.COPPER_INGOT),actor);
                    t.assertTrue(iron==(mismatch?0:-5) && copper==(mismatch?0:-2),
                            "Mixed load ignored or partially accepted "+id+" "+iron+" "+copper);
                }
                var second=new FakePlayer(l,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"Sorter"));
                second.moveTo(site,-90,0);
                mixedLoad(second,other,false,false);
                mixedLoad(second,barrel,true,false);
                var iron=new ItemStack(Items.IRON_INGOT);
                t.assertTrue(NpcSupplyLesson.destination(m,dest,iron,null)==0
                        && NpcSupplyLesson.destination(m,at,iron,null)==0
                        && NpcSupplyLesson.destination(m,dest,iron,actor)==-5
                        && NpcSupplyLesson.destination(m,at,iron,second.getUUID())==-5
                        && NpcSupplyLesson.destination(m,dest,new ItemStack(Items.COPPER_INGOT),null)==0,
                        "Contradictory demonstrators or leaked preference "+id);
                barrel.clearContent();
                other.clearContent();
                var food=new ItemStack(Items.BREAD);
                barrel.setItem(6,food.copyWithCount(2));
                secondSource.setItem(7,food.copyWithCount(3));
                transferLeg(p,barrel,false,6,2);
                transferLeg(p,secondSource,false,7,3);
                transferLeg(p,other,true,6,2);
                t.assertTrue(NpcSupplyLesson.destination(m,dest,food,actor)==0,"Half delivery inferred "+id);
                transferLeg(p,other,true,7,3);
                t.assertTrue(NpcSupplyLesson.destination(m,dest,food,actor)==-5
                        && NpcSupplyLesson.destination(m,at,food,actor)>0
                        && NpcSupplyLesson.destination(m,extra,food,actor)>0
                        && other.countItem(Items.BREAD)==5 && secondSource.isEmpty() && barrel.isEmpty(),
                        "Could not reconstruct two sources "+id);
                other.clearContent();
                // Two complete deliveries use the same temporary shelf but
                // different quantities. A third colour should skip that shelf.
                for (var dye:java.util.List.of(Items.BLUE_WOOL,Items.RED_WOOL)) {
                    int n=dye==Items.BLUE_WOOL?2:4;
                    barrel.setItem(6,new ItemStack(dye,n));
                    transferLeg(p,barrel,false,6,n);
                    transferLeg(p,other,true,6,n);
                    transferLeg(p,other,false,6,n);
                    transferLeg(p,secondSource,true,6,n);
                    t.assertTrue(NpcSupplyLesson.rank(m,dest,false)==0 && NpcSupplyLesson.rank(m,extra,false)<0,
                            "Supply run kept an emptied relay "+id);
                    t.assertTrue(NpcSupplyLesson.destination(m,at,new ItemStack(dye),actor)>0
                            && secondSource.countItem(dye)==n && other.isEmpty(),"Relay lost origin "+id);
                    secondSource.clearContent();
                }
                var green=new ItemStack(Items.GREEN_WOOL,7);
                t.assertTrue(NpcSupplyLesson.destination(m,at,green,null)>0
                        && NpcSupplyLesson.destination(m,dest,green,null)>0
                        && NpcSupplyLesson.destination(m,extra,green,null)<0
                        && NpcSupplyLesson.destination(m,extra,green,UUID.randomUUID())==0
                        && NpcSupplyLesson.storageOrder(m,java.util.List.of(at,dest,extra),green,actor).get(0).equals(extra),
                        "Failed to distinguish temporary shelf and destination "+id);
                // On a stocked shelf the withdrawn plank has no proven origin.
                // Then demonstrate two complete corrections on empty shelves.
                for (var plank:java.util.List.of(Items.SPRUCE_PLANKS,Items.OAK_PLANKS,Items.BIRCH_PLANKS)) {
                    boolean ambiguous=plank==Items.SPRUCE_PLANKS;
                    barrel.setItem(6,new ItemStack(plank,4));
                    if (ambiguous) other.setItem(6,new ItemStack(plank));
                    transferLeg(p,barrel,false,6,4);
                    transferLeg(p,other,true,6,1);
                    transferLeg(p,other,true,6,1);
                    transferLeg(p,other,false,6,1);
                    t.assertTrue(NpcSupplyLesson.destination(m,dest,new ItemStack(plank),actor)==0,
                            "Partial correction counted as evidence "+id);
                    transferLeg(p,other,false,6,1);
                    transferLeg(p,secondSource,true,6,4);
                    var sample=new ItemStack(plank);
                    t.assertTrue(NpcSupplyLesson.destination(m,extra,sample,actor)==(ambiguous?0:-5)
                            && NpcSupplyLesson.destination(m,dest,sample,actor)==(ambiguous?0:3)
                            && secondSource.countItem(plank)==4 && other.countItem(plank)==(ambiguous?1:0)
                            && p.getInventory().getItem(6).isEmpty() && barrel.isEmpty(),"Shelf correction "+id);
                    secondSource.clearContent();
                    other.clearContent();
                }
                var unseen=new ItemStack(Items.JUNGLE_PLANKS);
                t.assertTrue(NpcSupplyLesson.destination(m,dest,unseen,null)>0
                        && NpcSupplyLesson.destination(m,extra,unseen,null)<0
                        && NpcSupplyLesson.storageOrder(m,java.util.List.of(dest,at,extra),unseen,null).get(0).equals(extra)
                        && NpcSupplyLesson.destination(m,extra,unseen,UUID.randomUUID())==0,"Shelf analogy "+id);
                var beforeView=m.getPersistentData().copy();
                var view=cn.minerealms.ImmersiveAstra.storage.NpcLifeMap.snapshot(p,m);
                t.assertTrue(view!=null && !view.getString("Task").isBlank() && !view.getString("Mood").isBlank()
                        && !view.getList("Plans",8).isEmpty() && beforeView.equals(m.getPersistentData())
                        && !view.toString().contains(actor.toString()) && !view.toString().contains("AstraShelves"),
                        "Missing public ranking, private data or side effects for "+id+" "+view);
                verifyOverflow(t,m,p,barrel,other,secondSource,dest,extra);
                total++;
            } finally { m.discard(); }
        }
        t.assertTrue(total>=33,"Missing residents "+total);
        System.out.println("RESIDENT265 relay=true overflow=true examples=2 count="+total);
        System.out.println("RESIDENT253_254 undo=1+1 otherFloor=true floorConflict=blocked permission=blocked total="+total);
        System.out.println("RESIDENT244 quarterTurn=true splitRemainder=true denied=true contradicted=true total="+total);
        System.out.println("RESIDENT235_236 overflow=true exception=true access=true total="+total);
        System.out.println("RESIDENT224_CORRECT restored=2 oldStock=blocked plankTypes=2 inferred=true total="+total);
        System.out.println("RESIDENT214_SUPPLY onward=true withdrew=true total="+total);
        System.out.println("RESIDENT204_RELAY origins=2+4 inferred=7 ownerGuard=true count="+total);
        System.out.println("RESIDENT200_MERGE twoSources=true partial=false delivered=5 count="+total);
        System.out.println("RESIDENT190_MIXED balanced=true conflict=true count="+total);
        System.out.println("RESIDENT180_INTERLEAVED split=true count="+total+" witnessed=2 gapRejected=true related=true");
    }
}
