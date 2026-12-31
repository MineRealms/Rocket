package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.event.EventHooks;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

final class PlanetSupply {
    private static final String HELP="基地 采区/采集/采收/生产 下限 目标/扩产 线名 电压 缺货线/值守站/避难点/应急箱/仓库/解绑/机器/厂址/建设 平台或前哨/开拓 聚落或平台或前哨 到岗人数/移民 留守人数或关/供给或外运 保留/需求或入库 下限 目标/联运 开或关/状态/城务。工厂 开/关/保电 0-90/撤销 编号";
    static final String BAG="BandfolkDepotCargo";
    private PlanetSupply() {}

    static BlockPos pos(CompoundTag mark) { return BlockPos.of(mark.getLong("At")); }
    static CompoundTag base(Band band,ServerLevel level) {
        return band.workOrder.getCompound("Office").getCompound("Bases").getCompound(level.dimension().location().toString());
    }
    static CompoundTag town(CompoundTag office,CompoundTag depot) {
        for (var raw:office.getList("Rules",10)) {
            var rule=(CompoundTag)raw;
            if (rule.getBoolean("Charter") && depot.equals(rule.getCompound("Depot"))) return rule;
        }
        return null;
    }
    static boolean allowed(Band band,CompoundTag rule) {
        var depot=rule.getCompound("Depot");
        return rule.hasUUID("Issuer") && band.canManage(rule.getUUID("Issuer"))
                && depot.hasUUID("Issuer") && band.canManage(depot.getUUID("Issuer"));
    }
    static Container store(ServerLevel level,Band band,BlockPos at) {
        return level.hasChunkAt(at) && level.getBlockState(at).is(Blocks.BARREL)
                && CrewSpace.mayUse(level,at,band.commander) ? CrewOrders.store(level,band,at) : null;
    }
    static boolean assigned(Band band,HandEntity hand) {
        var job=band.workOrder.getCompound("Job");
        var role=job.getCompound("A");
        if (DepotIndustry.worker(band,hand)!=null) return true;
        return hand.getPersistentData().contains(BAG) || job.getBoolean("Active") && role.hasUUID("Worker")
                && hand.getUUID().equals(role.getUUID("Worker"));
    }
    static int population(ServerLevel level,Band band,BlockPos depot) {
        return DepotVolunteers.count(level,band,depot)+level.getEntitiesOfClass(HandEntity.class,new net.minecraft.world.phys.AABB(depot).inflate(24),
                h->h.isAlive() && band.commander.equals(h.commander()) && band.hands.containsKey(h.getUUID())
                        && depot.closerToCenterThan(h.position(),24)).size();
    }
    private static boolean hazard(ServerLevel level,BlockPos at,int radius) {
        var min=at.offset(-radius,0,-radius);
        var max=at.offset(radius,2,radius);
        if (!level.hasChunksAt(min,max)) return true;
        for (var p:BlockPos.betweenClosed(min,max)) {
            var state=level.getBlockState(p);
            if (state.is(net.minecraft.tags.BlockTags.FIRE) || state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) return true;
        }
        return false;
    }
    static boolean hold(ServerLevel level,Band band) {
        var base=base(band,level);
        var town=town(band.workOrder.getCompound("Office"),base.getCompound("仓库"));
        if (DepotCare.hold(level,band,base)) return true;
        if (town==null) return false;
        long now=level.getGameTime();
        if (now>=base.getLong("Inspect")) {
            base.putLong("Inspect",now+40);
            if (hazard(level,pos(base.getCompound("仓库")),2) || town.contains("Center")
                    && hazard(level,BlockPos.of(town.getLong("Center")),3)) base.putLong("RiskUntil",now+300);
        }
        return base.getLong("RiskUntil")>now;
    }
    static boolean amount(String s) { return s.matches("[0-9]{1,4}") && Integer.parseInt(s)<=4096; }

