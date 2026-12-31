package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.recipe.kind.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

final class CommissionChecks {
    private CommissionChecks() {}

    static void blueprint(GameTestHelper t) {
        var level=t.getLevel();
        WetDesignGT.Design design=null;
        for (var holder:level.getRecipeManager().getAllRecipesFor(GTRecipeTypes.CHEMICAL_RECIPES)) {
            var recipe=holder.value();
            try {
                var next=WetDesignGT.design(level,ItemStack.EMPTY,new String[]{"工艺",recipe.id.toString(),"MV"});
                if (next.sheet().feeds().size()==2 && !next.sheet().drains().isEmpty() && next.problem().isEmpty()) {
                    design=next;break;
                }
            } catch (IllegalArgumentException ignored) { /* only ordinary MV routes */ }
        }
        t.assertTrue(design!=null,"Missing two-fluid GT chemistry");
        var sheet=design.sheet();
        var plan=design.plan();
        t.assertTrue(plan.cells().stream().filter(c->c.block()==GTMachines.STAINLESS_STEEL_DRUM.getBlock()).count()
                ==sheet.feeds().size()+sheet.drains().size(),"Mixed fluids in one tank");
        t.assertTrue(plan.cells().stream().map(LinePlan.Cell::pos).distinct().count()==plan.cells().size()
                && plan.cells().stream().filter(c->c.block()==Blocks.BARREL).count()==3,"Buffers overlap");
        t.assertTrue(plan.cells().get(0).block()==GTMachines.CHEMICAL_REACTOR[2].getBlock()
                && !plan.cells().get(0).auto() && plan.cells().get(1).links(Direction.SOUTH),"Wrong machine or unmanaged feed");
        var copy=LinePlan.read(plan.save());
        for (int i=0;i<4;i++) copy=copy.transform(BlockPos.ZERO,Rotation.CLOCKWISE_90);
        t.assertTrue(copy.equals(plan),"Changed on NBT reload");
        var under=WetDesignGT.design(level,ItemStack.EMPTY,new String[]{"工艺",sheet.recipe().id.toString(),"MV","0"});
        t.assertTrue(!under.problem().isEmpty() && under.headroom()<0 && design.headroom()==128-design.load()-design.loss(),
                "Power budget bypass");
        com.mojang.logging.LogUtils.getLogger().info("COMMISSION_BLUEPRINT_OK recipe={} feeds=2 drains={} loss={} spare={}",
                sheet.recipe().id,sheet.drains().size(),design.loss(),design.headroom());
        t.succeed();
    }

    private static GTRecipe recipe(ServerLevel level,boolean fluid) {
        if (fluid) return level.getRecipeManager().getAllRecipesFor(GTRecipeTypes.EXTRACTOR_RECIPES).stream()
                .map(net.minecraft.world.item.crafting.RecipeHolder::value)
                .filter(r->r.id.getPath().equals("extractor/snow_block_extraction")).findFirst().orElseThrow();
        var goal=LineDesignGT.product("gtceu:purified_tin_ore",ItemStack.EMPTY);
        var ore=LineDesignGT.product("gtceu:crushed_tin_ore",ItemStack.EMPTY);
        for (var r:ProcessPlanner.candidates(level,GTRecipeTypes.ORE_WASHER_RECIPES,goal)) {
            var sheet=WetDesignGT.describe(r);
            if (sheet.circuit()==1 && sheet.solids().stream().anyMatch(stack->CrewOrder.same(stack,ore))
                    && sheet.feeds().size()==1 && sheet.feeds().get(0).getFluid()==Fluids.WATER) return r;
        }
        throw new IllegalStateException("No tin washer recipe");
    }

