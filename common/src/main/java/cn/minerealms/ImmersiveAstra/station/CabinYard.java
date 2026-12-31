package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.station.StationTopology.Port;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenterMachine;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import java.util.*;

/** One serialized construction order per station. No client-supplied recipes or placement lists. */
public final class CabinYard {
    // Two single-window adapters on the starter hull. No late-game upper deck prerequisite.
    static final List<Port> STARTER=List.of(new Port(new BlockPos(-1,2,15),Direction.WEST,true),
            new Port(new BlockPos(5,2,15),Direction.EAST,true));
    Job job;
    int solar;
    private static final char MOTOR='M';
    private static final Map<ServerPlayer,Integer> last=new WeakHashMap<>();
    static final class Job {
        UUID builder;
        final StationAnnex wing;
        final CabinDesign.Shape geometry;
        final List<Map.Entry<BlockPos,Character>> work;
        final Map<Item,Integer> missing=new LinkedHashMap<>();
        final Map<Item,Integer> paid=new LinkedHashMap<>();
        int revision;
        BlockPos supply;
        final CabinSupply input=new CabinSupply();
        Item material(char part){
            Item item=part==MOTOR?CabinPlatform.arm(wing.design.tier()):CabinPlatform.block(part).asItem();
            return part=='W' && item==Items.AIR ? Items.GLASS : item;
        }
        Map<Item,Integer> returns(){
            // Never reimburse placed cells, including blocks removed by another player.
            var remaining=new LinkedHashMap<>(paid);
            for(int i=0;i<cursor;i++)remaining.computeIfPresent(material(work.get(i).getValue()),(key,n)->n<=1?null:n-1);
            return remaining;
        }
        final List<BlockPos> rail;
        int cursor, arms, step;
        boolean relocating, railConflict;
        boolean paused;
        Component status=Component.translatable("ia.ui.yard.prepare");
        Job(UUID owner,StationAnnex a,int count){
            builder=owner; wing=a; arms=Math.min(3,Math.max(1,count));
            rail=CabinRail.path(wing);
            geometry=a.design.generate(a.parent(),a.roll);
            var parts=new LinkedHashMap<BlockPos,Character>();
            var attachments=a.design.fittings(a.parent(),a.roll,arms);
            attachments.forEach((p,part)->{if(part==MOTOR)parts.put(p,part);});
            parts.putAll(geometry.walls());
            parts.putAll(attachments);
            work=List.copyOf(parts.entrySet());
            for(var cell:work){
                var part=cell.getValue();
                Item item=material(part);
                if(item==Items.AIR)throw new IllegalArgumentException("Unavailable cabin part "+part);
                missing.merge(item,1,Integer::sum);
            }
            if(STARTER.contains(a.parent()))missing.merge(CabinPlatform.block('P').asItem(),CabinPlatform.wideStarter(a) ? 9 : 1,Integer::sum);
            if(a.battery>0) missing.put(CabinPlatform.battery(),4);
        }
        boolean supplied(){return missing.values().stream().allMatch(n->n==0);}
        int eu(){return 128 << (wing.design.tier()*2);}
    }
    void save(CompoundTag root){
        if(job==null)return;
        var t=new CompoundTag();
        t.putUUID("Builder",job.builder); t.put("Wing",job.wing.save());
        t.putInt("Cursor",job.cursor); t.putInt("Arms",job.arms); t.putBoolean("Paused",job.paused);
        var missing=new CompoundTag();
        job.missing.forEach((item,n)->missing.putInt(BuiltInRegistries.ITEM.getKey(item).toString(),n));
        t.put("Missing",missing);
        var paid=new CompoundTag();
        job.paid.forEach((item,n)->paid.putInt(BuiltInRegistries.ITEM.getKey(item).toString(),n));
        t.put("Paid",paid);t.putInt("Revision",job.revision);
        if(job.supply!=null)t.putLong("SupplyBus",job.supply.asLong());
        t.putInt("Rail",job.step);
        if(job.railConflict)t.putBoolean("RailConflict",true);
        t.putBoolean("Relocating",job.relocating);
        job.input.save(t);
        root.put("CabinJob",t);
    }
    void load(CompoundTag root){
        if(!root.contains("CabinJob"))return;
        var t=root.getCompound("CabinJob");
        var next=new Job(t.getUUID("Builder"),StationAnnex.load(t.getCompound("Wing")),t.getInt("Arms"));
        next.cursor=Math.min(next.work.size(),Math.max(0,t.getInt("Cursor")));
        next.paused=t.getBoolean("Paused");
        var missing=t.getCompound("Missing");
        next.revision=t.getInt("Revision");
        if(t.contains("SupplyBus",4))next.supply=BlockPos.of(t.getLong("SupplyBus"));
        int step=t.getInt("Rail");
        next.railConflict=t.getBoolean("RailConflict") || step<0 || step>=next.rail.size();
        if(!next.railConflict)next.step=step;
        next.relocating=t.getBoolean("Relocating");
        next.input.load(t);
        var paid=t.getCompound("Paid");
        next.missing.replaceAll((item,n)->{
            var id=BuiltInRegistries.ITEM.getKey(item).toString();
            int left=missing.contains(id,3)? Math.max(0,Math.min(n,missing.getInt(id))):n;
            int count=Math.min(n-left,paid.getInt(id));
            if(count>0)next.paid.put(item,count);
            return left;
        });
        job=next;
    }
    public long reading(String key){
        if(job==null)return 0;
        return switch(key){
            case "yard_active" -> job.paused?0:1;
            case "yard_done" -> job.cursor;
            case "yard_total" -> job.work.size();
            case "yard_missing" -> job.missing.values().stream().mapToLong(Integer::longValue).sum();
            default -> 0;
        };
    }
    int capacity(int base,List<StationAnnex> wings){
        long sum=base;
        for(var a:wings) if(a.operational && a.battery>0)sum+=a.cells.capacity(a.battery);
        return (int)Math.min(2_000_000_000L,sum);
    }
    static int take(ServerPlayer player,Item item,int count){
        if(player.isCreative())return count;
        int left=count;
        for(var stack:player.getInventory().items){
            if(left==0)break;
            if(!stack.is(item))continue;
            int n=Math.min(left,stack.getCount());
            left-=n;
            stack.shrink(n);
        }
        player.getInventory().setChanged();
        return count-left;
    }
    static boolean canPay(ServerPlayer p,Item item,int n){
        return p.isCreative() || p.getInventory().items.stream().filter(s->s.is(item)).mapToInt(ItemStack::getCount).sum()>=n;
    }
    public static void ground(ServerPlayer player,TelemetryCenterMachine machine){
        if(machine==null || !machine.canDesign(player) || !player.mayBuild() || player.isSpectator()){
            player.displayClientMessage(Component.translatable("ia.ui.yard.near"),true);
            return;
        }
        var t=new CompoundTag();
        t.putLong("Center",machine.getPos().asLong());
        t.putInt("Limit",Math.max(0,Math.min(2,machine.workflowTier()-4)));
        player.closeContainer();
        CabinPlatform.send(player,t);
    }
    static ItemStack issue(ServerLevel level,CabinDesign d){
        var ledger=CabinPlatform.Ledger.get(level);
        var id=UUID.randomUUID();
        var t=d.save();
        t.putUUID("coreId",id);
        ledger.outstanding.put(id,d);
        ledger.setDirty();
        return CabinPlatform.write(t);
    }
    private static void fabricate(ServerPlayer p,CompoundTag t){
        var at=BlockPos.of(t.getLong("Center"));
        var d=CabinDesign.read(t.getCompound("Spec"));
        if(!at.closerToCenterThan(p.position(),8) || !p.level().hasChunkAt(at)
                || !(MetaMachine.getMachine(p.level(),at) instanceof TelemetryCenterMachine m)
                || !m.canDesign(p) || m.workflowTier()<4+d.tier())return;
        if(!canPay(p,CabinPlatform.blank(),1)||!canPay(p,CabinPlatform.sensor(d.tier()),1)||p.getInventory().getFreeSlot()<0){
            p.displayClientMessage(Component.translatable("ia.ui.yard.needs"),false);
            return;
        }
        take(p,CabinPlatform.blank(),1);take(p,CabinPlatform.sensor(d.tier()),1);
        var stack=issue(p.serverLevel(),d);
        p.getInventory().add(stack);
        p.displayClientMessage(Component.translatable("ia.ui.yard.sealed", d.title()),false);
    }
    static void handle(ServerPlayer p,CompoundTag t){
        if(p.isSpectator() || !p.mayBuild() || last.getOrDefault(p,-10)+2>p.tickCount)return;
        last.put(p,p.tickCount);
        if(t.contains("Terminal",4)){TerminalService.handle(p,t);return;}
        try{
            if(t.contains("Center",4)){fabricate(p,t);return;}
            var site=CabinPlatform.current(p);
            if(site==null || !t.hasUUID("Site") || !site.id.equals(t.getUUID("Site")))return;
            Component msg=site.yard.apply(p,site,t);
            show(p,site,msg,t.getBoolean("Poll"));
        }catch(IllegalArgumentException ex){p.displayClientMessage(Component.translatable("ia.ui.yard.invalid"),true);}
    }
    /** Stable one-to-one key for the bounded dimensions. Serial numbers remain unique per core. */
    public static String specKey(ItemStack stack) {
        if(!stack.is(CabinPlatform.core()))return "";
        var t=CabinPlatform.data(stack);
        if(!t.hasUUID("coreId"))return "";
        try {
            var d=CabinDesign.read(t);
            var expected=d.save();
            expected.putUUID("coreId",t.getUUID("coreId"));
            if(!expected.equals(t))return "";
            int bits=d.generation()<<16 | d.radius()<<12 | d.depth()<<7 | d.tier()<<5
                    | d.kind()<<3 | (d.box()?2:0) | (d.throughTail()?1:0);
            return "spec:"+Integer.toHexString(bits);
        } catch(IllegalArgumentException invalid) {return "";}
    }
    static boolean matches(ServerLevel level,ItemStack stack){
        if(!stack.is(CabinPlatform.core()))return false;
        var tag=CabinPlatform.data(stack);
        if(!tag.hasUUID("coreId"))return false;
        var d=CabinPlatform.Ledger.get(level).outstanding.get(tag.getUUID("coreId"));
        if(d==null)return false;
        var expected=d.save();
        expected.putUUID("coreId",tag.getUUID("coreId"));
        return tag.equals(expected);
    }
    private static boolean eligible(CabinPlatform site,ServerPlayer player){
        if(player==null || player.serverLevel()!=site.level || !player.isAlive())return false;
        var current=CabinPlatform.current(player);
        return current!=null && site.id.equals(current.id);
    }
    Component apply(ServerPlayer p,CabinPlatform site,CompoundTag t){
        var action=t.getString("Do");
        if(action.isEmpty())return null;
        if((action.equals("Start")||action.equals("Upgrade"))&&!site.ready())return Component.translatable("ia.ui.yard.offline");
        if(action.equals("Start")){
            if(job!=null || site.wings.size()>=32)return Component.translatable("ia.ui.yard.limit");
            var port=site.ports().stream().filter(v->v.lower().asLong()==t.getLong("Port")).findFirst().orElse(null);
            if(port==null || !t.hasUUID("coreId"))return Component.translatable("ia.ui.yard.busy");
            var id=t.getUUID("coreId");
            for(var stack:p.getInventory().items){
                if(!matches(site.level,stack))continue;
                var data=CabinPlatform.data(stack);
                if(!id.equals(data.getUUID("coreId")))continue;
                var wing=StationAnnex.custom(port,CabinDesign.read(data),t.getInt("Roll"),id);
                var next=new Job(p.getUUID(),wing,t.getInt("Arms"));
                var reason=validate(site,next);
                if(reason!=null)return reason;
                var ledger=CabinPlatform.Ledger.get(site.level);
                ledger.outstanding.remove(id);
                ledger.setDirty();
                stack.shrink(1);
                job=next;
                fund(p);
                site.dirty();
                return Component.translatable("ia.ui.yard.locked", wing.design.title());
            }
            return Component.translatable("ia.ui.yard.missing");
        }
        if(action.equals("Upgrade") && t.hasUUID("Target")){
            for(var a:site.wings)if(a.battery>0 && t.getUUID("Target").equals(a.serial)){
                return CabinSupply.upgrade(site,p,a,-1);
            }
        }
        if(job==null || !t.hasUUID("Job") || !job.wing.serial.equals(t.getUUID("Job")))return Component.translatable("ia.ui.yard.changed");
        if(!t.contains("Revision",3)||job.revision!=t.getInt("Revision"))return Component.translatable("ia.ui.yard.refresh");
        boolean owner=site.s.owns(p.getUUID());
        if(action.equals("Assign")){
            if(!owner || !job.paused || !t.hasUUID("Worker"))return Component.translatable("ia.ui.yard.pause_first");
            var worker=site.level.getServer().getPlayerList().getPlayer(t.getUUID("Worker"));
            if(!eligible(site,worker) || job.builder.equals(worker.getUUID()))return Component.translatable("ia.ui.yard.invalid_worker");
            job.input.clear(site,job);
            job.builder=worker.getUUID();
            job.supply=null;
            job.revision++;
            site.dirty();
            return Component.translatable("ia.ui.yard.assigned", worker.getGameProfile().getName());
        }
        if(action.equals("Take")){
            if(!owner)return Component.translatable("ia.ui.yard.owner");
            job.input.clear(site,job);
            job.builder=p.getUUID();job.supply=null;job.revision++;site.dirty();
            return Component.translatable("ia.ui.yard.taken");
        }
        if(action.equals("Cancel")){
            if(!owner || !job.paused)return Component.translatable("ia.ui.yard.pause_owner");
            job.input.clear(site,job);
            for(int i=0;i<Math.min(job.cursor,job.arms);i++){
                var at=site.root.offset(i==0?job.rail.get(job.step):job.work.get(i).getKey());
                if(site.level.hasChunkAt(at) && site.level.getBlockState(at).is(CabinPlatform.block(MOTOR)))
                    site.level.setBlock(at,CabinPlatform.block(MOTOR).defaultBlockState(),2);
            }
            var cancelled=job;
            job=null;site.dirty();
            if(cancelled.cursor==0)p.getInventory().placeItemBackInInventory(issue(site.level,cancelled.wing.design));
            cancelled.returns().forEach((item,n)->{
                while(n>0){
                    int count=Math.min(n,new ItemStack(item).getMaxStackSize());
                    p.getInventory().placeItemBackInInventory(new ItemStack(item,count));
                    n-=count;
                }
            });
            return Component.translatable("ia.ui.yard.settled");
        }
        if(!Set.of("Supply","Bus","Pause").contains(action))return Component.translatable("ia.ui.yard.unknown");
        if(action.equals("Supply"))fund(p);
        if(action.equals("Bus")){
            if(!p.getUUID().equals(job.builder))return Component.translatable("ia.ui.yard.bind_owner");
            boolean wasGt=job.input.gt!=null;
            job.input.clear(site,job);
            if(job.supply!=null || wasGt)job.supply=null;
            else{
                var bus=cn.minerealms.ImmersiveAstra.freight.FreightData.get(site.level.getServer()).constructionBus(p);
                if(bus==null)return Component.translatable("ia.ui.yard.bus");
                job.supply=bus;
                job.input.id=cn.minerealms.ImmersiveAstra.freight.FreightData.get(site.level.getServer()).constructionPortId(p,bus);
            }
        }
        job.revision++;
        if(action.equals("Pause")){
            job.paused=!job.paused;
            if(job.paused)job.input.stop(site,job);
        }
        site.dirty();
        return null;
    }
    void fund(ServerPlayer p){
        job.missing.replaceAll((item,n)->{
            int count=take(p,item,n);
            if(count>0&&!p.isCreative())job.paid.merge(item,count,Integer::sum);
            return n-count;
        });
    }
    static Component validate(CabinPlatform site,Job next){
        var level=site.level;
        var root=site.root;
        for(var at:next.wing.parent().panels()){
            var p=root.offset(at);
            if(!level.hasChunkAt(p)||!level.getBlockState(p).is(CabinPlatform.block('P'))
                    && !(STARTER.contains(next.wing.parent()) && level.getBlockState(p).is(CabinPlatform.block('W'))))return Component.translatable("ia.ui.yard.socket");
        }
        var cells=new HashSet<>(next.geometry.rooms());
        for(var part:next.work)cells.add(part.getKey());
        cells.addAll(next.rail);
        for(var local:cells){
            var p=root.offset(local);
            if(!StationAnnex.withinSite(local)||level.isOutsideBuildHeight(p)||!level.getWorldBorder().isWithinBounds(p))
                return Component.translatable("ia.ui.yard.outside", local.toShortString());
            if(site.protectedCell(local))return Component.translatable("ia.ui.yard.reserved", local.toShortString());
            if(!level.hasChunkAt(p))return Component.translatable("ia.ui.yard.loading", p.toShortString());
            if(!level.isEmptyBlock(p))return Component.translatable("ia.ui.yard.obstacle", p.toShortString());
        }
        return null;
    }
    static boolean intact(CabinPlatform site,Map<BlockPos,Character> walls){
        for(var cell:walls.entrySet()){
            var at=site.root.offset(cell.getKey());
            if(!site.level.hasChunkAt(at))return false;
            var actual=site.level.getBlockState(at);
            if (CabinDesign.frameIndex(cell.getValue()) != 0 && !CabinPlatform.matchesFrame(actual,cell.getValue())) return false;
            if(!(cell.getValue()=='C' && StationSkin.panel(actual)) && !actual.is(CabinPlatform.block(cell.getValue()))
                    && !actual.is(CabinPlatform.state(cell.getValue(),Direction.UP).getBlock()))return false;
        }
        return true;
    }
    void stopUnattended(CabinPlatform site){
        if(job!=null)job.input.stop(site,job);
    }
    void tick(CabinPlatform site,boolean inspect){
        if(inspect){
            solar=0;
            for(var a:site.wings){
                if(a.design==null || a.battery==0)continue;
                a.operational=intact(site,a.cabinShape().walls());
                if(!a.operational)continue;
                for(var e:a.design.fittings(a.parent(),a.roll,0).entrySet()){
                    if(e.getValue()!='V')continue;
                    var pos=site.root.offset(e.getKey());
                    if(site.level.hasChunkAt(pos) && site.level.getBlockState(pos).is(CabinPlatform.block('V'))
                            && !StationRisk.arrayFault(site.level, site.s.risk, site.s.anchor(), pos)
                            && site.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,pos.getX(),pos.getZ())<=pos.getY()+1)solar++;
                }
            }
        }
        if(job==null || job.paused)return;
        if(!site.ready()){job.input.stop(site,job);job.status=Component.translatable("ia.ui.yard.waiting");return;}
        var player=site.level.getServer().getPlayerList().getPlayer(job.builder);
        if(!eligible(site,player)){job.input.stop(site,job);job.status=Component.translatable("ia.ui.yard.builder");return;}
        if(!job.supplied() && site.level.getGameTime()%20==0)job.input.tick(site,job,player);
        if(job.supplied()){
            job.input.stop(site,job);
            advance(site,player,job.arms*2);
        }
    }
    void advance(CabinPlatform site,ServerPlayer builder,int budget){
        var level=site.level;
        var root=site.root;
        var current=job;
        if(current==null)return;
        if(site.energy()<current.eu()+5000){current.status=Component.translatable("ia.ui.yard.power");return;}
        if(!CabinRail.authorized(site,builder,current,current.revision)
                || !CabinRail.consistent(site,current))return;
        for(var part:job.wing.parent().panels()){
            var socket=root.offset(part);
            if(!level.hasChunkAt(socket)||!level.getBlockState(socket).is(CabinPlatform.block('P'))
                    && !(STARTER.contains(job.wing.parent()) && level.getBlockState(socket).is(CabinPlatform.block('W')))){
                job.status=Component.translatable("ia.ui.yard.lost");return;
            }
        }
        for(int i=0;i<Math.min(job.cursor,job.arms);i++){
            var at=root.offset(i==0?job.rail.get(job.step):job.work.get(i).getKey());
            if(!level.hasChunkAt(at) || !level.getBlockState(at).is(CabinPlatform.block(MOTOR))
                    || !level.getBlockState(at).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.EXTENDED)){
                job.status=Component.translatable("ia.ui.yard.arm_missing");return;
            }
        }
        while(budget-->0 && job.cursor<job.work.size()){
            var part=job.work.get(job.cursor);
            if(job.rail.size()>1 && job.cursor>=job.arms){
                var axis=job.wing.parent().outward();
                int distance=part.getKey().subtract(job.wing.parent().lower()).get(axis.getAxis())*axis.getAxisDirection().getStep();
                if(!job.relocating && distance>24){
                    job.relocating=true;site.dirty();
                }
                if(job.relocating){
                    var side=axis.getAxis().isVertical()?Direction.EAST:axis.getClockWise();
                    var support=root.offset(job.rail.get(job.rail.size()-1).relative(side.getOpposite()));
                    char bearing=job.wing.design.generation()>=3?'B':(char)('t'+job.wing.design.tier());
                    if(!level.hasChunkAt(support) || !level.getBlockState(support).is(CabinPlatform.state(bearing,axis).getBlock())){
                        job.status=Component.translatable("ia.ui.yard.base", support.toShortString());return;
                    }
                    if(!CabinRail.move(site,builder,job,false))return;
                }
            }
            var at=root.offset(part.getKey());
            if(!level.hasChunkAt(at)){job.status=Component.translatable("ia.ui.yard.chunk");return;}
            if(site.energy()<job.eu()+5000){job.status=Component.translatable("ia.ui.yard.power");return;}
            if(!level.isEmptyBlock(at) || !level.getEntitiesOfClass(LivingEntity.class,new AABB(at)).isEmpty()){
                job.status=Component.translatable("ia.ui.yard.obstructed", at.toShortString());return;
            }
            var before=level.getBlockState(at);
            var placed=CabinPlatform.state(part.getValue(),job.wing.parent().outward());
            // Window connections are derived from adjacent panes when the world
            // installs the block. Stage that exact state before checking callbacks.
            if(part.getValue()=='W')placed=net.minecraft.world.level.block.Block.updateFromNeighbourShapes(placed,level,at);
            int revision=job.revision;
            if(!site.place(builder,at,placed)){
                current.status=Component.translatable("ia.ui.yard.protected", at.toShortString());return;
            }
            if(!CabinRail.authorized(site,builder,current,revision) || !level.hasChunkAt(at)
                    || level.getBlockState(at)!=placed || !level.mayInteract(builder,at)
                    || !level.getEntitiesOfClass(LivingEntity.class,new AABB(at)).isEmpty()){
                CabinRail.rollback(site,at,placed,before);
                current.status=Component.translatable("ia.ui.yard.changed_at", at.toShortString());return;
            }
            if(part.getValue()>='a' && part.getValue()<='c'){
                var machine=MetaMachine.getMachine(level,at);
                var face=job.wing.parent().outward().getOpposite();
                if(machine!=null && face.getAxis().isHorizontal())machine.setFrontFacing(face);
            }
            site.pay(job.eu());job.cursor++;job.status=Component.translatable("ia.ui.yard.build");site.dirty();
        }
        if(job.cursor<job.work.size())return;
        if(!CabinRail.move(site,builder,job,true))return;
        if(!CabinRail.consistent(site,job))return;
        if(!intact(site,job.geometry.walls())){job.status=Component.translatable("ia.ui.yard.check_gaps");return;}
        var wing=job.wing;
        int revision=job.revision;
        if (CabinPlatform.wideStarter(wing)) {
            if (!site.installStarter(builder, wing.parent())) {
                job.status=Component.translatable("ia.ui.yard.blocked"); return;
            }
        } else if(STARTER.contains(wing.parent())){
            var at=root.offset(wing.parent().lower());
            var before=level.getBlockState(at);
            if(before.is(CabinPlatform.block('W'))){
                var placed=CabinPlatform.state('P',wing.parent().outward());
                if(!site.place(builder,at,placed)){
                    current.status=Component.translatable("ia.ui.yard.denied");return;
                }
                if(!CabinRail.authorized(site,builder,current,revision) || level.getBlockState(at)!=placed
                        || !CabinRail.clear(site,new AABB(at))){
                    CabinRail.rollback(site,at,placed,before);
                    current.status=Component.translatable("ia.ui.yard.recheck");return;
                }
            }
        }
        if(!CabinRail.authorized(site,builder,current,revision))return;
        for(int i=0;i<job.arms;i++){
            var at=root.offset(job.work.get(i).getKey());
            level.setBlock(at,CabinPlatform.block(MOTOR).defaultBlockState(),2);
        }
        wing.operational=true;
        job=null;
        site.finish(wing);
        // Passages stay clear and factory cabins keep their floor for machines.
        if (wing.design.kind() == CabinDesign.SERVICE)
            cn.minerealms.ImmersiveAstra.station.interior.CabinInterior.furnish(site.level, site.root, wing.cabinShape().rooms(), doors(wing));
    }
    static java.util.List<BlockPos> doors(StationAnnex wing) {
        var doors = new java.util.ArrayList<BlockPos>(java.util.List.of(wing.parent().lower(), wing.entrance().lower()));
        for (var exit : wing.exits()) doors.add(exit.lower());
        return doors;
    }
    static void show(ServerPlayer p,CabinPlatform site,Component message,boolean poll){
        var t=new CompoundTag();
        t.putUUID("Site",site.id); t.putString("Station",site.name);
        t.putInt("EU",site.energy()); t.putInt("Capacity",site.capacity()); t.putBoolean("Ready",site.ready());
        t.putBoolean("Poll",poll);
        t.putString("Message",TerminalPlatform.encode(message,p.level()));
        if(!poll)t.putLongArray("Hull",site.hull());
        ListTag ports=new ListTag(),wings=new ListTag(),cores=new ListTag();
        for(var port:site.ports()){
            var tag=new CompoundTag();
            tag.putLong("Point",port.lower().asLong());tag.putInt("Axis",port.outward().ordinal());ports.add(tag);
        }
        for(var a:site.wings){
            var tag=a.save();
            tag.putBoolean("Live",a.operational);
            wings.add(tag);
        }
        for(var stack:p.getInventory().items)if(matches(site.level,stack))cores.add(CabinPlatform.data(stack).copy());
        t.put("Ports",ports); t.put("Wings",wings); t.put("Cores",cores);
        var job=site.yard.job;
        if(job!=null){
            t.putUUID("Job",job.wing.serial);
            t.putInt("Revision",job.revision);
            t.putBoolean("Owner",site.s.owns(p.getUUID()));
            t.putBoolean("Builder",job.builder.equals(p.getUUID()));
            t.putBoolean("Paused",job.paused);
            if(job.paused && site.s.owns(p.getUUID())){
                var workers=new ListTag();
                for(var candidate:site.level.players()){
                    if(candidate==p || job.builder.equals(candidate.getUUID()) || !eligible(site,candidate))continue;
                    var row=new CompoundTag();
                    row.putUUID("Id",candidate.getUUID());
                    row.putString("Name",candidate.getGameProfile().getName());
                    workers.add(row);
                }
                t.put("Workers",workers);
            }
            t.putBoolean("Bus",job.supply!=null || job.input.gt!=null);
            t.put("Work",job.wing.save());
            t.putInt("Done",job.cursor);t.putInt("Total",job.work.size());
            t.putString("Status",TerminalPlatform.encode(job.paused?Component.translatable("ia.ui.yard.pause"):!job.supplied()?Component.translatable("ia.ui.yard.input"):job.status,p.level()));
            var bill=new ListTag();
            job.missing.forEach((item,count)->{
                if(count>0){
                    var row=new CompoundTag();
                    row.putString("Id",BuiltInRegistries.ITEM.getKey(item).toString());
                    row.putInt("Count",count);bill.add(row);
                }
            });
            t.put("Bill",bill);
        }
        CabinPlatform.send(p,t);
    }
}
