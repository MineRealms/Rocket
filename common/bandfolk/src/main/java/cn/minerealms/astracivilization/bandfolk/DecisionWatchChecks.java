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
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;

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
        var free = DecisionWatch.inspect(viewer, id, true);
        test.assertTrue(!free.isEmpty() && !free.contains("CanRoute") && !free.contains("Route"),
                "A free resident lost the public report or exposed navigation");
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
        test.assertTrue(DecisionWatch.inspect(viewer, id, true).isEmpty(), "A regular crew member saw a private report");
        team.administrators.add(viewer.getUUID());
        var roster = new BandMenu.View(BandMenu.Page.HANDS, id, 0, team.commander);
        viewer.containerMenu = new BandMenu(120, BandMenu.snapshot(viewer, roster));
        var journal = new ListTag();
        var event = new CompoundTag();
        event.putLong("At", level.getGameTime());
        event.putString("Skill", "HAUL");
        event.putInt("Result", 1);
        journal.add(event);
        worker.getPersistentData().put("AstraJournal", journal);
        var lessons = new ListTag();
        var foreign = new CompoundTag();
        foreign.putUUID("Teacher", viewer.getUUID());
        foreign.putUUID("Team", UUID.randomUUID());
        foreign.putUUID("Worker", id);
        foreign.putString("Target", "unrelated recipe");
        lessons.add(foreign);
        worker.getPersistentData().put("BandfolkRecordedLines", lessons);
        var before = worker.getPersistentData().copy();
        var report = DecisionWatch.poll(viewer, id, false);
        test.assertTrue(report != null && !report.getString("Task").isBlank() && report.contains("Results", Tag.TAG_LIST)
                        && before.equals(worker.getPersistentData()), "An authorized report was missing or wrote actor memory");
        test.assertTrue(DecisionWatch.poll(viewer, id, true) == null, "A page switch bypassed throttling");
        test.assertTrue(report.getBoolean("CanRoute") && !report.contains("Route"), "Overview sampled a route");
        test.assertTrue(report.getList("History", Tag.TAG_STRING).size() == 1 && !report.toString().contains("unrelated recipe"),
                "The profile dropped history or shared teaching from another crew");
        var start = worker.blockPosition();
        var steps = new java.util.ArrayList<Node>();
        for (int i = 0; i <= DecisionWatch.ROUTE_NODES + 2; i++)
            steps.add(new Node(start.getX() + i % 3, start.getY() + i % 2, start.getZ() - i % 2));
        var path = new Path(steps, start.east(), true);
        path.setNextNodeIndex(1);
        test.assertTrue(worker.getNavigation().moveTo(path, 1.0), "Could not install route fixture");
        test.assertTrue(!DecisionWatch.inspect(viewer, id).contains("Route"), "Overview included active navigation");
        var map = DecisionWatch.inspect(viewer, id, true);
        var nodes = map.getByteArray("Route");
        test.assertTrue(nodes.length == 3 * DecisionWatch.ROUTE_NODES && nodes[0] == 1 && nodes[1] == 1 && nodes[2] == -1
                        && map.getBoolean("Partial") && path.getNextNodeIndex() == 1 && worker.getNavigation().getPath() == path,
                "Route was unbounded, absolute or changed the current navigation");
        worker.getNavigation().stop();
        test.assertTrue(DecisionWatch.inspect(viewer, id, true).getByteArray("Route").length == 0,
                "A stopped path remained visible");
        test.assertTrue(DecisionWatch.inspect(viewer, other.getUUID()).isEmpty(), "A request replaced the selected roster target");
        // The GUI must remain usable on a server which no longer has the
        // optional machine mod. Never bind a stale report to the next order.
        var job=new CompoundTag();
        var ticket=UUID.randomUUID();
        job.putUUID("Id",ticket);
        job.putBoolean("Active",true);
        job.putInt("Count", 20);
        job.putInt("Counted", 7);
        job.putLong("CountedAt", level.getGameTime());
        var workerRow=new CompoundTag();
        workerRow.putUUID("Worker",id);
        workerRow.putString("Fault","input stalled");
        job.put("A",workerRow);
        var trace=new CompoundTag();
        trace.putUUID("Order",UUID.randomUUID());
        trace.putString("Route","old route");
        job.put("FactoryTrace",trace);
        team.workOrder.put("Job",job);
        var counted = DecisionWatch.inspect(viewer, id);
        test.assertTrue(counted.getInt("Progress") == 35 && !counted.getString("Scope").isBlank(),
                "Missing scoped progress from the latest inventory count");
        var stale=counted.toString();
        test.assertTrue(stale.contains("input stalled") && !stale.contains("old route"),"Stale report "+stale);
        trace.putUUID("Order",ticket);
        trace.putString("Route","new route");
        test.assertTrue(DecisionWatch.inspect(viewer,id).toString().contains("new route"),"Active order missing");
        team.workOrder.remove("Job");
        System.out.println("WATCH280 active=true stale=false permission=checked");
        team.administrators.remove(viewer.getUUID());
        test.assertTrue(DecisionWatch.inspect(viewer, id, true).isEmpty(), "A revoked administrator retained access");
        team.administrators.add(viewer.getUUID());
        viewer.setPos(worker.position().add(0, 0, DecisionWatch.RANGE + 1));
        test.assertTrue(DecisionWatch.inspect(viewer, id).isEmpty(), "The roster bypassed the distance limit");

        var oversized = new CompoundTag();
        oversized.putString("Private", "hidden");
        oversized.putBoolean("CanRoute", true);
        oversized.putByteArray("Route", new byte[]{1,2,3});
        oversized.putInt("Progress", 101);
        oversized.putLong("Elapsed", -1);
        oversized.putLong("Duration", 0);
        var lines = new ListTag();
        for (int i = 0; i < 20; i++) lines.add(StringTag.valueOf("x".repeat(500)));
        oversized.put("Plans", lines);
        oversized.put("History", lines);
        var safe = DecisionWatch.displayFields(oversized);
        var shown = safe.getList("Plans", Tag.TAG_STRING);
        test.assertTrue(!safe.contains("Private") && shown.size() == 8 && shown.getString(0).length() <= 160,
                "A report exposed raw fields or exceeded display limits");
        test.assertTrue(!safe.contains("Route") && !safe.contains("CanRoute") && !safe.contains("Progress")
                        && !safe.contains("Elapsed") && !safe.contains("Duration") && safe.getList("History", Tag.TAG_STRING).size()==8,
                "A provider injected a path, permissions, invalid timing or excess history");
        oversized.putInt("Progress", 50);
        oversized.putLong("Elapsed", 120);
        oversized.putLong("Duration", 240);
        var progress = DecisionWatch.displayFields(oversized);
        test.assertTrue(progress.getInt("Progress")==50 && progress.getLong("Elapsed")==120 && progress.getLong("Duration")==240,
                "Valid timing was lost");
        System.out.println("WATCH290 scoped=true relative=true capped=true readonly=true");
        test.succeed();
    }
}