    static String command(ServerPlayer player,Band band,String[] args) {
        var level=player.serverLevel();
        var office=band.workOrder.getCompound("Office");
        var rules=office.getList("Rules",10);
        if (args.length<2) return HELP;
        String op=args[1];
        if (op.equals("状态") || op.equals("城务")) {
            var report=new StringBuilder(office.getBoolean("Run")?"工厂开":"工厂关");
            report.append(office.getBoolean("Network")?" 联运开":" 联运关");
            report.append(" 保电 ").append(office.getInt("Floor")).append("%");
            for (int i=0;i<rules.size();i++) {
                var r=rules.getCompound(i);
                report.append("\n").append(i+1).append(" ").append(r.getCompound("Depot").getString("World"))
                        .append(" ").append(r.getString("Mode")).append(" ").append(r.getString("Note"))
                        .append(" 签收 ").append(r.getLong("Signed")).append(" 入库 ").append(r.getInt("Imported"));
                if (r.getString("Mode").equals("建设")) {
                    var destination=PlanetNetwork.world(level,r.getCompound("Depot"));
                    int people=destination==null?0:population(destination,band,pos(r.getCompound("Depot")));
                    report.append(" 建设 ").append(r.getInt("Placed")).append("/").append(r.getInt("Target"))
                            .append(" 到岗 ").append(people).append("/").append(r.getInt("Population"))
                            .append(" 迁入 ").append(r.getInt("Moved")).append(" ").append(r.getString("Transit"));
                    if (r.contains("Center")) report.append(" 选址 ").append(BlockPos.of(r.getLong("Center")).toShortString());
                    if (destination!=null && hold(destination,band)) report.append(" 暂停施工，等待安全复核");
                }
            }
            DepotCare.report(office,report);
            return report.toString();
        }
        if (args[0].equals("工厂") || op.equals("联运")) {
            if (op.equals("保电")) {
                if (!band.canManage(player.getUUID()) || args.length!=3 || !amount(args[2])
                        || Integer.parseInt(args[2])>90) return HELP;
                office.putInt("Floor",Integer.parseInt(args[2]));
                band.workOrder.put("Office",office);
                BandData.get(level).setDirty();
                return "基地自动生产保电 "+office.getInt("Floor")+"%，优先级 9 及已投料批次除外";
            }
            boolean network=op.equals("联运");
            if (network && !band.commander.equals(player.getUUID())) return "只有队长能授权使用货船";
            if (!network && op.equals("撤销") && args.length==3 && amount(args[2])) {
                int index=Integer.parseInt(args[2])-1;
                if (index<0 || index>=rules.size()) return HELP;
                var rule=rules.getCompound(index);
                var job=band.workOrder.getCompound("Job");
                if (rule.getCompound("Job").getBoolean("Active")) return "请等待本地生产结清";
                if (rule.contains("Freight") && rule.getString("Mode").equals("供给")
                        || rule.getCompound("Receipt").hasUUID("Ship") || rule.contains("Passengers")
                        || rule.hasUUID("Worker") || job.getBoolean("Active") && job.hasUUID("BaseRule")
                        && rule.getUUID("Id").equals(job.getUUID("BaseRule"))) return "请等待航次、迁入或搬运结束";
                rules.remove(index);
                BandData.get(level).setDirty();
                return "已撤销";
            }
            if (args.length!=(network?3:2) || !Set.of("开","关").contains(args[args.length-1])) return HELP;
            office.putBoolean(network?"Network":"Run",args[args.length-1].equals("开"));
            band.workOrder.put("Office",office);
            BandData.get(level).setDirty();
            return (network?"联运":"工厂")+args[args.length-1];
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
        var office=band.workOrder.getCompound("Office");
        var sites=office.getCompound("Bases");
        String world=level.dimension().location().toString();
        var base=sites.getCompound(world);
        var depot=base.getCompound("仓库");
        var rules=office.getList("Rules",10);
        String op=args[1];
        if (op.equals("仓库") || op.equals("解绑")) {
            if (base.isEmpty() && sites.size()>=16) return "基地已满";
            for (var raw:rules) if (depot.equals(((CompoundTag)raw).getCompound("Depot"))) return "请先撤销本地基地规则";
            if (op.equals("解绑")) {
                if (depot.isEmpty() || !at.equals(pos(depot))) return "请对准本地仓库";
                sites.remove(world);
            } else {
                if (store(level,band,at)==null) return "请登记独立、未锁的普通木桶";
                if (claimed(level,at)) return "同一位置已有登记";

                base=new CompoundTag();
                CrewOrders.bind(base,op,level,at,hit.getDirection());
                base.getCompound(op).putUUID("Issuer",issuer);
                sites.put(world,base);
            }
            office.put("Bases",sites);
            band.workOrder.put("Office",office);
        } else {
            if (depot.isEmpty() || !band.canManage(depot.getUUID("Issuer")) || !pos(depot).closerThan(at,32))
                return "请先在本维度 32 格内登记 基地 仓库";
            if (op.equals("采区") && args.length==2) {
                CrewOrders.bind(base,"Survey",level,at,hit.getDirection());
                base.getCompound("Survey").putUUID("Issuer",issuer);
            } else if (DepotCare.FACILITIES.contains(op) && args.length==2) {
                var error=DepotCare.register(player,band,base,op,hit);
                if (error!=null) return error;
            } else if (op.equals("移民")) {
                if (!issuer.equals(band.commander) || !at.equals(pos(depot)) || args.length!=3 || !args[2].matches("关|[1-9][0-9]?"))
                    return "请由队长对准仓库，基地 移民 留守人数或关";
                if (args[2].equals("关")) base.remove("Stay");
                else base.putInt("Stay",Integer.parseInt(args[2]));
            } else if (op.equals("厂址")) {
                var plots=base.getList("Plots",10);
                if (plots.size()>=8 || !level.getBlockState(at).isFaceSturdy(level,at,Direction.UP)) return "需平整地基，最多八处";
                for (var raw:plots) if (pos((CompoundTag)raw).equals(at)) return "厂址已登记";
                var plot=new CompoundTag();
                plot.putLong("At",at.asLong());
                plot.putUUID("Issuer",issuer);
                plots.add(plot);
                base.put("Plots",plots);
            } else if (CrewOrders.MACHINES.contains(op)) {
                if (claimed(level,at)) return "同一位置已有登记";
                if (band.workOrder.getCompound("Job").getBoolean("Active")) return "请先结束当前生产工单";
                if (!CrewOrders.gt() || FactoryGT.machine(level,at,band.commander)==null) return "需获授权的格雷机器";
                CrewOrders.bind(base,op,level,at,hit.getDirection());
                base.getCompound(op).putUUID("Issuer",issuer);
            } else {
                String error=rule(player,band,args,office,base,hit);
                if (error!=null) return error;
            }
        }
        BandData.get(level).setDirty();
        return "基地已登记 "+world+" "+op+" "+at.toShortString();
    }

    static boolean claimed(ServerLevel level,BlockPos at) {
        for (var group:BandData.get(level).bands()) {
            var base=base(group,level);
            for (var name:base.getAllKeys()) {
                var mark=base.getCompound(name);
                if (mark.contains("At") && pos(mark).equals(at)) return true;
            }
            for (var key:CrewOrders.SITES) {
                var mark=group.workOrder.getCompound(key);
                if (mark.contains("At") && pos(mark).equals(at)
                        && mark.getString("World").equals(level.dimension().location().toString())) return true;
            }
        }
        return false;
    }

    private static String rule(ServerPlayer player,Band band,String[] args,CompoundTag office,CompoundTag base,BlockHitResult hit) {
        var level=player.serverLevel();
        var depot=base.getCompound("仓库");
        var rules=office.getList("Rules",10);
        if (rules.size()>=16) return "基地最多 16 条规则";
        String op=args[1];
        int priority=op.equals("扩产")?5:Set.of("开拓","拓建","需求","入库","采集","采收","生产").contains(op)?4:3;
        if (args.length<priority || args.length>priority+1 || args.length>priority && !args[priority].matches("[1-9]")) return HELP;
        var sample=player.getMainHandItem().copyWithCount(1);
        if (sample.isEmpty() || !sample.isStackable() || !sample.getComponentsPatch().isEmpty()) return "请手持普通可堆叠样品";
        var rule=new CompoundTag();
        rule.putUUID("Id",UUID.randomUUID());
        rule.putUUID("Issuer",player.getUUID());
        rule.put("Depot",depot.copy());
        rule.put("Sample",sample.save(level.registryAccess()));
        rule.putInt("Rank",args.length>priority?Integer.parseInt(args[priority]):5);
        var at=hit.getBlockPos();
        CrewOrders.bind(rule,"Destination",level,at,hit.getDirection());
        rule.putString("Mode",op);
        if (DepotIndustry.MODES.contains(op)) {
            String error=DepotIndustry.authorize(player,band,base,rule,at,sample,args);
            if (error!=null) return error;
        } else if (op.equals("开拓") || op.equals("拓建")) {
            int cost=BaseWorks.materials(args[2],sample);
            if (cost==0 || !args[3].matches("[1-9][0-9]?") || !base.contains("Plots")) return "请登记厂址、图纸、结构材料和到岗人数";
            if (op.equals("开拓") && (!band.commander.equals(player.getUUID()) || !pos(depot).equals(at))) return "请由队长对准仓库";
            rule.putBoolean("Charter",op.equals("开拓"));
            rule.putInt("Population",Integer.parseInt(args[3]));
            rule.putInt("Target",cost);
            rule.putString("Design",args[2]);
            op="建设";
        } else if (op.equals("建设")) {
            String error=BaseWorks.plan(player,band,rule,sample,at.above(),args[2]);
            if (error!=null) return error;
        } else if (Set.of("供给","需求","外运","入库").contains(op)) {
            boolean sending=op.equals("供给") || op.equals("外运");
            if (!amount(args[2])) return HELP;
            if (sending) rule.putInt("Keep",Integer.parseInt(args[2]));
            else {
                if (!amount(args[3]) || Integer.parseInt(args[2])>Integer.parseInt(args[3])
                        || args[2].equals("0") && !args[3].equals("0")) return HELP;
                rule.putInt("Min",Integer.parseInt(args[2]));
                rule.putInt("Target",Integer.parseInt(args[3]));
            }
            if (op.equals("供给") || op.equals("需求")) {
                var state=PlanetNetwork.port(level,band,rule,new CompoundTag());
                if (!state.hasUUID("Port") || state.getBoolean("Occupied") || state.getBoolean("Sending")!=sending)
                    return "请对准队长持有的未绑定公开货运口，检查样品和筛选";
                rule.putUUID("Port",state.getUUID("Port"));
            } else {
                var state=CrewSpace.freight(sending?"factoryRoute":"factoryReceipt",level,at,band.commander,sample,new CompoundTag());
                if (!state.hasUUID("Route")) return "请对准本队已启用的独立货运口";
                rule.put(sending?"Freight":"Receipt",state);
                rule.putUUID("Port",state.getUUID(sending?"Sender":"Route"));
            }
        } else return HELP;
        for (var raw:rules) {
            var other=(CompoundTag)raw;
            if (rule.hasUUID("Port") && other.hasUUID("Port") && rule.getUUID("Port").equals(other.getUUID("Port")))
                return "此总线已登记";
            if (op.equals("扩产") && !other.getBoolean("Done") && depot.equals(other.getCompound("Depot"))
                    && rule.getString("Blueprint").equals(other.getString("Blueprint"))) return "已有同类扩产任务";
            if (op.equals("建设") && depot.equals(other.getCompound("Depot")) && "建设".equals(other.getString("Mode"))
                    && (!other.getBoolean("Done") || other.getBoolean("Charter") && rule.getBoolean("Charter")))
                return "已有建设任务，请先核对基地状态";
        }
        rule.putString("Mode",op);
        if (op.equals("采集")) base.remove("Survey");
        rules.add(rule);
        office.put("Rules",rules);
        if (!office.contains("Run")) office.putBoolean("Run",true);
        return null;
    }

    static int keep(ServerLevel level,Band band,ItemStack item) {
        int keep=0;
        var depot=base(band,level).getCompound("仓库");
        for (var raw:band.workOrder.getCompound("Office").getList("Rules",10)) {
            var other=(CompoundTag)raw;
            if (depot.equals(other.getCompound("Depot")) && allowed(band,other)
                    && !DepotIndustry.MODES.contains(other.getString("Mode"))
                    && FactoryLine.same(item,CrewOrders.stack(level,other,"Sample")))
                keep=Math.max(keep,Math.max(other.getInt("Min"),other.getInt("Keep")));
        }
        return keep;
    }

    static boolean authorizedJob(ServerLevel level,Band band,CompoundTag job) {
        var office=band.workOrder.getCompound("Office");
        for (var raw:office.getList("Rules",10)) {
            var rule=(CompoundTag)raw;
            if (rule.getUUID("Id").equals(job.getUUID("BaseRule"))) {
                return allowed(band,rule) && rule.getCompound("Depot").equals(base(band,level).getCompound("仓库"))
                        && (job.getBoolean("Cancel") || office.getBoolean("Run") && !hold(level,band)
                        && (!rule.getString("Mode").equals("供给") || office.getBoolean("Network")));
            }
        }
        return false;
    }

    static boolean produce(ServerLevel level,HandEntity hand,Band band,CompoundTag rule,ItemStack item,int target) {
        var book=band.workOrder;
        if (target<=0 || !CrewOrders.gt() || rule.getCompound("Job").getBoolean("Active")
                || !base(band,level).contains("机器") || rule.getLong("Retry")>level.getGameTime()) return false;
        var spec=new CompoundTag();
        spec.putUUID("Issuer",rule.getUUID("Issuer"));
        spec.putString("World",level.dimension().location().toString());
        spec.putUUID("BaseRule",rule.getUUID("Id"));
        spec.putInt("Rank",rule.getInt("Rank"));
        spec.put("Product",item.save(level.registryAccess()));
        spec.putInt("Target",Math.min(4096,target));
        spec.putInt("Limit",256);
        for (var raw:book.getCompound("Office").getList("Rules",10)) {
            var other=(CompoundTag)raw;
            if (other.getCompound("Job").getBoolean("Active") && rule.getCompound("Depot").equals(other.getCompound("Depot"))
                    && FactoryLine.same(item,CrewOrders.stack(level,other,"Sample"))) return false;
        }
        rule.put("Job",CrewOrders.newJob(band,spec,hand.getUUID()));
        rule.putString("Note","等待格雷生产");
        rule.putLong("Retry",level.getGameTime()+100);
        return true;
    }

    static int missing(ServerLevel level,Band band,CompoundTag rule,ItemStack item,Container local) {
        int stock=FactoryLine.count(local,item);
        int build=0;
        for (var raw:band.workOrder.getCompound("Office").getList("Rules",10)) {
            var other=(CompoundTag)raw;
            if (!rule.getCompound("Depot").equals(other.getCompound("Depot")) || !"建设".equals(other.getString("Mode"))
                    || !allowed(band,other) || !FactoryLine.same(item,CrewOrders.stack(level,other,"Sample"))) continue;
            build+=Math.max(0,other.getInt("Target")-other.getInt("Placed"));
            if (other.hasUUID("Worker") && level.getEntity(other.getUUID("Worker")) instanceof HandEntity worker) {
                var bag=worker.getPersistentData().getCompound(BAG);
                if (bag.hasUUID("Id") && other.getUUID("Id").equals(bag.getUUID("Id"))) {
                    var cargo=CrewOrders.stack(level,bag,"Item");
                    if (FactoryLine.same(item,cargo)) stock+=cargo.getCount();
                }
            }
        }
        if (stock>=build+rule.getInt("Min")) return 0;
        return build+rule.getInt("Target")-stock;
    }

    static boolean tick(ServerLevel level,HandEntity hand,Band band) {
        var office=band.workOrder.getCompound("Office");
        var depot=base(band,level).getCompound("仓库");
        if (depot.isEmpty() || !FactoryLine.fit(hand) || !EventHooks.canEntityGrief(level,hand)) return false;
        if (DepotCare.respond(level,band,hand)) return true;
        if (!CrewSpace.safe(level,hand.blockPosition(),hand)) return false;
        var job=DepotIndustry.worker(band,hand);
        if (job!=null) return FactoryLine.run(level,hand,band,job);
        var rules=office.getList("Rules",10);
        var bag=hand.getPersistentData().getCompound(BAG);
        if (!bag.isEmpty()) {
            for (var raw:rules) {
                var rule=(CompoundTag)raw;
                if (!bag.getUUID("Id").equals(rule.getUUID("Id")) || !depot.equals(rule.getCompound("Depot"))) continue;
                var local=store(level,band,pos(depot));
                if (local!=null && allowed(band,rule))
                    deliver(level,hand,band,rule,local,bag,office.getBoolean("Run") && !hold(level,band));
                return true;
            }
            return true;
        }
        if (!office.getBoolean("Run") || assigned(band,hand) || hold(level,band)
                || !pos(depot).closerToCenterThan(hand.position(),32)) return false;
        var local=store(level,band,pos(depot));
        if (local==null) return false;
        var tasks=new ArrayList<CompoundTag>();
        for (var raw:rules) {
            var rule=(CompoundTag)raw;
            if (depot.equals(rule.getCompound("Depot")) && allowed(band,rule) && !rule.getBoolean("Done")
                    && !rule.hasUUID("Worker") && !rule.getCompound("Job").getBoolean("Active")
                    && rule.getLong("After")<=level.getGameTime()) tasks.add(rule);
        }
        tasks.sort(Comparator.comparingInt((CompoundTag r)->r.getInt("Rank")).reversed());
        if (DepotIndustry.busy(rules)>=8) return false;
        for (var rule:tasks) {
            if (!start(level,hand,band,rule,local)) continue;
            BandData.get(level).setDirty();
            return true;
        }
        return false;
    }

    private static boolean start(ServerLevel level,HandEntity hand,Band band,CompoundTag rule,Container local) {
        String mode=rule.getString("Mode");
        if (Set.of("供给","需求").contains(mode) && !band.workOrder.getCompound("Office").getBoolean("Network")) return false;
        var item=CrewOrders.stack(level,rule,"Sample");
        var home=pos(rule.getCompound("Depot"));
        var dock=pos(rule.getCompound("Destination"));
        boolean inbound=mode.equals("入库") || mode.equals("需求");
        int amount;
        if (DepotIndustry.MODES.contains(mode)) return DepotIndustry.start(level,hand,band,rule,local,item);
        if (mode.equals("建设")) {
            if (!rule.contains("Center")) {
                var plots=base(band,level).getList("Plots",10);
                for (var raw:plots) {
                    var plot=(CompoundTag)raw;
                    if (!band.canManage(plot.getUUID("Issuer"))) continue;
                    if (BaseWorks.validate(level,null,band,rule,item,pos(plot).above(),rule.getString("Design"))==null) break;
                }
                if (!rule.contains("Center")) {rule.putString("Note","等待合格厂址");return false;}
            }
            if (population(level,band,home)<rule.getInt("Population")) {rule.putString("Note","等待到岗");return false;}
            amount=rule.getInt("Target")-rule.getInt("Placed");
        } else {
            var state=quote(level,band,rule,item);
            if (inbound) {
                amount=Math.min(missing(level,band,rule,item,local),state.getInt("Available"));
                amount=Math.min(amount,HandJobs.capacity(local,item));
                rule.putLong("Signed",state.getLong("Signed"));
            } else {
                if (rule.getBoolean("Hold") || !state.getBoolean("Ready")) return false;
                amount=state.getInt("Need");
            }
        }
        if (!inbound) {
            int keep=keep(level,band,item);
            int stock=FactoryLine.count(local,item);
            if (amount>0 && stock<=keep && produce(level,hand,band,rule,item,amount+keep)) return true;
            amount=Math.min(amount,stock-keep);
        }
        if (amount<=0 || inbound && rule.getLong("WalkEnd")>level.getGameTime()) return false;
        var source=inbound?dock:home;
        if (!CrewSpace.safe(level,source,hand) || !CrewSpace.mayUse(level,source,band.commander)) return false;
        if (!HandStorage.inReach(level,hand,source)) {hand.walkTo(source,1.05);return true;}
        var taken=ItemStack.EMPTY;
        if (inbound) {
            var inventory=port(level,rule);
            if (inventory==null) return false;
            for (int i=0;i<inventory.getSlots();i++) {
                if (!FactoryLine.same(item,inventory.getStackInSlot(i))) continue;
                taken=inventory.extractItem(i,amount,false);
                if (!taken.isEmpty()) break;
            }
        } else {
            for (int i=0;i<local.getContainerSize();i++) {
                if (!FactoryLine.same(item,local.getItem(i))) continue;
                taken=local.removeItem(i,amount);
                if (!taken.isEmpty()) {local.setChanged();break;}
            }
        }
        if (taken.isEmpty()) return false;
        var bag=new CompoundTag();
        bag.putUUID("Id",rule.getUUID("Id"));
        bag.put("Item",taken.save(level.registryAccess()));
        hand.getPersistentData().put(BAG,bag);
        rule.putUUID("Worker",hand.getUUID());
        return true;
    }

    static CompoundTag quote(ServerLevel level,Band band,CompoundTag rule,ItemStack item) {
        boolean sending=rule.contains("Freight");
        var binding=rule.getCompound(sending?"Freight":"Receipt");
        if (!binding.hasUUID("Route")) return new CompoundTag();
        var state=CrewSpace.freight(sending?"factoryRoute":"factoryReceipt",level,pos(rule.getCompound("Destination")),
                band.commander,item,binding);
        if (!state.hasUUID("Route") || !binding.getUUID("Route").equals(state.getUUID("Route"))) return new CompoundTag();
        return state;
    }

    static net.neoforged.neoforge.items.IItemHandler port(ServerLevel level,CompoundTag rule) {
        var mark=rule.getCompound("Destination");
        return level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK,pos(mark),
                Direction.from3DDataValue(mark.getInt("Face")));
    }

