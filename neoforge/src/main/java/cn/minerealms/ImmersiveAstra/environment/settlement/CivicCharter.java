package cn.minerealms.ImmersiveAstra.environment.settlement;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.fml.ModList;

import java.util.UUID;

public final class CivicCharter extends Item {
    static final String ASSIGNMENT = "ImmersiveAstraCivicCounter";
    private static final ResourceLocation BAND_HAND = ResourceLocation.fromNamespaceAndPath("bandfolk", "hand");

    CivicCharter(Properties properties) { super(properties); }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!(context.getLevel().getBlockEntity(context.getClickedPos()) instanceof ProvisionCounter.Tile counter)) {
            return InteractionResult.PASS;
        }
        if (context.getPlayer() instanceof ServerPlayer actor) {
            if (!counter.mayAssign(actor)) {
                actor.displayClientMessage(Component.translatable("immersiveastra.habitat_civic.charter_denied"), true);
                return InteractionResult.FAIL;
            }
            var tag = context.getItemInHand().getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag();
            tag.putLong("Counter", context.getClickedPos().asLong());
            tag.putUUID("CounterId", counter.identity());
            tag.putString("Level", context.getLevel().dimension().location().toString());
        context.getItemInHand().set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
            actor.displayClientMessage(Component.translatable("immersiveastra.habitat_civic.charter_linked"), true);
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }

    static void assignResident(PlayerInteractEvent.EntityInteract event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().is(HabitatCivic.CHARTER.get())
                || !(event.getTarget() instanceof Villager resident)
                || !(event.getEntity() instanceof ServerPlayer actor)) return;
        ServerLevel level = actor.serverLevel();
        var tag = event.getItemStack().getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.EMPTY).copyTag();
        var pos = tag == null ? null : BlockPos.of(tag.getLong("Counter"));
        boolean assigned = tag != null && level.dimension().location().toString().equals(tag.getString("Level"))
                && actor.blockPosition().distSqr(resident.blockPosition()) <= 16 && level.hasChunkAt(pos)
                && level.getBlockEntity(pos) instanceof ProvisionCounter.Tile counter
                && tag.hasUUID("CounterId") && tag.getUUID("CounterId").equals(counter.identity())
                && counter.assign(level, actor, resident);
        actor.displayClientMessage(assigned
                ? Component.translatable("immersiveastra.habitat_civic.charter_assigned", resident.getName())
                : Component.translatable("immersiveastra.habitat_civic.charter_unsuitable"), true);
        event.setCancellationResult(assigned ? InteractionResult.SUCCESS : InteractionResult.FAIL);
        event.setCanceled(true);
    }

    static boolean eligible(Villager resident, UUID owner) {
        if (owner == null || !resident.isAlive() || resident.isBaby()) return false;
        return resident.getType() == EntityType.VILLAGER || employed(resident, owner);
    }

    /** A vanilla villager can staff a counter, but only a hired hand has a crew commander. */
    public static boolean employed(Villager resident, UUID owner) {
        if (!ModList.get().isLoaded("bandfolk") || !BAND_HAND.equals(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(resident.getType()))) {
            return false;
        }
        // Use the opt-in crew identity of an actual Bandfolk worker. No Bandfolk types link on startup.
        try {
            return owner.equals(resident.getClass().getMethod("commander").invoke(resident));
        } catch (ReflectiveOperationException missingCrewApi) {
            return false;
        }
    }
}
