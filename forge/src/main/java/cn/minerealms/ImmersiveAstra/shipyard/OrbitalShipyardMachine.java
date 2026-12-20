package cn.minerealms.ImmersiveAstra.shipyard;

import cn.minerealms.ImmersiveAstra.freight.OrbitalFerry;
import cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardTier.Hull;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class OrbitalShipyardMachine extends WorkableElectricMultiblockMachine {
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(OrbitalShipyardMachine.class,
            WorkableElectricMultiblockMachine.MANAGED_FIELD_HOLDER);
    private final OrbitalShipyardTier yard;
    private TickableSubscription operation;

    @Persisted @DescSynced private int selection;
    @Persisted @DescSynced private int activeHull = -1;
    @Persisted @DescSynced private int stage;
    @Persisted @DescSynced private int work;
    @Persisted @DescSynced private int departure = -1;
    @Persisted private boolean supplied;
    @Persisted private UUID station;
    @Persisted private UUID commissionedOwner;
    @Persisted private UUID vessel;
    @DescSynced private boolean building;
    @DescSynced private boolean modelFormed;
    @DescSynced private String status = "idle";

    OrbitalShipyardMachine(IMachineBlockEntity holder, OrbitalShipyardTier yard) {
        super(holder);
        this.yard = yard;
    }

    public OrbitalShipyardTier yard() { return yard; }
    public Hull hull() { return activeHull < 0 || activeHull >= yard.hulls().size() ? null : yard.hulls().get(activeHull); }
    public boolean isBuilding() { return building; }
    public boolean isDeparting() { return departure >= 0; }
    public boolean renderFormed() { return modelFormed; }

    public double constructionProgress() {
        Hull hull = hull();
        if (hull == null) return 0;
        if (stage >= Hull.STAGES) return 1;
        return (stage + Math.min(1.0, (double) work / hull.ticks(stage))) / Hull.STAGES;
    }

    public double departureProgress() {
        return departure < 0 ? 0 : Math.min(1.0, departure / (double) OrbitalShipyardTier.DEPARTURE_TICKS);
    }

    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }

    @Override protected RecipeLogic createRecipeLogic(Object... args) {
        return new RecipeLogic(this) {
            @Override public void findAndHandleRecipe() {
                // Orders advance only through the shipyard's persistent stage state.
            }
        };
    }

    @Override public void onLoad() {
        super.onLoad();
        if (isRemote()) DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> cn.minerealms.ImmersiveAstra.client.rocket.ShipyardRenderer.track(this));
        if (getLevel() instanceof ServerLevel && operation == null) operation = subscribeServerTick(this::operate);
    }

    @Override public void onUnload() {
        if (operation != null) {
            operation.unsubscribe();
            operation = null;
        }
        super.onUnload();
    }

    @Override public void onStructureFormed() {
        super.onStructureFormed();
        modelFormed = true;
    }

    @Override public void onStructureInvalid() {
        super.onStructureInvalid();
        modelFormed = false;
        building = false;
    }

    @Override protected InteractionResult onScrewdriverClick(Player player, InteractionHand hand, Direction face, BlockHitResult hit) {
        if (player.isShiftKeyDown()) return super.onScrewdriverClick(player, hand, face, hit);
        if (player instanceof ServerPlayer actor) {
            var site = ShipyardAccess.site(actor.serverLevel(), getPos());
            if (!isFormed() || site == null || !site.ready()) tell(actor, "site");
            else if (!ShipyardAccess.engineer(site, actor)) tell(actor, "denied");
            else if (hull() != null) tell(actor, "busy");
            else {
                selection = (selection + 1) % yard.hulls().size();
                markDirty();
                tell(actor, "selected", hullName(selected()));
            }
        }
        return InteractionResult.sidedSuccess(isRemote());
    }

    void interact(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        var site = ShipyardAccess.site(level, getPos());
        if (!isFormed() || site == null || !site.ready() || !ownsFootprint(level, site.id())) {
            tell(player, "site");
            return;
        }
        if (hull() == null) {
            if (!ShipyardAccess.engineer(site, player)) {
                tell(player, "denied");
                return;
            }
            activeHull = selection;
            station = site.id();
            commissionedOwner = site.owner();
            vessel = UUID.randomUUID();
            stage = work = 0;
            supplied = false;
            departure = -1;
            markDirty();
            tell(player, "ordered", hullName(hull()));
            return;
        }
        if (!site.id().equals(station) || !ShipyardAccess.crew(site, player)) {
            tell(player, "denied");
            return;
        }
        if (isDeparting() || stage < Hull.STAGES) {
            tell(player, status, hullName(hull()));
            return;
        }
        if (!clear(level, hull(), 0, physicalLimit())) {
            tell(player, "blocked");
            return;
        }
        departure = 0;
        markDirty();
        tell(player, "departing", hullName(hull()));
    }

    private boolean ownsFootprint(ServerLevel level, UUID id) {
        for (int x : new int[]{-yard.width() / 2, yard.width() / 2}) {
            for (int z : new int[]{0, yard.length() - 1}) {
                var corner = ShipyardAccess.site(level, cell(x, 0, z));
                if (corner == null || !id.equals(corner.id())) return false;
            }
        }
        return true;
    }

    public BlockPos cell(int x, int y, int z) {
        Direction front = getFrontFacing();
        return getPos().relative(front.getClockWise(), x).above(y).relative(front.getOpposite(), z);
    }

    private double physicalLimit() {
        // Flight becomes virtual as the hull crosses the dock exit. Only scan the dock and its approach.
        return yard.length() + 6 - (yard.length() - 1) * .5;
    }

    private boolean clear(ServerLevel level, Hull hull, double from, double to) {
        double scale = yard.modelScale();
        double half = hull.halfWidth * scale;
        double height = hull.halfHeight * scale;
        var along = Vec3.atLowerCornerOf(getFrontFacing().getOpposite().getNormal());
        var side = Vec3.atLowerCornerOf(getFrontFacing().getClockWise().getNormal());
        var center = Vec3.atBottomCenterOf(getPos()).add(0, yard.height() * .5, 0)
                .add(along.scale((yard.length() - 1) * .5));
        var low = center.add(along.scale(from - hull.aft * scale)).add(side.scale(-half)).add(0, -height, 0);
        double far = Math.min(yard.length() + 6 - (yard.length() - 1) * .5, to + hull.bow * scale);
        var high = center.add(along.scale(far)).add(side.scale(half)).add(0, height, 0);
        var path = new AABB(low, high);
        if (!level.getWorldBorder().isWithinBounds(path)) return false;
        for (int x = (int) Math.floor(path.minX) >> 4; x <= (int) Math.floor(path.maxX) >> 4; x++) {
            for (int z = (int) Math.floor(path.minZ) >> 4; z <= (int) Math.floor(path.maxZ) >> 4; z++) {
                if (!level.hasChunk(x, z)) return false;
            }
        }
        return !level.getBlockCollisions(null, path).iterator().hasNext()
                && level.getEntities((net.minecraft.world.entity.Entity) null, path, entity ->
                    entity.isAlive() && !entity.isSpectator()
                            && !(entity instanceof OrbitalFerry ship && ship.freighter())).isEmpty();
    }

    void preview(int[] frame) {
        modelFormed=frame[0]!=0;
        activeHull=frame[1];
        stage=frame[2];
        work=frame[3];
        departure=frame[4];
        building=frame[5]!=0;
    }

    private boolean shown;
    private void operate() {
        if(getLevel() instanceof ServerLevel world){
            boolean visible=isFormed();
            int interval=isDeparting()?1:activeHull>=0?5:40;
            if(shown!=visible || visible && Math.floorMod(world.getGameTime()+getPos().asLong(),interval)==0){
                YardVisuals.publish(world,getPos(),visible?1:0,activeHull,stage,work,departure,building?1:0);
                shown=visible;
            }
        }
        Hull hull = hull();
        if (hull == null || !(getLevel() instanceof ServerLevel level)) {
            state("idle");
            return;
        }
        var site = ShipyardAccess.site(level, getPos());
        if (!isFormed() || site == null || !site.ready() || !site.id().equals(station)) {
            state("site");
            return;
        }
        if (isDeparting()) {
            double from = yard.flightDistance(departureProgress());
            double to = yard.flightDistance((departure + 1.0) / OrbitalShipyardTier.DEPARTURE_TICKS);
            if (from - hull.aft * yard.modelScale() < physicalLimit() && !clear(level, hull, from, to)) {
                state("blocked");
                return;
            }
            state("departing");
            if (++departure >= OrbitalShipyardTier.DEPARTURE_TICKS) {
                OrbitalVessels.depart(level, vessel, getPos(), station, commissionedOwner, site.body(), hull);
                OrbitalVessels.enterService(level, vessel);
                activeHull = departure = -1;
                stage = work = 0;
                supplied = false;
                station = commissionedOwner = vessel = null;
                state("idle");
            }
            markDirty();
            return;
        }
        if (stage >= Hull.STAGES) {
            state("ready");
            return;
        }
        if (!recipeLogic.isWorkingEnabled()) {
            state("disabled");
            return;
        }
        var energy = getEnergyContainer();
        long draw = GTValues.VA[yard.voltageTier()];
        if (energy.getEnergyStored() < draw) {
            state("power");
            return;
        }
        if (!supplied) {
            if (level.getGameTime() % 10 != 0) return;
            var recipe = OrbitalShipyards.recipe(yard, hull, stage);
            if (!RecipeHelper.handleRecipe(this, recipe, IO.IN, recipe.inputs, Map.of(), false, true).isSuccess()
                    || !RecipeHelper.handleRecipeIO(this, recipe, IO.IN, Map.of()).isSuccess()) {
                state("supplies");
                return;
            }
            supplied = true;
        }
        if (energy.removeEnergy(draw) != draw) {
            state("power");
            markDirty();
            return;
        }
        if (++work >= hull.ticks(stage)) {
            stage++;
            work = 0;
            supplied = false;
        }
        state(stage >= Hull.STAGES ? "ready" : "building");
        markDirty();
    }

    private void state(String value) {
        status = value;
        building = "building".equals(value);
    }

    private Hull selected() { return yard.hulls().get(selection); }
    private static Component hullName(Hull hull) { return message("hull." + hull.key()); }

    @Override public void addDisplayText(List<Component> text) {
        text.add(message("controls"));
        text.add(message("selected", hullName(hull() == null ? selected() : hull())));
        text.add(message(status, hullName(hull() == null ? selected() : hull())));
        if (hull() != null && !isDeparting() && stage < Hull.STAGES) {
            text.add(message("stage." + stage, (int) (100 * constructionProgress())));
            text.add(OrbitalShipyards.bill(yard, hull(), stage));
        }
        if (isDeparting()) text.add(message("flight_progress", (int) (100 * departureProgress())));
    }

    static Component message(String key, Object... args) {
        return Component.translatable("immersiveastra.shipyard." + key, args);
    }

    private static void tell(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(message(key, args), true);
    }
}
