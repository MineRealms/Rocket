package cn.minerealms.ImmersiveAstra.expedition;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("iacabin")
@PrefixGameTestTemplate(false)
public final class ExpeditionMenuGameTests {
    @GameTest(template = "shell", timeoutTicks = 100)
    public static void authorityAndSnapshot(GameTestHelper test) {
        var player = new FakePlayer(test.getLevel(), new GameProfile(UUID.randomUUID(), "ChartTest"));
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().setItem(0, new ItemStack(ExpeditionPlatform.item("orbital_atlas")));
        var menu = new ExpeditionMenu(7, player.getInventory());
        player.containerMenu = menu;
        test.assertTrue(menu.slots.isEmpty(), "Chart must not expose item slots");
        test.assertTrue(menu.stillValid(player), "Atlas grants chart access");
        menu.broadcastChanges();
        menu.broadcastChanges();
        test.assertTrue(menu.stillValid(player), "Identical snapshots must not expire access");
        test.assertTrue(!menu.clickMenuButton(player, -1) && !menu.clickMenuButton(player, 10000), "Unknown actions rejected");
        test.assertTrue(!menu.canAction(-1) && !menu.canAction(10000), "Unknown actions unavailable");
        test.assertTrue((menu.routeStatus(0) & ExpeditionMenu.NO_STATION) != 0, "Station access checked");
        test.assertTrue(!menu.clickMenuButton(player, 0), "Route cannot bypass absent station");
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ExpeditionMenu.write(buffer, player);
            var copy = ExpeditionMenu.read(8, player.getInventory(), buffer);
            for (int i = 0; i < ExpeditionMenu.ROUTES.size(); i++)
                test.assertTrue(copy.routeStatus(i) == menu.routeStatus(i), "Opening route snapshot " + i);
            test.assertTrue(copy.preview().getString().equals(menu.preview().getString()), "Shuttle quote survives the opening snapshot");
            test.assertTrue(buffer.readableBytes() == 0, "Opening snapshot consumes its complete payload");
        } finally { buffer.release(); }
        player.getInventory().clearContent();
        test.assertTrue(!menu.stillValid(player) && !menu.clickMenuButton(player, ExpeditionMenu.SCAN), "Removing atlas revokes authority");
        player.containerMenu = player.inventoryMenu;
        test.succeed();
    }
}
