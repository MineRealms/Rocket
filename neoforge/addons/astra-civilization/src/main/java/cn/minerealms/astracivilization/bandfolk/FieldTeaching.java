package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcRehearsal;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** Interactive GT instruction, always witnessed and confirmed on the server. */
public final class FieldTeaching {
    private static final Map<ServerPlayer,FieldTeaching> watching=new WeakHashMap<>();
    static final String SKILLS="BandfolkCourses";
    private final UUID team,worker;
    private final String dimension;
    private final long until;
    private ProductionLesson flow;
    private ObservedLine observed;

    private FieldTeaching(ServerPlayer p,Band b,HandEntity h) {
        team=b.commander;
        worker=h.getUUID();
        dimension=p.level().dimension().location().toString();
        until=p.level().getGameTime()+18000;
    }

    static HandEntity witness(ServerPlayer p,ObservedLine current) {
        var lesson=watching.get(p);
        return lesson!=null && lesson.observed==current?lesson.witness(p):null;
    }

    private HandEntity witness(ServerPlayer p) {
        var l=p.serverLevel();
        var b=BandData.get(l).managed(p.getUUID(),team);
        if (b==null || p.isSpectator() || !p.isAlive() || until<l.getGameTime()
                || !dimension.equals(l.dimension().location().toString())
                || b.workOrder.getCompound("Job").getBoolean("Active")
                || b.workOrder.getCompound("Inspection").getBoolean("Active")
                || !b.workOrder.hasUUID("First") || !worker.equals(b.workOrder.getUUID("First"))
                || !b.hands.containsKey(worker) || b.effectiveOrder(worker)!=BandData.Order.WORK
                || !(l.getEntity(worker) instanceof HandEntity h) || !team.equals(h.commander())
                || !h.isAlive() || h.isPassenger() || h.isSleeping() || h.getTarget()!=null || h.isTrading()
                || h.jobs.isCarrying() || h.getPersistentData().contains(CrewOrders.BAG)
                || h.distanceToSqr(p)>100 || !h.hasLineOfSight(p)) return null;
        return h;
    }

    static HandEntity attendee(ServerPlayer p,ProductionLesson current) {
        var lesson=watching.get(p);
        return lesson!=null && lesson.flow==current ? lesson.witness(p) : null;
    }

    static boolean recording(ServerPlayer p,ProductionLesson current) {
        var lesson=watching.get(p);
        return lesson!=null && lesson.flow==current;
    }

    static void logout(ServerPlayer p) { watching.remove(p); }

    // Losing the witness between two menus invalidates the whole demonstration.
    static void tick(ServerPlayer p) {
        var lesson=watching.get(p);
        if (lesson!=null && lesson.witness(p)==null) watching.remove(p);
    }

    static void menu(ServerPlayer p,AbstractContainerMenu menu,boolean open) {
        var lesson=watching.get(p);
        if (lesson==null) return;
        var b=BandData.get(p.serverLevel()).managed(p.getUUID(),lesson.team);
        if (b==null || p.level().getGameTime()>lesson.until) { watching.remove(p); return; }
        if (lesson.observed!=null) lesson.observed.menu(p,menu,open,b,lesson.witness(p));
        else lesson.flow.menu(p,menu,open,b,lesson.witness(p));
    }

    static void cycle(Object source,boolean done) {
        if (watching.isEmpty()) return;
        ObservedLine.cycle(source,done);
        if (source instanceof com.gregtechceu.gtceu.api.machine.trait.RecipeLogic logic) ProductionLesson.cycle(logic,done);
    }

    private String preview() { return observed!=null?observed.preview():flow.preview(); }

    private static final String HELP="手持成品样品，教学 流程 [机器]，教学 连续 机器 机器2，或 教学 推断 机器2 机器。多原料、分支加工请用 教学 观察，允许分次取料、同箱退旧取新、误放中间件后 30 秒内分次取回原数和空看登记机箱，同机可连做，等出料后取净再换机，中断可在原机续看，可先交一批再加工余料，回原箱补齐，最多64批。确认后手持目标用 教学 推演 [数量]，按库存和登记设备比较整条路线。有旧货请单独取净关窗，首次加工前可在界面调好电路。可复用模具从仓库取出，连做后把模具和确定性副产物退回，需人工操作。本地移址或跨世界可重新登记同编号工位，由原示范者手持成品用 教学 迁移，原工厂须仍加载且获授权，换机须满足原配方、电压、相对接口和电路。单料连续工序换材质或线规时，手持新成品用 教学 迁移 原成品ID，例如 教学 迁移 gtceu:copper_single_wire。按新配方设置电路。关机台界面、取净成品后可用 教学 暂存，两天内手持原样品用 教学 续学。仓库取料、机器加工取件、交付箱放货，再 教学 预览 和 教学 确认。主办在六格内见证，十五分钟内完成。工厂订单实际入库后用 教学 签收";

