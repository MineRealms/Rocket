package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

import java.util.regex.Pattern;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** A proposal snapshots identifiers, quantities and marks, never mutable inventory or permission. */
final class LunarPact {
    private static final Pattern FULL=Pattern.compile(
            "月球(?:基地)?(?:保持|常备|维持)([1-9][0-9]{0,3})(?:根|个|件|块|份)?(铜线|这种|样品|手中物品)?[,，]地球(?:至少)?(?:保留|留|留下)([1-9][0-9]{0,3})(?:根|个|件|块|份)?[,，]缺电(?:时)?先保供氧(?:[,，]期限([1-9][0-9]{0,2})天)?[。]?");
    private static final Pattern EDIT=Pattern.compile("(?:把)?月球(?:常备|目标)?改(?:成|到|为)([1-9][0-9]{0,3})(?:根|件|块|个)?");
    private static final Map<ServerPlayer,Proposal> PENDING=new WeakHashMap<>();
    record Terms(int target,int keep,int days,boolean copper) {}
    record Pair(CompoundTag source,CompoundTag dest) {}
    record Proposal(UUID team,String world,ItemStack sample,CompoundTag identity,long until,Terms terms,boolean withdraw) {}

    static Terms parse(String text) {
        var m=FULL.matcher(text.replaceAll("\\s+",""));
        if (!m.matches() || text.length()>160) return null;
        int target=Integer.parseInt(m.group(1)),keep=Integer.parseInt(m.group(3)),days=m.group(4)==null?0:Integer.parseInt(m.group(4));
        return target>4096 || keep>4096 || days>365?null:new Terms(target,keep,days,"铜线".equals(m.group(2)));
    }
    static String model(Terms x) { return "月球常备 "+x.target+" "+x.keep; }
    static void forget(ServerPlayer p) { PENDING.remove(p); }
    static boolean handles(ServerPlayer p,String cmd,String s) {
        if (cmd.equals("确认派工") || cmd.equals("放弃提案")) return PENDING.containsKey(p);
        return s.contains("供氧") || s.contains("月球") && (s.contains("地球") || s.contains("常备")
                || s.contains("改") || s.contains("撤")) || PENDING.containsKey(p) && (s.contains("改") || s.equals("查看提案"));
    }

    private static Pair find(ServerPlayer p,BandData.Band team,ItemStack item) {
        CompoundTag src=null,dest=null;
        for (var raw:team.workOrder.getCompound("Office").getList("Rules",10)) {
            var r=(CompoundTag)raw;
            if (!r.hasUUID("Port") || !r.hasUUID("Id") || !FreightTerms.allowed(team,r)
                    || !FreightTerms.allowed(team,r.getCompound("Depot")) || r.contains("PerResident")
                    || !CrewOrder.same(item,NeoCivilCompat.item(r.getCompound("Sample")))) continue;
            var level=PlanetNetwork.world(p.serverLevel(),r.getCompound("Depot"));
            if (level==null) continue;
            if (level.dimension().equals(Level.OVERWORLD) && r.getString("Mode").equals("供给")) {
                if (src!=null) return null;
                src=r;
            }
            if (CrewSpace.moon(level) && r.getString("Mode").equals("需求")) {
                if (dest!=null) return null;
                dest=r;
            }
        }
        return src==null || dest==null?null:new Pair(src,dest);
    }
    private static CompoundTag identity(Pair pair) {
        var id=new CompoundTag();
        for (var r:List.of(pair.source,pair.dest)) {
            var stamp=new CompoundTag();
            for (var key:List.of("Id","Issuer","Depot","Port","Destination","Sample","Target","Keep","Min","Pact"))
                if (r.contains(key) && !(r==pair.source && key.equals("Target"))) stamp.put(key,r.get(key).copy());
            id.put(r.getString("Mode"),stamp);
        }
        return id;
    }

    static void apply(BandData.Band b,UUID issuer,Pair pair,Terms terms,long now,boolean withdraw) {
        var src=pair.source;
        var r=pair.dest;
        var pact=r.getCompound("Pact");
        if (r.getCompound("Receipt").hasUUID("Sender")) r.putBoolean("Requote",true);
        if (withdraw) {
            pact.putLong("Expires",now);
            r.putString("Note","委托已撤回，等待原航次结清，保留地面库存");
            return;
        }
        pact.putUUID("Issuer",issuer);
        pact.putUUID("Supply",src.getUUID("Id"));
        if (terms.days>=0) pact.putLong("Expires",terms.days==0?Long.MAX_VALUE:now+terms.days*24000L);
        r.put("Pact",pact);
        src.putInt("Keep",Math.max(terms.keep,src.getInt("Keep")));
        r.putInt("Min",terms.target);
        r.putInt("Target",terms.target);
        r.putString("Note","常备委托，下一轮按实物重算");
        b.workOrder.putBoolean("AirFirst",true);
    }

