package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.belt.salvage.SalvagePlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselLedger.Ship;

/** A menu on the live inventory. No copied stacks, saved session, or client-supplied target. */
final class CabinCargo implements Container {
    private static final double REACH=4.5;
    private final ServerPlayer user;
    private final Ship ship;
    private final VesselView view;
    private final boolean inside;
    private final BlockPos target;
    private final Container contents;
    private final BaseContainerBlockEntity[] halves;

    private CabinCargo(ServerPlayer p, Ship s, boolean inside, BlockPos target, Container contents,
                       BaseContainerBlockEntity... halves) {
        user=p;
        ship=s;
        view=s.view;
        this.inside=inside;
        this.target=target;
        this.contents=contents;
        this.halves=halves;
    }

    static boolean glass(BlockState state) {
        return state.is(Blocks.GLASS)||state.is(Blocks.GLASS_PANE)||state.getBlock() instanceof StainedGlassBlock
                ||state.getBlock() instanceof net.minecraft.world.level.block.StainedGlassPaneBlock
                ||VesselEquipment.id(state).equals("s0_window");
    }

    private static boolean authorized(ServerPlayer p, Ship s, boolean inside) {
        if(!Vessels.canUse(p,s)||Vessels.log(p.server).ships.get(s.id)!=s||s.view==null||s.view.isRemoved()||!s.pinned||s.checkSource
                ||p.isPassenger()||!p.mayBuild()||s.systems.transferring||s.weather.disabled()
                ||s.paired()&&VesselNavigation.engaged(s))return false;
        if(inside ? Vessels.aboard(p)!=s : p.level()!=s.view.level()||!SalvagePlatform.destination(p))return false;
        if(!s.paired())return true;
        if(s.sandbox)return p.isCreative();
        var port=VesselDocks.home(p.server,s);
        return port!=null&&s.stationId.equals(VesselHooks.station(port,s.portPos,p.getUUID(),false,true));
    }

    // Trace the real plot on every use, including menu clicks. The exterior can be rolling
    // between two clicks. Restrict passage to one transparent cell in this ship.
    private static BlockPos aim(ServerPlayer p, Ship s, boolean inside, BlockPos clicked) {
        var inner=Vessels.interior(p.server);
        if(inner==null)return null;
        var eye=p.getEyePosition();
        // Player.pick uses interpolated head yaw, which can lag a turn or teleport.
        // Both sides must use the current server rotation from the movement packet.
        var reach=eye.add(p.getLookAngle().scale(REACH));
        var end=inside?reach:p.level().clip(new ClipContext(eye,reach,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p)).getLocation();
        if(!inside) {
            var area=new AABB(eye,end).inflate(.001);
            for(var other:Vessels.log(p.server).ships.values()){
                if(other!=s&&other.view!=null&&other.view.level()==p.level()&&!other.view.isRemoved()
                        &&other.view.intersects(area))return null;
            }
        }
        var center=Vec3.atCenterOf(s.plot);
        var a=inside?eye:center.add(s.view.localPoint(eye));
        var b=inside?end:center.add(s.view.localPoint(end));
        var pane=new BlockPos[1];
        var result=BlockGetter.traverseBlocks(a,b,inner,(world,pos)->{
            if(!s.contains(pos))return null;
            if(!world.hasChunkAt(pos))return BlockPos.ZERO;
            var st=world.getBlockState(pos);
            if(st.isAir())return null;
            if(glass(st)&&pane[0]==null) {
                if(st.getShape(world,pos).clip(a,b,pos)==null)return null;
                pane[0]=pos.immutable();
                return null;
            }
            return pos.immutable();
        },world->null);
        if(result==null||!s.contains(result)||inside&&pane[0]==null||clicked!=null&&!clicked.equals(pane[0]))return null;
        var state=inner.getBlockState(result);
        if(!state.is(Blocks.CHEST)&&!state.is(Blocks.BARREL))return null;
        var hit=state.getShape(inner,result).clip(a,b,result);
        return hit!=null&&hit.getType()==HitResult.Type.BLOCK&&hit.getLocation().distanceToSqr(a)<=REACH*REACH?result:null;
    }

