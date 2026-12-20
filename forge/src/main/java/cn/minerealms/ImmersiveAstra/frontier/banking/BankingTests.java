package cn.minerealms.ImmersiveAstra.frontier.banking;

import argent_matter.gcyr.common.data.tag.GCYRTags;
import cn.minerealms.ImmersiveAstra.IA;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class BankingTests {
    @GameTest(template = "drift_empty", batch = "interstellar_bank")
    public static void marketsOpenOneBankAndExchangeBothWays(GameTestHelper test) {
        var level = test.getLevel();
        var markets = TagKey.create(Registries.STRUCTURE, Banking.id("interstellar_markets"));
        var structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (var name : List.of("minecraft:village_plains", "immersiveastra:lunar_village",
                "immersiveastra:venus_underground_base", "immersiveastra:mars_city_redvault",
                "immersiveastra:mercury_sorting_yard", "immersiveastra:proxima_night_lodge")) {
            var key = ResourceKey.create(Registries.STRUCTURE, ResourceLocation.parse(name));
            test.assertTrue(structures.getHolder(key).map(holder -> holder.is(markets)).orElse(false),
                    "Missing bank venue: " + name);
        }
        var floor = test.absolutePos(new BlockPos(3, 2, 3));
        for (var pos : BlockPos.betweenClosed(floor.offset(-2, 0, -2), floor.offset(4, 0, 4)))
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        var visitor = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "BankVisitor"));
        visitor.setPos(Vec3.atBottomCenterOf(floor.above()));
        var bounds = new BoundingBox(floor.getX() - 2, floor.getY(), floor.getZ() - 2,
                floor.getX() + 4, floor.getY() + 4, floor.getZ() + 4);
        long site = ChunkPos.asLong(floor);
        test.assertTrue(Banking.openPost(level, visitor, site, bounds) && !Banking.openPost(level, visitor, site, bounds),
                "The market could not open one persistent bank post");
        var bankers = level.getEntities(Banking.BANKER.get(), new AABB(floor).inflate(8), banker -> true);
        test.assertTrue(bankers.size() == 1, "Expected a single physical banker in the market");
        var banker = bankers.get(0);
        test.assertTrue(banker.fireImmune() && !banker.canFreeze()
                        && banker.getType().is(GCYRTags.EntityTypes.IGNORE_TEMPERATURE),
                "The banker must resist fire, freezing and planetary temperature");
        var offers = banker.getOffers();
        test.assertTrue(offers.size() == 8, "The bank is missing a currency or a direction of exchange");
        for (var buy : offers) {
            if (!buy.getCostA().is(Items.EMERALD)) continue;
            var reverse = offers.stream().filter(sell -> sell.getCostA().is(buy.getResult().getItem())
                    && sell.getResult().is(Items.EMERALD)).findFirst().orElseThrow();
            test.assertTrue(buy.getCostA().getCount() * reverse.getCostA().getCount()
                    > buy.getResult().getCount() * reverse.getResult().getCount(), "The bank pays out arbitrage");
        }
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "interstellar_bank_home")
    public static void homeVisitUsesNearbySafeGroundAndDoesNotDuplicateBanker(GameTestHelper test) {
        var level = test.getLevel();
        var home = test.absolutePos(new BlockPos(2, 3, 2));
        var bankFloor = home.offset(6, -1, 0);
        level.setBlockAndUpdate(bankFloor, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(bankFloor.above(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(bankFloor.above(2), Blocks.AIR.defaultBlockState());
        test.assertTrue(!Banking.openHomePost(level, home), "The banker appeared on an isolated ledge");
        for (var floor : BlockPos.betweenClosed(home.offset(-1, -1, -3), home.offset(10, -1, 3)))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        test.assertTrue(Banking.openHomePost(level, home), "The banker could not find an accessible open area near home");
        test.assertTrue(!Banking.openHomePost(level, home.offset(1, 0, 0)),
                "A second house spawned a banker next to the first");
        var bankers = level.getEntities(Banking.BANKER.get(), new AABB(home).inflate(12), InterstellarBanker::isAlive);
        test.assertTrue(bankers.size() == 1 && bankers.get(0).blockPosition().distSqr(home) <= 100,
                "Expected one banker within ten blocks of the home");
        test.succeed();
    }
}
