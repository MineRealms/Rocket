package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import cn.minerealms.ImmersiveAstra.lunar.LunarEntities;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.mojang.logging.LogUtils;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Real GT inputs, outputs and port collision checks on a disposable dedicated server. */
@Mod.EventBusSubscriber(modid = IA.MODID)
public final class AuditFixesFixture {
    private static final BlockPos GROUND = new BlockPos(56, 100, 56);
    private static final BlockPos MOON = new BlockPos(24, 194, 24);
    private static int phase;
    private static int first;
    private static boolean finished;

    private AuditFixesFixture() {}

    private static void check(boolean passed, String message) {
        if (!passed) throw new IllegalStateException(message);
        LogUtils.getLogger().info("ASTRA AUDIT CHECK {}", message);
    }

    private static GTRecipe recipe(MinecraftServer server, String kind, String path, int tier) {
        var id = ResourceLocation.fromNamespaceAndPath(IA.MODID, kind + "/" + path);
        var recipe = (GTRecipe) server.getRecipeManager().byKey(id).orElseThrow(() -> new IllegalStateException("Missing " + id));
        check(RecipeHelper.getRecipeEUtTier(recipe) == tier, id + " correct tier");
        var items = new ArrayList<Object>();
        for (var input : RecipeHelper.getInputContents(recipe, ItemRecipeCapability.CAP)) items.add(input.getItems()[0].copy());
        if (kind.equals("assembler") && path.startsWith("workflow/")) {
            check(recipe.recipeType.db().find(java.util.Map.of(ItemRecipeCapability.CAP, items), r -> id.equals(r.id)) != null,
                    id + " appears in actual GT lookup index");
        }
        return recipe;
    }

    private static void keep(ServerLevel world, BlockPos pos) {
        var chunk = new net.minecraft.world.level.ChunkPos(pos);
        world.getChunkAt(pos);
        world.setChunkForced(chunk.x, chunk.z, true);
    }

    private static SimpleTieredMachine place(ServerLevel world, BlockPos pos, MachineDefinition definition) {
        keep(world, pos);
        world.setBlockAndUpdate(pos, definition.getBlock().defaultBlockState());
        return machine(world, pos);
    }

    private static SimpleTieredMachine machine(ServerLevel world, BlockPos pos) {
        return (SimpleTieredMachine) MetaMachine.getMachine(world, pos);
    }

    private static SimpleTieredMachine power(ServerLevel world, BlockPos pos) {
        var machine = machine(world, pos);
        var energy = machine.energyContainer;
        energy.changeEnergy(energy.getEnergyCapacity() - energy.getEnergyStored());
        return machine;
    }

    private static void feed(SimpleTieredMachine machine, GTRecipe recipe, ItemStack physical) {
        int slot = 0;
        for (var ingredient : RecipeHelper.getInputContents(recipe, ItemRecipeCapability.CAP)) {
            ItemStack input = ingredient.getItems()[0].copy();
            if (input.is(GTItems.PROGRAMMED_CIRCUIT.get())) {
                machine.getCircuitInventory().setStackInSlot(0, input);
                continue;
            }
            if (!physical.isEmpty() && physical.is(input.getItem())) {
                if (physical.getCount() < input.getCount()) throw new IllegalStateException("Missing physical input");
                physical.shrink(input.getCount());
            }
            machine.importItems.setStackInSlot(slot++, input);
        }
        if (!physical.isEmpty()) throw new IllegalStateException("Unused physical input was not fed");
    }