    static boolean open(ServerPlayer p, Ship s, BlockPos clicked) {
        boolean inside=clicked!=null;
        if(p.containerMenu!=p.inventoryMenu||!authorized(p,s,inside))return false;
        var at=aim(p,s,inside,clicked);
        if(at==null)return false;
        var inner=Vessels.interior(p.server);
        var st=inner.getBlockState(at);
        if(!(inner.getBlockEntity(at) instanceof BaseContainerBlockEntity first))return false;
        CabinCargo session;
        if(st.is(Blocks.CHEST)) {
            var peer=VesselTransfer.chestMate(inner,at,st,s.min(),s.max());
            if(peer==null)return false;
            var box=ChestBlock.getContainer((ChestBlock)st.getBlock(),st,inner,at,false);
            if(box==null)return false;
            if(peer.equals(at))session=new CabinCargo(p,s,inside,at,box,first);
            else if(inner.getBlockEntity(peer) instanceof ChestBlockEntity second&&box.getContainerSize()==54)
                session=new CabinCargo(p,s,inside,at,box,first,second);
            else return false;
        } else session=new CabinCargo(p,s,inside,at,first,first);
        for(var half:session.halves) {
            var pos=half.getBlockPos();
            if(busy(s,pos)||!half.canOpen(p)||half.isRemoved()||SalvagePlatform.capture(half,inner).contains("LootTable")
                    ||half instanceof ChestBlockEntity&&ChestBlockEntity.getOpenCount(inner,pos)>0
                    ||half.getBlockState().is(Blocks.BARREL)&&half.getBlockState().getValue(BarrelBlock.OPEN))return false;
        }
        for(var half:session.halves)s.view.openCargo.put(half.getBlockPos(),session);
        try {
            var title=session.halves.length==1?first.getDisplayName():Component.translatable("container.chestDouble");
            p.openMenu(new SimpleMenuProvider((id,inventory,actor)->session.halves.length==2
                    ?ChestMenu.sixRows(id,inventory,session):ChestMenu.threeRows(id,inventory,session),title));
            if(!session.current())return false;
            for(var half:session.halves)session.signal(half,true);
            return true;
        } finally {
            if(!session.current())session.stopOpen(p);
        }
    }

    static boolean busy(Ship s, BlockPos at) {
        return s.view!=null&&s.view.openCargo.containsKey(at);
    }

    static boolean occupied(Ship s) {
        return s.view!=null&&!s.view.openCargo.isEmpty();
    }

    private boolean current() {
        return user.containerMenu instanceof ChestMenu menu&&menu.getContainer()==this;
    }

    @Override public boolean stillValid(Player player) {
        if(player!=user||view!=ship.view||!current()||!authorized(user,ship,inside)
                ||!target.equals(aim(user,ship,inside,null)))return false;
        var inner=Vessels.interior(user.server);
        for(var half:halves) {
            var at=half.getBlockPos();
            if(view.openCargo.get(at)!=this||half.isRemoved()||!inner.hasChunkAt(at)
                    ||inner.getBlockEntity(at)!=half||!half.canOpen(user))return false;
        }
        var state=inner.getBlockState(target);
        if(state.is(Blocks.BARREL))return halves.length==1;
        var mate=VesselTransfer.chestMate(inner,target,state,ship.min(),ship.max());
        return halves[halves.length-1].getBlockPos().equals(mate)
                &&ChestBlock.getContainer((ChestBlock)state.getBlock(),state,inner,target,false)!=null;
    }

    static void disconnect(ServerPlayer player) {
        if(player.containerMenu instanceof ChestMenu menu&&menu.getContainer() instanceof CabinCargo session)
            session.stopOpen(player);
    }

    private void signal(BaseContainerBlockEntity half,boolean open) {
        if(!(half.getLevel() instanceof ServerLevel level)||half.isRemoved())return;
        var pos=half.getBlockPos();
        if(!level.hasChunkAt(pos)||level.getBlockEntity(pos)!=half)return;
        // A real opener counter would look for a nearby player in the wrong dimension.
        // Drive the cabin's client animation with the public vanilla event instead.
        if(half instanceof ChestBlockEntity)level.blockEvent(pos,half.getBlockState().getBlock(),1,open?1:0);
    }

    @Override public void stopOpen(Player player) {
        for(var half:halves)if(view.openCargo.remove(half.getBlockPos(),this))signal(half,false);
    }

    // Delegate every slot to the actual container. Vanilla checks stillValid before handling
    // clicks and closes invalid menus each tick. No cross-level vanilla opener counters.
    @Override public int getContainerSize(){return contents.getContainerSize();}
    @Override public boolean isEmpty(){return contents.isEmpty();}
    @Override public ItemStack getItem(int slot){return contents.getItem(slot);}
    @Override public ItemStack removeItem(int slot,int count){return contents.removeItem(slot,count);}
    @Override public ItemStack removeItemNoUpdate(int slot){return contents.removeItemNoUpdate(slot);}
    @Override public void setItem(int slot,ItemStack item){contents.setItem(slot,item);}
    @Override public void setChanged(){contents.setChanged();}
    @Override public void clearContent(){contents.clearContent();}
}
