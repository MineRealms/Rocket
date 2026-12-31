package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcStoragePath;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.capabilities.Capabilities;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** A depot is an explicit local inventory, never a virtual pool shared across worlds. */
final class PlanetSupply {
    private PlanetSupply() {}
    private static final String HELP="基地 城市 半径 街区上限、市产 线名 电压 下限 线数、市贸 人均 目标上限、开拓 聚落/前哨/平台 到岗人数、移民 留守人数/关、城务、发展、规划、仓库、机器[编号]、应急箱、储液桶[2] [保留量mB/关]、值守站、避难点、采区、采集/采收/生产 下限 目标 [优先级]、厂址、拓建 平台/前哨 到岗人数、扩产 线名 电压 缺货线、联运 开/关、供给 保留 [优先级]、需求 下限 目标 [优先级]、解绑、入库 下限 目标 [优先级]、外运 保留 [优先级]、建设 平台/前哨 [优先级]、状态。管理规则用 工厂 开/关/撤销 编号";
    static String configure(ServerPlayer player, Band band, String[] args) {
        if (args.length<2) return HELP;
        if (args[1].equals("发展") || args[1].equals("规划")) return ColonyGrowth.configure(player,band,args);
        if (args[1].equals("城务")) return ColonyCharter.report(band.workOrder.getCompound("Office"));
        if (args[1].equals("状态")) return FactoryOffice.report(band.workOrder.getCompound("Office"));
        if (args[1].equals("联运")) {
            if (!band.commander.equals(player.getUUID())) return "只有队长能授权使用闲置货船";
            if (args.length!=3 || !Set.of("开","关").contains(args[2])) return HELP;
            var o=band.workOrder.getCompound("Office");
            o.putBoolean("Network",args[2].equals("开"));
            band.workOrder.put("Office",o);
            BandData.get(player.serverLevel()).setDirty();
            return o.getBoolean("Network")?"联运已开，允许匹配队长闲置货船并支付航次消耗":"联运停派，已接货航次结清后解绑";
        }
        if (!(player.pick(6,1,false) instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK)
            return "请对准基地仓库、设备、总线或地基中心";
        return register(player,band,args,hit);
    }

    static String register(ServerPlayer player,Band band,String[] args,BlockHitResult hit) {
        var level=player.serverLevel();
        var at=hit.getBlockPos();
        var issuer=player.getUUID();
        if (!band.canManage(issuer) || !level.hasChunkAt(at) || !level.mayInteract(player,at)
                || !CrewSpace.mayUse(level,at,band.commander)) return "无权登记此位置";
        var book=band.workOrder;
        var o=book.getCompound("Office");
        var sites=o.getCompound("Bases");
        String world=level.dimension().location().toString();
        var base=sites.getCompound(world);
        String op=args[1];
        var rules=o.getList("Rules",10);
        if (args.length==2 && (op.equals("仓库") || op.equals("解绑") || FactoryFleet.machine(op))) {
            if (base.isEmpty() && sites.size()>=16) return "基地已满";
            if (op.equals("解绑")) {
                if (!CrewOrders.samePlace(base.getCompound("仓库"),level,at)) return "请对准本地仓库";
            } else if (op.equals("仓库")) {
                if (!level.getBlockState(at).is(Blocks.BARREL) || store(level,band,at)==null)
                    return "请登记独立、未锁的普通木桶";
            } else {
                if (!base.contains("仓库") || !pos(base.getCompound("仓库")).closerThan(at,32)
                        || !GridPlan.supports(level,at) || !FactoryGT.allowed(level,at,band.commander))
                    return "请先登记仓库，再登记 32 格内获授权的机器";
            }
            if (FactoryFleet.machine(op)) for (var key:base.getAllKeys())
                if (!key.equals(op) && CrewOrders.samePlace(base.getCompound(key),level,at)) return "该设备已登记为 "+key;
            for (var group:BandData.get(level).bands()) {
                if (group==band) continue;
                for (var key:CrewOrders.SITES)
                    if (CrewOrders.samePlace(group.workOrder.getCompound(key),level,at)) return "其他队伍已登记";
                if (claimed(group,level,at)) return "其他基地已登记";
            }
            for (var raw:rules) if (world.equals(((CompoundTag)raw).getCompound("Depot").getString("World")))
                return "请先撤销本地基地规则再更换设备";
            for (var j:FactoryFleet.jobs(book.getCompound("Job"))) if (j.getBoolean("Active")
                    && world.equals(j.getCompound("Depot").getString("World"))) return "本地仍有在执行的工线";
            if (op.equals("解绑")) {
                sites.remove(world);
                BandData.get(level).setDirty();
                return "已解除基地登记 "+world;
            }
            if (op.equals("仓库")) base=new CompoundTag();
            CrewOrders.bind(base,op,level,at,hit.getDirection());
            base.getCompound(op).putUUID("Issuer",issuer);
            sites.put(world,base);
            o.put("Bases",sites);
            book.put("Office",o);
            BandData.get(level).setDirty();
            return "基地已登记 "+world+" "+op+" "+at.toShortString();
        }
        var depot=base.getCompound("仓库");
        if (depot.isEmpty() || !band.canManage(depot.getUUID("Issuer")) || !pos(depot).closerThan(at,32))
            return "请先在本维度 32 格内登记 基地 仓库";
        if (EmergencyDrum.NAMES.contains(op))
            return EmergencyDrum.register(player,band,base,args,at,hit.getDirection());
        if (op.equals("城市")) return pos(depot).equals(at)?CityPlan.enable(player,band,o,depot,args):"请对准开拓仓库";
        boolean industry=op.equals("市产"),trade=op.equals("市贸");
        if (industry || trade) {
            if (!issuer.equals(band.commander) || CityPlan.find(o,depot)==null) return "请由队长先登记 基地 城市";
            if (industry && (!pos(depot).equals(at) || args.length<6 || !args[5].matches("[1-8]")))
                return "请对准仓库，基地 市产 线名 电压 下限 线数(1-8) [优先级]";
            if (trade && (args.length<4 || !amount(args[2]) || !amount(args[3]) || Integer.parseInt(args[2])<1
                    || Integer.parseInt(args[2])>64 || Integer.parseInt(args[2])>Integer.parseInt(args[3])))
                return "请对准收货口，基地 市贸 人均(1-64) 目标上限 [优先级]";
            op=industry?"扩产":"需求";
        }
        if (op.equals("移民")) return ColonyCharter.permit(player,band,base,at,args);
        if (args.length==2 && ColonyCycle.FACILITIES.contains(op)) {
            if (at.equals(pos(depot)) || !band.commander.equals(player.getUUID())) return "请由队长登记独立设备";
            if (op.equals("应急箱")) {
                if (store(level,band,at)==null) return "请指定专用应急木桶";
                for (var group:BandData.get(level).bands()) if (claimed(group,level,at)) return "该位置已登记";
            } else if (op.equals("值守站")) {
                if (!CrewSpace.call("read",level,at,player,band.commander).getBoolean("Known")) return "请对准本队的供氧设备";
            } else if (!Response.safe(level,at.above(),null) || !level.isEmptyBlock(at.above())
                    || !level.isEmptyBlock(at.above(2)) || !level.getBlockState(at).isFaceSturdy(level,at,net.minecraft.core.Direction.UP))
                return "此处不能安全避难";
            CrewOrders.bind(base,op,level,at,hit.getDirection());
            base.getCompound(op).putUUID("Issuer",issuer);
            if (op.equals("值守站")) {
                for (var key:List.of("Checked","Air","Suspended","Watch","Outage","ChargingStation")) base.remove(key);
                ColonyCare.hold(level,band);
            }
            BandData.get(level).setDirty();
            return "基地已登记 "+op+" "+at.toShortString();
        }
        if (op.equals("采区") && args.length==2) {
            CrewOrders.bind(base,"Survey",level,at,hit.getDirection());
            base.getCompound("Survey").putUUID("Issuer",issuer);
            BandData.get(level).setDirty();
            return "基地已登记 采区起点 "+at.toShortString()+"，请对准另一角的矿石登记采集";
        }
        if (op.equals("厂址") && args.length==2) return ColonyWorks.mark(player,band,base,at);
        var sample=player.getMainHandItem().copyWithCount(1);
        if (!WorkshopRecipes.plain(sample)) return "请手持普通、可堆叠的实物样品";
        int priority=industry?6:op.equals("扩产")?5:(Set.of("入库","需求","拓建","开拓").contains(op) || ColonyCycle.MODES.contains(op))?4:3;
        if (args.length<priority || args.length>priority+1 || args.length>priority && !args[priority].matches("[1-9]"))
            return HELP;
        var rule=new CompoundTag();
        rule.putUUID("Id",UUID.randomUUID());
        rule.putUUID("Issuer",issuer);
        rule.putString("Mode",op);
        rule.put("Depot",depot.copy());
        rule.putInt("Rank",args.length>priority?Integer.parseInt(args[priority]):5);
        rule.put("Sample",sample.save(NeoCivilCompat.REGISTRIES));
        CrewOrders.bind(rule,"Destination",level,at,hit.getDirection());
        if (ColonyCycle.MODES.contains(op)) {
            if (!amount(args[2]) || !amount(args[3]) || Integer.parseInt(args[2])<1 || Integer.parseInt(args[2])>Integer.parseInt(args[3]))
                return "请设置 1 至 4096 的下限和目标，目标不小于下限";
            var reason=ColonyCycle.authorize(player,band,base,rule,at);
            if (reason!=null) return reason;
            rule.putInt("Min",Integer.parseInt(args[2]));
            rule.putInt("Target",Integer.parseInt(args[3]));
        } else if (op.equals("拓建") || op.equals("开拓")) {
            if (!args[3].matches("[1-9][0-9]?") || !base.contains("Plots")) return "请先登记厂址，指定到岗人数 1 至 99";
            int costs=BaseWorks.materials(args[2],sample);
            if (costs==0) return "请选择平台、前哨或聚落，手持石砖、铁块等结构材料";
            if (op.equals("开拓")) {
                if (!band.commander.equals(issuer) || !pos(depot).equals(at)) return "请由队长对准本地仓库授权开拓";
                rule.putBoolean("Charter",true);
            }
            rule.putString("Mode","建设");
            rule.putString("Design",args[2]);
            rule.putInt("Population",Integer.parseInt(args[3]));
            rule.putInt("Target",costs);
            op="建设";
        } else if (op.equals("扩产")) {
            if (!amount(args[4]) || Integer.parseInt(args[4])<1) return HELP;
            if (industry) rule.putInt("CityLines",Integer.parseInt(args[5]));
            var reason=ColonyWorks.authorize(base,rule,sample,args);
            if (reason!=null) return reason;
        } else if (op.equals("供给") || op.equals("需求")) {
            boolean sending=op.equals("供给");
            if (!amount(args[2])) return HELP;
            var info=PlanetNetwork.port(level,band,rule,new CompoundTag());
            if (!info.hasUUID("Port") || info.getBoolean("Occupied") || info.getBoolean("Sending")!=sending)
                return "请对准队长持有、未绑定、未封闭的对应货运口，检查样品与筛选";
            rule.putUUID("Port",info.getUUID("Port"));
            if (sending) {
                rule.putInt("Keep",Integer.parseInt(args[2]));
                rule.putString("Note","等待需求");
            } else {
                if (!amount(args[3]) || Integer.parseInt(args[2])>Integer.parseInt(args[3])
                        || Integer.parseInt(args[2])==0 && Integer.parseInt(args[3])!=0) return HELP;
                rule.put("Receipt",new CompoundTag());
                if (trade) {
                    rule.putInt("PerResident",Integer.parseInt(args[2]));
                    rule.putInt("MarketCap",Integer.parseInt(args[3]));
                } else {
                    rule.putInt("Min",Integer.parseInt(args[2]));
                    rule.putInt("Target",Integer.parseInt(args[3]));
                }
                rule.putString("Note","等待调度");
            }
        } else if (op.equals("建设")) {
            var reason=BaseWorks.plan(player,band,rule,sample,at.above(),args[2]);
            if (reason!=null) return reason;
        } else if (op.equals("入库")) {
            if (!amount(args[2]) || !amount(args[3]) || Integer.parseInt(args[2])>Integer.parseInt(args[3])
                    || Integer.parseInt(args[2])==0 && Integer.parseInt(args[3])!=0) return "请用 0 0 按建设需求入库，或设 1 至 4096 的下限和目标";
            var receipt=FactoryOffice.query("factoryReceipt",level,at,band.commander,sample,new CompoundTag());
            if (!receipt.hasUUID("Route")) return "请对准本队已启用的公开收货口，使用航线筛选的物品";
            rule.put("Receipt",receipt);
            rule.putInt("Min",Integer.parseInt(args[2]));
            rule.putInt("Target",Integer.parseInt(args[3]));
        } else if (op.equals("外运")) {
            if (!amount(args[2])) return HELP;
            var route=FactoryOffice.shipping(level,at,band.commander,sample,new CompoundTag());
            if (!route.hasUUID("Route")) return "请对准本队独立发货口，使用航线筛选的物品";
            rule.put("Freight",route);
            rule.putInt("Keep",Integer.parseInt(args[2]));
            rule.putInt("Min",route.getInt("Low"));
            rule.putInt("Target",route.getInt("Target"));
        } else return HELP;
        for (var raw:rules) {
            var other=(CompoundTag)raw;
            if (rule.hasUUID("Port") && other.hasUUID("Port") && rule.getUUID("Port").equals(other.getUUID("Port")))
                return "此总线已登记";
            if (op.equals("扩产") && depot.equals(other.getCompound("Depot")) && other.contains("Blueprint")
                    && !other.getBoolean("Done") && other.getString("Blueprint").equals(rule.getString("Blueprint")))
                return "本地已有同类扩产计划";
            if (op.equals("外运") && other.contains("Freight") && other.getCompound("Freight").getUUID("Route")
                    .equals(rule.getCompound("Freight").getUUID("Route"))) return "该发货口已有规则";
            if (!op.equals(other.getString("Mode")) || !depot.equals(other.getCompound("Depot"))) continue;
            if (rule.getBoolean("Cycle") && CrewOrder.same(sample,NeoCivilCompat.item(other.getCompound("Sample")))
                    && (op.equals("生产") || other.getCompound("Destination").equals(rule.getCompound("Destination"))))
                return "已有相同样品的本地任务";
            if (op.equals("建设") && !other.getBoolean("Done") || op.equals("入库")
                    && CrewOrders.samePlace(other.getCompound("Destination"),level,at)) return "已有同一任务，请先核对基地状态";
        }
        if (rules.size()>=16) return "工厂和基地合计最多 16 条规则";
        if (rule.contains("Seam")) base.remove("Survey");
        if (rule.getBoolean("Charter")) base.putBoolean("Frontier",true);
        rules.add(rule);
        o.put("Rules",rules);
        if (!o.contains("Run")) o.putBoolean("Run",true);
        book.put("Office",o);
        BandData.get(level).setDirty();
        return FactoryOffice.report(o);
    }

    static boolean claimed(Band band,ServerLevel level,BlockPos at) {
        if (!band.workOrder.contains("Office")) return false;
        var office=band.workOrder.getCompound("Office");
        var base=office.getCompound("Bases").getCompound(level.dimension().location().toString());
        if (base.isEmpty()) return false;
        // Collector bindings live on a rule. Revoking the rule also releases its barrel.
        for (var raw:office.getList("Rules",10)) {
            var rule=(CompoundTag)raw;
            if ("采收".equals(rule.getString("Mode")) && CrewOrders.samePlace(rule.getCompound("Destination"),level,at))
                return true;
        }
        for (var k:base.getAllKeys()) if (base.contains(k,10) && base.getCompound(k).contains("At") && !k.equals("Survey") && pos(base.getCompound(k)).equals(at)) return true;
        return false;
    }

    static BlockPos pos(CompoundTag tag) { return BlockPos.of(tag.getLong("At")); }
    private static boolean amount(String s) { return s.matches("[0-9]{1,4}") && Integer.parseInt(s)<=4096; }
    static Container store(ServerLevel level,Band band,BlockPos at) {
        if (!level.hasChunkAt(at) || !level.getBlockState(at).is(Blocks.BARREL) || HandStorage.locked(level,at)
                || HandStorage.streetBin(level,at) || !CrewSpace.mayUse(level,at,band.commander)) return null;
        return HandStorage.forOrder(level,band,at);
    }

    // Local bindings only. The budget and dispatch board stay live, without copying inventories or creating a recursive tag.
    static CompoundTag view(CompoundTag root,CompoundTag job) {
        if (!job.contains("Depot")) return root;
        var local=new CompoundTag();
        String world=job.getCompound("Depot").getString("World");
        var base=root.getCompound("Office").getCompound("Bases").getCompound(world);
        for (var key:base.getAllKeys()) if (base.contains(key,10) && !key.equals("Survey")
                && base.getCompound(key).contains("At")) local.put(key,base.getCompound(key));
        if (job.getBoolean("Cycle")) {
            local.put("交付箱",base.getCompound("仓库"));
            local.put("采收口",job.getCompound("Destination"));
        }
        if (job.contains("Line")) local.put(LineOrders.BOX,base.getCompound("仓库"));
        for (var k:List.of("Office","Job","Keep","KeepPump","Responders","ResponseLog","AirFirst","SafetyHolds"))
            if (root.contains(k)) local.put(k,root.get(k));
        return local;
    }

    static boolean overlaps(CompoundTag r,CompoundTag j) {
        if (j.hasUUID("Rule") && r.getUUID("Id").equals(j.getUUID("Rule"))) return true;
        if (!r.contains("Depot") && !j.contains("Depot")) return r.contains("Tank")
                ?r.getString("Tank").equals(j.getString("Tank"))
                :CrewOrder.same(NeoCivilCompat.item(r.getCompound("Sample")),NeoCivilCompat.item(j.getCompound("Product")));
        if (r.contains("Freight") && j.contains("Freight") &&
                r.getCompound("Freight").getUUID("Route").equals(j.getCompound("Freight").getUUID("Route"))) return true;
        return r.contains("Depot") && r.getCompound("Depot").equals(j.getCompound("Depot"))
                && (r.contains("Blueprint") || j.contains("Line") || CrewOrder.same(NeoCivilCompat.item(r.getCompound("Sample")),NeoCivilCompat.item(j.getCompound("Product"))));
    }

    static boolean safe(ServerLevel level,HandEntity hand) {
        return Response.safe(level,hand.blockPosition(),hand) || CrewSpace.air(hand)>=60;
    }

    private static int demand(Band band,CompoundTag o,CompoundTag r,ItemStack sample) {
        int n=0;
        for(var raw:o.getList("Rules",10)) {
            var build=(CompoundTag)raw;
            if (!build.hasUUID("Issuer") || !band.canManage(build.getUUID("Issuer"))) continue;
            if (build.contains("Blueprint") && !build.getBoolean("Done") && build.getBoolean("Requested")
                    && r.getCompound("Depot").equals(build.getCompound("Depot")))
                n+=ColonyWorks.need(build,sample);
            if (("建设".equals(build.getString("Mode")) || build.hasUUID("City") && build.contains("Cells"))
                    && (build.contains("Center") || build.getBoolean("Charter") || ColonyGrowth.staging(build))
                    && !build.getBoolean("Done")
                    && r.getCompound("Depot").equals(build.getCompound("Depot"))
                    && CrewOrder.same(sample,NeoCivilCompat.item(build.getCompound("Sample"))))
                n+=build.getInt("Target")-build.getInt("Placed");
        }
        return n;
    }

    static int keep(CompoundTag book,CompoundTag job,ItemStack sample) {
        var depot=job.getCompound("Depot");
        if (depot.isEmpty()) return 0;
        int n=0;
        for (var raw:book.getCompound("Office").getList("Rules",10)) {
            var r=(CompoundTag)raw;
            if (depot.equals(r.getCompound("Depot")) && CrewOrder.same(sample,NeoCivilCompat.item(r.getCompound("Sample"))))
                n=Math.max(n,"供给".equals(r.getString("Mode"))?ColonyGrowth.trigger(r,r.getInt("Keep"))
                        :Math.max(r.getInt("Keep"),r.contains("Receipt")?r.getInt("Min"):0));
        }
        return n;
    }

    static boolean ready(ServerLevel level,Band band,CompoundTag rule,long now) {
        var mark=rule.getCompound("Depot");
        if (!level.hasChunkAt(pos(mark))) { rule.putString("Note","等待本地仓库区块");return false; }
        if (!CrewSpace.call("depot",level,pos(mark),null,band.commander).getBoolean("Gravity")
                || !CrewSpace.call("depot",level,pos(rule.getCompound("Destination")),null,band.commander).getBoolean("Gravity")) {
            rule.putString("Note","仓库失重，请给工区防失重装置供电");return false;
        }
        if (ColonyCare.hold(level,band)) { rule.putString("Note","等待本地供氧或火险解除");return false; }
        var box=store(level,band,pos(mark));
        if (box==null || !band.canManage(mark.getUUID("Issuer"))) {
            rule.putString("Note","等待本地仓库上线或授权");
            return false;
        }
        var item=NeoCivilCompat.item(rule.getCompound("Sample"));
        int count=CrewOrder.count(box,item);
        int free=count-Math.max(keep(band.workOrder,rule,item),CrewOrder.reserve(band.workOrder,"仓库",item));
        rule.putInt("Local",count);
        if (rule.getBoolean("Cycle")) {
            if (!ColonyCycle.ready(rule,count,box,item,now)) return false;
            if ("采收".equals(rule.getString("Mode"))) {
                // Inspect only this loaded, registered output. Re-check on arrival.
                var src=store(level,band,pos(rule.getCompound("Destination")));
                if (src==null || CrewOrder.count(src,item)==0) {
                    rule.putString("Note",src==null?"采收口不可用":"等待采矿机输出");
                    return false;
                }
            }
            return true;
        }
        if (rule.hasUUID("City") && (!rule.contains("Cells") || rule.getInt("Residents")==0)) return false;
        if (rule.contains("Population") && !rule.contains("Center") && !ColonyWorks.settle(level,band,rule,item)) return false;
        if (rule.contains("Blueprint")) {
            if (ColonyCharter.waitForTown(band,rule)) return false;
            return ColonyWorks.ready(level,band,rule,box,count);
        }
        if (rule.contains("Receipt")) {
            var reply=receipt(level,band,rule,item);
            int needed=missing(band,rule,item,count);
            rule.putInt("Forecast",needed);
            rule.putInt("Stock",count);
            if (needed<=0) {
                rule.remove("Restocking");
                rule.putString("Note","本地库存充足");
                return false;
            }
            rule.putBoolean("Restocking",true);
            if (reply.getInt("Available")<=0 || HandJobs.capacity(box,item)<1) {
                rule.putString("Note",!reply.hasUUID("Route")?"等待收货口或航线授权":
                        reply.getInt("Available")<=0?"等待到港 "+reply.getString("Status"):"本地仓库已满");
                return false;
            }
            return !volunteer(level,band,rule,box,item,now);
        }
        if (rule.contains("Freight")) {
            if (free<=0 && !view(band.workOrder,rule).contains("机器")) {
                rule.putString("Note","没有可外运余量，检查本地保留量或登记生产机器");
                return false;
            }
            return true;
        }
        rule.putInt("Stock",rule.getInt("Placed"));
        if (free<1) {
            rule.putString("Note","等待建材，库存 "+count);
            return false;
        }
        return true;
    }

    static int missing(Band band,CompoundTag r,ItemStack sample,int stored) {
        var book=band.workOrder;
        int build=demand(band,book.getCompound("Office"),r,sample);
        int floor=Math.max(keep(book,r,sample),CrewOrder.reserve(book,"仓库",sample));
        if (r.contains("PerResident")) {
            var city=CityPlan.find(book.getCompound("Office"),r.getCompound("Depot"));
            int goal=city==null || CityPlan.count(city,CityPlan.MARKET)==0 || CityPlan.count(city,CityPlan.PORT)==0?0:
                    Math.min(r.getInt("MarketCap"),city.getInt("Residents")*r.getInt("PerResident"));
            r.putInt("MarketGoal",goal);
            return Math.max(0,Math.max(floor,goal)+build-stored);
        }
        if (!r.getBoolean("Restocking") && stored>=ColonyGrowth.trigger(r,floor)+build) return 0;
        return Math.max(0,Math.max(floor,r.getInt("Target"))+build-stored);
    }

    private static CompoundTag receipt(ServerLevel level,Band band,CompoundTag rule,ItemStack item) {
        if (!PlanetNetwork.bound(rule) && rule.getInt("DockBalance")>0) {
            var live=PlanetNetwork.port(level,band,rule,new CompoundTag());
            var result=new CompoundTag();
            result.putInt("Available",FreightTerms.remaining(rule,live));
            return result;
        }
        var reply=FactoryOffice.query("factoryReceipt",level,pos(rule.getCompound("Destination")),band.commander,
                item,rule.getCompound("Receipt"));
        if (reply.hasUUID("Route")) rule.putLong("Signed",reply.getLong("Signed"));
        return reply;
    }

    private static int collect(ServerLevel level,Band band,CompoundTag rule,ItemStack sample,Container box) {
        int need=missing(band,rule,sample,CrewOrder.count(box,sample));
        int limit=Math.min(need,Math.min(HandJobs.capacity(box,sample),receipt(level,band,rule,sample).getInt("Available")));
        return Math.min(sample.getMaxStackSize(),limit);
    }

    private static ItemStack extract(ServerLevel level,CompoundTag r,ItemStack sample,int amount) {
        var destination = pos(r.getCompound("Destination"));
        if (amount<=0) return ItemStack.EMPTY;
        var handler=level.getCapability(Capabilities.ItemHandler.BLOCK, destination, null);
        if (handler!=null) for (int i=0;i<handler.getSlots();i++)
            if (CrewOrder.same(handler.getStackInSlot(i),sample)) {
                var cargo=handler.extractItem(i,amount,false);
                if (r.contains("DockBalance")) {
                    int left=r.getInt("DockBalance")-cargo.getCount();
                    if (left>0) r.putInt("DockBalance",left);
                    else r.remove("DockBalance");
                }
                return cargo;
            }
        return ItemStack.EMPTY;
    }

    // A registered resident may unload a public terminal into its neighbouring depot.
    // No private withdrawals, block changes, synthetic inventory or persistent cargo on an alien.
    static boolean volunteer(ServerLevel level,Band band,CompoundTag r,Container box,ItemStack item,long now) {
        var board=band.workOrder.getCompound("Responders");
        var port=pos(r.getCompound("Destination"));
        var at=pos(r.getCompound("Depot"));
        if (board.isEmpty() || port.distManhattan(at)!=1 || at.getY()!=port.getY()) return false;
        // A booked handoff survives intervening factory decisions and a short
        // navigation failure. Only its assignee can complete it before expiry.
        boolean pending=r.hasUUID("Porter");
        boolean expired=pending && now>=r.getLong("WalkEnd");
        if (!pending) r.remove("WalkEnd");
        var candidates=level.getEntitiesOfClass(PathfinderMob.class,new net.minecraft.world.phys.AABB(at).inflate(12),
                m->!(m instanceof HandEntity) && board.hasUUID(m.getStringUUID()) && m.getUUID().equals(board.getUUID(m.getStringUUID())));
        candidates.sort(Comparator.comparingDouble(m->m.distanceToSqr(at.getCenter())));
        for (var m:candidates) {
            if (pending && !r.getUUID("Porter").equals(m.getUUID())) continue;
            var kit=m.getPersistentData().getCompound(Response.KEY);
            boolean own=pending && "到港交接".equals(kit.getString("Task"))
                    && kit.getLong("At")==port.asLong();
            if (!kit.hasUUID("Team") || !kit.getUUID("Team").equals(band.commander) || !kit.hasUUID("Issuer")
                    || !band.canManage(kit.getUUID("Issuer")) || !Response.willing(level,m,band)
                    || Response.onDuty(m) && !own || m.getHealth()<m.getMaxHealth()*.5f || !Response.safe(level,m.blockPosition(),m)
                    || !Response.safe(level,at.above(),m)) continue;
            var eyes=m.getEyePosition();
            if (!port.closerToCenterThan(m.position(),2.75) || !at.closerToCenterThan(m.position(),2.75)
                    || !NpcStoragePath.canReachFrom(level,m,port,eyes) || !NpcStoragePath.canReachFrom(level,m,at,eyes)) {
                if (expired) break;
                var path=NpcStoragePath.approach(level,m,port,at);
                if (path==null || !path.canReach() || !m.getNavigation().moveTo(path,1.0)) continue;
                if (!pending) {
                    r.putUUID("Porter",m.getUUID());
                    r.putLong("WalkEnd",now+160);
                }
                kit.putLong("At",port.asLong());
                kit.putLong("Until",Math.min(now+50,r.getLong("WalkEnd")));
                kit.putString("Task","到港交接");
                r.putLong("After",now+40);
                r.putString("Note",m.getName().getString()+" 前往收货");
                return true;
            }
            var cargo=extract(level,r,item,collect(level,band,r,item,box));
            if (cargo.isEmpty()) break;
            if (own) kit.remove("Until");
            r.remove("Porter");
            int received=cargo.getCount();
            HandJobs.insert(box,cargo);
            if (!cargo.isEmpty()) m.spawnAtLocation(cargo.copy());
            credited(r,received-cargo.getCount(),m.getName().getString());
            r.putLong("Assisted",r.getLong("Assisted")+received-cargo.getCount());
            r.remove("WalkEnd");
            m.getNavigation().stop();
            return true;
        }
        if (pending && !expired) {
            r.putLong("After",now+40);
            r.putString("Note","等待已接单的居民交接");
            return true;
        }
        r.remove("WalkEnd");
        r.remove("Porter");
        return false;
    }

    private static void credited(CompoundTag r,int count,String who) {
        r.putLong("Stored",r.getLong("Stored")+count);
        r.putString("Note",who+" 入库 "+count);
    }

    static boolean advance(CrewOrder w) {
        var r=FactoryOffice.rule(w.book,w.job);
        var depot=w.job.getCompound("Depot");
        if (r.isEmpty() || !w.book.getCompound("仓库").equals(depot) || !w.band.canManage(depot.getUUID("Issuer"))
                || !w.level.dimension().location().toString().equals(depot.getString("World"))) {
            w.pause("基地授权已变化，请检查原订单");return true;
        }
        if (!CrewSpace.call("depot",w.level,w.hand.blockPosition(),null,w.band.commander).getBoolean("Gravity")) {
            w.pause("工区失重，请恢复防失重装置供电");return true;
        }
        if (store(w.level,w.band,pos(depot))==null) { w.pause("基地仓库离线、被锁或未授权");return true; }
        if (!safe(w.level,w.hand)) { w.pause("请先补足宇航服氧气或恢复安全环境");return true; }
        if (ColonyCare.hold(w.level,w.band)) { w.pause("基地停工，等待本地供氧或火险解除");return true; }
        if (w.job.getBoolean("Cycle")) return ColonyCycle.step(w,r);
        if (w.job.contains("Line")) { LineWork.tick(w);return true; }
        if (w.job.contains("Freight")) {
            if (!w.book.contains("机器") && w.stage().equals("巡检")) {
                w.pause("可外运库存用尽，等待补货");
                FactoryOffice.defer(w);
                return true;
            }
            return false;
        }
        if (!r.contains("Receipt")) { BaseWorks.step(w,r);return true; }
        var port=pos(r.getCompound("Destination"));
        if (w.bag.isEmpty()) {
            if (!w.reach("收货口",port)) return true;
            var box=store(w.level,w.band,pos(depot));
            if (box==null) { w.pause("等待基地仓库");return true; }
            int n=collect(w.level,w.band,r,w.product,box);
            var cargo=extract(w.level,r,w.product,n);
            if (cargo.isEmpty()) { finish(w,r,"等待下一轮收货");return true; }
            w.bag.setItem(0,cargo);
            w.stage("基地入库");
        } else {
            if (!CrewOrder.same(w.bag.getItem(0),w.product)) { w.pause("请检查货袋");return true; }
            var box=w.box("仓库");
            if (box==null) return true;
            int moved=w.put(box,0,64);
            credited(r,moved,w.hand.getName().getString());
            if (w.bag.isEmpty()) finish(w,r,r.getString("Note"));
            else w.pause("基地仓库已满，保留货物");
        }
        return true;
    }

    static void finish(CrewOrder w,CompoundTag r,String text) {
        if (!w.bag.isEmpty()) { w.pause("请核对未卸货物");return; }
        r.putString("Note",text);
        r.putLong("After",w.now+40);
        w.job.putBoolean("Active",false);
        w.job.putInt("Need",0);
        w.stage(text);
    }
}
