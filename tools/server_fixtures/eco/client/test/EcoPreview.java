package test;
import cn.minerealms.ImmersiveAstra.environment.industry.*;
import cn.minerealms.ImmersiveAstra.environment.*;
import cn.minerealms.ImmersiveAstra.client.eco.EnvironmentScreen;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.*;
import net.minecraft.world.item.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.GameType;
/** Disposable integrated-world smoke test only. Invoke after joining a marked scratch save. */
public class EcoPreview {
    static void shot(Minecraft mc,String name){
        net.minecraft.client.Screenshot.grab(mc.gameDirectory,name+".png",mc.getMainRenderTarget(),
                msg->System.out.println("ECO_CLIENT SHOT "+name+" "+msg.getString()));
    }
    static int phase; static volatile boolean ready; static volatile Throwable err;
    static long opened;
    static final BlockPos at=new BlockPos(88,195,88);
    static void setup(ServerPlayer p) throws Exception {
        var l=p.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse("gcyr:mars")));
        p.setGameMode(GameType.CREATIVE);
        l.setDayTime(5800);
        l.getChunkAt(at);
        for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)for(int y=-1;y<4;y++)
            if(Math.abs(x)==2||Math.abs(z)==2||y==-1||y==3)l.setBlockAndUpdate(at.offset(x,y,z),(y<0?Blocks.IRON_BLOCK:Blocks.GLASS).defaultBlockState());
        p.teleportTo(l,88.5,195,88.5,3f,2f);
        var pos=at.west(2);
        var block=HabitatBlocks.SHELTER.get();
        var state=block.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING,Direction.EAST);
        l.setBlockAndUpdate(pos,state);block.setPlacedBy(l,pos,state,p,ItemStack.EMPTY);
        var habitat=(HabitatController)l.getBlockEntity(pos);
        supply(habitat,18000,160);
        var site=at.east(4);
        var service=ServiceBlocks.STATION.get();
        l.setBlockAndUpdate(site,service.defaultBlockState());
        service.setPlacedBy(l,site,service.defaultBlockState(),p,ItemStack.EMPTY);
        var tile=l.getBlockEntity(site);
        var base=tile.getClass().getSuperclass();
        var use=base.getDeclaredMethod("interact",ServerLevel.class,ServerPlayer.class,InteractionHand.class);
        use.setAccessible(true);
        for(var item:new Item[]{ServiceBlocks.CYCLONE.get(),ServiceBlocks.FILTER.get()}){
            p.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(item,item==ServiceBlocks.CYCLONE.get()?1:26));
            use.invoke(tile,l,p,InteractionHand.OFF_HAND);
        }
        p.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
        var f=tile.getClass().getDeclaredField("power");f.setAccessible(true);
        var battery=f.get(tile);
        var give=battery.getClass().getDeclaredMethod("restore",int.class);give.setAccessible(true);give.invoke(battery,232000);
    }
    static void emit(ServerPlayer p){
        var l=p.serverLevel();
        for(int x=-5;x<=5;x++)for(int z=-5;z<=5;z++){
            var q=at.offset(x*16,0,z*16);
            int v=Math.max(0,92-(x+1)*(x+1)*6-(z+1)*(z+1)*11)+Math.max(0,69-(x-3)*(x-3)*13-(z-3)*(z-3)*16);
            EcoGrid.emitSurface(l,q,p.getUUID(),"dust",v);
        }
        int i=0;
        for(String k:"heat acid water soil stress".split(" "))EcoGrid.emit(l,at,p.getUUID(),k,new int[]{39,16,53,23,35}[i++]);
        EcoGrid.emit(l,at,java.util.UUID.randomUUID(),"heat",2);
        System.out.println("ECO_CLIENT "+EnvironmentPanel.snapshot(p).getCompound("plant"));
    }
    static void click(Minecraft mc,int x,int y){
        var gui=mc.screen;
        float sc=Math.min(1.3f,Math.min((gui.width-8f)/478,(gui.height-8f)/282));
        gui.mouseClicked((int)((gui.width-478*sc)/2)+x*sc,(int)((gui.height-282*sc)/2)+y*sc,0);
    }
    static void tick(Minecraft mc,net.minecraft.server.MinecraftServer s) throws Exception{
        var dir=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        if (!java.nio.file.Files.isRegularFile(dir.resolve("ia-cabin-qa.flag"))
                || !s.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize()
                  .equals(dir.resolve("saves/IA-Cabin")))return;
        if(err!=null)throw new AssertionError(err);
        if(phase==0){
            phase++;
            s.execute(()->{try{setup(s.getPlayerList().getPlayers().get(0));ready=true;}catch(Throwable t){err=t;}});
            opened=System.currentTimeMillis();return;
        }
        if(!ready||phase==1 && System.currentTimeMillis()-opened<4400)return;
        if(phase==1){
            if(!mc.level.dimension().location().getPath().equals("mars")||mc.screen!=null)return;
            s.execute(()->emit(s.getPlayerList().getPlayers().get(0)));
            mc.player.connection.sendCommand("ia environment panel");phase++;return;
        }
        if(!(mc.screen instanceof EnvironmentScreen screen))return;

        if(phase==200)return;
        if(System.currentTimeMillis()-opened<125)return;
        opened=System.currentTimeMillis();
        switch(phase++){
            case 10 -> shot(mc,"eco-map");
            case 13 -> click(mc,140,44);
            case 18 -> shot(mc,"eco-plant");
            case 20,22 -> click(mc,68,236);
            case 31 -> {
                var f=screen.getClass().getDeclaredField("data");f.setAccessible(true);
                var plant=((CompoundTag)f.get(screen)).getCompound("plant");
                System.out.println("ECO_CLIENT paused "+plant);shot(mc,"eco-pause");
                if(!plant.getBoolean("paused"))throw new AssertionError("pause failed");
            }
            case 33,35 -> click(mc,68,236);
            case 43 -> {
                var f=screen.getClass().getDeclaredField("data");f.setAccessible(true);
                var plant=((CompoundTag)f.get(screen)).getCompound("plant");
                if(plant.getBoolean("paused"))throw new AssertionError("resume failed");
                click(mc,220,44);
            }
            case 50 -> shot(mc,"eco-room");
            case 52 -> click(mc,320,44);
            case 59 -> shot(mc,"eco-bio");
            case 61 -> click(mc,420,44);
            case 68 -> shot(mc,"eco-planet");
            case 71 -> click(mc,55,44);
            case 76,78 -> click(mc,279,236);
            case 88 -> {
                var f=screen.getClass().getDeclaredField("data");f.setAccessible(true);
                var data=(CompoundTag)f.get(screen);
                if(!data.getBoolean("signed") || data.getInt("signatures")!=1)throw new AssertionError("consent not recorded");
                shot(mc,"eco-consent");
            }
            case 92,94 -> click(mc,279,236);
            case 105 -> {
                var f=screen.getClass().getDeclaredField("data");f.setAccessible(true);
                if(((CompoundTag)f.get(screen)).getBoolean("signed"))throw new AssertionError("withdrawal not recorded");
                System.out.println("ECO_CLIENT COMPLETE");mc.stop();
            }
        }
    }
    private static Object field(HabitatController tile, String name) throws Exception {
        var field = HabitatController.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(tile);
    }

    private static void supply(HabitatController tile, int power, int oxygen) throws Exception {
        var battery = field(tile, "battery");
        battery.getClass().getSuperclass().getMethod("receiveEnergy", int.class, boolean.class)
                .invoke(battery, power, false);
        if (oxygen == 0) return;
        var tank = field(tile, "oxygen");
        String root = "com.gregtechceu.gtceu.";
        Class<?> table;
        try {
            table = Class.forName(root + "common.data.GTMaterials");
        } catch (ClassNotFoundException missing) {
            table = Class.forName(root + "data.material.GTMaterials");
        }
        var material = table.getField("Oxygen").get(null);
        var stack = material.getClass().getMethod("getFluid", int.class).invoke(material, oxygen);
        for (var method : tank.getClass().getSuperclass().getMethods()) {
            if (!method.getName().equals("fill") || method.getParameterCount() != 2
                    || !method.getParameterTypes()[0].isInstance(stack)) continue;
            var execute = java.util.Arrays.stream(method.getParameterTypes()[1].getEnumConstants())
                    .filter(e -> e.toString().equals("EXECUTE")).findFirst().orElseThrow();
            require((int) method.invoke(tank, stack, execute) == oxygen, "Oxygen insertion");
            return;
        }
        throw new AssertionError("Missing fluid handler");
    }

    static void require(boolean ok,Object message){if (!ok)throw new AssertionError(message);}
}
