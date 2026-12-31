package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Rotation;

import static cn.minerealms.astracivilization.bandfolk.BandData.Band;
import static cn.minerealms.astracivilization.bandfolk.PlanetSupply.pos;

/** A single rotating municipal order per charter. The current segment owns its own block mask. */
final class CityPlan {
    private CityPlan() {}
    static final String HOME="住宅", FACTORY="工业", MARKET="商业", PORT="太空港", ROAD="道路";
    static final List<String> TYPES=List.of(HOME,FACTORY,MARKET,PORT);

    static CompoundTag find(CompoundTag office,CompoundTag depot) {
        for (var raw:office.getList("Rules",10)) {
            var r=(CompoundTag)raw;
            if (r.hasUUID("City") && r.getCompound("Depot").equals(depot)) return r;
        }
        return null;
    }

    static String enable(ServerPlayer p,Band band,CompoundTag office,CompoundTag depot,String[] words) {
        var town=ColonyCharter.town(office,depot);
        if (town==null || !band.commander.equals(p.getUUID()) || !band.commander.equals(town.getUUID("Issuer")))
            return "请由开拓队长对准基地仓库批准城市建设";
        if (words.length!=4 || !words[2].matches("[0-9]{2}") || !words[3].matches("[1-9][0-9]?"))
            return "基地 城市 半径(12-28) 街区上限(1-40)，允许本地自动选址和建路";
        int radius=Integer.parseInt(words[2]),limit=Integer.parseInt(words[3]);
        if (radius<12 || radius>28 || limit>40) return "半径 12-28，街区上限 1-40";
        var r=find(office,depot);
        if (r==null) {
            var rows=office.getList("Rules",10);
            if (rows.size()>=16) return "工厂规则已满";
            r=new CompoundTag();
            r.putUUID("Id",UUID.randomUUID());
            r.putUUID("City",town.getUUID("Id"));
            r.putString("Mode","城建");
            for (String key:List.of("Issuer","Sample","Depot","Destination","Rank")) r.put(key,town.get(key).copy());
            rows.add(r);
        } else if (radius<r.getInt("Radius") || limit<r.getInt("Limit")) return "已开工的城市只能扩大范围或提高上限";
        r.putInt("Radius",radius);
        r.putInt("Limit",limit);
        r.remove("ReviewCity");
        BandData.get(p.serverLevel()).setDirty();
        return "基地已登记 城市半径 "+radius+"，最多 "+limit+" 个街区，按人口及需求逐期建设。用 基地 城务 查看";
    }

    static int count(CompoundTag city,String type) {
        return city.getInt("Built"+type);
    }

    static void describe(StringBuilder out,CompoundTag office,CompoundTag town) {
        var r=find(office,town.getCompound("Depot"));
        if (r==null) return;
        out.append("\n街区 ").append(r.getList("Districts",10).size()).append("/").append(r.getInt("Limit"));
        for (String type:TYPES) out.append(" ").append(type).append(count(r,type));
        out.append(" 路面").append(r.getLongArray("Streets").length).append(" 格");
        if (r.contains("Cells")) out.append(" 正建").append(r.getString("Design")).append(" ")
                .append(r.getInt("Placed")).append("/").append(r.getInt("Target")).append(" ").append(r.getString("Chosen"));
        out.append(" ").append(r.getString("Note"));
    }

    // Population drives a target, never demolition. The first house and workshop
    // take precedence. Additional districts grow in proportion to unmet demand.
    static String next(CompoundTag city,int people,int ports,boolean shortage) {
        int[] want={(people+1)/2,(people+7)/8,(people+9)/10,Math.min(4,Math.max(ports,people>=4?1:0))};
        if (count(city,HOME)==0) return HOME;
        if (shortage && count(city,FACTORY)<want[1]) return FACTORY;
        int highest=0;
        String chosen="";
        for (int i=0;i<want.length;i++) {
            var type=TYPES.get(i);
            int priority=1000*(want[i]-count(city,type))/Math.max(1,want[i]);
            if (priority>highest) { highest=priority;chosen=type; }
        }
        return chosen;
    }

    static void review(ServerLevel level,Band band,CompoundTag office,CompoundTag town,int people,long now) {
        var city=find(office,town.getCompound("Depot"));
        if (city==null || !town.getBoolean("Done") || !city.getUUID("City").equals(town.getUUID("Id"))) return;
        int ports=0;
        boolean factory=false;
        for (var raw:office.getList("Rules",10)) {
            var r=(CompoundTag)raw;
            if (!town.getCompound("Depot").equals(r.getCompound("Depot")) || !band.canManage(r.getUUID("Issuer"))) continue;
            if (r.hasUUID("Port")) ports++;
            if (r.contains("CityLines") && !r.getBoolean("Done") && r.getBoolean("Requested")) factory=true;
        }
        city.putInt("Residents",people);
        if (city.contains("Cells") || now<city.getLong("ReviewCity")) return;
        city.putLong("ReviewCity",now+120);
        if (people==0) { city.putString("Note","等待居民");return; }
        if (city.getList("Districts",10).size()>=city.getInt("Limit")) {
            city.putString("Note","达到城市上限");return;
        }
        var type=next(city,people,ports,factory);
        if (type.isEmpty()) { city.putString("Note","供需平衡，等待人口或港口增加");return; }
        CitySurvey.submit(level,band,city,type);
    }

