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
    private record Draft(UUID owner, GlobalPos start, LinePlan plan, Rotation rotation, long until) {
        LinePlan layout() { return plan.transform(start.pos(),rotation); }
    }
    private static final Map<ServerPlayer,Draft> drafts = new WeakHashMap<>();
    private static final Map<ServerPlayer,GlobalPos> corners = new WeakHashMap<>();
    private static final Set<String> COMMANDS = Set.of("蓝图","设计","规划","工艺","试车","联检","试车报告","框选","记录","预览","旋转","材料","开工","收图","删除蓝图");
    private LineOrders() {}

    static boolean handles(String cmd) { return COMMANDS.contains(cmd); }

    private static MutableComponent button(String label, String cmd) {
        return button(CrewText.text(label),cmd);
    }

    private static MutableComponent button(Component label, String cmd) {
        return Component.literal(" [").append(label).append("]").withStyle(style -> style.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,"/ia crew "+cmd)));
    }

    private record Selection(UUID owner, String name, String tier, long until) {}
    private static final Map<ServerPlayer, Selection> pending = new WeakHashMap<>();
    private static final int PREVIEW_TICKS = 2400;

    private static long now(ServerPlayer player) {
        return player.getServer().overworld().getGameTime();
    }

    // Only a visible, local draft may be started. No order or reservation exists at this point.
    private static Draft current(ServerPlayer player) {
        Draft draft = drafts.get(player);
        if (draft == null) return null;
        var level = player.serverLevel();
        if (now(player) > draft.until || !draft.start.dimension().equals(level.dimension())
                || BandData.get(level).managed(player.getUUID(), draft.owner) == null) {
            drafts.remove(player);
            return null;
        }
        return draft;
    }

    static UUID resume(ServerPlayer player) {
        var selection = pending.remove(player);
        if (selection != null && selection.until >= now(player)
                && BandData.get(player.serverLevel()).managed(player.getUUID(), selection.owner) != null)
            return selection.owner;
        var draft = current(player);
        return draft == null ? null : draft.owner;
    }

    static void snapshot(ServerPlayer p, Band band, CompoundTag view) {
        var book = band.workOrder;
        var names = new net.minecraft.nbt.ListTag();
        for (var name : LinePlan.PRESETS) names.add(net.minecraft.nbt.StringTag.valueOf(name));
        book.getCompound(LIBRARY).getAllKeys().stream().sorted().limit(8)
                .forEach(name -> names.add(net.minecraft.nbt.StringTag.valueOf(name)));
        view.put("plans", names);
        var box = boxPos(p.serverLevel(), book);
        if (box != null) view.putString("lineBox", box.toShortString());
        var draft = current(p);
        if (draft != null && draft.owner.equals(band.commander)) {
            view.putString("draft", draft.plan.name());
            view.putString("site", draft.start.pos().toShortString());
        }
        var active = book.getCompound("Job");
        if (active.getBoolean("Active") && active.contains("Line")) {
            var line = active.getCompound("Line");
            view.putString("activeLine", line.getString("Name") + " " + active.getInt("Placed")
                    + "/" + line.getList("Cells",net.minecraft.nbt.Tag.TAG_COMPOUND).size());
        }
    }

    static boolean click(ServerPlayer p, Band band, CompoundTag view, int button) {
        if (!ModList.get().isLoaded("gtceu")) return false;
        if (button == BandMenu.BIND_BOX || button >= BandMenu.PLAN_BASE) {
            String name = "", tier = "";
            if (button != BandMenu.BIND_BOX) {
                int plan = button - BandMenu.PLAN_BASE, index = plan % BandMenu.PLAN_COUNT;
                var names = view.getList("plans", net.minecraft.nbt.Tag.TAG_STRING);
                if (plan >= 3 * BandMenu.PLAN_COUNT || index >= names.size() || index >= LinePlan.PRESETS.size() && plan >= BandMenu.PLAN_COUNT)
                    return false;
                name = names.getString(index);
                tier = List.of("lv","mv","hv").get(plan / BandMenu.PLAN_COUNT);
            }
            HandTerrain.forgetSelection(p);
            if (!name.isEmpty() || drafts.containsKey(p) && !drafts.get(p).owner.equals(band.commander))
                hide(p);
            pending.put(p,new Selection(band.commander,name,tier,now(p)+PREVIEW_TICKS));
            p.closeContainer();
            p.displayClientMessage(name.isEmpty() ? CrewText.tr("plan.hold") : CrewText.tr("plan.select", planName(name)), true);
            return true;
        }
        String action = switch (button) {
            case BandMenu.ROTATE -> "旋转";
            case BandMenu.MATERIALS -> "材料";
            case BandMenu.START_LINE -> "开工";
            case BandMenu.HIDE_PLAN -> "收图";
            case BandMenu.PROGRESS -> "进度";
            default -> null;
        };
        if (action == null) return false;
        if (button != BandMenu.PROGRESS && button != BandMenu.MATERIALS && !view.contains("draft")) return false;
        p.closeContainer();
        if (button == BandMenu.PROGRESS) p.sendSystemMessage(CrewOrders.summaryMessage(band.workOrder));
        else command(p, band, new String[]{action}, true);
        return true;
    }

    static void hide(ServerPlayer p) {
        pending.remove(p);
        if (drafts.remove(p) != null) BandNetwork.preview(p,"",List.of());
    }

    // ItemUseFirst runs before a container opens. Resolve the click again on the server,
    // including reach and line of sight, and re-check the original crew after role changes.
    static boolean mark(ServerPlayer p, BlockPos clicked) {
        var pick = pending.get(p);
        var draft = current(p);
        if (pick == null && draft == null) return false;
        var band = BandData.get(p.serverLevel()).managed(p.getUUID(), pick != null ? pick.owner : draft.owner);
        if (band == null || !p.isAlive() || p.isSpectator() || !BandLedger.held(p)
                || pick != null && pick.until < now(p)) {
            hide(p);
            say(p,CrewText.tr("plan.expired"));
            return true;
        }
        if (!(p.pick(6,1,false) instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK
                || !clicked.equals(hit.getBlockPos())) {
            say(p,CrewText.tr("plan.range"));
            return true;
        }
        if (pick != null && pick.name.isEmpty()) {
            pending.remove(p);
            CrewOrders.bindMaterials(p,band);
            if (draft != null) command(p,band,new String[]{"材料"},true);
            else BandLedger.show(p,new BandMenu.View(BandMenu.Page.BLUEPRINTS,null,0,band.commander));
        } else if (hit.getDirection() != Direction.UP) {
            say(p,CrewText.tr("plan.ground"));
        } else if (pick != null) {
            pending.remove(p);
            command(p,band,new String[]{"预览",pick.name,pick.tier},true);
        } else {
            drafts.put(p,new Draft(draft.owner, GlobalPos.of(p.level().dimension(), clicked.above()),
                    draft.plan,draft.rotation,now(p)+PREVIEW_TICKS));
            command(p,band,new String[]{"移位"},true);
        }
        return true;
    }

    static int command(ServerPlayer p, Band band, String[] words) {
        return command(p,band,words,false);
    }

    private static int command(ServerPlayer p, Band band, String[] words, boolean fromLedger) {
        if (!ModList.get().isLoaded("gtceu")) return say(p,CrewText.tr("orders.line_gt"));
        try {
            var level = p.serverLevel();
            var book = band.workOrder;
            var library = book.getCompound(LIBRARY);
            String name = words.length>1 ? words[1] : "";
            switch (words[0]) {
                case "试车","联检","试车报告" -> { return say(p,CommissionGT.command(p,band,words)); }
                case "蓝图" -> {
                    var menu = CrewText.tr("plan.aim");
                    for (String preset : LinePlan.PRESETS) menu.append(button(planName(preset),"预览 "+preset));
                    for (String saved : new TreeSet<>(library.getAllKeys())) menu.append(button(Component.literal(saved),"预览 "+saved));
                    p.sendSystemMessage(menu);
                    say(p,CrewText.tr("plan.chain"));
                    say(p,CrewText.tr("plan.rate"));
                    say(p,CrewText.tr("plan.tank"));
                    return say(p,CrewText.tr("plan.copy"));
                }
                case "收图" -> {
                    hide(p);
                    corners.remove(p);
                    return say(p,CrewText.tr("plan.hide"));
                }
                case "框选" -> {
                    corners.put(p,GlobalPos.of(level.dimension(),target(p,false)));
                    return say(p,CrewText.tr("plan.corner"));
                }
                case "记录" -> {
                    GlobalPos first = corners.get(p);
                    if (first==null || !first.dimension().equals(level.dimension()))
                        return say(p,CrewText.tr("plan.dimension"));
                    if (!name.matches("[一-鿿A-Za-z0-9_-]{1,16}") || LinePlan.PRESETS.contains(name)
                            || library.contains(name) || library.size()>=8)
                        return say(p,CrewText.tr("plan.name"));
                    var last = target(p,false);
                    var plan = LineGT.capture(level,band.commander,name,first.pos(),last);
                    var min = new BlockPos(Math.min(first.pos().getX(),last.getX()),Math.min(first.pos().getY(),last.getY()),
                            Math.min(first.pos().getZ(),last.getZ()));
                    for (var cell:plan.cells()) {
                        if (!level.mayInteract(p,min.offset(cell.pos()))) return say(p,CrewText.tr("plan.denied"));
                    }
                    library.put(name,plan.save());
                    book.put(LIBRARY,library);
                    BandData.get(level).setDirty();
                    corners.remove(p);
                    return say(p,CrewText.tr("plan.saved", plan.cells().size(), name));
                }
                case "删除蓝图" -> {
                    if (!band.commander.equals(p.getUUID()) || !library.contains(name)) return say(p,CrewText.tr("plan.delete"));
                    library.remove(name);
                    BandData.get(level).setDirty();
                    return say(p,CrewText.tr("plan.deleted", name));
                }
                case "预览", "设计", "规划", "工艺" -> {
                    boolean designing = !words[0].equals("预览");
                    boolean saved = !designing && library.contains(name);
                    LinePlan plan;
                    if (designing) {
                        // An invalid or over-budget request must not leave a different design ready to start.
                        hide(p);
                        String problem;
                        if (words[0].equals("工艺")) {
                            var station=WetDesignGT.design(level,p.getMainHandItem(),words);
                            station.describe(p);
                            plan=station.plan();
                            problem=station.problem();
                        } else if (words[0].equals("规划")) {
                            var chain=ChainDesignGT.design(level,p.getMainHandItem(),words,band);
                            chain.describe(p);
                            plan=chain.plan();
                            problem=chain.problem();
                        } else {
                            var design=LineDesignGT.design(level,p.getMainHandItem(),words);
                            design.describe(p);
                            plan=design.plan();
                            problem=design.problem();
                        }
                        if (!problem.isEmpty() || !(p.pick(6,1,false) instanceof BlockHitResult hit)
                                || hit.getType()!=HitResult.Type.BLOCK || hit.getDirection()!=Direction.UP) {
                            if (plan != null) {
                                var bill = bill(plan);
                                report(p,bill,missing(book,bill,store(p,band)));
                            }
                            if (!problem.isEmpty()) return say(p,problem);
                            p.sendSystemMessage(CrewText.tr("plan.click")
                                    .append(button("生成预览",String.join(" ",words))));
                            return 1;
                        }
                    } else plan = saved ? LinePlan.read(library.getCompound(name))
                            : LinePlan.preset(name,words.length>2 ? words[2].toLowerCase(Locale.ROOT) : "lv");
                    BlockPos pos = target(p,true).above();
                    var rotation = saved ? Rotation.NONE : switch (p.getDirection()) {
                        case EAST -> Rotation.CLOCKWISE_90;
                        case WEST -> Rotation.COUNTERCLOCKWISE_90;
                        case SOUTH -> Rotation.CLOCKWISE_180;
                        default -> Rotation.NONE;
                    };
                    pending.remove(p);
                    HandTerrain.forgetSelection(p);
                    drafts.put(p,new Draft(band.commander,GlobalPos.of(level.dimension(),pos),plan,rotation,now(p)+PREVIEW_TICKS));
                }
            }
            var draft = current(p);
            var active = book.getCompound("Job");
            if (draft==null && words[0].equals("材料") && active.getBoolean("Active") && active.contains("Line")) {
                var plan=LinePlan.read(active.getCompound("Line"));
                int placed=active.getInt("Placed");
                if (placed>=plan.cells().size()) return say(p,CrewText.tr("plan.recheck"));
                var remaining=LineSite.remaining(active,plan);
                for (String role:LineSite.slots(active)) {
                    var a=active.getCompound(role);
                    if (!a.hasUUID("Worker")) continue;
                    if (!(level.getEntity(a.getUUID("Worker")) instanceof HandEntity worker))
                        return say(p,CrewText.tr("plan.worker"));
                    for (int slot=0; slot<LineWork.MATERIAL_SLOTS; slot++) {
                        var cargo=worker.jobs.freight.getItem(slot);
                        if (cargo.isEmpty()) continue;
                        var next=Block.byItem(cargo.getItem());
                        if (!CrewOrder.same(cargo,new ItemStack(next))) continue;
                        int carried=cargo.getCount();
                        remaining.computeIfPresent(next,(key,count)->count>carried?count-carried:null);
                        p.sendSystemMessage(CrewText.tr("plan.carried").append(next.getName()).append(" ×"+carried));
                    }
                }
                var inventory=store(p,band);
                if (inventory==null) return say(p,CrewText.tr("plan.unavailable"));
                say(p,CrewText.tr("plan.left"));
                report(p,remaining,missing(book,remaining,inventory));
                return 1;
            }
            if (draft==null || !draft.owner.equals(band.commander) || !draft.start.dimension().equals(level.dimension()))
                return say(p,CrewText.tr("plan.start"));
            if (!draft.start.pos().closerToCenterThan(p.position(),32)) return say(p,CrewText.tr("plan.near"));
            Rotation orientation = words[0].equals("旋转") ? draft.rotation.getRotated(Rotation.CLOCKWISE_90) : draft.rotation;
            draft = new Draft(draft.owner,draft.start,draft.plan,orientation,now(p)+PREVIEW_TICKS);
            drafts.put(p,draft);
            var plan = draft.layout();
            BlockPos boxPos = boxPos(level,book);
            var box = store(p,band);
            var issues = LineWork.obstacles(level,band,p,plan);
            var needs = bill(plan);
            var missing = missing(book,needs,box);
            var markers = markers(plan,issues,needs,missing);
            BandNetwork.preview(p,plan.name(),markers);
            if (!fromLedger || words[0].equals("材料")) {
                p.sendSystemMessage(CrewText.tr("plan.legend", planName(plan.name()), plan.cells().size(), draft.start.pos().toShortString()));
                report(p,needs,missing);
            }
            if (!issues.isEmpty()) say(p,issues.values().iterator().next());
            if (box==null) say(p,fromLedger ? "请在账册蓝图页登记建材箱" :
                    "请对准独立、未上锁的普通箱子或木桶 /ia crew 建材箱，再用 /ia crew 材料 刷新");
            if (!words[0].equals("开工")) {
                if (!fromLedger) p.sendSystemMessage(button("旋转90°","旋转").append(button("刷新材料","材料"))
                        .append(button("确认开工","开工")).append(button("收图","收图")));
                return 1;
            }
            if (box==null || !issues.isEmpty()) return say(p,CrewText.tr("plan.failed"));
            if (book.getCompound("Job").getBoolean("Active")) return say(p,CrewText.tr("plan.busy"));
            if (plan.cells().stream().anyMatch(cell-> !cell.pos().closerThan(boxPos,32)))
                return say(p,CrewText.tr("plan.radius"));
            var workers = level.getEntitiesOfClass(HandEntity.class,p.getBoundingBox().inflate(32),
                    h -> CrewOrders.eligible(h,band) && (!book.hasUUID("First") || book.getUUID("First").equals(h.getUUID())));
            boolean reserveSecond=plan.cells().size()>=24 && book.hasUUID("Second") && !book.hasUUID("First");
            var hand = workers.stream().min(Comparator.comparing((HandEntity h)->reserveSecond && h.getUUID().equals(book.getUUID("Second")))
                    .thenComparing(h->h.recovery.hungry())
                    .thenComparingDouble(h->boxPos.distToCenterSqr(h.position()))).orElse(null);
            if (hand==null) return say(p,CrewText.tr("plan.idle"));
            if (words.length>2 || words.length==2 && !words[1].matches("[1-9]|1[0-9]|2[0-4]"))
                return say(p,CrewText.tr("plan.size"));
            start(band,p.getUUID(),hand,plan,words.length==2 ? Integer.parseInt(words[1]) : 0);
            BandData.get(level).setDirty();
            hide(p);
            int size=Math.max(1,book.getCompound("Job").getInt("SiteSize"));
            return say(p,CrewText.tr("plan.accepted", hand.getName(), planName(plan.name()), size,
                    CrewText.tr(missing.isEmpty() ? "plan.collect" : "plan.waiting")));
        } catch (IllegalArgumentException bad) {
            return say(p,bad.getMessage());
        }
    }

    // Allocate available pieces in build order: a single missing cable must not mark the entire run yellow.
    static List<BandNetwork.Marker> markers(LinePlan plan, Map<BlockPos,String> obstacles,
                                            Map<Block,Integer> needs, Map<Block,Integer> missing) {
        var available = new HashMap<>(needs);
        missing.forEach((block,count) -> available.merge(block,-count,Integer::sum));
        var markers = new ArrayList<BandNetwork.Marker>();
        for (var cell : plan.cells()) {
            boolean shortfall = available.merge(cell.block(),-1,Integer::sum) < 0;
            var problem = obstacles.get(cell.pos());
            int color = problem != null ? 0xff504f : shortfall ? 0xffbc40 : 0x38ebbb;
            var issue = problem != null ? problem.replace(" "+cell.pos().toShortString(),"")
                    : shortfall ? "缺 "+missing.get(cell.block()) : "";
            markers.add(new BandNetwork.Marker(cell.pos(),cell.state(),color,cell.links(),cell.front(),issue));
        }
        return markers;
    }

    static void start(Band band, UUID issuer, HandEntity hand, LinePlan plan) {
        start(band,issuer,hand,plan,0);
    }

    static void start(Band band, UUID issuer, HandEntity hand, LinePlan plan,int crewLimit) {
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
        LineSite.start(band,hand,plan,crewLimit);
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
                    .append((lack>0 ? CrewText.tr("plan.missing",lack) : CrewText.tr("plan.ready")).withStyle(lack>0?ChatFormatting.GOLD:ChatFormatting.GREEN)));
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

    private static Component planName(String name) {
        int index = LinePlan.PRESETS.indexOf(name);
        return index < 0 ? Component.literal(name) : Component.translatable("ledger.bandfolk.plan." + index);
    }

    private static int say(ServerPlayer p,String text) {
        return say(p, CrewText.report(text));
    }

    private static int say(ServerPlayer p,Component text) {
        p.sendSystemMessage(text);
        return 1;
    }
}
