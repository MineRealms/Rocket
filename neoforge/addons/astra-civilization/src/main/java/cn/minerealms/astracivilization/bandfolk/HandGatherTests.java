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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class HandGatherTests {
    public static final class Protection {
        private final ServerLevel level;
        private final BlockPos pos;
        Protection(Site site) { level = site.level; pos = site.target; }
        @SubscribeEvent public void deny(BlockEvent.BreakEvent event) {
            if (event.getLevel() == level && event.getPos().equals(pos)) event.setCanceled(true);
        }
    }

    private static final class Site {
        final ServerLevel level;
        final FakePlayer owner;
        final HandEntity worker;
        final BandData.Band band;
        final Container box;
        final BlockPos target;
        final GameTestHelper test;

        Site(GameTestHelper test) {
            this.test = test;
            level = test.getLevel();
            var origin = new BlockPos(5, level.getMaxBuildHeight() - test.absolutePos(BlockPos.ZERO).getY() - 14, 5);
            target = test.absolutePos(origin);
            for (var p : BlockPos.betweenClosed(target.offset(-3,-1,-2), target.offset(4,-1,4))) {
                level.setBlockAndUpdate(p, Blocks.DIRT.defaultBlockState());
                for (int y = 1; y <= 8; y++) level.setBlockAndUpdate(p.above(y), Blocks.AIR.defaultBlockState());
            }
            // GameTest worlds can be reused. Never create a new owner for the same test depot on rerun.
            var captain = new UUID(0x42616e644d696e65L, target.asLong());
            owner = new FakePlayer(level, new GameProfile(captain, "MineCaptain"));
            owner.setPos(target.north().getCenter());
            band = new BandData.Band(owner.getUUID());
            var data = BandData.get(level);
            data.add(band);
            band.strongbox = GlobalPos.of(level.dimension(), target.south(2).west(2));
            level.setBlockAndUpdate(band.strongbox.pos(), Blocks.BARREL.defaultBlockState());
            box = BandService.container(level, band.strongbox);
            worker = (HandEntity)test.spawn(EntityType.VILLAGER, origin.south(2));
            worker.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            var member = new BandData.Member("Scout", BandData.Profession.WARDEN, BandData.TradeTheme.GEAR);
            data.addHand(band, worker.getUUID(), member);
            worker.syncBand(band, member);
        }

        void assign(HandTerrain.Kind kind, BlockPos end) {
            HandTerrainTests.assign(test, owner, kind, target, end);
            test.assertTrue(band.project.kind == kind, "Wrong order");
        }

        void reload() {
            var data = BandData.get(level);
            band.project = BandData.load(data.save(NeoCivilCompat.REGISTRIES)).owned(owner.getUUID()).project;
            var tag = new CompoundTag();
            worker.jobs.save(tag);
            worker.jobs.load(tag);
        }
    }

    private static void keep(Site s, String key, ItemStack item, int quantity) {
        var row = (CompoundTag)item.save(NeoCivilCompat.REGISTRIES);
        row.putString("Box",key);
        row.putInt("Min",quantity);
        var limits = new CompoundTag();
        limits.put("First",row);
        s.band.workOrder.put("Keep",limits);
    }

    @GameTest(template="hand_meadow",batch="supply_make",timeoutTicks=900)
    public static void craftPickOnlyAfterRestockAndKeepLastIron(GameTestHelper t) {
        var s = new Site(t);
        s.level.setBlockAndUpdate(s.target,Blocks.DIAMOND_ORE.defaultBlockState());
        var pos = s.target.south(2).east(2);
        var box = CrewOrderTests.box(s.level,s.band,"后备箱",pos,new ItemStack(Items.IRON_INGOT,3));
        box.setItem(1,new ItemStack(Items.STICK,2));
        box.setItem(2,new ItemStack(Items.COBBLESTONE,3));
        s.level.setBlockAndUpdate(pos.north(),Blocks.CRAFTING_TABLE.defaultBlockState());
        s.box.setItem(0,new ItemStack(Items.STONE_PICKAXE));
        keep(s,"后备箱",new ItemStack(Items.IRON_INGOT),1);
        s.assign(HandTerrain.Kind.MINE,s.target);
        var id=s.band.project.id;
        t.startSequence().thenWaitUntil(() -> t.assertTrue("need_pick".equals(s.worker.jobs.gatherWarning),
                "Insufficient free iron was not reported"))
          .thenExecute(() -> {
              t.assertTrue(box.countItem(Items.STICK)==2 && box.countItem(Items.IRON_INGOT)==3
                      && s.worker.jobs.freight.isEmpty(), "Partial craft debited materials");
              box.setItem(3,new ItemStack(Items.IRON_INGOT));
          }).thenWaitUntil(() -> t.assertTrue(s.worker.jobs.freight.countItem(Items.IRON_PICKAXE)==1,"No crafted tool"))
          .thenExecute(() -> {
              s.reload();
              t.assertTrue(id.equals(s.band.project.id) && id.equals(s.worker.jobs.gatherId)
                      && pos.equals(s.worker.jobs.loanHome.pos()),"Forgot tool or order");
          }).thenWaitUntil(() -> t.assertTrue(s.band.project==null && s.worker.jobs.freight.isEmpty(),"No delivery"))
          .thenExecute(() -> t.assertTrue(box.countItem(Items.IRON_INGOT)==1 && box.countItem(Items.STICK)==0
                  && box.countItem(Items.COBBLESTONE)==3 && box.countItem(Items.IRON_PICKAXE)==1
                  && s.box.countItem(Items.DIAMOND)==1 && s.box.countItem(Items.STONE_PICKAXE)==1
                  && s.worker.mind.practice(HandMind.Skill.MINE)==1, "Craft, harvest or return duplicated"))
          .thenSucceed();
    }

    @GameTest(template="hand_meadow",batch="supply_cut",timeoutTicks=940)
    public static void shelvedOreKeepsOnlyItsOwnProgress(GameTestHelper t) {
        var s = new Site(t);
        var first = s.target;
        var second = first.east();
        s.level.setBlockAndUpdate(first,Blocks.DIAMOND_ORE.defaultBlockState());
        s.level.setBlockAndUpdate(second,Blocks.DIAMOND_ORE.defaultBlockState());
        s.box.setItem(0,new ItemStack(Items.IRON_PICKAXE));
        s.assign(HandTerrain.Kind.MINE,second);
        var ticks = new int[1];
        t.startSequence().thenWaitUntil(() -> t.assertTrue(s.band.project.gather.worked>=50,"No first cut"))
          .thenExecute(() -> {
              var project=s.band.project;
              ticks[0]=project.gather.worked;
              t.assertTrue(project.cursor==0, "Did not start at near ore");
              HandTerrain.defer(s.level,s.worker,project,true,
                      cn.minerealms.astracivilization.storage.NpcTask.Reason.UNREACHABLE);
              s.reload();
              t.assertTrue(s.band.project.cursor==1 && s.band.project.gather.worked==0
                      && s.band.project.gather.partial[0]==ticks[0], "Cut lost or credited to another ore");
          }).thenWaitUntil(() -> t.assertTrue(s.level.getBlockState(second).isAir(),"Second ore stalled"))
          .thenExecute(() -> t.assertTrue(s.band.project.gather.worked==ticks[0]
                  && s.level.getBlockState(first).is(Blocks.DIAMOND_ORE),"First ore did not resume at saved progress"))
          .thenWaitUntil(() -> t.assertTrue(s.band.project==null && s.worker.jobs.freight.isEmpty(),"No final delivery"))
          .thenExecute(() -> t.assertTrue(s.box.countItem(Items.DIAMOND)==2 && s.box.getItem(0).getDamageValue()==2
                  && s.worker.mind.practice(HandMind.Skill.MINE)==2, "Extra loot or duplicate work"))
          .thenSucceed();
    }

    @GameTest(template="hand_meadow",batch="supply_stock",timeoutTicks=650)
    public static void platformResumesFromSecondStoreOnce(GameTestHelper t) {
        var s = new Site(t);
        var pos = s.target.south(2).east(2);
        var first = CrewOrderTests.box(s.level,s.band,"后备箱",pos,new ItemStack(Items.COBBLESTONE));
        var second = CrewOrderTests.box(s.level,s.band,"后备箱2",pos.north(),new ItemStack(Items.COBBLESTONE,2));
        keep(s,"后备箱",new ItemStack(Items.COBBLESTONE),1);
        var goal = s.target.west();
        var left = goal.west();
        var right = s.target.east();
        s.level.setBlockAndUpdate(left,Blocks.DIRT.defaultBlockState());
        s.level.setBlockAndUpdate(right,Blocks.DIRT.defaultBlockState());
        HandTerrainTests.assign(t,s.owner,HandTerrain.Kind.PLATFORM,left,right);
        var id = s.band.project.id;
        t.startSequence().thenWaitUntil(() -> t.assertTrue(s.worker.jobs.freight.countItem(Items.COBBLESTONE)==1,
                "No building supplies"))
          .thenExecute(() -> {
              s.reload();
              t.assertTrue(id.equals(s.band.project.id) && id.equals(s.worker.jobs.gatherId),"Lost building order");
          }).thenWaitUntil(() -> t.assertTrue(s.band.project==null && s.worker.jobs.freight.isEmpty(),"Order stalled"))
          .thenExecute(() -> t.assertTrue(first.countItem(Items.COBBLESTONE)==1 && second.isEmpty()
                  && s.level.getBlockState(s.target).is(Blocks.COBBLESTONE)
                  && s.level.getBlockState(goal).is(Blocks.COBBLESTONE), "Wrong placement, reserve or cargo"))
          .thenSucceed();
    }

    @GameTest(template="hand_meadow",batch="supply_rights",timeoutTicks=500)
    public static void noBenchNoCraftAndRevocationStopsUse(GameTestHelper t) {
        var s = new Site(t);
        s.level.setBlockAndUpdate(s.target,Blocks.IRON_ORE.defaultBlockState());
        var pos = s.target.south(2).east(2);
        var source = CrewOrderTests.box(s.level,s.band,"后备箱",pos,new ItemStack(Items.IRON_INGOT,3));
        source.setItem(1,new ItemStack(Items.STICK,2));
        var outsider = pos.north();
        s.level.setBlockAndUpdate(outsider,Blocks.BARREL.defaultBlockState());
        var other = (Container)s.level.getBlockEntity(outsider);
        other.setItem(0,new ItemStack(Items.IRON_PICKAXE));
        s.assign(HandTerrain.Kind.MINE,s.target);
        t.startSequence().thenWaitUntil(() -> t.assertTrue("need_pick".equals(s.worker.jobs.gatherWarning),"Not waiting for tool"))
          .thenExecute(() -> {
              t.assertTrue(other.countItem(Items.IRON_PICKAXE)==1 && source.countItem(Items.STICK)==2,"Unauthorized withdrawal");
              s.band.project.requester=UUID.randomUUID();
              source.setItem(2,new ItemStack(Items.IRON_PICKAXE));
          }).thenIdle(130).thenExecute(() -> t.assertTrue(source.countItem(Items.IRON_PICKAXE)==1
                  && source.countItem(Items.IRON_INGOT)==3 && source.countItem(Items.STICK)==2
                  && s.level.getBlockState(s.target).is(Blocks.IRON_ORE), "Worked without the issuer's rights"))
          .thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_gather", timeoutTicks = 900)
    public static void mineRequiresTierAndSurvivesInterruptions(GameTestHelper t) {
        var s = new Site(t);
        var pos = s.target;
        s.level.setBlockAndUpdate(pos, Blocks.DIAMOND_ORE.defaultBlockState());
        s.level.setBlockAndUpdate(pos.east(), Blocks.COAL_ORE.defaultBlockState());
        var pick = new ItemStack(Items.IRON_PICKAXE);
        var diamond = new GatherPlan.Target(pos, Blocks.DIAMOND_ORE, 1);
        var coal = new GatherPlan.Target(pos.east(), Blocks.COAL_ORE, 1);
        t.assertTrue(diamond.duration(s.level, pick, true) == 8 * coal.duration(s.level, pick, true)
                && GatherPlan.grade(Blocks.IRON_ORE.defaultBlockState()) == GatherPlan.Grade.UNCOMMON
                && GatherPlan.grade(Blocks.GOLD_ORE.defaultBlockState()) == GatherPlan.Grade.RARE, "Wrong rarity cost");
        var fast = pick.copy();
        fast.enchant(s.level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.EFFICIENCY), 3);
        t.assertTrue(diamond.duration(s.level, fast, true) < diamond.duration(s.level, pick, true), "Efficiency ignored");
        s.box.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        s.assign(HandTerrain.Kind.MINE, pos);
        t.startSequence().thenWaitUntil(() -> {
            t.assertTrue("need_pick".equals(s.band.project.gather.status), "Missing tool not reported");
        }).thenExecute(() -> {
            t.assertTrue(s.level.getBlockState(pos).is(Blocks.DIAMOND_ORE) && s.box.getItem(0).getDamageValue() == 0,
                    "Under-tier tool destroyed ore or lost durability");
            s.box.setItem(1, pick);
        }).thenWaitUntil(() -> t.assertTrue(s.band.project.gather.worked >= 40, "Did not begin work"))
          .thenExecute(() -> {
            int progress = s.band.project.gather.worked;
            s.reload();
            t.assertTrue(s.band.project.gather.worked == progress && s.worker.jobs.freight.countItem(Items.IRON_PICKAXE)==1
                    && s.box.countItem(Items.IRON_PICKAXE)==0, "Reload duplicated tool or lost progress");
            HandTerrainTests.order(t,s.owner,s.worker,BandData.Order.STAY);
        }).thenIdle(40).thenExecute(() -> {
            t.assertTrue(s.level.getBlockState(pos).is(Blocks.DIAMOND_ORE), "Mined while on standby");
            HandTerrainTests.order(t,s.owner,s.worker,BandData.Order.WORK);
        }).thenWaitUntil(() -> t.assertTrue(s.box.countItem(Items.DIAMOND)==1, "Diamond not delivered"))
          .thenExecute(() -> {
            t.assertTrue(s.level.getBlockState(pos).isAir() && s.level.getBlockState(pos.east()).is(Blocks.COAL_ORE)
                    && s.band.project == null && s.worker.jobs.freight.isEmpty() && s.box.getItem(1).getDamageValue() == 1,
                    "Wrong wear, scope or cargo");
        }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_gather", timeoutTicks = 560)
    public static void fellNaturalStemAndWaitForSpace(GameTestHelper t) {
        var s = new Site(t);
        var pos = s.target;
        for (int i=0; i<4; i++) {
            s.level.setBlockAndUpdate(pos.above(i), Blocks.OAK_LOG.defaultBlockState());
            s.level.setBlockAndUpdate(pos.east(2).above(i), Blocks.OAK_LOG.defaultBlockState());
        }
        s.level.setBlockAndUpdate(pos.above(4), Blocks.OAK_LEAVES.defaultBlockState());
        s.level.setBlockAndUpdate(pos.above(3).west(), Blocks.OAK_LEAVES.defaultBlockState());
        s.level.setBlockAndUpdate(pos.east(3), Blocks.OAK_PLANKS.defaultBlockState());
        s.box.setItem(0, new ItemStack(Items.IRON_AXE));
        s.assign(HandTerrain.Kind.FELL, pos.east(2));
        t.assertTrue(s.band.project.size() == 1, "Building included in logging order");
        t.startSequence().thenWaitUntil(() -> t.assertTrue(s.worker.jobs.freight.countItem(Items.IRON_AXE) == 1,
                    "No axe: " + s.worker.jobs.gatherWarning + " held=" + s.worker.getMainHandItem()
                            + " box=" + s.box.getItem(0) + " bag=" + s.worker.jobs.freight.getItem(0)))
            .thenExecute(() -> {
                for (int i=0; i<s.box.getContainerSize(); i++) s.box.setItem(i, new ItemStack(Items.STONE,64));
            }).thenWaitUntil(() -> t.assertTrue("box_full".equals(s.worker.jobs.gatherWarning), "Full box not reported"))
            .thenExecute(() -> {
                s.reload();
                t.assertTrue(s.worker.jobs.freight.countItem(Items.OAK_LOG)==4 && s.worker.jobs.freight.getItem(0).getDamageValue()==4,
                        "Lost logs or incorrect axe wear");
                s.box.setItem(0, ItemStack.EMPTY);
                s.box.setItem(1, ItemStack.EMPTY);
            }).thenWaitUntil(() -> t.assertTrue(s.box.countItem(Items.OAK_LOG)==4, "Logs not delivered"))
            .thenExecute(() -> t.assertTrue(s.level.getBlockState(pos.east(2)).is(Blocks.OAK_LOG)
                    && s.box.countItem(Items.IRON_AXE)==1 && s.worker.jobs.freight.isEmpty(), "Broke a house or duplicated tool"))
            .thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_gather", timeoutTicks = 420)
    public static void cancelReturnsBorrowedGear(GameTestHelper t) {
        var s = new Site(t);
        s.level.setBlockAndUpdate(s.target, Blocks.IRON_ORE.defaultBlockState());
        s.box.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        s.assign(HandTerrain.Kind.MINE, s.target);
        t.startSequence().thenWaitUntil(() -> t.assertTrue(s.band.project.gather.worked > 0, "Not swinging"))
                .thenExecute(() -> {
                    t.assertTrue(s.worker.workTool().is(Items.IRON_PICKAXE), "Tool is not visible");
                    HandTerrain.cancel(s.owner,s.band);
                }).thenWaitUntil(() -> t.assertTrue(s.box.countItem(Items.IRON_PICKAXE)==1, "Borrowed pick not returned"))
                .thenExecute(() -> t.assertTrue(s.level.getBlockState(s.target).is(Blocks.IRON_ORE)
                        && s.box.getItem(0).getDamageValue()==0 && s.worker.jobs.freight.isEmpty(), "Cancelled work broke ore"))
                .thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_gather_walk", timeoutTicks = 700)
    public static void minerWalksBackWithSilkTouch(GameTestHelper t) {
        var s = new Site(t);
        var ore = s.target.north(6);
        for (var p : BlockPos.betweenClosed(ore.offset(-2,-1,-1), s.target.offset(2,-1,0))) {
            s.level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
            for (int i=1; i<=4; i++) s.level.setBlockAndUpdate(p.above(i), Blocks.AIR.defaultBlockState());
        }
        s.worker.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(.35);
        s.level.setBlockAndUpdate(ore, Blocks.COAL_ORE.defaultBlockState());
        var pick = new ItemStack(Items.IRON_PICKAXE);
        pick.enchant(s.level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.SILK_TOUCH), 1);
        s.box.setItem(0, pick);
        HandTerrainTests.assign(t, s.owner, HandTerrain.Kind.MINE, ore, ore);
        t.startSequence().thenWaitUntil(() -> t.assertTrue(s.level.getBlockState(ore).isAir(),
                    "No approach " + s.worker.position() + " " + s.worker.jobs.gatherWarning))
                .thenExecute(() -> t.assertTrue(ore.closerToCenterThan(s.worker.position(), 5), "Mined from the depot"))
                .thenWaitUntil(() -> t.assertTrue(s.box.countItem(Items.COAL_ORE)==1,
                        "Silk Touch delivery failed " + s.worker.position() + " " + s.worker.jobs.gatherWarning))
                .thenExecute(() -> t.assertTrue(s.box.countItem(Items.COAL)==0 && s.box.countItem(Items.IRON_PICKAXE)==1
                        && HandStorage.inReach(s.level,s.worker,s.band.strongbox.pos()), "Did not return to chest"))
                .thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_gather", timeoutTicks = 420)
    public static void protectedOreWaitsThenResumes(GameTestHelper t) {
        var s = new Site(t);
        s.level.setBlockAndUpdate(s.target, Blocks.COAL_ORE.defaultBlockState());
        s.box.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        var denied = new Protection(s);
        NeoForge.EVENT_BUS.register(denied);
        s.assign(HandTerrain.Kind.MINE, s.target);
        t.startSequence().thenWaitUntil(() -> t.assertTrue(s.worker.jobs.gatherWarning.equals("denied"), "No protected-area warning"))
                .thenExecute(() -> {
                    NeoForge.EVENT_BUS.unregister(denied);
                    t.assertTrue(s.level.getBlockState(s.target).is(Blocks.COAL_ORE)
                            && s.worker.jobs.freight.getItem(0).getDamageValue()==0, "Bypassed block protection");
                }).thenWaitUntil(() -> t.assertTrue(s.box.countItem(Items.COAL)==1, "Mining did not resume"))
                .thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_gather", timeoutTicks = 420)
    public static void replacedOreIsNotMined(GameTestHelper t) {
        var s = new Site(t);
        var pos = s.target;
        s.level.setBlockAndUpdate(pos, Blocks.GOLD_ORE.defaultBlockState());
        s.box.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        s.assign(HandTerrain.Kind.MINE, pos);
        t.startSequence().thenWaitUntil(() -> t.assertTrue(s.band.project.gather.worked > 0, "Not started"))
            .thenExecute(() -> s.level.setBlockAndUpdate(pos, Blocks.OAK_PLANKS.defaultBlockState()))
            .thenWaitUntil(() -> t.assertTrue(s.band.project == null && s.box.countItem(Items.IRON_PICKAXE)==1, "Tool not returned"))
            .thenExecute(() -> t.assertTrue(s.level.getBlockState(pos).is(Blocks.OAK_PLANKS)
                    && s.box.getItem(0).getDamageValue()==0 && s.box.countItem(Items.RAW_GOLD)==0, "Mined replacement"))
            .thenSucceed();
    }
}
