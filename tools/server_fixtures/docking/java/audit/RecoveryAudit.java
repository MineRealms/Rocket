package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.belt.salvage.SalvageAudit;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import cn.minerealms.ImmersiveAstra.docking.DockLayout;
import cn.minerealms.ImmersiveAstra.docking.gt.DockMachines;
import net.minecraft.core.Direction;
import cn.minerealms.ImmersiveAstra.storage.PlayerCheckpoint;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import cn.minerealms.ImmersiveAstra.freight.FreightCrashAudit;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselLedger.*;

/** Test-only process fault. Must be invoked explicitly in a dedicated, marked run directory. */
public final class RecoveryAudit {
    private static final BlockPos CORE = new BlockPos(4, 224, 4);
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError("vessel recovery " + reason);
    }
    private static UUID id(int i) {
        return UUID.nameUUIDFromBytes(("vessel-recovery-" + i).getBytes(StandardCharsets.UTF_8));
    }
    private static BlockPos origin(int i) { return CORE.east(16 * i); }
    private static int count(ServerLevel level, BlockPos at) {
        if (level.isEmptyBlock(at)) return 0;
        var stack = ((BarrelBlockEntity)level.getBlockEntity(at)).getItem(0);
        check(stack.isEmpty() || stack.is(Items.DIAMOND), "unexpected inventory " + at);
        return stack.getCount();
    }

    private static void handoff(ServerPlayer pilot, int i) {
        boolean lifting = i < 4;
        int stage = i % 4;
        var server = pilot.server;
        var book = Vessels.log(server);
        var outside = pilot.serverLevel();
        var inside = Vessels.interior(server);
        var ship = new Ship(id(i), pilot.getUUID(), outside.dimension().location().toString(), origin(i), book.allocate());
        outside.getChunkAt(ship.source);
        inside.getChunkAt(ship.plot);
        pilot.setPos(ship.source.getX()+.5, ship.source.getY(), ship.source.getZ()+4.5);
        var src = lifting ? outside : inside;
        var dst = lifting ? inside : outside;
        var from = lifting ? ship.source : ship.plot;
        var to = lifting ? ship.plot : ship.source;
        check(src.isEmptyBlock(from) && src.isEmptyBlock(from.east()) && dst.isEmptyBlock(to)
                && dst.isEmptyBlock(to.east()), "fixture area not empty " + i);
        src.setBlockAndUpdate(from, Blocks.LODESTONE.defaultBlockState());
        src.setBlockAndUpdate(from.east(), Blocks.BARREL.defaultBlockState());
        ((BarrelBlockEntity)src.getBlockEntity(from.east())).setItem(0, new ItemStack(Items.DIAMOND, i+1));
        if (!lifting) {
            ship.phase = Phase.LIVE;
            ship.landing = ship.source;
            check(book.write(ship), "prior live state");
        }
        var job = VesselTransfer.scan(src, pilot, from, from, from.east(), lifting);
        check(job != null && job.cells.size() == 2, "scan " + i);
        if (stage == 3) {
            check(Vessels.transfer(book, ship, job, dst, pilot, lifting), "commit " + i);
            return;
        }
        ship.phase = lifting ? Phase.LIFTING : Phase.LANDING;
        check(book.intent(ship, job.journal(ship)) && book.write(ship), "journal " + i);
        if (stage >= 1) check(job.stage(dst, to, pilot), "stage " + i);
        if (stage == 2) job.move(dst, to);
    }

    private static final BlockPos BERTH = new BlockPos(8, 214, 40);
    private static final BlockPos HOLD = BERTH.east(32);
    private static final BlockPos KIT = BERTH.south(32);
    private static final BlockPos BREAK = HOLD.south(32);
    private static final BlockPos CARGO = new BlockPos(3, 0, 0);
    private static ServerPlayer pilot;
    private static void atPort(ServerPlayer p, BlockPos port) {
        p.setPos(port.getX()+.5, port.getY(), port.getZ()-3.5);
        p.setOldPosAndRot();
    }

    private static Ship wreck(ServerPlayer p, BlockPos port, int amount) {
        var book=Vessels.log(p.server);
        var inner=Vessels.interior(p.server);
        atPort(p,port);
        check(VesselDocks.initialize(p,port,1),"paired ship "+port);
        var s=book.ships.values().stream().filter(x->port.equals(x.portPos)).findFirst().orElseThrow();
        var flight=s.nav.write();
        flight.putString("Stage","FREE");
        flight.putLong("Reserve",500_000);
        s.nav.read(flight);
        s.origin=s.origin.add(0,0,500);
        Vessels.retireView(inner,s);
        check(inner.setBlockAndUpdate(s.plot.offset(CARGO),Blocks.BARREL.defaultBlockState()),"install rescue cargo");
        ((BarrelBlockEntity)inner.getBlockEntity(s.plot.offset(CARGO))).setItem(0,new ItemStack(Items.DIAMOND,amount));
        var w=s.weather;
        w.trained=true;w.grace=0;w.begin(8,214,540,1);w.left=45;
        check(w.claimWave()&&!w.claimWave(),"replayed wave");
        w.impact(1,130);
        check(w.disabled()&&w.emergency==60&&VesselRescue.salvage(p,false)==0,"premature salvage");
        for(int i=0;i<60;i++)w.countDown();
        check(w.distress()&&w.left==0&&w.cost(false)==4&&book.write(s),"distress record");
        return s;
    }

    private static void salvage(ServerPlayer p, Ship s) {
        var inner=Vessels.interior(p.server);
        var outside=p.serverLevel();
        atPort(p,BERTH);
        var guest=SalvageAudit.make(inner,"StrandedCrew");
        s.crew.add(guest.getUUID());
        guest.setPos(s.plot.getX()+.5,s.plot.getY(),s.plot.getZ()+.5);
        check(VesselRescue.salvage(p,true)==0,"salvage without preview");
        check(VesselRescue.salvage(p,false)==1&&VesselRescue.salvage(p,true)==0,"salvage occupied plot");
        VesselRescue.rejoin(guest);
        check(guest.serverLevel()==outside&&guest.position().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(BERTH))<64,
                "offline crew not evacuated to port");
        check(VesselRescue.salvage(guest,false)==0,"crew owner override");
        outside.removePlayerImmediately(guest,net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_WITH_PLAYER);
        check(VesselRescue.salvage(p,false)==1,"salvage preview");
        outside.setBlockAndUpdate(s.source.offset(CARGO),Blocks.OBSIDIAN.defaultBlockState());
        check(VesselRescue.salvage(p,true)==0&&s.phase==Phase.LIVE&&count(inner,s.plot.offset(CARGO))==13,
                "blocked berth changed cargo");
        outside.setBlockAndUpdate(s.source.offset(CARGO),Blocks.AIR.defaultBlockState());
        check(VesselRescue.salvage(p,false)==1&&VesselRescue.salvage(p,true)==1,"salvage confirmed");
        check(s.phase==Phase.RETIRED&&!s.pinned&&s.view==null&&VesselRescue.salvage(p,true)==0,"wreck reactivated");
    }

    private static void verifyRescue(VesselLedger book, ServerLevel outside, ServerLevel inner) {
        for(var port:new BlockPos[]{BERTH,HOLD}){
            var s=book.plots.values().stream().filter(ship->port.equals(ship.portPos)).findFirst().orElseThrow();
            boolean retired=port.equals(BERTH);
            outside.getChunkAt(s.source);
            inner.getChunkAt(s.plot);
            check(s.weather.distress()&&s.phase==(retired?Phase.RETIRED:Phase.LIVE),"wreck phase");
            check(VesselDocks.occupied(outside,port)!=retired&&book.ships.containsKey(s.id)!=retired,"port released twice");
            check(VesselNavigation.reserve(s)==(retired?0:500_000),"reserved return budget");
            check(count(outside,s.source.offset(CARGO))==(retired?13:0)
                    &&count(inner,s.plot.offset(CARGO))==(retired?0:17),"wreck inventory");
            if(retired){
                DockRig.verifyPairDrop(outside,port,true);
                DockRig.verifyPairDrop(outside,s.source.offset(DockLayout.CORE),true);
            }else{
                check(VesselDocks.hasCore(inner,s),"original core missing");
                var w=Ship.from(s.data()).weather;
                w.repair(false);w.left=45;
                check(!w.disabled()&&!w.claimWave(),"rescued ship repeated wave");
            }
        }
        System.out.println("RECOVERY_AUDIT RESCUE PASS distress, rejoin, confirmation, blocked berth, retirement, reserve, diamonds=30");
    }

    private static void commission(ServerPlayer p,Ship ship){
        var book=Vessels.log(p.server);
        var inner=Vessels.interior(p.server);
        var outside=p.serverLevel();
        atPort(p,BREAK);
        var patch=net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(
                net.minecraft.resources.ResourceLocation.parse("immersiveastra:hull_patch")).orElseThrow();
        check(p.getInventory().add(new ItemStack(patch,5)),"load spare parts");
        check(VesselStores.command(p,null,5)==1&&ship.patches==5&&p.getInventory().isEmpty(),"deposit");
        check(VesselStores.command(p,null,-1)==1&&ship.patches==4,"withdraw");
        check(VesselStores.command(p,null,1)==1&&ship.patches==5,"redeposit");
        ship.breakup=true;
        ship.weather.emergency=1;
        ship.weather.lastSeen=outside.getGameTime();
        var crew=SalvageAudit.make(inner,"WreckCrew");
        crew.setPos(ship.plot.getX()+.5,ship.plot.getY(),ship.plot.getZ()+.5);
        ship.crew.add(crew.getUUID());
        BeltWeather.advance(outside,ship,book,java.util.List.of(crew));
        check(ship.phase==Phase.WRECK&&book.at(ship.plot)==null&&!ship.pinned&&ship.view==null,"wreck isolation");
        check(crew.serverLevel()==outside,"crew rescue");
        outside.removePlayerImmediately(crew,net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_WITH_PLAYER);
        check(Ship.from(ship.data()).phase==Phase.WRECK&&count(inner,ship.plot.offset(CARGO))==19,"wreck cargo");
        check(VesselRescue.salvage(p,false)==0&&VesselRescue.salvage(p,false,true)==0,"wrong mode or surplus");
        check(VesselStores.command(p,null,-1)==1&&ship.patches==4,"prepare fee");
        p.getInventory().clearContent();
        check(VesselRescue.salvage(p,true,true)==0&&VesselRescue.salvage(p,false,true)==1,"commission preview");
        outside.setBlockAndUpdate(ship.source.offset(CARGO),Blocks.OBSIDIAN.defaultBlockState());
        check(VesselRescue.salvage(p,true,true)==0&&ship.patches==4&&ship.phase==Phase.WRECK,"blocked commission");
        outside.setBlockAndUpdate(ship.source.offset(CARGO),Blocks.AIR.defaultBlockState());
        check(VesselRescue.salvage(p,false,true)==1&&VesselRescue.salvage(p,true,true)==1,"commission");
        check(VesselRescue.salvage(p,true,true)==0&&ship.patches==0&&ship.phase==Phase.RETIRED,"one settlement");
    }

    private static void kit(ServerPlayer p) throws Exception {
        var level=p.serverLevel();
        atPort(p,KIT);
        p.setGameMode(GameType.SURVIVAL);
        var inv=p.getInventory();
        check(inv.isEmpty(),"nonempty kit inventory");
        for(var part:DockLayout.hull().entrySet()){
            var block=DockMachines.shipBlock(level,part.getKey(),part.getValue(),1).getBlock();
            check(inv.add(new ItemStack(block)),"load kit "+part.getValue());
        }
        check(inv.add(new ItemStack(Items.STICK,3)),"unrelated stack");
        check(DockRig.recoveryStarter(level,KIT,true)==1,"GT starter");
        PlayerCheckpoint.save(p);
        var file=PlayerCheckpoint.file(p);
        var before=VesselPayment.read(file,false);
        check(before.getList("Inventory",Tag.TAG_COMPOUND).size()>1,"initial kit not saved");
        check(!DockMachines.consumeKit(level,KIT,1,p,false,entries->false)
                &&DockRig.recoveryStarter(level,KIT,false)==1
                &&before.getList("Inventory",Tag.TAG_COMPOUND).equals(inv.save(new ListTag())),"journal refusal consumed kit");
        var receipt=VesselPayment.take(p,KIT,1,id(81),entries->{
            int bus=0, player=0;
            for(var row:entries){
                var entry=(CompoundTag)row;
                if(entry.getBoolean("Bus"))bus+=entry.getInt("Debit");
                else player+=entry.getInt("Debit");
            }
            return bus==1&&player==468;
        });
        check(!VesselPayment.verified(before,id(81),inv.save(new ListTag())),"stale save accepted");
        Vessels.flushHandoff(level,Vessels.interior(p.server));
        receipt.persist(p);
        check(VesselPayment.verified(VesselPayment.read(file,false),id(81),inv.save(new ListTag())),"kit receipt missing");
        p.setGameMode(GameType.CREATIVE);
    }

    private static void verifyKit(MinecraftServer server, Path world) throws Exception {
        var player=UUID.nameUUIDFromBytes("RecoveryPilot".getBytes(StandardCharsets.UTF_8));
        var saved=VesselPayment.read(world.resolve("playerdata/"+player+".dat"),false);
        var inventory=saved.getList("Inventory",Tag.TAG_COMPOUND);
        var stack=inventory.getCompound(0);
        check(inventory.size()==1&&"minecraft:stick".equals(stack.getString("id"))
                &&stack.getInt("Count")+stack.getInt("count")==3,"restored consumed materials");
        check(VesselPayment.verified(saved,id(81),inventory)&&!VesselPayment.verified(saved,id(82),inventory),
                "stale commissioning receipt");
        var belt=Objects.requireNonNull(server.getLevel(Expeditions.BELT));
        belt.getChunkAt(KIT.east(2));
        check(DockRig.recoveryStarter(belt,KIT,false)==0,"GT starter restored");
        // Exercise the host-specific Data.Player reader with an isolated file.
        var host=new CompoundTag();var data=new CompoundTag();
        data.put("Player",saved);host.put("Data",data);
        var path=world.resolve("recovery-host-test.dat");
        try(var out=Files.newOutputStream(path)){NbtIo.writeCompressed(host,out);}
        check(VesselPayment.verified(VesselPayment.read(path,true),id(81),inventory),"host receipt reader");
        System.out.println("RECOVERY_AUDIT KIT PASS 468 inventory, 1 GT, journal refusal, saved receipt, host reader");
    }

    private static void restore(MinecraftServer server, Path world) throws Exception {
        var book = Vessels.log(server);
        var outside = Objects.requireNonNull(server.getLevel(Expeditions.BELT));
        var inside = Vessels.interior(server);
        check(!book.offline && book.plots.size() == 11, "missing reservations");
        verifyKit(server,world);
        verifyRescue(book,outside,inside);
        var commission=book.plots.values().stream().filter(ship->BREAK.equals(ship.portPos)).findFirst().orElseThrow();
        outside.getChunkAt(commission.source);
        inside.getChunkAt(commission.plot);
        check(commission.phase==Phase.RETIRED&&commission.patches==0&&VesselNavigation.reserve(commission)==0
                &&count(outside,commission.source.offset(CARGO))==19&&count(inside,commission.plot.offset(CARGO))==0,
                "commission after restart");
        System.out.println("RECOVERY_AUDIT COMMISSION PASS evacuated crew, blocked berth, fee=4, diamonds=19");
        for (int i = 0; i < 8; i++) {
            int stage = i % 4;
            boolean live = (i < 4) == (stage >= 2);
            var ship = book.ships.get(id(i));
            if (i == 7) {
                check(ship == null, "retired index");
                ship = book.plots.values().stream().filter(s -> s.id.equals(id(7))).findFirst().orElseThrow();
            }
            check(ship != null && ship.source.equals(origin(i)), "ship identity " + i);
            outside.getChunkAt(ship.source);
            inside.getChunkAt(ship.plot);
            int a = count(outside, ship.source.east()), b = count(inside, ship.plot.east());
            check(a + b == i + 1 && (b > 0) == live, "inventory " + i + " exterior=" + a + " plot=" + b);
            check((book.at(ship.plot) != null) == (stage == 3 && live), "plot isolation " + i);
            var expected = live ? Phase.LIVE : Phase.RETIRED;
            if (stage == 3) {
                check(ship.phase == expected && !Files.exists(world.resolve("data/ia_vessels/" + ship.id + ".transfer")),
                        "final state " + i);
            } else {
                check(ship.phase == Phase.CONFLICT, "uncommitted record exposed " + i);
                var verdict = VesselReconciliation.inspect(ship, book.journal(ship), inside, outside);
                check(verdict == (stage == 1 ? Phase.CONFLICT : expected), "journal verdict " + i + " " + verdict);
            }
        }
        System.out.println("RECOVERY_AUDIT VESSEL PASS stages=8 isolated=6 diamonds=36");
    }

    public static void run(MinecraftServer server, String mode) {
        if (server.getTickCount() < 5 || server.isStopped()) return;
        try {
            var world = server.getWorldPath(LevelResource.ROOT).toRealPath();
            var marker = Path.of(".ia-recovery-test");
            check(server.isDedicatedServer() && Files.readString(marker).strip().equals("recoveryCrash")
                    && world.equals(Path.of("ia-recovery").toAbsolutePath().normalize()), "unmarked test directory");
            var checkpoint = world.resolve("recovery.checkpoint");
            if (mode.equals("recoveryResume")) {
                check(Files.readString(checkpoint).equals("86"), "missing checkpoint");
                FreightCrashAudit.resume(server);
                restore(server, world);
                System.out.println("RECOVERY_AUDIT COMPLETE recoveryResume");
            } else {
                check(mode.equals("recoveryCrash") && !Files.exists(checkpoint)
                        && Vessels.log(server).plots.isEmpty(), "requires a fresh test world");
                var belt=Objects.requireNonNull(server.getLevel(Expeditions.BELT));
                if(pilot==null){
                    pilot=SalvageAudit.make(belt,"RecoveryPilot");
                    pilot.setGameMode(GameType.CREATIVE);
                    atPort(pilot,BERTH);
                    for(int x=-1;x<=3;x++)for(int z=1;z<=6;z++)belt.getChunk(x,z);
                    for(var port:new BlockPos[]{BERTH,HOLD,KIT,BREAK})DockRig.build(belt,port,1,Direction.SOUTH);
                    return;
                }
                check(server.getTickCount()<220,"GT berth formation timeout");
                if(!DockMachines.ready(belt,BERTH,1)||!DockMachines.ready(belt,HOLD,1)||!DockMachines.ready(belt,KIT,1)
                        ||!DockMachines.ready(belt,BREAK,1))return;
                var tow=wreck(pilot,BERTH,13);
                wreck(pilot,HOLD,17);
                commission(pilot,wreck(pilot,BREAK,19));
                FreightCrashAudit.prepare(server);
                for (int i : new int[]{0, 1, 2, 4, 5, 6}) handoff(pilot, i);
                check(server.saveEverything(false, true, true), "checkpoint flush");
                kit(pilot);
                // No world save after the two real commits. The handoff itself
                // must flush both inventories before the journal goes away.
                handoff(pilot, 3);
                handoff(pilot, 7);
                salvage(pilot,tow);
                Files.writeString(checkpoint, "86", StandardOpenOption.CREATE_NEW);
                System.out.println("RECOVERY_AUDIT CRASH exit=86");
                System.out.flush();
                Runtime.getRuntime().halt(86);
            }
        } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("RECOVERY_AUDIT FAIL " + t);
        }
        server.halt(false);
    }
}
