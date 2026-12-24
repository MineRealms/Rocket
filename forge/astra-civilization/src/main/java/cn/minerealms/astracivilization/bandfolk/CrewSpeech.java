package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Text is a request for a proposal. Only a second, authenticated action can submit it. */
final class CrewSpeech {
    private CrewSpeech() {}
    private static final Pattern NUMBER=Pattern.compile("[0-9]+");
    private static final Pattern GOODS=Pattern.compile("(铜|铁|锡|金|银|钢|铝|铅|镍|钨|铂|钛|青铜|黄铜|红铜|钴|锌)(线|杆|箔|板|块|粉)");
    private static final Pattern ALLOWED=Pattern.compile("进度|复盘|近况|(?:补货|统筹|联产|协作|月球) (?:[1-9]|[1-5][0-9]|6[0-4])|工厂 物品 [1-9][0-9]{0,3} [1-9][0-9]{0,3} [1-9]|设计 (?:手持|[一-鿿]{2,4}) [1-9][0-9]{0,6} (?:LV|MV|HV)");
    private static final Pattern CHANGE=Pattern.compile("(?:改为|改成|改到|换成|数量改成|数量改为)\\s*([1-9][0-9]?)\\s*(个|根|件|块|份)?");
    private static final Pattern RESERVE=Pattern.compile("(.+?)[，,。 ]*(仓库|原料箱|协作箱)(?:里)?(?:至少)?(?:留下|留|保留)([1-9][0-9]?)(?:个|根|件|块|份)?");
    private static final String TIP="主手拿样品。例：说 把这种补到16、说 长期低于8补到32、说 设计每分钟120根铜线MV、说 为什么停工";
    private static final Map<ServerPlayer,Proposal> POOL=new WeakHashMap<>();
    private static final Map<ServerPlayer,UUID> WAIT=new WeakHashMap<>();
    private record Proposal(UUID team,String world,long until,String action,ItemStack sample,String site,int minimum) {
        boolean valid(ServerPlayer p,BandData.Band b) {
            return team.equals(b.commander) && until>=p.level().getGameTime()
                    && world.equals(p.level().dimension().location().toString())
                    && CrewOrder.same(sample,p.getMainHandItem());
        }
    }
    static String parse(String phrase) {
        String s=phrase.replaceAll("\\s+","").toUpperCase(Locale.ROOT);
        if (s.isEmpty() || s.length()>160 || s.matches(".*(不要|取消|禁止|保留|留下|别|不许|不能|不准|先别|不用|拆|烧掉|负|[+./-]).*")) return "";
        var digits=NUMBER.matcher(s);
        if (!digits.find()) {
            if (s.matches(".*(近况|心情|家庭|家人|作息).*")) return "近况";
            if (s.matches(".*(为什么|停工|故障|诊断|原因|复盘|缺什么|停线).*")) return "复盘";
            if (s.matches(".*(进度|做完|还剩|完成了|谁在).*")) return "进度";
            return "";
        }
        if (digits.group().length()>7 || digits.group().startsWith("0")) return "";
        int a=Integer.parseInt(digits.group());
        if (s.matches(".*(长期|库存|保持|维持|低于).*") && !s.contains("每分钟")) {
            int b=a;
            if (digits.find()) {
                if (!s.matches(".*低于[0-9]+.*补到[0-9]+.*") || digits.group().length()>4) return "";
                b=Integer.parseInt(digits.group());
                if (digits.find()) return "";
            }
            if (b<a || b>4096) return "";
            return "工厂 物品 "+a+" "+b+" "+(s.contains("优先")?"9":"5");
        }
        if (digits.find()) return "";
        if (s.contains("每分钟") && a<=1000000) {
            var goods=GOODS.matcher(s);
            String target=goods.find()?goods.group():s.matches(".*(手持|这种|样品).*")?"手持":"";
            var volts=Pattern.compile("LV|MV|HV").matcher(s);
            String tier=volts.find()?volts.group():"LV";
            if (target.isEmpty() || volts.find() || s.contains("EV") || s.contains("IV")) return "";
            return "设计 "+target+" "+a+" "+tier;
        }
        if (a>64 || !s.matches(".*(补|生产|制作|合成|送|搬|加工|协作|联产|统筹).*")) return "";
        return (s.contains("月球")?"月球 ":s.matches(".*(统筹|自己想办法|自行安排).*")?"统筹 ":s.matches(".*(合成|协作|工作台).*")?"协作 ":
                s.matches(".*(联产|化工|多级).*")?"联产 ":"补货 ")+a;
    }

    private static void say(ServerPlayer p,String s) { p.sendSystemMessage(Component.literal(s)); }

    static void forget(ServerPlayer p) {
        POOL.remove(p);
        SupplyMission.forget(p);
        LunarPact.forget(p);
        WAIT.remove(p);
    }

