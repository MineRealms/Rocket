package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.belt.salvage.SalvageAudit;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.WorkableTieredMachine;
import com.gregtechceu.gtceu.api.pattern.MultiblockWorldSavedData;
import com.gregtechceu.gtceu.common.machine.multiblock.part.CokeOvenHatch;
import com.gregtechceu.gtceu.common.machine.multiblock.primitive.CokeOvenMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Properties;
import java.util.UUID;

/**
 * Two real dedicated-server boots. No manual machine ticking, pre-formed controller,
 * invented recipe, injected progress, or saved inventory outside the game.
 */
public final class VesselAudit {
    private static final BlockPos CORE = new BlockPos(8, 218, 8);
    private static final BlockPos MIN = CORE.offset(-2, 0, -4), MAX = CORE.offset(2, 3, 2);
    private static final BlockPos OVEN = new BlockPos(0, 2, -2);
    private static final BlockPos HATCH = new BlockPos(1, 2, -3);
    private static final BlockPos ELECTRIC = new BlockPos(-2, 1, 1);
    private static final BlockPos FURNACE = new BlockPos(2, 1, 1);
    private static ServerLevel belt, inside;
    private static ServerPlayer pilot;
    private static UUID id;
    private static BlockPos plot, landing;
    private static int stage, since, progress, electricProgress;
    private static long energy;
    private static Vec3 position;

