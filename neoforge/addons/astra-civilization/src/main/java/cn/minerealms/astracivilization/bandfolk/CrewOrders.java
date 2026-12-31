package cn.minerealms.astracivilization.bandfolk;

import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.*;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

final class CrewOrders {
    static final List<String> SOURCES=List.of("原料箱","仓库","仓库2","仓库3");
    static final List<String> MACHINES=java.util.stream.IntStream.rangeClosed(1,32)
            .mapToObj(i->i==1?"机器":"机器"+i).toList();
    static final List<String> SITES;
    static {
        var list=new ArrayList<>(SOURCES);
        list.addAll(MACHINES);
        list.add("交付箱");
        list.add("成品仓");
        SITES=List.copyOf(list);
    }
    static final String BAG="BandfolkIndustrial";
    private CrewOrders() {}

    static boolean gt() { return ModList.get().isLoaded("gtceu"); }

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("ia").then(Commands.literal("crew")
            .executes(c->{ c.getSource().sendSuccess(()->CrewText.tr("orders.neo_help"),false);return 1; })
            .then(Commands.argument("instruction",StringArgumentType.greedyString()).executes(c->{
                var p=c.getSource().getPlayerOrException();
                var instruction=StringArgumentType.getString(c,"instruction").strip();
                if (instruction.equals("人生") || instruction.equals("思考")) {
                    p.sendSystemMessage(CrewText.report(life(p)));
                    return 1;
                }
                var b=BandData.get(p.serverLevel()).managed(p.getUUID(),null);
                Component result=b==null?CrewText.tr("orders.no_crew"):
                        command(p,b,StringArgumentType.getString(c,"instruction").strip().split("\\s+"));
                p.sendSystemMessage(result);
                return 1;
            }))));
    }

    static void refresh(net.neoforged.neoforge.event.OnDatapackSyncEvent event) {
        if (event.getPlayer()==null && gt()) FactoryGT.clear();
    }

    private static String life(ServerPlayer p) {
        var eye=p.getEyePosition();
        var end=eye.add(p.getViewVector(1).scale(6));
        var seen=p.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.Mob.class,p.getBoundingBox().inflate(6),
                mob->mob.isAlive() && mob.getBoundingBox().inflate(.15).clip(eye,end).isPresent() && p.hasLineOfSight(mob)
                && (mob instanceof HandEntity || Set.of("bandfolk","immersiveastra").contains(
                        net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getNamespace())))
                .stream().min(Comparator.comparingDouble(m->p.distanceToSqr(m))).orElse(null);
        return seen==null?"请对准附近的伙计或外星居民":cn.minerealms.astracivilization.storage.NpcLifeMap.describe(seen);
    }

    static void bind(CompoundTag book,String key,ServerLevel level,BlockPos pos,Direction face) {
        var mark=new CompoundTag();
        mark.putString("World",level.dimension().location().toString());
        mark.putLong("At",pos.asLong());
        mark.putInt("Face",face.get3DDataValue());
        book.put(key,mark);
    }

    static BlockPos site(ServerLevel level,BandData.Band team,String key) {
        return site(level,team,station(team,key));
    }

    static BlockPos site(ServerLevel level,BandData.Band team,CompoundTag mark) {
        if (!mark.hasUUID("Issuer") || !team.canManage(mark.getUUID("Issuer")) || !mark.contains("At")
                || !mark.getString("World").equals(level.dimension().location().toString())) return null;
        var at=BlockPos.of(mark.getLong("At"));
        return level.hasChunkAt(at)?at:null;
    }

    static CompoundTag station(BandData.Band team,String key) {
        return station(team,key,team.workOrder.getCompound("Job"));
    }

    static CompoundTag station(BandData.Band team,String key,CompoundTag job) {
        if (job.getBoolean("Active") && job.hasUUID("BaseRule")) {
            var base=team.workOrder.getCompound("Office").getCompound("Bases").getCompound(job.getString("World"));
            return base.getCompound(key.equals("交付箱")?"仓库":key);
        }
        return team.workOrder.getCompound(key);
    }

    static Direction face(BandData.Band team,String key) {
        return Direction.from3DDataValue(station(team,key).getInt("Face"));
    }

    static Container store(ServerLevel level,BandData.Band team,BlockPos at) {
        return at==null || !level.hasChunkAt(at) || HandStorage.locked(level,at)?null:HandStorage.available(level,team,at);
    }

    private static HandEntity selected(ServerPlayer player,BandData.Band team) {
        return selected(player,team,6);
    }

    private static HandEntity selected(ServerPlayer player,BandData.Band team,int range) {
        var eye=player.getEyePosition();
        var end=eye.add(player.getViewVector(1).scale(range));
        return player.serverLevel().getEntitiesOfClass(HandEntity.class,player.getBoundingBox().inflate(range),
                h->team.commander.equals(h.commander()) && team.hands.containsKey(h.getUUID()) && h.isAlive()
                && player.hasLineOfSight(h) && h.getBoundingBox().inflate(.15).clip(eye,end).isPresent()).stream()
                .min(Comparator.comparingDouble(h->player.distanceToSqr(h))).orElse(null);
    }

    static Component command(ServerPlayer p,BandData.Band team,String[] words) {
        if (!team.canManage(p.getUUID())) return CrewText.tr("orders.access");
        if (words.length==0) return CrewText.tr("orders.neo_help");
        var book=team.workOrder;
        var job=book.getCompound("Job");
        var l=p.serverLevel();
        String key=words[0];
        if (key.equals("互助")) return CrewText.report(DepotVolunteers.command(p,team,words));
        if (key.equals("基地") || key.equals("工厂")) return CrewText.report(PlanetSupply.command(p,team,words));
        if (key.equals("进度") || key.equals("复盘") || key.equals("诊断")) return report(team);
        if (key.equals("推演")) return CrewText.report(gt()?FactoryAdvice.preview(l,p.getMainHandItem(),words):"配方推演需要 GTCEu");
        if (key.equals("心声")) {
            var hand=selected(p,team,10);
            if (hand==null) return CrewText.tr("orders.within_ten");
            var memory=cn.minerealms.astracivilization.storage.NpcLifeMap.describe(hand);
            return hand.getName().copy().append(memory.isEmpty() ? Component.literal(" ").append(CrewText.tr("talk.empty")) : CrewText.report(memory));
        }
        if (key.equals("教学")) return CrewText.report(FieldTeaching.command(p,team,words));
        if (key.equals("巡检")) return CrewText.report(gt()?MachineWatch.command(p,team,words):"巡检需要 GTCEu");
        if (key.equals("暂停") || key.equals("继续") || key.equals("撤单")) {
            if (key.equals("撤单")) {
                book.remove("Supply");
                if (job.getBoolean("Active")) job.putBoolean("Cancel",true);
                book.remove("Paused");
            } else if (key.equals("暂停")) book.putBoolean("Paused",true);
            else {
                book.remove("Paused");
                if (job.getBoolean("Active")) job.putUUID("Issuer",p.getUUID());
                if (book.contains("Supply")) book.getCompound("Supply").putUUID("Issuer",p.getUUID());
            }
            BandData.get(l).setDirty();
            return CrewText.report(key.equals("撤单")?"撤销常备，已领物料和在机批次结清后结束":"已"+key);
        }
        if (key.equals("主办") || key.equals("协办")) {
            var chosen=selected(p,team);
            if (chosen==null || team.effectiveOrder(chosen.getUUID())!=BandData.Order.WORK) return CrewText.tr("orders.working");
            book.putUUID(key.equals("主办")?"First":"Second",chosen.getUUID());
            BandData.get(l).setDirty();
            return CrewText.tr("progress.appointed", CrewText.text(key), chosen.getName());
        }
        if (SITES.contains(key)) {
            if (!(p.pick(6,1,false) instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK) return CrewText.tr("orders.face");
            return mark(p,team,key,hit);
        }
        var held=p.getMainHandItem();
        if (key.equals("保留") && words.length==3 && SOURCES.contains(words[1]) && !held.isEmpty()) {
            int amount=number(words[2],4096);
            if (amount<0 || site(l,team,words[1])==null) return CrewText.tr("orders.reserve");
            var rules=book.getList("Keep",10);
            for (int i=rules.size()-1;i>=0;i--) if (matches(l,rules.getCompound(i),words[1],held)) rules.remove(i);
            if (amount>0) {
                if (rules.size()>=64) return CrewText.tr("orders.reserve_limit");
                var row=new CompoundTag();
                row.putString("Source",words[1]);
                row.put("Kind",held.copyWithCount(1).save(l.registryAccess()));
                row.putInt("Count",amount);
                rules.add(row);
            }
            book.put("Keep",rules);
            BandData.get(l).setDirty();
            return CrewText.tr("progress.keep", CrewText.text(words[1]), amount, held.getHoverName());
        }
        boolean auto=key.equals("常备") && words.length==4 && words[1].equals("格雷");
        if (!auto && !(Set.of("联产","补到","补货").contains(key) && words.length>=2 && words.length<=3)) return CrewText.tr("orders.neo_help");
        int threshold=auto?number(words[2],4096):0;
        int target=number(words[auto?3:1],4096);
        int cycles=auto || words.length==2?64:number(words[2],256);
        if (target<=0 || threshold<0 || threshold>target || auto && threshold==0 || cycles<=0 || held.isEmpty())
            return CrewText.tr("orders.example");
        return submitMessage(l,team,p.getUUID(),held,target,threshold,cycles);
    }

    static Component mark(ServerPlayer p,BandData.Band team,String key,BlockHitResult hit) {
        var l=p.serverLevel();
        var at=hit.getBlockPos();
        var book=team.workOrder;
        if (!team.canManage(p.getUUID()) || !SITES.contains(key) || !l.hasChunkAt(at)
                || !at.closerToCenterThan(p.position(),7) || !l.mayInteract(p,at)) return CrewText.tr("orders.denied");
        boolean device=MACHINES.contains(key);
        if (device) {
            if (!gt() || FactoryGT.machine(l,at,team.commander)==null
                    && !FactoryMulti.register(p,at,team.commander)) return CrewText.tr("orders.gt_machine");
        } else if (store(l,team,at)==null) return CrewText.tr("orders.register_box");
        var pos=device?at:BandService.canonical(l,at).pos();
        for (var other:BandData.get(l).bands()) {
            var base=PlanetSupply.base(other,l);
            for (var name:base.getAllKeys()) {
                var mark=base.getCompound(name);
                if (mark.contains("At") && pos.equals(PlanetSupply.pos(mark))) return CrewText.tr("orders.registered");
            }
        }
        for (var other:BandData.get(l).bands()) for (var name:SITES) {
            var old=other.workOrder.getCompound(name);
            if (team==other && name.equals(key)) continue;
            if (old.contains("At") && pos.asLong()==old.getLong("At") && old.getString("World").equals(l.dimension().location().toString()))
                return CrewText.tr("progress.occupied", CrewText.text(name));
        }
        var old=book.getCompound(key);
        if ((book.getCompound("Job").getBoolean("Active") || book.contains("Supply")) && !old.isEmpty()
                && (!old.getString("World").equals(l.dimension().location().toString()) || pos.asLong()!=old.getLong("At")))
            return CrewText.tr("orders.busy_site");
        bind(book,key,l,pos,hit.getDirection());
        book.getCompound(key).putUUID("Issuer",p.getUUID());
        BandData.get(l).setDirty();
        return CrewText.tr("progress.mark", CrewText.text(key), pos.toShortString());
    }

    private static int number(String s,int max) {
        if (!s.matches("[0-9]{1,4}")) return -1;
        int n=Integer.parseInt(s);
        return n<=max?n:-1;
    }

    static ItemStack stack(ServerLevel level,CompoundTag tag,String key) {
        return ItemStack.parseOptional(level.registryAccess(),tag.getCompound(key));
    }

    private static boolean matches(ServerLevel l,CompoundTag row,String key,ItemStack item) {
        return key.equals(row.getString("Source")) && ItemStack.isSameItemSameComponents(item,stack(l,row,"Kind"));
    }

    static int keep(ServerLevel l,BandData.Band team,String key,ItemStack item) {
        var job=team.workOrder.getCompound("Job");
        if (job.getBoolean("Active") && job.hasUUID("BaseRule")) return PlanetSupply.keep(l,team,item);
        for (var raw:team.workOrder.getList("Keep",10)) {
            var row=(CompoundTag)raw;
            if (matches(l,row,key,item)) return Math.max(0,row.getInt("Count"));
        }
        return 0;
    }

    static String submit(ServerLevel l,BandData.Band team,UUID issuer,ItemStack sample,int target,int threshold,int limit) {
        return submitMessage(l,team,issuer,sample,target,threshold,limit).getString();
    }

    private static Component submitMessage(ServerLevel l,BandData.Band team,UUID issuer,ItemStack sample,int target,int threshold,int limit) {
        var b=team.workOrder;
        if (!team.canManage(issuer) || sample.isEmpty() || target<=0 || target>4096 || threshold<0 || threshold>target
                || limit<=0 || limit>256 || !b.hasUUID("First") || !team.hands.containsKey(b.getUUID("First")))
            return CrewText.tr("orders.confirm");
        if (b.getCompound("Inspection").getBoolean("Active")) return CrewText.tr("orders.inspection");
        if (b.getCompound("Job").getBoolean("Active")) return CrewText.tr("orders.review");
        if (site(l,team,"仓库")==null || site(l,team,"交付箱")==null) return CrewText.tr("orders.storage");
        var spec=new CompoundTag();
        spec.putUUID("Issuer",issuer);
        spec.putString("World",l.dimension().location().toString());
        spec.put("Product",sample.copyWithCount(1).save(l.registryAccess()));
        spec.putInt("Target",target);
        spec.putInt("Threshold",threshold);
        spec.putInt("Limit",limit);
        b.remove("Paused");
        if (threshold>0) b.put("Supply",spec);
        else begin(team,spec,b.getUUID("First"));
        BandData.get(l).setDirty();
        return threshold>0 ? CrewText.tr("progress.auto",threshold,target) : CrewText.tr("progress.single",target);
    }

    static void begin(BandData.Band b,CompoundTag spec,UUID worker) {
        b.workOrder.put("Job",newJob(b,spec,worker));
    }

    static CompoundTag newJob(BandData.Band b,CompoundTag spec,UUID worker) {
        var job=spec.copy();
        job.putUUID("Id",UUID.randomUUID());
        job.putUUID("Team",b.commander);
        job.putBoolean("Active",true);
        job.putString("Stage","清点");
        var actor=new CompoundTag();
        actor.putUUID("Worker",worker);
        job.put("A",actor);
        return job;
    }

    static Component report(BandData.Band team) {
        var b=team.workOrder;
        var j=b.getCompound("Job");
        if (j.isEmpty()) return CrewText.report(b.contains("Supply")?"常备待巡检":"没有工单");
        String state=b.getBoolean("Paused")?"暂停":j.getBoolean("Active")?"执行中":"已结算";
        var result = CrewText.tr("progress.neo", CrewText.text(state), CrewText.text(j.getString("Stage")),
                j.getInt("Count"), j.getInt("Target"), j.getInt("Cycles"), j.getInt("Limit"), j.getInt("Shifts"));
        for (var field : List.of("Reason", "Plan", "BatchEvidence", "Alternatives")) {
            if (j.contains(field)) result.append("\n").append(CrewText.report(j.getString(field)));
        }
        if (j.contains("PlantChecks")) result.append("\n").append(CrewText.report(FactoryScenario.report(j)));
        if (j.contains("FactoryTrace") || j.contains("StalledLot"))
            result.append("\n").append(CrewText.report(FactoryTrace.report(j)));
        return result;
    }

    static boolean tick(ServerLevel l,HandEntity hand,BandData.Band team) {
        if (team==null || team.workOrder.isEmpty() || team.workOrder.getBoolean("Paused")
                || team.effectiveOrder(hand.getUUID())!=BandData.Order.WORK || !team.commander.equals(hand.commander())
                || !team.hands.containsKey(hand.getUUID()) || hand.isTrading() || hand.getTarget()!=null) return false;
        if (ColonyMigration.stayAtDock(hand,l)) return true;
        if (team.workOrder.getCompound("Inspection").getBoolean("Active")) return gt() && MachineWatch.tick(l,hand,team);
        if (PlanetSupply.tick(l,hand,team)) return true;
        return FactoryLine.tick(l,hand,team);
    }

    static void release(HandEntity hand,boolean died) {
        if (!(hand.level() instanceof ServerLevel l)) return;
        PlanetSupply.release(l,hand);
        var held=hand.getPersistentData().getCompound(BAG);
        hand.getPersistentData().remove(BAG);
        for (var raw:held.getList("Cargo",10)) {
            var item=stack(l,(CompoundTag)raw,"Item");
            if (!item.isEmpty()) hand.spawnAtLocation(item);
        }
        var data=BandData.get(l);
        var team=data.forHand(hand.getUUID());
        // Dismissal removes the indexed member before syncBand runs.
        if (team==null && hand.commander()!=null) team=data.owned(hand.commander());
        if (team==null) return;
        var j=team.workOrder.getCompound("Job");
        for (var raw:team.workOrder.getCompound("Office").getList("Rules",10)) {
            var candidate=((CompoundTag)raw).getCompound("Job");
            var role=candidate.getCompound("A");
            if (candidate.getBoolean("Active") && role.hasUUID("Worker") && hand.getUUID().equals(role.getUUID("Worker"))) {
                j=candidate;
                break;
            }
        }
        var worker=j.getCompound("A");
        if (j.getBoolean("Active") && worker.hasUUID("Worker") && hand.getUUID().equals(worker.getUUID("Worker"))
                && (held.isEmpty() && j.getInt("Loaded")==0 || held.hasUUID("Id") && j.hasUUID("Id")
                && j.getUUID("Id").equals(held.getUUID("Id")))) {
            j.putString("Reason",(died?"主办死亡":"主办离队")+(held.isEmpty()?"":"，货物已掉落")+"，等待获准人员核对");
            j.putBoolean("Lost",true);
            j.remove("Loaded");
            j.remove("Manifest");
            data.setDirty();
        }
    }
}
