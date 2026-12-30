package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.lowdragmc.lowdraglib.gui.modular.*;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Imitation160Tests {
    @GameTest(template="hand_meadow",batch="teaching160_branches",timeoutTicks=1900)
    public static void observedBranches(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) {t.succeed();return;}
        Observed160.run(t);
    }
}

// The player transfers real stacks. All five cycles, power draw, recipe
// selection and output are performed by the installed GT machines.
final class Observed160 {
    static void run(GameTestHelper t) { run(t,false); }

    static void run(GameTestHelper t,boolean extended) {
        receipts(t);
        var l=t.getLevel();
        var center=t.absolutePos(new BlockPos(2,0,2)).atY(281);
        var site=center.offset(7-Math.floorMod(center.getX(),16),0,7-Math.floorMod(center.getZ(),16));
        var chunk=new ChunkPos(site);
        boolean forced=l.setChunkForced(chunk.x,chunk.z,true);
        t.startSequence().thenWaitUntil(()->t.assertTrue(l.isPositionEntityTicking(site)
                && l.areEntitiesLoaded(chunk.toLong()),"Teaching section not ticking"))
            .thenExecute(()->Observed160.check(t,site,extended,()->{
                if (forced) l.setChunkForced(chunk.x,chunk.z,false);
            }));
    }

