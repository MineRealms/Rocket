package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import java.util.*;
import static net.minecraft.commands.Commands.*;
import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselLedger.*;

final class VesselCommands {
    private record Corner(String world,BlockPos a,BlockPos b){}
    private static final Map<ServerPlayer,Corner> selection=new WeakHashMap<>();
    private static BlockPos aim(ServerPlayer p){
        var eye=p.getEyePosition();
        var hit=p.level().clip(new ClipContext(eye,eye.add(p.getLookAngle().scale(8)),ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p));
        return hit.getType()==HitResult.Type.BLOCK?hit.getBlockPos():null;
    }
    private static String world(ServerPlayer p){return p.level().dimension().location().toString();}
    private static Ship current(ServerPlayer p){
        if(p.level().dimension().equals(Vessels.WORLD))return Vessels.aboard(p);
        return Vessels.log(p.server).ships.values().stream()
                .filter(s->s.phase==Phase.LIVE&&s.member(p.getUUID())&&s.world.equals(world(p))&&p.distanceToSqr(s.origin)<=24*24)
                .min(Comparator.comparingDouble(s->p.distanceToSqr(s.origin))).orElse(null);
    }
    private static int result(ServerPlayer p,boolean success){
        Vessels.tell(p,success?"ok":"denied");return success?1:0;
    }
    private static int run(ServerPlayer p,String op){
        if(op.equals("help")){p.sendSystemMessage(Component.translatable("ia.vessel.help"));return 1;}
        if(op.equals("exit"))return result(p,Vessels.exit(p));
        if(op.equals("first")||op.equals("second")||op.equals("assemble")){
            var pos=aim(p);
            var sel=selection.get(p);
            if(pos==null||!Vessels.build(p,pos)||p.level().dimension().equals(Vessels.WORLD))return result(p,false);
            if(op.equals("first"))selection.put(p,new Corner(world(p),pos,null));
            else if(sel==null||!sel.world.equals(world(p)))return result(p,false);
            else if(op.equals("second"))selection.put(p,new Corner(world(p),sel.a,pos));
            else {
                if(sel.b==null)return result(p,false);
                var min=new BlockPos(Math.min(sel.a.getX(),sel.b.getX()),Math.min(sel.a.getY(),sel.b.getY()),Math.min(sel.a.getZ(),sel.b.getZ()));
                var max=sel.a.offset(sel.b.subtract(min));
                if(Vessels.assemble(p,pos,min,max)==null)return result(p,false);
                selection.remove(p);return result(p,true);
            }
            Vessels.tell(p,"corner",pos.toShortString());return 1;
        }
        var s=current(p);
        if(s==null)return result(p,false);
        if(op.equals("status")){
            p.sendSystemMessage(Component.translatable("ia.vessel.status",s.cells.size(),Math.round(s.body.mass),
                BlockPos.containing(s.origin).toShortString(),s.connected?1:0,s.drive==null?"–":s.drive.toString()));
            return 1;
        }
        return result(p,switch(op){
            case "enter" -> Vessels.enter(p,s.id);
            case "align" -> Vessels.align(p,s.id);
            case "restore" -> Vessels.restore(p,s.id);
            case "bind" -> Vessels.bind(p,s);
            case "helm" -> {
                if(!Vessels.control(p,s.id,p.getLookAngle(),Vec3.ZERO,false))yield false;
                s.helm=true;yield true;
            }
            case "brake","coast" -> Vessels.control(p,s.id,Vec3.ZERO,Vec3.ZERO,op.equals("brake"));
            default -> false;
        });
    }
    static int roster(ServerPlayer p,ServerPlayer guest,boolean add){
        var s=current(p);var who=guest.getUUID();
        if(s==null||!s.owner.equals(p.getUUID())||who.equals(s.owner)||Vessels.aboard(guest)==s&&!add)return result(p,false);
        if(!(add?s.crew.add(who):s.crew.remove(who)))return result(p,false);
        if(Vessels.log(p.server).write(s))return result(p,true);
        if(add)s.crew.remove(who);else s.crew.add(who);
        return result(p,false);
    }
    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack,Float> axis(String name) {
        return argument(name, FloatArgumentType.floatArg(-1,1)).suggests((ctx, builder) ->
                net.minecraft.commands.SharedSuggestionProvider.suggest(List.of("-1","-0.5","0","0.5","1"),builder));
    }

    private static int patches(ServerPlayer player, int amount) {
        int result = VesselStores.command(player, Vessels.aboard(player), amount);
        if (result == 0) player.sendSystemMessage(Component.translatable("ia.actions.patches.denied"));
        return result;
    }

    private static int hull(ServerPlayer player, String action) {
        int result = BeltWeather.command(player, current(player), action);
        if (result == 0) player.sendSystemMessage(Component.translatable("ia.actions.hull.denied"));
        return result;
    }

