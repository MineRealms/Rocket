package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.data.machine.*;
import com.gregtechceu.gtceu.data.recipe.*;
import com.gregtechceu.gtceu.data.material.*;
import com.gregtechceu.gtceu.data.item.*;
import com.gregtechceu.gtceu.data.block.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import static cn.minerealms.astracivilization.bandfolk.BandData.*;
import static cn.minerealms.astracivilization.bandfolk.CrewOrderTests.*;

/** A real GT line, not a mocked recipe or a timer that creates output. */
final class FactoryChecks {
    static void factory(GameTestHelper t,boolean moon,boolean flight) {
        factory(t,moon,flight,false);
    }

    static void factory(GameTestHelper t,boolean moon,boolean flight,boolean fallback) {
        factory(t,moon,flight,fallback,false);
    }

    static void factory(GameTestHelper t,boolean moon,boolean flight,boolean fallback,boolean cooperate) {
        factory(t,moon,flight,fallback,cooperate,false);
    }

    static void factory(GameTestHelper t,boolean moon,boolean flight,boolean fallback,boolean cooperate,boolean economy) {
        var level = t.getLevel();
        level.setDayTime(2000);
        var base = t.absolutePos(new BlockPos(2,1,3)).atY(230);
        var forced = new HashSet<ChunkPos>();
        for (var p:BlockPos.betweenClosed(base.offset(-3,-1,-4),base.offset(15,-1,4))) {
            var chunk = new ChunkPos(p);
            if (level.setChunkForced(chunk.x,chunk.z,true)) forced.add(chunk);
            level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
        }
        var data = BandData.get(level);
        var band = new Band(UUID.randomUUID());
        data.add(band);
        var book = band.workOrder;
        var wire = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:copper_single_wire")));
        var dest = box(level,band,"交付箱",base.west(),wire.copyWithCount(4));
        var store = box(level,band,"仓库",base.east(4),wire.copyWithCount(6));
        var raw = fallback ? box(level,band,"仓库2",base.east(3).north(2),ItemStack.EMPTY) : store;
        raw.setItem(1,new ItemStack(Items.COPPER_INGOT,cooperate?2:5));
        var bench=cooperate ? box(level,band,Workshop.BOX,base.east().south(2),ItemStack.EMPTY) : null;
        var helper=cooperate ? hand(level,band,base.east(2),Profession.WARDEN) : null;
        if (cooperate) {
            level.setBlockAndUpdate(base.east().south(3),Blocks.CRAFTING_TABLE.defaultBlockState());
            var furnace=base.south(2);
            level.setBlockAndUpdate(furnace,Blocks.FURNACE.defaultBlockState());
            CrewOrders.bind(book,WorkshopFurnace.KEY,level,furnace,Direction.UP);
            store.setItem(2,new ItemStack(Items.RAW_COPPER,3));
            store.setItem(3,new ItemStack(Items.COAL));
            var row=(CompoundTag)new ItemStack(Items.COPPER_INGOT).save(NeoCivilCompat.REGISTRIES);
            row.putString("Box","仓库");
            row.putInt("Min",2);
            var keep=new net.minecraft.nbt.CompoundTag();
            keep.put("S1",row);
            book.put("Keep",keep);
        }
        var counter=economy ? box(level,band,Demand.MARKET,base.east(2).south(2),FactoryGT.tape().copyWithCount(2)) : null;
        if (economy) {
            box(level,band,Workshop.BOX,base.east().south(2),new ItemStack(Items.EMERALD,2));
            Demand.configure(band,band.commander,new String[]{"采购","2","1"},FactoryGT.tape());
            store.setItem(2,new ItemStack(Items.TORCH,3));
        }
        var primary = box(level,band,"工具箱",base.east(6).north(2),ItemStack.EMPTY);
        var tools = fallback ? box(level,band,"备件箱",base.east(7).south(3),ItemStack.EMPTY) : primary;
        if (fallback) {
            var stock=new ItemStack(Items.COPPER_INGOT);
            box(level,band,"原料箱",base.east(7).north(2),stock.copy());
            var limit=(CompoundTag)stock.save(NeoCivilCompat.REGISTRIES);
            limit.putString("Box","原料箱");
            limit.putInt("Min",1);
            var keep=new net.minecraft.nbt.CompoundTag();
            keep.put("S1",limit);
            book.put("Keep",keep);
        }
        var station = base.east(8);
        var hatch = base.east(6).south(2);
        level.setBlockAndUpdate(station,GTMachines.WIREMILL[1].defaultBlockState());
        var mill = (SimpleTieredMachine)MetaMachine.getMachine(level,station);
        mill.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.circuit(1).getItems()[0].copy());
        mill.energyContainer.setEnergyStored(30000);
        level.setBlockAndUpdate(hatch,GTMachines.MAINTENANCE_HATCH.defaultBlockState());
        var repair = (IMaintenanceMachine)MetaMachine.getMachine(level,hatch);
        repair.setMaintenanceProblems(IMaintenanceMachine.NO_PROBLEMS);
        CrewOrders.bind(book,"机器",level,station,Direction.UP);
        CrewOrders.bind(book,"维护仓",level,hatch,Direction.UP);
        var h=hand(level,band,base,Profession.FARMHAND);
        var b=moon ? hand(level,band,base.north(),Profession.TRADER) : null;
        if (moon) {
            CrewOrders.bind(book,"集合点",level,base.south(2),Direction.UP);
            level.setBlockAndUpdate(base.south(2),Blocks.GOLD_BLOCK.defaultBlockState());
            var pump = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:lv_electric_pump")));
            if (pump.isEmpty()) pump = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:electric_pump_lv")));
            t.assertTrue(!pump.isEmpty(),"GT pump missing");
            box(level,band,"备件箱",base.north(3),pump.copyWithCount(2));
            book.putBoolean("KeepPump",true);
            var list = new net.minecraft.nbt.CompoundTag();
            var row=(CompoundTag)pump.save(NeoCivilCompat.REGISTRIES);
            row.putString("Box","备件箱");row.putInt("Amount",1);list.put("S1",row);
            if (flight) {
                if (!economy) tools.setItem(1,new ItemStack(Items.WATER_BUCKET));
                tools.setItem(2,new ItemStack(Items.IRON_PICKAXE));
                var fluid = (CompoundTag)new ItemStack(economy ? Items.TORCH : Items.WATER_BUCKET).save(NeoCivilCompat.REGISTRIES);
                fluid.putString("Box","工具箱");fluid.putInt("Amount",1);list.put("S2",fluid);
                var kit = (CompoundTag)new ItemStack(Items.IRON_PICKAXE).save(NeoCivilCompat.REGISTRIES);
                kit.putString("Box","工具箱");kit.putInt("Amount",1);list.put("S3",kit);
            }
            book.put("Supplies",list);
        }
        if (flight) {
            book.remove("KeepPump");
            book.putUUID("First",h.getUUID());
            book.putUUID("Second",b.getUUID());
            var issuer = new net.neoforged.neoforge.common.util.FakePlayer(level,new com.mojang.authlib.GameProfile(band.commander,"Dispatcher"));
            issuer.moveTo(base,0,0);
            issuer.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,wire.copy());
            level.getServer().getCommands().performPrefixedCommand(issuer.createCommandSourceStack(),
                    "ia crew 月球需要 16 根指定规格的铜线和一套维修工具。缺的铜线去工厂做，带两名伙计送过去，检查基地设备，修好后把剩余物资放进基地仓库。地面维修箱里的最后一个备用泵要留下。");
            t.assertTrue(book.getBoolean("KeepPump") && book.getCompound("Job").getBoolean("Moon")
                    && book.getCompound("Job").getInt("Count")==16,"Dispatch or reserve not recognized");
        } else CrewOrders.start(band,band.commander,h,b,wire,16);
        var job = book.getCompound("Job");
        long[] events={0,0,0,0};
        t.onEachTick(()->{
            int sent=job.getInt("Batches");
            if (sent==1 && events[0]==0) {
                events[0]=level.getGameTime();
                repair.setMaintenanceProblems(IMaintenanceMachine.ALL_PROBLEMS);
                mill.energyContainer.setEnergyStored(0);
            }
            if (events[0]>0 && events[1]==0 && job.getCompound("A").getString("Message").contains("缺格雷胶带")) {
                events[1]=level.getGameTime();
                if (!economy) tools.setItem(0,FactoryGT.tape().copyWithCount(2));
            }
            if (events[1]>0 && !repair.hasMaintenanceProblems() && job.getBoolean("Checked") && events[2]==0) {
                events[2]=level.getGameTime();
                mill.energyContainer.setEnergyStored(30000);
            }
            if (events[3]==0 && sent==2) {
                var saved = new net.minecraft.nbt.CompoundTag();
                h.jobs.save(saved); h.jobs.load(saved);
                var restored = BandData.load(data.save(NeoCivilCompat.REGISTRIES)).owned(band.commander);
                t.assertTrue(restored.workOrder.getCompound("Job").getInt("Pending")==2,"Pending job missing on reload");
                events[3]=level.getGameTime();
            }
        });
        MoonOrderCheck[] trip={null};
        t.succeedWhen(()->{
            if (trip[0]!=null) {
                t.assertTrue(trip[0].update(),"Trip pending "+CrewOrders.summary(book));
                for(var worker:List.of(h,b)) data.removeHand(band,worker.getUUID());
                data.removeEmptyBand(band);
                for (var chunk:forced) level.setChunkForced(chunk.x,chunk.z,false);
                return;
            }
            t.assertTrue(moon?job.getString("Stage").equals("集合"):!job.getBoolean("Active"),
                    "Pending " + CrewOrders.summary(book)+" ticks "+Arrays.toString(events)+" mill="+mill.recipeLogic.getStatus()
                            +" fault="+repair.getMaintenanceProblems()+" in="+mill.importItems.getStackInSlot(0)+" out="+mill.exportItems.getStackInSlot(0));
            t.assertTrue(Arrays.stream(events).allMatch(x->x>0) && dest.countItem(wire.getItem())==(moon?0:16)
                    && raw.countItem(Items.COPPER_INGOT)==2 && store.countItem(wire.getItem())==0
                    && (!fallback || primary.isEmpty() && ((Container)level.getBlockEntity(base.east(7).north(2)))
                            .countItem(Items.COPPER_INGOT)==1)
                    && (economy ? counter.countItem(FactoryGT.tape().getItem())==1 && counter.countItem(Items.EMERALD)==2
                    && job.getInt("Spent")==2 && store.countItem(Items.TORCH)==2
                    : tools.countItem(FactoryGT.tape().getItem())==1) && job.getInt("TapeUsed")==1
                    && job.getInt("Cycles")==3 && job.getInt("Batches")==3 && !repair.hasMaintenanceProblems(),
                    "Ledger mismatch "+CrewOrders.summary(book)+" events="+Arrays.toString(events));
            if (cooperate) {
                t.assertTrue(job.getInt("Crafted")==3 && job.getInt("Hauled")==4 && job.getInt("Assists")>=2
                        && job.getInt("Fuel")==1 && store.countItem(Items.RAW_COPPER)==0 && store.countItem(Items.COAL)==0
                        && bench.isEmpty() && ((Container)level.getBlockEntity(base.south(2))).isEmpty()
                        && helper.jobs.freight.isEmpty(),"Incorrect workshop transfer "+CrewOrders.summary(book));
                data.removeHand(band,helper.getUUID());
                helper.discard();
            }
            if (moon) t.assertTrue(h.jobs.freight.countItem(wire.getItem())==16
                    && h.jobs.freight.getItem(1).getCount()+b.jobs.freight.getItem(1).getCount()==1
                    && ((Container)level.getBlockEntity(base.north(3))).getItem(0).getCount()==1,
                    "Wrong manifest");
            com.mojang.logging.LogUtils.getLogger().info("ORDER_FACTORY_OK moon={} copper=3 wire=16 tape=1 events={}",moon,Arrays.toString(events));
            if (flight) {
                try { trip[0]=new MoonOrderCheck(t,band,h,b,base,wire,economy); }
                catch (ReflectiveOperationException ex) { throw new IllegalStateException(ex); }
                t.assertTrue(false,"Waiting on lunar delivery");
            }
            for(var worker:moon?List.of(h,b):List.of(h)){data.removeHand(band,worker.getUUID());worker.discard();}
            data.removeEmptyBand(band);
            for(var chunk:forced)level.setChunkForced(chunk.x,chunk.z,false);
            t.succeed();
        });
    }
    static void buffers(GameTestHelper t) {
        var level=t.getLevel();
        var base=t.absolutePos(BlockPos.ZERO).atY(246);
        var band=new Band(UUID.randomUUID());
        var data=BandData.get(level);
        data.add(band);
        var forced=new HashSet<ChunkPos>();
        for (var p:BlockPos.betweenClosed(base.offset(-4,-1,-4),base.offset(12,-1,4))) {
            var chunk=new ChunkPos(p);
            if(level.setChunkForced(chunk.x,chunk.z,true))forced.add(chunk);
            level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
        }
        var worker=hand(level,band,base,Profession.TRADER);
        var sample=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:copper_single_wire")));
        var source=box(level,band,"仓库",base.north(2),new ItemStack(Items.COPPER_INGOT,3));
        var dest=box(level,band,"交付箱",base.west(),sample.copy());
        var spare=box(level,band,"成品仓",base.east(4).north(2),ItemStack.EMPTY);
        var in=box(level,band,"输入箱",base.east(6).south(2),ItemStack.EMPTY);
        var out=box(level,band,"输出箱",base.east(6).north(2),ItemStack.EMPTY);
        var p=base.east(7);
        level.setBlockAndUpdate(p,GTMachines.WIREMILL[1].defaultBlockState());
        var mill=(SimpleTieredMachine)MetaMachine.getMachine(level,p);
        mill.energyContainer.setEnergyStored(30000);
        mill.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.circuit(2).getItems()[0].copy());
        mill.exportItems.setStackInSlot(0,new ItemStack(Items.IRON_NUGGET,64));
        CrewOrders.bind(band.workOrder,"机器",level,p,mill.getOutputFacingItems());
        var player=new net.neoforged.neoforge.common.util.FakePlayer(level,new com.mojang.authlib.GameProfile(band.commander,"FactoryOwner"));
        player.moveTo(base.south(),0,0);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,sample.copy());
        level.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(),
                "ia crew 把交付箱里的这种铜线补到 4 根。缺的去拉丝机做，机器停了就去检查，能修就修。月球维修箱里的备件留着。");
        var job=band.workOrder.getCompound("Job");
        t.assertTrue(job.getBoolean("Active") && !job.getBoolean("Moon"),"Wrong order parsed");
        int[] transfer={0,0,0};
        t.onEachTick(()->{
            if (transfer[2]==0 && job.getCompound("A").getString("Message").contains("电路")) {
                t.assertTrue(source.countItem(Items.COPPER_INGOT)==3,"Mismatched circuit consumed feed");
                mill.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.circuit(1).getItems()[0].copy());
                transfer[2]++;
            }
            // Test-owned conveyor. NPCs may use the configured buffers only.
            var input=FactoryGT.port(level,p,Direction.UP);
            if (!in.isEmpty() && net.neoforged.neoforge.items.ItemHandlerHelper.insertItem(input,in.getItem(0).copy(),true).isEmpty()) {
                net.neoforged.neoforge.items.ItemHandlerHelper.insertItem(input,in.removeItem(0,1),false);
                transfer[0]++;
            }
            var output=FactoryGT.port(level,p,mill.getOutputFacingItems());
            for(int i=0;i<output.getSlots();i++) {
                var next=output.extractItem(i,64,true);
                if (!next.is(sample.getItem())) continue;
                transfer[1]+=next.getCount();
                HandJobs.insert(out,output.extractItem(i,64,false));
            }
        });
        t.succeedWhen(()->{
            t.assertTrue(!job.getBoolean("Active") && transfer[0]==2 && transfer[1]==4 && transfer[2]==1
                    && dest.countItem(sample.getItem())==4 && spare.countItem(sample.getItem())==1
                    && spare.countItem(Items.IRON_NUGGET)==64 && source.countItem(Items.COPPER_INGOT)==1,
                    "Buffers "+Arrays.toString(transfer)+" "+CrewOrders.summary(band.workOrder));
            data.removeHand(band,worker.getUUID());worker.discard();data.removeEmptyBand(band);
            for(var chunk:forced)level.setChunkForced(chunk.x,chunk.z,false);
        });
    }

    static void simpleMachines(GameTestHelper t) {
        var level=t.getLevel();
        var base=t.absolutePos(BlockPos.ZERO).atY(254);
        var forced=new HashSet<ChunkPos>();
        var data=BandData.get(level);
        var teams=new ArrayList<Band>();
        var workers=new ArrayList<HandEntity>();
        var results=new ArrayList<Container>();
        var samples=new ArrayList<ItemStack>();
        var inputs=new ArrayList<Container>();
        var ids=new ArrayList<String>();
        for(int n=0;n<2;n++) {
            var p=base.south(n*10);
            for (var pos:BlockPos.betweenClosed(p.offset(-3,-1,-3),p.offset(6,-1,3))) {
                var chunk=new ChunkPos(pos);
                if(level.setChunkForced(chunk.x,chunk.z,true))forced.add(chunk);
                level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            }
            var team=new Band(UUID.randomUUID());
            data.add(team);
            teams.add(team);
            var worker=hand(level,team,p,Profession.WARDEN);
            workers.add(worker);
            var device=p.east(3);
            level.setBlockAndUpdate(device,(n==0?GTMachines.BENDER:GTMachines.COMPRESSOR)[1].defaultBlockState());
            var machine=(SimpleTieredMachine)MetaMachine.getMachine(level,device);
            machine.energyContainer.setEnergyStored(30000);
            if(n==0)machine.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.circuit(1).getItems()[0].copy());
            CrewOrders.bind(team.workOrder,"机器",level,device,Direction.UP);
            var target=n==0?new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:copper_plate"))):new ItemStack(Items.REDSTONE_BLOCK);
            var batch=FactoryGT.line(level,device,Direction.UP,target).batch();
            t.assertTrue(batch!=null,"No LV recipe for "+target);
            var source=batch.input().getItems()[0].copyWithCount(batch.amount());
            inputs.add(box(level,team,"仓库",p.north(2),source));
            results.add(box(level,team,"交付箱",p.south(2),ItemStack.EMPTY));
            ids.add(batch.id());
            samples.add(target.copyWithCount(batch.produced()));
            CrewOrders.start(team,team.commander,worker,null,target,batch.produced());
        }
        t.succeedWhen(()->{
            for(int n=0;n<2;n++){
                var team=teams.get(n);
                var sample=samples.get(n);
                t.assertTrue(team.workOrder.getCompound("Job").getInt("Cycles")==1 && inputs.get(n).isEmpty()
                        && results.get(n).countItem(sample.getItem())==sample.getCount(),ids.get(n)+" "+CrewOrders.summary(team.workOrder));
            }
            com.mojang.logging.LogUtils.getLogger().info("ORDER_SIMPLE_OK recipes={}",ids);
            for(int n=0;n<2;n++){
                var team=teams.get(n);
                var worker=workers.get(n);
                data.removeHand(team,worker.getUUID());worker.discard();data.removeEmptyBand(team);
            }
            for(var chunk:forced)level.setChunkForced(chunk.x,chunk.z,false);
        });
    }

    static void civic(GameTestHelper t) {
        var level=t.getLevel();
        var p=t.absolutePos(new BlockPos(5,1,5)).atY(262);
        var chunk=new ChunkPos(p);
        boolean forced=level.setChunkForced(chunk.x,chunk.z,true);
        level.setBlockAndUpdate(p,GTMachines.MAINTENANCE_HATCH.defaultBlockState());
        var hatch=(IMaintenanceMachine)MetaMachine.getMachine(level,p);
        hatch.setMaintenanceProblems(IMaintenanceMachine.ALL_PROBLEMS);
        var owner=UUID.randomUUID();
        var home=VillageTerritories.get(level).register(p.asLong(),Set.copyOf(List.of(ChunkPos.asLong(p),ChunkPos.asLong(p.west()))));
        home.lord=UUID.randomUUID();home.permits.add(owner);home.publicHatch=p;home.hatchOwner=owner;
        var resident=(HandEntity)EntityType.VILLAGER.create(level);
        resident.setHomeVillage(home.id);
        resident.moveTo(p.west(),0,0);
        resident.tickCount=40-Math.floorMod(resident.getId(),40);
        t.assertTrue(!WorkshopCare.tick(level,resident) && hatch.hasMaintenanceProblems(),"Repaired without a donation");
        resident.getInventory().setItem(0,FactoryGT.tape());
        t.assertTrue(WorkshopCare.tick(level,resident) && resident.getInventory().isEmpty(),"Did not use public supplies");
        t.succeedWhen(()->{
            t.assertTrue(!hatch.hasMaintenanceProblems(),"GT did not consume tape");
            if(forced) level.setChunkForced(chunk.x,chunk.z,false);
        });
    }
}
