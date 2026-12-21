package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.*;
import net.minecraftforge.common.Tags;
import net.minecraftforge.registries.ForgeRegistries;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** Player-approved industrial plots. Selection never mines a deposit or clears a footprint. */
public final class ColonyWorks {
    private record Placement(CrewOrder work,net.minecraftforge.common.util.BlockSnapshot snapshot) {}
    private static final ThreadLocal<Placement> placing=new ThreadLocal<>();

    static boolean denied(CrewOrder w,net.minecraftforge.common.util.BlockSnapshot before) {
        if (!w.job.contains("Depot"))
            return net.minecraftforge.event.ForgeEventFactory.onBlockPlace(w.hand,before,Direction.UP);
        if (placing.get()!=null) return true;
        placing.set(new Placement(w,before));
        try { return net.minecraftforge.event.ForgeEventFactory.onBlockPlace(w.hand,before,Direction.UP); }
        finally { placing.remove(); }
    }

    /** Called synchronously only by the optional station protection event listener. */
    public static UUID stationBuilder(net.minecraftforge.event.level.BlockEvent.EntityPlaceEvent event) {
        var permit=placing.get();
        if (permit==null || permit.snapshot!=event.getBlockSnapshot() || !permit.snapshot.getReplacedBlock().isAir()) return null;
        var w=permit.work;
        if (event.getEntity()!=w.hand || event.getLevel()!=w.level || !w.job.getBoolean("Active")
                || !w.band.commander.equals(w.hand.commander()) || !w.band.canManage(w.job.getUUID("Issuer"))
                || !w.job.getUUID("Issuer").equals(w.band.commander)
                || !w.hand.blockPosition().closerThan(event.getPos(),5)
                || !w.bag.getItem(0).is(w.level.getBlockState(event.getPos()).getBlock().asItem())) return null;
        return w.band.commander;
    }

    private ColonyWorks() {}
    private record Site(LinePlan plan,BlockPos pos,int score,int ore,boolean power) {}

    static String mark(ServerPlayer player,Band band,CompoundTag base,BlockPos ground) {
        var plots=base.getList("Plots",10);
        if (plots.size()>=8) return "厂址已满，最多 8 处";
        for (var raw:plots) if (PlanetSupply.pos((CompoundTag)raw).equals(ground.above())) return "该厂址已登记";
        var point=new CompoundTag();
        point.putLong("At",ground.above().asLong());
        point.putUUID("Issuer",player.getUUID());
        plots.add(point);
        base.put("Plots",plots);
        BandData.get(player.serverLevel()).setDirty();
        return "基地已登记 厂址 "+plots.size()+" "+ground.above().toShortString()+"，可向四周各延伸两格";
    }

    static String authorize(CompoundTag base,CompoundTag r,ItemStack product,String[] args) {
        if (!base.contains("Plots")) return "请先对准地面用 基地 厂址 授权候选地";
        String name=args[2],tier=args[3].toLowerCase(Locale.ROOT);
        if (name.equals("自动")) {
            String key=ForgeRegistries.ITEMS.getKey(product.getItem()).getPath();
            if (key.contains("wire")) name="拉丝线";
            else if (key.contains("plate")) name="压板线";
            else if (key.endsWith("_block")) name="压缩线";
            else if (key.endsWith("_ingot")) name="粉碎冶炼线";
            else return "无法按样品推断产线，请指定线名";
        }
        try {
            var plan=design(name,tier);
            r.putString("Blueprint",name);
            r.putString("Tier",tier);
            r.putInt("Threshold",Integer.parseInt(args[4]));
            r.putInt("Target",plan.cells().size());
            r.put("Modules",plan.save());
            return null;
        } catch (IllegalArgumentException e) { return e.getMessage(); }
    }

    // Stock is fed and collected by the order owner. Avoid an untracked hopper
    // or auto-output moving the receipt before the production planner sees it.
    private static LinePlan design(String name,String tier) {
        var source=LinePlan.preset(name,tier);
        var cells=new ArrayList<LinePlan.Cell>();
        int offset=name.equals("元件技术线")?-2:-1;
        for (var c:source.cells()) {
            if (c.block()==Blocks.HOPPER || c.block()==Blocks.BARREL) continue;
            cells.add(new LinePlan.Cell(c.pos().offset(offset,0,0),c.block(),c.front(),c.out(),false,c.circuit(),c.links()));
        }
        return new LinePlan(source.name(),List.copyOf(cells));
    }

    private static LinePlan remaining(CompoundTag r) {
        var plan=LinePlan.read(r.getCompound("Modules"));
        return new LinePlan(plan.name(),plan.cells().subList(r.getInt("Placed"),plan.cells().size()));
    }

