package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeGuard;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeLaw;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeMerchant;
import cn.minerealms.ImmersiveAstra.storage.NpcFarm;
import cn.minerealms.ImmersiveAstra.storage.NpcFood;
import cn.minerealms.ImmersiveAstra.storage.NpcKitchen;
import cn.minerealms.ImmersiveAstra.storage.NpcLifeMap;
import cn.minerealms.ImmersiveAstra.storage.ResidentPose;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Face-to-face answers drawn only from what this resident has recorded. Talking never changes work orders. */
final class ResidentTalk {
    private static final int DIRECT_TTL = 6000;
    private static final int RUMOR_TTL = 1200;
    private static final int RECENT = 2400;
    private static final int COIN_LIMIT = 64;

    private ResidentTalk() {}

    static void saw(ResidentSocial mind, LivingEntity victim, LivingEntity attacker) {
        var actor = mind.self();
        boolean personal = actor == victim;
        var book = mind.book();
        long now = actor.level().getGameTime();
        var old = book.getCompound("SawAssault");
        if (fresh(actor, old, now, 80) && (old.getBoolean("Personal") && !personal
                || attacker.getUUID().equals(old.getUUID("Aggressor"))
                && victim.getUUID().equals(old.getUUID("Victim")))) return;
        var event = new CompoundTag();
        event.putUUID("Victim", victim.getUUID());
        event.putUUID("Aggressor", attacker.getUUID());
        event.putString("Injured", name(victim, "一位同伴"));
        event.putString("Actor", name(attacker, "有人"));
        event.putBoolean("Personal", personal);
        event.putLong("At", now);
        event.putString("World", actor.level().dimension().location().toString());
        book.put("SawAssault", event);
        book.remove("HeardAssault");
    }

    /** Hearsay keeps its source and is never passed on as something the listener saw. */
    static void tell(ResidentSocial from, ResidentSocial to) {
        var self = from.self();
        var other = to.self();
        if (self == other || self.level() != other.level() || !self.isAlive() || !other.isAlive()
                || self.isSleeping() || other.isSleeping() || self.distanceToSqr(other) > 16
                || !self.hasLineOfSight(other) || !other.hasLineOfSight(self)
                || to.bond(self.getUUID()) < 0) return;
        var source = from.book().getCompound("SawAssault");
        long now = self.level().getGameTime();
        if (!fresh(self, source, now, RUMOR_TTL) || source.getUUID("Aggressor").equals(other.getUUID())
                || source.getUUID("Victim").equals(other.getUUID())) return;
        var book = to.book();
        if (fresh(other, book.getCompound("SawAssault"), now, DIRECT_TTL)) return;
        var previous = book.getCompound("HeardAssault");
        if (fresh(other, previous, now, RUMOR_TTL) && previous.getLong("At") >= source.getLong("At")) return;
        var report = source.copy();
        report.putUUID("Source", self.getUUID());
        report.putString("From", name(self, "一位同伴"));
        report.putLong("Heard", now);
        report.remove("Personal");
        book.put("HeardAssault", report);
    }

    static String answer(ResidentSocial mind, ServerPlayer player, String topic) {
        var self = mind.self();
        if (!self.isAlive() || self.isSleeping() || self.isBaby() || self.isNoAi() || self.getTarget() != null
                || !player.isAlive() || player.level() != self.level() || player.isSpectator()
                || self.distanceToSqr(player) > 9 || self.isInvisibleTo(player)
                || !player.hasLineOfSight(self) || !self.hasLineOfSight(player)) return "";
        boolean wary = mind.bond(player.getUUID()) < 0;
        String line = switch (topic) {
            case "心情" -> wary ? "我还没忘记上回的事。" : mood(mind);
            case "安慰" -> wary ? "我还记得你做过什么。让我静静。" : comfort(mind);
            case "思考" -> wary ? "我现在不想谈这些。" : thinking(mind);
            case "人生" -> wary ? "我现在不想谈这些。" : biography(mind);
            case "刚才发生了什么" -> evidence(mind, player);
            case "需要什么" -> wary ? "请先离我远一点。" : needs(mind, false);
            case "我能帮忙吗" -> wary ? "请先离我远一点。" : needs(mind, true);
            case "打算做什么" -> wary ? "我想和你保持距离。" : intent(mind);
            default -> "";
        };
        if (line.isEmpty()) return "";
        long now = self.level().getGameTime();
        var book = mind.book();
        if (!book.contains("ReplyAt") || now < book.getLong("ReplyAt") || now - book.getLong("ReplyAt") >= 12) {
            book.putLong("ReplyAt", now);
            // Answering must not turn a resident away from the block or meal in hand.
            if (self.getNavigation().isDone() && !self.isUsingItem()) {
                self.getLookControl().setLookAt(player, 30, 30);
                if (!wary && topic.equals("我能帮忙吗")) ResidentPose.greet(self);
            }
        }
        return line;
    }

