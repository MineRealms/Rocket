package cn.minerealms.ImmersiveAstra.frontier.banking;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.tags.TagKey;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ExampleMod.MODID)
@PrefixGameTestTemplate(false)
public final class BankingTests {
    @GameTest(template = "drift_empty", batch = "interstellar_bank")
    public static void marketsOpenOneBankAndExchangeBothWays(GameTestHelper test) {
        var level = test.getLevel();
        var markets = TagKey.create(Registries.STRUCTURE, Banking.id("interstellar_markets"));
        test.assertTrue(level.registryAccess().registryOrThrow(Registries.STRUCTURE).getTag(markets)
                        .map(entries -> entries.size() == 4).orElse(false), "A natural bank venue is missing");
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
        var offers = bankers.get(0).getOffers();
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
}