    private static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError("VESSEL " + reason);
    }

    private static void pass(String text) {
        System.out.println("VESSEL PASS " + text);
    }

    private static Block gt(String name) {
        var block = BuiltInRegistries.BLOCK.get(Objects.requireNonNull(ResourceLocation.tryParse("gtceu:" + name)));
        require(block != null && block != Blocks.AIR, "missing GT block " + name);
        return block;
    }

    private static void place(BlockPos at, Block block) {
        var state = block.defaultBlockState();
        if (state.hasProperty(BlockStateProperties.FACING)) state = state.setValue(BlockStateProperties.FACING, Direction.SOUTH);
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
        require(belt.setBlockAndUpdate(at, state), "could not place " + block + " at " + at);
    }

    private static CokeOvenMachine oven(ServerLevel level, BlockPos base) {
        var m = MetaMachine.getMachine(level, base.offset(OVEN));
        require(m instanceof CokeOvenMachine, "missing coke oven at " + base.offset(OVEN));
        return (CokeOvenMachine)m;
    }

    private static CokeOvenHatch hatch(ServerLevel level, BlockPos base) {
        var m = MetaMachine.getMachine(level, base.offset(HATCH));
        require(m instanceof CokeOvenHatch, "missing GT hatch at " + base.offset(HATCH));
        return (CokeOvenHatch)m;
    }

    private static WorkableTieredMachine electric(ServerLevel level, BlockPos base) {
        var m = MetaMachine.getMachine(level, base.offset(ELECTRIC));
        require(m instanceof WorkableTieredMachine, "missing LV furnace at " + base.offset(ELECTRIC));
        return (WorkableTieredMachine)m;
    }

    private static FurnaceBlockEntity furnace(ServerLevel level, BlockPos base) {
        return (FurnaceBlockEntity)Objects.requireNonNull(level.getBlockEntity(base.offset(FURNACE)), "missing vanilla furnace");
    }

    private static boolean formed(ServerLevel level, BlockPos base) {
        var oven = oven(level, base);
        var state = oven.getMultiblockState();
        var hatch = hatch(level, base);
        return oven.isFormed() && !state.hasError() && hatch.hasController(base.offset(OVEN))
                && hatch.inputInventory.getProxy() == oven.importItems && hatch.outputInventory.getProxy() == oven.exportItems
                && hatch.tank.getProxy() == oven.exportFluids
                && MultiblockWorldSavedData.getOrCreate(level).mapping.get(base.offset(OVEN)) == state
                && state.isPosInCache(base.offset(-1, 1, -4));
    }

    private static void empty(ServerLevel level, BlockPos base) {
        require(!MultiblockWorldSavedData.getOrCreate(level).mapping.containsKey(base.offset(OVEN)), "orphan GT mapping");
        for (var pos : BlockPos.betweenClosed(base.offset(-2,0,-4),base.offset(2,3,2))) {
            require(level.getBlockState(pos).isAir() && level.getBlockEntity(pos) == null, "residue " + pos);
        }
        require(level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(7)).isEmpty(), "dropped cargo");
    }

    private static void reconcileProbe() {
        var origin=new BlockPos(22,245,22);
        var plot=new BlockPos(222,125,222);
        inside.getChunkAt(plot);
        var ship=new VesselLedger.Ship(UUID.randomUUID(),pilot.getUUID(),belt.dimension().location().toString(),origin,plot);
        var journal=ship.data();
        var rows=new net.minecraft.nbt.ListTag();
        for(int i=0;i<2;i++){
            var state=(i==0?Blocks.LODESTONE:Blocks.IRON_BLOCK).defaultBlockState();
            var row=new net.minecraft.nbt.CompoundTag();
            row.putLong("Offset",new BlockPos(i,0,0).asLong());
            row.put("State",net.minecraft.nbt.NbtUtils.writeBlockState(state));
            rows.add(row);
            belt.setBlockAndUpdate(origin.east(i),state);
        }
        journal.put("Blocks",rows);
        ship.phase=VesselLedger.Phase.CONFLICT;
        require(VesselReconciliation.inspect(ship,journal,inside,belt)==VesselLedger.Phase.RETIRED,"single original copy");
        inside.setBlockAndUpdate(plot,Blocks.LODESTONE.defaultBlockState());
        inside.setBlockAndUpdate(plot.east(),Blocks.IRON_BLOCK.defaultBlockState());
        require(VesselReconciliation.inspect(ship,journal,inside,belt)==VesselLedger.Phase.CONFLICT,"duplicated hull stays isolated");
        belt.setBlockAndUpdate(origin,Blocks.AIR.defaultBlockState());
        require(VesselReconciliation.inspect(ship,journal,inside,belt)==VesselLedger.Phase.CONFLICT,"partial copy stays isolated");
        belt.setBlockAndUpdate(origin.east(),Blocks.AIR.defaultBlockState());
        require(VesselReconciliation.inspect(ship,journal,inside,belt)==VesselLedger.Phase.LIVE,"single transferred copy");
        inside.setBlockAndUpdate(plot,Blocks.AIR.defaultBlockState());
        inside.setBlockAndUpdate(plot.east(),Blocks.AIR.defaultBlockState());
        System.out.println("VESSEL RECONCILIATION PASS only one intact copy permitted");
    }

    private static void build() {
        empty(belt, CORE);
        for (int x = -2; x <= 2; x++) for (int z = -4; z <= 2; z++) {
            place(CORE.offset(x,0,z), x == 0 && z == 0 ? Blocks.LODESTONE : Blocks.IRON_BLOCK);
        }
        var bricks = gt("coke_oven_bricks");
        for (int x = -1; x <= 1; x++) for (int z = -4; z <= -2; z++) for (int y = 1; y <= 3; y++) {
            if (x == 0 && y == 2 && (z == -2 || z == -3)) continue;
            place(CORE.offset(x,y,z), HATCH.equals(new BlockPos(x,y,z)) ? gt("coke_oven_hatch") : bricks);
        }
        place(CORE.offset(OVEN), gt("coke_oven"));
        place(CORE.offset(ELECTRIC), gt("lv_electric_furnace"));
        place(CORE.offset(FURNACE), Blocks.FURNACE);
        var coke = oven(belt, CORE);
        require(coke.getFrontFacing() == Direction.SOUTH, "coke oven faces away from deck");
        coke.setOwnerUUID(pilot.getUUID());
        hatch(belt, CORE).setOwnerUUID(pilot.getUUID());
        var lv = electric(belt, CORE);
        lv.setOwnerUUID(UUID.randomUUID());
        require(!VesselMachines.portable(belt.getBlockEntity(CORE.offset(ELECTRIC)), pilot, MIN, MAX), "foreign machine can be stolen");
        lv.setOwnerUUID(pilot.getUUID());
        pass("real GT oven and LV furnace placed; foreign machine denied");
    }

    private static void loadInputs() {
        var corner = CORE.offset(-1, 1, -4);
        require(!VesselMachines.containsStructures(belt, corner, corner), "plain casing split not rejected");
        require(Vessels.assemble(pilot, CORE, MIN.south(), MAX) == null, "cutting through a formed oven allowed");
        require(formed(belt, CORE), "rejected cut unformed oven");
        pass("GT formed 3x3x3 coke oven; partial shell cut rejected");
        var lv = electric(belt, CORE);
        var fuel = furnace(belt, CORE);
        require(hatch(belt, CORE).inputInventory.insertItem(0, new ItemStack(Items.OAK_LOG), false).isEmpty(),
                "GT hatch rejected log");
        lv.energyContainer.setEnergyStored(lv.energyContainer.getEnergyCapacity());
        lv.importItems.setStackInSlot(0, new ItemStack(Items.POTATO));
        fuel.setItem(0, new ItemStack(Items.POTATO, 2));
        fuel.setItem(1, new ItemStack(Items.COAL));
        fuel.setChanged();
    }

    private static void verifyMachines(ServerLevel level, BlockPos base, int baked) {
        var lv = electric(level, base);
        var coke = oven(level, base);
        var fuel = furnace(level, base);
        require(formed(level, base), "GT controller not reconnected");
        require(pilot.getUUID().equals(coke.getOwnerUUID()) && pilot.getUUID().equals(lv.getOwnerUUID()), "lost GT ownership");
        require(lv.energyContainer.getEnergyStored() == energy, "unexpected stored EU");
        var output = lv.exportItems.getStackInSlot(0);
        require(lv.importItems.getStackInSlot(0).isEmpty() && output.is(Items.BAKED_POTATO) && output.getCount() == 1, "LV inventory mismatch");
        require(fuel.getItem(1).isEmpty() && fuel.getItem(2).is(Items.BAKED_POTATO) && fuel.getItem(2).getCount() == baked
                && fuel.getItem(0).getCount() == 2 - baked, "fuel or output mismatch");
        require(coke.importItems.getStackInSlot(0).isEmpty(), "log duplicated");
        if (baked == 2) {
            var charcoal = hatch(level, base).outputInventory.getStackInSlot(0);
            var oil = hatch(level, base).tank.getFluidInTank(0);
            require(charcoal.is(Items.CHARCOAL) && charcoal.getCount() == 1, "charcoal output mismatch");
            require(oil.getAmount() == 250 && BuiltInRegistries.FLUID.getKey(oil.getFluid()).getPath().equals("creosote"), "creosote output mismatch " + oil);
        }
    }

    private static Path file(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("data/ia_vessel_audit.properties");
    }

    private static void save(MinecraftServer server) throws Exception {
        var data = new Properties();
        data.setProperty("id", id.toString());
        data.setProperty("plot", Long.toString(plot.asLong()));
        data.setProperty("progress", Integer.toString(progress));
        data.setProperty("energy", Long.toString(energy));
        data.setProperty("landing", Long.toString(landing.asLong()));
        try (var out = Files.newOutputStream(file(server))) { data.store(out, "Vessel test expectations"); }
    }

    private static void read(MinecraftServer server) throws Exception {
        var data = new Properties();
        try (var in = Files.newInputStream(file(server))) { data.load(in); }
        id = UUID.fromString(data.getProperty("id"));
        plot = BlockPos.of(Long.parseLong(data.getProperty("plot")));
        progress = Integer.parseInt(data.getProperty("progress"));
        energy = Long.parseLong(data.getProperty("energy"));
        landing = BlockPos.of(Long.parseLong(data.getProperty("landing")));
        require(plot.equals(Vessels.plot(server, id)), "plot identity changed");
        require(landing.equals(BlockPos.containing(Vessels.position(server, id))), "exterior position changed");
    }

    public static boolean tick(MinecraftServer server, int tick, String mode) throws Exception {
        if (tick < 24 || !mode.equals("vessel") && !mode.equals("vesselResume")) return false;
        require(server.isSameThread(), "off server thread");
        int age = tick - since;
        require(stage == 0 || age < (stage == 8 ? 1300 : 450), "timeout at stage " + stage + " tick " + tick);
        switch (stage) {
            case 0 -> {
                belt = Objects.requireNonNull(server.getLevel(Expeditions.BELT));
                inside = Objects.requireNonNull(Vessels.interior(server));
                require(inside != belt, "interior is not an independent dimension");
                for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) belt.getChunk(x,z);
                pilot = SalvageAudit.make(belt, "VesselPilot");
                pilot.setGameMode(GameType.CREATIVE);
                pilot.getAbilities().flying = true;
                pilot.setPos(Vec3.atBottomCenterOf(CORE).add(0,1,4.5));
                pilot.setOldPosAndRot();
                if (mode.equals("vesselResume")) {
                    read(server);
                    pilot.setPos(Vec3.atBottomCenterOf(landing).add(0,1,4.5));
                    pilot.setOldPosAndRot();
                    stage = 6;
                } else {
                    require(!Files.exists(file(server)), "start requires a fresh world");
                    reconcileProbe();
                    build();
                    stage = 1;
                }
            }
            case 1 -> {
                if (!formed(belt, CORE)) return false;
                loadInputs();
                stage = 2;
            }
            case 2 -> {
                var coke = oven(belt, CORE);
                var lv = electric(belt, CORE);
                progress = coke.getRecipeLogic().getProgress();
                electricProgress = lv.getRecipeLogic().getProgress();
                if (progress < 6 || electricProgress < 6) return false;
                require(furnace(belt, CORE).getItem(1).isEmpty() &&
                        belt.getBlockState(CORE.offset(FURNACE)).getValue(BlockStateProperties.LIT), "vanilla fuel did not burn");
                id = Vessels.assemble(pilot, CORE, MIN, MAX);
                require(id != null, "assembly denied");
                position = Objects.requireNonNull(Vessels.position(server, id));
                plot = Objects.requireNonNull(Vessels.plot(server, id));
                empty(belt, CORE);
                require(Vessels.enter(pilot, id) && pilot.serverLevel() == inside, "cannot board real interior");
                require(oven(inside, plot).getRecipeLogic().getProgress() >= progress, "GT progress reset on pickup");
                require(electric(inside, plot).getRecipeLogic().getProgress() >= electricProgress, "LV progress reset on pickup");
                pass("running machines assembled; source clean, no drops; pilot inside ship");
                stage = 3;
            }
            case 3 -> {
                if (!formed(inside, plot) || oven(inside, plot).getRecipeLogic().getProgress() <= progress) return false;
                require(Vessels.control(pilot, id, new Vec3(.85,0,0), new Vec3(0,.1,0), false), "thrust rejected");
                progress = oven(inside, plot).getRecipeLogic().getProgress();
                electricProgress = electric(inside, plot).getRecipeLogic().getProgress();
                stage = 4;
            }
            case 4 -> {
                if (age < 8) return false;
                require(Vessels.position(server, id).distanceToSqr(position) > .25, "exterior hull didn't move");
                require(belt.getEntity(id) != null, "exterior vessel entity missing during thrust");
                require(oven(inside, plot).getRecipeLogic().getProgress() > progress, "GT stopped while moving");
                var lv = electric(inside, plot);
                require(lv.getRecipeLogic().getProgress() > electricProgress || !lv.exportItems.getStackInSlot(0).isEmpty(),
                        "LV machine stopped while moving");
                require(inside.getBlockState(plot.offset(FURNACE)).getValue(BlockStateProperties.LIT), "furnace stopped while moving");
                require(Vessels.control(pilot, id, Vec3.ZERO, Vec3.ZERO, true), "brake rejected");
                pass("GT multiblock and LV machine advanced under thrust; furnace lit");
                System.out.println("VESSEL MOTION from=" + position + " to=" + Vessels.position(server, id)
                        + " coke=" + progress + "->" + oven(inside, plot).getRecipeLogic().getProgress()
                        + " lv=" + electricProgress + "->" + lv.getRecipeLogic().getProgress());
                stage = 5;
            }
            case 5 -> {
                if (age < 25 || furnace(inside, plot).getItem(2).getCount() < 1) return false;
                var lv = electric(inside, plot);
                if (lv.exportItems.getStackInSlot(0).isEmpty()) return false;
                require(Vessels.align(pilot, id), "grid alignment rejected");
                landing = BlockPos.containing(Vessels.position(server, id));
                require(!CORE.equals(landing), "no net displacement");
                energy = lv.energyContainer.getEnergyStored();
                require(energy >= 0 && energy < lv.energyContainer.getEnergyCapacity(), "LV furnace used no EU");
                verifyMachines(inside, plot, 1);
                progress = oven(inside, plot).getRecipeLogic().getProgress();
                require(progress > 100 && progress < 900, "expected an unfinished coking recipe");
                require(Vessels.exit(pilot) && pilot.serverLevel() == belt, "disembark before restart");
                save(server);
                pass("coal consumed; LV output=1 EU_left=" + energy + " coke_progress=" + progress + " landing=" + landing);
                System.out.println("VESSEL CHECKPOINT");
                return true;
            }
            case 6 -> {
                if (!Vessels.enter(pilot, id)) return false;
                require(pilot.serverLevel() == inside, "wrong dimension after restart");
                require(oven(inside, plot).getRecipeLogic().getProgress() >= progress, "GT progress lost on restart");
                stage = 7;
            }
            case 7 -> {
                if (!formed(inside, plot) || oven(inside, plot).getRecipeLogic().getProgress() <= progress) return false;
                verifyMachines(inside, plot, 1);
                pass("resumed in saved plot with owner, energy, inventory and live GT recipe");
                stage = 8;
            }
            case 8 -> {
                if (oven(inside, plot).exportItems.getStackInSlot(0).isEmpty()) return false;
                verifyMachines(inside, plot, 2);
                pass("GT coke oven delivered 1 charcoal and 250 mB of creosote; vanilla smelted both potatoes");
                require(Vessels.exit(pilot) && pilot.serverLevel() == belt, "disembark before restoration");
                pilot.setPos(Vec3.atBottomCenterOf(landing).add(0,1,5));
                pilot.setOldPosAndRot();
                var blocked = landing.offset(ELECTRIC);
                require(belt.getBlockState(blocked).isAir(), "unexpected obstruction");
                place(blocked, Blocks.OBSIDIAN);
                require(!Vessels.restore(pilot, id) && belt.getBlockState(blocked).is(Blocks.OBSIDIAN), "overwrote a foreign block");
                verifyMachines(inside, plot, 2);
                belt.removeBlock(blocked, false);
                require(Vessels.restore(pilot, id), "restoration failed");
                require(!Vessels.restore(pilot, id), "restored twice");
                empty(inside, plot);
                stage = 9;
            }
            case 9 -> {
                if (!formed(belt, landing)) return false;
                verifyMachines(belt, landing, 2);
                require(belt.getEntitiesOfClass(ItemEntity.class, new AABB(landing).inflate(7)).isEmpty(), "drops during landing");
                require(hatch(belt, landing).inputInventory.insertItem(0, new ItemStack(Items.OAK_LOG), false).isEmpty(),
                        "restored GT hatch cannot accept input");
                stage = 10;
            }
            case 10 -> {
                if (oven(belt, landing).getRecipeLogic().getProgress() < 6) return false;
                pass("obstruction protected, one restore only, discarded plot clean and relocated GT oven cooking again");
                System.out.println("VESSEL RESTORED");
                return true;
            }
            default -> throw new AssertionError("bad vessel audit stage");
        }
        since = tick;
        return false;
    }
}
