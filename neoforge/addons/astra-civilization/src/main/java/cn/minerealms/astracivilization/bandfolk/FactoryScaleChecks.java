package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.data.machine.*;
import com.gregtechceu.gtceu.data.recipe.*;
import com.gregtechceu.gtceu.data.material.*;
import com.gregtechceu.gtceu.data.item.*;
import com.gregtechceu.gtceu.data.block.*;
import com.gregtechceu.gtceu.data.machine.GTMultiMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.minecraft.core.registries.BuiltInRegistries;
import static cn.minerealms.astracivilization.bandfolk.CrewOrderTests.*;

/** Real dedicated-server exercise. All goods come from registered inventories or GT processing. */
public final class FactoryScaleChecks {
    private final ServerLevel level;
    private final BandData.Band band=new BandData.Band(UUID.randomUUID());
    private final CompoundTag book=band.workOrder;
    private final Set<ChunkPos> chunks=new HashSet<>();
    private final BlockPos pad=new BlockPos(504,221,408);
    private final List<SimpleTieredMachine> line=new ArrayList<>();
    private final List<WorkableElectricMultiblockMachine> freezers=new ArrayList<>();
    private final List<EnergyHatchPartMachine> feeds=new ArrayList<>();
    private final Container stock,dest;
    private final HandEntity a,b;
    private final FakePlayer player;
    private net.minecraft.world.entity.PathfinderMob supplier;
    private final IFluidHandler tank;
    private boolean crossed,saved,locked;
    private int phase;
    private long last;

    private static ItemStack item(String id) {
        var value=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:"+id));
        if (value==null || value==Items.AIR) throw new IllegalStateException(id);
        return new ItemStack(value);
    }

    public FactoryScaleChecks(ServerLevel level) {
        this.level=level;
        for (var p:BlockPos.betweenClosed(pad.offset(-7,-1,-7),pad.offset(7,-1,6))) {
            var chunk=new ChunkPos(p);
            if (level.setChunkForced(chunk.x,chunk.z,true)) chunks.add(chunk);
            level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
            for (int dy=1;dy<=5;dy++) level.setBlockAndUpdate(p.above(dy),Blocks.AIR.defaultBlockState());
        }
        BandData.get(level).add(band);
        stock=box(level,band,"仓库",pad.west(3),item("tin_nugget").copyWithCount(9));
        dest=box(level,band,"交付箱",pad.east(3),ItemStack.EMPTY);
        stock.setItem(1,new ItemStack(Items.COPPER_INGOT,3));
        var recipe=level.getRecipeManager().getAllRecipesFor(GTRecipeTypes.EXTRACTOR_RECIPES).stream()
                .filter(r->r.id().getPath().equals("extractor/snow_block_extraction")).findFirst().orElseThrow();
        stock.setItem(2,GtPart.item(recipe.value().getInputContents(ItemRecipeCapability.CAP).get(0).content).getItems()[0].copy());
        stock.setItem(3,new ItemStack(Items.BUCKET));
        var barrel=pad.east(3).south(2);
        level.setBlockAndUpdate(barrel,GTMachines.BRONZE_DRUM.defaultBlockState());
        CrewOrders.bind(book,"流体交付罐",level,barrel,Direction.UP);
        tank=FluidUtil.getFluidHandler(level,barrel,Direction.UP).orElseThrow(IllegalStateException::new);
        if (tank.fill(new FluidStack(Fluids.WATER,250),IFluidHandler.FluidAction.EXECUTE)!=250)
            throw new IllegalStateException("drum");
        station(1,pad.west(2).north(2),GTMachines.COMPRESSOR,0);
        station(2,pad.north(2),GTMachines.ALLOY_SMELTER,0);
        station(3,pad.east(2).north(2),GTMachines.BENDER,1);
        station(4,pad.south(2),GTMachines.BENDER,1);
        station(5,pad.west(2).south(2),GTMachines.EXTRACTOR,0);
        twins(pad.north(5).above());
        a=hand(level,band,pad.west(),BandData.Profession.FARMHAND);
        b=hand(level,band,pad.east(),BandData.Profession.FARMHAND);
        player=new FakePlayer(level,new GameProfile(band.commander,"FleetQA"));
        player.moveTo(pad,0,0);
        book.putUUID("First",a.getUUID());
        last=level.getGameTime();
    }

