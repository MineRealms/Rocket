package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import java.util.regex.Pattern;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.*;
import net.minecraftforge.fml.ModList;
import static cn.minerealms.astracivilization.bandfolk.BandData.*;

final class CrewOrders {
    static final Set<String> SITES = StationWatch.sites(FactoryFleet.sites(Set.of(Workshop.BOX,WorkshopFurnace.KEY,LineOrders.BOX,"仓库","仓库2","仓库3","食物箱","原料箱","成品仓","交付箱","机器","发电机","维护仓","工具箱",
            "备件箱","输入箱","输出箱","集合点","基地仓","供氧机","安全点","月面维护仓","月面机器","月球维修箱","后备箱","后备箱2",Demand.MARKET,"机器2","机器3","值守站","避难点")));
    private static final Pattern TARGET = Pattern.compile("(?:补到|月球需要|生产|补货|月球|协作|联产)\\s*(\\d{1,2})(?!\\d)");
    private static int reply(ServerPlayer player,String msg) {
        player.sendSystemMessage(Component.literal(msg));
        return 1;
    }

    private static final List<String> QUESTIONS=List.of("心情","需要什么","打算做什么","刚才发生了什么","我能帮忙吗","安慰","思考","人生");
    private static String question(String text) {
        var line=text.startsWith("说 ")?text.substring(2).strip():text;
        if (line.endsWith("？") || line.endsWith("?")) line=line.substring(0,line.length()-1);
        if (line.equals("怎么了") || line.equals("你怎么了")) return "心情";
        if (line.equals("你需要什么")) return "需要什么";
        return QUESTIONS.contains(line)?line:text;
    }

    static int command(ServerPlayer p,String message) {
        return command(p,message,null);
    }

    static int bindMaterials(ServerPlayer p,Band band) {
        return command(p,LineOrders.BOX,band.commander);
    }

