package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.gregtechceu.gtceu.data.block.GTBlocks;
import com.gregtechceu.gtceu.data.machine.GTMultiMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.mojang.authlib.GameProfile;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import net.neoforged.neoforge.fluids.crafting.FluidIngredient;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import net.neoforged.neoforge.fluids.FluidUtil;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import static cn.minerealms.astracivilization.bandfolk.CrewOrderTests.*;

/** Test-only rig shared by GameTest and the opt-in dedicated server trial. No simulated recipe outputs. */
public final class IndustrialChecks {
    private final ServerLevel level;
    private final BandData.Band band=new BandData.Band(UUID.randomUUID());
    private final CompoundTag book=band.workOrder;
    private final Set<ChunkPos> tickets=new HashSet<>();
    private final BlockPos pad=new BlockPos(472,221,408);
    private final Container warehouse,dest;
    private final HandEntity lead;
    private final PathfinderMob donor;
    private final WorkableElectricMultiblockMachine freezer;
    private final SimpleTieredMachine first,other,washer;
    private int phase;
    private EnergyHatchPartMachine feed;
    private FluidHatchPartMachine coolant,exhaust;
    private int used,produced;
    private boolean cut,reloaded;
    private int stopped;
    private UUID held;
    private long since;
    private SimpleTieredMachine failed;

    private static ItemStack item(String name) {
        var stack=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:"+name)));
        if (stack.isEmpty()) stack=new ItemStack(BuiltInRegistries.ITEM.keySet().stream()
                .filter(key->key.getPath().equals(name)).map(key -> BuiltInRegistries.ITEM.get(key)).findFirst().orElseThrow(()->new IllegalStateException(name)));
        return stack;
    }

