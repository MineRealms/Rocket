package cn.minerealms.ImmersiveAstra.rocket;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=ExampleMod.MODID)
public final class RocketCommands {
    private RocketCommands() {}
    @SubscribeEvent public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("rocket")
            .then(Commands.literal("site").requires(s->s.hasPermission(2)).executes(c->site(c.getSource())))
            .then(Commands.literal("board").executes(c->board(c.getSource())))
            .then(Commands.literal("launch").executes(c->command(c.getSource(),"launch")))
            .then(Commands.literal("return").executes(c->command(c.getSource(),"return")))
            .then(Commands.literal("cabin").executes(c->command(c.getSource(),"cabin")))
            .then(Commands.literal("seat").executes(c->command(c.getSource(),"seat")))
            .then(Commands.literal("test").requires(s->s.hasPermission(2)).then(Commands.argument("state",StringArgumentType.word()).suggests((c,b)-> { for(String s:new String[]{"coast","orbit","reentry","chutes","landed"})b.suggest(s);return b.buildFuture(); }).executes(c->command(c.getSource(),StringArgumentType.getString(c,"state"))))));
    }
    private static int site(CommandSourceStack source) {
        Vec3 p=source.getPosition();
        Vec3 center=p.add(24,0,0);
        var occupied=new net.minecraft.world.phys.AABB(center,center).inflate(64,160,64);
        if(!source.getLevel().getEntitiesOfClass(LaunchPadEntity.class,occupied).isEmpty()){
            source.sendFailure(Component.literal("A launch site already occupies this area. Move at least 128 blocks before building another."));return 0;
        }
        LaunchPadEntity pad=RocketRegistry.PAD.get().create(source.getLevel()); RocketEntity rocket=RocketRegistry.ROCKET.get().create(source.getLevel());
        if(pad==null||rocket==null)return 0;
        pad.setPos(p.x+24,p.y,p.z); rocket.setPos(p.x+24,p.y+121.1,p.z); rocket.initializePad(p.y+121.1); pad.attach(rocket);
        int deckY=(int)Math.floor(p.y+118.1);
        for(int x=4;x<=23;x++)for(int z=0;z<=3;z++)source.getLevel().setBlock(new net.minecraft.core.BlockPos((int)Math.floor(p.x+24)+x,deckY,(int)Math.floor(p.z)+z),net.minecraft.world.level.block.Blocks.BARRIER.defaultBlockState(),3);
        source.getLevel().addFreshEntity(pad);source.getLevel().addFreshEntity(rocket);
        source.sendSuccess(()->Component.literal("Launch site ready. /rocket board"),false);return 1;
    }
    private static RocketEntity nearest(CommandSourceStack source) {
        if(source.getEntity() instanceof ServerPlayer player && player.getVehicle() instanceof RocketEntity rocket)return rocket;
        return source.getLevel().getEntitiesOfClass(RocketEntity.class,new net.minecraft.world.phys.AABB(source.getPosition(),source.getPosition()).inflate(200),RocketEntity::isPrimaryCraft).stream().min(java.util.Comparator.comparingDouble(e->e.distanceToSqr(source.getPosition()))).orElse(null);
    }
    private static int board(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        RocketEntity rocket=source.getLevel().getEntitiesOfClass(RocketEntity.class,new net.minecraft.world.phys.AABB(source.getPosition(),source.getPosition()).inflate(200),
                e->e.isPrimaryCraft()&&e.getPassengers().isEmpty()&&(e.phase()==MissionPhase.PAD||e.phase()==MissionPhase.LANDED)).stream()
                .min(java.util.Comparator.<RocketEntity>comparingInt(e->e.phase()==MissionPhase.PAD?0:1).thenComparingDouble(e->e.distanceToSqr(source.getPosition()))).orElse(null);
        boolean success=rocket!=null&&rocket.board(source.getPlayerOrException());
        source.sendSuccess(()->Component.literal(success?"Boarded command module":"No available capsule within 200 blocks"),false);return success?1:0;
    }
    private static int command(CommandSourceStack source,String action) {
        RocketEntity rocket=nearest(source);if(rocket==null){source.sendFailure(Component.literal("No rocket within 200 blocks"));return 0;}
        if(!source.hasPermission(2) && !(source.getEntity() instanceof ServerPlayer player && player.getVehicle()==rocket)){source.sendFailure(Component.literal("Board the capsule first"));return 0;}
        String result=switch(action){case "launch"->rocket.launch();case "return"->rocket.deorbit();case "cabin"->rocket.toggleCabin();case "seat"->{rocket.seat();yield "Restraints secured";}default->rocket.testState(action);};
        source.sendSuccess(()->Component.literal(result),false);return 1;
    }
}
