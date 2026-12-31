package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcStorageLids;
import cn.minerealms.astracivilization.storage.NpcTask;
import cn.minerealms.astracivilization.storage.NpcTask.Reason;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockEvent;

/** A sealed gathering order borrows a tool without replacing either combat hand. */
final class HandGather {
    private final ServerLevel level;
    private final HandEntity hand;
    private final BandData.Band band;
    private final SimpleContainer bag;
    private final HandTerrain.Project project;
    private final long now;

    private HandGather(ServerLevel level, HandEntity hand, BandData.Band band, HandTerrain.Project project) {
        this.level = level;
        this.hand = hand;
        this.band = band;
        this.project = project;
        this.bag = hand.jobs.freight;
        this.now = level.getGameTime();
    }

    static boolean work(ServerLevel level, HandEntity hand, BandData.Band band, HandTerrain.Project project, NpcTask task) {
        return new HandGather(level, hand, band, project).perform(task);
    }

    // A cancelled/replaced order may still have a real tool or drops on a worker.
    static boolean returnGoods(ServerLevel level, HandEntity hand, BandData.Band band) {
        if (hand.jobs.freight.isEmpty()) {
            hand.jobs.gatherId = null;
            hand.jobs.loanHome = null;
            return false;
        }
        if (level.getGameTime() < hand.jobs.gatherRetry) return true;
        return new HandGather(level, hand, band, null).visitBox(null, false);
    }

    private void warn(String key, BlockPos pos) {
        if (project != null && project.gather != null) project.gather.status = key;
        if (key.equals(hand.jobs.gatherWarning)) return;
        hand.jobs.gatherWarning = key;
        var players = level.getServer().getPlayerList();
        var issuer = project == null || project.requester == null ? null : players.getPlayer(project.requester);
        var recipient = issuer != null && band.canManage(issuer.getUUID()) ? issuer : players.getPlayer(band.commander);
        if (recipient != null) recipient.sendSystemMessage(Component.translatable("bandfolk.terrain." + key,
                hand.getDisplayName(), pos.toShortString()));
    }

    private boolean waitFor(String key, BlockPos pos, Reason reason, boolean next) {
        warn(key, pos);
        if (project == null) {
            hand.jobs.gatherRetry = now + 60;
            return true;
        }
        return HandTerrain.defer(level, hand, project, next, reason);
    }

    private boolean visitBox(GatherPlan.Target target, boolean mine) {
        if (!bag.isEmpty()) {
            var loan = hand.jobs.loanHome;
            boolean returnLoan = !bag.getItem(0).isEmpty() && loan != null && loan.dimension().equals(level.dimension())
                    && FieldSupply.backup(level,band,loan.pos());
            var box = returnLoan ? loan : band.strongbox;
            if (box == null || !box.dimension().equals(level.dimension()) || !level.hasChunkAt(box.pos())
                    || !EventHooks.canEntityGrief(level,hand))
                return waitFor("box_unavailable",hand.blockPosition(),Reason.DENIED,false);
            if (!HandStorage.inReach(level,hand,box.pos())) {
                if (!hand.brain.walkToStorage(box.pos(),1.0))
                    return waitFor("route",box.pos(),Reason.UNREACHABLE,false);
                return true;
            }
            var stock = FieldSupply.stock(level,hand,band,box.pos(),returnLoan);
            if (stock == null) return waitFor("box_unavailable",box.pos(),Reason.DENIED,false);
            NpcStorageLids.open(level,box.pos(),hand);
            ZombieChestOwnership.recordUse(level,box.pos());
            // Only the tool goes back to the lending depot. Drops belong in the account chest.
            for (int i=0; i<(returnLoan ? 1 : bag.getContainerSize()); i++) {
                var stack = bag.getItem(i);
                if (!stack.isEmpty()) HandJobs.insert(stock,stack);
            }
            if (returnLoan && bag.getItem(0).isEmpty() && !bag.isEmpty()) return true;
            if (!bag.isEmpty()) return waitFor("box_full",box.pos(),Reason.FULL,false);
        }
        hand.jobs.loanHome = null;
        hand.jobs.gatherId = null;
        if (target != null) {
            switch (FieldSupply.fetch(level,hand,band,project,target.pos(),target,null)) {
                case TRAVELLING -> { return true; }
                case BLOCKED -> { return waitFor("route",target.pos(),Reason.UNREACHABLE,true); }
                case WAITING -> { return waitFor(mine ? "need_pick" : "need_axe",target.pos(),Reason.MISSING,true); }
                case TAKEN -> project.gather.status = "";
            }
        }
        hand.jobs.gatherWarning = "";
        return true;
    }

