package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import java.util.regex.Pattern;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** A single use proposal. Bind the player's sample and actual endpoints, never an inventory count. */
final class SupplyMission {
    private SupplyMission() {}
    private static final String SITE="(?:地球|火星|月球)(?:#[1-9][0-9]?)?|#[1-9][0-9]?";
    private static final String NUMBER="([1-9][0-9]{0,3})";
    private static final Pattern PLAN=Pattern.compile(
            "(今晚)?(?:让|给)?("+SITE+")(?:(?:和|与|、)("+SITE+"))?(?:各|都)?(?:常备|保持|维持|补到)"
            +NUMBER+"(?:根|件|个|块|份)?(?:手里|手中)?(这种铜线|铜线|样品|这种|手中物品)?,"
            +"("+SITE+")(?:至少)?(?:保留|留下|留)"+NUMBER+"(?:根|件|个|块|份)?"
            +"(,(?:最后一个备用泵不准动|留一个备用泵|保留最后一个备用泵))?,缺电(?:时)?先保供氧"
            +"(?:,(?:两地都缺时)?先送(?:预计)?最早用完的基地)?(?:,期限([1-9][0-9]{0,2})天)?");
    private static final Pattern EDIT=Pattern.compile("(?:把)?("+SITE+")(?:常备|目标)?改(?:成|为|到)"+NUMBER+"(?:根|件|个|块|份)?");
    private static final Pattern STOP=Pattern.compile("撤回("+SITE+")常备");
    private static final Map<ServerPlayer,Draft> OPEN=new WeakHashMap<>();
    private record Demand(String name,int target) {}
    private record Plan(String origin,List<Demand> goals,int keep,boolean pump,int days,boolean tonight) {}
    private record Draft(UUID team,String world,ItemStack sample,Plan plan,CompoundTag stamp,long until) {}
    private record Port(int number,CompoundTag rule) {}
    private static final class RequestError extends IllegalArgumentException {
        RequestError(String text) { super(text); }
    }
    static void forget(ServerPlayer p) { OPEN.remove(p); }
    private static String clean(String text) {
        return text.replaceAll("\\s+","").replaceAll("[。！!]$","").replaceAll("[，。；;]",",");
    }
    static boolean handles(ServerPlayer p,String command,String text) {
        if (command.equals("放弃提案") || command.equals("确认派工")) return OPEN.containsKey(p);
        var s=clean(text);
        return OPEN.containsKey(p) && (s.contains("改") || s.equals("查看提案"))
                || (s.contains("火星") || s.contains("#") || s.contains("备用泵") || s.startsWith("今晚"))
                && (s.contains("供氧") || s.contains("常备") || EDIT.matcher(s).matches());
    }
    private static int count(String text) {
        int n=Integer.parseInt(text);
        if (n>4096) throw new RequestError("数量上限 4096 件");
        return n;
    }
    private static Port port(ServerPlayer p,Band team,ItemStack item,String code,boolean source) {
        var parts=code.split("#");
        var rows=team.workOrder.getCompound("Office").getList("Rules",10);
        var matches=new ArrayList<Port>();
        for (int i=0;i<rows.size();i++) {
            if (parts.length>1 && i+1!=Integer.parseInt(parts[1])) continue;
            var r=rows.getCompound(i);
            var depot=r.getCompound("Depot");
            if (!(source?"供给":"需求").equals(r.getString("Mode")) || !r.hasUUID("Id") || !r.hasUUID("Port")
                    || !FreightTerms.allowed(team,r) || !FreightTerms.allowed(team,depot) || r.contains("PerResident")
                    || !CrewOrder.same(item,NeoCivilCompat.item(r.getCompound("Sample")))) continue;
            var dimension=PlanetNetwork.world(p.serverLevel(),depot);
            if (dimension==null || !switch(parts[0]) {
                case "地球" -> dimension.dimension().equals(Level.OVERWORLD);
                case "月球" -> CrewSpace.moon(dimension);
                case "火星" -> dimension.dimension().location().toString().equals("gcyr:mars");
                default -> parts[0].isEmpty();
            }) continue;
            var live=team.workOrder.getCompound("Office").getCompound("Bases")
                    .getCompound(depot.getString("World")).getCompound("仓库");
            if (!live.equals(depot)) continue;
            matches.add(new Port(i+1,r));
        }
        if (matches.isEmpty()) throw new RequestError("核对 "+code+" 的样品、仓库授权与基地"+(source?"供给":"需求")+"口");
        if (matches.size()>1) throw new RequestError(code+" 有多个同规格口，请重说并在地名后指定 "
                +String.join(" 或 ",matches.stream().map(m->"#"+m.number).toList()));
        return matches.get(0);
    }

