package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraftforge.common.Tags;

import static cn.minerealms.astracivilization.bandfolk.BandData.Band;
import static cn.minerealms.astracivilization.bandfolk.PlanetSupply.pos;

/** Restartable, read-only survey. Only a selected street and district become saved work. */
final class CitySurvey {
    private static final Map<MinecraftServer,LinkedHashMap<UUID,CitySurvey>> PENDING=new WeakHashMap<>();
    private record Site(BlockPos at,Rotation turn,int cost) {}
    private final UUID owner,order;
    private final CompoundTag depot;
    private final String type;
    private final int radius;
    private int cursor,tried;
    private final PriorityQueue<Site> sites=new PriorityQueue<>(Comparator.comparingInt(Site::cost).thenComparing(Site::at));
    private final Set<Long> roads=new HashSet<>(), occupied=new HashSet<>();
    private final ArrayList<BlockPos> ports=new ArrayList<>();
    private final ArrayDeque<BlockPos> open=new ArrayDeque<>();
    private final HashMap<BlockPos,BlockPos> parent=new HashMap<>();
    private Site destination;
    private UUID adviser;

    private CitySurvey(Band b,CompoundTag city,String type) {
        owner=b.commander;
        order=city.getUUID("Id");
        depot=city.getCompound("Depot").copy();
        radius=city.getInt("Radius");
        this.type=type;
        for (long road:city.getLongArray("Streets")) roads.add(road);
        for (var raw:city.getList("Districts",10)) {
            var center=pos((CompoundTag)raw);
            for (int x=-2;x<=2;x++) for (int z=-2;z<=2;z++)
                occupied.add(column(center.offset(x,0,z)));
        }
        for (var raw:b.workOrder.getCompound("Office").getList("Rules",10)) {
            var rule=(CompoundTag)raw;
            if (rule.hasUUID("Port") && depot.equals(rule.getCompound("Depot")) && b.canManage(rule.getUUID("Issuer")))
                ports.add(pos(rule.getCompound("Destination")));
        }
    }

    static void submit(ServerLevel level,Band band,CompoundTag city,String type) {
        var pending=PENDING.computeIfAbsent(level.getServer(),k->new LinkedHashMap<>());
        var id=city.getUUID("Id");
        if (pending.containsKey(id)) return;
        var search=new CitySurvey(band,city,type);
        var local=PlanetNetwork.adviser(level,band,city,pos(search.depot));
        if (local!=null) {
            search.adviser=local.mob().getUUID();
            city.putString("Planner",local.mob().getName().getString());
        }
        city.putString("Note","勘察"+type+"区和道路");
        pending.put(id,search);
    }

    // Round robin across teams and planets. No scheduled task holds a world or an entity.
    static void tick(ServerLevel context) {
        var pending=PENDING.get(context.getServer());
        if (pending==null || pending.isEmpty()) return;
        long end=System.nanoTime()+900000;
        int visits=Math.min(4,pending.size());
        for (int i=0;i<visits;i++) {
            var it=pending.values().iterator();
            var item=it.next();
            it.remove();
            if (item.advance(context)) pending.put(item.order,item);
            if (System.nanoTime()>=end) break;
        }
    }