    private boolean perform(NpcTask task) {
        var plan = project.gather;
        var target = plan.targets.get(project.cursor);
        var pos = target.pos();
        boolean mine = project.kind == HandTerrain.Kind.MINE;
        if (project.requester == null || !band.canManage(project.requester)
                || !EventHooks.canEntityGrief(level, hand))
            return waitFor("denied", pos, Reason.DENIED, false);
        if (!level.hasChunkAt(pos)) return waitFor("route", pos, Reason.UNLOADED, true);
        var state = level.getBlockState(pos);
        if (!state.is(target.block()) || (mine ? GatherPlan.grade(state) == null
                : GatherPlan.trunk(level, pos, target.block()) != target.height())) {
            warn("changed", pos);
            HandTerrain.advance(level, hand, band, project);
            return true;
        }
        var tool = bag.getItem(0);
        if (!target.accepts(tool, mine) || !bag.getItem(bag.getContainerSize() - 1).isEmpty()) {
            task.action(NpcTask.Action.FETCH);
            return visitBox(target, mine);
        }
        task.action(NpcTask.Action.WORK_CELL);
        if (!pos.closerToCenterThan(hand.getEyePosition(), 4.5) || !HandTerrain.canTouch(level, hand, pos)
                || hand.blockPosition().below().equals(pos)) {
            plan.lastSwing = -1;
            boolean walking = HandTerrain.travel(level, hand, project, pos);
            if (!walking) {
                hand.mind.blocked(pos);
                warn("route", pos);
            }
            return walking;
        }
        HandTerrain.stopApproach(project, hand);
        hand.getNavigation().stop();
        hand.getLookControl().setLookAt(pos.getX()+.5, pos.getY()+.5, pos.getZ()+.5, 30, 30);
        if (plan.lastSwing >= 0 && now - plan.lastSwing < 10) return true;
        if (plan.lastSwing >= 0 && now - plan.lastSwing <= 20) plan.worked += (int)(now - plan.lastSwing);
        plan.lastSwing = now;
        hand.displayTool(tool);
        hand.swing(InteractionHand.MAIN_HAND);
        task.progress();
        BandData.get(level).setDirty();
        plan.status = "";
        var skill = mine ? HandMind.Skill.MINE : HandMind.Skill.FELL;
        plan.duration = hand.mind.duration(skill, target.duration(level, tool, mine));
        if (plan.worked < plan.duration) return true;
        if (!harvest(target, tool)) return waitFor("denied", pos, Reason.DENIED, true);
        hand.mind.success(skill, pos);
        plan.status = "";
        hand.jobs.gatherWarning = "";
        HandTerrain.advance(level, hand, band, project);
        return true;
    }

    static boolean extract(CrewOrder w,GatherPlan.Target target,ItemStack tool) {
        return new HandGather(w.level,w.hand,w.band,null).harvest(target,tool);
    }

    private boolean harvest(GatherPlan.Target target, ItemStack tool) {
        // Protection mods get a cancellable break event, with a non-operator identity and no real player gear.
        var actor = FakePlayerFactory.get(level, new GameProfile(hand.getUUID(), "[Bandfolk]"));
        actor.setPos(hand.position());
        actor.setItemInHand(InteractionHand.MAIN_HAND, tool.copy());
        try {
            for (int i = 0; i < target.height(); i++) {
                var pos = target.pos().above(i);
                var state = level.getBlockState(pos);
                if (!state.is(target.block()) || !GatherPlan.allowed(level, actor, pos)
                        || !CrewSpace.mayUse(level, pos, band.commander)
                        || !state.canEntityDestroy(level, pos, hand)
                        || !net.neoforged.neoforge.event.EventHooks.onEntityDestroyBlock(hand, pos, state)
                        || !level.getEntities(hand, new AABB(pos.above()), e -> e.isAlive() && e.isPickable()).isEmpty()
                        || NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, actor)).isCanceled()) return false;
            }
        } finally {
            actor.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
        // Fell only the surveyed stem, top down. Count wear and award loot once per actual removal.
        for (int i = target.height() - 1; i >= 0; i--) {
            var pos = target.pos().above(i);
            var state = level.getBlockState(pos);
            if (tool.isEmpty() || !state.is(target.block()) || state.hasBlockEntity()) return false;
            var drops = Block.getDrops(state, level, pos, null, hand, tool);
            if (!level.destroyBlock(pos, false, hand)) return false;
            for (var drop : drops) {
                HandJobs.insert(bag, drop);
                if (!drop.isEmpty()) Block.popResource(level, pos, drop);
            }
            tool.hurtAndBreak(1, hand, EquipmentSlot.MAINHAND);
        }
        return true;
    }
}
