package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.elevator.*;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitPower;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** Only included by showcase.init.gradle. All test controls are confined to the copied single-player save. */
@Mod.EventBusSubscriber(modid=IA.MODID)
public final class Showcase {
    static final Path ROOT=Path.of(System.getProperty("astra.showcase.dir")).toAbsolutePath().normalize();
    static final UUID QA=UUID.nameUUIDFromBytes("Astra elevator regression".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    static final BlockPos UV=new BlockPos(2048,81,2048), UHV=new BlockPos(2048,81,4096);
    private static ServerPlayer viewer;
    private static int age;
    private static volatile String shot;
    private static boolean clean, priorHud;
    private static boolean active(ServerPlayer p) {
        return p!=null && !p.server.isDedicatedServer() && !p.server.isPublished()
                && p.server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(ROOT.resolve("saves/X60"));
    }
    @SubscribeEvent public static void commands(RegisterCommandsEvent e) {
        var cmd=Commands.literal("x60").executes(ctx -> menu(ctx.getSource().getPlayerOrException()));
        for(String key:new String[]{"uv","uhv","overview","tower","ride","exit","recharge","panel"})
            cmd.then(Commands.literal(key).executes(ctx->perform(ctx.getSource().getPlayerOrException(),key)));
        e.getDispatcher().register(cmd);
    }
    static int menu(ServerPlayer p) {
        if (!active(p)) return 0;
        var text = Component.literal("§bX-60  §r");
        if (p.serverLevel() == p.server.overworld() && !p.isPassenger()) {
            text.append(link("普通梯", "uv")).append(link("重型梯", "uhv"))
                    .append(link("普通梯全景", "overview")).append(link("重型梯全景", "tower"));
        }
        if (!p.isPassenger()) text.append(link("调度面板", "panel"));
        text.append(link(p.isPassenger() ? "操作气闸" : "登舱", "ride"));
        p.sendSystemMessage(text);
        p.sendSystemMessage(Component.literal("§7地面选梯 → 主控旁登舱 → R 发车 → 到站按 R 出舱。输入 /x60 重新打开。"));
        return 1;
    }
    static Component link(String label, String key) {
        return Component.literal("[" + label + "] ").withStyle(s -> s.withColor(net.minecraft.ChatFormatting.AQUA)
                .withClickEvent(new net.minecraft.network.chat.ClickEvent(
                        net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/x60 " + key)));
    }
    static void prepare(ServerPlayer p) {
        var data=StationData.get(p.server);
        var level=p.server.overworld();
        var a=data.elevatorAt(UV);
        var b=data.elevatorAt(UHV);
        if(a==null || b==null) throw new IllegalStateException("Use a completed elevatorcrew world");
        for(var s:java.util.List.of(a,b)) {
            if(s.owner.equals(QA)) data.transfer(s,p.getUUID());
            s.name=s.isHeavyElevator()?"天枢 · 重载港":"望舒 · 客运港";
            var c=s.elevatorGround();
            level.getChunkAt(c);
            // Anchor the runway and its two edge lights in the flat test world's actual terrain.
            for(int side : new int[]{-1,1}) for(int z:new int[]{-4,-15}) {
                for(int y=-2;y>=-141;y--) {
                    var foot=c.offset(4*side,y,z);
                    if(level.isEmptyBlock(foot))
                        level.setBlockAndUpdate(foot,(y%7==0?Blocks.CYAN_TERRACOTTA:Blocks.POLISHED_DEEPSLATE).defaultBlockState());
                }
            }
            if(!s.isHeavyElevator()) {
                for(int x:new int[]{-12,17}) for(int z:new int[]{1,30})
                    for(int y=-2;y>=-141;y--) {
                        var at=c.offset(x,y,z);
                        if(level.isEmptyBlock(at)) level.setBlockAndUpdate(at,
                                (y%7==0?Blocks.GRAY_CONCRETE:Blocks.POLISHED_DEEPSLATE).defaultBlockState());
                    }
                for(int x=-25;x<=-15;x++) for(int z=-9;z<=1;z++) {
                    var at=c.offset(x,-1,z);
                    if(level.isEmptyBlock(at)) level.setBlockAndUpdate(at,Blocks.POLISHED_DEEPSLATE.defaultBlockState());
                }
            }
            // North-facing approach apron, outside the two GT patterns.
            for(int x=-5;x<=5;x++) for(int z=1;z<=16;z++) {
                var at=c.offset(x,-1,-z);
                if(level.isEmptyBlock(at)) level.setBlockAndUpdate(at,
                    (Math.abs(x)==5?Blocks.CYAN_TERRACOTTA:Math.abs(x)==3 && z%3!=0?Blocks.YELLOW_CONCRETE:
                            z%4==0?Blocks.SMOOTH_STONE:Blocks.POLISHED_DEEPSLATE).defaultBlockState());
            }
        }
        data.setDirty();
        var suit=new ItemStack(LunarContent.COLD_EVA_SUIT.get());
        EvaSuitPower.receive(suit,EvaSuitPower.CAPACITY,false);
        p.setItemSlot(EquipmentSlot.CHEST,suit);
        p.setGameMode(GameType.CREATIVE);
        for(int i=0;i<9;i++) if(p.getInventory().getItem(i).isEmpty()) { p.getInventory().selected=i; break; }
        level.setDayTime(2000);
        for(var key:java.util.List.of(GameRules.RULE_DAYLIGHT,GameRules.RULE_DOMOBSPAWNING,GameRules.RULE_WEATHER_CYCLE))
            level.getGameRules().getRule(key).set(false,p.server);
        recharge(p);
        if (p.serverLevel()==level) perform(p,"overview");
        else p.sendSystemMessage(Component.literal("§bX-60   §f/astra elevator board  从站台返程"));
        menu(p);
        LogUtils.getLogger().info("X60_DEMO_READY {} {}",a.label(),b.label());
    }
    static void recharge(ServerPlayer p) {
        var level=p.server.overworld();
        var pos=HeavyElevatorModules.driveController(ElevatorTerminalLayout.heavyGroundDatum(UHV).offset(58,8,-58)).offset(-6,1,0);
        level.getChunkAt(pos);
        if(MetaMachine.getMachine(level,pos) instanceof EnergyHatchPartMachine hatch) {
            hatch.energyContainer.addEnergy(hatch.energyContainer.getEnergyCapacity()-hatch.energyContainer.getEnergyStored());
            LogUtils.getLogger().info("X60_DEMO_ENERGY {}",hatch.energyContainer.getEnergyStored());
        }
    }
    static int perform(ServerPlayer p,String cmd) {
        if(!active(p)) return 0;
        if(cmd.equals("close")) { p.closeContainer(); return 1; }
        if(cmd.equals("recharge")) { recharge(p); return 1; }
        if(p.getVehicle() instanceof ElevatorCabinEntity car) {
            if(cmd.equals("ride") || cmd.equals("exit")) car.useControls(p);
            return 1;
        }
        if(cmd.equals("ride") || cmd.equals("panel")) {
            if(cmd.equals("ride") && ElevatorTrips.boardAtPlatform(p)) {
                LogUtils.getLogger().info("X60_PLATFORM_BOARD {} {}",p.level().dimension().location(),p.position());
                return 1;
            }
            BlockPos here=p.blockPosition();
            var level=p.serverLevel();
            for(var at:BlockPos.withinManhattan(here,7,5,7)) {
                if(!here.closerThan(at,8) || !(MetaMachine.getMachine(level,at) instanceof ElevatorTerminalMachine t)) continue;
                if(cmd.equals("panel")) { com.gregtechceu.gtceu.api.gui.factory.MachineUIFactory.INSTANCE.openUI(t,p); return 1; }
                if(ElevatorTrips.board(p,t,-1)) return 1;
                break;
            }
            p.sendSystemMessage(Component.literal("请靠近主控，等候动力井加载后再试。"));
            return 0;
        }
        if(p.isPassenger() || p.serverLevel()!=p.server.overworld()) return 0;
        if(!java.util.Set.of("uv","uhv","overview","tower").contains(cmd)) return 0;
        boolean heavy=cmd.equals("uhv") || cmd.equals("tower");
        boolean overview=cmd.equals("tower") || cmd.equals("overview");
        var c=heavy?UHV:UV;
        var level=p.server.overworld();
        level.getChunkAt(c);
        if(heavy) recharge(p);
        double dx=overview?(heavy?70:32):0, dz=overview?(heavy?-50:-40):-3;
        float yaw=overview?(heavy?25f:25f):0;
        p.teleportTo(level,c.getX()+.5+dx,c.getY()+(overview?(heavy?64:25):0),c.getZ()+.5+dz,yaw,overview?(heavy?6:12):18);
        p.getAbilities().flying=overview;
        p.onUpdateAbilities();
        p.fallDistance=0;
        LogUtils.getLogger().info("X60_DEMO_VIEW {}",cmd);
        return 1;
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e) {
        if(e.phase!=TickEvent.Phase.END) return;
        var server=e.getServer();
        if(server.getPlayerList().getPlayers().size()!=1) return;
        var p=server.getPlayerList().getPlayers().get(0);
        if(!active(p)) return;
        if(viewer!=p) { viewer=p; age=0; }
        if(++age==25) prepare(p);
        if(age>25 && age%10==0) {
            var path=ROOT.resolve("view.txt");
            if(!Files.isRegularFile(path)) return;
            try {
                String key=Files.readString(path).trim();
                Files.delete(path);
                if(key.matches("snap_[a-z0-9_]+")) shot=key+".png";
                else perform(p,key);
            } catch(java.io.IOException ex) { LogUtils.getLogger().warn("Demo view unavailable",ex); }
        }
    }
    @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e) {
        if(e.phase!=TickEvent.Phase.END || shot==null) return;
        var mc=Minecraft.getInstance();
        if(shot.startsWith("snap_clean") && !clean) {
            priorHud=mc.options.hideGui;
            mc.options.hideGui=true;
            clean=true;
            return;
        }
        if(clean) { mc.options.hideGui=priorHud; clean=false; }
        String file=shot;
        shot=null;
        Screenshot.grab(mc.gameDirectory,file,mc.getMainRenderTarget(),msg->LogUtils.getLogger().info("X60_SHOWCASE {}",msg.getString()));
    }
}
