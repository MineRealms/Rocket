package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.*;
import net.minecraft.server.level.*;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.minecraftforge.fml.ModList;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** Private selection per dispatcher, shared named plans and one persistent job per crew. */
final class LineOrders {
    static final String BOX = "建材箱";
    private static final String LIBRARY = "LineLibrary";
    private record Draft(UUID owner, GlobalPos start, LinePlan plan, Rotation rotation) {
        LinePlan layout() { return plan.transform(start.pos(),rotation); }
    }
    private static final Map<ServerPlayer,Draft> drafts = new WeakHashMap<>();
    private static final Map<ServerPlayer,GlobalPos> corners = new WeakHashMap<>();
    private static final Set<String> COMMANDS = Set.of("蓝图","框选","记录","预览","旋转","材料","开工","收图","删除蓝图");
    private LineOrders() {}

    static boolean handles(String cmd) { return COMMANDS.contains(cmd); }

    private static MutableComponent button(String label, String cmd) {
        return Component.literal(" ["+label+"]").withStyle(style -> style.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,"/ia crew "+cmd)));
    }

    static int command(ServerPlayer p, Band band, String[] words) {
        if (!ModList.get().isLoaded("gtceu")) return say(p,"建造产线需要 GTCEu");
        try {
            var level = p.serverLevel();
            var book = band.workOrder;
            var library = book.getCompound(LIBRARY);
            String name = words.length>1 ? words[1] : "";
            switch (words[0]) {
                case "蓝图" -> {
                    var menu = Component.literal("对准地面上表面，点击预览");
                    for (String preset : LinePlan.PRESETS) menu.append(button(preset,"预览 "+preset));
                    for (String saved : new TreeSet<>(library.getAllKeys())) menu.append(button(saved,"预览 "+saved));
                    p.sendSystemMessage(menu);
                    return say(p,"预设默认 LV，可用 /ia crew 预览 拉丝线 MV。复制设备请对准两角分别输入 /ia crew 框选 和 /ia crew 记录 名称");
                }
                case "收图" -> {
                    drafts.remove(p);
                    corners.remove(p);
                    BandNetwork.preview(p,List.of());
                    return say(p,"已收起预览，已开工的订单仍继续执行");
                }
                case "框选" -> {
                    corners.put(p,GlobalPos.of(level.dimension(),target(p,false)));
                    return say(p,"已记下第一角，对准包含设备的对角方块输入 /ia crew 记录 名称");
                }
                case "记录" -> {
                    GlobalPos first = corners.get(p);
                    if (first==null || !first.dimension().equals(level.dimension()))
                        return say(p,"请在本维度先 /ia crew 框选");
                    if (!name.matches("[一-鿿A-Za-z0-9_-]{1,16}") || LinePlan.PRESETS.contains(name)
                            || library.contains(name) || library.size()>=8)
                        return say(p,"每队最多 8 张。请用未占用的 1 至 16 位汉字、字母、数字、下划线或短横线命名");
                    var last = target(p,false);
                    var plan = LineGT.capture(level,band.commander,name,first.pos(),last);
                    var min = new BlockPos(Math.min(first.pos().getX(),last.getX()),Math.min(first.pos().getY(),last.getY()),
                            Math.min(first.pos().getZ(),last.getZ()));
                    for (var cell:plan.cells()) {
                        if (!level.mayInteract(p,min.offset(cell.pos()))) return say(p,"无权记录该区域");
                    }
                    library.put(name,plan.save());
                    book.put(LIBRARY,library);
                    BandData.get(level).setDirty();
                    corners.remove(p);
                    return say(p,"已记录 "+plan.cells().size()+" 格布局，不含库存、能量、流体和覆盖板。选址后 /ia crew 预览 "+name);
                }
                case "删除蓝图" -> {
                    if (!band.commander.equals(p.getUUID()) || !library.contains(name)) return say(p,"仅队长能删除已有自定义蓝图");
                    library.remove(name);
                    BandData.get(level).setDirty();
                    return say(p,"已移除蓝图 "+name+"，不拆除任何设备");
                }
                case "预览" -> {
                    var plan = library.contains(name) ? LinePlan.read(library.getCompound(name))
                            : LinePlan.preset(name,words.length>2 ? words[2].toLowerCase(Locale.ROOT) : "lv");
                    BlockPos pos = target(p,true).above();
                    var rotation = library.contains(name) ? Rotation.NONE : switch (p.getDirection()) {
                        case EAST -> Rotation.CLOCKWISE_90;
                        case WEST -> Rotation.COUNTERCLOCKWISE_90;
                        case SOUTH -> Rotation.CLOCKWISE_180;
                        default -> Rotation.NONE;
                    };
                    drafts.put(p,new Draft(band.commander,GlobalPos.of(level.dimension(),pos),plan,rotation));
                }
            }
            var draft = drafts.get(p);
            var active = book.getCompound("Job");
            if (draft==null && words[0].equals("材料") && active.getBoolean("Active") && active.contains("Line")) {
                var plan=LinePlan.read(active.getCompound("Line"));
                int placed=active.getInt("Placed");
                if (placed>=plan.cells().size()) return say(p,"设备已放完，正在复检");
                var remaining=bill(new LinePlan(plan.name(),plan.cells().subList(placed,plan.cells().size())));
                var a=active.getCompound("A");
                if (a.hasUUID("Worker") && level.getEntity(a.getUUID("Worker")) instanceof HandEntity worker) {
                    var next=plan.cells().get(placed).block();
                    var cargo=worker.jobs.freight.getItem(0);
                    if (CrewOrder.same(cargo,new ItemStack(next))) {
                        int carried=cargo.getCount();
                        remaining.computeIfPresent(next,(key,count)->count>carried?count-carried:null);
                        p.sendSystemMessage(Component.literal("伙计携带 ").append(next.getName()).append(" ×"+carried));
                    }
                } else return say(p,"伙计未加载，暂时无法核对所携材料");
                var inventory=store(p,band);
                if (inventory==null) return say(p,"建材箱不可用，请检查区块、权限及箱锁");
                say(p,"剩余待取材料");
                report(p,remaining,missing(book,remaining,inventory));
                return 1;
            }
            if (draft==null || !draft.owner.equals(band.commander) || !draft.start.dimension().equals(level.dimension()))
                return say(p,"先对准地面 /ia crew 预览 拉丝线，或查看 /ia crew 蓝图");
            if (!draft.start.pos().closerToCenterThan(p.position(),32)) return say(p,"请回到工地 32 格内操作");
            if (words[0].equals("旋转")) {
                draft = new Draft(draft.owner,draft.start,draft.plan,draft.rotation.getRotated(Rotation.CLOCKWISE_90));
                drafts.put(p,draft);
            }
            var plan = draft.layout();
            BlockPos boxPos = boxPos(level,book);
            var box = store(p,band);
            var issues = LineWork.obstacles(level,band,p,plan);
            var needs = bill(plan);
            var missing = missing(book,needs,box);
            var markers = new ArrayList<BandNetwork.Marker>();
            for (var cell:plan.cells()) {
                int color = issues.containsKey(cell.pos()) ? 0xff504f : missing.containsKey(cell.block()) ? 0xffbc40 : 0x38ebbb;
                markers.add(new BandNetwork.Marker(cell.pos(),cell.state(),color,cell.links()));
            }
            BandNetwork.preview(p,markers);
            p.sendSystemMessage(Component.literal(plan.name()+"  "+plan.cells().size()+" 格  "+draft.start.pos().toShortString()
                    +"  绿 可建 / 黄 缺料 / 红 受阻"));
            report(p,needs,missing);
            if (!issues.isEmpty()) say(p,issues.values().iterator().next());
            if (box==null) say(p,"请对准独立、未上锁的普通箱子或木桶 /ia crew 建材箱，再用 /ia crew 材料 刷新");
            if (!words[0].equals("开工")) {
                p.sendSystemMessage(button("旋转90°","旋转").append(button("刷新材料","材料"))
                        .append(button("确认开工","开工")).append(button("收图","收图")));
                return 1;
            }
            if (box==null || !issues.isEmpty()) return say(p,"尚未开工，处理上方提示后再确认");
            if (book.getCompound("Job").getBoolean("Active")) return say(p,"本队已有订单，输入 /ia crew 进度");
            if (plan.cells().stream().anyMatch(cell-> !cell.pos().closerThan(boxPos,32)))
                return say(p,"工地各处需在建材箱 32 格内");
            var workers = level.getEntitiesOfClass(HandEntity.class,p.getBoundingBox().inflate(32),
                    h -> CrewOrders.eligible(h,band) && (!book.hasUUID("First") || book.getUUID("First").equals(h.getUUID())));
            var hand = workers.stream().min(Comparator.comparing((HandEntity h)->h.recovery.hungry())
                    .thenComparingDouble(h->boxPos.distToCenterSqr(h.position()))).orElse(null);
            if (hand==null) return say(p,"需要附近空闲且处于干活状态的雇佣伙计，请检查主办人");
            start(band,p.getUUID(),hand,plan);
            BandData.get(level).setDirty();
            drafts.remove(p);
            BandNetwork.preview(p,List.of());
            return say(p,hand.getName().getString()+" 已接单 "+plan.name()+(missing.isEmpty()?"，正在取料":"，材料放齐将自动施工"));
        } catch (IllegalArgumentException bad) {
            return say(p,bad.getMessage());
        }
    }

    static void start(Band band, UUID issuer, HandEntity hand, LinePlan plan) {
        var job = new CompoundTag();
        job.putUUID("Id",UUID.randomUUID());
        job.putUUID("Team",band.commander);
        job.putUUID("Issuer",issuer);
        job.putString("Stage","施工");
        job.putBoolean("Active",true);
        job.put("Line",plan.save());
        job.putString("World",hand.level().dimension().location().toString());
        var actor = new CompoundTag();
        actor.putUUID("Worker",hand.getUUID());
        actor.putString("Name",hand.getName().getString());
        job.put("A",actor);
        hand.getNavigation().stop();
        hand.jobs.routeTicks=0;
        hand.jobs.dispatchAfter=0;
        band.workOrder.put("Job",job);
    }

    private static Container store(ServerPlayer p,Band band) {
        var level=p.serverLevel();
        var pos=boxPos(level,band.workOrder);
        return pos!=null && level.hasChunkAt(pos) && level.mayInteract(p,pos)
                && CrewSpace.mayUse(level,pos,band.commander) && !HandStorage.locked(level,pos)
                && !HandStorage.streetBin(level,pos) ? HandStorage.forOrder(level,band,pos) : null;
    }

    private static void report(ServerPlayer p,Map<Block,Integer> needs,Map<Block,Integer> missing) {
        for (var entry:needs.entrySet()) {
            var block = entry.getKey();
            int lack = missing.getOrDefault(block,0);
            p.sendSystemMessage(Component.literal("  ").append(block.getName()).append(" ×"+entry.getValue())
                    .append(Component.literal(lack>0 ? "  缺 "+lack : "  已齐").withStyle(lack>0?ChatFormatting.GOLD:ChatFormatting.GREEN)));
        }
    }

    static Map<Block,Integer> bill(LinePlan plan) {
        Map<Block,Integer> needs = new LinkedHashMap<>();
        for (var cell:plan.cells()) needs.merge(cell.block(),1,Integer::sum);
        return needs;
    }

    static Map<Block,Integer> missing(CompoundTag book,Map<Block,Integer> needs,Container box) {
        Map<Block,Integer> result = new LinkedHashMap<>();
        needs.forEach((block,amount) -> {
            var item = new ItemStack(block);
            int available = box==null ? 0 : CrewOrder.count(box,item)-CrewOrder.reserve(book,BOX,item);
            if (amount>Math.max(0,available)) result.put(block,amount-Math.max(0,available));
        });
        return result;
    }

    static BlockPos boxPos(ServerLevel level,CompoundTag book) {
        var site = book.getCompound(BOX);
        return level.dimension().location().toString().equals(site.getString("World")) ? BlockPos.of(site.getLong("At")) : null;
    }

    private static BlockPos target(ServerPlayer p, boolean floor) {
        if (!(p.pick(6,1,false) instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK
                || floor && hit.getDirection()!=Direction.UP) throw new IllegalArgumentException("请在 6 格内瞄准"+(floor?"地面上表面":"方块"));
        return hit.getBlockPos();
    }

    private static int say(ServerPlayer p,String text) {
        p.sendSystemMessage(Component.literal(text));
        return 1;
    }
}
