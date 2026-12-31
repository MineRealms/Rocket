package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.Tags;

import static cn.minerealms.astracivilization.bandfolk.BandData.Band;
import static cn.minerealms.astracivilization.bandfolk.PlanetSupply.pos;

/** A charter authorizes a settlement within a surveyed base, never a new claim or a chunk loader. */
final class ColonyCharter {
    private ColonyCharter() {}

    static String permit(ServerPlayer p,Band band,CompoundTag base,BlockPos at,String[] words) {
        if (!band.commander.equals(p.getUUID()) || !at.equals(pos(base.getCompound("仓库"))))
            return "请由队长对准出发地仓库授权";
        if (words.length!=3 || !words[2].matches("关|[1-9][0-9]?")) return "基地 移民 留守人数(1-99)/关";
        if ("关".equals(words[2])) base.remove("Stay");
        else base.putInt("Stay",Integer.parseInt(words[2]));
        BandData.get(p.serverLevel()).setDirty();
        return "基地已登记 "+(base.contains("Stay")?"客运留守 "+words[2]+" 名伙计，调派货运口附近空闲工作伙计":"关闭移民");
    }

    static CompoundTag town(CompoundTag office,CompoundTag depot) {
        for (var entry:office.getList("Rules",10)) {
            var r=(CompoundTag)entry;
            if (r.getBoolean("Charter") && depot.equals(r.getCompound("Depot"))) return r;
        }
        return null;
    }

    static boolean waitForTown(Band band,CompoundTag line) {
        var town=town(band.workOrder.getCompound("Office"),line.getCompound("Depot"));
        if (town==null || town.getBoolean("Done") || line.getInt("Placed")!=0) return false;
        line.putString("Note","先完成开拓，再启用格雷厂址");
        return true;
    }

    // Sample the depot and the selected site only. An unloaded cell is not evidence of recovery.
    private static boolean hazard(ServerLevel level,BlockPos at,int radius) {
        var min=at.offset(-radius,0,-radius);
        var max=at.offset(radius,2,radius);
        if (!level.hasChunksAt(min,max)) return true;
        for (var p:BlockPos.betweenClosed(min,max)) {
            var block=level.getBlockState(p);
            if (block.is(BlockTags.FIRE) || block.getFluidState().is(FluidTags.LAVA)) return true;
        }
        return false;
    }

    static boolean hold(ServerLevel level,Band band,CompoundTag base) {
        if (!base.contains("Frontier")) return false;
        long now=level.getGameTime();
        if (now>=base.getLong("Inspect")) {
            var town=town(band.workOrder.getCompound("Office"),base.getCompound("仓库"));
            if (town==null) {
                base.remove("Frontier");
                base.remove("RiskUntil");
                return false;
            }
            base.putLong("Inspect",now+40);
            var city=CityPlan.find(band.workOrder.getCompound("Office"),base.getCompound("仓库"));
            if (city!=null && city.contains("Center") && hazard(level,BlockPos.of(city.getLong("Center")),3)
                    || hazard(level,pos(base.getCompound("仓库")),2)
                    || town.contains("Center") && hazard(level,BlockPos.of(town.getLong("Center")),3)) {
                if (town.getInt("Placed")==0 && !active(band,town)) {
                    town.remove("Center");
                    town.remove("Chosen");
                }
                base.putLong("RiskUntil",now+80);
            }
        }
        return now<base.getLong("RiskUntil");
    }

    static int siteCost(ServerLevel level,Band band,CompoundTag r,BlockPos at) {
        if (!r.getBoolean("Charter")) return 0;
        if (hazard(level,at,3)) return Integer.MAX_VALUE/2;
        int ore=0,port=32;
        for (var p:BlockPos.betweenClosed(at.offset(-2,-2,-2),at.offset(2,-1,2)))
            if (level.hasChunkAt(p) && level.getBlockState(p).is(Tags.Blocks.ORES)) ore++;
        for (var raw:band.workOrder.getCompound("Office").getList("Rules",10)) {
            var other=(CompoundTag)raw;
            if (other.hasUUID("Port") && r.getCompound("Depot").equals(other.getCompound("Depot"))
                    && band.canManage(other.getUUID("Issuer")))
                port=Math.min(port,at.distManhattan(pos(other.getCompound("Destination"))));
        }
        return port-4*Math.min(12,ore);
    }

    private static boolean active(Band band,CompoundTag rule) {
        for (var job:FactoryFleet.jobs(band.workOrder.getCompound("Job")))
            if (job.getBoolean("Active") && job.hasUUID("Rule") && job.getUUID("Rule").equals(rule.getUUID("Id"))) return true;
        return false;
    }

