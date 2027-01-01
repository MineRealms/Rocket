package cn.minerealms.astracivilization.bandfolk;

import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class PortMigrationTests {
    @GameTest(template = "crew_yard", batch = "port_migration")
    public static void legacyOrdersAndComponentReservesSurviveTwoReloads(GameTestHelper test) {
        var owner = UUID.randomUUID();
        var old = new CompoundTag();
        old.putBoolean("Paused", true);
        var job = new CompoundTag();
        job.putBoolean("Active", true);
        job.putInt("Target", 48);
        old.put("Job", job);
        var sample = new ItemStack(Items.BREAD);
        sample.set(DataComponents.CUSTOM_NAME, Component.literal("Reserved ration"));
        var rule = new CompoundTag();
        rule.putString("Source", "Warehouse");
        rule.put("Kind", sample.save(test.getLevel().registryAccess()));
        rule.putInt("Count", 4096);
        var rules = new ListTag();
        rules.add(rule);
        old.put("Keep", rules);
        var band = new CompoundTag();
        band.putUUID("Owner", owner);
        band.put("WorkOrder", old);
        var bands = new ListTag();
        bands.add(band);
        var root = new CompoundTag();
        root.put("Bands", bands);
        var migrated = BandData.load(root);
        var book = migrated.owned(owner).workOrder;
        test.assertTrue(book.getBoolean("Paused") && book.getCompound("Job").equals(job), "Lost legacy job or pause state");
        test.assertTrue(CrewOrder.reserve(book, "Warehouse", sample) == 4096
                && CrewOrder.reserve(book, "Warehouse", new ItemStack(Items.BREAD)) == 0,
                "Lost reserve count or item components");
        var saved = migrated.save(test.getLevel().registryAccess());
        var savedBand = saved.getList("Bands", Tag.TAG_COMPOUND).getCompound(0);
        test.assertTrue(savedBand.contains("CrewOrder") && !savedBand.contains("WorkOrder"), "Did not normalize save key");
        test.assertTrue(BandData.load(saved).owned(owner).workOrder.equals(book), "Second reload changed migrated orders");

        var current = new CompoundTag();
        current.putBoolean("Paused", false);
        var currentRules = new CompoundTag();
        var currentRule = NeoCivilCompat.save(sample);
        currentRule.putString("Box", "Warehouse");
        currentRule.putInt("Min", 7);
        currentRules.put("S1", currentRule);
        current.put("Keep", currentRules);
        band.put("CrewOrder", current);
        var combined = BandData.load(root).owned(owner).workOrder;
        test.assertTrue(!combined.getBoolean("Paused") && combined.getCompound("Job").equals(job)
                && CrewOrder.reserve(combined, "Warehouse", sample) == 7, "Legacy values overwrote current orders");
        test.succeed();
    }

    @GameTest(template = "crew_yard", batch = "port_migration")
    public static void crewLootNeverOverridesAnItemsPickupOwner(GameTestHelper test) {
        var level = test.getLevel();
        var item = new ItemEntity(level, 0, 200, 0, new ItemStack(Items.IRON_INGOT));
        test.assertTrue(HandJobs.unreserved(item), "Unowned loot was blocked");
        var saved = item.saveWithoutId(new CompoundTag());
        saved.putUUID("Owner", UUID.randomUUID());
        item.load(saved);
        test.assertTrue(!HandJobs.unreserved(item), "Crew can take an owned item");
        item.getPersistentData().putLong("AstraLootUntil", level.getGameTime() - 1);
        test.assertTrue(!HandJobs.unreserved(item), "An expired worker reservation bypassed the pickup owner");
        saved.remove("Owner");
        saved.putUUID("Thrower", UUID.randomUUID());
        var thrown = new ItemEntity(level, 0, 200, 0, new ItemStack(Items.IRON_INGOT));
        thrown.load(saved);
        test.assertTrue(HandJobs.unreserved(thrown), "Thrower was confused with pickup owner");
        test.succeed();
    }
}
