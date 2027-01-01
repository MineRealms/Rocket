package cn.minerealms.ImmersiveAstra.venus;

import cn.minerealms.ImmersiveAstra.storage.NpcAid;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import cn.minerealms.ImmersiveAstra.storage.NpcMedicine;
import cn.minerealms.ImmersiveAstra.storage.NpcLoot;
import cn.minerealms.ImmersiveAstra.storage.NpcStoragePath;
import cn.minerealms.ImmersiveAstra.storage.NpcStorageLids;
import cn.minerealms.ImmersiveAstra.storage.NpcSupplyLesson;
import java.util.ArrayList;
import cn.minerealms.ImmersiveAstra.storage.NpcDiagnosis;
import cn.minerealms.ImmersiveAstra.civilization.ResidentSocial;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;

final class VenusResidentSupplies {
    private static final ResourceKey<Structure> BASE =
            ResourceKey.create(Registries.STRUCTURE, VenusContent.id("venus_underground_base"));
    private static final int STORAGE_RADIUS = NpcLoot.STORAGE_RADIUS;
    private final VenusResident resident;
    private final NpcAid<VenusResident> aid;
    private final ResidentSocial learning;
    private int nextMeal;
    private int nextEmergencySupplies;
    private int restingTicks;
    boolean running;

    VenusResidentSupplies(VenusResident resident) {
        this.resident = resident;
        learning = new ResidentSocial(resident);
        aid = new NpcAid<>(resident, VenusResident.class, other -> other.supplies().aid);
    }

    static boolean combatGear(ItemStack stack) {
        return !stack.isEmpty() && (stack.getItem() instanceof ArmorItem
                || stack.getItem() instanceof SwordItem || stack.getItem() instanceof AxeItem
                || stack.getItem() instanceof TridentItem || stack.getItem() instanceof Resonance.Focus);
    }

    static boolean collectible(ItemStack stack) {
        return combatGear(stack) || NpcLoot.priority(stack) > 0;
    }

    static boolean canReach(VenusResident resident, BlockPos pos, double distance) {
        if (!pos.closerToCenterThan(resident.position(), distance) || !resident.level().hasChunkAt(pos)) return false;
        var result = resident.level().clip(new ClipContext(resident.getEyePosition(), Vec3.atCenterOf(pos),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, resident));
        return result.getType() == HitResult.Type.MISS || result.getBlockPos().equals(pos);
    }

    boolean acceptsSupply(ItemStack stack) {
        return NpcMedicine.safeFood(stack, resident) || NpcMedicine.healingPotion(stack);
    }

    void damaged() {
        restingTicks = 0;
    }

    void tick() {
        if (resident.getHealth() >= resident.getMaxHealth() || resident.hasEffect(MobEffects.REGENERATION)) {
            restingTicks = 0;
        } else if (resident.getTarget() == null && ++restingTicks >= 600) {
            resident.heal(1);
            restingTicks = 0;
        }
        if (resident.isSleeping() || resident.isTrading() || resident.tickCount % 20 != 0) return;
        if ((!aid.assigned() || resident.getHealth() <= resident.getMaxHealth() * 0.4F)
                && consumeFrom(resident.getInventory())) return;
        if (equipFrom(resident.getInventory())) return;
        if (resident.getTarget() != null && resident.level() instanceof ServerLevel level) combatSupplies(level);
    }

    private void combatSupplies(ServerLevel level) {
        boolean needsMedicine = needsTreatment() && resident.getHealth() <= resident.getMaxHealth() * 0.4F;
        boolean needsWeapon = !combatGear(resident.getMainHandItem());
        if (resident.tickCount < nextEmergencySupplies || !needsMedicine && !needsWeapon
                || !EventHooks.canEntityGrief(level, resident)) return;
        nextEmergencySupplies = resident.tickCount + 45;
        for (var pos : stores(level).stream().limit(8).toList()) {
            if (!canReach(resident, pos, 2.75)) continue;
            var container = availableStore(level, pos);
            if (container == null) continue;
            int before=NpcSupplyLesson.amount(resident,pos,container);
            if (needsMedicine && consumeFrom(container) || needsWeapon && equipFrom(container)) {
                NpcSupplyLesson.arrived(resident,pos,container,before,true,1);
                NpcStorageLids.open(level, pos, resident);
                return;
            }
        }
    }

    private boolean needsTreatment() {
        return resident.getHealth() <= resident.getMaxHealth() - 2 && resident.tickCount >= nextMeal
                && !resident.hasEffect(MobEffects.REGENERATION);
    }

    private int mealSlot(Container inventory) {
        return needsTreatment() ? NpcMedicine.treatmentSlot(inventory, resident, false) : -1;
    }