    private boolean advance(ServerLevel context) {
        var level=PlanetNetwork.world(context,depot);
        var band=BandData.get(context).owned(owner);
        if (level==null || band==null || !level.hasChunkAt(pos(depot)) || !level.isPositionEntityTicking(pos(depot))) return false;
        var office=band.workOrder.getCompound("Office");
        var city=CityPlan.find(office,depot);
        var town=ColonyCharter.town(office,depot);
        if (city==null || town==null || city.contains("Cells") || !office.getBoolean("Run")
                || !order.equals(city.getUUID("Id")) || !band.commander.equals(city.getUUID("Issuer"))
                || !band.canManage(depot.getUUID("Issuer")) || !town.getBoolean("Done")
                || !city.getUUID("City").equals(town.getUUID("Id")) || ColonyCare.hold(level,band)) return false;
        var home=pos(depot);
        int span=(radius-2)/6,side=2*span+1;
        if (cursor<side*side) {
            int x=(cursor%side-span)*6,z=(cursor/side-span)*6;
            cursor++;
            if (x!=0 || z!=0) survey(level,band,city,home.offset(x,0,z));
            return true;
        }
        if (open.isEmpty()) {
            if (sites.isEmpty() || tried++>=6) {
                city.putString("Note","缺少安全平地或通路，等待复查 "+type);
                city.putLong("ReviewCity",context.getGameTime()+400);
                BandData.get(context).setDirty();
                return false;
            }
            destination=sites.poll();
            parent.clear();
            var door=destination.at.offset(new BlockPos(0,0,3).rotate(destination.turn));
            var entrance=surface(level,door,true);
            if (entrance==null || !roads.contains(entrance.asLong()) &&
                    (!HandTerrain.editable(level,entrance) || !CrewSpace.mayUse(level,entrance,owner))) return true;
            parent.put(entrance,null);
            open.add(entrance);
        }
        // Search outward from the door. Connect to the nearest actual road or the warehouse.
        for (int i=0;i<24 && !open.isEmpty();i++) {
            var p=open.removeFirst();
            if (!loaded(level,p)) continue;
            boolean connected=roads.contains(p.asLong()) && level.getBlockState(p).is(net.minecraft.world.level.block.Block.byItem(
                    net.minecraft.world.item.ItemStack.of(city.getCompound("Sample")).getItem()));
            if (connected || Math.abs(p.getX()-home.getX())+Math.abs(p.getZ()-home.getZ())==1 && Math.abs(p.getY()-home.getY())<=1) {
                var path=new ArrayList<BlockPos>();
                for (var step=connected?parent.get(p):p;step!=null;step=parent.get(step)) path.add(step);
                if (path.size()>63 || path.stream().anyMatch(step->!loaded(level,step) || !level.isEmptyBlock(step))
                        || !loaded(level,destination.at) || !valid(level,band,destination.at) || !CrewSpace.call("depot",level,destination.at,null,owner).getBoolean("Gravity")) {
                    open.clear();
                    return true;
                }
                CityPlan.start(city,type,destination.at,destination.turn,path,context.getGameTime());
                BandData.get(context).setDirty();
                return false;
            }
            if (parent.size()>=600) { open.clear();break; }
            for (var direction:Direction.Plane.HORIZONTAL) {
                var q=p.relative(direction);
                if (!inside(q,home,radius) || inside(q,destination.at,2) || parent.containsKey(q)) continue;
                var next=surface(level,q,true);
                if (next==null || parent.containsKey(next) || !roads.contains(next.asLong())
                        && (!HandTerrain.editable(level,next) || !CrewSpace.mayUse(level,next,owner))) continue;
                parent.put(next,p);
                open.add(next);
            }
        }
        return true;
    }

    private static boolean inside(BlockPos p,BlockPos center,int size) {
        return Math.max(Math.abs(p.getX()-center.getX()),Math.abs(p.getZ()-center.getZ()))<=size;
    }

    private static long column(BlockPos at) { return BlockPos.asLong(at.getX(),0,at.getZ()); }

    private static boolean loaded(ServerLevel level,BlockPos at) {
        return level.getChunkSource().getChunkNow(at.getX()>>4,at.getZ()>>4)!=null;
    }

    private BlockPos surface(ServerLevel level,BlockPos guess,boolean street) {
        if (occupied.contains(column(guess)) || !loaded(level,guess)) return null;
        int range=street?1:2;
        for (int dy=range;dy>=-range;dy--) {
            var p=guess.above(dy);
            if (Math.abs(p.getY()-pos(depot).getY())>2 || !level.isInWorldBounds(p.above(3))) continue;
            if (street && roads.contains(p.asLong()) && !level.isEmptyBlock(p)
                    && level.isEmptyBlock(p.above()) && level.isEmptyBlock(p.above(2))) return p;
            if (roads.contains(p.below().asLong()) || !level.isEmptyBlock(p) || !level.isEmptyBlock(p.above())
                    || !level.isEmptyBlock(p.above(2))) continue;
            var ground=level.getBlockState(p.below());
            if (!ground.hasBlockEntity() && ground.getFluidState().isEmpty() && !ground.is(BlockTags.LEAVES)
                    && !ground.is(Blocks.MAGMA_BLOCK) && ground.isFaceSturdy(level,p.below(),Direction.UP)) return p;
        }
        return null;
    }