    private void start(ItemStack sample,String... args) {
        player.setItemInHand(InteractionHand.MAIN_HAND,sample);
        var result=FactoryFleet.order(player,band,args);
        if (!result.startsWith("工线 ")) throw new IllegalStateException(result+" "+sample+" eligible="+CrewOrders.eligible(a,band)+"/"+CrewOrders.eligible(b,band)+" near="+level.getEntitiesOfClass(HandEntity.class,player.getBoundingBox().inflate(48)).size());
    }

    private void station(int num,BlockPos at,MachineDefinition[] family,int circuit) {
        level.setBlockAndUpdate(at,family[1].defaultBlockState());
        var m=(SimpleTieredMachine)MetaMachine.getMachine(level,at);
        if (circuit!=0) m.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.circuit(circuit).getItems()[0].copy());
        m.energyContainer.setEnergyStored(m.energyContainer.getEnergyCapacity());
        line.add(m);
        CrewOrders.bind(book,FactoryFleet.site("机器",num),level,at,Direction.UP);
    }

    private void twins(BlockPos center) {
        var controller=GTMultiMachines.VACUUM_FREEZER.defaultBlockState();
        level.setBlockAndUpdate(center,controller);
        var back=MetaMachine.getMachine(level,center).getFrontFacing().getOpposite();
        var side=back.getClockWise();
        for (int x=-2;x<=2;x++) for (int y=-1;y<=1;y++) for (int z=0;z<=2;z++) {
            if (Math.abs(x)==1 && y==0 && z==1) continue;
            level.setBlockAndUpdate(center.relative(side,x).relative(back,z).above(y),
                    com.gregtechceu.gtceu.data.block.GTBlocks.CASING_ALUMINIUM_FROSTPROOF.get().defaultBlockState());
        }
        level.setBlockAndUpdate(center,GTMachines.ITEM_IMPORT_BUS[2].defaultBlockState());
        level.setBlockAndUpdate(center.below(),GTMachines.ITEM_EXPORT_BUS[2].defaultBlockState());
        for (int x:new int[]{-1,1}) {
            var pos=center.relative(side,x);
            level.setBlockAndUpdate(pos,controller);
            level.setBlockAndUpdate(pos.above(),GTMachines.AUTO_MAINTENANCE_HATCH.defaultBlockState());
            level.setBlockAndUpdate(pos.below(),GTMachines.ENERGY_INPUT_HATCH[2].defaultBlockState());
            level.setBlockAndUpdate(pos.relative(side,x),GTMachines.ITEM_EXPORT_BUS[2].defaultBlockState());
            feeds.add((EnergyHatchPartMachine)MetaMachine.getMachine(level,pos.below()));
            freezers.add((WorkableElectricMultiblockMachine)MetaMachine.getMachine(level,pos));
            CrewOrders.bind(book,x<0?"机器6":"机器7",level,pos,Direction.NORTH);
        }
    }

    public String status() {
        return "phase="+phase+" formed="+freezers.stream().map(m->m.isFormed()).toList()
                +" saved="+saved+" concurrent="+crossed+" shared="+locked+" mB="+tank.getFluidInTank(0).getAmount()
                +" "+FactoryFleet.summary(book.getCompound("Job"))+" bags="+a.jobs.freight+"/"+b.jobs.freight;
    }

    // The same player may only sign off the worker who completed this lane.
    private void verifyTeaching(CompoundTag job,boolean fluid) {
        var actor=CrewOrder.matches(job,"A",a.getUUID())?a:b;
        var w=new CrewOrder(level,actor,band);
        var prior=book.getUUID("First");
        book.putUUID("First",actor.getUUID());
        try {
            var logs=job.getList("SignedProcesses",10);
            var record=logs.getCompound(0);
            if (logs.size()!=1 || record.getBoolean("Fluid")!=fluid || record.getInt("Actual")!=(fluid?1000:1))
                throw new IllegalStateException("Missing actual production observation "+job);
            var key=record.getString("Key");
            var id=record.getString("Recipe");
            var p=IndustryPort.open(w,key);
            String[] cmd={"教学","签收"};
            if (!"完成".equals(job.getString("Stage"))) throw new IllegalStateException("Not delivered "+job);
            job.putString("Stage","取消");
            if (FieldTeaching.command(player,band,cmd).startsWith("已学会"))
                throw new IllegalStateException("Accepted cancelled production");
            job.putString("Stage","完成");
            String result=FieldTeaching.command(player,band,cmd);
            if (!result.startsWith("已学会") || MethodTrial.preference(w,p,id)>=0
                    || FieldTeaching.command(player,band,cmd).startsWith("已学会"))
                throw new IllegalStateException("Missing or duplicate teaching "+result+" "+record);
            // The second freezer shares a bus, but still needs its own registration
            // and the complete controller checks. The extractor uses distinct tanks.
            if (fluid) station(8,pad.west(2).south(4),GTMachines.EXTRACTOR,0);
            String alternate=fluid?"机器8":key.equals("机器6")?"机器7":"机器6";
            var candidate=IndustryPort.open(w,alternate);
            double migrated=candidate==null?0:MethodTrial.preference(w,candidate,id);
            if (migrated>=0 || migrated<=MethodTrial.preference(w,p,id))
                throw new IllegalStateException("Expected weaker signed migration to "+alternate+" "+migrated+" "+record);
            var mark2=w.book.getCompound(alternate);
            var saved2=mark2.copy();
            mark2.putUUID("Issuer",UUID.randomUUID());
            if (MethodTrial.preference(w,candidate,id)!=0) throw new IllegalStateException("Revoked destination reused");
            w.book.put(alternate,saved2);
            var mark=w.book.getCompound("仓库");
            var saved=mark.copy();
            mark.putUUID("Issuer",UUID.randomUUID());
            if (MethodTrial.preference(w,p,id)!=0 || MethodTrial.preference(w,candidate,id)!=0)
                throw new IllegalStateException("Revoked warehouse reused");
            w.book.put("仓库",saved);
            com.mojang.logging.LogUtils.getLogger().info("SIGNED140 fluid={} {}",fluid,result);
        } finally {
            book.putUUID("First",prior);
        }
    }

    public boolean finished() {
        for (var m:line) m.energyContainer.changeEnergy(32);
        for (var h:feeds) h.energyContainer.changeEnergy(128);
        if (!book.contains("Job")) {
            // A forced chunk can contain the machines before either worker is
            // searchable. Keep the test deadline and the real opportunity check.
            if (level.getGameTime()-last<20 || !level.isPositionEntityTicking(pad)) return false;
            var indexed=level.getEntitiesOfClass(HandEntity.class,player.getBoundingBox().inflate(48));
            if (!indexed.contains(a) || !indexed.contains(b)) return false;
            start(item("bronze_foil"),"并线","3","4");
            start(new ItemStack(Items.WATER_BUCKET),"流体","1250","1");
            com.mojang.logging.LogUtils.getLogger().info("FACTORY12_READY {}",BuiltInRegistries.ITEM.getKey(stock.getItem(2).getItem()));
        }
        var board=book.getCompound("Job");
        var jobs=FactoryFleet.jobs(board);
        var main=jobs.get(0);
        var other=jobs.get(1);
        if (level.getGameTime()-last>=250) {
            last=level.getGameTime();
            com.mojang.logging.LogUtils.getLogger().info("FACTORY12_PROGRESS {}",status());
        }
        if (phase==0) {
            if (line.get(4).getRecipeLogic().isWorking() && line.get(0).getRecipeLogic().isWorking()) crossed=true;
            if (crossed && !saved) {
                var data=BandData.load(BandData.get(level).save(NeoCivilCompat.REGISTRIES)).owned(band.commander);
                var copy=data.workOrder.getCompound("Job");
                if (!copy.equals(board)) throw new IllegalStateException("lost lane");
                book.put("Job",copy.copy());
                saved=true;
            }
            if (board.getBoolean("Active") || freezers.stream().anyMatch(m->!m.isFormed())) return false;
            if (!crossed || !saved || main.getInt("MaxDepth")<4 || main.getInt("Cycles")!=4 || other.getInt("Cycles")!=1
                    || CrewOrder.count(dest,item("bronze_foil"))!=3 || CrewOrder.count(stock,item("bronze_foil"))!=1
                    || CrewOrder.count(stock,item("bronze_ingot"))!=3 || CrewOrder.count(stock,new ItemStack(Items.BUCKET))!=1
                    || tank.getFluidInTank(0).getAmount()!=1250 || other.getInt("DeliveredMB")!=1000
                    || !a.jobs.freight.isEmpty() || !b.jobs.freight.isEmpty()) throw new IllegalStateException(status());
            com.mojang.logging.LogUtils.getLogger().info("FACTORY12_LINES_OK depth=4 concurrent=2 reloaded=1 foil=3 surplus=1 water=250+1000 emptyBucket=1");
            verifyTeaching(other,true);
            var view=IndustryPort.open(new CrewOrder(level,a,band),"机器6");
            if (view==null || !view.error.startsWith("共享仓口需登记")) throw new IllegalStateException("unapproved ports usable");
            book.putBoolean("SharePorts",true);
            book.putUUID("ShareIssuer",band.commander);
            stock.setItem(8,item("hot_blue_steel_ingot"));
            var type=BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse("immersiveastra:lunar_villager"));
            supplier=(net.minecraft.world.entity.PathfinderMob)type.create(level);
            supplier.moveTo(pad,0,0);
            supplier.restrictTo(pad,5);
            level.addFreshEntity(supplier);
            player.setItemInHand(InteractionHand.MAIN_HAND,item("hot_red_steel_ingot"));
            var enlisted=Response.enlist(player,band,supplier,true,1);
            if (!player.getMainHandItem().isEmpty()) throw new IllegalStateException(enlisted);
            start(item("blue_steel_ingot"),"并线","1","1");
            start(item("red_steel_ingot"),"并线","1","1");
            phase=1;
        } else {
            var port=IndustryPort.open(new CrewOrder(level,a,band),"机器6");
            if (port==null || port.error.isEmpty() && (port.outputs.size()!=2 || port.peers.size()!=1)) throw new IllegalStateException("bad shared network "+status());
            if (freezers.stream().filter(m->m.getRecipeLogic().isWorking()).count()>1)
                throw new IllegalStateException("concurrent access to shared input");
            if (CycleReceipt.read(port).hasUUID("Ticket")) locked=true;
            if (board.getBoolean("Active")) return false;
            if (!other.contains("Partner") || supplier.getPersistentData().getCompound(Response.KEY).contains("Stock")
                    || !locked || !CycleReceipt.read(port).isEmpty()
                    || !CycleReceipt.read(IndustryPort.open(new CrewOrder(level,b,band),"机器7")).isEmpty()
                    || CrewOrder.count(dest,item("red_steel_ingot"))!=1 || CrewOrder.count(dest,item("blue_steel_ingot"))!=1
                    || main.getInt("Cycles")!=1 || other.getInt("Cycles")!=1 || !a.jobs.freight.isEmpty() || !b.jobs.freight.isEmpty())
                throw new IllegalStateException(status());
            com.mojang.logging.LogUtils.getLogger().info("FACTORY12_SHARED_OK controllers=2 sharedInput=1 outputsPerController=2 unauthorizedBlocked=1 delivered=2 released=1 lunarSupplier=1");
            verifyTeaching(main,false);
            return true;
        }
        return false;
    }

    public void close() {
        var data=BandData.get(level);
        for (var h:List.of(a,b)) { data.removeHand(band,h.getUUID()); h.discard(); }
        if (supplier!=null) supplier.discard();
        data.removeEmptyBand(band);
        for (var chunk:chunks) level.setChunkForced(chunk.x,chunk.z,false);
    }
}