    private boolean consumeFrom(Container source) {
        int slot = mealSlot(source);
        if (slot < 0) return false;
        var dose = source.removeItem(slot, 1);
        if (dose.isEmpty()) return false;
        source.setChanged();
        consume(dose);
        return true;
    }

    private void consume(ItemStack dose) {
        NpcMedicine.administer(dose, resident);
        nextMeal = resident.tickCount + 60;
        restingTicks = 0;
    }

    private int gearSlot(Container inventory) {
        return NpcMedicine.gearSlot(inventory, resident, VenusResidentSupplies::combatGear,
                resident.getInventory()::canAddItem);
    }

    private boolean equipFrom(Container supply) {
        int slot = gearSlot(supply);
        if (slot < 0) return false;
        var gear = supply.removeItem(slot, 1);
        if (gear.isEmpty()) return false;
        var equipment = resident.getEquipmentSlotForItem(gear);
        var old = resident.getItemBySlot(equipment);
        if (!old.isEmpty()) resident.getInventory().addItem(old);
        resident.equipFoundGear(gear);
        supply.setChanged();
        return true;
    }

    private List<BlockPos> stores(ServerLevel level) {
        var origin = resident.blockPosition();
        List<BlockPos> result = new ArrayList<>();
        int maxChunkX = SectionPos.blockToSectionCoord(origin.getX() + STORAGE_RADIUS);
        int maxChunkZ = SectionPos.blockToSectionCoord(origin.getZ() + STORAGE_RADIUS);
        for (int x = SectionPos.blockToSectionCoord(origin.getX() - STORAGE_RADIUS); x <= maxChunkX; x++) {
            for (int z = SectionPos.blockToSectionCoord(origin.getZ() - STORAGE_RADIUS); z <= maxChunkZ; z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                chunk.getBlockEntities().forEach((pos, entity) -> {
                    if ((entity instanceof BarrelBlockEntity || entity instanceof ChestBlockEntity)
                            && pos.closerToCenterThan(resident.position(), STORAGE_RADIUS)
                            && resident.isWithinRestriction(pos)) result.add(pos);
                });
            }
        }
        NpcSupplyLesson.sort(resident,result,needsTreatment(),pos -> NpcDiagnosis.rank(resident,pos));
        return result;
    }