    private boolean valid(ServerLevel level,Band band,BlockPos at) {
        for (int x=-2;x<=2;x+=4) for (int z=-2;z<=2;z+=4)
            if (!loaded(level,at.offset(x,0,z))) return false;
        var issuer=ColonyWorks.issuer(level,owner);
        for (var p:BlockPos.betweenClosed(at.offset(-2,0,-2),at.offset(2,0,2))) {
            var ground=level.getBlockState(p.below());
            if (occupied.contains(column(p)) || ground.hasBlockEntity() || !ground.getFluidState().isEmpty() || ground.is(Blocks.MAGMA_BLOCK)
                    || ground.is(BlockTags.LEAVES) || !ground.isFaceSturdy(level,p.below(),Direction.UP)
                    || roads.contains(p.below().asLong()) || !CrewSpace.mayUse(level,p,band.commander)
                    || issuer!=null && issuer.level()==level && !level.mayInteract(issuer,p)) return false;
            for (int h=0;h<4;h++) if (!level.isEmptyBlock(p.above(h)) || !HandTerrain.editable(level,p.above(h))) return false;
        }
        return true;
    }

    private void survey(ServerLevel level,Band b,CompoundTag city,BlockPos guess) {
        var home=pos(depot);
        var at=surface(level,guess,false);
        if (at==null || !at.closerThan(home,32)) return;
        for (var raw:ColonyCycle.local(b.workOrder,level).getList("Plots",10))
            if (inside(at,pos((CompoundTag)raw),2)) return;
        if (!valid(level,b,at)) return;
        int score=home.distManhattan(at)+5*Math.abs(at.getY()-home.getY()),ore=0,port=64;
        for (var deposit:BlockPos.betweenClosed(at.offset(-2,-2,-2),at.offset(2,-1,2)))
            if (level.getBlockState(deposit).is(Tags.Blocks.ORES)) ore++;
        for (var dock:ports) port=Math.min(port,dock.distManhattan(at));
        if (CityPlan.FACTORY.equals(type)) score-=Math.min(12,ore)*6;
        if (CityPlan.PORT.equals(type) || CityPlan.MARKET.equals(type)) score+=port*2;
        if (CityPlan.HOME.equals(type)) score+=Math.min(12,ore)*3;
        for (var raw:city.getList("Districts",10)) {
            var zone=(CompoundTag)raw;
            var dist=at.distManhattan(pos(zone));
            if (dist<7 && (type.equals(CityPlan.HOME) && zone.getString("Type").equals(CityPlan.FACTORY)
                    || type.equals(CityPlan.FACTORY) && zone.getString("Type").equals(CityPlan.HOME))) score+=20;
            if (type.equals(CityPlan.MARKET) && CityPlan.HOME.equals(zone.getString("Type"))) score+=dist/3;
        }
        if (adviser!=null && level.getEntity(adviser) instanceof net.minecraft.world.entity.PathfinderMob resident
                && Response.willing(level,resident,b) && !Response.onDuty(resident))
            score+=new PlanetNetwork.Adviser(resident,new CrewBrain(city,level.getGameTime())).cost(at,"城市选址/"+type);
        int dx=home.getX()-at.getX(),dz=home.getZ()-at.getZ();
        Rotation turn=Math.abs(dx)>Math.abs(dz)?(dx>0?Rotation.COUNTERCLOCKWISE_90:Rotation.CLOCKWISE_90)
                :(dz>0?Rotation.NONE:Rotation.CLOCKWISE_180);
        sites.add(new Site(at,turn,score));
    }
}