    private static void deliver(ServerLevel level,HandEntity hand,Band band,CompoundTag rule,Container local,CompoundTag bag,boolean run) {
        var item=CrewOrders.stack(level,bag,"Item");
        String mode=rule.getString("Mode");
        boolean inbound=mode.equals("需求") || mode.equals("入库") || mode.equals("采收");
        boolean build=mode.equals("建设");
        var home=pos(rule.getCompound("Depot"));
        var target=pos(rule.getCompound("Destination"));
        if (mode.equals("扩产")) {
            if (run && !bag.getBoolean("Return") && CrewOrders.gt() && DepotExpansion.place(level,hand,band,rule,item)) {
                save(level,hand,band,rule,bag,item);
                return;
            }
            bag.putBoolean("Return",true);
            rule.putLong("After",level.getGameTime()+300);
        }
        if (mode.equals("采集")) {
            DepotIndustry.mine(level,hand,band,rule,local,bag,run);
            return;
        }
        if (build && run && !bag.getBoolean("Return") && !rule.getBoolean("Done")
                && population(level,band,home)>=rule.getInt("Population")) {
            if (place(level,hand,band,rule,item)) {
                save(level,hand,band,rule,bag,item);
                return;
            }
            rule.putLong("After",level.getGameTime()+300);
        }
        var state=build || inbound ? new CompoundTag() : quote(level,band,rule,item);
        if (!inbound && (build || !run || rule.getBoolean("Hold") || !state.getBoolean("Ready")
                || mode.equals("供给") && !band.workOrder.getCompound("Office").getBoolean("Network"))) {
            bag.putBoolean("Return",true);
        }
        boolean returning=bag.getBoolean("Return");
        var at=inbound || returning?home:target;
        if (!CrewSpace.safe(level,at,hand) || !CrewSpace.mayUse(level,at,band.commander)) return;
        if (!HandStorage.inReach(level,hand,at)) {hand.walkTo(at,1.05);return;}
        int before=item.getCount();
        if (inbound || returning) {
            HandJobs.insert(local,item);
            local.setChanged();
            if (inbound) rule.putInt("Imported",rule.getInt("Imported")+before-item.getCount());
        } else {
            var inventory=port(level,rule);
            if (inventory==null) return;
            int count=Math.min(item.getCount(),state.getInt("Need"));
            var rest=net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(inventory,item.copyWithCount(count),false);
            item.shrink(count-rest.getCount());
            if (item.getCount()==before) bag.putBoolean("Return",true);
        }
        save(level,hand,band,rule,bag,item);
    }

