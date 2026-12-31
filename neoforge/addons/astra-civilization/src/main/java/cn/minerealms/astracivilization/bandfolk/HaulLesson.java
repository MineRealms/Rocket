package cn.minerealms.astracivilization.bandfolk;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** An opt-in, two-action demonstration. Only the confirmed skill is durable.
 * Observations never grant access to a location or mutate any inventory. */
final class HaulLesson {
    private static final String SKILL="BandfolkHaulLesson";
    private static final Map<ServerPlayer,HaulLesson> watching=new WeakHashMap<>();
    private final UUID team,worker;
    private final long expires;
    private final ItemStack sample;
    private final CompoundTag source,sink;
    private int menu=-1,priorStock,priorBag,amount;
    private boolean delivered;

    private HaulLesson(ServerPlayer player,Band band,HandEntity hand) {
        team=band.commander;
        worker=hand.getUUID();
        sample=player.getMainHandItem().copyWithCount(1);
        source=band.workOrder.getCompound("仓库").copy();
        sink=band.workOrder.getCompound("交付箱").copy();
        expires=player.level().getGameTime()+6000;
    }

    private boolean current(ServerPlayer player,Band band,HandEntity hand) {
        return team.equals(band.commander) && worker.equals(hand.getUUID()) && expires>player.level().getGameTime()
                && source.equals(band.workOrder.getCompound("仓库")) && sink.equals(band.workOrder.getCompound("交付箱"));
    }

    // Keep distinct examples per teacher. Their marks describe the lesson, never grant permissions.
    private static UUID choose(HandEntity hand,Band band,CompoundTag record,ItemStack item) {
        if (!record.hasUUID("Team") || !record.getUUID("Team").equals(band.commander)) return null;
        var witnesses=record.getCompound("Teachers");
        if (witnesses.isEmpty()) return record.hasUUID("Teacher") && band.canManage(record.getUUID("Teacher"))
                ?record.getUUID("Teacher"):null;
        UUID best=null;
        double score=Double.POSITIVE_INFINITY;
        for (var key:witnesses.getAllKeys()) {
            var row=witnesses.getCompound(key);
            if (!row.hasUUID("Teacher") || !band.canManage(row.getUUID("Teacher"))) continue;
            var who=row.getUUID("Teacher");
            double rank=TeachingEvidence.cost(hand,band,who,TeachingEvidence.ROUTE);
            if (row.getCompound("From").equals(band.workOrder.getCompound("仓库"))
                    && row.getCompound("To").equals(band.workOrder.getCompound("交付箱"))) rank-=1;
            if (CrewOrder.same(item,NeoCivilCompat.item(row.getCompound("Example")))) rank-=.5;
            if (best==null || rank<score || rank==score && who.compareTo(best)<0) { best=who;score=rank; }
        }
        return best;
    }

    private String preview() {
        return "已观察 "+sample.getHoverName().getString()+" ×"+amount+
                "。查交付箱 → 从登记仓库取缺额并保留底数 → 复点入箱。缺货就等，不生产。/ia crew 教学 确认 或 教学 取消";
    }

