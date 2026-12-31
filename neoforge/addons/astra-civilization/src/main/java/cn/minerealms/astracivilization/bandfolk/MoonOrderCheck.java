package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.minecraft.core.registries.BuiltInRegistries;

/** Uses actual ships, rider transfer, suit drain, habitat and inventories. Flight phases are staged by the fixture. */
final class MoonOrderCheck {
    final GameTestHelper t;
    final ServerLevel moon;
    final BlockPos at, device;
    final BandData.Band band;
    final Entity ship;
    final Container warehouse;
    final FakePlayer pilot;
    final Set<ChunkPos> forced = new HashSet<>();
    final UUID first, second;
    final ItemStack wire;
    private static final String ROOT = "cn.minerealms.ImmersiveAstra.";
    private boolean equipped, airLoss, returned;
    private long start;

    static Entity vehicle(String id,ServerLevel level) {
        return Objects.requireNonNull(BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse("immersiveastra:"+id))).create(level);
    }

    static ItemStack suit() {
        var armor = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("immersiveastra:hv_eva_kit")));
        armor.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag().putLong("EvaEnergyEU",1600000);
        return armor;
    }

    private final boolean economy;

    MoonOrderCheck(GameTestHelper t,BandData.Band band,HandEntity one,HandEntity two,BlockPos pad,ItemStack wire,boolean economy)
            throws ReflectiveOperationException {
        this.t=t;
        this.economy=economy;
        this.band=band;
        this.wire=wire;
        first=one.getUUID();
        second=two.getUUID();
        var earth=t.getLevel();
        moon=java.util.stream.StreamSupport.stream(earth.getServer().getAllLevels().spliterator(),false)
                .filter(CrewSpace::moon).findFirst().orElseThrow(()->new IllegalStateException("No bound Moon"));
        at=new BlockPos(1032,moon.getMaxBuildHeight()-48,1032);
        for(var pos:BlockPos.betweenClosed(at.offset(-10,-1,-10),at.offset(21,-1,10))) {
            var chunk=new ChunkPos(pos);
            if (moon.setChunkForced(chunk.x,chunk.z,true)) forced.add(chunk);
            moon.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        }
        device=at.east(11);
        for (var pos:BlockPos.betweenClosed(device.offset(0,0,-2),device.offset(5,3,2)))
            if (pos.getY()==device.getY()+3 || pos.getX()==device.getX() || pos.getX()==device.getX()+5
                    || Math.abs(pos.getZ()-device.getZ())==2) moon.setBlockAndUpdate(pos,Blocks.GLASS.defaultBlockState());
        var block=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("immersiveastra:habitat_regulator"));
        moon.setBlockAndUpdate(device,block.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING,Direction.EAST));
        var controller=moon.getBlockEntity(device);
        var tag=controller.saveWithoutMetadata(NeoCivilCompat.REGISTRIES);
        tag.putUUID("Owner",band.commander);
        tag.putBoolean("Electrolysis",true);
        tag.putInt("Energy",1000000);
        controller.loadWithComponents(tag, NeoCivilCompat.REGISTRIES);
        CrewOrders.bind(band.workOrder,"供氧机",moon,device,Direction.WEST);
        warehouse=CrewOrderTests.box(moon,band,"基地仓",at.east(10).south(4),ItemStack.EMPTY);
        // GameTests share the real Moon dimension. A previous flight can leave a
        // barrel here, even though the overworld structure was reset.
        warehouse.clearContent();
        if (economy) {
            warehouse.setItem(0,new ItemStack(Items.WATER_BUCKET));
            warehouse.setItem(1,new ItemStack(Items.WATER_BUCKET));
            Demand.configure(band,band.commander,new String[]{"基地领用","1","2"},new ItemStack(Items.WATER_BUCKET));
        }
        var groundPilot=new FakePlayer(earth,new com.mojang.authlib.GameProfile(band.commander,"CrewCaptain"));
        groundPilot.moveTo(pad,0,0);
        earth.addNewPlayer(groundPilot);
        var carrier=vehicle("hv_unmanned_rocket",earth);
        var kind=Class.forName(ROOT+"hv.HvVehicle");
        carrier.getClass().getMethod("initialize",kind,UUID.class,BlockPos.class,Vec3.class,float.class)
                .invoke(carrier,kind.getField("C20").get(null),band.commander,pad,Vec3.atBottomCenterOf(pad),0f);
        earth.addFreshEntity(carrier);
        t.assertTrue(groundPilot.startRiding(carrier,true),"Cannot seat pilot");
        one.setItemSlot(EquipmentSlot.CHEST,suit());
        String message=CrewSpace.board(groundPilot,band);
        t.assertTrue(carrier.hasPassenger(one) && carrier.hasPassenger(two) && carrier.getPassengers().size()==3,"C20 rejected crew "+message);
        var lander=vehicle("lunar_lander",earth);
        var nbt=lander.saveWithoutId(new CompoundTag());
        nbt.putUUID("Owner",band.commander);
        nbt.putUUID("Station",UUID.randomUUID());
        nbt.putString("Phase","LANDED");
        nbt.putDouble("Energy",200000);
        nbt.putDouble("Oxygen",900);
        nbt.putDouble("GroundY",at.getY());
        lander.load(nbt);
        lander.moveTo(pad.east(4),0,0);
        earth.addFreshEntity(lander);
        Class.forName(ROOT+"lunar.CrewSeats").getMethod("follow",Entity.class,Entity.class,UUID.class)
                .invoke(null,carrier,lander,band.commander);
        t.assertTrue(lander.getPassengers().size()==2,"Lander transfer lost riders");
        groundPilot.stopRiding();
        earth.removePlayerImmediately(groundPilot,Entity.RemovalReason.DISCARDED);
        carrier.discard();
        ship=(Entity)Class.forName(ROOT+"lunar.SpaceTransit").getMethod("move",Entity.class,ServerLevel.class,Vec3.class)
                .invoke(null,lander,moon,Vec3.atBottomCenterOf(at));
        t.assertTrue(ship!=null && ship.getPassengers().size()==2 && earth.getEntity(first)==null && earth.getEntity(second)==null,
                "Cross-dimensional transfer lost or duplicated crew");
        pilot=new FakePlayer(moon,new com.mojang.authlib.GameProfile(band.commander,"CrewCaptain"));
        pilot.moveTo(at.east(6),0,0);
        moon.addNewPlayer(pilot);
        start=moon.getGameTime();
    }

    boolean update() {
        var j=band.workOrder.getCompound("Job");
        var a=(HandEntity)moon.getEntity(first);
        var b=(HandEntity)moon.getEntity(second);
        if (a==null || b==null) return false;
        if (!airLoss && !a.isPassenger() && b.isPassenger()) {
            a.getItemBySlot(EquipmentSlot.CHEST).getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag().putInt("UsedSeconds",1785);
            airLoss=true;
        }
        if (airLoss && !returned && ship.hasPassenger(a)) {
            t.assertTrue(a.jobs.freight.countItem(wire.getItem())==16 && b.isPassenger()
                    && j.getCompound("A").getBoolean("Retreat"),"Missing cargo or retreat at low oxygen");
            pilot.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,suit());
            String result=CrewSpace.resupply(pilot,band);
            t.assertTrue(CrewSpace.air(a)>=90 && pilot.getMainHandItem().getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag().getInt("UsedSeconds")>=1785,
                    "Depleted suit was not returned "+result);
            returned=true;
        }
        if (returned && !equipped && !a.isPassenger() && b.isPassenger() && moon.getGameTime()-start>45) {
            pilot.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,suit());
            String swap=CrewSpace.resupply(pilot,band);
            t.assertTrue(CrewSpace.air(b)>=90 && pilot.getMainHandItem().getItem()!=suit().getItem(), "Suit exchange failed "+swap);
            equipped=true;
        }
        if (j.getBoolean("Active")) return false;
        t.assertTrue(returned && equipped && j.getBoolean("ServiceDone") && j.getInt("Filled")==1000 && j.getInt("Delivered")==16
                && warehouse.countItem(wire.getItem())==16 && warehouse.countItem(Items.BUCKET)==1
                && warehouse.countItem(Items.IRON_PICKAXE)==1 && warehouse.countItem(Items.WATER_BUCKET)==(economy?1:0)
                && (!economy || j.getInt("BaseTaken")==1 && warehouse.countItem(Items.TORCH)==1
                && band.workOrder.getList("BaseSupply",10).getCompound(0).getInt("Amount")==1)
                && a.jobs.freight.isEmpty() && b.jobs.freight.isEmpty() && CrewSpace.air(a)<1800,
                "Moon balances incorrect "+CrewOrders.summary(band.workOrder)+" water="+warehouse.countItem(Items.WATER_BUCKET)
                +" kits="+warehouse.countItem(Items.IRON_PICKAXE)+" empty="+warehouse.countItem(Items.BUCKET)
                +" torches="+warehouse.countItem(Items.TORCH)+" rules="+band.workOrder.getList("BaseSupply",10));
        if (economy) com.mojang.logging.LogUtils.getLogger().info(
                "ORDER_SUPPLY_OK cost=2 tape=1 torch=1 crew=2 waterWithdrawals=1 waterReserve=1 wire=16");
        com.mojang.logging.LogUtils.getLogger().info("ORDER_MOON_OK seats=2 uid=2 retreat=true suitWait={} filled=1000 wire=16 tank={}",
                equipped,j.getString("Readings"));
        moon.removePlayerImmediately(pilot,Entity.RemovalReason.DISCARDED);
        a.discard();b.discard();ship.discard();
        for(var chunk:forced)moon.setChunkForced(chunk.x,chunk.z,false);
        return true;
    }
}
