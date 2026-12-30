package cn.minerealms.ImmersiveAstra.environment.industry;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import java.util.ArrayList;
import java.util.Locale;

import static cn.minerealms.ImmersiveAstra.environment.industry.TreatmentPlant.*;

final class PlantTest {
    private final ServerLevel level;
    private final TreatmentMachine machine;
    private final ArrayList<BlockPos> ports = new ArrayList<>();
    private static final Direction FACE = Direction.NORTH;

    private static void require(boolean ok, String text) {
        if (!ok) throw new AssertionError("Treatment: " + text);
    }

    PlantTest(ServerLevel world, ServerPlayer player, BlockPos at, TreatmentPlant kind) {
        level = world;
        String tier = GTValues.VN[kind.tier].toLowerCase(Locale.ROOT) + "_";
        var hatches = new ArrayList<>(java.util.List.of(tier+(kind==GENERATOR?"energy_output_hatch":"energy_input_hatch"),tier+"input_bus",tier+"input_hatch"));
        if (kind.itemOut()) hatches.add(tier+"output_bus");
        if (kind.fluidOut()) hatches.add(tier+"output_hatch");
        if (kind.fluids()==2) hatches.add(tier+"input_hatch");
        if (TreatmentMachines.maintenance()) hatches.add("maintenance_hatch");
        for (int y=0; y<kind.height; y++) for (int z=0; z<kind.depth; z++) for (int x=0; x<kind.width; x++) {
            char ch = kind.symbol(x,y,z);
            BlockPos pos = kind.cell(at,FACE,x,y,z);
            if (ch == ' ') continue;
            if (ch == 'H' && ports.size() >= hatches.size()) ch = 'C';
            var block = switch(ch) {
                case 'H' -> BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("gtceu:"+hatches.get(ports.size()))).orElseThrow();
                case 'S' -> TreatmentMachines.machine(kind).getBlock();
                case '.' -> Blocks.AIR;
                default -> TreatmentMachines.part(kind,ch);
            };
            world.setBlock(pos, block.defaultBlockState(), 2);
            var gt = MetaMachine.getMachine(world,pos);
            if (gt != null) {
                world.getBlockEntity(pos).onLoad();
                gt.setFrontFacing(FACE);
                gt.setOwnerUUID(player.getUUID());
            }
            if (ch == 'H') ports.add(pos);
        }
        machine = (TreatmentMachine) MetaMachine.getMachine(world,at);
        require(machine != null && machine.checkPatternWithLock(), kind+" pattern");
        if (!machine.isFormed() || machine.getParts().isEmpty()) machine.onStructureFormed();
        require(machine.isFormed() && machine.getParts().size()==ports.size(),kind+" parts "+machine.getParts().size());
        System.out.println("IA_PLANT formed "+kind+" parts="+ports.size());
    }

    private void feed(int slot, String id, int count) {
        var item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow(()->new AssertionError(id));
        var in = GTCapabilityHelper.getItemHandler(level,ports.get(1),FACE);
        require(in.insertItem(slot,new ItemStack(item,count),false).isEmpty(),"input "+id);
    }

    private void fill(int index, String name, int amount) throws Exception {
        var tank = GTCapabilityHelper.getFluidHandler(level,ports.get(index),FACE);
        Class<?> table;
        try {
            table = Class.forName("com.gregtechceu.gtceu.common.data.GTMaterials");
        } catch (ClassNotFoundException missing) {
            table = Class.forName("com.gregtechceu.gtceu.data.material.GTMaterials");
        }
        var material = table.getField(name).get(null);
        var stack = material.getClass().getMethod("getFluid", int.class).invoke(material, amount);
        for (var method : tank.getClass().getMethods()) {
            if (!method.getName().equals("fill") || method.getParameterCount()!=2
                    || !method.getParameterTypes()[0].isInstance(stack)) continue;
            var execute = java.util.Arrays.stream(method.getParameterTypes()[1].getEnumConstants())
                    .filter(e -> e.toString().equals("EXECUTE")).findFirst().orElseThrow();
            require((int)method.invoke(tank,stack,execute)==amount,"fill "+name);
            return;
        }
        throw new AssertionError("Missing fluid handler");
    }

    private void start() {
        power();
        var logic = machine.getRecipeLogic();
        if (TreatmentMachines.maintenance()) {
            var hatch = (com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine)
                    MetaMachine.getMachine(level,ports.get(ports.size()-1));
            hatch.setMaintenanceProblems(hatch.ALL_PROBLEMS);
            logic.findAndHandleRecipe();
            require(logic.isIdle(), "maintenance lockout");
            hatch.setMaintenanceProblems(hatch.NO_PROBLEMS);
        }
        logic.findAndHandleRecipe();
        require(!logic.isIdle(), "start "+machine.getPos()+" "+logic.getStatus());
    }

    private void power() {
        var battery = GTCapabilityHelper.getEnergyContainer(level,ports.get(0),FACE);
        battery.changeEnergy(battery.getEnergyCapacity());
    }

    private void finish() {
        var logic = machine.getRecipeLogic();
        for (int i=0; i<500 && !logic.isIdle(); i++) {
            power();
            logic.serverTick();
        }
        require(logic.isIdle(),"finish "+logic.getStatus()+" "+logic.getProgress());
    }

    private void output(String item, int count, String fluid, int amount) {
        var stack = GTCapabilityHelper.getItemHandler(level,ports.get(3),FACE).getStackInSlot(0);
        var liquid = GTCapabilityHelper.getFluidHandler(level,ports.get(4),FACE).getFluidInTank(0);
        require(stack.getCount()==count && BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().equals(item),"items "+stack);
        require(liquid.getAmount()==amount && BuiltInRegistries.FLUID.getKey(liquid.getFluid()).getPath().equals(fluid),"liquid "+liquid);
    }

    static void industrial(ServerLevel l, ServerPlayer p, BlockPos pos, TreatmentPlant kind) throws Exception {
        var unit = new PlantTest(l,p,pos,kind);
        if(kind==GENERATOR) {
            var recipes=l.getRecipeManager().getRecipeIds().map(Object::toString)
                    .filter(key->key.startsWith("immersiveastra:") && key.contains("/industry/")).sorted().toList();
            System.out.println("IA_INDUSTRIAL_RECIPES "+recipes.stream().filter(k->k.endsWith("_process_matrix")).toList());
            for (int v=GTValues.EV;v<=GTValues.UHV;v++) {
                String target="/industry/"+GTValues.VN[v].toLowerCase(Locale.ROOT)+"_process_matrix";
                require(recipes.stream().anyMatch(id->id.endsWith(target)),target);
            }
            for (var plant:TreatmentPlant.values()) if(plant.industrial() && plant!=ASTRAL && plant!=RIFT)
                require(recipes.stream().anyMatch(id->id.endsWith("/industry/"+plant.id)),"controller "+plant);
        }
        switch(kind) {
            case FREIGHT -> {
                unit.feed(0,"minecraft:iron_ingot",54);
                unit.fill(2,"Lubricant",1000);
                unit.start();
                unit.finish();
                unit.output("iron_block",6,"lubricant",950);
            }
            case GENERATOR -> {
                unit.feed(0,"immersiveastra:high_energy_biofat",4);
                unit.fill(2,"Oxygen",1000);
                var power = GTCapabilityHelper.getEnergyContainer(l,unit.ports.get(0),FACE);
                if (TreatmentMachines.maintenance()) {
                    var h=(com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine)
                            MetaMachine.getMachine(l,unit.ports.get(unit.ports.size()-1));
                    h.setMaintenanceProblems(h.NO_PROBLEMS);
                }
                power.changeEnergy(-power.getEnergyStored());
                var logic=unit.machine.getRecipeLogic();
                logic.findAndHandleRecipe();
                require(!logic.isIdle(),"turbine start generator="+unit.machine.isGenerator()+" voltage="+unit.machine.getMaxVoltage()+" status="+logic.getStatus());
                long total=0;
                for(int i=0; i<500 && !logic.isIdle(); ++i) {
                    logic.serverTick();
                    total+=power.getEnergyStored();
                    power.changeEnergy(-power.getEnergyStored());
                }
                require(total==160L*GTValues.VA[GTValues.EV] && logic.isIdle(),"turbine output "+total);
                require(GTCapabilityHelper.getFluidHandler(l,unit.ports.get(3),FACE).getFluidInTank(0).getAmount()==750,"exhaust");
                System.out.println("IA_TURBINE EU="+total);
            }
            case CULTURE -> {
                unit.feed(0,"immersiveastra:high_energy_biofat",4);
                unit.feed(1,"immersiveastra:cloning_cell_sample",4);
                unit.fill(2,"DistilledWater",4000);
                unit.start();
                unit.finish();
                var stack=GTCapabilityHelper.getItemHandler(l,unit.ports.get(3),FACE).getStackInSlot(0);
                require(stack.getCount()==4 && BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().equals("ice_pack_beast_spawn_egg"),"culture");
            }
            case OASIS, DISTRICT -> {
                boolean city=kind==DISTRICT;
                var target=pos.above();
                var be=l.getBlockEntity(target);
                var place=be.getClass().getDeclaredMethod("place",java.util.UUID.class);
                place.setAccessible(true);
                place.invoke(be,p.getUUID());
                var pylon=BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("immersiveastra:habitat_field_pylon")).orElseThrow();
                int radius=city?46:22;
                for(var side:Direction.Plane.HORIZONTAL) l.setBlock(target.relative(side,radius),pylon.defaultBlockState(),2);
                unit.feed(0,"immersiveastra:dust_filter",city?4:1);
                unit.fill(2,"Oxygen",city?1600:480);
                unit.fill(4,"Water",city?1200:350);
                unit.start();
                var foot=target.north(radius);
                l.removeBlock(foot,false);
                for(int i=0;i<140;i++)unit.machine.getRecipeLogic().serverTick();
                var read=be.getClass().getDeclaredMethod("storedOxygen");
                read.setAccessible(true);
                require((int)read.invoke(be)==0,"broken pylon");
                l.setBlock(foot,pylon.defaultBlockState(),2);
                unit.finish();
                require((int)read.invoke(be)==(city?1600:480),"single oxygen delivery");
            }
            default -> {
                if(kind.engine()) {
                    unit.feed(0,"immersiveastra:coolant_pack",kind.tierIndex());
                    unit.fill(2,"Hydrogen",2000*kind.tierIndex());
                    unit.fill(4,"Oxygen",1000*kind.tierIndex());
                    unit.power();
                    unit.machine.getRecipeLogic().findAndHandleRecipe();
                    require(unit.machine.getRecipeLogic().isIdle() && unit.machine.thrust()==0,"landed drive");
                }
            }
        }
    }

    static void run(ServerLevel l, ServerPlayer p, BlockPos pos) throws Exception {
        var a = new PlantTest(l,p,pos,SCRUBBER);
        var at = pos.north();
        var vent = pos.south(2).above(6);
        EcoGrid.emit(l,at,p.getUUID(),"dust",16);
        a.feed(0,"immersiveastra:dust_filter",4);
        a.fill(2,"Water",4000);
        a.start();
        l.setBlock(vent,Blocks.STONE.defaultBlockState(),2);
        for(int i=0;i<140;i++) a.machine.getRecipeLogic().serverTick();
        require(EcoGrid.value(l,at,"dust")==16 && !a.machine.getRecipeLogic().isIdle(),"blocked vent");
        l.removeBlock(vent,false);
        a.finish();
        a.output("captured_silt",4,"salt_water",3000);
        require(EcoGrid.value(l,at,"dust")==0,"dust debit");
        var press = new PlantTest(l,p,pos.east(9),PRESS);
        press.feed(0,"immersiveastra:dust_filter",2);
        press.feed(1,"gtceu:carbon_dust",2);
        press.fill(2,"SaltWater",3000);
        press.start();
        press.finish();
        press.output("filter_cake",1,"water",2000);
        var well = pos.west(8);
        var b = new PlantTest(l,p,well,GROUT);
        for(int i=2;i<=5;i++)l.setBlock(well.south(2).below(i),TreatmentMachines.part(GROUT,'T').defaultBlockState(),2);
        var tip = well.south(2).below(5);
        EcoGrid.emit(l,tip,p.getUUID(),"stress",30);
        b.feed(0,"immersiveastra:filter_cake",4);
        b.feed(1,"gtceu:calcite_dust",4);
        b.fill(2,"Water",2000);
        b.start();
        b.finish();
        require(EcoGrid.value(l,tip,"stress")==6,"stress debit");
    }


    static void contention(ServerLevel l, ServerPlayer p, BlockPos pos) throws Exception {
        var a = new PlantTest(l,p,pos.west(3),SCRUBBER);
        var b = new PlantTest(l,p,pos.east(3),SCRUBBER);
        var at = pos.north();
        EcoGrid.emit(l,at,p.getUUID(),"acid",8);
        for (var plant : java.util.List.of(a,b)) {
            plant.feed(0,"immersiveastra:alkaline_charge",4);
            plant.fill(2,"Water",4000);
            plant.start();
        }
        var battery = GTCapabilityHelper.getEnergyContainer(l,a.ports.get(0),FACE);
        battery.changeEnergy(-battery.getEnergyStored());
        var out = ((com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine)
                MetaMachine.getMachine(l,a.ports.get(3))).getInventory();
        for(int i=0;i<120;i++)a.machine.getRecipeLogic().serverTick();
        require(EcoGrid.value(l,at,"acid")==8 && a.machine.getRecipeLogic().getProgress()==0,"power cut");
        for(int i=0;i<out.getSlots();i++)out.setStackInSlot(i,new ItemStack(Blocks.COBBLESTONE,64));
        for(int i=0;i<150;i++){
            a.power();
            a.machine.getRecipeLogic().serverTick();
        }
        require(EcoGrid.value(l,at,"acid")==8 && !a.machine.getRecipeLogic().isIdle(),"blocked bus");
        out.setStackInSlot(0,ItemStack.EMPTY);
        a.finish();
        a.output("saline_sludge",2,"salt_water",2000);
        for(int i=0;i<150;i++)b.machine.getRecipeLogic().serverTick();
        require(!b.machine.getRecipeLogic().isIdle() && EcoGrid.value(l,at,"acid")==0,"shared source");
        EcoGrid.emit(l,at,p.getUUID(),"acid",8);
        b.finish();
        b.output("saline_sludge",2,"salt_water",2000);
        require(EcoGrid.value(l,at,"acid")==0,"exact debit on resume");
        var press = new PlantTest(l,p,pos.north(9),PRESS);
        var inlet = pos.north(10);
        EcoGrid.emit(l,inlet,p.getUUID(),"water",9);
        EcoGrid.emit(l,inlet,p.getUUID(),"soil",12);
        press.feed(0,"immersiveastra:dust_filter",4);
        press.feed(1,"gtceu:calcite_dust",2);
        press.fill(2,"Water",4000);
        press.start();
        press.finish();
        press.output("filter_cake",2,"distilled_water",2500);
        require(EcoGrid.value(l,inlet,"water")==0 && EcoGrid.value(l,inlet,"soil")==5,"mixed sediment");
        var powerPos = b.ports.get(0);
        l.setBlock(powerPos,BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("gtceu:hv_energy_input_hatch"))
                .orElseThrow().defaultBlockState(),3);
        require(!b.machine.checkPatternWithLock(),"undervoltage");
    }

    static void save(ServerLevel l, ServerPlayer p, BlockPos pos) throws Exception {
        var a = new PlantTest(l,p,pos,SCRUBBER);
        EcoGrid.emit(l,pos.north(),p.getUUID(),"dust",16);
        a.feed(0,"immersiveastra:dust_filter",4);
        a.fill(2,"Water",4000);
        a.start();
        for(int i=0;i<15;i++)a.machine.getRecipeLogic().serverTick();
        require(a.machine.getRecipeLogic().getProgress()>0,"in flight");
        l.setBlock(pos.south(2).above(6),Blocks.STONE.defaultBlockState(),2);
    }

    static void restore(ServerLevel l, ServerPlayer p, BlockPos pos) {
        var machine=(TreatmentMachine)MetaMachine.getMachine(l,pos);
        require(machine!=null && machine.checkPatternWithLock(),"saved pattern");
        if(!machine.isFormed()||machine.getParts().isEmpty())machine.onStructureFormed();
        var logic=machine.getRecipeLogic();
        require(!logic.isIdle() && logic.getProgress()>0,"saved work");
        l.removeBlock(pos.south(2).above(6),false);
        var energy = GTCapabilityHelper.getEnergyContainer(l,pos.below().west(),FACE);
        for(int i=0;i<300;i++){
            energy.changeEnergy(energy.getEnergyCapacity());
            logic.serverTick();
        }
        var bus=GTCapabilityHelper.getItemHandler(l,pos.below().south().west(2),FACE);
        require(bus.getStackInSlot(0).getCount()==4 && EcoGrid.value(l,pos.north(),"dust")==0 && logic.isIdle(),"one payout after restart");
    }

    static void climate(ServerLevel l, ServerPlayer p, BlockPos pos) throws Exception {
        var a = new PlantTest(l,p,pos,CLIMATE);
        var data = BiosphereData.of(l);
        var plot = new BiosphereStore.Plot(pos,p.getUUID(),false);
        plot.certified = plot.vote = data.enabled = true;
        data.paused = false;
        data.plots.put(BiosphereStore.key(pos),plot);
        a.feed(0,"immersiveastra:heavy_elevator_rail_laminate",1);
        a.fill(2,"Water",1000);
        a.fill(3,"Oxygen",1000);
        a.start();
        plot.vote = false;
        for(int i=0;i<250;i++)a.machine.getRecipeLogic().serverTick();
        require(plot.batches==0 && !a.machine.getRecipeLogic().isIdle(),"revoked vote");
        plot.vote = true;
        int base = data.baseline;
        a.finish();
        require(plot.batches==1 && data.baseline==base,"regional batch only");
    }
}
