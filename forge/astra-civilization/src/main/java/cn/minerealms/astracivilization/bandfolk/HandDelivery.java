package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcStorageLids;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;
import static cn.minerealms.astracivilization.bandfolk.BandData.*;
import static cn.minerealms.astracivilization.bandfolk.ErrandPlan.*;

/** Server-thread executor. The item itself belongs only to HandJobs, never to an order or a memory. */
final class HandDelivery {
    enum Goods {
        WHEAT(Items.WHEAT, "小麦"), BREAD(Items.BREAD, "面包"), CARROT(Items.CARROT, "胡萝卜"),
        POTATO(Items.POTATO, "马铃薯"), OAK_LOG(Items.OAK_LOG, "橡木原木");

        final Item item;
        final String title;
        Goods(Item item, String title) { this.item = item; this.title = title; }
        ChestMode target() { return this == OAK_LOG ? ChestMode.SORT_ORE : ChestMode.SORT_FOOD; }
    }

    final ErrandMemory memory = new ErrandMemory();
    private CompoundTag task = new CompoundTag();
    private Goods goods;
    private BlockPos verified, walking, origin;
    private long startedWalk, nextAsk, nextDecision, escapeUntil;
    private BlockPos reserved;
    private Goal current = Goal.ROUTINE;

    void save(CompoundTag out) {
        memory.save(out);
        if (!task.isEmpty()) out.put("Delivery", task.copy());
    }

    void load(CompoundTag in) {
        memory.load(in);
        task = in.getCompound("Delivery").copy();
        goods = null;
        if (task.hasUUID("Issuer") && task.hasUUID("Team") && task.getInt("Remaining") > 0
                && task.getInt("Remaining") <= 64 && task.getBoolean("Active")) {
            try { goods = Goods.valueOf(task.getString("Item")); }
            catch (IllegalArgumentException ignored) { task.putBoolean("Active", false); }
        }
        interrupt();
    }

    void interrupt() {
        walking = verified = null;
        reserved = null;
        nextDecision = 0;
    }

    boolean active() { return goods != null; }
    int remaining() { return task.getInt("Remaining"); }
    boolean belongsTo(Band band) { return task.hasUUID("Team") && band.commander.equals(task.getUUID("Team")); }
    private Component details() {
        String action = task.getString("Action");
        String reason = task.getString("Reason");
        String work = switch (action) {
            case "APPROACH" -> "去仓库";
            case "VERIFY" -> "复核库存";
            case "TAKE" -> "取货";
            case "TRANSPORT" -> "运送中";
            case "DEPOSIT" -> "已核对入库";
            case "ASK" -> "打听货源";
            case "DELEGATE" -> "请同伴接手";
            case "RECEIPT" -> "收到同伴回执";
            case "WAIT" -> "等待条件变化";
            case "ESCAPE" -> "避险";
            default -> "";
        };
        String cause = switch (reason) {
            case "EMPTY" -> "仓库缺货";
            case "LOCKED" -> "缺少钥匙";
            case "DOOR" -> "铁门挡路";
            case "BLOCKED", "NO_ROUTE" -> "道路不通";
            case "FULL" -> "目的箱已满";
            case "BAG_FULL" -> "搬运位已满";
            case "RESERVED" -> "同伴已预留";
            case "DENIED", "WRONG_ORDER" -> "权限或指令改变";
            case "FIRE" -> "发现火情";
            case "GONE" -> "工人或容器已离开";
            case "CANCELLED" -> "已撤单";
            case "HUNGRY" -> "需要进食";
            case "TIMEOUT" -> "已到期限";
            case "MISMATCH" -> "货物数量不符";
            default -> "";
        };
        return cause.isEmpty() ? CrewText.text(work) : CrewText.text(work).append("  ").append(CrewText.text(cause)).append(" (" + reason + ")");
    }

    String status() { return statusMessage().getString(); }

    Component statusMessage() {
        if (task.isEmpty()) return CrewText.tr("errand.none");
        String result = active() ? "执行中" : task.hasUUID("Assigned") ? "已转交" : remaining() == 0 ? "已送达" : "已停止";
        return CrewText.tr("errand.report", CrewText.text(result), goods == null ? task.getString("Title") : goods.item.getDescription(),
                task.getInt("Count") - remaining(), task.getInt("Count"), details(), task.getInt("Repeats"),
                task.getLong("Recovery"), task.getLong("DecisionNs") / Math.max(1, task.getInt("Decisions")) / 1000);
    }

