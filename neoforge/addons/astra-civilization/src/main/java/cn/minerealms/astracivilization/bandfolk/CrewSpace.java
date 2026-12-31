package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import static cn.minerealms.astracivilization.bandfolk.BandData.*;

/** The optional host implements this small NBT protocol. Never links host classes on a Bandfolk-only server. */
final class CrewSpace {
    private static Method endpoint;
    private static boolean missing;

    static CompoundTag call(String op,ServerLevel level,BlockPos pos,LivingEntity who,UUID owner) {
        if (!missing && ModList.get().isLoaded("immersiveastra")) {
            try {
                if (endpoint == null) endpoint = Class.forName("cn.minerealms.ImmersiveAstra.environment.CrewPort")
                        .getMethod("request",String.class,ServerLevel.class,BlockPos.class,LivingEntity.class,UUID.class);
                return (CompoundTag)endpoint.invoke(null,op,level,pos,who,owner);
            } catch (ReflectiveOperationException ex) {
                missing = !(ex instanceof java.lang.reflect.InvocationTargetException);
                com.mojang.logging.LogUtils.getLogger().warn("Crew transport bridge unavailable for {}", op, ex);
            }
        }
        return new CompoundTag();
    }

    static boolean mayUse(ServerLevel level,BlockPos pos,UUID owner) {
        if (!ModList.get().isLoaded("immersiveastra")) return true;
        var tag = call("access",level,pos,null,owner);
        return tag.getBoolean("Allow") || !tag.contains("Allow") && level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD);
    }

    static boolean moon(ServerLevel level) {
        return call("moon",level,BlockPos.ZERO,null,null).getBoolean("Moon");
    }

    static boolean moonAvailable(ServerLevel origin) {
        for (var world : origin.getServer().getAllLevels())
            if (moon(world)) return true;
        return false;
    }

    static int air(HandEntity hand) {
        return call("suit",(ServerLevel)hand.level(),hand.blockPosition(),hand,hand.commander()).getInt("Seconds");
    }

    static String board(ServerPlayer player,Band band) {
        var level = player.serverLevel();
        var job = band.workOrder.getCompound("Job");
        if (!job.getBoolean("Active") || !job.getBoolean("Moon") || !band.commander.equals(player.getUUID())
                || !band.canManage(job.getUUID("Issuer"))) return "只有当前订单的船主兼队长能确认";
        boolean transfer = job.getString("Stage").equals("飞行");
        if (!transfer && !job.getString("Stage").equals("集合")) return "未完成备货集合";
        var crew = new ArrayList<HandEntity>();
        for (var role : CrewOrder.ROLES) {
            var a = job.getCompound(role);
            if (!(level.getEntity(a.getUUID("Worker")) instanceof HandEntity h)
                    || !band.commander.equals(h.commander()) || !h.isAlive() || h.isLeashed()
                    || band.effectiveOrder(h.getUUID()) != Order.WORK) return "有乘员离开、未加载或已撤单";
            if (!transfer && (!a.getBoolean("Ready") || !new CrewOrder(level,h,band).reach("集合点")))
                return "有乘员尚未抵达集合点";
            if (!call("check",level,h.blockPosition(),h,band.commander).getBoolean("Ok"))
                return "请先登上同一发射台的载人 C20，确认飞船处于可登乘状态，换乘须使用已对接登月艇";
            crew.add(h);
        }
        for (var h : crew) {
            if (!call("board",level,h.blockPosition(),h,band.commander).getBoolean("Ok")) return "登船中断，保留原货，请重新确认";
            var w = new CrewOrder(level,h,band);
            w.actor.putString("Message","已登船，等待玩家驾驶");
            w.receipt();
        }
        job.putString("Stage","飞行");
        BandData.get(level).setDirty();
        return "两名伙计已就座，请用原飞船控制台发射。到站后安全离舱。";
    }

    static String resupply(ServerPlayer player,Band band) {
        var job = band.workOrder.getCompound("Job");
        if (!job.getBoolean("Active") || !job.getBoolean("Moon") || !band.commander.equals(player.getUUID())
                || !moon(player.serverLevel())) return "仅限到达月面的在途订单";
        var stack = player.getMainHandItem();
        var id=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id==null || !id.getNamespace().equals("immersiveastra") ||
                !Set.of("hv_eva_kit","heat_eva_suit","cold_eva_suit").contains(id.getPath()))
            return "手持已充电的宇航服，优先给缺氧的留舱人员换装";
        for (var role : CrewOrder.ROLES) {
            var a = job.getCompound(role);
            if (!(player.serverLevel().getEntity(a.getUUID("Worker")) instanceof HandEntity h)
                    || !band.commander.equals(h.commander()) || h.distanceToSqr(player)>144
                    || !h.isPassenger() && !h.hasLineOfSight(player) || air(h)>=90) continue;
            var old=h.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST);
            if (old.getEnchantments().entrySet().stream().anyMatch(e -> e.getKey().is(net.minecraft.world.item.enchantment.Enchantments.BINDING_CURSE)
                    && e.getIntValue() > 0)) return "旧装备有绑定诅咒";
            h.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST,stack.copyWithCount(1));
            if (air(h)<90) {
                h.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST,old);
                return "新宇航服的电量或氧气不足 90 秒";
            }
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,old);
            return h.getName().getString()+" 已更换宇航服";
        }
        return "12 格内没有需要换装的乘员";
    }

    static void lunar(CrewOrder w) { LunarService.tick(w); }
    private CrewSpace() {}
}
