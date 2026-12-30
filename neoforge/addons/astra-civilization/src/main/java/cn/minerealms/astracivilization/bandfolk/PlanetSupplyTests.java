package cn.minerealms.astracivilization.bandfolk;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class PlanetSupplyTests {
    @GameTest(template="hand_meadow",batch="bandfolk_migration",timeoutTicks=600)
    public static void onlySignedTripMovesTheOriginalHand(GameTestHelper test) {
        if (!net.neoforged.fml.ModList.get().isLoaded("immersiveastra")) {
            com.mojang.logging.LogUtils.getLogger().info("Skipping migration fixture without Immersive Astra");
            test.succeed();
            return;
        }
        var from=test.getLevel();
        var to=from.getServer().getLevel(Level.NETHER);
        test.assertTrue(to!=null,"Missing destination level");
        var home=new BlockPos(4,2,4);
        test.setBlock(home,Blocks.BARREL);
        var at=new BlockPos(40,135,40);
        // A test-only landing above the Nether roof, in one fresh chunk.
        var chunk=new net.minecraft.world.level.ChunkPos(at);
        var ticket=net.minecraft.server.level.TicketType.create("bandfolk_test_arrival",
                java.util.Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong),640);
        to.getChunkSource().addRegionTicket(ticket,chunk,2,chunk,true);
        // ChunkMap.prepareEntityTickingChunk waits for a radius-two square of
        // FULL chunks. Synchronously prepare the fixture, not just its center.
        var area=net.minecraft.world.level.ChunkPos.rangeClosed(chunk,2).toList();
        for (var neighbor:area)
            to.getChunk(neighbor.x,neighbor.z);
        to.resetEmptyTime();
        long start=to.getGameTime();
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(to.isPositionEntityTicking(at) && to.areEntitiesLoaded(chunk.toLong()),
                        "Waiting for the destination to track entities: "+chunk
                                +" ticking="+to.isPositionEntityTicking(at)+" loaded="+to.areEntitiesLoaded(chunk.toLong())
                                +" netherTicks="+(to.getGameTime()-start)
                                +" full="+area.stream().filter(pos->to.getChunkSource().getChunkNow(pos.x,pos.z)!=null).count()))
                .thenExecute(() -> {
                    try {
                        verifyMigration(test,from,to,home,at);
                    } finally {
                        to.getChunkSource().removeRegionTicket(ticket,chunk,2,chunk,true);
                    }
                }).thenSucceed();
    }

    private static void verifyMigration(GameTestHelper test,ServerLevel from,ServerLevel to,BlockPos home,BlockPos at) {
        for (var p:BlockPos.betweenClosed(at.offset(-4,-1,-4),at.offset(4,-1,4)))
            to.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
        to.setBlockAndUpdate(at,Blocks.BARREL.defaultBlockState());
        var band=new BandData.Band(UUID.randomUUID());
        var data=BandData.get(from);
        data.add(band);
        var anchor=hire(test,band,home.south());
        var hand=hire(test,band,home.east());
        var id=hand.getUUID();
        var suit=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("immersiveastra:hv_eva_kit")));
        test.assertTrue(!suit.isEmpty(),"Migration requires the IA equipment bridge");
        CustomData.update(DataComponents.CUSTOM_DATA,suit,tag->tag.putLong("EvaEnergyEU",1600000));
        hand.setItemSlot(EquipmentSlot.CHEST,suit);
        hand.valuables.setItem(0,new ItemStack(Items.EMERALD,7));
        var office=new CompoundTag();
        var bases=new CompoundTag();
        var source=depot(bases,from,test.absolutePos(home),band);
        var destination=depot(bases,to,at,band);
        bases.getCompound(source.getString("World")).putInt("Stay",1);
        office.put("Bases",bases);
        office.putBoolean("Run",true);
        office.putBoolean("Network",true);
        var rules=new ListTag();
        office.put("Rules",rules);
        band.workOrder.put("Office",office);
        var offer=new CompoundTag();
        offer.putUUID("Id",UUID.randomUUID());
        offer.putUUID("Issuer",band.commander);
        offer.putUUID("Port",UUID.randomUUID());
        offer.put("Depot",source.copy());
        offer.put("Destination",source.copy());
        var request=new CompoundTag();
        request.putUUID("Id",UUID.randomUUID());
        request.putUUID("Issuer",band.commander);
        request.put("Depot",destination.copy());
        var town=new CompoundTag();
        town.putUUID("Id",UUID.randomUUID());
        town.putUUID("Issuer",band.commander);
        town.putBoolean("Charter",true);
        town.putInt("Population",1);
        town.put("Depot",destination.copy());
        rules.add(offer);
        rules.add(request);
        rules.add(town);
        long now=from.getGameTime();
        var status=new CompoundTag();
        status.putUUID("Flight",UUID.randomUUID());
        status.putBoolean("Authorized",true);
        status.putBoolean("Boarding",true);
        ColonyMigration.reconcile(to,band,office,request,offer,status,now);
        test.assertTrue(ColonyMigration.waiting(hand) && !ColonyMigration.waiting(anchor),
                "The crew did not reserve exactly one seat: "+town);
        status.putBoolean("Boarding",false);
        status.putLong("Signed",5);
        hand.load(hand.saveWithoutId(new CompoundTag()));
        var restored=BandData.load(data.save(new CompoundTag())).owned(band.commander);
        var savedOffice=restored.workOrder.getCompound("Office");
        var savedRules=savedOffice.getList("Rules",10);
        var savedTown=savedRules.getCompound(2);
        ColonyMigration.reconcile(to,restored,savedOffice,savedRules.getCompound(1),savedRules.getCompound(0),status,now+1);
        test.assertTrue(from.getEntity(id)==hand && to.getEntity(id)==null && savedTown.contains("Passengers")
                && hand.valuables.countItem(Items.EMERALD)==7,"Partial signature or reload displaced the passenger");
        status.putBoolean("Authorized",false);
        ColonyMigration.reconcile(to,band,office,request,offer,status,now+2);
        test.assertTrue(!ColonyMigration.waiting(hand) && !town.contains("Passengers") && from.getEntity(id)==hand,
                "Revoked trip retained a seat or moved the passenger");
        status.putBoolean("Authorized",true);
        status.putBoolean("Boarding",true);
        status.putUUID("Flight",UUID.randomUUID());
        ColonyMigration.reconcile(to,band,office,request,offer,status,now+3);
        status.putBoolean("Boarding",false);
        status.putLong("Signed",10);
        status.putUUID("Landed",status.getUUID("Flight"));
        ColonyMigration.reconcile(to,band,office,request,offer,status,now+4);
        ColonyMigration.reconcile(to,band,office,request,offer,status,now+5);
        var destinationEntity=to.getEntity(id);
        test.assertTrue(destinationEntity instanceof HandEntity,"Passenger not tracked at destination: "+town
                +" sourceRemoved="+hand.isRemoved()+" source="+from.getEntity(id));
        var moved=(HandEntity)destinationEntity;
        test.assertTrue(id.equals(moved.getUUID()) && moved.valuables.countItem(Items.EMERALD)==7
                && moved.getItemBySlot(EquipmentSlot.CHEST).is(suit.getItem()),
                "Passenger identity or backpack changed: "+moved.getUUID()+" "+moved.valuables);
        test.assertTrue(!ColonyMigration.waiting(moved) && from.getEntity(id)==null && town.getInt("Moved")==1
                && !town.contains("Passengers") && from.getEntity(anchor.getUUID())==anchor,
                "Duplicate passenger, surviving ticket or missing watchman: "+town);
        moved.discard();
        anchor.discard();
        data.removeHand(band,id);
        data.removeHand(band,anchor.getUUID());
        data.removeEmptyBand(band);
    }

    private static HandEntity hire(GameTestHelper test,BandData.Band band,BlockPos pos) {
        var hand=(HandEntity)test.spawn(EntityType.VILLAGER,pos);
        var member=new BandData.Member("Crew",BandData.Profession.HAULER,BandData.TradeTheme.FIELD);
        BandData.get(test.getLevel()).addHand(band,hand.getUUID(),member);
        hand.syncBand(band,member);
        hand.setHealth(hand.getMaxHealth());
        return hand;
    }

    private static CompoundTag depot(CompoundTag bases,ServerLevel level,BlockPos pos,BandData.Band band) {
        var base=new CompoundTag();
        CrewOrders.bind(base,"仓库",level,pos,Direction.UP);
        var mark=base.getCompound("仓库");
        mark.putUUID("Issuer",band.commander);
        bases.put(mark.getString("World"),base);
        return mark;
    }

    @GameTest(template="hand_meadow",batch="bandfolk_base")
    public static void passengerTicketSurvivesReloadAndRevocation(GameTestHelper test) {
        var hand=(HandEntity)test.spawn(EntityType.VILLAGER,new BlockPos(4,2,4));
        var id=hand.getUUID();
        var trip=UUID.randomUUID();
        var roster=new ListTag();
        hand.valuables.setItem(0,new ItemStack(Items.EMERALD,7));
        ColonyMigration.reserve(hand,trip,test.getLevel().getGameTime(),roster);
        var manifest=new CompoundTag();
        manifest.putUUID("Flight",trip);
        manifest.put("Roster",roster);
        var town=new CompoundTag();
        town.put("Passengers",manifest);
        var saved=hand.saveWithoutId(new CompoundTag());
        hand.load(saved);
        test.assertTrue(ColonyMigration.waiting(hand) && ColonyMigration.ticket(hand,trip)
                && !ColonyMigration.ticket(hand,UUID.randomUUID()),"Passenger lost the original flight or accepted a foreign one");
        ColonyMigration.cancel(test.getLevel(),town,"撤权");
        test.assertTrue(!ColonyMigration.waiting(hand) && !town.contains("Passengers")
                && id.equals(hand.getUUID()) && hand.valuables.countItem(Items.EMERALD)==7,
                "Revocation moved the passenger or changed the inventory");
        test.succeed();
    }

    @GameTest(template="hand_meadow",batch="bandfolk_base")
    public static void constructionUsesRealStockOnce(GameTestHelper test) {
        var level=test.getLevel();
        var home=new BlockPos(4,2,4);
        var hand=(HandEntity)test.spawn(EntityType.VILLAGER,home.south());
        test.setBlock(home,Blocks.BARREL);
        var band=new BandData.Band(UUID.randomUUID());
        var member=new BandData.Member("Builder",BandData.Profession.HAULER,BandData.TradeTheme.FIELD);
        var data=BandData.get(level);
        data.add(band);
        data.addHand(band,hand.getUUID(),member);
        hand.syncBand(band,member);
        var depot=new CompoundTag();
        CrewOrders.bind(depot,"仓库",level,test.absolutePos(home),Direction.UP);
        var mark=depot.getCompound("仓库");
        mark.putUUID("Issuer",band.commander);
        var bases=new CompoundTag();
        bases.put(mark.getString("World"),depot);
        var office=new CompoundTag();
        office.put("Bases",bases);
        office.putBoolean("Run",true);
        band.workOrder.put("Office",office);
        var rules=new ListTag();
        office.put("Rules",rules);
        var rule=new CompoundTag();
        rule.putUUID("Id",UUID.randomUUID());
        rule.putUUID("Issuer",band.commander);
        rule.put("Depot",mark.copy());
        rule.putString("Mode","建设");
        var sample=new ItemStack(Items.STONE_BRICKS);
        rule.put("Sample",sample.save(level.registryAccess()));
        var center=new BlockPos(7,2,5);
        for (var cell:BaseWorks.cells("平台")) {
            test.setBlock(center.offset(cell).below(),Blocks.STONE);
            test.setBlock(center.offset(cell),Blocks.AIR);
        }
        test.assertTrue(BaseWorks.validate(level,null,band,rule,sample,test.absolutePos(center),"平台")==null,
                "The platform site was rejected");
        rules.add(rule);
        var local=PlanetSupply.store(level,band,test.absolutePos(home));
        test.assertTrue(local!=null,"Depot unavailable");
        local.setItem(0,new ItemStack(Items.STONE_BRICKS,9));
        test.assertTrue(PlanetSupply.tick(level,hand,band) && local.isEmpty(),"Builder did not collect real stock");
        var saved=hand.saveWithoutId(new CompoundTag());
        hand.load(saved);
        test.setBlock(center.offset(BaseWorks.cells("平台").getFirst()),Blocks.OBSIDIAN);
        test.assertTrue(PlanetSupply.tick(level,hand,band) && local.countItem(Items.STONE_BRICKS)==9
                && rule.getInt("Placed")==0,"Blocked construction failed to return the full load");
        test.setBlock(center.offset(BaseWorks.cells("平台").getFirst()),Blocks.AIR);
        rule.remove("After");
        test.assertTrue(PlanetSupply.tick(level,hand,band),"Builder did not resume after the obstruction");
        for (var cell:BaseWorks.cells("平台")) {
            // Keep the worker clear of the depot and earlier placements.
            var target=test.absolutePos(center.offset(cell));
            hand.moveTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(target.above()));
            test.assertTrue(PlanetSupply.tick(level,hand,band) && level.getBlockState(target).is(Blocks.STONE_BRICKS),
                    "Builder failed at "+cell+" "+rule);
        }
        test.assertTrue(rule.getBoolean("Done") && rule.getInt("Placed")==9 && local.isEmpty()
                && !PlanetSupply.tick(level,hand,band),"Completed platform was charged a second time");
        data.removeHand(band,hand.getUUID());
        data.removeEmptyBand(band);
        hand.discard();
        test.succeed();
    }
}
