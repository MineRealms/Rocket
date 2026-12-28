package cn.minerealms.ImmersiveAstra.venus;

import cn.minerealms.ImmersiveAstra.storage.NpcAid;
import cn.minerealms.ImmersiveAstra.storage.NpcMedicine;
import cn.minerealms.ImmersiveAstra.storage.NpcStorageLids;
import cn.minerealms.ImmersiveAstra.storage.NpcSupplyLesson;
import java.util.ArrayList;
import java.util.Comparator;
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
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TieredItem;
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
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.EventHooks;

final class VenusResidentSupplies {
    private static final ResourceKey<Structure> BASE =
            ResourceKey.create(Registries.STRUCTURE, VenusContent.id("venus_underground_base"));
    private static final int STORAGE_RADIUS = 8;
    private final VenusResident resident;
    private final NpcAid<VenusResident> aid;
    private int nextMeal;
    private int nextEmergencySupplies;
    private int restingTicks;

    VenusResidentSupplies(VenusResident resident) {
        this.resident = resident;
        aid = new NpcAid<>(resident, VenusResident.class, other -> other.supplies().aid);
    }

    static boolean combatGear(ItemStack stack) {
        return !stack.isEmpty() && (stack.getItem() instanceof ArmorItem
                || stack.getItem() instanceof SwordItem || stack.getItem() instanceof AxeItem
                || stack.getItem() instanceof TridentItem || stack.getItem() instanceof Resonance.Focus);
    }

    static boolean collectible(ItemStack stack) {
        return combatGear(stack) || stack.getItem() instanceof TieredItem || stack.getItem() instanceof ShieldItem
                || stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem
                || stack.is(Tags.Items.GEMS) || stack.is(Items.EMERALD)
                || stack.is(Items.AMETHYST_SHARD) || stack.is(Items.ENCHANTED_BOOK)
                || stack.is(Items.GOLD_INGOT) || stack.is(Items.NETHERITE_INGOT)
                || stack.is(Items.ENCHANTED_GOLDEN_APPLE);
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
        NpcSupplyLesson.sort(resident,result,needsTreatment(),pos->pos.distToCenterSqr(resident.position()));
        return result;
    }

    private static boolean unlocked(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity container))
            return false;
        var state = container.saveWithoutMetadata(level.registryAccess());
        return state.getString("Lock").isEmpty() && !state.contains("LootTable");
    }

    private Container availableStore(ServerLevel level, BlockPos pos) {
        if (!unlocked(level, pos)) return null;
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock chest) {
            if (state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                    && !unlocked(level, pos.relative(ChestBlock.getConnectedDirection(state)))) return null;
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

    private boolean carryValuables() {
        var inventory = resident.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (collectible(inventory.getItem(slot))) return true;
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
        private Path path;
        private int nextSearch;
        private int deadline;
        private boolean finished;

        StoreRun() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        private boolean calm() {
            return !resident.isSleeping() && !resident.isTrading() && resident.getTarget() == null
                    && !VenusResident.restTime(resident.level());
        }

        @Override public boolean canUse() {
            if (!calm() || resident.tickCount < nextSearch || !(resident.level() instanceof ServerLevel level)) return false;
            nextSearch = resident.tickCount + 45 + (resident.getId() & 15);
            boolean canUseBoxes = EventHooks.canEntityGrief(level, resident);
            List<BlockPos> boxes = canUseBoxes ? stores(level) : List.of();
            boolean urgent = resident.getHealth() <= resident.getMaxHealth() * 0.4F;
            if (urgent && needsTreatment() && findStore(level, boxes, candidate -> mealSlot(candidate) >= 0)) return true;
            if (!urgent) {
                patient = aid.select(level, true, other -> eligiblePatient(level, other));
                if (patient != null) {
                    if (patient.supplies().mealSlot(resident.getInventory()) >= 0
                            || findStore(level, boxes, candidate -> medicineSlot(candidate) >= 0)) return true;
                    clearCare();
                }
            }
            if (!urgent && needsTreatment() && findStore(level, boxes, candidate -> mealSlot(candidate) >= 0)) return true;
            boolean deposit = carryValuables();
            return (deposit || NpcMedicine.needsGear(resident, VenusResidentSupplies::combatGear))
                    && findStore(level, boxes, candidate -> gearSlot(candidate) >= 0 || deposit);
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

        private boolean findStore(ServerLevel level, List<BlockPos> boxes, java.util.function.Predicate<Container> accepts) {
            int routeAttempts = 0;
            for (BlockPos candidate : boxes.stream().limit(16).toList()) {
                var container = availableStore(level, candidate);
                if (container == null || !accepts.test(container)) continue;
                if (canReach(resident, candidate, 2.75)) {
                    store = candidate;
                    return true;
                }
                if (routeAttempts++ >= 4) break;
                var route = resident.getNavigation().createPath(candidate, 1);
                if (route != null && route.canReach() && !route.isDone()) {
                    store = candidate;
                    path = route;
                    return true;
                }
                NpcSupplyLesson.blocked(resident,candidate);
            }
            return false;
        }

        @Override public void start() {
            finished = false;
            deadline = resident.tickCount + 145;
            if (path != null) resident.getNavigation().moveTo(path, 0.85);
        }

        @Override public boolean canContinueToUse() {
            return !finished && calm() && resident.tickCount < deadline
                    && (patient != null || store != null && (!resident.getNavigation().isDone() || canReach(resident, store, 2.75)));
        }

        @Override public void tick() {
            var level = (ServerLevel) resident.level();
            if (patient != null && aid.select(level, true, other -> eligiblePatient(level, other)) != patient) {
                finished = true;
                return;
            }
            if (store != null) {
                if (!canReach(resident, store, 2.75)) {
                    finished = resident.getNavigation().isDone();
                    return;
                }
                var container = availableStore(level, store);
                if (container == null || !EventHooks.canEntityGrief(level, resident)) {
                    finished = true;
                    return;
                }
                if (patient == null) {
                    accessStore(level, store, container,resident.tickCount+145-deadline);
                    finished = true;
                } else {
                    int before=NpcSupplyLesson.amount(resident,store,container);
                    int slot = medicineSlot(container);
                    if (slot<0) NpcSupplyLesson.arrived(resident,store,container,before,false,resident.tickCount+145-deadline);
                    if (slot < 0) finished = true;
                    else {
                        var dose=container.removeItem(slot,1);
                        if (dose.isEmpty()) {finished=true;return;}
                        resident.getInventory().addItem(dose);
                        container.setChanged();
                        NpcSupplyLesson.arrived(resident,store,container,before,true,resident.tickCount+145-deadline);
                        NpcStorageLids.open(level, store, resident);
                    }
                }
                stopStorePath();
            } else if (patient != null) {
                if (aid.inReach(patient)) {
                    var supply = resident.getInventory();
                    int slot = patient.supplies().mealSlot(supply);
                    if (slot >= 0) {
                        var dose = supply.removeItem(slot, 1);
                        supply.setChanged();
                        resident.getLookControl().setLookAt(patient, 30, 30);
                        resident.swing(InteractionHand.MAIN_HAND);
                        patient.supplies().consume(dose);
                    }
                    finished = true;
                } else if (!aid.approach(level, patient, true)) finished = true;
            }
        }

        @Override public void stop() {
            stopStorePath();
            clearCare();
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