    void observe(ServerLevel level, HandEntity hand, Band band, BlockPos pos, Container box) {
        memory.scope(band.commander, level.dimension().location().toString());
        for (Goods type : Goods.values())
            memory.witness(pos, type.name(), box.countItem(type.item), hand.getUUID(), level.getGameTime());
    }

    private static List<BlockPos> marks(HandEntity hand, Band band, ChestMode kind) {
        return band.marks.entrySet().stream().filter(e -> e.getValue() == kind && !e.getKey().equals(band.strongbox)
                && e.getKey().dimension().equals(hand.level().dimension()))
                .map(e -> e.getKey().pos()).filter(p -> p.closerToCenterThan(hand.position(), 48))
                .sorted(Comparator.comparingDouble(p -> p.distSqr(hand.blockPosition())))
                .limit(12).toList();
    }

    private static boolean willing(HandEntity hand, Band band) {
        return hand.isAlive() && band.commander.equals(hand.commander()) && band.hands.containsKey(hand.getUUID())
                && band.effectiveOrder(hand.getUUID()) == Order.WORK
                && hand.loyalty() >= 20 && !hand.recovery.critical() && hand.getTarget() == null
                && !hand.isOnFire() && !hand.isTrading() && !hand.isSleeping();
    }

    Reason accept(ServerLevel level, HandEntity hand, Band band, UUID issuer, Goods type, int count) {
        long day = Math.floorMod(level.getDayTime(), 24000L);
        if (!band.canManage(issuer) || type == null || count < 1 || count > 64
                || !ForgeEventFactory.getMobGriefingEvent(level, hand)) return Reason.DENIED;
        if (!willing(hand, band)) return Reason.WRONG_ORDER;
        if (active() || hand.jobs.isCarrying() || !hand.jobs.freight.isEmpty()
                || CrewOrder.assigned(level, hand)) return Reason.BAG_FULL;
        if (day >= 12000) return Reason.TIMEOUT;
        var sources = marks(hand, band, ChestMode.INTAKE);
        if (sources.isEmpty() || marks(hand, band, type.target()).isEmpty()) return Reason.GONE;
        if (sources.stream().noneMatch(p -> HandJobs.availableTo(level, p, hand))) return Reason.RESERVED;

        hand.jobs.interrupt(hand);
        hand.brain.stopScavenging();
        hand.getNavigation().stop();
        HandJobs.release(level, hand);
        interrupt();
        nextAsk = escapeUntil = 0;
        current = Goal.ROUTINE;
        goods = type;
        task = new CompoundTag();
        task.putBoolean("Active", true);
        task.putString("Item", goods.name());
        task.putString("Title", goods.title);
        task.putUUID("Issuer", issuer);
        task.putUUID("Team", band.commander);
        task.putUUID("Id", UUID.randomUUID());
        task.putString("World", level.dimension().location().toString());
        memory.scope(band.commander, task.getString("World"));
        task.putInt("Count", count);
        task.putInt("Remaining", count);
        task.putLong("Started", level.getGameTime());
        task.putLong("Progress", level.getGameTime());
        task.putLong("Deadline", level.getGameTime() + 12000 - day);
        task.putLong("Night", level.getDayTime() + 12000 - day);
        // Claim synchronously, so two commands in one tick cannot both promise the last sack.
        var plan = plan(level, hand, band, false);
        if (plan.first() != Action.WAIT && HandJobs.lease(level, point(level, plan.source()), hand))
            reserved = BlockPos.of(plan.source());
        return Reason.NONE;
    }

    private static GlobalPos point(ServerLevel level, long pos) {
        return GlobalPos.of(level.dimension(), BlockPos.of(pos));
    }

    private void tell(ServerLevel level, HandEntity hand) {
        var player = level.getServer().getPlayerList().getPlayer(task.getUUID("Issuer"));
        if (player != null) player.sendSystemMessage(hand.getName().copy().append("  ").append(statusMessage()));
    }

