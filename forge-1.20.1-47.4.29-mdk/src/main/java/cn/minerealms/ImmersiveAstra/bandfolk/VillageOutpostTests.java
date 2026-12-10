package cn.minerealms.ImmersiveAstra.bandfolk;

import com.mojang.authlib.GameProfile;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.FillBucketEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class VillageOutpostTests {
    @GameTest(template = "hand_meadow")
    public static void villageRightsProtectionAndVengeance(GameTestHelper test) {
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(BlockPos.ZERO).offset(0, 0, 192));
        var store = chunk.getBlockAt(8, test.absolutePos(new BlockPos(0, 2, 0)).getY(), 8);
        level.setBlockAndUpdate(store, Blocks.BARREL.defaultBlockState());
        var data = VillageTerritories.get(level);
        var village = data.register(chunk.toLong(), Set.of(chunk.toLong()));
        var neighbor = data.register(ChunkPos.asLong(chunk.x + 2, chunk.z),
                Set.of(ChunkPos.asLong(chunk.x + 2, chunk.z)));

        var lord = resident(test, store.north());
        var worker = resident(test, store.east());
        var local = resident(test, store.south());
        var otherLord = resident(test, store.offset(32, 0, 0));
        var buyer = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "VillageBuyer"));
        buyer.setPos(store.getCenter());
        test.assertTrue(lord.isVillageLord() && otherLord.isVillageLord() && !worker.isVillageLord()
                && !local.isVillageLord() && lord.getUUID().equals(village.lord), "Expected exactly one lord per village");
        test.assertTrue(!VillageRules.canRecruit(buyer, lord) && !VillageRules.canRecruit(buyer, worker),
                "Unlicensed player hired a resident or could recruit the lord");
        buyer.getInventory().setItem(1, new ItemStack(Items.EMERALD, 64));
        buyer.getInventory().setItem(2, new ItemStack(Items.EMERALD, 63));
        test.assertTrue(!VillageRules.buyPermit(buyer, lord) && buyer.getInventory().countItem(Items.EMERALD) == 127,
                "Incomplete payment debited the player");
        buyer.getInventory().setItem(2, new ItemStack(Items.EMERALD, 64));
        test.assertTrue(VillageRules.buyPermit(buyer, lord) && buyer.getInventory().countItem(Items.EMERALD) == 0
                && buyer.hasEffect(Bandfolk.HIRING_RIGHT.get()) && !neighbor.permits(buyer.getUUID()),
                "Hiring rights were not charged and scoped to a single village");
        test.assertTrue(!VillageRules.buyPermit(buyer, lord) && !VillageRules.canRecruit(buyer, lord),
                "A paid permit could be bought twice or used to hire the lord");
        buyer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD, 16));
        test.assertTrue(BandService.hire(buyer, worker, InteractionHand.MAIN_HAND) && worker.wasHired(),
                "A permitted player could not hire an eligible villager");
        var crew = BandData.get(level).owned(buyer.getUUID());
        crew.ceaseCombat = true;
        worker.syncBand(crew, crew.hands.get(worker.getUUID()));

        var barrel = (Container)level.getBlockEntity(store);
        HandGuard.opened(new PlayerContainerEvent.Open(buyer, ChestMenu.threeRows(101, buyer.getInventory(), barrel)));
        test.assertTrue(VillageRules.canPursue(local, buyer) && !VillageRules.canPursue(worker, buyer)
                && !VillageRules.canPursue(otherLord, buyer) && barrel.isEmpty(),
                "Opening an empty village cabinet should alert only its unaffiliated residents");
        var restoredVillage = VillageTerritories.load(data.save(new CompoundTag())).byId(village.id);
        test.assertTrue(restoredVillage.permits(buyer.getUUID()) && restoredVillage.wanted.containsKey(buyer.getUUID()),
                "Village license or alarm did not survive a save/load");

        var broken = new BlockEvent.BreakEvent(level, store, level.getBlockState(store), buyer);
        VillageRules.breakBlock(broken);
        var placed = new BlockEvent.EntityPlaceEvent(BlockSnapshot.create(level.dimension(), level, store.above()),
                Blocks.STONE.defaultBlockState(), buyer);
        VillageRules.placeBlock(placed);
        for (var liquid : new ItemStack[]{new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.LAVA_BUCKET)}) {
            var bucket = new FillBucketEvent(buyer, liquid, level, new BlockHitResult(store.getCenter(), Direction.UP, store, false));
            VillageRules.useBucket(bucket);
            test.assertTrue(bucket.isCanceled(), "A player poured liquid in a protected village");
        }
        test.assertTrue(broken.isCanceled() && placed.isCanceled(), "A paid permit allowed block changes");
        var outside = store.offset(16, 0, 0);
        var outsideBreak = new BlockEvent.BreakEvent(level, outside, Blocks.STONE.defaultBlockState(), buyer);
        VillageRules.breakBlock(outsideBreak);
        test.assertTrue(!outsideBreak.isCanceled(), "Village protection extended beyond its registered chunks");

        lord.die(level.damageSources().playerAttack(buyer));
        test.assertTrue(village.lordDead && !village.permits(buyer.getUUID())
                && village.wanted.get(buyer.getUUID()) == Long.MAX_VALUE && VillageRules.canPursue(local, buyer),
                "Killing the lord did not revoke rights and set the village warrant");
        test.assertTrue(buyer.getUUID().equals(worker.commander()) && crew.ceaseCombat
                && !VillageRules.canPursue(worker, buyer) && !VillageRules.canRecruit(buyer, local),
                "The lord's death affected an existing crew or left the village hireable");
        test.succeed();
    }

    @GameTest(template = "frontier_research_outpost")
    public static void researchOutpostSpawnsIndependentRebels(GameTestHelper test) {
        var level = test.getLevel();
        var worldgen = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var id = ResourceLocation.fromNamespaceAndPath(Bandfolk.ID, "frontier_research_outpost");
        test.assertTrue(worldgen.getOptional(id).isPresent()
                && level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).getOptional(id).isPresent(),
                "Research outpost was not registered for world generation");
        // The GameTest structure block places the template one block above its own origin.
        var min = test.absolutePos(BlockPos.ZERO.above());
        var rebels = level.getEntitiesOfClass(RebelEntity.class, new AABB(min).expandTowards(29, 14, 23));
        test.assertTrue(rebels.size() == 4 && rebels.stream().allMatch(RebelEntity::isPersistenceRequired),
                "Expected four persistent independent rebels from the placed outpost template");
        test.assertTrue(EntityType.VILLAGER.create(level) instanceof HandEntity, "Rebels replaced the vanilla villager type");
        test.assertBlockPresent(Blocks.LADDER, new BlockPos(14, 6, 16));
        test.assertBlockPresent(Blocks.LADDER, new BlockPos(2, 6, 18));
        var archivePosition = new BlockPos(23, 2, 7);
        var archive = test.absolutePos(archivePosition);
        var raider = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "OutpostRaider"));
        raider.setPos(archive.getCenter());
        test.succeedWhen(() -> {
            test.assertBlockPresent(Blocks.BARREL, archivePosition);
            var cabinet = level.getBlockEntity(archive);
            test.assertTrue(cabinet instanceof Container, "Archive cabinet has not loaded its inventory");
            HandGuard.opened(new PlayerContainerEvent.Open(raider, ChestMenu.threeRows(102, raider.getInventory(), (Container)cabinet)));
            test.assertTrue(rebels.stream().anyMatch(rebel -> rebel.getTarget() == raider),
                    "Nearby rebels did not react to the archive opening");
        });
    }

    private static HandEntity resident(GameTestHelper test, BlockPos position) {
        var resident = (HandEntity)EntityType.VILLAGER.create(test.getLevel());
        resident.setPos(position.getCenter());
        VillageRules.assignHome(resident);
        return resident;
    }
}