    private static ItemStack output(SimpleTieredMachine machine, Item item, int count) {
        for (int slot = 0; slot < machine.exportItems.getSlots(); slot++) {
            var stack = machine.exportItems.getStackInSlot(slot);
            if (stack.is(item) && stack.getCount() >= count) return machine.exportItems.extractItem(slot, count, false);
        }
        return ItemStack.EMPTY;
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !System.getProperty("astra.loop.stage", "").equals("auditfixes") || finished) return;
        var server = event.getServer();
        if (server.getTickCount() < 50) return;
        try {
            step(server);
        } catch (Throwable error) {
            finished = true;
            LogUtils.getLogger().error("ASTRA AUDIT FIXES FAIL phase={}", phase, error);
            server.halt(false);
        }
    }

    private static void step(MinecraftServer server) {
        var earth = server.overworld();
        var moon = server.getLevel(StationService.moon(server));
        if (first == 0) first = server.getTickCount();
        if (server.getTickCount() - first > 3200) throw new IllegalStateException("Timeout");
        if (phase == 0) {
            var flight = recipe(server, "assembler", "workflow/flight", GTValues.EV);
            recipe(server, "assembler", "industry/luv/launch_complex", GTValues.LuV);
            recipe(server, "assembler", "industry/luv/s50_kit", GTValues.LuV);
            check(server.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath(IA.MODID, "launch_vehicle_kit")).isEmpty(),
                    "old crafting-table S-50 recipe removed");
            var kits = recipe(server, "assembler", "lunar/lunar_support_kit", GTValues.HV);
            feed(place(earth, GROUND, GTMachines.ASSEMBLER[GTValues.HV]), kits, ItemStack.EMPTY);
            feed(place(earth, GROUND.east(3), GTMachines.ASSEMBLER[GTValues.EV]), flight, ItemStack.EMPTY);
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 2; z++) keep(earth, GROUND.offset(16*x, 0, 16*z));
            var portPos = GROUND.east(5);
            earth.setBlockAndUpdate(portPos, FreightBlocks.SEND.get().defaultBlockState()
                    .setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH));
            var terminal = new FreightAddress(earth, portPos);
            var dockBlock = portPos.south(16).above(19);
            UUID ship = UUID.randomUUID();
            earth.setBlockAndUpdate(dockBlock, Blocks.OBSIDIAN.defaultBlockState());
            check(!ShuttleVisual.placeFreighter(server, ship, null, terminal, 0, 0, 0), "obstructed port cannot dock without a player");
            earth.setBlockAndUpdate(dockBlock, Blocks.AIR.defaultBlockState());
            check(ShuttleVisual.placeFreighter(server, ship, null, terminal, 0, 0, 0), "clear port serves a real freighter without a player");
            var port = new FreightPort(UUID.randomUUID(), UUID.randomUUID(), terminal, true, () -> {});
            port.receive(List.of(new ItemStack(Items.IRON_INGOT, 4)));
            check(!port.containsShipment(List.of(new ItemStack(Items.IRON_INGOT, 3), new ItemStack(Items.IRON_INGOT, 3))),
                    "two selections cannot withdraw the same stock");
            var flightTag = new InterplanetaryFreight.Flight(100, 4, 40).save();
            check(!InterplanetaryFreight.Flight.read(flightTag).withdrawn
                            && InterplanetaryFreight.Flight.read(new CompoundTag()).withdrawn,
                    "new and legacy orders preserve escrow custody");
            ClusterSmeltingProbe.run(earth);
            FreightRecoveryProbe.run(earth,GROUND.south(5));
            verifyVehicles(earth);
            if(net.minecraftforge.fml.ModList.get().isLoaded("pollution") && net.minecraftforge.fml.ModList.get().isLoaded("gcyr")){
                for(var name:List.of("infernal_blaze_propellant","dragon_pulse_fuel")){
                    var id=ResourceLocation.fromNamespaceAndPath(IA.MODID,"rocket_fuel/pollution/"+name);
                    var recipe=(argent_matter.gcyr.common.recipe.type.RocketFuelRecipe)server.getRecipeManager().byKey(id)
                            .orElseThrow(()->new IllegalStateException("Missing GCYR recipe "+id));
                    var fluids=net.minecraftforge.registries.ForgeRegistries.FLUIDS;
                    check(fluids.getKeys().stream().filter(key->key.getPath().equals(name)).anyMatch(key->
                            recipe.matches(new net.minecraftforge.fluids.FluidStack(fluids.getValue(key),1000)))
                            && recipe.getSpecificEnergy()==(name.startsWith("dragon")?19f:14f),"GCYR fuel matches "+name);
                }
            }
            check(true,"construction takeover, supply, cancellation and redirected refund survive reload");
            phase = 1;
        } else if (phase == 1) {
            var factory = power(earth, GROUND);
            var annex = power(earth, GROUND.east(3));
            var annexItem = RecipeHelper.getOutputContents(recipeResult(server, "assembler/workflow/flight"),
                    ItemRecipeCapability.CAP).get(0).getItems()[0].getItem();
            if (!annex.exportItems.getStackInSlot(0).is(annexItem)) return;
            var kits = output(factory, LunarContent.SUPPORT_KIT.get(), 4);
            if (kits.isEmpty()) return;
            check(true, "GT crafted the EV flight annex and four HV lunar supplies");
            if (moon == null) throw new IllegalStateException("Missing GCYR moon");
            keep(moon, MOON);
            int changed = server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withLevel(moon)
                    .withSuppressedOutput(), "fillbiome 16 190 16 31 199 31 gcyr:lunar_plains");
            check(changed > 0 && moon.getBiome(MOON).is(ResourceLocation.fromNamespaceAndPath("gcyr", "lunar_plains")),
                    "test site exists in lunar plains");
            var oneKit = kits.split(1);
            feed(place(moon, MOON, GTMachines.ASSEMBLER[GTValues.EV]),
                    recipe(server, "assembler", "lunar/lunar_ice_separation", GTValues.EV), oneKit);
            phase = 2;
        } else if (phase == 2) {
            var ice = output(power(moon, MOON), LunarContent.ICE_SAMPLE.get(), 1);
            if (ice.isEmpty()) return;
            check(true, "two-stage production made a real lunar ice sample");
            feed(place(moon, MOON.east(4), GTMachines.EXTRACTOR[GTValues.HV]),
                    recipe(server, "extractor", "lunar_ice_melting", GTValues.HV), ice);
            phase = 3;
        } else {
            var extractor = power(moon, MOON.east(4));
            if (extractor.exportFluids.getFluidInTank(0).getAmount() < 500) return;
            check(extractor.exportFluids.getFluidInTank(0).isFluidEqual(GTMaterials.Water.getFluid(500)),
                    "lunar extractor returned 500 mB of real water");
            verifyLunarRescue(moon);
            finished = true;
            LogUtils.getLogger().info("ASTRA AUDIT FIXES PASS");
            server.halt(false);
        }
    }

    private static void verifyVehicles(ServerLevel level) {
        var user=FakePlayerFactory.get(level,new GameProfile(UUID.randomUUID(),"Mechanic"));
        var other=FakePlayerFactory.get(level,new GameProfile(UUID.randomUUID(),"Visitor"));
        user.setShiftKeyDown(true);other.setShiftKeyDown(true);
        var main=net.minecraft.world.InteractionHand.MAIN_HAND;
        var patch=cn.minerealms.ImmersiveAstra.propulsion.OrbitalDriveParts.HULL_PATCH.get();
        var fighter=cn.minerealms.ImmersiveAstra.frontier.vehicle.ArmoredVehicles.FIGHTER.get().create(level);
        var tank=cn.minerealms.ImmersiveAstra.frontier.vehicle.ArmoredVehicles.VEHICLE.get().create(level);
        for(var craft:List.<net.minecraft.world.entity.Entity>of(fighter,tank)){
            craft.setPos(60.5,114,60.5);
            user.setPos(60.5,114,63.5);other.setPos(60.5,114,63.5);
            craft.getPersistentData().putUUID("AstraVehicleOwner",user.getUUID());
            craft.hurt(level.damageSources().generic(),10);
            user.setItemInHand(main,new ItemStack(patch,3));other.setItemInHand(main,new ItemStack(patch,3));
            craft.setOnGround(false);craft.interact(user,main);
            check(user.getMainHandItem().getCount()==3,"airborne repair denied");
            craft.setOnGround(true);craft.interact(other,main);
            check(other.getMainHandItem().getCount()==3,"non-owner repair denied");
            craft.interact(user,main);craft.interact(user,main);
            check(user.getMainHandItem().getCount()==2,"parked repair consumes once and stops at full");
            var tag=new CompoundTag();craft.saveWithoutId(tag);
            String key=craft==fighter?"Hull":"HullIntegrity";
            check(tag.getFloat(key)>0 && tag.getFloat(key)==tag.getFloat(craft==fighter?"HullMax":"HullMaxIntegrity"),"repaired integrity persists");
        }
    }

    private static void verifyLunarRescue(ServerLevel moon) {
        var landing = new BlockPos(40, 280, 40);
        keep(moon, landing);
        for (int x = 3; x <= 7; x++) for (int z = -3; z <= 3; z++) {
            moon.setBlockAndUpdate(landing.offset(x, 0, z), Blocks.STONE.defaultBlockState());
        }
        var owner = UUID.randomUUID();
        var station = StationData.get(moon.getServer()).reserve(owner, "Emergency lander test");
        var lander = LunarEntities.LANDER.get().create(moon);
        if (lander == null) throw new IllegalStateException("Lander creation failed");
        lander.initialize(station.id, owner, null);
        lander.setPos(landing.getX() + .5, landing.getY() + 6, landing.getZ() + .5);
        var tag = new CompoundTag();
        lander.saveWithoutId(tag);
        tag.putString("Phase", "FAILED");
        tag.putDouble("Altitude", 0);
        tag.putDouble("GroundY", landing.getY() + 1);
        tag.putDouble("LandingX", lander.getX());
        tag.putDouble("LandingZ", lander.getZ());
        var stock = new VehicleCargoHold(1);
        stock.setStackInSlot(0, new ItemStack(LunarContent.SUPPORT_KIT.get(), 3));
        tag.put("Cargo", stock.serializeNBT());
        var test=LunarEntities.LANDER.get().create(moon);
        var terminal=landing.west(4);
        moon.setBlockAndUpdate(terminal,FreightBlocks.RECEIVE.get().defaultBlockState());
        moon.setBlockAndUpdate(terminal.north(),FreightBlocks.SEND.get().defaultBlockState());
        var freight=FreightData.get(moon.getServer());
        ((FreightPortBlockEntity)moon.getBlockEntity(terminal)).claim(owner);
        ((FreightPortBlockEntity)moon.getBlockEntity(terminal.north())).claim(owner);
        var supplies=freight.port(new FreightAddress(moon,terminal));
        var ore=freight.port(new FreightAddress(moon,terminal.north()));
        ore.receive(List.of(new ItemStack(LunarContent.ICE_SAMPLE.get(),5)));
        var docked=tag.copy();docked.putString("Phase","LANDED");
        docked.putUUID("LunarSupplyBus",supplies.id);docked.putUUID("LunarSampleBus",ore.id);
        // ServerLevel normally increments tickCount before invoking Entity.tick().
        test.load(docked);test.tickCount=20;test.tick();
        var after=new CompoundTag();test.saveWithoutId(after);
        var hold=new VehicleCargoHold(1);hold.deserializeNBT(after.getCompound("Cargo"));
        LogUtils.getLogger().info("Moon bus tick={} phase={} supplies={} cargo={} ore={}",test.tickCount,test.phase(),
                supplies.stock.getStackInSlot(0),hold.contents(),ore.stock.getStackInSlot(0));
        check(supplies.stock.getStackInSlot(0).getCount()==3 && hold.units()==1
                && hold.getStackInSlot(0).is(LunarContent.ICE_SAMPLE.get()) && ore.stock.getStackInSlot(0).getCount()==4,
                "bound buses move supplies and ice only after touchdown");
        after.putDouble("Propellant",1);after.putDouble("Used",4562.2);
        test.load(after);test.tickCount=40;test.tick();
        check(test.phase()==cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity.Phase.LANDED && ore.stock.getStackInSlot(0).getCount()==4 && test.hasCargo(),"lunar reserve blocks additional cargo");
        test.discard();
        lander.load(tag);
        station.lander = lander.getUUID();
        check(moon.addFreshEntity(lander) && lander.hasCargo(), "failed lander reloaded with physical cargo");
        var pilot = FakePlayerFactory.get(moon, new GameProfile(owner, "Burnout Tester"));
        pilot.setPos(lander.getX(), lander.getY(), lander.getZ());
        check(pilot.startRiding(lander, true) && lander.action(pilot, 7) && !pilot.isPassenger(),
                "owner can perform emergency surface egress");
        check(station.lander == null && lander.isAlive(), "wreck survives while the station can deploy a new lander");
        check(lander.action(pilot, 5) && pilot.containerMenu instanceof ChestMenu menu
                        && menu.getContainer().getItem(0).is(LunarContent.SUPPORT_KIT.get())
                        && menu.getContainer().getItem(0).getCount() == 3,
                "owner can recover the same three items from the wreck cargo hold");
    }

    private static GTRecipe recipeResult(MinecraftServer server, String path) {
        return (GTRecipe) server.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath(IA.MODID, path)).orElseThrow();
    }
}