    // One charter per team cycle. Wake one authorized substitute, never allocate stock here.
    static void tick(ServerLevel context,Band band,CompoundTag office,long now) {
        if (!office.getBoolean("Run")) return;
        var rows=office.getList("Rules",10);
        for (int i=0;i<rows.size();i++) {
            int index=Math.floorMod(office.getInt("TownCursor")+i,rows.size());
            var town=rows.getCompound(index);
            if (!town.getBoolean("Charter")) continue;
            office.putInt("TownCursor",(index+1)%rows.size());
            var depot=town.getCompound("Depot");
            var level=PlanetNetwork.world(context,depot);
            var point=pos(depot);
            if (level==null || !level.hasChunkAt(point) || !band.canManage(depot.getUUID("Issuer"))
                    || !band.commander.equals(town.getUUID("Issuer")) || !level.isPositionEntityTicking(point)) {
                town.putString("TownState","等待授权或区块上线");
                return;
            }
            var base=ColonyCycle.local(band.workOrder,level);
            var box=PlanetSupply.store(level,band,point);
            BandData.get(context).setDirty();
            if (box==null || ColonyCare.hold(level,band)) {
                town.putString("TownState",now<base.getLong("RiskUntil")?"火险或场地离线，停工":"等待仓库及供氧恢复");
                return;
            }
            int people=ColonyGrowth.population(level,band,point);
            // Growth may have sampled an unloaded depot earlier in this 100-tick
            // window. Reconcile this charter on its first live census, before
            // PlanetNetwork reserves the inbound cargo. Reuse the current head
            // count and authorized store. No extra scans of other settlements.
            if (town.contains("Development") && !town.getBoolean("Done")) {
                var plan=town.getCompound("Development");
                if ((!plan.contains("Seen") || plan.getBoolean("Offline")) && plan.hasUUID("Issuer")
                        && band.canManage(plan.getUUID("Issuer"))) {
                    var item=NeoCivilCompat.item(town.getCompound("Sample"));
                    if (!item.isEmpty()) ColonyGrowth.observe(town,plan,people,CrewOrder.count(box,item),now);
                }
            }
            int before=town.getInt("Census");
            town.putInt("Census",people);
            if (people>=town.getInt("Population") && before<town.getInt("Population")) town.putLong("After",now);
            town.putString("TownState",town.getBoolean("Done")?"已建成，按需求扩产及联运":
                    people<town.getInt("Population")?"筹料并等待移民":"选址及施工");
            CityPlan.review(level,band,office,town,people,now);
            redirect(band,office,town,box,now);
            return;
        }
    }

    static void redirect(Band band,CompoundTag office,CompoundTag town,net.minecraft.world.Container box,long now) {
        if (town.getLong("ReviewMine")>now) return;
        town.putLong("ReviewMine",now+200);
        town.remove("Shortage");
        var rows=office.getList("Rules",10);
        for (var raw:rows) {
            var mine=(CompoundTag)raw;
            if (!mine.contains("Seam") || !mine.getList("Seam",10).isEmpty() || active(band,mine)
                    || !band.canManage(mine.getUUID("Issuer")) || !mine.getCompound("Depot").equals(town.getCompound("Depot"))) continue;
            var sample=NeoCivilCompat.item(mine.getCompound("Sample"));
            int stock=CrewOrder.count(box,sample);
            if (stock>=ColonyGrowth.trigger(mine,mine.getInt("Min"))) continue;
            CompoundTag best=null;
            int preference=-1;
            for (var entry:rows) {
                var alt=(CompoundTag)entry;
                if (!alt.getCompound("Depot").equals(town.getCompound("Depot")) || alt.getBoolean("Done")
                        || !band.canManage(alt.getUUID("Issuer")) || ColonyGrowth.paused(alt)
                        || !CrewOrder.same(sample,NeoCivilCompat.item(alt.getCompound("Sample")))) continue;
                int score=switch (alt.getString("Mode")) {
                    case "采集" -> alt.getList("Seam",10).isEmpty()?0:40;
                    case "采收" -> 30;
                    case "生产" -> 20;
                    case "需求","入库" -> 10;
                    default -> 0;
                };
                if (score==0 || stock>=alt.getInt("Target") || alt.getInt("Retries")>0 && now<alt.getLong("After")) continue;
                score+=alt.getInt("Rank");
                if (score>preference) { preference=score;best=alt; }
            }
            String action="请授权新矿区或补货线";
            if (best!=null) {
                ColonyGrowth.request(best,mine.getInt("Target")-stock,now);
                best.putBoolean("Restocking",true);
                action="转"+best.getString("Mode");
            }
            town.putString("Shortage",sample.getHoverName().getString()+" 矿点枯竭，"+action);
            return;
        }
    }

    static String report(CompoundTag office) {
        var out=new StringBuilder("开拓计划");
        var bases=office.getCompound("Bases");
        for (var world:bases.getAllKeys()) {
            var base=bases.getCompound(world);
            if (base.contains("Stay")) out.append("\n").append(world).append(" 留守伙计 ").append(base.getInt("Stay"));
            var t=town(office,base.getCompound("仓库"));
            if (t==null) continue;
            out.append("\n").append(world).append(" ").append(t.getString("Design")).append(" ").append(t.getString("Chosen"))
                    .append(" 到岗 ").append(t.getInt("Census")).append("/").append(t.getInt("Population"))
                    .append(" 已迁 ").append(t.getInt("Moved")).append(" 建材 ").append(t.getInt("Placed")).append("/").append(t.getInt("Target"))
                    .append(" ").append(t.getString("TownState")).append(" ").append(t.getString("Transit"))
                    .append(" ").append(t.getString("Shortage"));
            CityPlan.describe(out,office,t);
        }
        return out.toString();
    }
}