    void finish(ServerLevel level, HandEntity hand, Reason why) {
        if (!active()) return;
        HandJobs.release(level, hand);
        hand.getNavigation().stop();
        if (hand.jobs.isCarrying()) hand.jobs.returnCargo(hand);
        task.putBoolean("Active", false);
        task.putLong("Finished", level.getGameTime());
        if (why == Reason.CANCELLED) task.putInt("Interventions", task.getInt("Interventions") + 1);
        if (why != Reason.NONE) task.putString("Reason", why.name());
        if (why==Reason.NONE && remaining()==0)
            hand.mind.lessons.feedback(hand,WorkLessons.Job.HAUL,true,task.getInt("Effort"),task.getDouble("Estimate")+20);
        if (task.hasUUID("Sender") && level.getEntity(task.getUUID("Sender")) instanceof HandEntity sender) {
            var parent = sender.jobs.delivery;
            if (parent.task.hasUUID("Id") && parent.task.getUUID("Id").equals(task.getUUID("Id"))) {
                if (why != Reason.CANCELLED && why != Reason.WRONG_ORDER) {
                    parent.memory.rate(hand.getUUID(), "Promises", remaining() == 0, level.getGameTime());
                    sender.mind.receipt(hand, remaining() == 0);
                    if (remaining()==0)
                        sender.mind.lessons.feedback(hand,WorkLessons.Job.HAUL,true,
                                task.getInt("Effort"),task.getDouble("Estimate")+20);
                }
                parent.task.remove("Assigned");
                parent.task.putInt("Remaining", remaining());
                parent.task.putString("Reason", why.name());
                parent.task.putString("Action", "RECEIPT");
            }
        }
        goods = null;
        interrupt();
        if (!task.hasUUID("Assigned")) tell(level, hand);
    }

    private List<HandEntity> colleagues(ServerLevel level, HandEntity hand, Band band) {
        return level.getEntitiesOfClass(HandEntity.class, hand.getBoundingBox().inflate(8),
                other -> other != hand && other.isAlive() && band.commander.equals(other.commander())
                        && band.hands.containsKey(other.getUUID()) && !other.isSleeping()
                        && hand.distanceToSqr(other) <= 64 && hand.hasLineOfSight(other));
    }

    private boolean ask(ServerLevel level, HandEntity hand, Band band) {
        long now = level.getGameTime();
        nextAsk = now + 160;
        var nearby = colleagues(level, hand, band);
        nearby.sort(Comparator.comparingInt(h -> -memory.rating(h.getUUID(), "Directions") - memory.rating(h.getUUID(), "News")));
        boolean learned = false;
        for (var speaker : nearby) {
            var records = speaker.jobs.delivery.memory;
            records.scope(band.commander, level.dimension().location().toString());
            for (var source : marks(hand, band, ChestMode.INTAKE)) {
                learned |= memory.hear(source, goods.name(), speaker.getUUID(), records.at(source, goods.name()), now);
            }
        }
        return learned;
    }

    private boolean delegate(ServerLevel level, HandEntity hand, Band band, BlockPos locked) {
        if (task.hasUUID("Sender") || hand.jobs.isCarrying()) return false;
        var helpers = colleagues(level, hand, band);
        helpers.sort(Comparator.comparingDouble(h -> h.mind.assignmentCost(HandMind.Skill.DELIVER)
                + hand.mind.lessons.colleague(h.getUUID(),WorkLessons.Job.HAUL)
                - 2 * memory.rating(h.getUUID(), "Promises") - hand.mind.bond(h.getUUID())));
        for (var other : helpers) {
            if (locked != null && !HandStorage.unlocks(level, locked, other)) continue;
            var child = other.jobs.delivery;
            if (child.accept(level, other, band, task.getUUID("Issuer"), goods, remaining()) != Reason.NONE) continue;
            child.task.putUUID("Sender", hand.getUUID());
            child.task.putUUID("Id", task.getUUID("Id"));
            child.task.putLong("Night", task.getLong("Night"));
            child.task.putLong("Deadline", task.getLong("Deadline"));
            if (task.contains("Incident")) child.task.putLong("Incident", task.getLong("Incident"));
            task.putUUID("Assigned", other.getUUID());
            task.putString("Action", Action.DELEGATE.name());
            finish(level, hand, Reason.NONE);
            tell(level, hand);
            return true;
        }
        return false;
    }