    private static boolean place(ServerLevel level,HandEntity hand,Band band,CompoundTag rule,ItemStack item) {
        int index=rule.getInt("Placed");
        var cells=BaseWorks.cells(rule.getString("Design"));
        var at=BlockPos.of(rule.getLong("Center")).offset(cells.get(index));
        var block=net.minecraft.world.level.block.Block.byItem(item.getItem()).defaultBlockState();
        if (!level.hasChunkAt(at) || !level.isEmptyBlock(at) || !level.getFluidState(at).isEmpty()
                || !level.getWorldBorder().isWithinBounds(at) || VillageTerritories.at(level,at)!=null
                || !CrewSpace.mayUse(level,at,band.commander) || !CrewSpace.safe(level,at,hand)
                || !level.getBlockState(at.below()).isFaceSturdy(level,at.below(),Direction.UP)) return false;
        if (!at.closerToCenterThan(hand.getEyePosition(),4.5)
                || level.clip(new net.minecraft.world.level.ClipContext(hand.getEyePosition(),at.getCenter(),
                net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,hand)).getType()!=HitResult.Type.MISS) {
            for (var dir:Direction.Plane.HORIZONTAL) {
                var step=at.relative(dir).atY(BlockPos.of(rule.getLong("Center")).getY());
                if (!hand.brain.follow.safeLanding(level,step) || !CrewSpace.safe(level,step,hand)) continue;
                if (hand.walkTo(step,1.05)) return true;
            }
            return false;
        }
        if (!level.isUnobstructed(block,at,net.minecraft.world.phys.shapes.CollisionContext.empty())) {
            for (var dir:Direction.Plane.HORIZONTAL) {
                var exit=at.relative(dir,2).atY(BlockPos.of(rule.getLong("Center")).getY());
                if (hand.brain.follow.safeLanding(level,exit) && CrewSpace.safe(level,exit,hand)
                        && hand.walkTo(exit,1.05)) return true;
            }
            return false;
        }
        var snapshot=net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(),level,at);
        if (!level.setBlockAndUpdate(at,block)) return false;
        if (EventHooks.onBlockPlace(hand,snapshot,Direction.UP)) {
            snapshot.restore();
            return false;
        }
        item.shrink(1);
        rule.putInt("Placed",index+1);
        rule.putBoolean("Done",index+1==cells.size());
        return true;
    }

    static void save(ServerLevel level,HandEntity hand,Band band,CompoundTag rule,CompoundTag bag,ItemStack item) {
        if (item.isEmpty()) {
            hand.getPersistentData().remove(BAG);
            rule.remove("Worker");
        } else bag.put("Item",item.save(level.registryAccess()));
        BandData.get(level).setDirty();
    }

    static void release(ServerLevel level,HandEntity hand) {
        var bag=hand.getPersistentData().getCompound(BAG);
        if (bag.isEmpty()) return;
        hand.getPersistentData().remove(BAG);
        var item=CrewOrders.stack(level,bag,"Item");
        if (!item.isEmpty()) hand.spawnAtLocation(item);
        for (var raw:bag.getList("Drops",10)) {
            var drop=CrewOrders.stack(level,(CompoundTag)raw,"Item");
            if (!drop.isEmpty()) hand.spawnAtLocation(drop);
        }
        var band=BandData.get(level).owned(hand.commander());
        if (band!=null) for (var raw:band.workOrder.getCompound("Office").getList("Rules",10)) {
            var rule=(CompoundTag)raw;
            if (bag.getUUID("Id").equals(rule.getUUID("Id"))) rule.remove("Worker");
        }
        BandData.get(level).setDirty();
    }
}