    private static void receipts(GameTestHelper t) {
        var lot=new net.minecraft.nbt.CompoundTag();
        var rows=new net.minecraft.nbt.ListTag();
        var water=new ItemStack(net.minecraft.world.item.Items.WATER_BUCKET).save(new net.minecraft.nbt.CompoundTag());
        water.putInt("mB",1000);
        water.putInt("Qty",1);
        rows.add(water);
        var ingot=new ItemStack(net.minecraft.world.item.Items.COPPER_INGOT).save(new net.minecraft.nbt.CompoundTag());
        ingot.putInt("Qty",3);
        rows.add(ingot);
        var carrier=new ItemStack(net.minecraft.world.item.Items.BUCKET).save(new net.minecraft.nbt.CompoundTag());
        carrier.putBoolean("Carrier",true);
        rows.add(carrier);
        lot.put("Rows",rows);
        var note=new net.minecraft.nbt.CompoundTag();
        SignedProcess.manifest(note,lot,"target");
        var debit=note.getCompound("Debit");
        t.assertTrue(debit.size()==2,"carrier counted as ingredient");
        var book=new net.minecraft.nbt.ListTag();
        for (String key:debit.getAllKeys()) {
            var row=new net.minecraft.nbt.CompoundTag();
            row.putString("Made",key);
            row.putInt("Amount",key.startsWith("mB/")?1000:3);
            book.add(row);
        }
        t.assertTrue(cn.minerealms.astracivilization.storage.NpcRehearsal.parents(book,note)==2,"solid/fluid link");
        book.add(note);
        t.assertTrue(cn.minerealms.astracivilization.storage.NpcRehearsal.parents(book,note)==0,"spent supply re-used");
        var observed=note.copy();
        var tanks=new net.minecraft.nbt.ListTag();
        tanks.add(new net.minecraft.nbt.CompoundTag());
        observed.put("BeforeFeed",tanks);
        var remaining=new net.minecraft.nbt.ListTag();
        remaining.add(new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER,900)
                .writeToNBT(new net.minecraft.nbt.CompoundTag()));
        lot.putLong("DebitedMB",1000);
        t.assertTrue(SignedProcess.reconcile(observed,lot,remaining) && observed.getLong("UsedMB")==100
                && observed.getLong("InjectedMB")==1000,"Full bucket counted as one cycle's consumption");
        var used=observed.getCompound("Debit");
        var fluid=used.getAllKeys().stream().filter(s->s.startsWith("mB/")).findFirst().orElseThrow();
        t.assertTrue(used.getInt(fluid)==100,"Unspent tank contents charged to the recipe");
        var next=observed.copy();
        next.put("BeforeFeed",remaining);
        next.getCompound("Debit").remove(fluid);
        lot.putLong("DebitedMB",0);
        var after=new net.minecraft.nbt.ListTag();
        after.add(new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER,800)
                .writeToNBT(new net.minecraft.nbt.CompoundTag()));
        t.assertTrue(SignedProcess.reconcile(next,lot,after) && next.getCompound("Debit").equals(used),
                "Preloaded tank consumption missed");
        var invalid=note.copy();
        invalid.put("BeforeFeed",tanks);
        t.assertTrue(!SignedProcess.reconcile(invalid,lot,remaining),"Unverified injection accepted");
        book.remove(book.size()-1);
        observed.putInt("InputsSeen",2);
        t.assertTrue(SignedHistory.continuation(book,observed,next,10)<0
                && SignedHistory.continuation(book,observed,note,10)==0,
                "Earlier batches rewarded a different material quantity");
        water.putInt("mB",999);
        var mismatch=new net.minecraft.nbt.CompoundTag();
        SignedProcess.manifest(mismatch,lot,"target");
        t.assertTrue(mismatch.isEmpty(),"wrong fluid volume");
    }

    private static void open(FakePlayer p,AbstractContainerMenu menu) {
        p.containerMenu=menu;
        MinecraftForge.EVENT_BUS.post(new PlayerContainerEvent.Open(p,menu));
    }
    private static void close(FakePlayer p) {
        MinecraftForge.EVENT_BUS.post(new PlayerContainerEvent.Close(p,p.containerMenu));
        p.containerMenu=p.inventoryMenu;
    }
    private static String tell(FakePlayer p,BandData.Band b,String mode) {
        return FieldTeaching.command(p,b,new String[]{"教学",mode});
    }
    private static ItemStack item(String name,int n) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:"+name)),n);
    }
    static void check(GameTestHelper t,BlockPos at,Runnable release) { check(t,at,false,release); }

    private static void check(GameTestHelper t,BlockPos at,boolean extended,Runnable release) {
        var l=t.getLevel();
        for (var pos:BlockPos.betweenClosed(at.offset(-3,-1,-1),at.offset(3,-1,3))) {
            l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            for (int i=1;i<=4;i++) l.setBlockAndUpdate(pos.above(i),Blocks.AIR.defaultBlockState());
        }
        var b=new BandData.Band(UUID.randomUUID());
        var data=BandData.get(l);
        data.add(b);
        var p=new FakePlayer(l,new com.mojang.authlib.GameProfile(b.commander,"Tutor"));
        p.moveTo(at.south(2),180,0);
        var h=(HandEntity)EntityType.VILLAGER.create(l);
        var member=new BandData.Member("Worker",BandData.Profession.HAULER,BandData.TradeTheme.FIELD);
        data.addHand(b,h.getUUID(),member);
        h.moveTo(at.south(3),180,0);
        h.syncBand(b,member);
        h.setNoAi(true);
        l.addFreshEntity(h);
        b.workOrder.putUUID("First",h.getUUID());
        var sample=item("bronze_ingot",1);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,sample.copy());
        l.setBlockAndUpdate(at.west(),GTMachines.COMPRESSOR[1].defaultBlockState());
        l.setBlockAndUpdate(at.east(),GTMachines.ALLOY_SMELTER[1].defaultBlockState());
        l.setBlockAndUpdate(at.west(2),Blocks.BARREL.defaultBlockState());
        l.setBlockAndUpdate(at.east(2),Blocks.BARREL.defaultBlockState());
        String[] keys={"仓库","机器","机器2","交付箱"};
        int x=-2;
        for (String key:keys) {
            CrewOrders.bind(b.workOrder,key,l,at.offset(x,0,0),Direction.UP);
            b.workOrder.getCompound(key).putUUID("Issuer",b.commander);
            x+=x==-1?2:1;
        }
        var press=(SimpleTieredMachine)MetaMachine.getMachine(l,at.west());
        var mill=(SimpleTieredMachine)MetaMachine.getMachine(l,at.east());
        press.energyContainer.setEnergyStored(press.energyContainer.getEnergyCapacity());
        mill.energyContainer.setEnergyStored(mill.energyContainer.getEnergyCapacity());
        long[] battery={48000};
        t.onEachTick(()->{
            if (battery[0]>0) battery[0]-=press.energyContainer.changeEnergy(Math.min(32,battery[0]));
            if (battery[0]>0) battery[0]-=mill.energyContainer.changeEnergy(Math.min(32,battery[0]));
        });
        var stock=(Container)l.getBlockEntity(at.west(2));
        var sink=(Container)l.getBlockEntity(at.east(2));
        stock.setItem(0,item("copper_nugget",27));
        stock.setItem(1,item("tin_nugget",9));
        var bag=p.getInventory();
        // A shared machine may be claimed after opening an apparently empty
        // GUI. An empty input bus alone is no proof that a cycle is ours.
        tell(p,b,"观察");
        open(p,ChestMenu.threeRows(17,bag,stock));
        bag.setItem(1,stock.removeItem(0,27));
        close(p);
        open(p,new ModularUIContainer(new ModularUI(176,166,press,p),18));
        var receipt=new net.minecraft.nbt.CompoundTag();
        receipt.putUUID("Ticket",UUID.randomUUID());
        var be=l.getBlockEntity(at.west());
        be.getPersistentData().put("BandfolkLot",receipt);
        close(p);
        String conflict=tell(p,b,"预览");
        t.assertTrue(conflict.contains("工位已变化") && !WitnessGT.idle(l,b,"机器",press)
                && !h.getPersistentData().contains(ObservedLine.KEY),"Foreign lot accepted "+conflict);
        be.getPersistentData().remove("BandfolkLot");
        tell(p,b,"取消");
        stock.setItem(0,bag.removeItem(1,27));
        String start=tell(p,b,"观察");
        t.assertTrue(start.startsWith("从登记"),start);
        if (extended) {
            open(p,ChestMenu.threeRows(19,bag,sink));
            close(p);
        }
        open(p,ChestMenu.threeRows(20,bag,stock));
        if (!extended) bag.setItem(1,stock.removeItem(0,27));
        bag.setItem(2,stock.removeItem(1,9));
        close(p);
        String next=tell(p,b,"预览");
        t.assertTrue(next.startsWith("已核对 0 道"),next);
        var seq=t.startSequence();
        for (int i=0;i<5;i++) {
            int step=i;
            boolean tin=i==(extended?0:3);
            var machine=i==4?mill:press;
            String key=i==4?"机器2":"机器";
            seq.thenWaitUntil(()->t.assertTrue(WitnessGT.idle(l,b,key,machine),"unready "+step))
                .thenExecute(()->{
                    if (extended && step==1) {
                        open(p,new ModularUIContainer(new ModularUI(176,166,machine,p),41));
                        close(p);
                        open(p,ChestMenu.threeRows(42,bag,stock));
                        bag.setItem(1,stock.removeItem(0,27));
                        close(p);
                    }
                    open(p,new ModularUIContainer(new ModularUI(176,166,machine,p),21+step));
                    var input=bag.removeItem(step==4?3:tin?2:1,step==4?3:9);
                    t.assertTrue(!input.isEmpty() && machine.importItems.insertItem(0,input,false).isEmpty(),"rejected "+step);
                    if (step==4) t.assertTrue(machine.importItems.insertItem(1,bag.removeItem(4,1),false).isEmpty(),"rejected tin");
                }).thenWaitUntil(()->t.assertTrue(!machine.exportItems.getStackInSlot(0).isEmpty(),"cycle "+step
                        +" input="+machine.importItems.getStackInSlot(0)+" EU="+machine.energyContainer.getEnergyStored()
                        +" status="+machine.getRecipeLogic().getStatus()+" demo="+tell(p,b,"预览")))
                .thenExecute(()->{
                    var out=machine.exportItems.extractItem(0,64,false);
                    int slot=step==4?5:tin?4:3;
                    if (bag.getItem(slot).isEmpty()) bag.setItem(slot,out);
                    else {
                        t.assertTrue(bag.getItem(slot).is(out.getItem()),"mixed material");
                        bag.getItem(slot).grow(out.getCount());
                    }
                    close(p);
                    String preview=tell(p,b,"预览");
                    t.assertTrue(preview.startsWith("已核对 "+(step+1)+" 道"),"step "+step+" "+preview);
                });
        }
        seq.thenExecute(()->{
            open(p,ChestMenu.threeRows(28,bag,sink));
            sink.setItem(0,bag.removeItem(5,4));
            close(p);
            String answer=tell(p,b,"确认");
            t.assertTrue(answer.startsWith("已学会"),answer);
            t.assertTrue(stock.isEmpty() && sink.getItem(0).getCount()==4 && sink.getItem(0).is(sample.getItem()),"stock");
            for (int i=1;i<=5;i++) t.assertTrue(bag.getItem(i).isEmpty(),"extra "+i);
            var entries=h.getPersistentData().getList(ObservedLine.KEY,10).getCompound(0).getList("Operations",10);
            var join=entries.getCompound(4);
            String id=join.getString("Recipe");
            t.assertTrue(entries.size()==5 && join.getBoolean("Joined") && join.getBoolean("Linked"),"missing junction");
            t.assertTrue(ObservedLine.preference(h,b,"机器2",id)<0,"no use");
            var lead=item("lead_ingot",1);
            String variant=ProcessPlanner.candidates(l,press.getRecipeType(),lead).stream().map(r->FactoryGT.batch(r,lead,ItemStack.EMPTY))
                    .filter(r->r!=null && r.amount()==9 && r.input().test(item("lead_nugget",9)))
                    .map(FactoryGT.Batch::id).findFirst().orElse("");
            double prior=ObservedLine.preference(h,b,"机器",variant);
            t.assertTrue(!variant.isEmpty() && prior<0 && prior>ObservedLine.preference(h,b,"机器",entries.getCompound(0).getString("Recipe")),
                    "No discounted transfer to compatible lead operation "+variant);
            ObservedLine.result(h,b,"机器",variant,false);
            t.assertTrue(ObservedLine.preference(h,b,"机器",variant)==0
                    && ObservedLine.preference(h,b,"机器",entries.getCompound(0).getString("Recipe"))<0,"Unscoped counterexample");
            var upstream=b.workOrder.getCompound("机器");
            upstream.putUUID("Issuer",UUID.randomUUID());
            t.assertTrue(ObservedLine.preference(h,b,"机器2",id)==0,"used after revoke");
            upstream.putUUID("Issuer",b.commander);
            ObservedLine.result(h,b,"机器2",id,false);
            t.assertTrue(ObservedLine.preference(h,b,"机器2",id)==0,"ignored counterexample");
            ObservedLine.result(h,b,"机器2",id,true);
            t.assertTrue(ObservedLine.preference(h,b,"机器2",id)<0,"failed recovery");
            if (extended) Transfer170.prepare(t,at,h,b,variant,id);
            else System.out.println("OBSERVED160 steps="+entries.size()+" join="+id+" delivered=4 transfer="+variant+" revoke=true recovery=true");
        });
        if (extended) seq.thenExecuteAfter(2,()->Transfer170.select(t,at,h,b,"机器3"))
                .thenExecuteAfter(2,()->Transfer170.select(t,at,h,b,"机器"));
        seq.thenExecute(()->{
            h.discard();
            data.removeHand(b,h.getUUID());
            data.removeEmptyBand(b);
            release.run();
        }).thenSucceed();
    }
}
