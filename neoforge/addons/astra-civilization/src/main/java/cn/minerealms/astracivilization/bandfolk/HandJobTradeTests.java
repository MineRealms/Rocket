package cn.minerealms.astracivilization.bandfolk;

import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class HandJobTradeTests {
    @GameTest(template="job_counter")
    public static void cargoSurvivesReloadAndReturnsExactlyOnce(GameTestHelper test) {
        var level=test.getLevel();
        BlockPos local=new BlockPos(1,1,1);
        test.setBlock(local,Blocks.BARREL);
        BlockPos pos=test.absolutePos(local);
        var barrel=BandService.container(level,GlobalPos.of(level.dimension(),pos));
        var custom=new ItemStack(Items.BREAD,7);
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, custom, tag -> tag.putString("Batch", "R1"));
        var resident=(HandEntity)EntityType.VILLAGER.create(level);
        resident.moveTo(pos.getX()+1.5,pos.getY(),pos.getZ()+0.5,0,0);
        var save=new CompoundTag();
        save.put("HeldStack",custom.save(level.registryAccess()));
        var source=new CompoundTag();
        source.putString("Dimension",level.dimension().location().toString());
        source.putLong("Pos",pos.asLong());
        save.put("HaulSource",source);
        var work=new HandJobs();
        work.load(save, test.getLevel().registryAccess());
        var persisted=new CompoundTag();
        work.save(persisted, test.getLevel().registryAccess());
        var resumed=new HandJobs();
        resumed.load(persisted, test.getLevel().registryAccess());
        // Returning cargo is a crew job. A free resident cannot access containers in protected mode.
        var data=BandData.get(level);
        var band=new BandData.Band(java.util.UUID.randomUUID());
        data.add(band);
        var member=new BandData.Member("Cargo recovery",BandData.Profession.HAULER,BandData.TradeTheme.FIELD);
        data.addHand(band,resident.getUUID(),member);
        try {
            resident.syncBand(band,member);
            resumed.returnCargo(resident);
            resumed.returnCargo(resident);
        } finally {
            data.removeHand(band,resident.getUUID());
            data.removeEmptyBand(band);
        }
        test.assertTrue(barrel.countItem(Items.BREAD)==7 && ItemStack.isSameItemSameComponents(custom,barrel.getItem(0)),
                "resumed/interrupted delivery must return the exact tagged stack once");
        test.succeed();
    }

    @GameTest(template="job_counter")
    public static void shipmentCapacityPreservesTagsAndRemainder(GameTestHelper test) {
        var bin=new SimpleContainer(2);
        var original=new ItemStack(Items.BREAD,63);
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, original, tag -> tag.putString("Batch", "A"));
        bin.setItem(0,original);
        var different=new ItemStack(Items.BREAD,5);
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, different, tag -> tag.putString("Batch", "B"));
        bin.setItem(1,different);
        var cargo=original.copyWithCount(8);
        test.assertTrue(HandJobs.capacity(bin,cargo)==1,"different NBT must not provide space");
        HandJobs.insert(bin,cargo);
        test.assertTrue(cargo.getCount()==7 && bin.getItem(0).getCount()==64 && bin.getItem(1).getCount()==5,"partial return lost cargo");
        test.succeed();
    }

    @GameTest(template="job_counter")
    public static void tradePriceStockAndSecondPayment(GameTestHelper test) {
        var example=JsonParser.parseString("""
                {"buy":{"item":"minecraft:emerald","count":2},"buyB":{"item":"minecraft:paper","count":1},
                 "sell":{"item":"minecraft:bread","count":1},"maxUses":5,"priceMultiplier":0.0}
                """).getAsJsonObject();
        var row=HandTradeCatalog.parse("field",0,example);
        var offer=row.offer(0);
        for(int use=0;use<5;use++) {
            int cost=Math.min(4,2+use);
            test.assertTrue(offer.getCostA().getCount()==cost, "incorrect temporary price");
            var emeralds=new ItemStack(Items.EMERALD,cost);
            test.assertTrue(!offer.take(emeralds,ItemStack.EMPTY) && emeralds.getCount()==cost, "missing second payment accepted");
            var paper=new ItemStack(Items.PAPER);
            test.assertTrue(offer.take(emeralds,paper) && paper.isEmpty() && emeralds.isEmpty(),"incorrect payment");
            offer.increaseUses();
            HandTradeCatalog.Entry.price(offer);
        }
        test.assertTrue(offer.isOutOfStock() && row.offer(5).isOutOfStock(), "stock limit did not survive reconstruction");
        var fresh=row.offer(0);
        test.assertTrue(!fresh.isOutOfStock() && fresh.getCostA().getCount()==2,"fresh-day stock or base price incorrect");
        test.succeed();
    }
}