    static int need(CompoundTag rule,ItemStack sample) {
        int n=0;
        for (var cell:remaining(rule).cells())
            if (sample.is(cell.block().asItem())) n++;
        return n;
    }

    static ServerPlayer issuer(ServerLevel level,UUID id) {
        if (level.getPlayerByUUID(id) instanceof ServerPlayer here) return here;
        return level.getServer().getPlayerList().getPlayer(id);
    }

    private static CompoundTag base(CompoundTag root,CompoundTag r) {
        return root.getCompound("Office").getCompound("Bases").getCompound(r.getCompound("Depot").getString("World"));
    }

    static boolean settle(ServerLevel level,Band band,CompoundTag r,ItemStack material) {
        var depot=PlanetSupply.pos(r.getCompound("Depot"));
        var here=level.getEntitiesOfClass(HandEntity.class,new net.minecraft.world.phys.AABB(depot).inflate(24),
                h->h.isAlive() && band.commander.equals(h.commander()) && band.hands.containsKey(h.getUUID()));
        int crew=here.size();
        var adviser=PlanetNetwork.adviser(level,band,r,depot);
        var board=band.workOrder.getCompound("Responders");
        for (var key:board.getAllKeys()) if (board.hasUUID(key)
                && level.getEntity(board.getUUID(key)) instanceof net.minecraft.world.entity.PathfinderMob m
                && !(m instanceof HandEntity) && m.isAlive() && depot.closerToCenterThan(m.position(),24)
                && band.commander.equals(m.getPersistentData().getCompound(Response.KEY).hasUUID("Team")
                        ?m.getPersistentData().getCompound(Response.KEY).getUUID("Team"):null)) crew++;
        if (crew<r.getInt("Population")) {
            r.putString("Note","到岗 "+crew+"/"+r.getInt("Population")+"，暂缓拓建");return false;
        }
        var issuer=issuer(level,r.getUUID("Issuer"));
        int best=Integer.MAX_VALUE;
        CompoundTag chosen=null;
        for (var raw:base(band.workOrder,r).getList("Plots",10)) {
            var plot=(CompoundTag)raw;
            var at=PlanetSupply.pos(plot);
            if (!band.canManage(plot.getUUID("Issuer")) || !level.hasChunkAt(at)
                    || !CrewSpace.call("depot",level,at,null,band.commander).getBoolean("Gravity")) continue;
            var plan=new CompoundTag();
            if (BaseWorks.validate(level,issuer,band,plan,material,at,r.getString("Design"))!=null) continue;
            int cost=at.distManhattan(depot)*2+(adviser==null?0:adviser.cost(at,"建站"));
            if (cost<best) { chosen=plan;best=cost; }
        }
        if (chosen==null) { r.putString("Note","等待空闲厂址，请核对平地、重力和建材");return false; }
        r.putLong("Center",chosen.getLong("Center"));
        r.putString("Chosen",BlockPos.of(r.getLong("Center")).toShortString());
        if (adviser!=null) r.putString("Planner",adviser.mob().getName().getString());
        return true;
    }