    static int command(ServerPlayer p,String message,UUID commander) {
        if (p.isSpectator() || !p.isAlive()) return 0;
        var level = p.serverLevel();
        if (message.equals("公共维护仓") || message.equals("捐胶带"))
            return ModList.get().isLoaded("gtceu") ? reply(p,WorkshopCare.register(p,message)) : reply(p,"需要 GTCEu");
        String contact=question(message.strip());
        if (contact.equals("对话")) {
            var choices=Component.literal("对准三格内的成年居民，点击提问。");
            for (String topic : QUESTIONS) {
                String title=topic.equals("心情")?"怎么了":topic;
                choices.append(Component.literal(" ["+title+"]").withStyle(style -> style
                        .withColor(net.minecraft.ChatFormatting.AQUA)
                        .withClickEvent(new net.minecraft.network.chat.ClickEvent(
                                net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND,"/ia crew "+topic))));
            }
            p.sendSystemMessage(choices);
            return 1;
        }
        if (contact.equals("资助") || contact.equals("近况") || QUESTIONS.contains(contact)) {
            var eye = p.getEyePosition();
            var ray = p.getViewVector(1).scale(3);
            var hit = ProjectileUtil.getEntityHitResult(p,eye,eye.add(ray),p.getBoundingBox().expandTowards(ray).inflate(1),
                    e -> e instanceof net.minecraft.world.entity.PathfinderMob && p.hasLineOfSight(e),9);
            if (hit == null || !(hit.getEntity() instanceof net.minecraft.world.entity.PathfinderMob mob)
                    || !mob.isAlive() || mob.getTarget()!=null || p.distanceToSqr(mob)>9)
                return reply(p,"请靠近并对准空闲居民");
            if (!contact.equals("资助")) {
                if (mob.isSleeping() || mob.isBaby()) return reply(p,"请等成年居民醒来再交谈");
                String report;
                if (mob instanceof HandEntity h) {
                    if (h.commander()!=null && BandData.get(level).managed(p.getUUID(),h.commander())==null)
                        return reply(p,"对方正在为其他队伍工作");
                    report=contact.equals("近况")?h.mind.social.report():h.mind.social.ask(p,contact);
                    if (contact.equals("刚才发生了什么") && !h.wasHired() && !report.isBlank()) {
                        var home=VillageRules.home(h);
                        if (home!=null && home.contains(p.blockPosition()) && home.contains(h.blockPosition())
                                && home.wanted.getOrDefault(p.getUUID(),0L)>level.getGameTime())
                            report="本城正在通缉你。"+report;
                    }
                } else {
                    String op=switch(contact) {
                        case "心情" -> "residentMood";
                        case "安慰" -> "residentComfort";
                        case "刚才发生了什么" -> "residentWitness";
                        case "需要什么" -> "residentNeeds";
                        case "打算做什么" -> "residentIntent";
                        case "我能帮忙吗" -> "residentOffer";
                        case "思考" -> "residentThinking";
                        case "人生" -> "residentBiography";
                        default -> "residentReport";
                    };
                    report=CrewSpace.call(op,level,mob.blockPosition(),mob,p.getUUID()).getString("Report");
                }
                return reply(p,report.isEmpty()?"对方现在不愿交谈":mob.getName().getString()+" · "+report);
            }
            boolean ok = mob instanceof HandEntity h
                    ? (h.commander()==null || BandData.get(level).managed(p.getUUID(),h.commander())!=null)
                        && h.mind.social.life.sponsor(p.getMainHandItem())
                    : CrewSpace.call("sponsor",level,mob.blockPosition(),mob,p.getUUID()).getBoolean("Ok");
            if (ok) p.getInventory().setChanged();
            return reply(p,ok ? "已资助一件私人生产或采购物资" : "请检查权限、背包和普通小麦、铜粒、铜块或绿宝石样品");
        }
        var data = BandData.get(level);
        var band = data.managed(p.getUUID(),commander);
        if (band == null) {
            CrewSpeech.forget(p);
            return reply(p,"仅队长或已授权的管理员能派单");
        }
        var book = band.workOrder;
        var job = book.getCompound("Job");
        String text = message.strip();
        var words = text.split("\\s+");
        if (Set.of("说","问模型","确认派工","放弃提案").contains(words[0])) return CrewSpeech.request(p,band,text);
        if (words[0].equals("共仓")) return reply(p,DockPermit.command(p,band,words));
        if (words[0].equals("合同")) {
            String msg=FreightTerms.configure(band,p.getUUID(),words,level.getGameTime());
            if (words.length==3 && words[1].equals("暂停") && msg.startsWith("合同暂停")) {
                var rules=book.getCompound("Office").getList("Rules",10);
                PlanetNetwork.freeze(level,band,rules.getCompound(Integer.parseInt(words[2])-1));
            }
            data.setDirty();
            return reply(p,msg);
        }
        if (text.equals("供氧优先 开") || text.equals("供氧优先 关")) {
            book.putBoolean("AirFirst",text.endsWith("开"));
            BandData.get(level).setDirty();
            return reply(p,"供氧优先已"+(text.endsWith("开")?"启用，告急时延后本维度新加工批次":"关闭"));
        }
        if (words[0].equals("推演")) return reply(p,ModList.get().isLoaded("gtceu")
                ?FactoryAdvice.preview(level,p.getMainHandItem(),words):"配方推演需要 GTCEu");
        if (words[0].equals("核实")) return reply(p,StockInquiry.request(p,band,words));
        if (text.equals("为什么")) return reply(p,WorkEvidence.explain(band,level.getGameTime()));
        if (words[0].equals("复盘") || words[0].equals("诊断")) return reply(p,FactoryReview.report(book));
        if (words[0].equals("教学")) return reply(p,FieldTeaching.command(p,band,words));
        if (words[0].equals("基地")) return reply(p,ModList.get().isLoaded("gtceu") && ModList.get().isLoaded("immersiveastra")
                ?PlanetSupply.configure(p,band,words):"基地联运需要 GTCEu 和 Immersive Astra");
        if (words[0].equals("工厂")) return reply(p,ModList.get().isLoaded("gtceu")
                ?FactoryOffice.configure(p,band,words):"工厂调度需要 GTCEu");
        if (LineOrders.handles(words[0])) return LineOrders.command(p,band,words);
        if (words[0].equals("并线") || words[0].equals("流体")
                || words[0].equals("联产") && job.getBoolean("Active")) return reply(p,FactoryFleet.order(p,band,words));
        if (text.equals("共享仓口 开") || text.equals("共享仓口 关")) {
            if (job.getBoolean("Active")) return reply(p,"请先结束现有订单");
            book.putBoolean("SharePorts",text.endsWith("开"));
            book.putUUID("ShareIssuer",p.getUUID());
            data.setDirty();
            return reply(p,text+"。共用仓口会按批次排队，仅限本队登记且空闲的控制器");
        }
        if (words.length==2 && words[0].equals("进度")) return reply(p,describe(FactoryFleet.lane(job,words[1])));
        if (text.equals("进度")) return reply(p,summary(book)+Demand.report(book)+Response.report(book));
        if (words[0].equals("协作借料"))
            return reply(p,WorkshopRelief.grant(p,band,words.length==2?words[1]:""));
        if (text.equals("互助") || text.equals("收回互助")) return reply(p,Response.register(p,band,text.equals("互助"),0));
        if (words.length==2 && words[0].equals("互助供料") && words[1].matches("[1-9][0-9]?"))
            return reply(p,Response.register(p,band,true,Integer.parseInt(words[1])));
        if (StationWatch.STATIONS.contains(text) || StationWatch.SHELTERS.contains(text) || (FactoryFleet.machine(text) && !text.equals("机器")) || text.startsWith("流体交付罐") && SITES.contains(text)) {
            if (!(p.pick(6,1,false) instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK)
                return reply(p,"请指向要登记的设备或避难点地板");
            return reply(p,Response.bind(p,band,text,hit));
        }
        if (text.equals("停供")) {
            var result=Demand.configure(band,p.getUUID(),words,ItemStack.EMPTY);
            data.setDirty();
            return reply(p,result);
        }
        if (text.equals("换装")) return reply(p,CrewSpace.resupply(p,band));
        if (text.equals("登船") || text.equals("确认发射"))
            return reply(p,CrewSpace.board(p,band));
        var board=job;
        if (board.contains("Lanes") && (words[0].equals("取消") || words[0].equals("批次上限"))) {
            boolean cancel=words[0].equals("取消");
            int expected=cancel?2:3;
            if (words.length==expected) job=FactoryFleet.lane(board,words[1]);
            else if (words.length==expected-1 && FactoryFleet.jobs(board).size()==1) job=FactoryFleet.lane(board,"1");
            else return reply(p,"请指定工线号，使用 取消 号 或 批次上限 号 总数");
            if (!job.getBoolean("Active")) return reply(p,"这条工线没有进行中的订单");
            if (!cancel) words=new String[]{"批次上限",words[words.length-1]};
        }
        if (words[0].equals("取消") && (words.length==1 || board.contains("Lanes"))) {
            if (job.getString("Stage").equals("飞行")) return reply(p,"请先安全着陆");
            if (!job.getBoolean("Active")) return reply(p,"没有进行中的订单");
            for (String slot : LineSite.allActors(job)) {
                var actor = job.getCompound(slot);
                if (!actor.hasUUID("Worker")) continue;
                boolean present=false;
                for (var world : level.getServer().getAllLevels())
                    if (resolve(world,band,actor.getUUID("Worker")) instanceof HandEntity h) {
                        present=true;
                        if (h.isPassenger()) return reply(p,"请先安排乘员安全离舱");
                    }
                if (!present && band.hands.containsKey(actor.getUUID("Worker")))
                    return reply(p,"携货伙计未加载，为保留货物请先到达所在区块");
            }
            var lot=job.getCompound("Industrial").getCompound("Lot");
            if (lot.hasUUID("Ticket")) {
                if (!ModList.get().isLoaded("gtceu") || !level.dimension().location().toString().equals(lot.getString("World"))
                        || !level.hasChunkAt(BlockPos.of(lot.getLong("At")))) return reply(p,"请在机器所在维度加载设备后再取消");
                if (!CycleReceipt.release(level,lot)) return reply(p,"请加载相关的共享仓口和控制器后再取消");
            }
            if (job.hasUUID("Rule")) {
                var rule=FactoryOffice.rule(book,job);
                if (!PlanetNetwork.bound(rule)) {
                    var rows=book.getCompound("Office").getList("Rules",10);
                    var id=job.getUUID("Rule");
                    rows.removeIf(r->((CompoundTag)r).getUUID("Id").equals(id));
                }
            }
            if (job.contains("Threshold")) book.remove("StockRules");
            job.putBoolean("Active",false);
            job.putString("Stage","取消");
            FactoryFleet.refresh(board);
            for (String slot : LineSite.allActors(job)) {
                var actor = job.getCompound(slot);
                if (actor.hasUUID("Worker")) for (var world : level.getServer().getAllLevels())
                    if (resolve(world,band,actor.getUUID("Worker")) instanceof HandEntity h) h.jobs.releaseFreight(h);
            }
            job.remove("Workshop");
            job.getCompound("A").remove("Claim");
            Workshop.HELPERS.forEach(job::remove);
            data.setDirty();
            return reply(p,"订单停止，已领物资在各自脚边掉落，机器内的批次仍由机器处理");
        }
        if (SITES.contains(text)) {
            if (text.equals(LineOrders.BOX) && !ModList.get().isLoaded("gtceu")) return reply(p,"建造产线需要 GTCEu");
            if (!(p.pick(6,1,false) instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK)
                return reply(p,"请对准要登记的方块");
            var pos = hit.getBlockPos();
            boolean backup = text.equals("后备箱") || text.equals("后备箱2") || text.equals(Workshop.BOX) || text.equals(Demand.MARKET);
            if (text.equals(Demand.MARKET) && (!level.getBlockState(pos).is(net.minecraft.world.level.block.Blocks.BARREL)
                    || !sameDimensionAdjacent(book.getCompound(Workshop.BOX),level,pos)))
                return reply(p,"请指向与协作箱水平相邻的独立寄售木桶");
            if ((text.equals(LineOrders.BOX) || backup) && (!level.mayInteract(p,pos) || HandStorage.locked(level,pos)
                    || HandStorage.streetBin(level,pos) || !(level.getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.ChestBlock
                    || level.getBlockState(pos).is(net.minecraft.world.level.block.Blocks.BARREL))))
                return reply(p,"请用获准使用、未上锁的普通箱子或木桶");
            if (text.equals(WorkshopFurnace.KEY) && (!level.getBlockState(pos).is(net.minecraft.world.level.block.Blocks.FURNACE)
                    || !level.mayInteract(p,pos) || HandStorage.locked(level,pos)
                    || !book.contains(Workshop.BOX) || !sameDimensionAdjacent(book.getCompound(Workshop.BOX),level,pos)))
                return reply(p,"请对准紧贴协作箱水平侧面的专用普通熔炉，确保未上锁");
            boolean local = text.startsWith("月面") || Set.of("基地仓","供氧机","安全点","月球维修箱").contains(text);
            if (local && !CrewSpace.moon(level)) return reply(p,"请在月球基地登记");
            if (job.getBoolean("Active") && (text.equals("输入箱") || text.equals("输出箱"))
                    && (ProductionChain.depth(job)>0 || job.getBoolean("Process"))) return reply(p,"多级转运中，暂不能更改外接箱");
            if (job.getBoolean("Active") && !local && !Set.of("输入箱","输出箱","工具箱","备件箱","食物箱").contains(text))
                return reply(p,"本单进行中，不能改绑生产地点");
            if (!CrewSpace.mayUse(level,pos,band.commander)) return reply(p,"基地未授权");
            for (var other : data.bands()) {
                if (other==band || other.workOrder.isEmpty()) continue;
                if (PlanetSupply.claimed(other,level,pos)) return reply(p,"已登记给其他基地");
                for (String key : SITES)
                    if (samePlace(other.workOrder.getCompound(key),level,pos)) return reply(p,"此处已登记给其他队伍");
            }
            if (job.getBoolean("Active") && text.equals(job.getString("ToolBox"))
                    && pos.asLong()!=job.getLong("ToolHome")) return reply(p,"剪线钳尚未归还，请保留原工具箱");
            if (text.contains("箱") || text.startsWith("仓库") || text.endsWith("品仓") || text.equals("基地仓")) {
                if (HandStorage.forOrder(level,band,pos) == null) return reply(p,"请选择有权使用的普通箱子或木桶");
                pos = BandService.canonical(level,pos).pos();
                if (backup && (net.minecraft.core.GlobalPos.of(level.dimension(),pos).equals(band.strongbox) || band.marks.containsKey(net.minecraft.core.GlobalPos.of(level.dimension(),pos))))
                    return reply(p,"后备箱和协作箱请与账箱、分类箱分开");
                for (String other : SITES) if (!other.equals(text) && samePlace(book.getCompound(other),level,pos))
                    return reply(p,"该位置已指定为" + other + "，请分开存放");
            }
            boolean generator=StationWatch.GENERATORS.contains(text);
            if (generator) {
                if (!ModList.get().isLoaded("gtceu") || !level.mayInteract(p,pos)
                        || !GeneratorCare.allowed(level,pos,hit.getDirection(),band.commander))
                    return reply(p,"请选择可授权的格雷单方块发电机流体输入面");
                for (String key:StationWatch.GENERATORS)
                    if (!key.equals(text) && samePlace(book.getCompound(key),level,pos))
                        return reply(p,"这里已登记为"+key+"，请指向另一台发电机");
            }
            bind(book,text,level,pos,hit.getDirection());
            if (generator) {
                book.getCompound(text).putUUID("Issuer",p.getUUID());
                data.setDirty();
                return reply(p,"已授权"+text+"输入面 "+pos.toShortString()+"。可另登记发电机2、发电机3。手持一桶匹配燃料对准互助成员 /ia crew 互助，空桶仍归携带者。");
            }
            data.setDirty();
            if (text.equals(Workshop.BOX)) return reply(p,"协作箱 "+pos.toShortString()+"，侧面贴工作台。已授权本队协作使用仓库和原料箱，支持格雷缺料求助。手持样品 /ia crew 协作 16");
            if (text.equals(Demand.MARKET)) return reply(p,"寄售木桶已登记，手持商品样品 /ia crew 采购 单价 总件数");
            if (backup) return reply(p,text+" "+pos.toShortString()+" 已授权施工取料和借工具。旁边放工作台可消耗圆石、铁锭和木棍制作镐或斧。");
            return reply(p,text+"  "+level.dimension().location()+" "+pos.toShortString()+" "+hit.getDirection());
        }
        if (job.getBoolean("Active") && job.getBoolean("Process") && words.length==2
                && words[0].equals("批次上限") && words[1].matches("[1-9][0-9]{0,2}")) {
            int cap=Integer.parseInt(words[1]);
            if (cap<=job.getInt("Cycles") || cap>256) return reply(p,"新上限须大于已完成批次，最多 256");
            job.putInt("Batches",cap);
            data.setDirty();
            return reply(p,summary(book));
        }
        if (job.getBoolean("Active") && !text.equals("心声")) return reply(p,summary(book));
        if (words.length==2 && words[0].equals("解绑") && SITES.contains(words[1])) {
            book.remove(words[1]); data.setDirty();
            return reply(p,"已解除 "+words[1]);
        }
        if (text.equals("清单重置")) {
            Demand.configure(band,p.getUUID(),new String[]{"停供"},ItemStack.EMPTY);
            book.remove("KeepPump");book.remove("Supplies"); book.remove("Keep");book.remove("First");book.remove("Second");
            data.setDirty();
            return reply(p,"已清空补给、保留量和人员选择");
        }
        if (text.equals("主办") || text.equals("协办") || text.equals("心声") || text.equals("分口粮")) {
            var look = p.getViewVector(1);
            var eye = p.getEyePosition();
            var hit = ProjectileUtil.getEntityHitResult(p,eye,eye.add(look.scale(10)),
                    p.getBoundingBox().expandTowards(look.scale(10)).inflate(1),
                    e -> e instanceof HandEntity h && band.commander.equals(h.commander()) && p.hasLineOfSight(h),100);
            if (hit == null) return reply(p,"请对准本队已雇佣伙计");
            var worker = (HandEntity)hit.getEntity();
            if (text.equals("心声")) return reply(p, worker.mind.report());
            if (text.equals("分口粮")) {
                if (!worker.isAlive() || p.distanceToSqr(worker) > 9 || !band.hands.containsKey(worker.getUUID()))
                    return reply(p, "请走到本队伙计三格以内");
                var item = p.getMainHandItem();
                if (!cn.minerealms.astracivilization.storage.NpcFood.eligible(item, worker))
                    return reply(p, "请手持可安全日常食用、未命名或保留的食物");
                if (!worker.provisions.canAddItem(item.copyWithCount(1))) return reply(p, "随身口粮已满");
                var left = worker.provisions.addItem(item.split(1));
                if (!left.isEmpty()) { item.grow(left.getCount()); return reply(p, "未能交付"); }
                p.getInventory().setChanged();
                return reply(p, "已交给" + worker.getName().getString() + "一份可分享的口粮");
            }
            book.putUUID(text.equals("主办") ? "First":"Second",hit.getEntity().getUUID());
            data.setDirty();
            return reply(p,text+"  "+hit.getEntity().getName().getString());
        }
        ItemStack sample = p.getMainHandItem();
        var policy = Demand.configure(band,p.getUUID(),words,sample);
        if (policy != null) { data.setDirty(); return reply(p,policy); }
        if (words.length == 3 && (words[0].equals("补给") || words[0].equals("保留"))) {
            boolean keep = words[0].equals("保留");
            boolean source = Set.of("仓库","仓库2","仓库3","原料箱","交付箱","工具箱","备件箱").contains(words[1])
                    || keep && Set.of("食物箱","后备箱","后备箱2",Workshop.BOX,Demand.MARKET).contains(words[1])
                    || keep && words[1].equals(LineOrders.BOX) && ModList.get().isLoaded("gtceu");
            if (!source
                    || sample.isEmpty() || !words[2].matches("[1-9][0-9]?")) return reply(p,"手持样品并指定地面来源和数量");
            int amount = Integer.parseInt(words[2]);
            if (!keep && amount > sample.getMaxStackSize()) return reply(p,"每种补给最多一组");
            String list = keep ? "Keep" : "Supplies";
            var rows = book.getCompound(list);
            if (rows.size() >= (keep ? 16 : 6)) return reply(p,"清单已满");
            var row = sample.copyWithCount(1).save(new CompoundTag());
            row.putString("Box",words[1]);
            row.putInt(keep ? "Min" : "Amount",amount);
            rows.put("S"+(rows.size()+1),row);
            book.put(list,rows);
            data.setDirty();
            return reply(p,words[0]+" "+words[1]+" "+sample.getHoverName().getString()+"×"+amount);
        }
        boolean adaptive=words[0].equals("统筹");
        if (adaptive) {
            if (words.length!=2 || !words[1].matches("[1-9][0-9]?") || Integer.parseInt(words[1])>64)
                return reply(p,"手持目标样品 /ia crew 统筹 目标数（1 至 64）");
            boolean industrial=book.contains("机器") && ModList.get().isLoaded("gtceu");
            if (!industrial && !book.contains(Workshop.BOX)) return reply(p,"请先登记协作箱或格雷机器");
            text=(industrial?"联产 ":"协作 ")+words[1];
        }
        boolean process=text.startsWith("联产");
        if (process && (!ModList.get().isLoaded("gtceu") || !book.contains("机器")
                || book.contains("输入箱") || book.contains("输出箱")))
            return reply(p,"联产需要 GTCEu 和直接登记的机器，请解除外接输入箱、输出箱");
        if (process && (words.length<2 || words.length>3 || !words[1].matches("[1-9][0-9]?")
                || words.length==3 && (!words[2].matches("[1-9][0-9]{0,2}") || Integer.parseInt(words[2])>256)))
            return reply(p,"手持样品 /ia crew 联产 目标数量 [总批次上限1–256]");
        boolean cooperate = text.startsWith("协作");
        if (cooperate && (!book.contains(Workshop.BOX) || !WorkshopRecipes.plain(sample)))
            return reply(p,"请先登记 /ia crew 协作箱，再拿普通可堆叠的样品输入 /ia crew 协作 16");
        boolean moon = !cooperate && (text.startsWith("月球") || text.contains("送到月球") || text.contains("送去月球"));
        var target = TARGET.matcher(text);
        boolean freightOnly = text.equals("月球") || text.startsWith("你们两个把维修物资送到月球");
        if (!target.find() && !freightOnly)
            return reply(p,"/ia crew 蓝图 查看产线建造，登记仓库、协作箱、交付箱、机器等。手持样品 /ia crew 协作 16、联产 16 32、推演 4、并线 8 16、流体 1000 4、补货 16 或月球 16。另有主办、协办、补给 工具箱 1、保留 备件箱 1、进度、登船、取消");
        int count = freightOnly ? 0 : Integer.parseInt(target.group(1));
        if (!freightOnly && (count<1 || sample.isEmpty() || count>sample.getMaxStackSize()))
            return reply(p,"主手拿目标样品，数量一组以内");
        if (moon && (!ModList.get().isLoaded("immersiveastra") || !book.contains("集合点")))
            return reply(p,"需要 Immersive Astra 和发射台集合点");
        if (moon && !CrewSpace.moonAvailable(level))
            return reply(p,"找不到已加载的月球维度，请核对 Immersive Astra 版本与月球绑定，尚未取货");
        if (!freightOnly && (!book.contains("交付箱") || !book.contains("仓库"))) return reply(p,"先登记交付箱和仓库");
        if (moon && book.getCompound("Supplies").isEmpty() && (freightOnly || text.contains("维修工具")))
            return reply(p,"请先手持维修器材登记 /ia crew 补给 工具箱 1");

        var hands = nearby(p,band);
        hands.sort(Comparator.comparing((HandEntity h) -> h.recovery.hungry())
                .thenComparingDouble(h -> score(h, book, moon)).thenComparing(HandEntity::getUUID));
        if ((moon || cooperate) && book.hasUUID("Second") && !book.hasUUID("First"))
            hands.sort(Comparator.comparing(h -> h.getUUID().equals(book.getUUID("Second"))));
        var a = select(hands,book,"First");
        var b = moon ? select(hands,book,"Second") : null;
        if (a == null || moon && b == null) return reply(p,"需要附近空闲且处于干活指令的已雇佣伙计，请检查所选人员");
        if (text.contains("备用泵") && text.contains("留")) book.putBoolean("KeepPump",true);
        start(band,p.getUUID(),a,b,freightOnly ? ItemStack.EMPTY : sample,count);
        if (adaptive) book.getCompound("Job").putBoolean("Adaptive",true);
        if (process) {
            book.getCompound("Job").putBoolean("Process",true);
            book.getCompound("Job").putInt("Batches",words.length==3 ? Integer.parseInt(words[2]) : 16);
        }
        if (cooperate) book.getCompound("Job").putBoolean("Cooperate",true);
        data.setDirty();
        return reply(p,summary(book));
    }

    static net.minecraft.world.entity.Entity resolve(ServerLevel level,Band band,UUID id) {
        var entity=level.getEntity(id);
        if (entity!=null) return entity;
        var member=band.hands.get(id);
        return member==null?null:member.newcomer(level,id,band.commander);
    }

    // For explicit assignments use the UUID index as well. A freshly added entity
    // can be in the level before its section joins nearby queries. Do not load chunks
    // or substitute another worker if the chosen worker is absent or unavailable.
    static List<HandEntity> nearby(ServerPlayer player,Band band) {
        var level=player.serverLevel();
        var bounds=player.getBoundingBox().inflate(32);
        var hands=level.getEntitiesOfClass(HandEntity.class,bounds,h->eligible(h,band));
        for (var slot:List.of("First","Second")) {
            var book=band.workOrder;
            if (book.hasUUID(slot) && resolve(level,band,book.getUUID(slot)) instanceof HandEntity hand
                    && !hands.contains(hand) && hand.getBoundingBox().intersects(bounds)
                    && level.hasChunkAt(hand.blockPosition()) && eligible(hand,band)) hands.add(hand);
        }
        return hands;
    }

    static boolean eligible(HandEntity h,Band band) {
        return !ColonyMigration.waiting(h) && free(h,band);
    }

    static boolean free(HandEntity h,Band band) {
        return h.isAlive() && !Response.onDuty(h) && !h.isPassenger() && !h.isLeashed() && !h.isTrading() && !h.recovery.urgent()
                && band.commander.equals(h.commander()) && band.hands.containsKey(h.getUUID())
                && band.effectiveOrder(h.getUUID()) == Order.WORK && !h.jobs.delivery.active()
                && !h.jobs.isCarrying() && h.jobs.freight.isEmpty();
    }

    private static double score(HandEntity h,CompoundTag book,boolean moon) {
        var target = book.getCompound(book.contains("交付箱")?"交付箱":"集合点");
        return CrewBrain.leader(h,BlockPos.of(target.getLong("At")),moon);
    }

    private static HandEntity select(List<HandEntity> workers,CompoundTag book,String key) {
        var chosen = workers.stream().filter(h->!book.hasUUID(key) || book.getUUID(key).equals(h.getUUID())).findFirst().orElse(null);
        workers.remove(chosen);
        return chosen;
    }

    private static boolean sameDimensionAdjacent(CompoundTag box,ServerLevel level,BlockPos pos) {
        var at=BlockPos.of(box.getLong("At"));
        return level.dimension().location().toString().equals(box.getString("World"))
                && at.getY()==pos.getY() && at.distManhattan(pos)==1;
    }

    static boolean samePlace(CompoundTag point,ServerLevel level,BlockPos pos) {
        return level.dimension().location().toString().equals(point.getString("World")) && point.getLong("At")==pos.asLong();
    }

    static void bind(CompoundTag book,String name,ServerLevel level,BlockPos pos,Direction face) {
        var point = new CompoundTag();
        point.putString("World",level.dimension().location().toString());
        point.putLong("At",pos.asLong());
        point.putInt("Face",face.get3DDataValue());
        book.put(name,point);
    }

    static void start(Band band,UUID issuer,HandEntity a,HandEntity b,ItemStack sample,int count) {
        band.workOrder.put("Job",build(band,issuer,a,b,sample,count));
    }

    static CompoundTag build(Band band,UUID issuer,HandEntity a,HandEntity b,ItemStack sample,int count) {
        var job = new CompoundTag();
        job.putUUID("Team",band.commander);
        job.putUUID("Issuer",issuer);
        job.putUUID("Id",UUID.randomUUID());
        job.putBoolean("Active",true);
        job.putBoolean("Moon",b!=null);
        job.putInt("Count",count);
        if (!sample.isEmpty()) job.put("Product",sample.copyWithCount(1).save(new CompoundTag()));
        job.putString("Stage",count>0?"清点":"装货");
        var supplies = band.workOrder.getCompound("Supplies").copy();
        // Assign urgent consumables first, favouring an EVA-ready courier. One stack per slot.
        int loadA = count > 0 ? 1 : 0, loadB = 0;
        int airA = b == null ? 0 : CrewSpace.air(a), airB = b == null ? 0 : CrewSpace.air(b);
        for (String key : supplies.getAllKeys().stream().sorted(Comparator.comparingInt(
                (String k)->priority(supplies.getCompound(k))).thenComparing(k->k)).toList()) {
            var row = supplies.getCompound(key);
            boolean urgent = priority(row)==0;
            double first = loadA*8 + (urgent && airA<90 ? 100:0);
            double second = loadB*8 + (urgent && airB<90 ? 100:0);
            var source = band.workOrder.getCompound(row.getString("Box"));
            if (b!=null && source.contains("At")) {
                var site = BlockPos.of(source.getLong("At"));
                first += Math.sqrt(a.blockPosition().distSqr(site))+a.mind.lessons.routeCost(a.blockPosition(),site)
                        +a.mind.lessons.colleague(a.getUUID(),WorkLessons.Job.HAUL);
                second += Math.sqrt(b.blockPosition().distSqr(site))+b.mind.lessons.routeCost(b.blockPosition(),site)
                        +b.mind.lessons.colleague(b.getUUID(),WorkLessons.Job.HAUL);
            }
            if (first<second || b==null) { row.putString("Carrier","A"); loadA++; }
            else { row.putString("Carrier","B"); loadB++; }
        }
        job.put("Supplies",supplies);
        for (var worker : b==null?List.of(a):List.of(a,b)) {
            worker.jobs.interrupt(worker);
            worker.getNavigation().stop();
            var actor = new CompoundTag();
            actor.putUUID("Worker",worker.getUUID());
            actor.putString("Name",worker.getName().getString());
            job.put(worker==a?"A":"B",actor);
        }
        return job;
    }

    private static int priority(CompoundTag row) {
        var sample = ItemStack.of(row);
        return net.minecraftforge.fluids.FluidUtil.getFluidContained(sample).isPresent()
                || row.getString("id").equals("gtceu:duct_tape") ? 0 : 1;
    }

    static String summary(CompoundTag book) {
        var j = book.getCompound("Job");
        return j.contains("Lanes") ? FactoryFleet.summary(j) : describe(j);
    }

    static String describe(CompoundTag j) {
        if (j.isEmpty()) return "尚无订单";
        if (j.contains("Line")) {
            var line=j.getCompound("Line");
            var worker=j.getCompound("A");
            return j.getString("Stage")+"  "+line.getString("Name")+"  已放置 "+j.getInt("Placed")+"/"
                    +line.getList("Cells",10).size()+"  "+worker.getString("Name")+" "+worker.getString("Location")
                    +"  "+worker.getString("Load")+" "+worker.getString("Message")+" "+worker.getString("Meal")+LineSite.summary(j)+Workshop.summary(j);
        }
        String result = j.getString("Stage")+"  目标 "+j.getInt("Count")+"  待交 "+j.getInt("Need")
                +"  完成批次 "+j.getInt("Cycles")+"/"+j.getInt("Batches")+"  基地实收 "+j.getInt("Delivered")+"  已投胶带 "+j.getInt("TapeUsed")
                +"  已补液 "+j.getInt("Filled")+" mB  "+j.getString("Readings");
        for (String role : CrewOrder.ROLES) {
            var a=j.getCompound(role);
            if (a.hasUUID("Worker")) result+="\n"+a.getString("Name")+" "+a.getString("Location")+" "+a.getString("Load")+" 氧气 "+a.getInt("Air")+" 秒 "+a.getString("Message")+" "+a.getString("Meal");
        }
        if (j.contains("Plan") && j.getBoolean("Active") && j.getInt("Need")>0)
            result+="\n"+j.getString("Plan");
        if (j.contains("Tank")) result+="  流体单位 mB  "+j.getString("Tank");
        if (j.getBoolean("Process")) result+="\n联产累计实收目标 "+(j.contains("Tank")?j.getInt("DeliveredMB")+" mB":j.getInt("ProcessMade")+" 件")
                +"，未命中 "+j.getInt("Misses")
                +" 批，已注入 "+j.getLong("LiquidIn")+" mB，输出仓新增 "+j.getLong("LiquidOut")+" mB";
        if (j.contains("FuelReport")) result+="\n"+j.getString("FuelReport");
        if (j.contains("Partner")) result+="\n协产成员 "+j.getString("Partner");
        if (j.contains("Spent")) result+="  采购支出 "+j.getInt("Spent")+" 绿宝石";
        if (j.contains("BaseTaken")) result+="  基地领用 "+j.getInt("BaseTaken")+" 件";
        return result+Workshop.summary(j)+ProductionChain.report(j);
    }

    private CrewOrders() {}
}
