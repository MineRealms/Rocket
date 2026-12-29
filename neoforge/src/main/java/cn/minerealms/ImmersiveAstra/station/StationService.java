package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.station.StationAccess.Role;
import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.capability.compat.FeCompat;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class StationService implements IEnergyContainer, IFluidHandler {
    static final int CAPACITY = 16_000_000;
    final CabinYard cabins = new CabinYard();
    public long constructionMetric(String key){return cabins.reading(key);}
    int capacity(){return cabins.capacity(CAPACITY,annexes);}
    static final int OXYGEN = 64_000;
    final StationOrbit orbit = new StationOrbit();
    final StationRisk.State risk = new StationRisk.State();
    final StationIndex index;
    public static cn.minerealms.ImmersiveAstra.core.celestial.CelestialView view(StationService s) {
        if (s.attached != null && s.orbiting("earth")
                && cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes.orbitalSiteAt(
                        s.attached, s.center.getX(), s.center.getZ())) {
            return cn.minerealms.ImmersiveAstra.platform.neo.CelestialService.surfaceView("immersiveastra:earth",
                    cn.minerealms.ImmersiveAstra.core.celestial.EarthViewScale.GEO_ALTITUDE_METRES);
        }
        return cn.minerealms.ImmersiveAstra.platform.neo.CelestialService.orbitalView(
                s.orbit.body,s.orbit.destination,s.orbit.journey / 120d);
    }
    public UUID owner;
    public String name;
    public String specialization = "general";
    public boolean sealed;
    boolean teamOwned, region;
    UUID offeredTo;
    long offerExpires;
    public final UUID id;
    private long fieldSnapshot = Long.MIN_VALUE;
    private java.util.Set<BlockPos> fieldCells = java.util.Set.of();
    BlockPos center;
    final Map<UUID, EnumSet<Role>> roles = new HashMap<>();
    UUID team;
    int energy = 2_000_000, oxygen = 16_000, heat, modules, partialFe;
    int pending, batchSize;
    int deck = -1;
    boolean openPassages = true;
    int installed;
    int gravity = 2, radius;
    boolean berthGuide;
    final java.util.List<StationAnnex> annexes = new java.util.ArrayList<>();
    long inspectedAt = Long.MIN_VALUE;
    boolean backbone;
    int coolers;
    int solar;

    int remainingTicks;
    boolean gravityDisabled;
    boolean online = true;
    private int acceptedAmps;
    private long ampTick = Long.MIN_VALUE;
    private ServerLevel attached;

    StationService(StationIndex index, UUID owner, UUID id, BlockPos center) {
        this.index = index;
        this.owner = owner;
        this.id = id;
        this.name = "S-0 " + id.toString().substring(0,8);
        this.center = center;
    }

    StationService attach(ServerLevel level) {
        attached = level;
        return this;
    }

    public BlockPos anchor() { return center; }
    public BlockPos core() { return center.below(); }
    public boolean owns(UUID id) {
        if (teamOwned) {
            UUID captain = StationParty.captain(team);
            return owner.equals(id) && id.equals(captain);
        }
        return owner.equals(id);
    }
    boolean pendingCaptain(UUID actor) {
        return teamOwned && !owner.equals(actor) && actor.equals(StationParty.captain(team));
    }

    public boolean canAccessCargo(UUID actor) { return !sealed && granted(actor, Role.CARGO); }
    public boolean orbiting(String body) { return !orbit.moving() && orbit.body.equals(body); }
    public String orbitalBody() { return orbit.body; }
    public boolean ready() { return !sealed && online && backbone && !orbit.moving(); }
    public boolean stacked() { return deck >= 0; }
    public net.minecraft.world.phys.Vec3 berth() { return net.minecraft.world.phys.Vec3.atBottomCenterOf(center.west(13)); }
    public int oxygen() { return oxygen; }
    public int fuel() { return (int)orbit.fuel; }
    public String name() { return name; }
    public String label() { return name + " [" + id.toString().substring(0,8) + "]"; }
    public boolean docked() {
        if (attached == null) return false;
        var area = new net.minecraft.world.phys.AABB(center).inflate(52, 28, 35);
        return !attached.getEntitiesOfClass(cn.minerealms.ImmersiveAstra.hv.FlightRocket.class,
                area, ship -> ship.docked() && (ship.stationId() == null || id.equals(ship.stationId()))).isEmpty();
    }
    private static final net.minecraft.server.level.TicketType<UUID> WORKFLOW =
            net.minecraft.server.level.TicketType.create("astra_station_workflow", java.util.Comparator.<UUID>naturalOrder(), 100);
    public void keepForWorkflow(ServerLevel space) {
        if (StationIndex.get(space).byId(id) != this) return;
        space.getChunkSource().addRegionTicket(WORKFLOW, new net.minecraft.world.level.ChunkPos(center), 3, id);
    }
    public int energy() { return energy; }
    public boolean operational() {
        return !sealed && orbit.commissioned && !orbit.moving() && online && backbone && oxygen > 0 && orbit.scrubber > 0;
    }
    public boolean canSupplyShuttle(int eu, int fuel, int oxidizer) {
        return online && eu > 0 && fuel > 0 && oxidizer > 0 && orbit.fuel >= fuel
                && orbit.oxidizer >= oxidizer && energy >= (long) eu + 16_000;
    }

    public boolean spendShuttleSupplies(int eu, int fuel, int oxidizer) {
        if (eu <= 0 || fuel <= 0 || oxidizer <= 0 || orbit.fuel < fuel || orbit.oxidizer < oxidizer
                || !spend(eu, 16_000)) return false;
        orbit.fuel -= fuel;
        orbit.oxidizer -= oxidizer;
        index.setDirty();
        return true;
    }

    public boolean spend(long amount, int reserve) {
        return online && amount > 0 && amount <= energy - Math.max(0,reserve) && draw((int)amount);
    }
    public java.util.Set<BlockPos> sealedCells(ServerLevel level) {
        if (!online || oxygen <= 0) return java.util.Set.of();
        if (fieldSnapshot == level.getGameTime()) return fieldCells;
        fieldSnapshot = level.getGameTime();
        var cells = new java.util.HashSet<BlockPos>();
        if (StationSystems.intact(level,center)) {
            for (var p : BlockPos.betweenClosed(-2,0,-2,2,2,2)) cells.add(p.immutable());
            for (var bay : StationModules.Bay.values()) if (bay.active(this)
                    && StationModules.sealed(level,this,bay.center(this))) {
                for (var p : BlockPos.betweenClosed(-2,0,-2,2,2,2)) cells.add(p.offset(bay.offset));
            }
            if (backbone) {
                var delta = StationWing.anchor(this).subtract(center);
                for (int d=0;d<=deck;d++) for (var pos : StationPlan.deck(this, d).rooms()) cells.add(pos.offset(delta));
                for (var entry : StationPlan.MODULES.entrySet()) {
                    if (StationWing.has(this,entry.getKey()) && StationMachines.at(level,this,entry.getKey()) != null)
                        for (var pos : entry.getValue().rooms()) cells.add(pos.offset(delta));
                }
                for (var annex : annexes) for (var pos : annex.plan().rooms()) cells.add(pos.offset(delta));
            }
        }
        return fieldCells = java.util.Set.copyOf(cells);
    }

    boolean granted(UUID id, Role role) {
        return !sealed && (owns(id) || roles.containsKey(id) && roles.get(id).contains(role));
    }

    public boolean dock(UUID id) {
        return !sealed && (granted(id, Role.CREW) || StationParty.contains(team,id));
    }

    public boolean visit(UUID id) { return !sealed && (dock(id) || roles.containsKey(id)); }

    public boolean canBuild(UUID id) { return granted(id, Role.ENGINEER); }

    void save(CompoundTag tag) {
        orbit.save(tag);
        tag.put("OrbitalRisk", risk.save());
        tag.putString("Name", name);
        tag.putString("Specialization", specialization);
        tag.putBoolean("Sealed", sealed);
        tag.putBoolean("TeamOwned", teamOwned);
        if (offeredTo != null) {
            tag.putUUID("Offer",offeredTo);
            tag.putLong("Expires",offerExpires);
        }
        if (team != null) tag.putUUID("Team", team);
        tag.putInt("GravityMode",gravity);
        tag.putInt("GravityRadius",radius);
        tag.putBoolean("BerthGuide",berthGuide);
        tag.putBoolean("OpenPassages", openPassages);
        var extensions = new ListTag();
        for (var annex : annexes) extensions.add(annex.save());
        tag.put("Annexes",extensions);
        cabins.save(tag);
        tag.putInt("Deck", deck);
        tag.putInt("WingModules", installed);
        tag.putInt("Pending", pending);
        tag.putInt("Batch", batchSize);
        tag.putInt("Remaining", remainingTicks);
        tag.putBoolean("GravityDisabled", gravityDisabled);
        tag.putInt("Energy", energy);
        tag.putInt("PartialFE", partialFe);
        tag.putInt("Oxygen", oxygen);
        tag.putInt("Heat", heat);
        tag.putInt("Modules", modules);
        tag.putBoolean("Online", online);
        var list = new ListTag();
        roles.forEach((id, rights) -> {
            var row = new CompoundTag();
            row.putUUID("Player", id);
            for (Role role : rights) row.putBoolean(role.name(), true);
            list.add(row);
        });
        tag.put("Grants", list);
    }

    void load(CompoundTag tag) {
        orbit.load(tag);
        risk.load(tag.getCompound("OrbitalRisk"));
        cabins.load(tag);
        if (!tag.getString("Name").isBlank()) name = tag.getString("Name");
        if (tag.contains("Specialization")) specialization = tag.getString("Specialization");
        sealed = tag.getBoolean("Sealed");
        teamOwned = tag.getBoolean("TeamOwned");
        if (tag.hasUUID("Offer")) {
            offeredTo = tag.getUUID("Offer");
            offerExpires = tag.getLong("Expires");
        }
        if (tag.contains("GravityMode")) gravity = Math.clamp(tag.getInt("GravityMode"),0,3);
        radius = Math.clamp(tag.getInt("GravityRadius"),0,2);
        berthGuide = tag.getBoolean("BerthGuide");
        installed = tag.getInt("WingModules");
        if (tag.contains("Deck")) deck = Math.clamp(tag.getInt("Deck"), -1, 2);
        openPassages = deck < 0 || tag.getBoolean("OpenPassages");
        for (var extension : tag.getList("Annexes",Tag.TAG_COMPOUND)) {
            try {
                var annex = StationAnnex.load((CompoundTag)extension);
                if (StationWing.freePort(this,annex.parent().lower()) != null) annexes.add(annex);
            } catch (IllegalArgumentException | IllegalStateException malformed) {
                com.mojang.logging.LogUtils.getLogger().warn("Invalid station annex at {}",center,malformed);
            }
        }
        if (tag.hasUUID("Team")) team = tag.getUUID("Team");
        if (tag.contains("Energy")) energy = Math.max(0,tag.getInt("Energy"));
        if (tag.contains("Oxygen")) oxygen = Math.clamp(tag.getInt("Oxygen"), 0, OXYGEN);
        if (tag.contains("Online")) online = tag.getBoolean("Online");
        heat = Math.clamp(tag.getInt("Heat"), 0, 2400);
        modules = tag.getInt("Modules");
        pending = Math.clamp(tag.getInt("Pending"), 0, 5);
        batchSize = Math.clamp(tag.getInt("Batch"), 1, 4);
        remainingTicks = Math.clamp(tag.getInt("Remaining"), 0, 1400);
        gravityDisabled = tag.getBoolean("GravityDisabled");
        partialFe = tag.getInt("PartialFE") > 0 ? Math.min(tag.getInt("PartialFE"), ratio() - 1) : 0;
        for (Tag entry : tag.getList("Grants", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) entry;
            if (!row.hasUUID("Player")) continue;
            EnumSet<Role> rights = EnumSet.noneOf(Role.class);
            for (Role role : Role.values()) if (row.getBoolean(role.name())) rights.add(role);
            if (!rights.isEmpty()) roles.put(row.getUUID("Player"), rights);
        }
    }

    void status(ServerPlayer actor) {
        orbit.status(actor);
        actor.displayClientMessage(Component.translatable("astra.station.status", center.toShortString(), energy,
                oxygen, heat, Integer.bitCount(modules) + Integer.bitCount(installed), roles.size(), team == null ? "−" : team.toString()), false);
    }

    boolean draw(int amount) {
        if (sealed || amount < 0 || energy < amount) return false;
        energy -= amount;
        index.setDirty();
        return true;
    }

    void tick(ServerLevel level) {
        attached = level;
        int before = energy, oldHeat = heat;
        boolean wasOnline = online;
        if (deck >= 0) StationWing.inspect(level,this);
        heat = Math.max(0, heat - 80 - coolers * 40);
        int users = 0;
        for (ServerPlayer player : level.players()) {
            if (!player.isSpectator() && !player.isCreative() && (StationSystems.room(level, center, player.blockPosition()) || StationWing.room(this, player.blockPosition()))) users++;
        }
        // The core includes four photovoltaic cells. Only a clear roof can recharge the base load.
        int roof = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, center.getX(), center.getZ())
                <= center.getY() + 4 ? 4 : 0;
        var observer = view(this);
        double power = observer == null ? 12d * (solar + roof)
                : cn.minerealms.ImmersiveAstra.platform.neo.CelestialService.photovoltaicPower(observer,solar+roof+cabins.solar,.22);
        energy = Math.min(Math.max(capacity(),energy), energy + 20 * (int)Math.clamp(power,0,480+30*cabins.solar));
        online = oxygen >= Math.max(1, users) && StationSystems.intact(level, center) && draw(20 * 32);
        if (online) oxygen -= users;
        if (deck >= 0) StationWing.closeUnpoweredCabinGates(level,this);
        orbit.tick(this);
        if(cabins.job!=null || !annexes.isEmpty()) {
            var platform=new CabinPlatform(level,this);
            cabins.tick(platform,true);
            for(int step=1;step<20 && cabins.job!=null && !cabins.job.paused && cabins.job.supplied();step++){
                int previous=cabins.job.cursor;
                cabins.tick(platform,false);
                if(cabins.job==null || cabins.job.cursor==previous)break;
            }
        }
        if (online && remainingTicks > 0 && StationModules.canRun(level, this)) {
            remainingTicks = Math.max(0, remainingTicks - 20);
            index.setDirty();
        }
        StationSystems.syncField(level, center, online && !gravityDisabled);
        if (before != energy || wasOnline != online || oldHeat != heat || users > 0) index.setDirty();
    }

    @Override public boolean inputsEnergy(Direction side) { return true; }
    @Override public long getInputAmperage() { return 4; }
    @Override public long getInputVoltage() { return (StationModules.Bay.UPGRADE.active(this) || StationWing.has(this, StationModule.EV_WORKSHOP)) ? 2048 : 512; }
    @Override public long getEnergyStored() { return energy; }
    @Override public long getEnergyCapacity() { return capacity(); }
    @Override public long acceptEnergyFromNetwork(Direction side, long voltage, long amps) {
        if (sealed || voltage <= 0 || voltage > getInputVoltage() || amps <= 0 || attached == null) return 0;
        if (ampTick != attached.getGameTime()) {
            ampTick = attached.getGameTime();
            acceptedAmps = 0;
        }
        long used = Math.min(Math.min(amps, 4 - acceptedAmps), Math.max(0,capacity() - energy) / voltage);
        acceptedAmps += (int) used;
        changeEnergy(used * voltage);
        return used;
    }
    @Override public long changeEnergy(long eu) {
        if (sealed) return 0;
        int accepted = Math.clamp(eu, 0, Math.max(0,capacity() - energy));
        if (accepted > 0) {
            energy += accepted;
            index.setDirty();
        }
        return accepted;
    }

    private static int ratio() { return Math.max(1, FeCompat.ratio(true)); }
    final IEnergyStorage fe = new IEnergyStorage() {
        @Override public int getEnergyStored() { return Math.clamp((long) energy * ratio() + partialFe, 0, Integer.MAX_VALUE); }
        @Override public int receiveEnergy(int amount, boolean simulate) {
            if (sealed) return 0;
            int ratio = ratio();
            int accepted = (int) Math.max(0, Math.min(amount, (long) (capacity() - energy) * ratio - partialFe));
            if (accepted > 0 && !simulate) {
                long total = (long) partialFe + accepted;
                changeEnergy(total / ratio);
                partialFe = (int) (total % ratio);
                index.setDirty();
            }
            return accepted;
        }
        @Override public int extractEnergy(int amount, boolean simulate) { return 0; }
        @Override public int getMaxEnergyStored() { return Math.clamp((long) capacity() * ratio(), 0, Integer.MAX_VALUE); }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return true; }
    };

    @Override public int getTanks() { return 3; }
    @Override public FluidStack getFluidInTank(int tank) {
        if (tank == 1 || tank == 2) return orbit.contents(tank);
        return tank == 0 && oxygen > 0 ? GTMaterials.Oxygen.getFluid(oxygen) : FluidStack.EMPTY;
    }
    @Override public int getTankCapacity(int tank) { return tank == 0 ? OXYGEN : StationOrbit.capacity(tank); }
    @Override public boolean isFluidValid(int tank, FluidStack stack) {
        return orbit.accepts(tank,stack) || tank == 0 && !stack.isEmpty() && stack.getFluid() == GTMaterials.Oxygen.getFluid(1).getFluid();
    }
    @Override public int fill(FluidStack stack, FluidAction action) {
        if (sealed) return 0;
        if (!isFluidValid(0, stack)) return orbit.fill(this,stack,action.execute());
        int amount = Math.min(OXYGEN - oxygen, stack.getAmount());
        if (amount > 0 && action.execute()) {
            oxygen += amount;
            index.setDirty();
        }
        return amount;
    }
    @Override public FluidStack drain(FluidStack stack, FluidAction action) { return FluidStack.EMPTY; }
    @Override public FluidStack drain(int amount, FluidAction action) { return FluidStack.EMPTY; }
}
