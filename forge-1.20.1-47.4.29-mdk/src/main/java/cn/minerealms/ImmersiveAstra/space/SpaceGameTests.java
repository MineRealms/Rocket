package cn.minerealms.ImmersiveAstra.space;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.dimension.SpaceDimension;
import cn.minerealms.ImmersiveAstra.environment.PlanetClimate;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(ExampleMod.MODID)
@PrefixGameTestTemplate(false)
public final class SpaceGameTests {
    @GameTest(template = "venus_underground_base")
    public static void heaterProtectsOnlyLoadedOverlappingFields(GameTestHelper test) {
        var orbit = orbit(test);
        var heater = new BlockPos(16, 288, 16);
        var second = heater.offset(4, 0, 0);
        var liquid = heater.offset(-3, 4, -3);
        var beyond = heater.offset(-4, 4, -3);
        var flame = heater.offset(4, -3, 4);
        var coldFlame = flame.south();
        var campfire = heater.east();
        var exposedSlab = beyond.west();
        var fire = Blocks.FIRE.defaultBlockState();
        var bucket = (BucketItem) Items.WATER_BUCKET;
        orbit.setBlockAndUpdate(heater, SpaceDevices.HEATER.get().defaultBlockState());
        orbit.setBlockAndUpdate(second, SpaceDevices.HEATER.get().defaultBlockState());
        try {
            test.assertTrue(SpaceFields.heated(orbit, liquid) && SpaceFields.heated(orbit, flame)
                            && !SpaceFields.heated(orbit, beyond) && !SpaceFields.heated(orbit, coldFlame),
                    "The heater did not cover exactly eight blocks on each axis");
            test.assertTrue(bucket.emptyContents(null, orbit, liquid, null) && orbit.getBlockState(liquid).is(Blocks.WATER),
                    "Water froze inside a heater field");
            test.assertTrue(bucket.emptyContents(null, orbit, beyond, null) && orbit.getBlockState(beyond).is(Blocks.ICE),
                    "Water poured outside the heater did not freeze");
            orbit.setBlockAndUpdate(exposedSlab, Blocks.STONE_SLAB.defaultBlockState());
            test.assertTrue(!bucket.emptyContents(null, orbit, exposedSlab, null)
                            && !orbit.getBlockState(exposedSlab).getValue(BlockStateProperties.WATERLOGGED),
                    "A cold slab accepted a water bucket");
            for (var pos : List.of(flame, coldFlame)) orbit.setBlockAndUpdate(pos.below(), Blocks.NETHERRACK.defaultBlockState());
            test.assertTrue(BaseFireBlock.canBePlacedAt(orbit, flame, Direction.UP)
                            && orbit.setBlockAndUpdate(flame, fire) && orbit.getBlockState(flame).is(Blocks.FIRE),
                    "Fire could not burn in the heater field");
            test.assertTrue(!BaseFireBlock.canBePlacedAt(orbit, coldFlame, Direction.UP)
                            && !orbit.setBlockAndUpdate(coldFlame, fire),
                    "Fire ignited outside a heater field");
            orbit.setBlockAndUpdate(campfire, Blocks.CAMPFIRE.defaultBlockState());
            test.assertTrue(orbit.getBlockState(campfire).getValue(BlockStateProperties.LIT), "Warm campfire was not lit");
            orbit.removeBlock(heater, false);
            test.assertTrue(orbit.getBlockState(liquid).is(Blocks.ICE), "Existing water did not freeze after removing its heater");
            test.assertTrue(orbit.getBlockState(flame).is(Blocks.FIRE), "Removing one heater extinguished an overlapping field");
            orbit.removeBlock(second, false);
            test.assertTrue(orbit.getBlockState(flame).isAir() && !orbit.getBlockState(campfire).getValue(BlockStateProperties.LIT),
                    "Exposed fire or campfire stayed lit after removing the last heater");
        } finally {
            for (var pos : List.of(heater, second, liquid, beyond, flame, coldFlame, flame.below(), coldFlame.below(), campfire, exposedSlab)) {
                orbit.removeBlock(pos, false);
            }
        }
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void orbitalFurnacesPauseAndResumeWithHeat(GameTestHelper test) {
        var orbit = orbit(test);
        var heater = new BlockPos(50, 288, 16);
        var furnaces = List.of(Blocks.FURNACE, Blocks.BLAST_FURNACE, Blocks.SMOKER);
        try {
            for (int i = 0; i < furnaces.size(); i++) {
                var pos = heater.offset(1, 0, i);
                orbit.setBlockAndUpdate(pos, furnaces.get(i).defaultBlockState());
                var furnace = (AbstractFurnaceBlockEntity) orbit.getBlockEntity(pos);
                furnace.setItem(0, new ItemStack(i == 2 ? Items.BEEF : Items.RAW_IRON));
                furnace.setItem(1, new ItemStack(Items.COAL));
                AbstractFurnaceBlockEntity.serverTick(orbit, pos, orbit.getBlockState(pos), furnace);
                test.assertTrue(furnace.getItem(1).is(Items.COAL), "Cold furnace consumed fuel");
            }
            orbit.setBlockAndUpdate(heater, SpaceDevices.HEATER.get().defaultBlockState());
            for (int i = 0; i < furnaces.size(); i++) {
                var pos = heater.offset(1, 0, i);
                var furnace = (AbstractFurnaceBlockEntity) orbit.getBlockEntity(pos);
                AbstractFurnaceBlockEntity.serverTick(orbit, pos, orbit.getBlockState(pos), furnace);
                test.assertTrue(furnace.getItem(1).isEmpty() && orbit.getBlockState(pos).getValue(BlockStateProperties.LIT),
                        "A heated furnace did not start");
            }
            orbit.removeBlock(heater, false);
            for (int i = 0; i < furnaces.size(); i++) {
                var pos = heater.offset(1, 0, i);
                var furnace = (AbstractFurnaceBlockEntity) orbit.getBlockEntity(pos);
                var before = furnace.saveWithoutMetadata();
                AbstractFurnaceBlockEntity.serverTick(orbit, pos, orbit.getBlockState(pos), furnace);
                var during = furnace.saveWithoutMetadata();
                test.assertTrue(!orbit.getBlockState(pos).getValue(BlockStateProperties.LIT)
                                && during.getShort("BurnTime") == before.getShort("BurnTime")
                                && during.getShort("CookTime") == before.getShort("CookTime"),
                        "A cold furnace did not preserve its burn and cook progress");
            }
            orbit.setBlockAndUpdate(heater, SpaceDevices.HEATER.get().defaultBlockState());
            for (int i = 0; i < furnaces.size(); i++) {
                var pos = heater.offset(1, 0, i);
                var furnace = (AbstractFurnaceBlockEntity) orbit.getBlockEntity(pos);
                var before = furnace.saveWithoutMetadata();
                AbstractFurnaceBlockEntity.serverTick(orbit, pos, orbit.getBlockState(pos), furnace);
                test.assertTrue(orbit.getBlockState(pos).getValue(BlockStateProperties.LIT)
                                && furnace.saveWithoutMetadata().getShort("CookTime") > before.getShort("CookTime"),
                        "Restoring heat did not resume furnace progress");
            }
        } finally {
            orbit.removeBlock(heater, false);
            for (int i = 0; i < furnaces.size(); i++) {
                var pos = heater.offset(1, 0, i);
                ((AbstractFurnaceBlockEntity) orbit.getBlockEntity(pos)).clearContent();
                orbit.removeBlock(pos, false);
            }
        }
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void evaAndHeaterPreventOrbitalFrost(GameTestHelper test) {
        var orbit = orbit(test);
        var heater = new BlockPos(80, 288, 16);
        var player = new FakePlayer(orbit, new GameProfile(UUID.randomUUID(), "OrbitalProbe"));
        player.setPos(Vec3.atBottomCenterOf(heater.east()));
        player.tickCount = 10;
        try {
            climateTick(player);
            test.assertTrue(player.isFullyFrozen(), "An exposed unsuited player did not develop powder-snow frost");
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(LunarContent.EVA_KIT.get()));
            climateTick(player);
            test.assertTrue(player.getTicksFrozen() == 0, "The EVA suit did not protect a cold player");
            var gcyrSuit = ForgeRegistries.ITEMS.getValue(ResourceLocation.fromNamespaceAndPath("gcyr", "space_chestplate"));
            if (gcyrSuit != null && gcyrSuit != Items.AIR) {
                player.setTicksFrozen(player.getTicksRequiredToFreeze());
                player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(gcyrSuit));
                climateTick(player);
                test.assertTrue(player.getTicksFrozen() == 0, "The GCYR space suit did not prevent orbital frost");
            }
            player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            climateTick(player);
            orbit.setBlockAndUpdate(heater, SpaceDevices.HEATER.get().defaultBlockState());
            climateTick(player);
            test.assertTrue(player.getTicksFrozen() == 0, "The heater did not clear orbital frost");
            player.setPos(Vec3.atBottomCenterOf(heater.above(5)));
            climateTick(player);
            test.assertTrue(player.isFullyFrozen(), "The heater warmed a player outside its vertical boundary");
        } finally {
            orbit.removeBlock(heater, false);
        }
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void gravityGeneratorRestoresGravityOnlyInsideItsField(GameTestHelper test) {
        var orbit = orbit(test);
        var generator = new BlockPos(114, 288, 16);
        var pig = EntityType.PIG.create(orbit);
        var warm = generator.offset(-3, 4, 4);
        var outside = warm.south();
        orbit.setBlockAndUpdate(generator, SpaceDevices.GRAVITY_GENERATOR.get().defaultBlockState());
        try {
            pig.setPos(Vec3.atBottomCenterOf(outside));
            test.assertTrue(pig.isNoGravity(), "An orbital entity had gravity outside the active field");
            var outsideSave = pig.saveWithoutId(new CompoundTag());
            test.assertTrue(!outsideSave.getBoolean("NoGravity"), "Orbital physics was incorrectly saved as permanent");
            pig.load(outsideSave);
            pig.setPos(Vec3.atBottomCenterOf(warm));
            test.assertTrue(!pig.isNoGravity(), "An orbital entity still floated inside the active field");
            pig.setNoGravity(true);
            test.assertTrue(pig.isNoGravity() && pig.saveWithoutId(new CompoundTag()).getBoolean("NoGravity"),
                    "The gravity generator ignored an explicit NoGravity flag");
            pig.setNoGravity(false);
            pig.setDeltaMovement(Vec3.ZERO);
            pig.travel(Vec3.ZERO);
            test.assertTrue(pig.getDeltaMovement().y < 0, "The restored field did not produce real downward movement");

            var blockEntity = orbit.getBlockEntity(generator);
            blockEntity.onChunkUnloaded();
            test.assertTrue(pig.isNoGravity(), "An unloaded generator still affected the field");
            blockEntity.onLoad();
            test.assertTrue(!pig.isNoGravity(), "A reloaded generator did not restore its field");
            orbit.removeBlock(generator, false);
            test.assertTrue(pig.isNoGravity(), "Gravity persisted after removing the generator");
            var recipes = orbit.getRecipeManager().getRecipes();
            test.assertTrue(recipes.stream().noneMatch(recipe -> recipe.getResultItem(orbit.registryAccess()).is(SpaceDevices.GRAVITY_CHIP.get())),
                    "A gravity chip was registered as recipe output");
        } finally {
            orbit.removeBlock(generator, false);
        }
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void overlappingGravityFieldsSurviveChangesAcrossSectionEdges(GameTestHelper test) {
        var orbit = orbit(test);
        var first = new BlockPos(-16, 288, -16);
        var second = first.offset(4, 0, 0);
        var shared = first.offset(3, -3, -3);
        var firstOnly = first.offset(-3, 4, 4);
        var secondOnly = second.offset(4, 4, 4);
        var outside = firstOnly.west();
        var gravity = SpaceDevices.GRAVITY_GENERATOR.get().defaultBlockState();

        orbit.setBlockAndUpdate(first, gravity);
        orbit.setBlockAndUpdate(second, gravity);
        try {
            test.assertTrue(SpaceFields.gravity(orbit, firstOnly) && SpaceFields.gravity(orbit, secondOnly)
                            && SpaceFields.gravity(orbit, shared) && !SpaceFields.gravity(orbit, outside),
                    "A gravity field leaked or ended early at a section boundary");
            test.assertTrue(!SpaceFields.gravity(test.getLevel(), shared) && !SpaceFields.heated(orbit, shared),
                    "Gravity coverage leaked to another level or affected heat");

            orbit.removeBlock(first, false);
            test.assertTrue(SpaceFields.gravity(orbit, shared) && SpaceFields.gravity(orbit, secondOnly)
                            && !SpaceFields.gravity(orbit, firstOnly),
                    "Removing one generator cleared another generator's overlapping field");

            var device = orbit.getBlockEntity(second);
            device.onChunkUnloaded();
            test.assertTrue(!SpaceFields.gravity(orbit, shared), "An unloaded generator left stale gravity coverage");
            device.onLoad();
            test.assertTrue(SpaceFields.gravity(orbit, shared) && SpaceFields.gravity(orbit, secondOnly),
                    "Reloading a generator did not rebuild its gravity coverage");
        } finally {
            orbit.removeBlock(first, false);
            orbit.removeBlock(second, false);
        }
        test.assertTrue(!SpaceFields.gravity(orbit, shared), "Removing the last generator left stale coverage");
        test.succeed();
    }

    private static void climateTick(FakePlayer player) {
        PlanetClimate.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, player));
    }

    private static ServerLevel orbit(GameTestHelper test) {
        var level = test.getLevel().getServer().getLevel(SpaceDimension.SPACE_DIMENSION);
        if (level == null) throw new IllegalStateException("Builtin orbital test dimension unavailable");
        return level;
    }

    private SpaceGameTests() {}
}