    static void reaction(GameTestHelper t) {
        var level=t.getLevel();
        var base=t.absolutePos(new BlockPos(2,0,2)).atY(202);
        var chunks=new HashSet<ChunkPos>();
        for (var at:BlockPos.betweenClosed(base.offset(-6,-1,-5),base.offset(6,-1,6))) {
            var chunk=new ChunkPos(at);
            if (level.setChunkForced(chunk.x,chunk.z,true)) chunks.add(chunk);
            level.setBlockAndUpdate(at,Blocks.STONE.defaultBlockState());
            for (int y=1;y<=4;y++) level.setBlockAndUpdate(at.above(y),Blocks.AIR.defaultBlockState());
        }
        var band=new BandData.Band(UUID.randomUUID());
        var book=band.workOrder;
        var data=BandData.get(level);
        data.add(band);
        var hand=CrewOrderTests.hand(level,band,base.south(2),BandData.Profession.FARMHAND);
        var player=new FakePlayer(level,new GameProfile(band.commander,"ReactorPlanner"));
        level.addNewPlayer(player);
        player.moveTo(base.south(4),180,0);
        String id="gtceu:chemical_reactor/methyl_acetate";
        var design=WetDesignGT.design(level,ItemStack.EMPTY,new String[]{"工艺",id,"MV"});
        var sheet=design.sheet();
        var plan=design.plan().transform(base,Rotation.NONE);
        t.assertTrue(sheet.feeds().size()==2 && sheet.drains().size()==2 && design.problem().isEmpty(),sheet.notes());
        var supply=CrewOrderTests.box(level,band,LineOrders.BOX,base.west(4).south(2),ItemStack.EMPTY);
        int slot=0;
        for (var e:LineOrders.bill(plan).entrySet()) supply.setItem(slot++,new ItemStack(e.getKey(),e.getValue()));
        book.putUUID("First",hand.getUUID());
        LineOrders.start(band,band.commander,hand,plan);
        var machine=base;
        var stock=base.west(2);
        var drum=base.east(2).north();
        var main=sheet.drains().stream().filter(f->f.getFluid()!=Fluids.WATER).findFirst().orElseThrow();
        var inferred=WetDesignGT.design(level,FluidUtil.getFilledBucket(main),new String[]{"工艺","手持","MV"});
        t.assertTrue(inferred.sheet().drains().stream().anyMatch(main::isFluidEqual) && inferred.plan()!=null,
                "Liquid sample did not yield a matching station");
        boolean[] running={false};
        t.onEachTick(()->{
            var job=book.getCompound("Job");
            if (!running[0] && job.getBoolean("Active")) return;
            var reactor=(SimpleTieredMachine)MetaMachine.getMachine(level,machine);
            reactor.energyContainer.changeEnergy(128);
            if (running[0]) return;
            t.assertTrue(supply.isEmpty() && hand.jobs.freight.isEmpty() && plan.cells().stream().allMatch(c->LineGT.matches(level,c)),
                    "Construction or material mismatch");
            CrewOrders.bind(book,"仓库",level,stock,Direction.UP);
            CrewOrders.bind(book,"流体交付罐",level,drum,Direction.UP);
            CrewOrders.bind(book,"机器",level,machine,Direction.UP);
            var warehouse=(Container)level.getBlockEntity(stock);
            for (int i=0;i<2;i++) {
                var bucket=FluidUtil.getFilledBucket(sheet.feeds().get(i));
                t.assertTrue(!bucket.isEmpty(),"Missing GT bucket "+sheet.feeds().get(i));
                warehouse.setItem(i,bucket);
            }
            warehouse.setItem(2,new ItemStack(Items.BUCKET,2));
            player.setItemInHand(InteractionHand.MAIN_HAND,FluidUtil.getFilledBucket(main));
            String result=CommissionGT.command(player,band,new String[]{"试车","机器",id,"流体","回流"});
            t.assertTrue(book.getCompound("Job").contains("Trial"),result);
            running[0]=true;
        });
        t.succeedWhen(()->{
            var job=book.getCompound("Job");
            t.assertTrue(running[0] && !job.getBoolean("Active"),running[0]?CommissionGT.report(job)+" "+job.getCompound("Industrial"):CrewOrders.summary(book));
            var test=job.getCompound("Trial");
            var warehouse=(Container)level.getBlockEntity(stock);
            var tank=FluidUtil.getFluidHandler(level,drum,Direction.UP).orElseThrow(IllegalStateException::new);
            t.assertTrue(test.getBoolean("Verified") && job.getInt("Cycles")==1 && job.getLong("LiquidIn")==2000
                    && job.getInt("DeliveredMB")==1000 && test.getInt("Returned")==1000
                    && tank.getFluidInTank(0).isFluidEqual(main) && tank.getFluidInTank(0).getAmount()==1000
                    && CrewOrder.count(warehouse,new ItemStack(Items.BUCKET))==3
                    && CrewOrder.count(warehouse,new ItemStack(Items.WATER_BUCKET))==1
                    && hand.jobs.freight.isEmpty(),book.getString("TrialReceipt")+" stock="+warehouse);
            var pipeBlock=net.minecraft.core.registries.BuiltInRegistries.BLOCK.stream()
                    .filter(b->b instanceof com.gregtechceu.gtceu.common.block.FluidPipeBlock).findFirst().orElseThrow();
            var point=machine.east();
            level.setBlockAndUpdate(point,pipeBlock.defaultBlockState());
            var pipe=(com.gregtechceu.gtceu.common.blockentity.FluidPipeBlockEntity)level.getBlockEntity(point);
            pipe.setConnection(Direction.WEST,true,false);
            pipe.setBlocked(Direction.WEST,true);
            var w=new CrewOrder(level,hand,band);
            var port=IndustryPort.open(w,"机器");
            var teach=FieldTeaching.command(player,band,new String[]{"教学","试车"});
            t.assertTrue(teach.startsWith("已学会") && MethodTrial.preference(w,port,id)<0,teach);
            t.assertTrue(!FieldTeaching.command(player,band,new String[]{"教学","试车"}).startsWith("已学会"),
                    "Duplicate teaching credit");
            var audit=CommissionGT.inspect(w,port,sheet);
            t.assertTrue(audit.contains("流体管封闭 "+point.toShortString()) && pipe.isBlocked(Direction.WEST),
                    "Inspection missed or changed the sealed GT pipe "+audit);
            pipe.setBlocked(Direction.WEST,false);
            t.assertTrue(!CommissionGT.inspect(w,port,sheet).contains("流体管封闭"),"Stale blockage");
            com.mojang.logging.LogUtils.getLogger().info("COMMISSION_REACTOR_OK built={} feed=2000 tank=1000 return=1000 blockedPipe=1 receipt={}",
                    plan.cells().size(),book.getString("TrialReceipt"));
            data.removeHand(band,hand.getUUID());
            hand.discard();
            data.removeEmptyBand(band);
            level.removePlayerImmediately(player,net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
            for (var chunk:chunks) level.setChunkForced(chunk.x,chunk.z,false);
        });
    }

    static void run(GameTestHelper t,boolean fluid) {
        run(t,fluid,false);
    }

    static void run(GameTestHelper t,boolean fluid,boolean simultaneous) {
        var level=t.getLevel();
        var base=t.absolutePos(new BlockPos(2,0,2)).atY(simultaneous?232:fluid?214:208);
        var chunks=new HashSet<ChunkPos>();
        for (var at:BlockPos.betweenClosed(base.offset(-5,-1,-5),base.offset(5,-1,5))) {
            var chunk=new ChunkPos(at);
            if (level.setChunkForced(chunk.x,chunk.z,true)) chunks.add(chunk);
            level.setBlockAndUpdate(at,Blocks.STONE.defaultBlockState());
            for (int y=1;y<=4;y++) level.setBlockAndUpdate(at.above(y),Blocks.AIR.defaultBlockState());
        }
        var band=new BandData.Band(UUID.randomUUID());
        var book=band.workOrder;
        var data=BandData.get(level);
        data.add(band);
        var hand=CrewOrderTests.hand(level,band,base.south(),BandData.Profession.FARMHAND);
        var recipe=recipe(level,fluid);
        var sheet=WetDesignGT.describe(recipe);
        var product=fluid?new ItemStack(Items.WATER_BUCKET):LineDesignGT.product("gtceu:purified_tin_ore",ItemStack.EMPTY);
        var feed=sheet.solids().get(0).copy();
        var stock=CrewOrderTests.box(level,band,"仓库",base.west(2),feed.copy());
        stock.setItem(1,new ItemStack(fluid?Items.BUCKET:Items.WATER_BUCKET));
        var dest=CrewOrderTests.box(level,band,"交付箱",base.east(2),product.copyWithCount(3));
        var side=CrewOrderTests.box(level,band,"成品仓",base.north(2),ItemStack.EMPTY);
        if (!fluid) {
            stock.setItem(2,product.copyWithCount(2));
            for (int i=0;i<side.getContainerSize();i++) side.setItem(i,new ItemStack(Items.DIRT,64));
        }
        var drum=base.east(2).south(2);
        level.setBlockAndUpdate(drum,GTMachines.BRONZE_DRUM.defaultBlockState());
        CrewOrders.bind(book,"流体交付罐",level,drum,Direction.UP);
        var tank=FluidUtil.getFluidHandler(level,drum,Direction.UP).orElseThrow(IllegalStateException::new);
        t.assertTrue(tank.fill(new FluidStack(Fluids.WATER,250),IFluidHandler.FluidAction.EXECUTE)==250,"No initial water");
        level.setBlockAndUpdate(base,(fluid?GTMachines.EXTRACTOR:GTMachines.ORE_WASHER)[1].defaultBlockState());
        var machine=(SimpleTieredMachine)MetaMachine.getMachine(level,base);
        var eu=machine.energyContainer;
        eu.setEnergyStored(eu.getEnergyCapacity());
        if (!fluid) machine.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.circuit(1).getItems()[0].copy());
        CrewOrders.bind(book,"机器",level,base,Direction.UP);
        var player=new FakePlayer(level,new GameProfile(band.commander,"Foreman"));
        player.moveTo(base.south(3),180,0);
        player.setItemInHand(InteractionHand.MAIN_HAND,product.copy());
        book.putUUID("First",hand.getUUID());
        var audit=CommissionGT.command(player,band,new String[]{"联检","机器",recipe.id.toString()});
        t.assertTrue(audit.contains("预检通过") && !book.contains("Job"),"Unexpected dispatch "+audit);
        var failures=simultaneous?new FaultRig(t,player,band,base,machine):null;
        String order="试车 机器 "+recipe.id+(fluid?" 流体":"")+(simultaneous?" 核管":"");
        var answer=CommissionGT.command(player,band,order.split(" "));
        t.assertTrue(book.getCompound("Job").contains("Trial"),answer);
        boolean[] blocked={false},outage={false},saved={false},interrupted={false};
        long[] cutUntil={0};
        t.onEachTick(()->{
            var job=book.getCompound("Job");
            var lot=job.getCompound("Industrial").getCompound("Lot");
            var alert=job.getCompound("A").getString("LastAlert");
            if (simultaneous) {
                if (failures.step(job,side)) { blocked[0]=true;outage[0]=true; }
                else t.assertTrue(!lot.hasUUID("Ticket") && hand.jobs.freight.isEmpty() && CrewOrder.count(stock,feed)==feed.getCount(),
                        "Deducted goods before checking the remaining fault");
            } else if (!blocked[0] && !fluid && alert.contains("副产物缓冲不足")) {
                t.assertTrue(!lot.hasUUID("Ticket") && hand.jobs.freight.isEmpty() && CrewOrder.count(stock,feed)==feed.getCount(),
                        "Premature withdrawal");
                blocked[0]=true;
                side.clearContent();
                eu.setEnergyStored(0);
            } else if (blocked[0] && !outage[0] && alert.contains("电源")) {
                t.assertTrue(!lot.hasUUID("Ticket") && CrewOrder.count(stock,feed)==feed.getCount(),"Unpowered submission");
                outage[0]=true;
                eu.setEnergyStored(eu.getEnergyCapacity());
            }
            if (!fluid && outage[0]) {
                // One initial LV buffer cannot sustain the whole washing cycle.
                // Interrupt the real run as well, then restore a 32 EU/t external feed.
                if (!interrupted[0] && lot.getBoolean("Sent") && machine.getRecipeLogic().getProgress()>1) {
                    interrupted[0]=true;
                    cutUntil[0]=t.getTick()+70;
                    eu.setEnergyStored(0);
                }
                if (t.getTick()>=cutUntil[0]) eu.changeEnergy(32);
            }
            if (!saved[0] && lot.getBoolean("Sent")) {
                var copy=BandData.load(data.save(NeoCivilCompat.REGISTRIES)).owned(band.commander).workOrder.getCompound("Job");
                t.assertTrue(job.equals(copy),"Trial did not round-trip");
                book.put("Job",copy.copy());
                saved[0]=true;
            }
        });
        t.succeedWhen(()->{
            var job=book.getCompound("Job");
            var trial=job.getCompound("Trial");
            t.assertTrue(!job.getBoolean("Active"),CommissionGT.report(job)+" "+job.getCompound("Industrial"));
            t.assertTrue(trial.getBoolean("Verified") && saved[0] && job.getInt("Cycles")==1 && trial.hasUUID("Ticket")
                    && hand.jobs.freight.isEmpty() && CrewOrder.count(stock,feed)==0
                    && CrewOrder.count(stock,new ItemStack(Items.BUCKET))==1,book.getString("TrialReceipt"));
            if (fluid) t.assertTrue(tank.getFluidInTank(0).getAmount()==1250 && job.getInt("DeliveredMB")==1000,
                    "Expected 250+1000 mB");
            else {
                int iron=CrewOrder.count(side,LineDesignGT.product("gtceu:iron_dust",ItemStack.EMPTY));
                t.assertTrue(blocked[0] && outage[0] && interrupted[0] && CrewOrder.count(dest,product)==4 && CrewOrder.count(stock,product)==2
                        && CrewOrder.count(side,LineDesignGT.product("gtceu:stone_dust",ItemStack.EMPTY))==1
                        && trial.getList("ActualSide",10).size()==iron+1 && job.getInt("TrialStored")==1,
                        "Receipt including chance output did not match stock "+book.getString("TrialReceipt"));
            }
            if (simultaneous) failures.verify(job);
            com.mojang.logging.LogUtils.getLogger().info("COMMISSION_TRIAL_OK fluid={} saved={} bufferFull={} outage={} midCycle={} receipt={}",
                    fluid,saved[0],blocked[0],outage[0],interrupted[0],book.getString("TrialReceipt"));
            data.removeHand(band,hand.getUUID());
            hand.discard();
            data.removeEmptyBand(band);
            for (var chunk:chunks) level.setChunkForced(chunk.x,chunk.z,false);
        });
    }
}
