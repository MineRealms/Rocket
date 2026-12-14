package cn.minerealms.ImmersiveAstra.expedition;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.tags.TagKey;
import net.minecraft.world.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import static cn.minerealms.ImmersiveAstra.expedition.ExpeditionPlatform.*;

/** Station-departing round trips. No console permission can fabricate a destination/return record. */
public final class Expeditions {
    static ResourceKey<Level> dimension(String id) {
        return ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(id));
    }
    public static final ResourceKey<Level> BELT = dimension("immersiveastra:asteroid_belt");
    private static final String TAG="ImmersiveAstraReturn";
    private static final TagKey<Item> COLD_GEAR = TagKey.create(Registries.ITEM,
            ResourceLocation.parse("immersiveastra:cold_protection"));
    private static final TagKey<Item> HOT_GEAR = TagKey.create(Registries.ITEM,
            ResourceLocation.parse("immersiveastra:heat_protection"));
    private static final TicketType<UUID> ARRIVAL=TicketType.create("astra_expedition", UUID::compareTo, 400);
    public record Home(UUID id, BlockPos anchor) {}
    private record Leg(ServerLevel origin, BlockPos start, Home home, Route route, boolean back,
                       ServerLevel target, BlockPos focus, long due, boolean rescue) {}
    private static final Map<MinecraftServer,Map<UUID,Leg>> pending=new WeakHashMap<>();

    public enum Route {
        MARS("gcyr:mars","argon","IV",2,160),
        BELT_SURVEY("immersiveastra:asteroid_belt","argon","IV",3,200),
        VENUS("gcyr:venus","xenon","LuV",3,240),
        MERCURY("gcyr:mercury","xenon","LuV",4,300),
        PROXIMA("gcyr:proxima_centauri_b","helium","ZPM",8,500),
        CERES("immersiveastra:ceres","xenon","LuV",4,320,COLD_GEAR),
        JUPITER_ORBIT("immersiveastra:jupiter_orbit","helium","ZPM",4,360,COLD_GEAR),
        IO("immersiveastra:io","helium","ZPM",5,380,HOT_GEAR),
        EUROPA("immersiveastra:europa","helium","ZPM",5,400,COLD_GEAR),
        GANYMEDE("immersiveastra:ganymede","helium","ZPM",6,420,COLD_GEAR),
        SATURN_RINGS("immersiveastra:saturn_rings","krypton","UV",4,460,COLD_GEAR),
        ENCELADUS("immersiveastra:enceladus","krypton","UV",5,480,COLD_GEAR),
        TITAN("immersiveastra:titan","krypton","UV",6,500,COLD_GEAR),
        PLUTO("immersiveastra:pluto","krypton","UV",8,600,COLD_GEAR),
        BARNARDA_C("immersiveastra:barnarda_c","krypton","UV",12,720,COLD_GEAR);

        public final ResourceKey<Level> world;
        final String motor,tier;
        final int cells,duration;
        final TagKey<Item> thermalGear;

        Route(String target, String motor, String tier, int cells, int duration) {
            this(target, motor, tier, cells, duration, null);
        }

        Route(String target, String motor, String tier, int cells, int duration, TagKey<Item> thermalGear) {
            this.world=dimension(target); this.motor=motor; this.tier=tier; this.cells=cells; this.duration=duration;
            this.thermalGear = thermalGear;
        }

        boolean outer() { return thermalGear != null; }
        boolean orbital() { return this == JUPITER_ORBIT || this == SATURN_RINGS; }
        boolean thermalReady(ServerPlayer player) {
            return !outer() || player.isCreative() || player.getItemBySlot(EquipmentSlot.CHEST).is(thermalGear);
        }
        String code() { return name().toLowerCase(Locale.ROOT); }
        Component nameText() { return msg(code()); }
        Item drive() { return item(motor+"_drive"); }
        Item cell() { return item(motor+"_cell"); }
        boolean ready(ServerPlayer player, Home home) {
            return player.isCreative() || suited(player) && (count(player,drive())>0 || motor.equals("argon") && shuttleAt(player,home)) &&
                    count(player,cell())>=cells && count(player,item("orbital_atlas"))>0
                    && (this!=BELT_SURVEY || count(player,item("belt_pack"))>0);
        }
    }

    private static boolean shuttleAt(ServerPlayer player, Home home) {
        var level = player.serverLevel();
        return cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels.shuttleNear(level, home.id, player.blockPosition())
                || home.anchor.closerThan(player.blockPosition(),24)
                && cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels.available(level, home.id,
                    cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardTier.Hull.SHUTTLE) != null;
    }

    public static boolean isOuterWorld(Level level) {
        return OuterRoutes.BY_WORLD.containsKey(level.dimension());
    }

    private static final class OuterRoutes {
        private static final Map<ResourceKey<Level>, Route> BY_WORLD = Arrays.stream(Route.values())
                .filter(Route::outer).collect(java.util.stream.Collectors.toUnmodifiableMap(route -> route.world, route -> route));
    }

    private static Component msg(String key,Object... args) {
        return Component.translatable("ia.expedition."+key,args);
    }
    private static void tell(ServerPlayer p,String key,Object... args) {
        p.displayClientMessage(msg(key,args),false);
    }
    private static int count(ServerPlayer player, Item material) {
        return player.getInventory().countItem(material);
    }

    public static boolean isNavigator(ItemStack stack) {
        return stack.is(item("orbital_atlas")) || stack.is(item("belt_pack"));
    }

    static final class Instrument extends Item {
        private final boolean atlas;
        Instrument(boolean atlas) { super(new Properties().stacksTo(1));this.atlas=atlas; }
        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            if(player instanceof ServerPlayer p) {
                if(atlas) {
                    if(level.dimension().equals(BELT) && p.isShiftKeyDown()) scan(p);
                    else open(p);
                } else if (allowsManeuvering(level) && !p.isSpectator() && suited(p)) {
                    p.setDeltaMovement(p.isShiftKeyDown()?Vec3.ZERO:p.getLookAngle().scale(1.55));
                    p.hurtMarked=true;
                } else tell(p,"pack");
            }
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide);
        }
    }

    private static boolean allowsManeuvering(Level level) {
        var route = OuterRoutes.BY_WORLD.get(level.dimension());
        return level.dimension().equals(BELT) || route != null && route.orbital();
    }

    public static void commands(CommandDispatcher<CommandSourceStack> dispatcher) {
        var root=Commands.literal("expedition").executes(c->{open(c.getSource().getPlayerOrException());return 1;});
        root.then(Commands.literal("return").executes(c->{request(c.getSource().getPlayerOrException(),null);return 1;}));
        root.then(Commands.literal("scan").executes(c->{scan(c.getSource().getPlayerOrException());return 1;}));
        root.then(Commands.literal("cancel").executes(c->{
            var p=c.getSource().getPlayerOrException();
            var leg=flights(p.server).remove(p.getUUID());
            if(leg!=null) { release(p.getUUID(),leg);tell(p,"abort"); }
            return leg==null?0:1;
        }));
        for(var r:Route.values()) root.then(Commands.literal(r.code()).executes(c->{
            request(c.getSource().getPlayerOrException(),r);return 1;
        }));
        dispatcher.register(root);
    }

    private static void open(ServerPlayer p) {
        if(!p.isCreative() && count(p,item("orbital_atlas"))==0) { tell(p,"atlas");return; }
        p.openMenu(new SimpleMenuProvider((id,inv,who)->new Chart(id,inv,p),msg("title")));
    }

    /** Vanilla container transport only. Preview stacks are server-owned and cannot be picked up. */
    private static final class Chart extends ChestMenu {
        private static final int[] ROUTE_SLOTS = {10, 11, 12, 13, 14, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30};
        private static final int RETURN_SLOT = 34;

        Chart(int id,Inventory inv,ServerPlayer p) {
            super(MenuType.GENERIC_9x4,id,inv,new SimpleContainer(36),4);
            for(var route:Route.values()) {
                var name=msg("line",route.nameText(),route.tier,route.cell().getDescription(),route.cells);
                getSlot(ROUTE_SLOTS[route.ordinal()]).set(label(new ItemStack(p.server.getLevel(route.world)==null?
                        Items.BARRIER:route.drive()),name));
            }
            getSlot(RETURN_SLOT).set(label(new ItemStack(item("transfer_pod")),msg("return")));
            getSlot(35).set(label(new ItemStack(item("orbital_atlas")),msg("hint")));
        }
        @Override public void clicked(int slot,int button,ClickType type,Player player) {
            if(!(player instanceof ServerPlayer p) || type!=ClickType.PICKUP || button!=0) return;
            if (slot == RETURN_SLOT) {
                p.closeContainer();
                request(p, null);
                return;
            }
            for (Route route : Route.values()) {
                if (slot != ROUTE_SLOTS[route.ordinal()]) continue;
                p.closeContainer();
                request(p, route);
                return;
            }
        }
        @Override public ItemStack quickMoveStack(Player p,int slot) {return ItemStack.EMPTY;}
    }

    private static CompoundTag persisted(ServerPlayer p) {
        var root=p.getPersistentData();
        if(!root.contains(Player.PERSISTED_NBT_TAG,10)) root.put(Player.PERSISTED_NBT_TAG,new CompoundTag());
        return root.getCompound(Player.PERSISTED_NBT_TAG);
    }

    private static Map<UUID,Leg> flights(MinecraftServer s) {
        return pending.computeIfAbsent(s,k->new HashMap<>());
    }

    private static void request(ServerPlayer p,Route route) {
        request(p, route, false);
    }

    private static void request(ServerPlayer p,Route route,boolean rescue) {
        if(!p.isAlive() || p.isPassenger() || p.isSpectator() || p.isSleeping()) return;
        var jobs=flights(p.server);
        if(jobs.containsKey(p.getUUID())) {tell(p,"busy");return;}
        boolean back=route==null;
        var data=persisted(p).getCompound(TAG);
        Home home;
        ServerLevel target;
        BlockPos focus;
        if(back) {
            if(!data.hasUUID("Station") || !p.level().dimension().location().toString().equals(data.getString("Target"))) {
                if (rescue) {
                    // An operator or a separate mod can put a player here without an expedition ticket.
                    var earth = p.server.overworld();
                    focus = earth.getSharedSpawnPos();
                    home = null;
                    target = earth;
                } else {
                    tell(p,"no_return");
                    return;
                }
            } else {
                home=new Home(data.getUUID("Station"),BlockPos.of(data.getLong("Anchor")));
                target=p.server.getLevel(dimension(data.getString("Origin")));
                if(target!=null && canReturn(p,home.id,home.anchor)) focus=BlockPos.of(data.getLong("Feet"));
                else {target=p.server.overworld();focus=target.getSharedSpawnPos();}
            }
        } else {
            home=station(p);
            if(home==null) {tell(p,"dock");return;}
            target=p.server.getLevel(route.world);
            if(target==null) {tell(p,"unavailable");return;}
            if(!route.ready(p, home)) {
                tell(p,"needs",route.tier,route.drive().getDescription(),route.cell().getDescription(),route.cells);
                return;
            }
            if (!route.thermalReady(p)) {
                tell(p, route.thermalGear == HOT_GEAR ? "needs_hot_suit" : "needs_cold_suit");
                return;
            }
            if (route.orbital()) focus = new BlockPos(0, OuterOrbitFeature.DECK + 1, 0);
            else if (route == Route.BELT_SURVEY) focus = new BlockPos(0, 124, 0);
            else if (route.outer()) focus = new BlockPos(0, 80, 0);
            else focus = target.getSharedSpawnPos();
        }
        if(!target.getWorldBorder().isWithinBounds(focus)) {tell(p,"blocked");return;}
        var leg=new Leg(p.serverLevel(),p.blockPosition(),home,route,back,target,focus,
                p.server.overworld().getGameTime()+(back?100:route.duration),rescue);
        jobs.put(p.getUUID(),leg);
        tell(p,"count",back?msg("return"):route.nameText(),back?5:route.duration/20);
        warm(p.getUUID(),leg);
    }

    private static void warm(UUID id,Leg leg) {
        leg.target.getChunkSource().addRegionTicket(ARRIVAL,new ChunkPos(leg.focus),3,id);
    }
    private static void release(UUID id,Leg leg) {
        leg.target.getChunkSource().removeRegionTicket(ARRIVAL,new ChunkPos(leg.focus),3,id);
    }
    public static void stopped(MinecraftServer server) {pending.remove(server); BeltTraffic.clear(server);}

    static void tick(MinecraftServer server) {
        BeltTraffic.tick(server);
        var jobs=flights(server);
        long time=server.overworld().getGameTime();
        for(var id:List.copyOf(jobs.keySet())) {
            var leg=jobs.get(id); var p=leg.origin.getPlayerByUUID(id) instanceof ServerPlayer pilot ? pilot : null;
            if(p==null || !p.isAlive() || p.isSpectator() || p.isPassenger() || p.isSleeping()
                    || p.level()!=leg.origin || (!leg.rescue && !p.blockPosition().closerThan(leg.start,6)) || time>leg.due+600) {
                jobs.remove(id);release(id,leg); if(p!=null) tell(p,"abort");continue;
            }
            if(time%100==0) warm(id,leg);
            if(time%20==0) {
                p.displayClientMessage(msg("eta",Math.max(0,(leg.due-time+19)/20)),true);
                leg.origin.sendParticles(ParticleTypes.END_ROD,p.getX(),p.getY()+.1,p.getZ(),10,.6,.1,.6,.04);
            }
            if(time<leg.due || !ready(leg.target,leg.focus)) continue;
            jobs.remove(id);
            try { arrive(p,leg); } finally { release(id,leg); }
        }
        for (Route route : OuterRoutes.BY_WORLD.values()) {
            var world = server.getLevel(route.world);
            if (world == null) continue;
            for (ServerPlayer player : world.players()) {
                if (player.isSpectator() || !player.isAlive()) continue;
                if (route.orbital() && !player.isPassenger()) {
                    boolean fallingIntoVoid = player.getY() < 96;
                    if (fallingIntoVoid && time % 10 == 0 && !jobs.containsKey(player.getUUID())) {
                        request(player, null, true);
                    }
                    if (!player.onGround() && (fallingIntoVoid || count(player, item("belt_pack")) > 0 && suited(player))) {
                        Vec3 v = player.getDeltaMovement();
                        player.setDeltaMovement(fallingIntoVoid ? new Vec3(v.x * .8, .04, v.z * .8)
                                : new Vec3(v.x, Math.max(-.18, v.y + .062), v.z));
                        player.hurtMarked = true;
                        player.fallDistance = 0;
                    }
                }
                if (time % 40 == 0 && !player.isCreative() && !suited(player) && !supplied(player)) {
                    player.hurt(world.damageSources().drown(), 2);
                }
            }
        }
        var belt=server.getLevel(BELT);
        if(belt!=null) for(var p:List.copyOf(belt.players())) {
            if(p.isSpectator() || p.isPassenger() || !p.isAlive()) continue;
            if(p.getY()<10 && !jobs.containsKey(p.getUUID())) {
                if(BELT.location().toString().equals(persisted(p).getCompound(TAG).getString("Target"))) {
                    if (time%10==0) request(p,null);
                }
                else p.teleportTo(server.overworld(),server.overworld().getSharedSpawnPos().getX()+.5,
                        server.overworld().getSharedSpawnPos().getY(),server.overworld().getSharedSpawnPos().getZ()+.5,0,0);
            }
            if(p.serverLevel()==belt && !p.onGround() && (p.getY()<12 || count(p,item("belt_pack"))>0 && suited(p))) {
                Vec3 v=p.getDeltaMovement();
                double y=p.getY()<12?.12:Math.max(-.18,v.y+.062);
                p.setDeltaMovement(v.x,y,v.z);
                p.hurtMarked=true;p.fallDistance=0;
            }
        }
    }

    private static boolean ready(ServerLevel level,BlockPos pos) {
        for(int dx:new int[]{-12,12}) for(int dz:new int[]{-12,12})
            if(!level.hasChunkAt(pos.offset(dx,0,dz))) return false;
        return true;
    }

    private static void arrive(ServerPlayer p,Leg leg) {
        var home=leg.home;
        if(!leg.back && !home.equals(station(p))) {tell(p,"dock");return;}
        if(!leg.back && (!leg.route.ready(p, home) || !leg.route.thermalReady(p))) {tell(p,"abort");return;}
        boolean stationReturn=leg.back && leg.target!=p.server.overworld();
        if(stationReturn && !canReturn(p,home.id,home.anchor)) {tell(p,"abort");return;}
        boolean orbitalArrival = !leg.back && leg.route.orbital();
        boolean surfaceArrival = !leg.back && leg.route.outer() && !orbitalArrival;
        boolean precise = stationReturn || orbitalArrival || leg.target.dimension().equals(BELT);
        BlockPos pos=findLanding(p,leg.target,leg.focus,precise,surfaceArrival);
        if(pos==null) {tell(p,"blocked");return;}
        var data=persisted(p);
        var previous=data.getCompound(TAG).copy();
        if(!leg.back) {
            var tag=new CompoundTag();
            tag.putUUID("Station",home.id);
            tag.putLong("Anchor",home.anchor.asLong());
            tag.putLong("Feet",leg.start.asLong());
            tag.putString("Origin",leg.origin.dimension().location().toString());
            tag.putString("Target",leg.target.dimension().location().toString());
            data.put(TAG,tag);
        }
        p.teleportTo(leg.target,pos.getX()+.5,pos.getY(),pos.getZ()+.5,p.getYRot(),0);
        if(p.serverLevel()!=leg.target) {
            if(previous.isEmpty()) data.remove(TAG);else data.put(TAG,previous);
            tell(p,"abort");return;
        }
        if(leg.back && home != null) data.remove(TAG);
        else if(!leg.back && !p.isCreative()) {
            int left=leg.route.cells;
            var inv=p.getInventory();
            for(int i=0;i<inv.getContainerSize() && left>0;i++) {
                var stack=inv.getItem(i);
                if(stack.is(leg.route.cell())) {int n=Math.min(left,stack.getCount());stack.shrink(n);left-=n;}
            }
            inv.setChanged();
        }
        p.setDeltaMovement(Vec3.ZERO);p.fallDistance=0;p.hurtMarked=true;
        if(!leg.back && !orbitalArrival && !leg.target.dimension().equals(BELT)) {
            var landing=leg.target.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,pos.south(5));
            if(Math.abs(landing.getY()-pos.getY())<6) BeltTraffic.approach(leg.target,landing,false);
        }
        tell(p,leg.back?"arrived":"landed");
    }

    private static BlockPos findLanding(ServerPlayer p,ServerLevel level,BlockPos focus,boolean cabin,boolean preferLevel) {
        BlockPos alternate = null;
        for(BlockPos column:BlockPos.spiralAround(focus,10,Direction.EAST,Direction.SOUTH)) {
            int y=cabin?focus.getY():level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,column.getX(),column.getZ());
            for(int dy=0;dy<=(cabin?4:0);dy++) {
                var feet=new BlockPos(column.getX(),y+((dy&1)==0?dy/2:-(dy+1)/2),column.getZ());
                if(!level.getWorldBorder().isWithinBounds(feet) || level.isOutsideBuildHeight(feet.above())) continue;
                var floor=level.getBlockState(feet.below());
                if(!floor.isFaceSturdy(level,feet.below(),Direction.UP) || floor.is(Blocks.MAGMA_BLOCK)
                        || floor.is(Blocks.CACTUS) || !floor.getFluidState().isEmpty()) continue;
                if(floor.is(Blocks.CAMPFIRE) || floor.is(Blocks.SOUL_CAMPFIRE)
                        || floor.is(Blocks.POWDER_SNOW) || floor.is(Blocks.SWEET_BERRY_BUSH)
                        || !level.getBlockState(feet).isAir() || !level.getBlockState(feet.above()).isAir()) continue;
                var box=p.getBoundingBox().move(Vec3.atBottomCenterOf(feet).subtract(p.position()));
                if(!level.containsAnyLiquid(box) && level.noCollision(p,box)
                        && level.getEntities(p,box,e->e instanceof Player).isEmpty()) {
                    if (!preferLevel || flatApproach(level, feet)) return feet;
                    if (alternate == null) alternate = feet;
                }
            }
        }
        return alternate;
    }

    private static boolean flatApproach(ServerLevel level, BlockPos feet) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var next = feet.relative(side);
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, next.getX(), next.getZ());
            if (Math.abs(y - feet.getY()) > 1) return false;
        }
        return true;
    }

    static void scan(ServerPlayer p) {
        if(!p.level().dimension().equals(BELT) || !p.isCreative() && count(p,item("orbital_atlas"))==0) {
            tell(p,"pack");return;
        }
        var at=p.blockPosition();
        var rocks=BeltField.nearby(p.serverLevel().getSeed(),at.getX(),at.getZ(),1024);
        rocks.sort(Comparator.comparingDouble(r->at.distSqr(new BlockPos(r.x(),r.y(),r.z()))));
        for(var r:rocks.stream().filter(r->r.site()!=0).limit(4).toList()) {
            var entry=new BlockPos(r.x(),r.y(),r.z()+r.range());
            tell(p,"signal",msg("site"+r.site()),entry.toShortString(),(int)Math.sqrt(at.distSqr(entry)));
        }
    }

    static boolean use(ServerPlayer p,BlockPos pos,InteractionHand hand) {
        var level=p.serverLevel();
        if(hand!=InteractionHand.MAIN_HAND || !level.dimension().equals(BELT) || p.isSpectator()
                || !p.mayBuild() || !level.mayInteract(p,pos) || !p.blockPosition().closerThan(pos,7)) return false;
        var state=level.getBlockState(pos);
        boolean cache=state.is(block("survey_cache")), console=state.is(block("relay_console"));
        if(!cache && !console) return false;
        var rock=BeltField.nearby(level.getSeed(),pos.getX(),pos.getZ(),0).stream().filter(r->r.site()!=0 &&
                (console ? pos.equals(new BlockPos(r.x(),r.y(),r.z()+5)) :
                pos.equals(new BlockPos(r.x(),r.y(),r.z()-5)) ||
                (r.site()==BeltField.VAULT || r.site()==BeltField.MINE) &&
                        pos.equals(new BlockPos(r.x()-5,r.y()-8,r.z()-4)))).findFirst().orElse(null);
        if(rock==null) return false;
        if(!level.setBlockAndUpdate(pos,block(console?"relay_strip":"salvage_deck").defaultBlockState())) return true;
        if(cache) {
            give(p,new ItemStack(item("survey_record")));
            give(p,new ItemStack(rock.site()==BeltField.LAB ? item("phase_sample") :
                    item(rock.site()==BeltField.MINE?"nickel_seam":"carbon_seam"),2));
            if(rock.site()==BeltField.LAB && loaded("thaumcraft")) tell(p,"anomaly");
            tell(p,"cache");
        } else {
            tell(p,"online",msg("site"+rock.site()));
            if(rock.site()==BeltField.RAIDERS) BeltTraffic.approach(level,
                    new BlockPos(rock.x(),rock.y()+2,rock.z()+rock.range()+4),true);
            if(level.getDifficulty()!=Difficulty.PEACEFUL && rock.x()!=0) {
                for(int side:new int[]{-1,1}) {
                    var at=pos.offset(4*side,0,-5);
                    if(!level.isEmptyBlock(at) || !level.isEmptyBlock(at.above())) continue;
                    Mob mob;
                    if(rock.site()==BeltField.RAIDERS) {
                        mob=EntityType.VINDICATOR.create(level);
                        if(mob!=null) mob.setCustomName(msg("salvager"));
                    } else {
                        mob=EntityType.ENDERMITE.create(level);
                        if(mob!=null) mob.setCustomName(msg("mite"));
                    }
                    if(mob==null) continue;
                    mob.moveTo(at.getX()+.5,at.getY(),at.getZ()+.5,0,0);
                    if(level.noCollision(mob)) level.addFreshEntity(mob);
                }
            }
            scan(p);
        }
        return true;
    }
    private static void give(ServerPlayer p,ItemStack stack) {
        if(!p.getInventory().add(stack)) p.drop(stack,false);
    }
}