    private Plan plan(ServerLevel level, HandEntity hand, Band band, boolean social) {
        long now = level.getGameTime();
        boolean carrying = hand.jobs.isCarrying();
        var here = hand.blockPosition();
        var options = new ArrayList<Option>();
        var targets = marks(hand, band, goods.target());
        var sources = carrying ? List.of(here) : marks(hand, band, ChestMode.INTAKE);
        // A new destination costs a path rebuild and a decision interval. Passing an old
        // failed shelf should not by itself make us abandon a better, reserved route.
        var committed = walking != null ? walking : reserved;
        for (var source : sources) {
            if (!carrying && (!HandJobs.availableTo(level, source, hand) || memory.deferred(source, goods.name(), now)
                    || hand.brain.routeDeferred(source))) continue;
            boolean close = !carrying && HandStorage.inReach(level, hand, source);
            double walk = carrying || close ? 0 : memory.cost(here, source, now)
                    + hand.mind.lessons.routeCost(here,source);
            double doubt = carrying ? 0 : memory.risk(source, goods.name(), now)
                    + (close ? 0 : memory.uncertainty(source, goods.name(), now));
            for (var target : targets) {
                if (memory.deferred(target, goods.name(), now) || hand.brain.routeDeferred(target)
                        || !HandJobs.availableTo(level, target, hand)) continue;
                boolean arrived = carrying && HandStorage.inReach(level, hand, target);
                int switchCost = committed == null || committed.equals(carrying ? target : source) ? 0 : 15;
                options.add(new Option(source.asLong(), target.asLong(), close, close && source.equals(verified),
                        arrived, carrying, walk, arrived ? 0 : memory.cost(source, target, now),
                        doubt + switchCost + memory.risk(target, goods.name(), now)));
            }
        }
        return best(options, social && !carrying && now >= nextAsk && walking == null
                && (sources.size() > 1 || options.isEmpty()), social && !carrying
                && !task.hasUUID("Sender") && task.getBoolean("NeedHelp"));
    }

    private Result walk(ServerLevel level, HandEntity hand, BlockPos goal, Action action) {
        long now = level.getGameTime();
        if (!goal.equals(walking)) {
            walking = goal;
            origin = hand.blockPosition();
            startedWalk = now;
            task.putDouble("Estimate",task.getDouble("Estimate")+5*Math.sqrt(origin.distSqr(goal)));
        }
        if (now - startedWalk < 200 && level.hasChunkAt(goal)) {
            if (hand.brain.walkToStorage(goal, 1.05) || !hand.brain.routeDeferred(goal))
                return new Result(action, Reason.NONE, false, 0);
        }
        var hit = level.clip(new ClipContext(hand.getEyePosition(), Vec3.atCenterOf(goal),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, hand));
        boolean door = hit.getBlockPos().closerToCenterThan(hand.position(), 8)
                && level.getBlockState(hit.getBlockPos()).is(Blocks.IRON_DOOR);
        memory.travelled(origin, goal, false, now - startedWalk, now);
        if (level.hasChunkAt(goal)) hand.mind.lessons.route(origin,goal,false,(int)(now-startedWalk));
        return Result.fail(action, door ? Reason.DOOR : Reason.BLOCKED);
    }