    static int request(ServerPlayer p,BandData.Band band,String text) {
        var command=text.split("\\s+",2);
        String s=command.length<2?"":command[1].strip();
        var old=POOL.remove(p);
        WAIT.remove(p);
        if (SupplyMission.handles(p,command[0],s)) {
            LunarPact.forget(p);
            if (command[0].equals("问模型")) {
                SupplyMission.forget(p);
                say(p,"多地条件请用「说」生成可核对的草案，未执行");
                return 0;
            }
            say(p,SupplyMission.request(p,band,command[0],s));
            return 1;
        }
        SupplyMission.forget(p);
        if (LunarPact.handles(p,command[0],s)) {
            if (command[0].equals("问模型")) {
                LunarPact.forget(p);
                var terms=LunarPact.parse(s);
                if (terms==null) { say(p,"需要明确月球数量、地球保留量和缺电策略");return 0; }
                UUID token=UUID.randomUUID(),team=band.commander;
                var held=p.getMainHandItem().copy();
                var world=p.level().dimension();
                WAIT.put(p,token);
                say(p,LocalIntent.request(p,s,result->{
                    if (!WAIT.remove(p,token)) return;
                    var current=BandData.get(p.serverLevel()).managed(p.getUUID(),team);
                    if (current==null || !p.isAlive() || p.isSpectator() || !world.equals(p.level().dimension())
                            || !ItemStack.matches(held,p.getMainHandItem()) || !LunarPact.model(terms).equals(result)) {
                        say(p,"模型未核实全部条件或样品已变，未执行。可改用 说"); return;
                    }
                    say(p,LunarPact.request(p,current,"说",s));
                }));
                return 1;
            }
            say(p,LunarPact.request(p,band,command[0],s));
            return 1;
        }
        LunarPact.forget(p);
        if (command[0].equals("确认派工")) {
            if (old==null || !old.valid(p,band)) {
                say(p,"提案已过期，或队伍、样品、维度已变化。请重说"); return 0;
            }
            var previous=band.workOrder.getCompound("Job");
            if (previous.getBoolean("Active") && !old.action.startsWith("工厂 ")) {
                say(p,"本队有在途订单，请先核对进度。没有替换或取消旧单"); return 0;
            }
            if (old.minimum>0 && !band.workOrder.contains(old.site)) {
                say(p,"保留仓已解绑，未下单");return 0;
            }
            int status=CrewOrders.command(p,old.action,band.commander);
            var issued=band.workOrder.getCompound("Job");
            if (old.minimum>0 && issued!=previous && issued.getBoolean("Active") && !previous.getBoolean("Active")
                    && issued.hasUUID("Issuer") && p.getUUID().equals(issued.getUUID("Issuer"))) {
                issued.putString("ProtectedSource",old.site);
                issued.putInt("ProtectedQuantity",old.minimum);
                say(p,"本单保留 "+old.site+" 中同种样品 "+old.minimum+" 件，原有更高保留量继续生效");
            }
            return status;
        }
        if (command[0].equals("放弃提案")) { say(p,"已放弃本次提案，原订单保留"); return 1; }
        var edit=CHANGE.matcher(s);
        if (edit.matches() || s.matches("上次说的是什么|查看提案|刚才的提案")) {
            if (old==null || !old.valid(p,band)) { say(p,"没有匹配样品的有效提案，请重新说明");return 0; }
            String act=old.action;
            if (edit.matches()) {
                if (act.startsWith("工厂 ")) {say(p,"长期单要重新指明下限与目标");return 0;}
                act=act.split(" ")[0]+" "+edit.group(1);
            }
            return propose(p,band,act,old.site,old.minimum);
        }
        var keep=RESERVE.matcher(s);
        if (keep.matches()) {
            String action=parse(keep.group(1));
            if (!action.matches("(统筹|补货|联产|协作) [0-9]+") || !band.workOrder.contains(keep.group(2))) {
                say(p,"请先登记要保留的箱子并说明目标。只保留主手这种物品");return 0;
            }
            return propose(p,band,action,keep.group(2),Integer.parseInt(keep.group(3)));
        }
        if (command[0].equals("问模型") && !s.isEmpty()) {
            if (s.matches(".*(留|不要|取消|禁止|别|不许|不准|不准许|拆除|/).*")) {
                say(p,"这条含额外限制，请拆开说明，未提交");return 0;
            }
            UUID token=UUID.randomUUID(),team=band.commander;
            var item=p.getMainHandItem().copy();
            WAIT.put(p,token);
            say(p,LocalIntent.request(p,s,result->{
                if (!WAIT.remove(p,token)) return;
                var current=BandData.get(p.serverLevel()).managed(p.getUUID(),team);
                if (current==null || !p.isAlive() || p.isSpectator() || !ItemStack.matches(item,p.getMainHandItem())) {
                    say(p,"队伍权限或样品已变化，未下单"); return;
                }
                if (!matchesQuantity(s,result)) {
                    say(p,"模型回复的数量与原话不符，未提交"); return;
                }
                propose(p,current,result,"",0);
            }));
            return 1;
        }
        return propose(p,band,parse(s),"",0);
    }

    static boolean matchesQuantity(String text,String result) {
        var numbers=NUMBER.matcher(text);
        if (!numbers.find()) return result.equals("进度") || result.equals("复盘") || result.equals("近况");
        return Arrays.asList(result.split(" ")).contains(numbers.group()) && !numbers.find();
    }

    private static int propose(ServerPlayer p,BandData.Band b,String action,String site,int minimum) {
        if (action==null || !ALLOWED.matcher(action).matches()) { say(p,"未理解全部条件，未派工。"+TIP);return 0; }
        if (action.equals("进度") || action.equals("复盘") || action.equals("近况")) return CrewOrders.command(p,action,b.commander);
        if (action.startsWith("设计 ")) return LineOrders.command(p,b,action.split(" "));
        ItemStack sample=p.getMainHandItem();
        if (sample.isEmpty()) { say(p,TIP);return 0; }
        POOL.put(p,new Proposal(b.commander,p.level().dimension().location().toString(),p.level().getGameTime()+1200,
                action,sample.copyWithCount(1),site,minimum));
        say(p,"提案 · "+sample.getHoverName().getString()+" · "+action+
                (action.startsWith("工厂")?"（长期下限、目标、优先级）":"（按交付总数补足）")
                +(minimum>0?" 本单 "+site+" 保留同样品 "+minimum+" 件":"")
                +"。用 说 改成24 调整，尚未执行，60 秒内 /ia crew 确认派工，或 /ia crew 放弃提案");
        return 1;
    }
}