    static boolean ready(ServerLevel level,Band band,CompoundTag r,Container box,int count) {
        var book=band.workOrder;
        var base=base(book,r);
        var product=ItemStack.of(r.getCompound("Sample"));
        int limit=Math.max(PlanetSupply.keep(book,r,product),CrewOrder.reserve(book,"仓库",product));
        int minimum=r.getInt("Threshold");
        for (var raw:book.getCompound("Office").getList("Rules",10)) {
            var other=(CompoundTag)raw;
            if (other.contains("Freight") && other.getCompound("Depot").equals(r.getCompound("Depot"))
                    && CrewOrder.same(product,ItemStack.of(other.getCompound("Sample"))))
                minimum=Math.max(minimum,other.getInt("Forecast"));
        }
        r.putBoolean("Requested",r.getInt("Placed")>0 || count-limit<minimum);
        if (!r.getBoolean("Requested")) { r.putString("Note","现货充足，暂缓扩产"); return false; }
        var player=issuer(level,r.getUUID("Issuer"));
        if (player==null || player.isSpectator()) { r.putString("Note","等待派工人上线核验权限");return false; }
        var plan=LinePlan.read(r.getCompound("Modules"));
        long machines=plan.cells().stream().filter(c->c.links()==0).count();
        if (machines+FactoryFleet.machines(base).size()>FactoryFleet.MACHINES) {
            r.putString("Note","本地机器登记位不足");return false;
        }
        for (var entry:LineOrders.bill(remaining(r)).entrySet()) {
            var part=new ItemStack(entry.getKey());
            int protectedStock=Math.max(PlanetSupply.keep(book,r,part),Math.max(CrewOrder.reserve(book,"仓库",part),
                    CrewOrder.reserve(book,LineOrders.BOX,part)));
            int missing=entry.getValue()-Math.max(0,CrewOrder.count(box,part)-protectedStock);
            if (missing>0) {
                r.putString("Note","缺 "+part.getHoverName().getString()+" ×"+missing+"，等待补货");
                return false;
            }
        }
        if (r.getInt("Placed")>0) return true;
        Site best=null;
        var warehouse=PlanetSupply.pos(r.getCompound("Depot"));
        var adviser=PlanetNetwork.adviser(level,band,r,warehouse);
        if (adviser!=null) r.putString("Planner",adviser.mob().getName().getString());
        for (var raw:base.getList("Plots",10)) {
            var plot=(CompoundTag)raw;
            var origin=PlanetSupply.pos(plot);
            if (!band.canManage(plot.getUUID("Issuer")) || !level.hasChunkAt(origin)
                    || !CrewSpace.call("depot",level,origin,null,band.commander).getBoolean("Gravity")) continue;
            int ore=0;
            for (var p:BlockPos.betweenClosed(origin.offset(-2,-2,-2),origin.offset(2,-1,2)))
                if (level.hasChunkAt(p) && level.getBlockState(p).is(Tags.Blocks.ORES)) ore++;
            int detour=adviser==null?0:adviser.cost(origin,"选址");
            for (var rot:Rotation.values()) {
                var trial=plan.transform(origin,rot);
                if (trial.cells().stream().anyMatch(c->!c.pos().closerThan(warehouse,32))
                        || !LineWork.obstacles(level,band,player,trial).isEmpty()) continue;
                boolean power=false;
                for (var c:trial.cells()) if (c.links()!=0) {
                    for (var side:Direction.values()) {
                        var p=c.pos().relative(side);
                        if (c.links(side) || !level.hasChunkAt(p) || !level.getBlockState(p).hasBlockEntity()) continue;
                        var supply=GTCapabilityHelper.getEnergyContainer(level,p,side.getOpposite());
                        if (supply!=null && supply.outputsEnergy(side.getOpposite()) && supply.getOutputVoltage()>0
                                && FactoryGT.allowed(level,p,band.commander)) power=true;
                    }
                }
                int score=(power?180:0)-detour+Math.min(8,ore)*8-2*warehouse.distManhattan(origin);
                for (var rawRule:book.getCompound("Office").getList("Rules",10)) {
                    var line=(CompoundTag)rawRule;
                    if (line.hasUUID("Port") && r.getCompound("Depot").equals(line.getCompound("Depot"))
                            && CrewOrder.same(product,ItemStack.of(line.getCompound("Sample"))))
                        score-=origin.distManhattan(PlanetSupply.pos(line.getCompound("Destination")));
                }
                if (best==null || score>best.score) best=new Site(trial,origin,score,ore,power);
            }
        }
        if (best==null) { r.putString("Note","厂址受阻、失重或未授权，等待复查");return false; }
        r.put("Layout",best.plan.save());
        r.putString("Chosen",best.pos.toShortString()+" 矿 "+best.ore+(best.power?" 邻近电源":" 需供电"));
        return true;
    }

    static void start(CompoundTag job,CompoundTag rule) {
        job.put("Line",rule.getCompound("Layout").copy());
        job.putInt("Placed",rule.getInt("Placed"));
        job.putString("Stage","施工");
        job.putString("World",rule.getCompound("Depot").getString("World"));
    }

    static void finish(CrewOrder w,CompoundTag rule) {
        var local=base(w.band.workOrder,rule);
        int index=1;
        for (var c:LinePlan.read(w.job.getCompound("Line")).cells()) {
            if (!GridPlan.supports(w.level,c.pos())) continue;
            while (index<=FactoryFleet.MACHINES && local.contains(FactoryFleet.site("机器",index))) index++;
            if (index>FactoryFleet.MACHINES) break;
            var key=FactoryFleet.site("机器",index++);
            CrewOrders.bind(local,key,w.level,c.pos(),c.front());
            local.getCompound(key).putUUID("Issuer",rule.getUUID("Issuer"));
        }
        rule.putBoolean("Done",true);
        rule.putInt("Placed",w.job.getInt("Placed"));
        rule.putString("Note",w.job.getBoolean("PowerDone")?"验收并接电":"已验收并登记，检查外部供电");
    }
}