    static void start(CompoundTag city,String type,BlockPos anchor,Rotation turn,List<BlockPos> road,long now) {
        city.putString("Zone",type);
        city.putString("Facing",turn.name());
        city.putLong("Center",anchor.asLong());
        city.putString("Chosen",anchor.toShortString());
        if (!road.isEmpty()) segment(city,ROAD,road,now);
        else segment(city,type,layout(type,anchor,turn),now);
    }

    private static void segment(CompoundTag r,String type,List<BlockPos> cells,long now) {
        if (cells.isEmpty() || cells.size()>63) throw new IllegalArgumentException("City segment size "+cells.size());
        r.putLongArray("Cells",cells.stream().mapToLong(BlockPos::asLong).toArray());
        r.putString("Design",type);
        r.putInt("Target",cells.size());
        r.putInt("Placed",0);
        r.putLong("Mask",0);
        r.putLong("After",now);
        r.putString("Note","等待施工");
    }

    static void finish(CrewOrder w,CompoundTag r) {
        if (!r.hasUUID("City")) {
            r.putBoolean("Done",true);
            PlanetSupply.finish(w,r,"建设完成");
            return;
        }
        if (!w.bag.isEmpty()) { w.pause("等待退还余料");return; }
        String type=r.getString("Zone");
        var center=BlockPos.of(r.getLong("Center"));
        if (ROAD.equals(r.getString("Design"))) {
            var roads=r.getLongArray("Streets");
            var extra=r.getLongArray("Cells");
            var merged=Arrays.copyOf(roads,roads.length+extra.length);
            System.arraycopy(extra,0,merged,roads.length,extra.length);
            r.putLongArray("Streets",merged);
            PlanetSupply.finish(w,r,"道路贯通");
            segment(r,type,layout(type,center,Rotation.valueOf(r.getString("Facing"))),w.now);
            return;
        }
        var zone=new CompoundTag();
        zone.putString("Type",type);
        zone.putLong("At",center.asLong());
        zone.putString("Facing",r.getString("Facing"));
        zone.putUUID("Issuer",r.getUUID("Issuer"));
        var districts=r.getList("Districts",10);
        districts.add(zone);
        r.put("Districts",districts);
        r.putInt("Built"+type,count(r,type)+1);
        for (var key:List.of("Cells","Placed","Mask","Target","Center","Obstacle","ReviewCity","Chosen","Zone","Design","Facing"))
            r.remove(key);
        PlanetSupply.finish(w,r,type+"区竣工 "+center.toShortString());
    }

    /** Small lots fit the existing progress mask. Lower courses precede walls and eaves. */
    static List<BlockPos> layout(String type,BlockPos at,Rotation turn) {
        var cells=new ArrayList<BlockPos>();
        for (int y=0;y<=3;y++) for (int x=-2;x<=2;x++) for (int z=-2;z<=2;z++) {
            int edge=Math.max(Math.abs(x),Math.abs(z));
            boolean corner=Math.abs(x)==2 && Math.abs(z)==2;
            boolean include=switch (type) {
                case HOME -> z>=-1 && (y==0 || y==3 || (Math.abs(x)==2 || z==-1 || z==2)
                        && !(x==0 && z==2) && (y==1 || Math.abs(x)==2 && (z==-1 || z==2) || x==0 && z==-1));
                case MARKET -> y==0 || y<=2 && corner || y==3 && (edge==2 || x==0) || y==1 && z==0 && Math.abs(x)==1;
                case FACTORY -> y==0 || corner && y<=2;
                case PORT -> y==0 || corner && y<=2 || y==1 && z==-2 && x!=0;
                default -> false;
            };
            if (include) cells.add(at.offset(new BlockPos(x,y,z).rotate(turn)));
        }
        return cells;
    }

    static ListTag plants(CompoundTag city) {
        var list=new ListTag();
        for (var raw:city.getList("Districts",10)) {
            var zone=(CompoundTag)raw;
            if (!FACTORY.equals(zone.getString("Type")) || zone.contains("Installed")) continue;
            var plot=zone.copy();
            plot.putLong("At",pos(zone).above().asLong());
            list.add(plot);
        }
        return list;
    }

    static void commissioned(CrewOrder w,CompoundTag r) {
        if (!r.contains("CityLines")) return;
        var city=find(w.book.getCompound("Office"),r.getCompound("Depot"));
        if (city!=null) for (var raw:city.getList("Districts",10)) {
            var zone=(CompoundTag)raw;
            if (pos(zone).above().asLong()==r.getLong("Plant")) zone.putUUID("Installed",r.getUUID("Id"));
        }
        // A later power hookup may complete this same job again. It cannot install a second plant.
        w.job.putBoolean("MunicipalInstalled",true);
        int built=r.getInt("Lines")+1;
        r.putInt("Lines",built);
        if (built<r.getInt("CityLines")) {
            for (var key:List.of("Done","Placed","Layout","Plant","Requested")) r.remove(key);
            r.putLong("After",w.now+400);
        }
    }
}
