package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import static cn.minerealms.astracivilization.bandfolk.CrewOrderTests.*;

/** Isolated Forge test fixture. Never tick or force a recipe: only inject outages. */
public final class CascadeChecks {
    private final ServerLevel level;
    private final BandData.Band band=new BandData.Band(UUID.randomUUID());
    private final CompoundTag book=band.workOrder;
    private final Set<ChunkPos> tickets=new HashSet<>();
    private final SimpleTieredMachine press,primary,spare;
    private final Container store,dest;
    private final PathfinderMob donor;
    private HandEntity lead;
    private final HandEntity tech;
    private final ItemStack foil=item("copper_foil"), nugget=item("copper_nugget");
    private boolean cut,switched,done,relieved;
    private final boolean shortcut;

    private static ItemStack item(String name) {
        var stack=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:"+name)));
        if (stack.isEmpty()) throw new IllegalStateException(name);
        return stack;
    }

    public CascadeChecks(ServerLevel level) { this(level,false); }

    CascadeChecks(ServerLevel level,boolean shortcut) {
        this.shortcut=shortcut;
        this.level=level;
        // The cascade switches off a live bender and changes circuits. Sharing
        // coordinates let a previous GameTest's GT block entities leak into the
        // shortcut trial when the forced chunk had not unloaded yet.
        var pad=new BlockPos(440,shortcut?196:221,408);
        for (var p:BlockPos.betweenClosed(pad.offset(-7,-1,-6),pad.offset(7,-1,6))) {
            var chunk=new ChunkPos(p);
            if (level.setChunkForced(chunk.x,chunk.z,true)) tickets.add(chunk);
            level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
            for (int dy=1;dy<5;dy++) level.setBlockAndUpdate(p.above(dy),Blocks.AIR.defaultBlockState());
        }
        BandData.get(level).add(band);
        store=box(level,band,"仓库",pad.west(3),nugget.copyWithCount(2));
        dest=box(level,band,"交付箱",pad.east(3),foil.copyWithCount(2));
        primary=place(pad,"机器",false);
        spare=place(pad.south(2),"机器2",false);
        if (shortcut) spare.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.circuit(10).getItems()[0].copy());
        else spare.getRecipeLogic().setWorkingEnabled(false);
        press=place(pad.north(2),"机器3",true);
        lead=hand(level,band,pad.east(),BandData.Profession.FARMHAND);
        tech=hand(level,band,pad.north(3),BandData.Profession.FARMHAND);
        donor=(PathfinderMob)BuiltInRegistries.ENTITY_TYPE.get(
                ResourceLocation.parse("immersiveastra:lunar_villager")).create(level);
        donor.moveTo(pad.west(2),0,0);
        donor.restrictTo(pad,4);
        level.addFreshEntity(donor);
        if (shortcut) equip(donor,new ItemStack(net.minecraft.world.item.Items.COPPER_INGOT),1);
        else equip(donor,nugget.copyWithCount(9),9);
        equip(tech,ResponseChecks.cell(),0);
        CrewOrders.start(band,band.commander,lead,null,foil,5);
    }

    private void equip(PathfinderMob mob,ItemStack item,int amount) {
        var player=new FakePlayer(level,new GameProfile(band.commander,"Dispatcher"));
        player.moveTo(mob.position());
        player.setItemInHand(InteractionHand.MAIN_HAND,item);
        String result=Response.enlist(player,band,mob,true,amount);
        if (!player.getMainHandItem().isEmpty()) throw new IllegalStateException(result);
    }

    private SimpleTieredMachine place(BlockPos at,String key,boolean compressor) {
        level.setBlockAndUpdate(at,(compressor?GTMachines.COMPRESSOR:GTMachines.BENDER)[1].defaultBlockState());
        var machine=(SimpleTieredMachine)MetaMachine.getMachine(level,at);
        if (!compressor) machine.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.circuit(1).getItems()[0].copy());
        machine.energyContainer.setEnergyStored(12000);
        CrewOrders.bind(book,key,level,at,Direction.UP);
        return machine;
    }

    public String status() {
        var j=book.getCompound("Job");
        return CrewOrders.summary(book)+Response.report(book)+" recipe="+j.getString("Recipe")+" mill="+j.getString("Mill")
                +" state="+cut+"/"+switched+" depth="+ProductionChain.depth(j)+" EU="+press.energyContainer.getEnergyStored()
                +" bags="+lead.jobs.freight+" pos="+lead.blockPosition()+" entered="+j.getInt("Pending")
                +" power="+spare.energyContainer.getEnergyStored()+" dest="+CrewOrder.count(dest,foil);
    }

    public boolean finished() {
        if (done) return true;
        var j=book.getCompound("Job");
        if (shortcut) {
            if (j.getBoolean("Active")) return false;
            if (j.getInt("Batches")!=1 || j.getInt("Cycles")!=1 || j.contains("Steps")
                    || !j.getString("Mill").equals("机器2") || CrewOrder.count(dest,foil)!=5
                    || CrewOrder.count(store,foil)!=1 || book.getCompound("ResponseLog").getInt("Produced")!=1
                    || !lead.jobs.freight.isEmpty()) throw new IllegalStateException(status());
            com.mojang.logging.LogUtils.getLogger().info("SHORTCUT_OK circuit=10 donatedIngots=1 batches=1 deliveredFoil=5 surplus=1");
            done=true;
            return true;
        }
        if (cut && !relieved && book.getCompound("ResponseLog").getLong("EU")>=128) {
            // First technician becomes unavailable. Only the consenting volunteer remains.
            tech.setNoAi(true);
            equip(donor,ResponseChecks.cell(),0);
            relieved=true;
        }
        if (!cut && j.getInt("Pending")>0) {
            if (ProductionChain.depth(j)!=2 || !j.getString("Mill").equals("机器3"))
                throw new IllegalStateException("Wrong upstream "+status());
            press.energyContainer.setEnergyStored(0);
            book.put("Job",j.copy());
            cut=true;
        }
        if (!switched && j.getInt("Cycles")==1 && j.getString("Stage").equals("投料")
                && !lead.jobs.freight.getItem(7).isEmpty()) {
            var tag=lead.saveWithoutId(new CompoundTag());
            var restored=BandData.load(BandData.get(level).save(NeoCivilCompat.REGISTRIES)).owned(band.commander);
            lead.remove(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
            lead=(HandEntity)net.minecraft.world.entity.EntityType.VILLAGER.create(level);
            lead.load(tag);
            book.put("Job",restored.workOrder.getCompound("Job").copy());
            if (!level.addFreshEntity(lead)) throw new IllegalStateException("Lead reload failed");
            primary.getRecipeLogic().setWorkingEnabled(false);
            spare.getRecipeLogic().setWorkingEnabled(true);
            switched=true;
        }
        if (j.getBoolean("Active")) return false;
        var log=book.getCompound("ResponseLog");
        var held=NeoCivilCompat.item(tech.getPersistentData().getCompound(Response.KEY).getCompound("Cell"));
        long reserve=GridPower.available(NeoCivilCompat.item(donor.getPersistentData().getCompound(Response.KEY).getCompound("Cell")));
        if (!cut || !switched || !relieved || reserve>=40000 || GridPower.available(held)>=40000
                || !j.contains("Advice") || j.getInt("MaxDepth")!=3 || j.getInt("Cycles")!=3 || j.getInt("Batches")!=3
                || j.getInt("Upstream")!=2 || j.getInt("Reroutes")!=2 || ProductionChain.depth(j)!=0
                || CrewOrder.count(dest,foil)!=5 || CrewOrder.count(store,foil)!=1 || CrewOrder.count(store,nugget)!=2
                || !lead.jobs.freight.isEmpty() || log.getLong("EU")<=0 || log.getInt("Produced")!=1
                || 80000-GridPower.available(held)-reserve!=log.getLong("EU") || primary.energyContainer.getEnergyStored()!=12000
                || donor.getPersistentData().getCompound(Response.KEY).contains("Stock"))
            throw new IllegalStateException(status());
        com.mojang.logging.LogUtils.getLogger().info(
                "CASCADE_OK stages=3 batches=3 deliveredFoil=5 surplus=1 untouchedNuggets=2 donated=9 reroutes=2 relief=1 reloaded=1 proposed=1 rechargeEU={}",
                log.getLong("EU"));
        done=true;
        return true;
    }

    public void close() {
        var data=BandData.get(level);
        for (var h:List.of(lead,tech)) { data.removeHand(band,h.getUUID()); h.discard(); }
        donor.discard();
        data.removeEmptyBand(band);
        for (var chunk:tickets) level.setChunkForced(chunk.x,chunk.z,false);
    }
}
