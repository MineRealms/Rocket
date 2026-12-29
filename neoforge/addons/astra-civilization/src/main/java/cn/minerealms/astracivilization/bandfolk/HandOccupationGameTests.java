package cn.minerealms.astracivilization.bandfolk;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static cn.minerealms.astracivilization.bandfolk.BandData.*;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class HandOccupationGameTests {
    // Keep NPC movement deterministic; call the same server jobs and merchant menu used by the live AI.
    private static final class Crew implements AutoCloseable {
        final ServerLevel level;
        final BandData data;
        final Band band;
        HandEntity hand;

        Crew(GameTestHelper test, Profession role, BlockPos standing) {
            level=test.getLevel();
            data=BandData.get(level);
            band=new Band(UUID.randomUUID());
            data.add(band);
            hand=(HandEntity)EntityType.VILLAGER.create(level);
            hand.moveTo(standing.getX()+0.5,standing.getY(),standing.getZ()+0.5,0,0);
            var member=new Member("Occupation check",role,TradeTheme.FIELD);
            data.addHand(band,hand.getUUID(),member);
            hand.syncBand(band,member);
        }

        @Override public void close() {
            data.removeHand(band,hand.getUUID());
            band.playerMembers.removeIf(id->!id.equals(band.commander));
            data.removeEmptyBand(band);
        }

        GlobalPos point(BlockPos pos) { return GlobalPos.of(level.dimension(),pos); }
    }

    private static int proved(HandEntity hand,String skill) {
        return hand.getPersistentData().getCompound("AstraLifeMap").getCompound("Practice")
                .getCompound(skill).getInt("Proved");
    }

    private static Container barrel(ServerLevel level,BlockPos pos) {
        level.setBlockAndUpdate(pos,Blocks.BARREL.defaultBlockState());
        var storage = BandService.container(level,GlobalPos.of(level.dimension(),pos));
        storage.clearContent();
        return storage;
    }

    @GameTest(template="job_yard")
    public static void farmhandReplantsOnlyAuthorizedMatureCrop(GameTestHelper test) {
        var level = test.getLevel();
        // The first cursor cell is the NW corner of a marked 9x9 plot.
        BlockPos center = test.absolutePos(new BlockPos(5, 1, 5));
        BlockPos crop = center.offset(-4, 1, -4);
        BlockPos immature = crop.east(), outside = crop.west();
        var wheat = (CropBlock) Blocks.WHEAT;
        var soil = Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7);
        level.setBlockAndUpdate(center, soil);
        var cropPositions = new BlockPos[]{crop, immature, outside};
        for (BlockPos spot : cropPositions) level.setBlockAndUpdate(spot.below(), soil);
        level.setBlockAndUpdate(crop.above(2), Blocks.SEA_LANTERN.defaultBlockState());

        // Harvesting updates neighboring blocks. Every test crop must survive those updates.
        test.startSequence().thenWaitUntil(() -> {
            for (BlockPos spot : cropPositions) {
                test.assertTrue(wheat.defaultBlockState().canSurvive(level, spot),
                        "Soil or lighting not ready at " + spot.toShortString());
            }
        }).thenExecute(() -> {
            for (BlockPos spot : cropPositions) {
                level.setBlockAndUpdate(spot, wheat.getStateForAge(spot.equals(immature) ? 3 : 7));
            }
            assertWheat(test, crop, 7, "mature wheat setup");
            assertWheat(test, immature, 3, "immature wheat setup");
            assertWheat(test, outside, 7, "out-of-bounds wheat setup");

            var box = barrel(level, crop.south());
            try (var crew = new Crew(test, Profession.FARMHAND, crop)) {
                crew.band.strongbox = crew.point(crop.south());
                crew.band.farmCenter = crew.point(center);
                crew.hand.jobs.work(crew.hand);
                assertWheat(test, crop, 7, "a farmhand without seed harvested anyway");
                test.assertTrue(proved(crew.hand,"GATHER")==0,"Missing seed counted as a harvest");
            }

            try (var crew = new Crew(test, Profession.FARMHAND, crop)) {
                crew.band.strongbox = crew.point(crop.south());
                crew.band.farmCenter = crew.point(center);
                box.setItem(0, new ItemStack(Items.WHEAT_SEEDS, 2));
                var wild = (HandEntity)EntityType.VILLAGER.create(level);
                wild.setProfession(Profession.FARMHAND);
                wild.moveTo(crew.hand.position());
                wild.jobs.work(wild);
                assertWheat(test, crop, 7, "unhired farmer changed mature wheat");
                test.assertTrue(box.countItem(Items.WHEAT_SEEDS) == 2, "unhired farmer used seeds");

                crew.hand.jobs.work(crew.hand);
                assertWheat(test, crop, 0, "mature wheat was not replanted");
                test.assertTrue(proved(crew.hand,"GATHER")==1 && proved(wild,"GATHER")==0,
                        "Harvest recorded for the wrong worker");
                test.assertTrue(box.countItem(Items.WHEAT_SEEDS) == 1 && level.getBlockState(crop.below()).is(Blocks.FARMLAND),
                        "seed debit or farmland was incorrect");
                assertWheat(test, immature, 3, "immature wheat was changed");
                assertWheat(test, outside, 7, "out-of-bounds wheat was changed");
            }
        }).thenSucceed();
    }


    @GameTest(template="job_yard", batch="agriculture_supply", timeoutTicks=160)
    public static void farmhandCarriesRealSeedAcrossReload(GameTestHelper test) {
        seedTrip(test, false);
    }

    @GameTest(template="job_yard", batch="agriculture_supply", timeoutTicks=160)
    public static void farmhandKeepsSeedWhenFarmPermissionIsRevoked(GameTestHelper test) {
        seedTrip(test, true);
    }

    private static void seedTrip(GameTestHelper test, boolean revoke) {
        var level = test.getLevel();
        var center = test.absolutePos(new BlockPos(5, 1, 5)).atY(level.getMaxBuildHeight() - 74);
        var crop = center.offset(-4, 1, -4);
        var source = crop.east(8);
        var wheat = (CropBlock) Blocks.WHEAT;
        var soil = Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7);
        level.setBlockAndUpdate(center, soil);
        level.setBlockAndUpdate(crop.below(), soil);
        level.setBlockAndUpdate(crop.above(2), Blocks.SEA_LANTERN.defaultBlockState());
        var box = barrel(level, source);
        box.setItem(0, new ItemStack(Items.WHEAT_SEEDS, 2));
        var crew = new Crew(test, Profession.FARMHAND, crop);
        crew.band.strongbox = crew.point(source);
        crew.band.farmCenter = crew.point(center);
        test.startSequence().thenWaitUntil(() -> test.assertTrue(
                wheat.defaultBlockState().canSurvive(level, crop), "Crop lighting not ready"))
                .thenExecute(() -> {
                    level.setBlockAndUpdate(crop, wheat.getStateForAge(7));
                    crew.hand.jobs.work(crew.hand);
                    test.assertTrue(box.countItem(Items.WHEAT_SEEDS) == 2, "Farmer extracted seeds remotely");
                    assertWheat(test, crop, 7, "Farmer harvested before fetching a seed");
                    crew.hand.moveTo(source.getX() + .5, source.getY(), source.getZ() + 1.5, 0, 0);
                }).thenExecuteAfter(21, () -> {
                    try {
                        crew.hand.jobs.work(crew.hand);
                        var job = new CompoundTag();
                        crew.hand.jobs.save(job, level.registryAccess());
                        test.assertTrue(box.countItem(Items.WHEAT_SEEDS) == 1 && job.contains("FarmSeed"),
                                "A reachable source did not transfer exactly one seed to the farmer");
                        assertWheat(test, crop, 7, "Farmer harvested from the supply chest");
                        var entity = crew.hand.saveWithoutId(new CompoundTag());
                        var restored = (HandEntity) EntityType.VILLAGER.create(level);
                        restored.load(entity);
                        crew.hand = restored;
                        restored.syncBand(crew.band, crew.band.hands.get(restored.getUUID()));
                        restored.moveTo(crop.getX() + .5, crop.getY(), crop.getZ() + .5, 0, 0);
                        if (revoke) crew.band.farmCenter = null;
                        restored.jobs.work(restored);
                        var after = new CompoundTag();
                        restored.jobs.save(after, level.registryAccess());
                        test.assertTrue(box.countItem(Items.WHEAT_SEEDS) == 1 && !after.contains("FarmSeed"),
                                "Seed was duplicated or remained in the job after completion");
                        if (revoke) {
                            assertWheat(test, crop, 7, "Revoked farm permission still allowed harvesting");
                            test.assertTrue(restored.getInventory().countItem(Items.WHEAT_SEEDS) == 1,
                                    "A canceled trip lost its carried seed");
                        } else {
                            assertWheat(test, crop, 0, "Reloaded farmer failed to replant");
                            test.assertTrue(restored.getInventory().countItem(Items.WHEAT_SEEDS) == 0,
                                    "A planted seed remained in inventory");
                        }
                    } finally {
                        crew.close();
                    }
                }).thenSucceed();
    }

    @GameTest(template="job_yard", batch="agriculture_supply", timeoutTicks=120)
    public static void farmhandPlantsEmptySoilButRespectsChestLock(GameTestHelper test) {
        var level = test.getLevel();
        var center = test.absolutePos(new BlockPos(5, 1, 5)).atY(level.getMaxBuildHeight() - 74);
        var crop = center.offset(-4, 1, -4);
        var source = crop.south();
        var soil = Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7);
        level.setBlockAndUpdate(center, soil);
        level.setBlockAndUpdate(crop.below(), soil);
        level.setBlockAndUpdate(crop, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(crop.above(2), Blocks.SEA_LANTERN.defaultBlockState());
        var box = barrel(level, source);
        box.setItem(0, new ItemStack(Items.WHEAT_SEEDS, 2));
        var tile = (net.minecraft.world.level.block.entity.BaseContainerBlockEntity) level.getBlockEntity(source);
        var locked = tile.saveWithoutMetadata(level.registryAccess());
        locked.putString("Lock", "Private seed store");
        tile.loadWithComponents(locked, level.registryAccess());
        test.startSequence().thenWaitUntil(() -> test.assertTrue(
                Blocks.WHEAT.defaultBlockState().canSurvive(level, crop), "Crop lighting not ready"))
                .thenExecute(() -> {
                    try (var crew = new Crew(test, Profession.FARMHAND, crop)) {
                        crew.band.strongbox = crew.point(source);
                        crew.band.farmCenter = crew.point(center);
                        crew.hand.jobs.work(crew.hand);
                        test.assertTrue(level.isEmptyBlock(crop) && box.countItem(Items.WHEAT_SEEDS) == 2,
                                "Locked supply was used for planting");
                    }
                    locked.remove("Lock");
                    tile.loadWithComponents(locked, level.registryAccess());
                    var reserved = new ItemStack(Items.WHEAT_SEEDS, 2);
                    reserved.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                            net.minecraft.network.chat.Component.literal("Reserved planting stock"));
                    box.setItem(0, reserved);
                    try (var crew = new Crew(test, Profession.FARMHAND, crop)) {
                        crew.band.strongbox = crew.point(source);
                        crew.band.farmCenter = crew.point(center);
                        crew.hand.jobs.work(crew.hand);
                        test.assertTrue(level.isEmptyBlock(crop) && box.getItem(0).getCount() == 2
                                && box.getItem(0).has(net.minecraft.core.component.DataComponents.CUSTOM_NAME),
                                "Reserved seed metadata was consumed");
                    }
                    box.setItem(0, new ItemStack(Items.WHEAT_SEEDS, 2));
                    try (var crew = new Crew(test, Profession.FARMHAND, crop)) {
                        crew.band.strongbox = crew.point(source);
                        crew.band.farmCenter = crew.point(center);
                        crew.hand.jobs.work(crew.hand);
                        assertWheat(test, crop, 0, "Farmer failed to seed empty farmland");
                        test.assertTrue(box.countItem(Items.WHEAT_SEEDS) == 1, "Planting did not debit one real seed");
                    }
                }).thenSucceed();
    }


    private static void assertWheat(GameTestHelper test, BlockPos pos, int age, String check) {
        var state = test.getLevel().getBlockState(pos);
        test.assertTrue(state.is(Blocks.WHEAT) && state.getValue(CropBlock.AGE) == age,
                check + " at " + pos.toShortString() + ": " + state);
    }

    @GameTest(template="job_yard",timeoutTicks=420)
    public static void haulerSortsThreeShipmentsAcrossEntityReload(GameTestHelper test) {
        var level=test.getLevel();
        BlockPos source=test.absolutePos(new BlockPos(3,1,3)), dest=source.east(2);
        var intake=barrel(level,source);
        var food=barrel(level,dest);
        var ward=barrel(level,source.south());
        var crew=new Crew(test,Profession.HAULER,source.east());
        crew.band.marks.put(crew.point(source),ChestMode.INTAKE);
        crew.band.marks.put(crew.point(dest),ChestMode.SORT_FOOD);
        crew.band.marks.put(crew.point(source.south()),ChestMode.WARD);
        intake.setItem(0,new ItemStack(Items.BREAD,20));
        for(int i=0;i<16;i++) {
            int step=i;
            test.runAfterDelay(1+21L*i,()->{
                try {
                    crew.hand.jobs.work(crew.hand);
                    if(step==2) {
                        test.assertTrue(intake.countItem(Items.BREAD)==12 && food.isEmpty(),"first extraction must carry eight");
                        test.assertTrue(proved(crew.hand,"HAUL")==0,"Pickup counted as a delivery");
                        crew.hand.jobs.interrupt(crew.hand);
                        test.assertTrue(crew.hand.jobs.isCarrying() && intake.countItem(Items.BREAD) == 12 && food.isEmpty(),
                                "Interrupting the job sent the carried shipment back to the intake");
                        var tag=crew.hand.saveWithoutId(new CompoundTag());
                        var restored=(HandEntity)EntityType.VILLAGER.create(level);
                        restored.load(tag);
                        crew.hand=restored;
                        crew.hand.syncBand(crew.band,crew.band.hands.get(restored.getUUID()));
                    }
                    if(step==15) {
                        var info = new CompoundTag();
                        crew.hand.jobs.save(info, test.getLevel().registryAccess());
                        test.assertTrue(intake.isEmpty() && food.countItem(Items.BREAD)==20 && ward.isEmpty(),
                                "Marked-bin delivery left " + intake.countItem(Items.BREAD) + " in intake, "
                                        + food.countItem(Items.BREAD) + " in food storage and " + ward.countItem(Items.BREAD)
                                        + " at the guarded box. Hauler at " + crew.hand.position() + ", job " + info
                                        + ", source within reach " + HandStorage.inReach(level, crew.hand, source)
                                        + ", destination within reach " + HandStorage.inReach(level, crew.hand, dest));
                        test.assertTrue(proved(crew.hand,"HAUL")==3 && proved(crew.hand,"GATHER")==0,
                                "Interrupt or reload credited the wrong work");
                        var remembered=(HandEntity)EntityType.VILLAGER.create(level);
                        remembered.load(crew.hand.saveWithoutId(new CompoundTag()));
                        test.assertTrue(proved(remembered,"HAUL")==3
                                && cn.minerealms.astracivilization.storage.NpcLifeMap.cost(remembered,"HAUL")<0,
                                "Completed trips did not survive reload");
                        crew.close();
                        test.succeed();
                    }
                } catch(RuntimeException | AssertionError ex) {crew.close();throw ex;}
            });
        }
    }

    @GameTest(template="job_yard",batch="haul_memory",timeoutTicks=760)
    public static void blockedDeliveryReturnsCargoAndLearnsAlternateBin(GameTestHelper test) {
        var level=test.getLevel();
        var source=test.absolutePos(new BlockPos(3,1,3));
        var blocked=source.east(4);
        var alternate=source.east().south(2);
        var intake=barrel(level,source);
        var first=barrel(level,blocked);
        var second=barrel(level,alternate);
        var crew=new Crew(test,Profession.HAULER,source.east());
        crew.band.marks.put(crew.point(source),ChestMode.INTAKE);
        crew.band.marks.put(crew.point(blocked),ChestMode.SORT_FOOD);
        crew.band.marks.put(crew.point(alternate),ChestMode.SORT_FOOD);
        intake.setItem(0,new ItemStack(Items.BREAD,8));
        first.setItem(0,new ItemStack(Items.BREAD,1));
        for (var pos:BlockPos.betweenClosed(source.east(2).north(),source.east(2).south().above(2)))
            level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        // The hand stays at the intake, so only the second bin is in reach.
        for (int i=0;i<=28;i++) {
            int step=i;
            test.runAfterDelay(1+21L*i,()->{
                try {
                    crew.hand.jobs.work(crew.hand);
                    if (step==22) {
                        test.assertTrue(intake.countItem(Items.BREAD)==8 && second.isEmpty()
                                && proved(crew.hand,"HAUL")==0
                                && cn.minerealms.astracivilization.storage.NpcLifeMap.cost(crew.hand,"HAUL")>0,
                                "Blocked trip failed to return or credited a delivery");
                    }
                    if (step==28) {
                        test.assertTrue(intake.isEmpty() && first.countItem(Items.BREAD)==1
                                && second.countItem(Items.BREAD)==8 && proved(crew.hand,"HAUL")==1
                                && cn.minerealms.astracivilization.storage.NpcLifeMap.cost(crew.hand,"HAUL")<0,
                                "Did not use the reachable alternative or recover from the setback");
                        crew.close();
                        test.succeed();
                    }
                } catch (RuntimeException | AssertionError e) {
                    crew.close();
                    throw e;
                }
            });
        }
    }

    private static FakePlayer player(ServerLevel level,String name,BlockPos pos) {
        var p=BandLedgerTests.menuPlayer(level,name);
        p.moveTo(pos.getX()+0.5,pos.getY(),pos.getZ()+0.5,0,0);
        return p;
    }

    @GameTest(template="job_yard")
    public static void traderMembershipAndDailyStock(GameTestHelper test) {
        var level=test.getLevel();
        BlockPos pos=test.absolutePos(new BlockPos(3,1,3));
        try(var crew=new Crew(test,Profession.TRADER,pos)) {
            var member=player(level,"CrewCustomer",pos);
            var stranger=player(level,"GuestCustomer",pos);
            crew.band.playerMembers.add(member.getUUID());
            var trader=crew.hand;
            trader.trades.open(stranger);
            test.assertTrue(!(stranger.containerMenu instanceof MerchantMenu),"outsider opened the merchant");
            test.assertTrue(proved(trader,"交易")==0,"Rejected visitor counted as a sale");
            trader.trades.open(member);
            test.assertTrue(member.containerMenu instanceof MerchantMenu && trader.getTradingPlayer()==member,
                    "crew player could not open real merchant menu");
            var menu=(MerchantMenu)member.containerMenu;
            var offer=trader.getOffers().get(0);
            int base=offer.getCostA().getCount();
            for(int i=0;i<offer.getMaxUses();i++) {
                menu.getSlot(0).set(offer.getCostA().copy());
                menu.getSlot(1).set(offer.getCostB().copy());
                test.assertTrue(!menu.getSlot(2).getItem().isEmpty(),"trade ran out early");
                menu.clicked(2,0,ClickType.QUICK_MOVE,member);
            }
            test.assertTrue(offer.isOutOfStock() && member.getInventory().countItem(offer.getResult().getItem()) ==
                    offer.getMaxUses()*offer.getResult().getCount(),"merchant menu did not deliver exact purchased quantity");
            test.assertTrue(proved(trader,"交易")>0 && proved(trader,"HAUL")==0,"Missing trade experience");
            crew.band.playerMembers.remove(member.getUUID());
            test.assertTrue(!menu.stillValid(member),"revoked member could still trade");
            trader.trades.tick();
            crew.band.playerMembers.add(member.getUUID());
            var save=new CompoundTag();
            trader.trades.save(save);
            save.putLong("BandTradeDay",Math.floorDiv(level.getDayTime(),24000L)-1);
            trader.trades.load(save);
            trader.trades.tick();
            trader.trades.open(member);
            var restocked=trader.getOffers().get(0);
            test.assertTrue(restocked.getUses()==0 && restocked.getCostA().getCount()==base,"next-day restock did not reset price and stock");
            member.closeContainer();
        }
        test.succeed();
    }
}
