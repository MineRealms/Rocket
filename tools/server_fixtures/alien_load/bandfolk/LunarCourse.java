package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.lowdragmc.lowdraglib.gui.modular.*;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.registries.ForgeRegistries;

/** Earth training bay of the same lunar expedition. All inputs are finite.
 * A simulated player operates server menus, then two workers race for the
 * final nine nuggets, with a temporary loss of warehouse access. */
final class LunarCourse {
    private final BandData.Band band;
    private final ServerLevel level;
    private final FakePlayer tutor;
    private final HandEntity pupil;
    private final UUID manager=UUID.randomUUID();
    private final SimpleTieredMachine press,mill;
    private final Container stock,sink;
    private final Item wire=ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("gtceu:gold_single_wire"));
    private int step,started;
    private long battery=48000;
    private boolean restocked;
    private final ItemStack replenishment=new ItemStack(Items.GOLD_NUGGET,9);

    LunarCourse(ServerLevel l,BandData.Band b,BlockPos at) {
        level=l;
        band=b;
        b.playerMembers.add(manager);
        b.administrators.add(manager);
        for(var p:BlockPos.betweenClosed(at.offset(-4,-1,-2),at.offset(4,-1,4))) {
            l.setChunkForced(p.getX()>>4,p.getZ()>>4,true);
            l.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
            for (int i=1;i<=4;i++) l.setBlockAndUpdate(p.above(i),Blocks.AIR.defaultBlockState());
        }
        tutor=new FakePlayer(l,new GameProfile(b.commander,"OrbitalTutor"));
        tutor.moveTo(at.south(2),180,0);
        tutor.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(wire));
        pupil=CrewOrderTests.hand(l,b,at.south(3),BandData.Profession.FARMHAND);
        pupil.setNoAi(true);
        b.workOrder.putUUID("First",pupil.getUUID());
        l.setBlockAndUpdate(at.west(),GTMachines.COMPRESSOR[1].defaultBlockState());
        l.setBlockAndUpdate(at,GTMachines.WIREMILL[1].defaultBlockState());
        press=(SimpleTieredMachine)MetaMachine.getMachine(l,at.west());
        mill=(SimpleTieredMachine)MetaMachine.getMachine(l,at);
        mill.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.of(1).getItems()[0].copy());
        press.energyContainer.setEnergyStored(press.energyContainer.getEnergyCapacity());
        mill.energyContainer.setEnergyStored(mill.energyContainer.getEnergyCapacity());
        CrewOrders.bind(b.workOrder,"机器",l,at.west(),Direction.UP);
        CrewOrders.bind(b.workOrder,"机器2",l,at,Direction.UP);
        stock=CrewOrderTests.box(l,b,"仓库",at.west(2),new ItemStack(Items.GOLD_NUGGET,18));
        b.workOrder.getCompound("仓库").putUUID("Issuer",manager);
        sink=CrewOrderTests.box(l,b,"交付箱",at.east(2),ItemStack.EMPTY);
        b.workOrder.getCompound("Office").putBoolean("Run",false);
    }

    private void open(AbstractContainerMenu menu) {
        tutor.containerMenu=menu;
        FieldTeaching.opened(new PlayerContainerEvent.Open(tutor,menu));
    }
    private void close() {
        FieldTeaching.closed(new PlayerContainerEvent.Close(tutor,tutor.containerMenu));
        tutor.containerMenu=tutor.inventoryMenu;
    }

    private void run(SimpleTieredMachine m,int n) {
        open(new ModularUIContainer(new ModularUI(176,166,m,tutor),n));
        if (!m.importItems.insertItem(0,tutor.getInventory().removeItem(1,64),false).isEmpty())
            throw new AssertionError("ingredient rejected");
    }
    private void check(String cmd,String prefix) {
        String result=FieldTeaching.command(tutor,band,cmd.split(" "));
        if (!result.startsWith(prefix)) throw new AssertionError(cmd+" "+result);
    }
    void tick(int t) {
        var bag=tutor.getInventory();
        if (t<8 || step==5) return;
        // Finite earth-side teaching-bench supply, isolated from the orbital blackout.
        if (battery>0) battery-=mill.energyContainer.changeEnergy(Math.min(battery,32));
        if (battery>0) battery-=press.energyContainer.changeEnergy(Math.min(battery,32));
        if (step==0 && (level.getEntity(pupil.getUUID())!=pupil || !level.isPositionEntityTicking(pupil.blockPosition()))) {
            if (t>200) throw new AssertionError("pupil registration "+pupil+" alive="+pupil.isAlive()+" "+pupil.getRemovalReason());
            return;
        }
        if (t%150==0) LogUtils.getLogger().info("COURSE_STATUS t={} step={} board={} stock={} gold={} wire={}",t,step,
                FactoryFleet.summary(band.workOrder.getCompound("Job")),stock.countItem(Items.GOLD_NUGGET),
                sink.countItem(Items.GOLD_INGOT),sink.countItem(wire));
        switch(step) {
            case 0 -> {
                if (!band.commander.equals(pupil.commander()) || !band.workOrder.hasUUID("First"))
                    throw new AssertionError("no pupil mandate "+pupil.commander()+" "+band.workOrder.getAllKeys());
                check("教学 推断 机器2 机器","从目标反推");
                open(ChestMenu.threeRows(11,bag,stock));
                bag.setItem(1,stock.removeItem(0,9));
                close();
                open(ChestMenu.threeRows(12,bag,sink)); close();
                check("教学 预览","打开机器");
                run(press,13);
                step++;
            }
            case 1 -> {
                if (press.exportItems.getStackInSlot(0).isEmpty()) return;
                bag.setItem(1,press.exportItems.extractItem(0,64,false)); close();
                check("教学 预览","打开机器2");
                run(mill,14);
                step++;
            }
            case 2 -> {
                if (mill.exportItems.getStackInSlot(0).isEmpty()) return;
                bag.setItem(1,mill.exportItems.extractItem(0,64,false)); close();
                open(ChestMenu.threeRows(15,bag,sink));
                sink.setItem(0,bag.removeItem(1,64)); close();
                check("教学 确认","已学会");
                if (sink.countItem(wire)!=2 || stock.countItem(Items.GOLD_NUGGET)!=9) throw new AssertionError("demo");
                pupil.setNoAi(false);
                CrewOrderTests.hand(level,band,pupil.blockPosition().east(),BandData.Profession.TRADER);
                started=t; step++;
            }
            case 3 -> {
                if (t<started+4) return;
                var a=FactoryFleet.order(tutor,band,"并线 4 4".split(" "));
                tutor.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.GOLD_INGOT));
                var b=FactoryFleet.order(tutor,band,"并线 1 4".split(" "));
                if (FactoryFleet.jobs(band.workOrder.getCompound("Job")).size()!=2)
                    throw new AssertionError("parallel "+a+" "+b);
                band.administrators.remove(manager);
                LogUtils.getLogger().info("COURSE_TAUGHT gold=2 inferred=true unrelatedMenu=true competingOrders=2 revoked=true");
                started=t; step++;
            }
            case 4 -> {
                if (t<started+75) {
                    if (stock.countItem(Items.GOLD_NUGGET)!=9) throw new AssertionError("unauthorized extraction");
                    return;
                }
                band.administrators.add(manager);
                int gold=sink.countItem(Items.GOLD_INGOT), wires=sink.countItem(wire);
                if (gold>1 || wires>4) throw new AssertionError("excess delivery");
                if (!restocked && (gold==1 || wires==4)) {
                    if (gold==1 && wires==4 || !stock.isEmpty()) throw new AssertionError("double spend");
                    restocked=true;
                    stock.setItem(0,replenishment.split(9));
                    stock.setChanged();
                    LogUtils.getLogger().info("COURSE_SCARCITY oneDelivered=true secondWaited=true returned=9");
                }
                if (gold==1 && wires==4 && restocked && stock.isEmpty() &&
                        !band.workOrder.getCompound("Job").getBoolean("Active")) {
                    band.workOrder.getCompound("Office").putBoolean("Run",true);
                    band.workOrder.putBoolean("Course150",true);
                    LogUtils.getLogger().info("COURSE_DONE nuggets=27 deliveredGold=1 deliveredWire=4");
                    step++;
                }
            }
        }
    }
}
