package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcStorageLids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.block.Blocks;

import static cn.minerealms.astracivilization.bandfolk.SupplyPlan.Failure;

/** Physical, local worksite supplies. Only explicitly bound backup boxes authorize crafting. */
final class FieldSupply {
    enum Result { TRAVELLING, TAKEN, WAITING, BLOCKED }
    static final String PRIMARY = "账箱";
    static final String[] BACKUPS = {"后备箱","后备箱2"};

    static boolean backup(ServerLevel level, BandData.Band band, BlockPos pos) {
        for (String name : BACKUPS)
            if (pos.equals(SupplyPlan.bound(level,band,name))) return true;
        return false;
    }

    static Container stock(ServerLevel level, HandEntity hand, BandData.Band band, BlockPos pos, boolean backup) {
        if (!level.hasChunkAt(pos) || HandStorage.locked(level,pos) || HandStorage.streetBin(level,pos)
                || !CrewSpace.mayUse(level,pos,band.commander) || !HandJobs.availableTo(level,pos,hand)) return null;
        if (!backup) return HandStorage.available(level,band,pos);
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof net.minecraft.world.level.block.ChestBlock || state.is(Blocks.BARREL))
                || !backup(level,band,pos)) return null;
        return HandStorage.forOrder(level,band,pos);
    }

    static Result fetch(ServerLevel level, HandEntity hand, BandData.Band band, HandTerrain.Project order,
                        BlockPos work, GatherPlan.Target target, Item material) {
        boolean mine = order.kind == HandTerrain.Kind.MINE;
        boolean tool = target != null;
        var bag = hand.jobs.freight;
        if (!bag.isEmpty() || order.requester == null || !band.canManage(order.requester)) return Result.WAITING;
        String goal = order.id+"/"+(tool ? target.block()+"/"+target.height() : material.toString());
        var plan = new SupplyPlan(level,hand,tool ? SupplyPlan.Need.TOOL : SupplyPlan.Need.MATERIAL,goal,work);
        if (band.strongbox != null && band.strongbox.dimension().equals(level.dimension()))
            plan.add(PRIMARY,band.strongbox.pos());
        for (String name : BACKUPS) plan.add(name,SupplyPlan.bound(level,band,name));
        var s = plan.choose();
        if (s != null) {
            var pos = s.pos();
            boolean backup = !PRIMARY.equals(s.key());
            if (!HandStorage.inReach(level,hand,pos) && (tool || backup || !atBuildingStock(level,hand,pos))) {
                if (!plan.stalled(s)) {
                    hand.brain.walkToStorage(pos,1.0);
                    return Result.TRAVELLING;
                }
                plan.fail(s,Failure.BLOCKED);
            } else {
                hand.getNavigation().stop();
                var box = stock(level,hand,band,pos,backup);
                if (box == null) plan.fail(s,HandJobs.availableTo(level,pos,hand)?Failure.DENIED:Failure.BUSY);
                else if (!HandJobs.turn(level,pos,hand)) plan.fail(s,Failure.BUSY);
                else {
                    NpcStorageLids.open(level,pos,hand);
                    ZombieChestOwnership.recordUse(level,pos);
                    ItemStack item = take(level,box,band,s.key(),target,mine,material);
                    if (item.isEmpty() && backup && tool && bench(level,hand,band,pos))
                        item = craft(level,box,band,s.key(),target,mine);
                    if (!item.isEmpty()) {
                        bag.setItem(0,item);
                        hand.jobs.loanHome = GlobalPos.of(level.dimension(),pos);
                        hand.jobs.gatherId = order.id;
                        hand.jobs.gatherWarning = "";
                        plan.success(s);
                        return Result.TAKEN;
                    }
                    plan.fail(s,Failure.EMPTY);
                }
            }
            if (plan.hasAlternative()) return Result.TRAVELLING;
        }
        plan.endSweep();
        return plan.unknown() == null ? Result.WAITING : Result.BLOCKED;
    }

    static boolean atBuildingStock(ServerLevel level, HandEntity hand, BlockPos pos) {
        return pos.closerToCenterThan(hand.position(),4.5)
                && (HandTerrain.canTouch(level,hand,pos) || HandTerrain.canTouch(level,hand,pos,pos.getCenter().add(0,.49,0)));
    }

    private static ItemStack take(ServerLevel level, Container box, BandData.Band band, String key,
                                   GatherPlan.Target target, boolean mine, Item material) {
        int best = -1;
        double score = Double.POSITIVE_INFINITY;
        for (int i=0;i<box.getContainerSize();i++) {
            var item = box.getItem(i);
            if (target != null ? !target.accepts(item,mine) : !item.is(material) || NeoCivilCompat.hasData(item)) continue;
            int keep = CrewOrder.reserve(band.workOrder,key,item);
            if (keep > 0 && CrewOrder.count(box,item) <= keep) continue;
            if (target == null) { best=i; break; }
            double cost = target.duration(level,item,mine)
                    + 20.0 * target.height() / Math.max(1,item.getMaxDamage()-item.getDamageValue());
            if (cost < score) { best=i; score=cost; }
        }
        if (best < 0) return ItemStack.EMPTY;
        var result = box.removeItem(best,1);
        box.setChanged();
        return result;
    }

    private static boolean bench(ServerLevel level, HandEntity hand, BandData.Band band, BlockPos box) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var at = box.relative(side);
            if (level.hasChunkAt(at) && level.getBlockState(at).is(Blocks.CRAFTING_TABLE)
                    && CrewSpace.mayUse(level,at,band.commander) && HandStorage.inReach(level,hand,at)) return true;
        }
        return false;
    }

    private static ItemStack craft(ServerLevel level, Container box, BandData.Band band, String key,
                                    GatherPlan.Target target, boolean mine) {
        var sticks = new ItemStack(Items.STICK);
        if (CrewOrder.count(box,sticks) - CrewOrder.reserve(band.workOrder,key,sticks) < 2) return ItemStack.EMPTY;
        for (boolean stone : new boolean[]{true,false}) {
            Item head = stone ? Items.COBBLESTONE : Items.IRON_INGOT;
            Item result = mine ? (stone ? Items.STONE_PICKAXE : Items.IRON_PICKAXE)
                    : (stone ? Items.STONE_AXE : Items.IRON_AXE);
            var pieces = new ItemStack(head);
            if (!target.accepts(new ItemStack(result),mine)
                    || CrewOrder.count(box,pieces) - CrewOrder.reserve(band.workOrder,key,pieces) < 3) continue;
            var holder=level.getRecipeManager().byKey(BuiltInRegistries.ITEM.getKey(result)).orElse(null);
            if (holder==null || !(holder.value() instanceof CraftingRecipe recipe)) continue;
            var grid = new TransientCraftingContainer(new AbstractContainerMenu(null,-1) {
                @Override public boolean stillValid(Player p) { return false; }
                @Override public ItemStack quickMoveStack(Player p,int slot) { return ItemStack.EMPTY; }
            },3,3);
            for (int slot : new int[]{0,1,mine ? 2 : 3}) grid.setItem(slot,pieces.copy());
            grid.setItem(4,sticks.copy());
            grid.setItem(7,sticks.copy());
            var input=grid.asCraftInput();
            if (!recipe.matches(input,level)) continue;
            var made = recipe.assemble(input,level.registryAccess());
            if (!made.is(result) || made.getCount()!=1 || !target.accepts(made,mine)
                    || recipe.getRemainingItems(input).stream().anyMatch(stack -> !stack.isEmpty())) continue;
            // Vanilla storage only. Recheck both debits before granting a tool.
            var debits = new java.util.ArrayList<ItemStack>();
            if (debit(box,pieces,3,debits) && debit(box,sticks,2,debits)) return made;
            for (var item : debits) HandJobs.insert(box,item);
            return ItemStack.EMPTY;
        }
        return ItemStack.EMPTY;
    }

    private static boolean debit(Container box, ItemStack kind, int amount, java.util.List<ItemStack> debits) {
        int before = CrewOrder.count(box,kind);
        int remaining = amount;
        for (int i=0;i<box.getContainerSize() && remaining>0;i++) {
            if (!CrewOrder.same(box.getItem(i),kind)) continue;
            var removed = box.removeItem(i,remaining);
            debits.add(removed);
            if (!CrewOrder.same(removed,kind)) return false;
            remaining -= removed.getCount();
        }
        box.setChanged();
        return remaining==0 && before-CrewOrder.count(box,kind)==amount;
    }
}