    private static String evidence(ResidentSocial mind, ServerPlayer player) {
        var self = mind.self();
        var book = mind.book();
        long now = self.level().getGameTime();
        // Alien settlements keep no warrants on this loader; the exchange does.
        String notice = (self instanceof ExchangeGuard || self instanceof ExchangeMerchant)
                && ExchangeLaw.hostile(player) ? "这里正在通缉你。" : "";
        var direct = book.getCompound("SawAssault");
        if (fresh(self, direct, now, DIRECT_TTL)) {
            String actor = player.getUUID().equals(direct.getUUID("Aggressor")) ? "你" : direct.getString("Actor");
            return notice + (direct.getBoolean("Personal") ? actor + "打伤了我。我只知道是谁动的手。"
                    : "我亲眼看见" + actor + "打伤了" + direct.getString("Injured") + "。我不知道是谁下的令。");
        }
        var report = book.getCompound("HeardAssault");
        if (fresh(self, report, now, RUMOR_TTL)) return notice + report.getString("From") + "说，"
                + report.getString("Injured") + "受伤了。我没亲眼看见，得先核实。";
        return notice + "最近我没看到有人动手。";
    }

    private static String needs(ResidentSocial mind, boolean offer) {
        var self = mind.self();
        if (self.isOnFire()) return "先帮我灭火！";
        if (self.getAirSupply() <= 0) return "我喘不过气，先带我去安全处！";
        if (self.getHealth() < self.getMaxHealth() * .55f) return "伤还没好，能帮我找些食物或治疗药水吗？";
        if (grieving(mind) || shaken(mind)) return "我想找个人说说话。";
        String need = need(self);
        if (need.contains("缺") || need.startsWith("想"))
            return "我这里" + need + "。" + (offer ? "你愿意帮我留意一下吗？" : "");
        return offer ? "眼下不缺东西，谢谢你。" : "现在" + need + "，我能照顾好自己。";
    }

    private static String need(PathfinderMob self) {
        var mind = ResidentBehavior.of(self);
        if (mind == null) return "值守";
        var bag = mind.inventory();
        if (mind.role() == ResidentBehavior.Role.MACHINE) {
            int spare = 0;
            for (int i = 0; i < bag.getContainerSize(); i++)
                if (bag.getItem(i).is(Items.COPPER_INGOT) && plain(bag.getItem(i))) spare += bag.getItem(i).getCount();
            return spare < 2 ? "缺备用铜锭" : "备件充足";
        }
        if (!mind.biological()) return "值守";
        return switch (NpcFood.count(bag, self)) {
            case 0 -> "缺口粮";
            case 1 -> "想补口粮";
            default -> "口粮充足";
        };
    }

    private static String intent(ResidentSocial mind) {
        var self = mind.self();
        if (!self.getNavigation().isDone()) return "我正在赶路，先把手头的事办完。";
        var work = ResidentBehavior.of(self);
        if (work == null) return "我会守着自己的岗位。";
        if (!work.free()) return "手头还有活，做完再说。";
        if (work.biological() && ResidentRest.night(self.level())) return "我准备歇一会儿。";
        if (grieving(mind)) return "想找熟悉的人陪我一会儿。";
        if (need(self).contains("缺")) return work.biological() ? "我想先找些口粮。" : "我想先找些备件。";
        return "眼下没急事，我会留在附近照看家里。";
    }