    static void register(CommandDispatcher<CommandSourceStack> d){
        var root=literal("vessel").executes(c->run(c.getSource().getPlayerOrException(),"help"));
        for(String op:List.of("first","second","assemble","enter","exit","bind","align","helm","brake","coast","restore","status"))
            root.then(literal(op).executes(c->run(c.getSource().getPlayerOrException(),op)));
        for(String op:List.of("allow","revoke"))root.then(literal(op).then(argument("player",EntityArgument.player())
            .executes(c->roster(c.getSource().getPlayerOrException(),EntityArgument.getPlayer(c,"player"),op.equals("allow")))));
        for(String op:List.of("thrust","spin"))root.then(literal(op).then(axis("x")
            .then(axis("y").then(axis("z").executes(c->{
                var p=c.getSource().getPlayerOrException();
                var s=Vessels.aboard(p);
                var v=new Vec3(FloatArgumentType.getFloat(c,"x"),FloatArgumentType.getFloat(c,"y"),FloatArgumentType.getFloat(c,"z"));
                return result(p,s!=null&&Vessels.control(p,s.id,op.equals("spin")?Vec3.ZERO:v,op.equals("spin")?v:Vec3.ZERO,false));
            })))));
        root.then(literal("shift")
                .executes(c->VesselShift.command(c.getSource().getPlayerOrException(),-1))
                .then(literal("stop").executes(c->VesselShift.command(c.getSource().getPlayerOrException(),0)))
                .then(literal("start").then(argument("minutes",IntegerArgumentType.integer(1,15))
                        .suggests((ctx,b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(List.of("1","5","10","15"),b))
                        .executes(c->VesselShift.command(c.getSource().getPlayerOrException(),
                                IntegerArgumentType.getInteger(c,"minutes"))))));
        var hull=literal("hull").executes(c->hull(c.getSource().getPlayerOrException(),"status"));
        for(String op:List.of("repair","shield","drone","rescue"))
            hull.then(literal(op).executes(c->hull(c.getSource().getPlayerOrException(),op)));
        hull.then(literal("salvage")
                .executes(c->VesselRescue.salvage(c.getSource().getPlayerOrException(),false))
                .then(literal("confirm").executes(c->VesselRescue.salvage(c.getSource().getPlayerOrException(),true))));
        hull.then(literal("commission")
                .executes(c->VesselRescue.salvage(c.getSource().getPlayerOrException(),false,true))
                .then(literal("confirm").executes(c->VesselRescue.salvage(c.getSource().getPlayerOrException(),true,true))));
        hull.then(literal("field")
                .executes(c->VesselFieldRecovery.list(c.getSource().getPlayerOrException()))
                .then(argument("wreck",UuidArgument.uuid())
                        .suggests((ctx,b) -> {
                            var player=ctx.getSource().getPlayer();
                            if(player!=null)VesselFieldRecovery.suggest(player,b);
                            return b.buildFuture();
                        })
                        .executes(c->VesselFieldRecovery.transfer(c.getSource().getPlayerOrException(),
                                UuidArgument.getUuid(c,"wreck"),false))
                        .then(literal("confirm").executes(c->VesselFieldRecovery.transfer(c.getSource().getPlayerOrException(),
                                UuidArgument.getUuid(c,"wreck"),true)))));
        hull.then(literal("breakup")
                .executes(c->VesselRescue.arm(c.getSource().getPlayerOrException(),false,false))
                .then(literal("confirm").executes(c->VesselRescue.arm(c.getSource().getPlayerOrException(),true,false)))
                .then(literal("cancel").executes(c->VesselRescue.arm(c.getSource().getPlayerOrException(),false,true))));
        var spares=literal("spares").executes(c->patches(c.getSource().getPlayerOrException(),0));
        for(var op:List.of("deposit","withdraw"))
            spares.then(literal(op).then(argument("count",IntegerArgumentType.integer(1,VesselStores.CAPACITY))
                .suggests((ctx,b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(List.of("1","4","16","32","64"),b))
                .executes(c->{
                    var p=c.getSource().getPlayerOrException();
                    int count=IntegerArgumentType.getInteger(c,"count");
                    return patches(p,op.equals("deposit")?count:-count);
                })));
        hull.then(spares);
        root.then(hull);
        IaCommands.mount(d,root);
        IaCommands.mount(d,IaCommands.admin().then(literal("vessel").then(literal("conflicts")
                .executes(c->VesselReconciliation.list(c.getSource()))
                .then(argument("ship",net.minecraft.commands.arguments.UuidArgument.uuid())
                    .executes(c->VesselReconciliation.reconcile(c.getSource(),
                            net.minecraft.commands.arguments.UuidArgument.getUuid(c,"ship"),false))
                    .then(literal("confirm").executes(c->VesselReconciliation.reconcile(c.getSource(),
                            net.minecraft.commands.arguments.UuidArgument.getUuid(c,"ship"),true)))))));
        IaCommands.mount(d,IaCommands.admin().then(literal("vessel").then(literal("hull").then(
                literal("drill").executes(c -> {
                    var player=c.getSource().getPlayerOrException();
                    return BeltWeather.command(player,current(player),"drill");
                })))));
    }
}