    static String command(ServerPlayer player,Band band,String[] args) {
        var book=band.workOrder;
        String mode=args.length>1?args[1]:"";
        if (mode.equals("取消")) {
            watching.remove(player);
            return "已结束本次演示，未下单";
        }
        if (book.getCompound("Job").getBoolean("Active")) return "请先完成当前订单";
        var level=player.serverLevel();
        if (!book.hasUUID("First") || !(level.getEntity(book.getUUID("First")) instanceof HandEntity hand)
                || !CrewOrders.eligible(hand,band) || hand.distanceToSqr(player)>32*32
                || hand.isSleeping() || hand.getTarget()!=null || hand.jobs.gatherId!=null || HandTerrain.committed(band,hand))
            return "用 /ia crew 主办 选择附近一位空闲、处于干活状态的受雇伙计";
        var data=hand.getPersistentData();
        var record=data.getCompound(SKILL);
        var lesson=watching.get(player);
        if (mode.equals("忘记")) {
            watching.remove(player);
            data.remove(SKILL);
            TeachingEvidence.forget(hand,band,TeachingEvidence.ROUTE);
            return "已忘记示范搬运";
        }
        if (mode.equals("确认") || mode.equals("预览")) {
            if (lesson==null || !lesson.current(player,band,hand) || !lesson.delivered)
                return "没有完成的有效示范，请检查人员、箱子和演示期限";
            if (mode.equals("预览")) return lesson.preview();
            var skill=new CompoundTag();
            skill.putUUID("Team",band.commander);
            skill.putUUID("Teacher",player.getUUID());
            skill.put("Example",lesson.sample.save(NeoCivilCompat.REGISTRIES));
            skill.putInt("Amount",lesson.amount);
            var teachers=record.hasUUID("Team") && band.commander.equals(record.getUUID("Team"))
                    ? record.getCompound("Teachers"):new CompoundTag();
            String id=player.getUUID().toString();
            if (!teachers.contains(id) && teachers.size()>=8) teachers.getAllKeys().stream()
                    .min(java.util.Comparator.comparingLong(k->teachers.getCompound(k).getLong("Time"))).ifPresent(teachers::remove);
            var row=skill.copy();
            row.putLong("Time",level.getGameTime());
            row.put("From",lesson.source);
            row.put("To",lesson.sink);
            teachers.put(id,row);
            skill.put("Teachers",teachers);
            data.put(SKILL,skill);
            watching.remove(player);
            return "已学会按缺额搬运，手持新样品 /ia crew 教学 执行 数量";
        }
        var item=player.getMainHandItem();
        if (!WorkshopRecipes.plain(item)) return "请主手拿普通可堆叠的样品";
        var a=book.getCompound("仓库");
        var b=book.getCompound("交付箱");
        if (!CrewOrders.samePlace(a,level,BlockPos.of(a.getLong("At")))
                || !CrewOrders.samePlace(b,level,BlockPos.of(b.getLong("At"))) || a.getLong("At")==b.getLong("At"))
            return "请在当前维度分别登记仓库和交付箱";
        if (mode.equals("开始")) {
            watching.put(player,new HaulLesson(player,band,hand));
            return "五分钟内让主办在附近看到你从仓库取样品、关箱，再将等量物品存入交付箱并关箱";
        }
        if (mode.equals("执行") && args.length==3 && args[2].matches("[1-9][0-9]?")) {
            var teacher=choose(hand,band,record,item);
            if (teacher==null) return "此人尚未学习或示范者已撤权";
            int n=Integer.parseInt(args[2]);
            if (n>item.getMaxStackSize()) return "每单最多一组";
            watching.remove(player);
            CrewOrders.start(band,player.getUUID(),hand,null,item,n);
            book.getCompound("Job").putBoolean("HaulOnly",true);
            book.getCompound("Job").putUUID("HaulTeacher",teacher);
            book.getCompound("Job").putLong("LessonStart",level.getGameTime());
            BandData.get(level).setDirty();
            return "仅用仓库现货，补到 "+n+"。"+CrewOrders.summary(book);
        }
        return "教学 开始、预览、确认、取消、执行 数量、忘记";
    }

    static void observe(ServerPlayer player,ChestMenu menu,boolean open) {
        var lesson=watching.get(player);
        if (lesson==null || lesson.delivered) return;
        var level=player.serverLevel();
        var band=BandData.get(level).managed(player.getUUID(),lesson.team);
        if (band==null || player.isSpectator() || !player.isAlive() || band.workOrder.getCompound("Job").getBoolean("Active")
                || !(level.getEntity(lesson.worker) instanceof HandEntity hand)
                || !lesson.current(player,band,hand) || !CrewOrders.eligible(hand,band)) {
            watching.remove(player);
            return;
        }
        int prior=lesson.menu;
        lesson.menu=-1;
        if (!open && prior!=menu.containerId) return;
        var mark=lesson.amount==0?lesson.source:lesson.sink;
        var pos=BlockPos.of(mark.getLong("At"));
        var box=menu.getContainer();
        if (!CrewOrders.samePlace(mark,level,pos) || !level.hasChunkAt(pos) || hand.isSleeping()
                || !pos.closerToCenterThan(hand.position(),6) || !pos.closerToCenterThan(player.position(),6)
                || !hand.hasLineOfSight(player) || !box.stillValid(player)
                || !(level.getBlockEntity(pos) instanceof net.minecraft.world.Container half)
                || !(half==box || box instanceof CompoundContainer pair && pair.contains(half))
                || !level.mayInteract(player,pos) || !CrewSpace.mayUse(level,pos,band.commander)
                || HandStorage.forOrder(level,band,pos)==null || HandStorage.locked(level,pos)
                || HandStorage.streetBin(level,pos)) return;
        int stock=CrewOrder.count(box,lesson.sample);
        int held=CrewOrder.count(player.getInventory(),lesson.sample);
        if (open) {
            lesson.priorStock=stock;
            lesson.priorBag=held;
            lesson.menu=menu.containerId;
            return;
        }
        int delta=lesson.priorStock-stock;
        if (delta==0 || held-lesson.priorBag!=delta) return;
        if (lesson.amount==0 && delta>0 && delta<=lesson.sample.getMaxStackSize()
                && stock>=CrewOrder.reserve(band.workOrder,"仓库",lesson.sample)) {
            lesson.amount=delta;
            player.sendSystemMessage(Component.literal("看见取料 "+delta+"，请存入交付箱"));
        } else if (lesson.amount>0 && delta==-lesson.amount) {
            lesson.delivered=true;
            player.sendSystemMessage(Component.literal(lesson.preview()));
        }
    }
}
