package cn.minerealms.ImmersiveAstra.telemetry;

import cn.minerealms.ImmersiveAstra.Astra;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.*;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import java.util.*;

public final class TelemetryWall extends SavedData {
    public static final DeferredHolder<Block,Block> FRAME = block("telemetry_frame");
    public static final DeferredHolder<Block,Block> PANEL = block("telemetry_panel");
    public static final DeferredHolder<Item,? extends Item> POINTER = Astra.ITEMS.register("telemetry_pointer", Pointer::new);
    static final List<String> PAGES = List.of("pad","flight","station","satellite","freight");
    final Map<Long, CompoundTag> walls = new HashMap<>();

    private static DeferredHolder<Block,Block> block(String name) {
        DeferredHolder<Block,Block> b = Astra.BLOCKS.register(name, Tile::new);
        Astra.ITEMS.register(name, () -> new BlockItem(b.get(),new Item.Properties()));
        return b;
    }
    public static List<ItemLike> displayItems() { return List.of(FRAME.get(),PANEL.get(),POINTER.get()); }
    public static void register(IEventBus bus) { net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(TelemetryNetwork::tick); }
    static TelemetryWall get(ServerLevel l) {
        return l.getDataStorage().computeIfAbsent(new Factory<>(TelemetryWall::new,(t, registries) -> {
            var d = new TelemetryWall();
            for(var k : t.getAllKeys()) d.walls.put(Long.parseLong(k),t.getCompound(k));
            return d;
        }),"immersiveastra_walls");
    }
    public CompoundTag save(CompoundTag t,HolderLookup.Provider registries) { walls.forEach((k,v)->t.put(k.toString(),v)); return t; }
    static boolean tile(Level l,BlockPos p) { return l.hasChunkAt(p) && l.getBlockState(p).getBlock() instanceof Tile; }
    static CompoundTag detect(ServerLevel l,BlockPos pos, Direction right) {
        BlockPos p=pos;
        for(int i=0;i<17 && tile(l,p.relative(right.getOpposite()));i++) p=p.relative(right.getOpposite());
        for(int i=0;i<9 && tile(l,p.below());i++) p=p.below();
        int w=0,h=0;
        while(w<=16 && tile(l,p.relative(right,w))) w++;
        while(h<=8 && tile(l,p.above(h))) h++;
        if(w<3 || w>16 || h<3 || h>8 || w>4*h || h>2*w) return null;
        for(int x=0;x<w;x++) for(int y=0;y<h;y++) {
            var at=p.relative(right,x).above(y);
            if(x==0 && tile(l,at.relative(right.getOpposite())) || x==w-1 && tile(l,at.relative(right))
                || y==0 && tile(l,at.below()) || y==h-1 && tile(l,at.above())) return null;
            var expected=(x==0||x==w-1||y==0||y==h-1)?FRAME:PANEL;
            if(!l.hasChunkAt(at) || !l.getBlockState(at).is(expected.get()) || tile(l,at.relative(right.getClockWise())) || tile(l,at.relative(right.getCounterClockWise()))) return null;
        }

        var t=new CompoundTag();
        t.putLong("anchor",p.asLong()); t.putInt("width",w); t.putInt("height",h); t.putBoolean("east",right==Direction.EAST);
        return t;
    }
    static CompoundTag form(ServerLevel l,BlockPos pos) {
        for(var dir:List.of(Direction.EAST,Direction.SOUTH)) {
            var shape=detect(l,pos,dir);
            if(shape==null) continue;
            var data=get(l); long anchor=shape.getLong("anchor"); var old=data.walls.get(anchor);
            if(old!=null && old.getInt("width")==shape.getInt("width") && old.getInt("height")==shape.getInt("height") && old.getBoolean("east")==shape.getBoolean("east")) return old;
            shape.putUUID("id",UUID.randomUUID()); data.walls.put(anchor,shape); data.setDirty(); return shape;
        }
        return null;
    }
    static class Tile extends Block {
        Tile(){super(Properties.of().strength(2).sound(SoundType.METAL));}
        @Override public void onPlace(BlockState s,Level level,BlockPos p,BlockState old,boolean moving) {
            super.onPlace(s,level,p,old,moving);
            if(level instanceof ServerLevel l && !old.is(s.getBlock())) {
                var data=get(l);
                if(data.walls.values().removeIf(t->{
                    for(var side:Direction.values()) if(contains(t,p.relative(side)) && !contains(t,p)) return true;
                    return false;
                })) data.setDirty();
                form(l,p);
            }
        }
        @Override public void onRemove(BlockState s,Level level,BlockPos p,BlockState next,boolean moving) {
            super.onRemove(s,level,p,next,moving);
            if(level instanceof ServerLevel l && !next.is(s.getBlock())) {
                var d=get(l);
                if(d.walls.values().removeIf(t->contains(t,p))) d.setDirty();
                for(var side:Direction.values()) if(tile(l,p.relative(side))) l.scheduleTick(p.relative(side),l.getBlockState(p.relative(side)).getBlock(),1);
            }
        }
        @Override public void tick(BlockState state, ServerLevel l, BlockPos p, net.minecraft.util.RandomSource random) { form(l,p); }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level level,BlockPos p,Player actor,BlockHitResult hit) {
            var hand=InteractionHand.MAIN_HAND;
            if(actor.isSpectator())return InteractionResult.PASS;
            if(actor instanceof ServerPlayer player) click(player,hand,hit);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
    static boolean contains(CompoundTag t,BlockPos p) {
        var a=BlockPos.of(t.getLong("anchor")); var delta=p.subtract(a);
        int x=t.getBoolean("east")?delta.getX():delta.getZ(),z=t.getBoolean("east")?delta.getZ():delta.getX();
        return z==0 && x>=0 && x<t.getInt("width") && delta.getY()>=0 && delta.getY()<t.getInt("height");
    }
    static void say(ServerPlayer p,String msg){p.displayClientMessage(Component.translatable("astra.telemetry."+msg),true);}
    static void click(ServerPlayer p,InteractionHand hand,BlockHitResult hit) {
        var l=p.serverLevel(); var wall=form(l,hit.getBlockPos());
        if(wall==null || !contains(wall,hit.getBlockPos())) {
            p.displayClientMessage(Component.translatable("astra.telemetry.wall_shape"),true);
            return;
        }
        var db=TelemetryAssets.get(p.server); var held=p.getItemInHand(hand); var binding=held.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.EMPTY).copyTag().getCompound("Telemetry");
        if(binding!=null && binding.hasUUID("Center") && (held.is(TelemetrySystems.PAD.get()) || held.is(POINTER.get()) && p.isShiftKeyDown())) {
            var id=binding.getUUID("Center");
            if(!db.canView(id,p.getUUID()) || wall.hasUUID("center") && !db.canView(wall.getUUID("center"),p.getUUID())) {say(p,"denied");return;}
            long count=0;
            for(var dim:p.server.getAllLevels()) count+=get(dim).walls.values().stream().filter(t->t!=wall && t.hasUUID("center") && t.getUUID("center").equals(id)).count();
            if(count>=2){say(p,"limit");return;}
            wall.putUUID("center",id); get(l).setDirty(); say(p,"wall_linked");return;
        }
        if(!wall.hasUUID("center")) {say(p,"wall_help");return;}
        if(!db.canView(wall.getUUID("center"),p.getUUID())) {say(p,"denied");return;}
        var a=BlockPos.of(wall.getLong("anchor")); var loc=hit.getLocation();
        double x=(wall.getBoolean("east")?loc.x-a.getX():loc.z-a.getZ())/wall.getInt("width");
        if(hit.getDirection()==Direction.NORTH || hit.getDirection()==Direction.EAST) x=1-x;
        String key=loc.y-a.getY()<1+(wall.getInt("height")-2)*.30?"focus":"page";
        int n=wall.getInt(key)+(x<.5?-1:1);
        wall.putInt(key,key.equals("page")?Math.floorMod(n,PAGES.size()):n);get(l).setDirty();
        say(p,"group."+PAGES.get(wall.getInt("page")));
    }
    static class Pointer extends Item {
        Pointer(){super(new Properties().stacksTo(1));}
        @Override public InteractionResult onItemUseFirst(ItemStack s, net.minecraft.world.item.context.UseOnContext c) {
            if(c.getPlayer() instanceof ServerPlayer p) fire(p,c.getHand());
            return InteractionResult.sidedSuccess(c.getLevel().isClientSide);
        }
        @Override public InteractionResultHolder<ItemStack> use(Level l,Player actor,InteractionHand h){
            if(actor instanceof ServerPlayer p) fire(p,h);
            return InteractionResultHolder.sidedSuccess(actor.getItemInHand(h),l.isClientSide);
        }
        void fire(ServerPlayer p,InteractionHand h){
            if (p.isSpectator() || p.getCooldowns().isOnCooldown(this)) return;
            p.getCooldowns().addCooldown(this, 5);
            var l=p.serverLevel(); var eye=p.getEyePosition(); var dir=p.getLookAngle();
            var hit=l.clip(new ClipContext(eye,eye.add(dir.scale(32)),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
            var end=hit.getLocation(); double distance=eye.distanceTo(end);
            for(double i=.6;i<distance;i+=.35){var v=eye.add(dir.scale(i)); l.sendParticles(DustParticleOptions.REDSTONE,v.x,v.y-.04,v.z,1,0,0,0,0);}
            if(hit.getType()!=HitResult.Type.BLOCK) return;
            l.sendParticles(DustParticleOptions.REDSTONE,end.x,end.y,end.z,8,.035,.035,.035,0);
            var pos=hit.getBlockPos();
            if(tile(l,pos)) click(p,h,hit);
            else if(MetaMachine.getMachine(l,pos) instanceof TelemetryCenterMachine center){
                var asset=TelemetryAssets.get(p.server).at(center.address());
                if(center.isFormed() && TelemetryAssets.mayView(asset,p.getUUID())){
                    var tag=center.address().write(); tag.putUUID("Center",asset.id); net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA,p.getItemInHand(h),data->data.put("Telemetry",tag));say(p,"pointer_linked");
                }
            } else if(l.getBlockState(pos).is(TelemetrySystems.WALL_DISPLAY.get())) TelemetryPad.point(p,pos);
        }
    }
}
