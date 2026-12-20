package cn.minerealms.astracivilization.bandfolk;

import com.mojang.authlib.GameProfile;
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
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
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

    private static Container barrel(ServerLevel level,BlockPos pos) {
        level.setBlockAndUpdate(pos,Blocks.BARREL.defaultBlockState());
        return BandService.container(level,GlobalPos.of(level.dimension(),pos));
    }

    @GameTest(template="job_yard")
    public static void farmhandReplantsOnlyAuthorizedMatureCrop(GameTestHelper test) {
        var level = test.getLevel();
        // The first cursor cell is the NW corner of a marked 9x9 plot.
        BlockPos center = test.absolutePos(new BlockPos(5, 1, 5)).atY(level.getMaxBuildHeight() - 74);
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
                test.assertTrue(box.countItem(Items.WHEAT_SEEDS) == 1 && level.getBlockState(crop.below()).is(Blocks.FARMLAND),
                        "seed debit or farmland was incorrect");
                assertWheat(test, immature, 3, "immature wheat was changed");
                assertWheat(test, outside, 7, "out-of-bounds wheat was changed");
            }
        }).thenSucceed();
    }

    private static void assertWheat(GameTestHelper test, BlockPos pos, int age, String check) {
        var state = test.getLevel().getBlockState(pos);
        test.assertTrue(state.is(Blocks.WHEAT) && state.getValue(CropBlock.AGE) == age,
                check + " at " + pos.toShortString() + ": " + state);
    }

    @GameTest(template="job_yard")
    public static void remembersIntakeButRechecksPermissionAfterReload(GameTestHelper test) {
        var level = test.getLevel();
        var source = test.absolutePos(new BlockPos(3, 1, 3));
        var intake = barrel(level, source);
        intake.setItem(0, new ItemStack(Items.BREAD, 7));
        try (var crew = new Crew(test, Profession.HAULER, source.east())) {
            crew.band.marks.put(crew.point(source), ChestMode.INTAKE);
            crew.hand.jobs.work(crew.hand);
            crew.hand.jobs.pauseWork(crew.hand);
            var save = crew.hand.saveWithoutId(new CompoundTag());
            var restored = (HandEntity) EntityType.VILLAGER.create(level);
            restored.load(save);
            crew.hand = restored;
            restored.syncBand(crew.band, crew.band.hands.get(restored.getUUID()));
            var job = new CompoundTag();
            restored.jobs.save(job);
            test.assertTrue(job.getString("JobState").equals("GOTO_SOURCE")
                            && job.getCompound("HaulSource").getLong("Pos") == source.asLong(),
                    "The interrupted hauler forgot the selected source");
            crew.band.marks.remove(crew.point(source));
            restored.jobs.work(restored);
            test.assertTrue(!restored.jobs.pursuingWork() && !restored.jobs.isCarrying()
                            && intake.countItem(Items.BREAD) == 7,
                    "Resuming a task reused a revoked intake");
        }
        test.succeed();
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
                        crew.hand.jobs.save(info);
                        test.assertTrue(intake.isEmpty() && food.countItem(Items.BREAD)==20 && ward.isEmpty(),
                                "Marked-bin delivery left " + intake.countItem(Items.BREAD) + " in intake, "
                                        + food.countItem(Items.BREAD) + " in food storage and " + ward.countItem(Items.BREAD)
                                        + " at the guarded box. Hauler at " + crew.hand.position() + ", job " + info
                                        + ", source within reach " + HandStorage.inReach(level, crew.hand, source)
                                        + ", destination within reach " + HandStorage.inReach(level, crew.hand, dest));
                        crew.close();
                        test.succeed();
                    }
                } catch(RuntimeException | AssertionError ex) {crew.close();throw ex;}
            });
        }
    }

    private static FakePlayer player(ServerLevel level,String name,BlockPos pos) {
        var p=new FakePlayer(level,new GameProfile(UUID.randomUUID(),name));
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