    private Result execute(ServerLevel level, HandEntity hand, Band band, Plan plan, BlockPos pos) {
        long now = level.getGameTime();
        Action action = plan.first();
        if (action == Action.ASK) return ask(level, hand, band) ? Result.ok(action, 0) : Result.fail(action, Reason.NO_HELPER);
        if (action == Action.DELEGATE) {
            task.remove("NeedHelp");
            return delegate(level, hand, band, null) ? Result.ok(action, 0) : Result.fail(action, Reason.NO_HELPER);
        }
        if (action == Action.WAIT) return new Result(action, Reason.NONE, false, 0);

        var key = GlobalPos.of(level.dimension(), pos);
        boolean carrying = hand.jobs.isCarrying();
        if (band.marks.get(key) != (carrying ? goods.target() : ChestMode.INTAKE)) return Result.fail(action, Reason.GONE);
        if (reserved != null && !reserved.equals(pos)) {
            HandJobs.release(level, hand);
            verified = null;
        }
        if (!HandJobs.lease(level, key, hand)) return Result.fail(action, Reason.RESERVED);
        reserved = pos;
        if (action == Action.APPROACH || action == Action.TRANSPORT) return walk(level, hand, pos, action);
        if (!HandStorage.inReach(level, hand, pos)) return Result.fail(action, Reason.BLOCKED);
        if (walking != null && walking.equals(pos)) {
            memory.travelled(origin, pos, true, now - startedWalk, now);
            hand.mind.lessons.route(origin,pos,true,(int)(now-startedWalk));
            walking = null;
        }
        hand.getNavigation().stop();
        if (!ForgeEventFactory.getMobGriefingEvent(level, hand)) return Result.fail(action, Reason.DENIED);
        Container box = HandStorage.available(level, band, pos);
        if (box == null) return Result.fail(action, Reason.GONE);
        if (!HandStorage.unlocks(level, pos, hand)) return Result.fail(action, Reason.LOCKED);
        NpcStorageLids.open(level, pos, hand);
        ZombieChestOwnership.recordUse(level, pos);
        int before = box.countItem(goods.item);
        if (action == Action.DEPOSIT) {
            var stack = hand.jobs.shipment();
            if (!stack.is(goods.item)) return Result.fail(action, Reason.MISMATCH);
            if (HandJobs.capacity(box, stack) == 0) return Result.fail(action, Reason.FULL);
            int amount = stack.getCount();
            HandJobs.insert(box, stack);
            int moved = box.countItem(goods.item) - before;
            if (moved <= 0 || moved != amount - stack.getCount()) return Result.fail(action, Reason.MISMATCH);
            task.putInt("Remaining", remaining() - moved);
            if (remaining() == 0) hand.mind.success(HandMind.Skill.DELIVER, pos);
            memory.witness(pos, goods.name(), before + moved, hand.getUUID(), now);
            if (!hand.jobs.isCarrying()) hand.jobs.returnCargo(hand);
            HandJobs.release(level, hand);
            return Result.ok(action, moved);
        }
        observe(level, hand, band, pos, box);
        if (before == 0) return Result.fail(action, Reason.EMPTY);
        if (action == Action.VERIFY) {
            verified = pos;
            return Result.ok(action, 0);
        }
        if (action != Action.TAKE || !pos.equals(verified)) return Result.fail(action, Reason.STALE);
        if (hand.jobs.isCarrying()) return Result.fail(action, Reason.BAG_FULL);
        for (int i = 0; i < box.getContainerSize(); i++) {
            if (!box.getItem(i).is(goods.item)) continue;
            int amount = Math.min(remaining(), BandConfig.get().haulBatch);
            var taken = box.removeItem(i, amount);
            if (taken.isEmpty()) return Result.fail(action, Reason.EMPTY);
            hand.jobs.receive(taken, key, point(level, plan.destination()));
            box.setChanged();
            observe(level, hand, band, pos, box);
            memory.collected(pos, goods.name(), now);
            verified = null;
            HandJobs.release(level, hand);
            return taken.is(goods.item) && taken.getCount() <= amount && before - box.countItem(goods.item) == taken.getCount()
                    ? Result.ok(action, taken.getCount()) : Result.fail(action, Reason.MISMATCH);
        }
        return Result.fail(action, Reason.EMPTY);
    }

    private void record(Result result, long now) {
        task.putString("Action", result.action().name());
        if (result.reason() != Reason.NONE) task.putInt("Failures", task.getInt("Failures") + 1);
        if (result.reason() != Reason.NONE) {
            task.putString("Reason", result.reason().name());
            if (!task.contains("Incident")) task.putLong("Incident", now);
        }
        if (result.moved() > 0) {
            task.putLong("Progress", now);
            if (task.contains("Incident")) {
                task.putLong("Recovery", task.getLong("Recovery") + now - task.getLong("Incident"));
                task.putInt("Recoveries", task.getInt("Recoveries") + 1);
                task.remove("Incident");
            }
            task.remove("Reason");
        }
    }

