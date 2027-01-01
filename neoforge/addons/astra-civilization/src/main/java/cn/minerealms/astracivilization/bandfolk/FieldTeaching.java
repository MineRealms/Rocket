package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModList;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** Watch a player's actual actions. Discard demonstrations on logout or lost authority.
 * Recipes still have to be feasible at the destination. Observations never pay for work. */
@net.neoforged.fml.common.EventBusSubscriber(modid="bandfolk")
final class FieldTeaching {
    private static final Map<ServerPlayer,FieldTeaching> watching=new WeakHashMap<>();
    static final String SKILLS="BandfolkProcedures";
    private final UUID team,worker;
    private final String dimension,mode;
    private final long until;
    private final LinkedHashSet<String> recipes=new LinkedHashSet<>();
    private final Set<BlockPos> placed=new HashSet<>();
    private boolean overflow;
    private ProductionLesson flow;
    private ObservedLine observed;

    static HandEntity witness(ServerPlayer player,ObservedLine current) {
        var lesson=watching.get(player);
        return lesson!=null && lesson.observed==current?lesson.witness(player):null;
    }

    private FieldTeaching(ServerPlayer p,Band b,HandEntity hand,String mode) {
        team=b.commander;
        worker=hand.getUUID();
        this.mode=mode;
        dimension=p.level().dimension().location().toString();
        until=p.level().getGameTime()+(mode.equals("连续") || mode.equals("推断") || mode.equals("观察")?18000:6000);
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

    @SubscribeEvent public static void tick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        var lesson=watching.get(p);
        if (lesson!=null && lesson.witness(p)==null) watching.remove(p);
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) watching.remove(p);
    }

    static HandEntity attendee(ServerPlayer p,ProductionLesson current) {
        var lesson=watching.get(p);
        return lesson!=null && lesson.flow==current ? lesson.witness(p) : null;
    }

    static boolean recording(ServerPlayer p,ProductionLesson lesson) {
        var active=watching.get(p);
        return active!=null && active.flow==lesson;
    }

    @SubscribeEvent public static void opened(net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Open e) {
        if (e.getEntity() instanceof ServerPlayer p) watch(p,e.getContainer(),true);
    }

    @SubscribeEvent public static void closed(net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Close e) {
        if (e.getEntity() instanceof ServerPlayer p) watch(p,e.getContainer(),false);
    }

    private static void watch(ServerPlayer p,AbstractContainerMenu menu,boolean open) {
        var lesson=watching.get(p);
        if (lesson==null || lesson.flow==null && lesson.observed==null) return;
        var b=BandData.get(p.serverLevel()).managed(p.getUUID(),lesson.team);
        if (b==null || p.level().getGameTime()>lesson.until) { watching.remove(p); return; }
        if (lesson.observed!=null) lesson.observed.menu(p,menu,open,b,lesson.witness(p));
        else lesson.flow.menu(p,menu,open,b,lesson.witness(p));
    }

    @SubscribeEvent public static void crafted(PlayerEvent.ItemCraftedEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !(e.getInventory() instanceof CraftingContainer grid)) return;
        var lesson=watching.get(p);
        if (lesson==null || !lesson.mode.equals("合成") || lesson.witness(p)==null) return;
        var level=p.serverLevel();
        var input=grid.asCraftInput();
        level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,input,level).ifPresent(holder->{
            var recipe=holder.value();
            if (!recipe.isSpecial() && WorkshopRecipes.plain(e.getCrafting())
                    && CrewOrder.same(recipe.assemble(input,level.registryAccess()),e.getCrafting()))
                lesson.observe(holder.id().toString());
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
        if (Set.of("取消","开始","忘记","合成","流程","连续","推断","观察","建造","调机","试车","签收","清除工艺").contains(mode))
            watching.remove(p);
        var lesson=watching.get(p);
        if (mode.equals("流程说明")) return "手持最终成品，教学 流程 [机器名] 或 教学 连续 机器 机器2 [机器3 …]。仓库按提示取足关箱 → 每台保持界面打开，逐批投入、取净，做完该机全部批次再关界面 → 存交付箱关箱 → 教学 预览、教学 确认。工序间可以查看其他箱子，不能更改示范物料。教学 推断 可乱序列出工位，目标样品决定工序。主办须能看清全程，教学 取消 可退出。多原料合流用 教学 观察，允许分次取料、同箱退旧取新、误放中间件后 30 秒内分次取回原数和空看登记机箱，同机可连做，等出料后取净再换机，中断可在原机续看，可先交一批再加工余料，回原箱补齐，最多64批。确认后手持目标用 教学 推演 [数量]，按库存和登记设备比较整条路线。干式机完成一批但下批料不足，取净输出后关窗。主办能同时看清原机和原仓时，按预览提示在 30 秒内补齐缺口并返回。有旧货请单独取净关窗，首次加工前可在界面调好电路。从仓库借出模具，做完将模具和确定性副产物退库。联产按原机、原配方逐批借还，机台须无覆盖板。湿法与多方块预装介质，可连投多批。若缺液停机，先回原输入口取净未加工的余料并关窗，再取净输出。等效机可按余液和回收空间分批。仓口须与主控一同转向，换料还须核对同种介质和单位回收量。多方块用独立输入和输出总线，主办须能同时看见两者和主控。本地移址或跨世界可重新登记同编号工位，由原示范者手持成品用 教学 迁移，原工厂须仍加载且获授权，换机须满足原配方、电压、相对接口和电路。连续工序或合流工序换材质、线规时，手持新成品用 教学 迁移 原成品ID，例如 教学 迁移 gtceu:copper_single_wire。按新配方设置电路。关机台界面、取净成品后可用 教学 暂存，两天内手持原样品用 教学 续学。已完成的多级、多方块或流体订单可在换单前用 教学 签收";
        boolean novel=Set.of("流程","连续","推断","观察","合成","建造","调机","试车","签收","技能","复盘","推演","迁移","清除工艺").contains(mode);
        if (!mode.equals("暂存") && !mode.equals("续学") && !novel && !(lesson!=null && (mode.equals("确认") || mode.equals("预览")))) return HaulLesson.command(p,b,args);
        var book=b.workOrder;
        if (!book.hasUUID("First") || !(p.serverLevel().getEntity(book.getUUID("First")) instanceof HandEntity h)
                || !b.commander.equals(h.commander())) return "先指定在场的已雇佣主办";
        if (mode.equals("技能")) return "已确认的工序 "+known(h,b).getAllKeys()+"。输入 教学 流程说明 查看示范步骤"
                +(ModList.get().isLoaded("gtceu")?SignedProcess.summary(h,b)+ObservedLine.summary(h,b):"");
        if (mode.equals("复盘")) return TeachingEvidence.report(h,b)+workflowSummary(h,b)
                +(ModList.get().isLoaded("gtceu")?SignedProcess.summary(h,b)+ObservedLine.summary(h,b):"");
        if (mode.equals("推演")) return ModList.get().isLoaded("gtceu")?LessonPlan.preview(p,b,h,args):"需要 GTCEu";
        if (mode.equals("迁移")) {
            if (!ModList.get().isLoaded("gtceu")) return "需要 GTCEu";
            if (lesson!=null || new FieldTeaching(p,b,h,mode).witness(p)!=h) return "请结束当前示范并让空闲主办在场";
            return ObservedLine.migrate(p,b,h,args);
        }
        if (mode.equals("签收")) return ModList.get().isLoaded("gtceu")?SignedProcess.confirm(p,b,h):"需要 GTCEu";
        if (mode.equals("试车")) return ModList.get().isLoaded("gtceu")?MethodTrial.teachReceipt(p,b,h):"需要 GTCEu";
        if (mode.equals("暂存") || mode.equals("续学")) {
            if (!ModList.get().isLoaded("gtceu")) return "需要 GTCEu";
            var current=watching.get(p);
            if (mode.equals("暂存")) {
                if (current==null || current.observed==null || current.witness(p)!=h || !current.observed.pause(p,b,h))
                    return "须在观察中完成至少一道加工，取净关机台界面，交货前暂存。核对授权与其他示范者的草稿";
                watching.remove(p);
                return "已暂存，保留物品，两游戏日内手持样品用 教学 续学";
            }
            if (current!=null) return "请先结束当前示范";
            var back=new FieldTeaching(p,b,h,"观察");
            if (back.witness(p)!=h || (back.observed=ObservedLine.resume(p,b,h))==null)
                return "未能续学。请核对原主办、样品、背包、工位、电路、时限和授权";
            watching.put(p,back);
            return "已续学。"+back.observed.preview();
        }
        if (mode.equals("清除工艺")) {
            watching.remove(p);
            h.getPersistentData().remove(SKILLS);
            h.getPersistentData().remove(ObservedLine.KEY);
            h.getPersistentData().remove(ObservedLine.DRAFT);
            TeachingEvidence.forget(h,b,TeachingEvidence.MACHINE);
            return "已清除个人工艺示范，原有队伍图纸保留";
        }
        if (novel) {
            if (!mode.equals("合成") && !ModList.get().isLoaded("gtceu")) return "需要 GTCEu";
            lesson=new FieldTeaching(p,b,h,mode);
            if (lesson.witness(p)==null) return "让空闲主办在十格内看见你";
            if (mode.equals("观察")) {
                lesson.observed=ObservedLine.begin(p,b,h);
                if (lesson.observed==null) return "请手持最终成品样品，登记可见的原料仓库、交付箱及机器输入面";
            } else if (mode.equals("连续") || mode.equals("推断")) {
                if (args.length<4 || args.length>10) return "手持最终成品，教学 连续 机器 机器2 [机器3 …]，按加工顺序指定 2 至 8 台，或用 教学 推断 乱序提供";
                lesson.flow=ProductionLesson.chain(p,b,Arrays.copyOfRange(args,2,args.length),mode.equals("推断"));
                if (lesson.flow==null) return "未找到整批衔接方案。请核对样品、授权、设备顺序、电路、电压和仓口。每台须通电、空闲，关闭自动输出，只用单原料、单确定产物配方。每台至多16批，合计至多32批";
            } else if (mode.equals("流程")) {
                if (args.length>3) return "用法  教学 流程 [机器名]";
                lesson.flow=ProductionLesson.begin(p,b,args.length==3?args[2]:"机器");
                if (lesson.flow==null) return "请手持目标样品，登记本地普通仓库、交付箱和通电的单方块机器。核对单原料、单确定产物配方、权限、输入面、电路和电压，清空机台并关闭自动输出";
            }
            HaulLesson.command(p,b,new String[]{"教学","取消"});
            watching.put(p,lesson);
            return switch(mode) {
                case "流程","连续","推断" -> lesson.flow.preview();
                case "观察" -> lesson.observed.preview();
                case "建造" -> "五分钟内逐格搭好一段设备，输入 教学 确认 图纸名。只记录目击且仍在原位的设备";
                case "调机" -> "在已登记设备上调整电路，拿成品样品对准该机，输入 教学 确认";
                default -> "在主办面前实际合成，最多示范十二道工序，再用 教学 预览 或 教学 确认";
            };
        }
        if (!lesson.team.equals(b.commander) || lesson.witness(p)!=h) return "示范已过期或主办无法看见你，请核对权限和位置";
        if (lesson.observed!=null) {
            if (mode.equals("预览")) return lesson.observed.preview();
            var result=lesson.observed.confirm(p,b,h);
            if (result.startsWith("已学会")) watching.remove(p);
            return result;
        }
        if (lesson.flow!=null) {
            if (mode.equals("预览")) return lesson.flow.preview();
            var result=lesson.flow.confirm(p,b,h);
            if (result.startsWith("已学会")) watching.remove(p);
            return result;
        }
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

    private static String workflowSummary(HandEntity h,Band b) {
        var steps=h.getPersistentData().getCompound(SKILLS).getCompound("Steps");
        var methods=known(h,b);
        var out=new StringBuilder();
        for (var key:methods.getAllKeys()) {
            var row=steps.getCompound(key);
            if (!row.contains("Workflow") || !methods.hasUUID(key) || !b.canManage(methods.getUUID(key))) continue;
            var trace=row.getCompound("Workflow");
            if (trace.hasUUID("Course")) {
                if (trace.getInt("Index")!=0) continue;
                out.append("\n连续示范  ").append(trace.getString("Path"));
                continue;
            }
            out.append("\n现场示范  ").append(key).append("  取料 ").append(trace.getInt("Used"))
                    .append(" → ").append(BlockPos.of(trace.getLong("Machine")).toShortString())
                    .append(" → 实收并交付 ").append(trace.getInt("Actual"))
                    .append("，开机至出件 ").append(trace.getLong("Elapsed")).append(" 刻");
            if (out.length()>=540) break;
        }
        return out.toString();
    }

    static double adjustment(HandEntity h,String id) {
        if (!h.getPersistentData().contains(SKILLS) || !(h.level() instanceof net.minecraft.server.level.ServerLevel l)) return 0;
        var b=BandData.get(l).forHand(h.getUUID());
        if (b==null) return 0;
        var methods=known(h,b);
        var skills=h.getPersistentData().getCompound(SKILLS);
        if (methods.hasUUID(id)) {
            if (skills.getCompound("Steps").getCompound(id).contains("Workflow")) return 0;
            return b.canManage(methods.getUUID(id))?-3:0;
        }
        return skills.hasUUID("Team") && b.commander.equals(skills.getUUID("Team")) ? ProcedureMemory.adjustment(h,id,skills,b):0;
    }
}