    static String request(ServerPlayer p,BandData.Band b,String cmd,String phrase) {
        var old=PENDING.remove(p);
        if (cmd.equals("放弃提案")) return "草案已撤，运行中的订单保留";
        String s=phrase.replaceAll("\\s+","");
        long now=p.level().getGameTime();
        String world=p.level().dimension().location().toString();
        var item=p.getMainHandItem();
        boolean confirm=cmd.equals("确认派工");
        Terms terms=parse(s);
        boolean withdraw=s.equals("撤回月球常备") || s.equals("月球撤单");
        if (item.isEmpty() || terms!=null && terms.copper && !WorkshopRecipes.id(item.getItem()).matches("gtceu:copper_(single|double|quadruple|octal|hex)_wire"))
            return "请手持与委托一致的规格样品，未执行";
        var pair=find(p,b,item);
        if (pair==null) return "请先用该样品登记唯一的地球 基地 供给 和月球 基地 需求，检查两处授权";
        var r=pair.dest;
        var src=pair.source;
        var id=identity(pair);
        if (confirm || old!=null && (s.equals("查看提案") || s.matches("改(成|为|到).*"))) {
            if (old==null || old.until<now || !old.team.equals(b.commander) || !world.equals(old.world)
                    || !CrewOrder.same(item,old.sample) || !old.identity.equals(id)) return "样品、地点、授权、条件已变或提案过期，未执行";
            withdraw=old.withdraw;
            terms=old.terms;
            if (confirm) {
                PlanetNetwork.freeze(p.serverLevel(),b,pair.dest);
                apply(b,p.getUUID(),pair,terms,now,withdraw);
                BandData.get(p.serverLevel()).setDirty();
                var office=b.workOrder.getCompound("Office");
                return (withdraw?"月球常备已撤回，保留地面底线与供氧优先":"已确认，月球常备 "+terms.target+"，地球保留 "+src.getInt("Keep")+"，缺电先保供氧")
                        +"，已装船的货继续签收"+(!office.getBoolean("Run") || !office.getBoolean("Network")?"。联运或工厂已停，请手动开启":"");
            }
            if (!s.equals("查看提案")) {
                var edit=EDIT.matcher("月球"+s);
                if (withdraw || !edit.matches()) return "请只修改目标数量，或重说全部条件";
                terms=new Terms(Integer.parseInt(edit.group(1)),terms.keep,terms.days,terms.copper);
            }
        } else if (withdraw || EDIT.matcher(s).matches()) {
            if (!r.contains("Pact") || !r.getCompound("Pact").getUUID("Supply").equals(src.getUUID("Id"))
                    || FreightTerms.frozen(b,r,now) && !withdraw) return "没有匹配的有效委托，请重新说明全部条件";
            terms=new Terms(withdraw?0:Integer.parseInt(s.replaceAll("[^0-9]","")),src.getInt("Keep"),-1,false);
        }
        if (terms==null || terms.target>4096) return "请明确月球常备数量、地球保留数量和缺电策略。可追加「，期限3天」";
        var dest=PlanetNetwork.world(p.serverLevel(),r.getCompound("Depot"));
        var at=PlanetSupply.pos(r.getCompound("Depot"));
        var box=dest!=null && dest.hasChunkAt(at)?PlanetSupply.store(dest,b,at):null;
        String gap=box==null?"货仓未加载或不可用，待现场复核":"当前仓内 "+CrewOrder.count(box,item)+"，尚缺 "+Math.max(0,terms.target-CrewOrder.count(box,item));
        PENDING.put(p,new Proposal(b.commander,world,item.copyWithCount(1),id,now+1200,terms,withdraw));
        return "提案 · "+item.getHoverName().getString()+(withdraw?" 撤回月球常备，保留地面底线和供氧优先":
                " 月球目标 "+r.getInt("Target")+" → "+terms.target+"，地球保留 "+Math.max(terms.keep,src.getInt("Keep"))+"，缺电先保供氧"
                +(terms.days<0?"，沿用期限":terms.days==0?"，长期":"，期限 "+terms.days+" 天"))+"。"+gap
                +"。已装船货继续签收，未装船部分重新核算。60 秒内 /ia crew 确认派工";
    }
}
