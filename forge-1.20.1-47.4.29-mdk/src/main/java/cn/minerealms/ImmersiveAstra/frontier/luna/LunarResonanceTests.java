package cn.minerealms.ImmersiveAstra.frontier.luna;

import static cn.minerealms.ImmersiveAstra.frontier.luna.LunarResonance.*;
import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.civilization.Civilization;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(ExampleMod.MODID)
@PrefixGameTestTemplate(false)
public final class LunarResonanceTests {
    private static final String CITY = "lunar_ancient_city";
    private static final String HALL = "lunar_resonance_hall";
    private static final String LAB = "lunar_alien_laboratory";

    private LunarResonanceTests() {}

    @GameTest(template = HALL, batch = "lunar_harmonics", rotationSteps = 1)
    public static void oppositeForksReleaseOneChord(GameTestHelper test) {
        var player = surveyor(test);
        var center = test.absolutePos(new BlockPos(16, 2, 16));
        var first = test.absolutePos(new BlockPos(23, 2, 9));
        var opposite = test.absolutePos(new BlockPos(9, 2, 23));
        var level = test.getLevel();
        journal(test, player, center, HALL, false);
        use(test, player, first);
        test.assertTrue(level.getBlockState(first).getValue(LIT) && !level.getBlockState(opposite).getValue(LIT),
                "Opposite fork should not flip");
        use(test, player, center);
        test.assertTrue(!level.getBlockState(center).getValue(LIT), "Partially tuned hall paid out");
        use(test, player, opposite);
        use(test, player, center);
        use(test, player, center);
        test.assertTrue(player.getInventory().countItem(CHIME.get().asItem()) == 4
                && player.getInventory().countItem(ForgeRegistries.ITEMS.getValue(SHARD)) == 1, "Incorrect chime payout");
        journal(test, player, center, HALL, true);
        var bell = center.above();
        level.setBlockAndUpdate(bell, CHIME.get().defaultBlockState());
        player.setShiftKeyDown(true);
        use(test, player, bell);
        test.assertTrue(level.getBlockState(bell).getValue(LunarChime.TONE) == 1, "Chime is not tunable");
        level.setBlockAndUpdate(bell.above(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        test.assertTrue(level.getBlockState(bell).getValue(POWERED), "Chime ignored power");
        level.removeBlock(bell.above(), false);
        test.assertTrue(!level.getBlockState(bell).getValue(POWERED), "Chime failed to reset");
        test.succeed();
    }

    @GameTest(template = CITY, batch = "lunar_harmonics", rotationSteps = 2)
    public static void fourDistrictsRestoreAtlas(GameTestHelper test) {
        if (ModList.get().isLoaded("gcyr")) {
            var moon = test.getLevel().getServer().getLevel(ResourceKey.create(Registries.DIMENSION,
                    ResourceLocation.fromNamespaceAndPath("gcyr", "luna")));
            test.assertTrue(moon != null, "Missing moon");
            var placement = moon.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).get(id(HALL));
            var biomes = moon.getChunkSource().getGenerator().getBiomeSource().possibleBiomes();
            for (var name : List.of(CITY, HALL, LAB)) {
                var site = moon.registryAccess().registryOrThrow(Registries.STRUCTURE).get(id(name));
                test.assertTrue(placement != null && site != null && biomes.stream().anyMatch(site.biomes()::contains)
                        && placement.structures().stream().anyMatch(e -> e.structure().value() == site), "Missing " + name);
            }
        }
        var player = surveyor(test);
        var center = test.absolutePos(new BlockPos(23, 2, 23));
        for (int x : new int[]{-12,12}) for (int z : new int[]{-12,12}) {
            use(test, player, center);
            test.assertTrue(!test.getLevel().getBlockState(center).getValue(LIT), "Incomplete districts accepted");
            use(test, player, center.offset(x, 0, z));
        }
        use(test, player, center);
        use(test, player, center);
        test.assertTrue(player.getInventory().countItem(ForgeRegistries.ITEMS.getValue(WHISTLE)) == 1,
                "Expected one city whistle");
        journal(test, player, center, CITY, true);
        test.succeed();
    }

    @GameTest(template = LAB, batch = "lunar_harmonics")
    public static void labRequiresTwoDifferentSamples(GameTestHelper test) {
        var player = surveyor(test);
        var center = test.absolutePos(new BlockPos(15, 2, 15));
        var moss = new ItemStack(ForgeRegistries.ITEMS.getValue(id("silvermoss")), 2);
        player.setItemInHand(MAIN_HAND, moss);
        use(test, player, center);
        test.assertTrue(moss.getCount() == 2, "Wrong sample consumed");
        var root = new ItemStack(ForgeRegistries.ITEMS.getValue(id("dustroot")));
        player.setItemInHand(MAIN_HAND, root);
        use(test, player, center);
        test.assertTrue(root.isEmpty() && !test.getLevel().getBlockState(center).getValue(LIT), "First sample not stored");
        player.setItemInHand(MAIN_HAND, moss);
        use(test, player, center);
        use(test, player, center);
        test.assertTrue(moss.getCount() == 1 && player.getInventory().countItem(ForgeRegistries.ITEMS
                .getValue(id("dustroot_seeds"))) == 2, "Lab reissued seeds");
        journal(test, player, center, LAB, true);
        test.succeed();
    }

    private static Player surveyor(GameTestHelper test) {
        return new FakePlayer(test.getLevel(), new GameProfile(UUID.randomUUID(), "MoonSurveyor"));
    }

    private static void use(GameTestHelper test, Player player, BlockPos pos) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        test.getLevel().getBlockState(pos).use(test.getLevel(), player, MAIN_HAND, hit);
    }

    private static void journal(GameTestHelper test, Player player, BlockPos pos, String name, boolean expected) {
        ItemStack book = new ItemStack(Civilization.JOURNAL.get());
        ItemStack previous = player.getMainHandItem();
        player.setItemInHand(MAIN_HAND, book);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        book.getItem().onItemUseFirst(book, new UseOnContext(player, MAIN_HAND, hit));
        test.assertTrue(book.getOrCreateTagElement("PlanetaryFieldNotes").getBoolean(name) == expected, "Journal: " + name);
        player.setItemInHand(MAIN_HAND, previous);
    }
}
