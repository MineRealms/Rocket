package cn.minerealms.astracivilization.bandfolk;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

final class DecisionWatchChecks {
    private DecisionWatchChecks() {}

    static void verify(GameTestHelper test, ServerPlayer viewer) {
        var level = test.getLevel();
        var worker = (HandEntity) test.spawn(EntityType.VILLAGER, new BlockPos(4, 1, 4));
        var other = (HandEntity) test.spawn(EntityType.VILLAGER, new BlockPos(6, 1, 4));
        UUID id = worker.getUUID();
        viewer.setPos(worker.position().add(0, 0, 2));
        test.assertTrue(DecisionWatch.inspect(viewer, id).isEmpty(), "Viewer worked without the ledger");
        viewer.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Bandfolk.LEDGER.get()));
        test.assertTrue(!DecisionWatch.inspect(viewer, id).isEmpty(), "No public report for a nearby free resident");
        var obstruction = worker.blockPosition().offset(0, 1, 1);
        level.setBlockAndUpdate(obstruction, Blocks.STONE.defaultBlockState());
        test.assertTrue(DecisionWatch.inspect(viewer, id).isEmpty(), "A field inspection saw through a wall");
        level.setBlockAndUpdate(obstruction, Blocks.AIR.defaultBlockState());

        var data = BandData.get(level);
        var team = new BandData.Band(UUID.randomUUID());
        team.playerMembers.add(viewer.getUUID());
        var member = new BandData.Member("Guard", BandData.Profession.WARDEN, BandData.TradeTheme.GEAR);
        data.add(team);
        data.addHand(team, id, member);
        worker.syncBand(team, member);
        test.assertTrue(DecisionWatch.inspect(viewer, id).isEmpty(), "A regular crew member saw a private report");
        team.administrators.add(viewer.getUUID());
        var roster = new BandMenu.View(BandMenu.Page.HANDS, id, 0, team.commander);
        viewer.containerMenu = new BandMenu(120, BandMenu.snapshot(viewer, roster));
        var before = worker.getPersistentData().copy();
        var report = DecisionWatch.poll(viewer, id);
        test.assertTrue(report != null && !report.getString("Task").isBlank() && report.contains("Results", Tag.TAG_LIST)
                        && before.equals(worker.getPersistentData()), "An authorized report was missing or wrote actor memory");
        test.assertTrue(DecisionWatch.poll(viewer, id) == null, "Repeated same-tick requests were not throttled");
        test.assertTrue(DecisionWatch.inspect(viewer, other.getUUID()).isEmpty(), "A request replaced the selected roster target");
        // The GUI must remain usable on a server which no longer has the
        // optional machine mod. Never bind a stale report to the next order.
        var job=new CompoundTag();
        var ticket=UUID.randomUUID();
        job.putUUID("Id",ticket);
        job.putBoolean("Active",true);
        var workerRow=new CompoundTag();
        workerRow.putUUID("Worker",id);
        workerRow.putString("Fault","input stalled");
        job.put("A",workerRow);
        var trace=new CompoundTag();
        trace.putUUID("Order",UUID.randomUUID());
        trace.putString("Route","old route");
        job.put("FactoryTrace",trace);
        team.workOrder.put("Job",job);
        var stale=DecisionWatch.inspect(viewer,id).toString();
        test.assertTrue(stale.contains("input stalled") && !stale.contains("old route"),"Stale report "+stale);
        trace.putUUID("Order",ticket);
        trace.putString("Route","new route");
        test.assertTrue(DecisionWatch.inspect(viewer,id).toString().contains("new route"),"Active order missing");
        team.workOrder.remove("Job");
        System.out.println("WATCH280 active=true stale=false permission=checked");
        team.administrators.remove(viewer.getUUID());
        test.assertTrue(DecisionWatch.inspect(viewer, id).isEmpty(), "A revoked administrator retained access");
        team.administrators.add(viewer.getUUID());
        viewer.setPos(worker.position().add(0, 0, DecisionWatch.RANGE + 1));
        test.assertTrue(DecisionWatch.inspect(viewer, id).isEmpty(), "The roster bypassed the distance limit");

        var oversized = new CompoundTag();
        oversized.putString("Private", "hidden");
        var lines = new ListTag();
        for (int i = 0; i < 20; i++) lines.add(StringTag.valueOf("x".repeat(500)));
        oversized.put("Plans", lines);
        var safe = DecisionWatch.displayFields(oversized);
        var shown = safe.getList("Plans", Tag.TAG_STRING);
        test.assertTrue(!safe.contains("Private") && shown.size() == 8 && shown.getString(0).length() <= 160,
                "A report exposed raw fields or exceeded display limits");
        test.succeed();
    }
}