    public IndustrialChecks(ServerLevel level) {
        this.level=level;
        for (var p:BlockPos.betweenClosed(pad.offset(-7,-1,-6),pad.offset(7,-1,6))) {
            var chunk=new ChunkPos(p);
            if (level.setChunkForced(chunk.x,chunk.z,true)) tickets.add(chunk);
            level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
            for (int dy=1;dy<5;dy++) level.setBlockAndUpdate(p.above(dy),Blocks.AIR.defaultBlockState());
        }
        BandData.get(level).add(band);
        warehouse=box(level,band,"仓库",pad.west(3),item("tin_nugget").copyWithCount(9));
        dest=box(level,band,"交付箱",pad.east(3),ItemStack.EMPTY);
        warehouse.setItem(1,item("copper_dust").copyWithCount(3));
        var reserve=(CompoundTag)item("copper_dust").save(NeoCivilCompat.REGISTRIES);
        reserve.putInt("Min",3);
        reserve.putString("Box","仓库");
        var keep=new CompoundTag();
        keep.put("S1",reserve);
        book.put("Keep",keep);
        first=place(pad,"机器",GTMachines.ALLOY_SMELTER);
        other=place(pad.south(2),"机器2",GTMachines.ALLOY_SMELTER);
        place(pad.north(2).west(3),"机器3",GTMachines.COMPRESSOR);
        washer=place(pad.west(2).south(2),"洗矿",GTMachines.ORE_WASHER);
        washer.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.circuit(1).getItems()[0].copy());
        freezer=freezer(pad.north(4).above());
        lead=hand(level,band,pad.east(),BandData.Profession.FARMHAND);
        donor=(PathfinderMob)BuiltInRegistries.ENTITY_TYPE.get(
                ResourceLocation.parse("immersiveastra:lunar_villager")).create(level);
        donor.moveTo(pad.west(2),0,0);
        donor.restrictTo(pad,4);
        level.addFreshEntity(donor);
        var player=new FakePlayer(level,new GameProfile(band.commander,"Dispatcher"));
        player.moveTo(donor.position());
        player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.COPPER_INGOT,3));
        var result=Response.enlist(player,band,donor,true,3);
        if (!player.getMainHandItem().isEmpty()) throw new IllegalStateException(result);
        player.setItemInHand(InteractionHand.MAIN_HAND,ResponseChecks.cell());
        var supply=Response.enlist(player,band,donor,true,0);
        if (!player.getMainHandItem().isEmpty()) throw new IllegalStateException(supply);
        start("bronze_ingot",3,2);
    }

    private void start(String id,int count,int cap) {
        CrewOrders.start(band,band.commander,lead,null,item(id),count);
        var job=book.getCompound("Job");
        job.putBoolean("Process",true);
        job.putInt("Batches",cap);
    }

    private WorkableElectricMultiblockMachine freezer(BlockPos at) {
        level.setBlockAndUpdate(at,GTMultiMachines.VACUUM_FREEZER.defaultBlockState());
        var m=(WorkableElectricMultiblockMachine)MetaMachine.getMachine(level,at);
        var back=m.getFrontFacing().getOpposite();
        var side=back.getClockWise();
        for (int x=-1;x<=1;x++) for (int y=-1;y<=1;y++) for (int z=0;z<=2;z++) {
            if (x==0 && y==0 && z<2) continue;
            var pos=at.relative(side,x).relative(back,z).above(y);
                    level.setBlockAndUpdate(pos,Blocks.IRON_BLOCK.defaultBlockState());
        }
        level.setBlockAndUpdate(at.relative(side),GTMachines.ITEM_IMPORT_BUS[2].defaultBlockState());
        level.setBlockAndUpdate(at.relative(side,-1),GTMachines.ITEM_EXPORT_BUS[2].defaultBlockState());
        level.setBlockAndUpdate(at.above(),GTMachines.AUTO_MAINTENANCE_HATCH.defaultBlockState());
        level.setBlockAndUpdate(at.below(),GTMachines.ENERGY_INPUT_HATCH[2].defaultBlockState());
        feed=(EnergyHatchPartMachine)MetaMachine.getMachine(level,at.below());
        feed.energyContainer.setEnergyStored(feed.energyContainer.getEnergyCapacity());
        var inlet=at.relative(side).below();
        var outlet=at.relative(side,-1).below();
        level.setBlockAndUpdate(inlet,GTMachines.FLUID_IMPORT_HATCH[2].defaultBlockState());
        level.setBlockAndUpdate(outlet,GTMachines.FLUID_EXPORT_HATCH[2].defaultBlockState());
        coolant=(FluidHatchPartMachine)MetaMachine.getMachine(level,inlet);
        exhaust=(FluidHatchPartMachine)MetaMachine.getMachine(level,outlet);
        CrewOrders.bind(book,"冷冻",level,at,Direction.NORTH);
        return m;
    }

    private SimpleTieredMachine place(BlockPos at,String key,com.gregtechceu.gtceu.api.machine.MachineDefinition[] machines) {
        level.setBlockAndUpdate(at,machines[1].defaultBlockState());
        var m=(SimpleTieredMachine)MetaMachine.getMachine(level,at);
        m.energyContainer.setEnergyStored(m.energyContainer.getEnergyCapacity());
        CrewOrders.bind(book,key,level,at,Direction.UP);
        return m;
    }

    public String status() {
        var job=book.getCompound("Job");
        return "alert="+job.getCompound("A").getString("LastAlert")+" phase="+phase+" formed="+freezer.isFormed()+" "+CrewOrders.summary(book)+" "+job.getCompound("Industrial")
                +" EU="+other.energyContainer.getEnergyStored()+"/"+washer.energyContainer.getEnergyStored()
                +" pos="+lead.blockPosition()+" bags="+lead.jobs.freight+" cut="+cut+" reload="+reloaded;
    }

    public boolean finished() {
        // External test grid feeding the MV hatch. GT owns the machine, progress and consumption.
        if (phase>=2) feed.energyContainer.changeEnergy(128);
        var j=book.getCompound("Job");
        var lot=j.getCompound("Industrial").getCompound("Lot");
        if (phase==1 || phase==3) {
            var control=phase==1?washer.getRecipeLogic():freezer.getRecipeLogic();
            if (stopped==phase-1 && lot.hasUUID("Ticket") && lot.getBoolean("Sent") && control.getProgress()>=2) {
                held=lot.getUUID("Ticket");
                control.setWorkingEnabled(false);
                since=level.getGameTime();
                stopped=phase;
            }
            if (stopped==phase) {
                var stall=j.getCompound("StalledLot");
                if (!lot.hasUUID("Ticket") || !held.equals(lot.getUUID("Ticket")) || stall.getBoolean("Conflict")
                        || j.getInt("Cycles")!=0 || j.getLong("LiquidIn")!=1000) throw new IllegalStateException(status());
                if (stall.contains("Balance") && level.getGameTime()-since>=25) {
                    if (!held.equals(stall.getUUID("Ticket")) || !stall.getString("Balance").contains("1000 mB")
                            || phase==3 && !stall.getString("Balance").contains("多方块")) throw new IllegalStateException(status());
                    control.setWorkingEnabled(true);
                    stopped++;
                    com.mojang.logging.LogUtils.getLogger().info("BAND248_RESTART_OK phase={} {}",phase,stall.getString("Balance"));
                }
                return false;
            }
        }
        if (phase==0) {
            if (!cut && lot.getString("Recipe").contains("into_bronze") && !lot.hasUUID("Ticket")) {
                failed=lot.getString("Key").equals("机器")?first:other;
                failed.energyContainer.setEnergyStored(0);
                failed.getRecipeLogic().setWorkingEnabled(false);
                cut=true;
            }
            if (!reloaded && lot.getBoolean("Sent")) {
                var restored=BandData.load(BandData.get(level).save(NeoCivilCompat.REGISTRIES)).owned(band.commander);
                var copy=restored.workOrder.getCompound("Job");
                if (!copy.getCompound("Industrial").equals(j.getCompound("Industrial"))) throw new IllegalStateException(status());
                book.put("Job",copy.copy());
                reloaded=true;
            }
            if (j.getBoolean("Active")) return false;
            if (!cut || !reloaded || j.getInt("Cycles")!=2 || CrewOrder.count(dest,item("bronze_ingot"))!=3
                    || CrewOrder.count(warehouse,item("bronze_ingot"))!=1 || CrewOrder.count(warehouse,item("copper_dust"))!=3
                    || CrewOrder.count(warehouse,item("tin_nugget"))!=0 || failed.energyContainer.getEnergyStored()!=0
                    || donor.getPersistentData().getCompound(Response.KEY).contains("Stock") || !lead.jobs.freight.isEmpty())
                throw new IllegalStateException(status());
            com.mojang.logging.LogUtils.getLogger().info("INDUSTRY_ALLOY_OK stages=2 outage=1 restored=1 donor=3 held=3 delivered=3 surplus=1 rechargeEU={}",
                    book.getCompound("ResponseLog").getLong("EU"));
            book.remove("机器2");
            book.remove("机器3");
            book.put("机器",book.getCompound("洗矿").copy());
            warehouse.setItem(8,new ItemStack(Items.WATER_BUCKET));
            warehouse.setItem(9,item("crushed_tin_ore"));
            phase=1;
            start("iron_dust",1,1);
        } else if (phase==1) {
            if (j.getBoolean("Active") && !j.getCompound("A").getString("LastAlert").contains("已达批次上限")) return false;
            int iron=CrewOrder.count(dest,item("iron_dust"));
            long supplied=book.getCompound("ResponseLog").getLong("EU");
            var cell=NeoCivilCompat.item(donor.getPersistentData().getCompound(Response.KEY).getCompound("Cell"));
            if (stopped!=2 || supplied<=0 || GridPower.available(cell)+supplied!=40000
                    || j.getInt("Cycles")!=1 || j.getLong("LiquidIn")!=1000 || iron+j.getInt("Misses")!=1
                    || CrewOrder.count(warehouse,item("purified_tin_ore"))!=1 || CrewOrder.count(warehouse,item("stone_dust"))!=1
                    || CrewOrder.count(warehouse,new ItemStack(Items.BUCKET))!=1 || !lead.jobs.freight.isEmpty())
                throw new IllegalStateException(status());
            com.mojang.logging.LogUtils.getLogger().info("INDUSTRY_WASH_OK water=1000 buckets=1 stone=1 purified=1 actualIron={} cap=1 totalRechargeEU={}",iron,supplied);
            book.put("机器",book.getCompound("冷冻").copy());
            warehouse.setItem(10,item("hot_blue_steel_ingot"));
            phase=2;
            start("blue_steel_ingot",1,1);
        } else if (phase==2) {
            if (j.getBoolean("Active")) return false;
            if (!freezer.isFormed() || j.getInt("Cycles")!=1 || CrewOrder.count(dest,item("blue_steel_ingot"))!=1
                    || !lead.jobs.freight.isEmpty()) throw new IllegalStateException(status());
            com.mojang.logging.LogUtils.getLogger().info("INDUSTRY_MULTI_OK formed=1 cold=1 cycles=1");
            var recipe=level.getRecipeManager().getAllRecipesFor(freezer.getRecipeType()).stream()
                    .filter(r->r.id().getPath().equals("vacuum_freezer/cool_hot_hastelloy_n_ingot")).findFirst().orElseThrow().value();
            var in=(FluidIngredient)recipe.getInputContents(FluidRecipeCapability.CAP).get(0).content;
            var out=(FluidIngredient)recipe.getOutputContents(FluidRecipeCapability.CAP).get(0).content;
            used=in.getStacks()[0].getAmount();
            produced=out.getStacks()[0].getAmount();
            var fluid=in.getStacks()[0].copy();
            fluid.setAmount(1000);
            var bucket=FluidUtil.getFilledBucket(fluid);
            if (bucket.isEmpty()) throw new IllegalStateException("No coolant bucket "+fluid);
            warehouse.setItem(10,item("hot_hastelloy_n_ingot"));
            warehouse.setItem(11,bucket);
            phase=3;
            start("hastelloy_n_ingot",1,1);
        } else {
            if (j.getBoolean("Active")) return false;
            int left=coolant.tank.getFluidInTank(0).getAmount();
            int recovered=exhaust.tank.getFluidInTank(0).getAmount();
            if (stopped!=4 || !freezer.isFormed() || j.getInt("Cycles")!=1 || CrewOrder.count(dest,item("hastelloy_n_ingot"))!=1
                    || j.getLong("LiquidIn")!=1000 || j.getLong("LiquidOut")!=produced || used+left!=1000
                    || recovered!=produced || !lead.jobs.freight.isEmpty())
                throw new IllegalStateException("coolant="+left+" exhaust="+recovered+" "+status());
            com.mojang.logging.LogUtils.getLogger().info("INDUSTRY_COOLANT_OK input=1000 remaining={} output={} delivered=1",left,recovered);
            return true;
        }
        return false;
    }

    public void close() {
        var data=BandData.get(level);
        data.removeHand(band,lead.getUUID());
        lead.discard();
        donor.discard();
        data.removeEmptyBand(band);
        for (var chunk:tickets) level.setChunkForced(chunk.x,chunk.z,false);
    }
}
