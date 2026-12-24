package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.ModList;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** Watch a player's actual actions. Discard demonstrations on logout or lost authority.
 * Recipes still have to be feasible at the destination. Observations never pay for work. */
@Mod.EventBusSubscriber(modid="bandfolk")
final class FieldTeaching {
    private static final Map<ServerPlayer,FieldTeaching> watching=new WeakHashMap<>();
    static final String SKILLS="BandfolkProcedures";
    private final UUID team,worker;
    private final String dimension,mode;
    private final long until;
    private final LinkedHashSet<String> recipes=new LinkedHashSet<>();
    private final Set<BlockPos> placed=new HashSet<>();
    private boolean overflow;

    private FieldTeaching(ServerPlayer p,Band b,HandEntity hand,String mode) {
        team=b.commander;
        worker=hand.getUUID();
        this.mode=mode;
        dimension=p.level().dimension().location().toString();
        until=p.level().getGameTime()+6000;
    }

    private HandEntity witness(ServerPlayer p) {
        var l=p.serverLevel();
        var b=BandData.get(l).managed(p.getUUID(),team);
        if (b==null || p.isSpectator() || !p.isAlive() || until<l.getGameTime()
                || !dimension.equals(l.dimension().location().toString())
                || b.workOrder.getCompound("Job").getBoolean("Active")
                || !b.workOrder.hasUUID("First") || !worker.equals(b.workOrder.getUUID("First"))
                || !(l.getEntity(worker) instanceof HandEntity h) || !CrewOrders.eligible(h,b)
                || h.isSleeping() || h.getTarget()!=null || h.distanceToSqr(p)>100 || !h.hasLineOfSight(p)) return null;
        return h;
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) watching.remove(p);
    }

    @SubscribeEvent public static void crafted(PlayerEvent.ItemCraftedEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !(e.getInventory() instanceof CraftingContainer grid)) return;
        var lesson=watching.get(p);
        if (lesson==null || !lesson.mode.equals("合成") || lesson.witness(p)==null) return;
        var level=p.serverLevel();
        level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,grid,level).ifPresent(recipe->{
            if (!recipe.isSpecial() && WorkshopRecipes.plain(e.getCrafting())
                    && CrewOrder.same(recipe.assemble(grid,level.registryAccess()),e.getCrafting()))
                lesson.observe(recipe.getId().toString());
        });
    }

    private void observe(String recipe) {
        if (recipes.size()<12) recipes.add(recipe);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void placed(BlockEvent.EntityPlaceEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        var lesson=watching.get(p);
        if (lesson==null || !lesson.mode.equals("建造") || lesson.overflow) return;
        var h=lesson.witness(p);
        var pos=e.getPos();
        if (h==null || !pos.closerToCenterThan(h.position(),12) || !pos.closerToCenterThan(p.position(),7)) return;
        var hit=p.serverLevel().clip(new net.minecraft.world.level.ClipContext(h.getEyePosition(),pos.getCenter(),
                net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,h));
        if (hit.getType()!=net.minecraft.world.phys.HitResult.Type.BLOCK || !hit.getBlockPos().equals(pos)) return;
        lesson.placed.add(pos.immutable());
        if (lesson.placed.size()>LinePlan.LIMIT) lesson.overflow=true;
    }

    static String command(ServerPlayer p,Band b,String[] args) {
        String mode=args.length>1?args[1]:"";
        if (mode.equals("取消") || mode.equals("开始") || mode.equals("忘记")) watching.remove(p);
        var lesson=watching.get(p);
        boolean novel=Set.of("合成","建造","调机","试车","技能","复盘","清除工艺").contains(mode);
        if (!novel && !(lesson!=null && (mode.equals("确认") || mode.equals("预览")))) return HaulLesson.command(p,b,args);
        var book=b.workOrder;
        if (!book.hasUUID("First") || !(p.serverLevel().getEntity(book.getUUID("First")) instanceof HandEntity h)
                || !b.commander.equals(h.commander())) return "先指定在场的已雇佣主办";
        if (mode.equals("技能")) return "已确认的工序 "+known(h,b).getAllKeys();
        if (mode.equals("复盘")) return TeachingEvidence.report(h,b);
        if (mode.equals("试车")) return ModList.get().isLoaded("gtceu")?MethodTrial.teachReceipt(p,b,h):"需要 GTCEu";
        if (mode.equals("清除工艺")) {
            watching.remove(p);
            h.getPersistentData().remove(SKILLS);
            TeachingEvidence.forget(h,b,TeachingEvidence.MACHINE);
            return "已清除个人工艺示范，原有队伍图纸保留";
        }
        if (novel) {
            if (!mode.equals("合成") && !ModList.get().isLoaded("gtceu")) return "需要 GTCEu";
            lesson=new FieldTeaching(p,b,h,mode);
            if (lesson.witness(p)==null) return "让空闲主办在十格内看见你";
            HaulLesson.command(p,b,new String[]{"教学","取消"});
            watching.put(p,lesson);
            return switch(mode) {
                case "建造" -> "五分钟内逐格搭好一段设备，输入 教学 确认 图纸名。只记录目击且仍在原位的设备";
                case "调机" -> "在已登记设备上调整电路，拿成品样品对准该机，输入 教学 确认";
                default -> "在主办面前实际合成，最多示范十二道工序，再用 教学 预览 或 教学 确认";
            };
        }
        if (!lesson.team.equals(b.commander) || lesson.witness(p)!=h) return "示范已过期或主办无法看见你，请核对权限和位置";
        if (lesson.mode.equals("建造")) {
            if (lesson.overflow || lesson.placed.isEmpty()) return "需要 1 至 96 个亲眼看见放置的格子";
            if (mode.equals("预览")) return "已看见 "+lesson.placed.size()+" 格。用 教学 确认 名称 保存";
            if (args.length!=3) return "教学 确认 图纸名";
            String result=lesson.savePlan(p,b,args[2]);
            if (result.startsWith("已学会")) watching.remove(p);
            return result;
        }
        if (lesson.mode.equals("调机")) {
            String recipe=PracticeGT.demonstrated(p,b,h);
            if (recipe==null) return "请拿正确的成品对准已授权、通电、空闲且电路正确的登记设备";
            lesson.recipes.clear();
            lesson.observe(recipe);
        }
        if (lesson.recipes.isEmpty()) return "未看到有效合成，先在主办面前亲手合成";
        if (mode.equals("预览")) return "观察到 "+lesson.recipes;
        var skills=h.getPersistentData().getCompound(SKILLS);
        if (!skills.hasUUID("Team") || !b.commander.equals(skills.getUUID("Team"))) skills=new CompoundTag();
        skills.putUUID("Team",b.commander);
        var methods=skills.getCompound("Methods");
        for (String id:lesson.recipes) {
            if (methods.size()>=24 && !methods.contains(id)) methods.remove(new TreeSet<>(methods.getAllKeys()).first());
            methods.putUUID(id,p.getUUID());
        }
        skills.put("Methods",methods);
        for (String id:lesson.recipes) {
            ProcedureMemory.teach(p.serverLevel(),skills,id);
            if (lesson.mode.equals("调机") && p.pick(6,1,false) instanceof net.minecraft.world.phys.BlockHitResult hit)
                MethodTrial.teach(p.serverLevel(),b,skills,id,hit.getBlockPos(),p.getMainHandItem());
        }
        h.getPersistentData().put(SKILLS,skills);
        watching.remove(p);
        return "已学会 "+lesson.recipes+"，协作或生产时会优先考虑，仍须备齐材料";
    }

    private String savePlan(ServerPlayer p,Band b,String name) {
        var lib=b.workOrder.getCompound("LineLibrary");
        if (!name.matches("[一-鿿a-zA-Z0-9_-]{1,16}") || lib.size()>=8 || lib.contains(name)
                || LinePlan.PRESETS.contains(name)) return "请换未使用的短名称，每队最多八张图纸";
        var lo=placed.stream().reduce((a,d)->new BlockPos(Math.min(a.getX(),d.getX()),Math.min(a.getY(),d.getY()),Math.min(a.getZ(),d.getZ()))).orElseThrow();
        var hi=placed.stream().reduce((a,d)->new BlockPos(Math.max(a.getX(),d.getX()),Math.max(a.getY(),d.getY()),Math.max(a.getZ(),d.getZ()))).orElseThrow();
        try {
            var plan=LineGT.capture(p.serverLevel(),team,name,lo,hi);
            if (plan.cells().size()!=placed.size() || plan.cells().stream().anyMatch(cell->!placed.contains(lo.offset(cell.pos()))
                    || !p.serverLevel().mayInteract(p,lo.offset(cell.pos())))) return "有未示范、未授权或已拆除的设备，请重新演示";
            lib.put(name,plan.save());
            b.workOrder.put("LineLibrary",lib);
            BandData.get(p.serverLevel()).setDirty();
            return "已学会 "+name+"，在账册的自定义蓝图里复建，需另备实物";
        } catch (IllegalArgumentException invalid) { return invalid.getMessage(); }
    }

    private static CompoundTag known(HandEntity h,Band b) {
        var data=h.getPersistentData().getCompound(SKILLS);
        return data.hasUUID("Team") && b.commander.equals(data.getUUID("Team"))?data.getCompound("Methods"):new CompoundTag();
    }

    static double adjustment(HandEntity h,String id) {
        if (!h.getPersistentData().contains(SKILLS) || !(h.level() instanceof net.minecraft.server.level.ServerLevel l)) return 0;
        var b=BandData.get(l).forHand(h.getUUID());
        if (b==null) return 0;
        var methods=known(h,b);
        if (methods.hasUUID(id)) return b.canManage(methods.getUUID(id))?-3:0;
        var skills=h.getPersistentData().getCompound(SKILLS);
        return skills.hasUUID("Team") && b.commander.equals(skills.getUUID("Team")) ? ProcedureMemory.adjustment(h,id,skills,b):0;
    }
}