    private static String mood(ResidentSocial mind) {
        var self = mind.self();
        if (grieving(mind)) return "我还在想念离开的同伴。让我慢慢缓一缓。";
        if (shaken(mind)) return "刚才动了手，我心里还有点乱。";
        if (self.getHealth() < self.getMaxHealth() * .5f) return "伤口还疼，得先顾着自己。";
        return bright(mind) ? "今天挺顺心，干活也有劲。" : "还算平静，照常过日子。";
    }

    private static String comfort(ResidentSocial mind) {
        var self = mind.self();
        if (!grieving(mind) && !shaken(mind)) return "我没事，谢谢你惦记。";
        if (self.hurtTime > 0 || self.isOnFire() || self.getAirSupply() <= 0) return "先等一下，我现在顾不上说话。";
        long now = self.level().getGameTime();
        var book = mind.book();
        if (book.contains("TalkSupport") && now >= book.getLong("TalkSupport")
                && now - book.getLong("TalkSupport") < 1200) return "我听到了。让我自己缓一会儿。";
        book.putLong("TalkSupport", now);
        // Listening eases grief a little. It grants no trust and cancels no grudge.
        if (grieving(mind)) book.putLong("GriefUntil", Math.max(now, book.getLong("GriefUntil") - 400));
        ResidentPose.comforted(self);
        return "谢谢你肯听我说，我好受些了。";
    }

    private static String thinking(ResidentSocial mind) {
        var plan = cn.minerealms.ImmersiveAstra.storage.NpcAidMemory.thought(mind.self());
        if (!plan.isEmpty()) return plan;
        String known = NpcLifeMap.describe(mind.self()).strip();
        return known.isEmpty() ? intent(mind) : known;
    }

    private static String biography(ResidentSocial mind) {
        var life = ResidentBehavior.of(mind.self());
        String origin = life == null ? "我在交易所做事。" : "我来自" + switch (life.community()) {
            case LUNAR -> "月球";
            case MARTIAN -> "火星";
            case MERCURY -> "水星";
            case PROXIMA, PROXIMA_FUNGI -> "比邻星";
            case VENUS, VENUS_CHOIR -> "金星";
            case EUROPA -> "木卫二";
        } + "的聚落，" + switch (life.role()) {
            case CIVILIAN -> "平日料理家里的事。";
            case CLERK -> "负责登记和接待。";
            case GUARD -> "负责守卫。";
            case MACHINE -> "负责照看机器。";
            case CASTER -> "研习这里的术法。";
            case TERRITORY_ONLY -> "一直守着这片地方。";
        };
        int friends = count(mind, true);
        int grudges = count(mind, false);
        return origin + (friends == 0 ? "还没结交到信得过的人。" : "信得过的人有 " + friends + " 位。")
                + (grudges == 0 ? "" : "有 " + grudges + " 件事我还没放下。");
    }

    static String report(ResidentSocial mind) {
        var self = mind.self();
        String feeling = grieving(mind) ? "悲伤" : shaken(mind) ? "戒备" : bright(mind) ? "愉快" : "平静";
        var text = new StringBuilder("心情 ").append(feeling)
                .append("　朋友 ").append(count(mind, true)).append("　心结 ").append(count(mind, false))
                .append("　").append(need(self)).append(NpcLifeMap.describe(self))
                .append("\n打算　").append(intent(mind));
        var last = latest(mind);
        if (last != null) text.append("\n记得　").append(event(last.getString("Event"))).append("　")
                .append(last.getString("Name").isEmpty() ? "一位熟人" : last.getString("Name")).append("　")
                .append(Math.max(0, self.level().getGameTime() - last.getLong("Time")) / 20).append(" 秒前");
        return text.toString();
    }