    private static Plan parse(ServerPlayer p,Band team,ItemStack item,String text) {
        var edit=EDIT.matcher(text);
        var stop=STOP.matcher(text);
        boolean withdraw=stop.matches();
        if (withdraw || edit.matches()) {
            String name=withdraw?stop.group(1):edit.group(1);
            var r=port(p,team,item,name,false).rule;
            var pact=r.getCompound("Pact");
            if (!pact.hasUUID("Supply") || !withdraw && FreightTerms.frozen(team,r,p.level().getGameTime()))
                throw new RequestError("没有可修改的有效委托");
            var rows=team.workOrder.getCompound("Office").getList("Rules",10);
            for (int i=0;i<rows.size();i++) {
                var src=rows.getCompound(i);
                if (src.hasUUID("Id") && pact.getUUID("Supply").equals(src.getUUID("Id")))
                    return new Plan("#"+(i+1),List.of(new Demand(name,withdraw?0:count(edit.group(2)))),
                            src.getInt("Keep"),team.workOrder.getBoolean("KeepPump"),-1,false);
            }
            throw new RequestError("原货源已解绑，请重说完整条件");
        }
        var m=PLAN.matcher(text);
        if (!m.matches()) throw new RequestError("请按「月球和火星各常备64根这种铜线，地球留16根，最后一个备用泵不准动，缺电先保供氧」说明");
        if (m.group(5)!=null && m.group(5).endsWith("铜线")
                && !WorkshopRecipes.id(item.getItem()).matches("gtceu:copper_(single|double|quadruple|octal|hex)_wire"))
            throw new RequestError("请手持对应规格的铜线样品");
        int target=count(m.group(4)), days=m.group(9)==null?0:Integer.parseInt(m.group(9));
        if (days>365) throw new RequestError("最长 365 游戏日");
        var goals=new ArrayList<Demand>();
        goals.add(new Demand(m.group(2),target));
        if (m.group(3)!=null) goals.add(new Demand(m.group(3),target));
        return new Plan(m.group(6),goals,count(m.group(7)),m.group(8)!=null,days,m.group(1)!=null);
    }

    private static Plan revise(Plan plan,String text) {
        var edit=EDIT.matcher(text);
        if (!edit.matches()) throw new RequestError("请说「把火星改成32根」或重新说明完整任务");
        var goals=new ArrayList<>(plan.goals);
        for (int i=0;i<goals.size();i++) {
            var goal=goals.get(i);
            if (!goal.name.equals(edit.group(1)) || goal.target==0) continue;
            goals.set(i,new Demand(goal.name,count(edit.group(2))));
            return new Plan(plan.origin,goals,plan.keep,plan.pump,plan.days,plan.tonight);
        }
        throw new RequestError("提案中没有该目标，核对地名和编号");
    }

    private static String stock(ServerPlayer player,Band team,Port entry,ItemStack sample,int target,boolean source) {
        var depot=entry.rule.getCompound("Depot");
        var level=PlanetNetwork.world(player.serverLevel(),depot);
        var store=level==null?null:PlanetSupply.store(level,team,PlanetSupply.pos(depot));
        if (store==null) return "（仓库未加载或不可查）";
        int current=CrewOrder.count(store,sample);
        if (source) return "（仓内 "+current+"，底线以上 "+Math.max(0,current-target)+"）";
        return "（仓内 "+current+"，账面缺 "+Math.max(0,target-current)+"）";
    }

    private static CompoundTag stamp(Port entry) {
        var tag=new CompoundTag();
        var r=entry.rule;
        for (var key:List.of("Id","Issuer","Port","Destination","Depot","Sample","Min","Keep","Target","Pact"))
            if (r.contains(key) && !(r.getString("Mode").equals("供给") && Set.of("Min","Target").contains(key)))
                tag.put(key,r.get(key).copy());
        tag.putInt("Index",entry.number);
        return tag;
    }