    private static boolean unlocked(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity container))
            return false;
        var state = container.saveWithoutMetadata(level.registryAccess());
        return state.getString("Lock").isEmpty() && !state.contains("LootTable")
                && !container.getPersistentData().getBoolean("astrathief:generated_loot");
    }

    private Container availableStore(ServerLevel level, BlockPos pos) {
        if (!resident.hasRestriction() || !resident.isWithinRestriction(pos) || !unlocked(level, pos)) return null;
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock chest) {
            if (state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
                var partner = pos.relative(ChestBlock.getConnectedDirection(state));
                if (!resident.isWithinRestriction(partner) || !unlocked(level, partner)) return null;
            }
            return ChestBlock.getContainer(chest, state, level, pos, false);
        }
        return level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel ? barrel : null;
    }

    private boolean sameSettlement(ServerLevel level, VenusResident other) {
        if (!resident.hasRestriction() || !other.hasRestriction()) return false;
        var home = resident.getRestrictCenter();
        var otherHome = other.getRestrictCenter();
        if (home.distSqr(otherHome) > 144 || !level.hasChunkAt(home) || !level.hasChunkAt(otherHome)) return false;
        var base = level.structureManager().getStructureWithPieceAt(home, holder -> holder.is(BASE));
        var otherBase = level.structureManager().getStructureWithPieceAt(otherHome, holder -> holder.is(BASE));
        if (!base.isValid()) return !otherBase.isValid();
        return otherBase.isValid() && base.getChunkPos().equals(otherBase.getChunkPos());
    }

    private boolean canDeposit(Container store) {
        var inventory = resident.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (collectible(stack) && NpcLoot.canDeposit(store, stack)) return true;
        }
        return false;
    }

    private boolean deposit(Container store) {
        boolean moved = false;
        var inventory = resident.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (collectible(stack)) {
                var remaining = HopperBlockEntity.addItem(inventory, store, stack.copy(), null);
                if (remaining.getCount() != stack.getCount()) {
                    inventory.setItem(slot, remaining);
                    moved = true;
                }
            }
        }
        return moved;
    }

    void accessStore(ServerLevel level, BarrelBlockEntity barrel) {
        accessStore(level, barrel.getBlockPos(), barrel,1);
    }

    private void accessStore(ServerLevel level, BlockPos pos, Container store,int elapsed) {
        int before=NpcSupplyLesson.amount(resident,pos,store);
        boolean ate = consumeFrom(store);
        boolean armed = equipFrom(store);
        boolean used=deposit(store) || ate || armed;
        NpcSupplyLesson.arrived(resident,pos,store,before,used,elapsed);
        if (used) NpcStorageLids.open(level, pos, resident);
    }

    Goal storeRun() {
        return new StoreRun();
    }

    private final class StoreRun extends Goal {
        private BlockPos store;
        private VenusResident patient;
        private ItemEntity drop;
        private Path path;
        private int nextSearch;
        private int deadline;
        private boolean finished, redirected;

        StoreRun() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        private boolean calm() {
            return !resident.isSleeping() && !resident.isTrading() && resident.getTarget() == null
                    && !VenusResident.restTime(resident.level());
        }

        private net.minecraft.world.SimpleContainer volunteer(VenusResident peer) {
            return !peer.isTrading() && !peer.onPersonalErrand() && !peer.supplies().needsTreatment()
                    && sameSettlement((ServerLevel) resident.level(), peer) ? peer.getInventory() : null;
        }

        private void callForSupplies() {
            if (patient != null) aid.requestSupport(this::volunteer, patient.supplies()::mealSlot);
        }

        @Override public boolean canUse() {
            if (!calm() || !(resident.level() instanceof ServerLevel level)
                    || resident.tickCount < nextSearch && !aid.summoned(level)) return false;
            nextSearch = resident.tickCount + 45 + (resident.getId() & 15);
            boolean canUseBoxes = EventHooks.canEntityGrief(level, resident);
            List<BlockPos> boxes = canUseBoxes ? stores(level) : List.of();
            boolean urgent = resident.getHealth() <= resident.getMaxHealth() * 0.4F;
            if (urgent && needsTreatment() && findStore(level, boxes, candidate -> mealSlot(candidate) >= 0)) return true;
            if (!urgent) {
                patient = aid.select(level, true, other -> eligiblePatient(level, other), learning::careCost, learning,
                        other -> other.supplies().mealSlot(resident.getInventory()) >= 0);
                if (patient != null) {
                    if (patient.supplies().mealSlot(resident.getInventory()) >= 0
                            || aid.askNearby(level, resident.getInventory(), this::volunteer, patient.supplies()::mealSlot)
                            || findMedicine(level, boxes)) return true;
                    callForSupplies();
                    clearCare();
                }
            }
            if (!urgent && needsTreatment() && findStore(level, boxes, candidate -> mealSlot(candidate) >= 0)) return true;
            if (!canUseBoxes) return false;
            if (findStore(level, boxes, candidate -> gearSlot(candidate) >= 0 || canDeposit(candidate))) return true;
            for (var item : NpcLoot.visibleDrops(resident, NpcLoot.PICKUP_RADIUS, this::validDrop)) {
                if (resident.distanceToSqr(item) <= 2.25) {
                    drop = item;
                    return true;
                }
                var route = resident.getNavigation().createPath(item.blockPosition(), 0);
                if (route != null && route.canReach() && !route.isDone()) {
                    drop = item;
                    path = route;
                    return true;
                }
            }
            return false;
        }

        private boolean validDrop(ItemEntity item) {
            return resident.isWithinRestriction(item.blockPosition()) && resident.wantsToPickUp(item.getItem())
                    && NpcLoot.available(item, resident);
        }

        private boolean eligiblePatient(ServerLevel level, VenusResident other) {
            return !other.isSleeping() && !other.isTrading() && other.getTarget() == null
                    && other.supplies().needsTreatment()
                    && resident.getHealth() / resident.getMaxHealth() > other.getHealth() / other.getMaxHealth()
                    && sameSettlement(level, other);
        }

        private int medicineSlot(Container candidate) {
            int slot = patient.supplies().mealSlot(candidate);
            return slot >= 0 && resident.getInventory().canAddItem(candidate.getItem(slot).copyWithCount(1)) ? slot : -1;
        }

        private Container medicalStore(ServerLevel level, BlockPos pos) {
            return NpcAid.mayFetch(level, pos, half -> Habitats.mayModify(level, half, resident.getUUID()))
                    ? availableStore(level, pos) : null;
        }

        private boolean findMedicine(ServerLevel level, List<BlockPos> boxes) {
            var choices = aid.supplies(level, boxes, pos -> medicalStore(level, pos),
                    this::medicineSlot, pos -> Math.sqrt(pos.distToCenterSqr(resident.position())) + NpcSupplyLesson.rank(resident, pos, true)
                            + .23 * NpcStoragePath.delay(level, resident, pos) + NpcStoragePath.floorCost(resident.position(), pos));
            if (!findStore(level, choices, null)) return false;
            aid.collecting(store, choices.size());
            return true;
        }

        private boolean findStore(ServerLevel level, List<BlockPos> boxes, java.util.function.Predicate<Container> accepts) {
            int routeAttempts = 0;
            for (BlockPos candidate : boxes.stream().limit(16).toList()) {
                if (accepts != null) {
                    var container = availableStore(level, candidate);
                    if (container == null || !accepts.test(container)) continue;
                }
                if (canReach(resident, candidate, 2.75)) {
                    store = candidate;
                    return true;
                }
                if (routeAttempts++ >= 4) break;
                var route = NpcStoragePath.approach(level, resident, candidate);
                if (route != null && route.canReach() && !route.isDone()) {
                    store = candidate;
                    path = route;
                    return true;
                }
                NpcSupplyLesson.blocked(resident,candidate);
                NpcDiagnosis.failed(resident,candidate);
            }
            return false;
        }

        @Override public void start() {
            running = true;
            redirected = false;
            finished = false;
            deadline = resident.tickCount + 145;
            if (drop != null) NpcLoot.reserve(drop, resident);
            if (path != null && !resident.getNavigation().moveTo(path, 0.85)) {
                if (store != null) NpcDiagnosis.failed(resident, store);
                finished = true;
            }
        }

        @Override public boolean canContinueToUse() {
            return !finished && calm() && resident.tickCount < deadline
                    && (drop != null && validDrop(drop) || patient != null
                        || store != null);
        }

        @Override public void tick() {
            var level = (ServerLevel) resident.level();
            if (patient != null && aid.select(level, true, other -> eligiblePatient(level, other)) != patient) {
                finished = true;
                return;
            }
            if (drop != null) {
                if (resident.distanceToSqr(drop) <= 3 && resident.hasLineOfSight(drop)
                        && EventHooks.canEntityGrief(level, resident)) {
                    resident.pickUpItem(drop);
                    finished = true;
                } else if (resident.getNavigation().isDone()) finished = true;
                return;
            }
            if (store != null) {
                if (!canReach(resident, store, 2.75)) {
                    finished = resident.getNavigation().isDone();
                    if (finished && level.hasChunkAt(store)) NpcDiagnosis.failed(resident, store);
                    return;
                }
                NpcDiagnosis.arrived(resident, store);
                var container = patient == null ? availableStore(level, store) : medicalStore(level, store);
                if (!EventHooks.canEntityGrief(level, resident)) { finished = true; return; }
                if (container == null) { replaceSource(level); return; }
                if (patient != null && !NpcStoragePath.turn(level, resident, store, true)) return;
                if (patient == null) {
                    accessStore(level, store, container,resident.tickCount+145-deadline);
                    finished = true;
                } else {
                    int before=NpcSupplyLesson.amount(resident,store,container);
                    int slot = medicineSlot(container);
                    if (slot<0) NpcSupplyLesson.arrived(resident,store,container,before,false,resident.tickCount+145-deadline);
                    if (!aid.pack(level, container, slot, resident.getInventory())) { replaceSource(level); return; }
                    aid.collected(store);
                    NpcSupplyLesson.arrived(resident,store,container,before,true,resident.tickCount+145-deadline);
                    NpcStorageLids.open(level, store, resident);
                }
                stopStorePath();
            } else if (patient != null) {
                if (aid.inReach(patient)) {
                    if (patient.supplies().consumeFrom(resident.getInventory())) {
                        resident.getLookControl().setLookAt(patient, 30, 30);
                        resident.swing(InteractionHand.MAIN_HAND);
                        new ResidentSocial(patient).aidedBy(resident, resident.tickCount + 145 - deadline);
                    } else callForSupplies();
                    finished = true;
                } else if (!aid.approach(level, patient, true)) finished = true;
            }
        }

        @Override public void stop() {
            running = false;
            if (store != null && resident.tickCount >= deadline && calm() && resident.level().hasChunkAt(store))
                NpcDiagnosis.failed(resident, store);
            stopStorePath();
            if (drop != null) NpcLoot.release(drop, resident);
            drop = null;
            clearCare();
        }

        private void replaceSource(ServerLevel level) {
            if (patient == null || redirected || deadline - resident.tickCount < 15) {
                callForSupplies();
                finished = true;
                return;
            }
            redirected = true;
            var previous = store;
            aid.missed(previous, false);
            stopStorePath();
            var alternatives = stores(level);
            alternatives.remove(previous);
            if (!findMedicine(level, alternatives)) {
                callForSupplies();
                finished = true;
                return;
            }
            if (path != null && !resident.getNavigation().moveTo(path, 0.85)) {
                NpcDiagnosis.failed(resident, store);
                finished = true;
            }
        }

        private void stopStorePath() {
            if (path != null && resident.getNavigation().getPath() == path) resident.getNavigation().stop();
            path = null;
            store = null;
        }

        private void clearCare() {
            aid.stop();
            patient = null;
        }
    }
}
