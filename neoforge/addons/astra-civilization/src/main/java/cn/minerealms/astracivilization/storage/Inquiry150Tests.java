package cn.minerealms.astracivilization.storage;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class Inquiry150Tests {
    @GameTest(template="hand_meadow",batch="reasoning150_inquiry")
    public static void aRememberedSourceIsOnlyALead(GameTestHelper t) {
        var level=t.getLevel();
        var center=t.absolutePos(new BlockPos(4,1,4)).atY(243);
        var far=center.east(3);
        var near=center.west(2);
        var stores=Set.of(far,near);
        var walls=Set.of(center.west(),center.west().above(),center.east(),center.east().above());
        try {
            for (var pos:stores) level.setBlockAndUpdate(pos,Blocks.BARREL.defaultBlockState());
            var stock=(Container)level.getBlockEntity(far);
            stock.setItem(0,new ItemStack(Items.OAK_LOG));
            var mob=EntityType.VILLAGER.create(level);
            mob.moveTo(far.west(),0,0);
            var bag=new SimpleContainer(3);
            var workshop=new NpcWorkshop(mob,worker->bag,(world,pos)->(Container)world.getBlockEntity(pos),()->true);
            long now=level.getGameTime();
            new NpcTask(mob).begin("SUPPLY",center,"SETTLEMENT");
            var order=new NpcWorkshop.Order(17,new NpcWoodPlan.Need(Items.OAK_LOG,1),null,now);
            workshop.accept(order,now);
            workshop.advance(level,center,stores::contains);
            workshop.stop();
            t.assertTrue(stock.isEmpty() && bag.countItem(Items.OAK_LOG)==1,"No verified withdrawal");
            var copy=EntityType.VILLAGER.create(level);
            copy.load(mob.saveWithoutId(new CompoundTag()));
            copy.moveTo(center,0,0);
            var memory=new NpcWorkState.Memory();
            var empty=new SimpleContainer(3);
            for (var pos:walls) level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            int[] reads={0};
            var state=memory.observe(level,copy,17,now,center,center,Items.OAK_LOG,empty,stores::contains,
                    pos->{reads[0]++; return (Container)level.getBlockEntity(pos);},pos->false);
            var first=memory.investigate(copy,state,Items.OAK_LOG);
            var second=memory.investigate(copy,state,Items.OAK_LOG);
            t.assertTrue(reads[0]==0 && state.sources().isEmpty() && first!=null && first.recalled()
                    && first.site().equals(far) && second!=null && !second.recalled() && second.site().equals(near)
                    && memory.investigate(copy,state,Items.OAK_LOG)==null,"Invented stock or repeated an exhausted lead");
            memory.startOrder();
            var other=memory.observe(level,copy,18,now,center,center,Items.OAK_LOG,empty,stores::contains,
                    pos->null,pos->false);
            var local=memory.investigate(copy,other,Items.OAK_LOG);
            t.assertTrue(local!=null && local.site().equals(near) && !local.recalled(),"Memory crossed settlement boundaries");
            for (var pos:walls) level.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
            var data=copy.getPersistentData().getCompound("AstraDeliberation");
            memory.observe(level,copy,17,now,center,center,Items.OAK_LOG,empty,stores::contains,pos->null,pos->false);
            t.assertTrue(data.getList("MaterialLeads",10).size()==1,"Denial became evidence of missing stock");
            var checked=memory.observe(level,copy,17,now,center,center,Items.OAK_LOG,empty,stores::contains,
                    pos->(Container)level.getBlockEntity(pos),pos->false);
            t.assertTrue(!data.contains("MaterialLeads") && checked.sources().isEmpty() && empty.isEmpty()
                    && bag.countItem(Items.OAK_LOG)==1,"An empty authorised inspection failed to retire the lead");
        } finally {
            for (var pos:walls) level.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
            for (var pos:stores) level.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
        }
        t.succeed();
    }
}