    public static String command(ServerPlayer p,Band b,String[] words) {
        String mode=words.length>1?words[1]:"";
        if (!b.canManage(p.getUUID())) {
            watching.remove(p);
            return "需要指挥权";
        }
        tick(p);
        if (mode.equals("取消")) {watching.remove(p);return "已取消示范";}
        if (mode.equals("流程说明") || mode.isBlank()) return HELP;
        if (!CrewOrders.gt()) return "需要 GTCEu";
        var book=b.workOrder;
        if (!book.hasUUID("First") || !(p.serverLevel().getEntity(book.getUUID("First")) instanceof HandEntity h)
                || !b.commander.equals(h.commander()) || !b.hands.containsKey(h.getUUID())) return "先指定在场的已雇佣主办";
        if (mode.equals("推演")) return LessonPlan.preview(p,b,h,words);
        if (mode.equals("迁移")) {
            if (watching.containsKey(p) || new FieldTeaching(p,b,h).witness(p)!=h) return "请结束当前示范并让空闲主办在场";
            return ObservedLine.migrate(p,b,h,words);
        }
        if (mode.equals("签收")) return SignedProcess.confirm(p,b,h);
        if (mode.equals("技能") || mode.equals("复盘")) {
            var result=new StringBuilder("已核实的工序");
            for (var raw:h.getPersistentData().getList(SKILLS,10)) {
                var lesson=(CompoundTag)raw;
                if (ProductionLesson.intact(p.serverLevel(),h,b,lesson)) result.append("\n").append(lesson.getString("Path"));
            }
            return result+ObservedLine.summary(h,b)+SignedProcess.summary(h,b);
        }
        if (mode.equals("暂存") || mode.equals("续学")) {
            var current=watching.get(p);
            if (mode.equals("暂存")) {
                if (current==null || current.observed==null || current.witness(p)!=h || !current.observed.pause(p,b,h))
                    return "须在观察中完成至少一道加工，取净关机台界面，交货前暂存。核对授权与其他示范者的草稿";
                watching.remove(p);
                return "已暂存，保留物品，两游戏日内手持样品用 教学 续学";
            }
            if (current!=null) return "请先结束当前示范";
            var back=new FieldTeaching(p,b,h);
            if (back.witness(p)!=h || (back.observed=ObservedLine.resume(p,b,h))==null)
                return "未能续学。请核对原主办、样品、背包、工位、电路、时限和授权";
            watching.put(p,back);
            return "已续学。"+back.observed.preview();
        }
        if (mode.equals("清除工艺")) {
            watching.remove(p);
            h.getPersistentData().remove(SKILLS);
            h.getPersistentData().remove(SignedProcess.SKILL);
            h.getPersistentData().remove(ObservedLine.KEY);
            h.getPersistentData().remove(ObservedLine.DRAFT);
            return "已清除个人工艺示范";
        }
        if (mode.equals("预览") || mode.equals("确认")) {
            var lesson=watching.get(p);
            if (lesson==null || !lesson.team.equals(b.commander) || lesson.witness(p)!=h) return "示范已过期或主办无法看见你";
            if (mode.equals("预览")) return lesson.preview();
            String outcome=lesson.observed!=null?lesson.observed.confirm(p,b,h):lesson.flow.confirm(p,b,h);
            if (outcome.startsWith("已学会")) watching.remove(p);
            return outcome;
        }
        watching.remove(p);
        var lesson=new FieldTeaching(p,b,h);
        if (lesson.witness(p)==null) return "让空闲、处于干活状态的主办在十格内看见你";
        if (mode.equals("观察")) lesson.observed=ObservedLine.begin(p,b,h);
        else if (mode.equals("流程") && words.length<=3)
            lesson.flow=ProductionLesson.begin(p,b,words.length>2?words[2]:"机器");
        else if (mode.equals("连续") || mode.equals("推断"))
            lesson.flow=ProductionLesson.chain(p,b,Arrays.copyOfRange(words,2,words.length),mode.equals("推断"));
        else return HELP;
        if (lesson.flow==null && lesson.observed==null) return "没有唯一可验证工序，请核对样品、授权、仓库、交付箱、输入面、电路和电源，关闭自动输出";
        watching.put(p,lesson);
        return lesson.preview();
    }

    static double score(HandEntity h,Band b,String key,FactoryGT.Batch batch) {
        double weight=NpcRehearsal.confidence(h.getPersistentData(),key+"/"+batch.id(),h.level().getGameTime());
        return Math.min(ObservedLine.preference(h,b,key,batch.id()),ProductionLesson.cost(h,b,key,batch)*weight);
    }

    static double score(HandEntity h,Band b,String key,FactoryGT.Formula recipe) {
        var single=recipe.single();
        return single==null?ObservedLine.preference(h,b,key,recipe.id()):score(h,b,key,single);
    }

    static void result(HandEntity h,Band b,String key,String recipe,ItemStack delivered,boolean success) {
        if (!b.commander.equals(h.commander()) || !b.hands.containsKey(h.getUUID())) return;
        boolean ok=success && !delivered.isEmpty();
        NpcRehearsal.trial(h.getPersistentData(),key+"/"+recipe,h.level().getGameTime(),ok);
        ObservedLine.result(h,b,key,recipe,ok);
    }
}