    boolean escape(ServerLevel level, HandEntity hand) {
        if (!active()) return false;
        long now = level.getGameTime();
        if (now < escapeUntil) return true;
        if (!hand.isOnFire() && hand.tickCount % 4 != 0) return false;
        BlockPos fire = hand.isOnFire() ? hand.blockPosition() : null;
        if (fire == null) {
            for (var p : BlockPos.betweenClosed(hand.blockPosition().offset(-2,-1,-2), hand.blockPosition().offset(2,1,2))) {
                if (level.getBlockState(p).is(BlockTags.FIRE)) { fire = p.immutable(); break; }
            }
        }
        if (fire == null) return false;
        current = choose(hand.hunger(), true, hand.loyalty(), true, hand.jobs.isCarrying(), 0, current);
        hand.jobs.interrupt(hand);
        hand.getNavigation().stop();
        if (hand.jobs.isCarrying()) hand.jobs.dropCargo(hand);
        record(Result.fail(Action.ESCAPE, Reason.FIRE), now);
        var exit = LandRandomPos.getPosAway(hand, 10, 4, Vec3.atCenterOf(fire));
        if (exit != null) hand.getNavigation().moveTo(exit.x, exit.y, exit.z, 1.4);
        escapeUntil = now + (exit == null ? 5 : 24);
        return true;
    }

    boolean check(ServerLevel level, HandEntity hand, Band band) {
        if (!active()) return false;
        if (band == null || !belongsTo(band) || !band.canManage(task.getUUID("Issuer"))
                || !task.getString("World").equals(level.dimension().location().toString())
                || !band.hands.containsKey(hand.getUUID()) || band.effectiveOrder(hand.getUUID()) != Order.WORK)
            finish(level, hand, Reason.WRONG_ORDER);
        else if (level.getGameTime() >= task.getLong("Deadline") || level.getDayTime() >= task.getLong("Night"))
            finish(level, hand, Reason.TIMEOUT);
        else if (level.getGameTime() - task.getLong("Progress") > 600)
            finish(level, hand, BandData.value(Reason.class, task.getString("Reason"), Reason.NO_ROUTE));
        return active();
    }

    void tick(ServerLevel level, HandEntity hand, Band band) {
        long now = level.getGameTime();
        if (!check(level, hand, band) || now < nextDecision || now < escapeUntil) return;
        nextDecision = now + 5;
        long started = System.nanoTime();
        try {
            var role = band.hands.get(hand.getUUID());
            boolean prefers = role.theme == (goods == Goods.OAK_LOG ? TradeTheme.ORE : TradeTheme.FOOD);
            current = choose(hand.hunger(), false, hand.loyalty(), prefers,
                    hand.jobs.isCarrying(), task.getLong("Deadline") - now, current);
            if (current == Goal.ROUTINE) {
                finish(level, hand, Reason.WRONG_ORDER);
                return;
            }
            if (current == Goal.EAT) {
                hand.jobs.interrupt(hand);
                record(Result.fail(Action.WAIT, Reason.HUNGRY), now);
                return;
            }
            var plan = plan(level, hand, band, true);
            var pos = BlockPos.of(hand.jobs.isCarrying() ? plan.destination() : plan.source());
            if (walking != null && !walking.equals(pos)) {
                hand.getNavigation().stop();
                HandJobs.release(level, hand);
                walking = null;
            }
            int elapsed=WorkLessons.pulse(task,now);
            if (plan.first()!=Action.WAIT) WorkLessons.advance(task,elapsed);
            var result = execute(level, hand, band, plan, pos);
            if (!active()) return;
            if (result.action() == Action.WAIT) {
                task.putString("Action", "WAIT");
                nextDecision = now + 20;
                return;
            }
            if (result.action() == Action.ASK && !result.changed()) return;
            if (result.action() == Action.DELEGATE && !result.changed()) return;
            record(result, now);
            if (remaining() == 0) { finish(level, hand, Reason.NONE); return; }
            if (result.reason() == Reason.NONE) return;
            HandJobs.release(level, hand);
            hand.getNavigation().stop();
            walking = verified = null;
            if (result.reason() == Reason.MISMATCH || result.reason() == Reason.DENIED) {
                finish(level, hand, result.reason());
                return;
            }
            int streak = memory.failed(pos, goods.name(), result.reason(), now);
            if (streak > 1) task.putInt("Repeats", task.getInt("Repeats") + 1);
            if (result.reason() == Reason.LOCKED && !hand.jobs.isCarrying()) delegate(level, hand, band, pos);
            else if (result.reason() == Reason.BLOCKED || result.reason() == Reason.DOOR) task.putBoolean("NeedHelp", true);
        } finally {
            task.putInt("Decisions", task.getInt("Decisions") + 1);
            task.putLong("DecisionNs", task.getLong("DecisionNs") + System.nanoTime() - started);
        }
    }
}