    static String request(ServerPlayer p,Band team,String command,String text) {
        var old=OPEN.remove(p);
        if (command.equals("放弃提案")) return "已撤回草案，原订单不变";
        long now=p.level().getGameTime();
        var item=p.getMainHandItem();
        var world=p.level().dimension().location().toString();
        boolean confirm=command.equals("确认派工");
        if (!team.canManage(p.getUUID()) || p.isSpectator() || !p.isAlive() || item.isEmpty() || text.length()>200)
            return "请核对指挥权、样品和委托长度，未执行";
        String s=clean(text);
        boolean use=confirm || s.equals("查看提案") || old!=null && s.contains("改");
        if (use && (old==null || !team.commander.equals(old.team) || !old.world.equals(world)
                || now>=old.until || !CrewOrder.same(item,old.sample))) return "队伍、地点或样品变化，或草案过期，未执行";
        try {
            var plan=use ? s.contains("改")?revise(old.plan,s):old.plan : parse(p,team,item,s);
            var source=port(p,team,item,plan.origin,true);
            var signature=stamp(source);
            signature.putBoolean("KeepPump",team.workOrder.getBoolean("KeepPump"));
            var targets=new ArrayList<Port>();
            var worlds=new HashSet<String>();
            worlds.add(source.rule.getCompound("Depot").getString("World"));
            var report=new StringJoiner("，");
            for (var demand:plan.goals) {
                var dst=port(p,team,item,demand.name,false);
                var rule=dst.rule;
                var depot=rule.getCompound("Depot");
                if (!worlds.add(depot.getString("World"))) throw new RequestError("供需地点必须分属不同维度");
                if (plan.days<0 && demand.target>0 && FreightTerms.frozen(team,rule,now))
                    throw new RequestError("委托已停派，请重新核对");
                signature.put(demand.name,stamp(dst));
                targets.add(dst);
                String flight=rule.getCompound("Receipt").hasUUID("Sender")?"，已配船部分先核对签收":"";
                report.add(demand.name+"（"+dst.number+"）"+(demand.target==0?"撤回":rule.getInt("Target")+" → "+demand.target)
                        +(demand.target>0?stock(p,team,dst,item,demand.target,false):"")+flight);
            }
            if (use && !signature.equals(old.stamp)) return "仓口、权限或原单已变，整张提案未执行";
            var book=team.workOrder;
            int keep=Math.max(source.rule.getInt("Keep"),plan.keep);
            String note=item.getHoverName().getString()+" "+report+"。"+plan.origin+"（"+source.number+"）留 "+keep+stock(p,team,source,item,keep,true)
                    +((plan.pump || book.getBoolean("KeepPump"))?"，保留最后一个电动泵":"")
                    +"，缺电先保供氧，先送预计最早用完的基地"
                    +(plan.tonight?"，今夜前争取到货":"")+(plan.days>0?"，期限 "+plan.days+" 天":plan.days<0?"，沿用期限":"，长期");
            if (!confirm) {
                OPEN.put(p,new Draft(team.commander,world,item.copyWithCount(1),plan,signature,use?old.until:now+1200));
                return "提案 · "+note+"。已装船货继续签收，派工前复算在途和实存。"+Math.max(1,((use?old.until:now+1200)-now)/20)+" 秒内 /ia crew 确认派工";
            }
            // Do not freeze anything until the entire draft has been checked on the server thread.
            for (int i=0;i<targets.size();i++) {
                var rule=targets.get(i).rule;
                int quantity=plan.goals.get(i).target;
                PlanetNetwork.freeze(p.serverLevel(),team,rule);
                LunarPact.apply(team,p.getUUID(),new LunarPact.Pair(source.rule,rule),
                        new LunarPact.Terms(quantity,keep,plan.days,false),now,quantity==0);
                var pact=rule.getCompound("Pact");
                pact.putBoolean("Triage",true);
                if (plan.tonight) {
                    long time=Math.floorMod(p.serverLevel().getServer().overworld().getDayTime(),24000L);
                    pact.putLong("Due",now+(time<12000?12000:24000)-time);
                } else if (plan.days>=0) pact.remove("Due");
            }
            if (plan.pump) book.putBoolean("KeepPump",true);
            BandData.get(p.serverLevel()).setDirty();
            var office=book.getCompound("Office");
            return "已确认 · "+note+(!office.getBoolean("Run") || !office.getBoolean("Network")?"。工厂或联运未开，待队长开启":"");
        } catch (RequestError bad) {
            return bad.getMessage()+"。未执行";
        }
    }
}