    /** Takes one useful item into the resident's own bag, or leaves the sample untouched. */
    static boolean sponsor(PathfinderMob self, ItemStack stack) {
        var mind = ResidentBehavior.of(self);
        if (mind == null || stack.isEmpty() || self.isBaby()) return false;
        boolean machine = mind.role() == ResidentBehavior.Role.MACHINE;
        boolean coin = stack.is(Items.EMERALD) && plain(stack);
        if (!coin && !(machine ? plain(stack) && (stack.is(Items.COPPER_BLOCK) || nugget(stack))
                : NpcFood.eligible(stack, self) || NpcKitchen.supply(self, stack) || NpcFarm.supply(stack))) return false;
        var bag = mind.inventory();
        var book = new ResidentSocial(self).book();
        if (!bag.canAddItem(stack.copyWithCount(1)) || coin && book.getInt("Purse") >= COIN_LIMIT) return false;
        if (!bag.addItem(stack.split(1)).isEmpty()) {
            stack.grow(1);
            return false;
        }
        if (coin) book.putInt("Purse", book.getInt("Purse") + 1);
        return true;
    }

    private static boolean plain(ItemStack stack) { return stack.getComponentsPatch().isEmpty(); }

    private static boolean nugget(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().equals("copper_nugget")
                || stack.getTags().anyMatch(tag -> tag.location().getPath().equals("nuggets/copper"));
    }

    private static boolean grieving(ResidentSocial mind) {
        return mind.book().getLong("GriefUntil") > mind.self().level().getGameTime();
    }

    private static boolean shaken(ResidentSocial mind) {
        var self = mind.self();
        return fresh(self, mind.book().getCompound("SawAssault"), self.level().getGameTime(), RECENT);
    }

    private static boolean bright(ResidentSocial mind) {
        var last = latest(mind);
        long age = last == null ? -1 : mind.self().level().getGameTime() - last.getLong("Time");
        return age >= 0 && age < DIRECT_TTL && switch (last.getString("Event")) {
            case "Aid", "Treated", "Meal", "Chat", "Trade" -> true;
            default -> false;
        };
    }

    private static int count(ResidentSocial mind, boolean friends) {
        var bonds = mind.book().getCompound("Bonds");
        return (int) bonds.getAllKeys().stream().mapToInt(id -> bonds.getCompound(id).getInt("Trust"))
                .filter(trust -> friends ? trust >= 3 : trust < 0).count();
    }

    private static CompoundTag latest(ResidentSocial mind) {
        var bonds = mind.book().getCompound("Bonds");
        CompoundTag found = null;
        for (String id : bonds.getAllKeys()) {
            if (!bonds.contains(id, Tag.TAG_COMPOUND)) continue;
            var entry = bonds.getCompound(id);
            if (found == null || entry.getLong("Time") > found.getLong("Time")) found = entry;
        }
        return found;
    }

    private static String event(String key) {
        return switch (key) {
            case "Hit" -> "挨过打";
            case "Witness" -> "目睹伤人";
            case "Loss" -> "失去同伴";
            case "Trade" -> "做过买卖";
            case "Aid" -> "得到救治";
            case "Treated" -> "救治过";
            case "Supply" -> "接过救治补给";
            case "Provided" -> "递过救治补给";
            case "Comfort" -> "得到安慰";
            case "Chat" -> "聊过天";
            case "Meal" -> "分过食物";
            default -> "见过面";
        };
    }

    static String name(LivingEntity actor, String fallback) {
        if (!actor.hasCustomName() && !(actor instanceof ServerPlayer)) return fallback;
        String text = actor.getName().getString().replaceAll("[\\p{Cntrl}§]", "").strip();
        return text.isBlank() ? fallback
                : text.substring(0, text.offsetByCodePoints(0, Math.min(16, text.codePointCount(0, text.length()))));
    }

    private static boolean fresh(PathfinderMob self, CompoundTag fact, long now, int ttl) {
        if (!fact.hasUUID("Victim") || !fact.hasUUID("Aggressor")) return false;
        long age = now - fact.getLong("At");
        return age >= 0 && age < ttl && self.level().dimension().location().toString().equals(fact.getString("World"));
    }
}
