package cn.minerealms.astracivilization.bandfolk;

import com.mojang.authlib.GameProfile;
import java.util.OptionalInt;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.neoforged.neoforge.common.util.FakePlayer;

/** Neo's ordinary fake player intentionally rejects all menus. */
final class MenuTestPlayer extends FakePlayer {
    private int nextMenu;

    MenuTestPlayer(ServerLevel level, GameProfile profile) {
        super(level, profile);
    }

    @Override public OptionalInt openMenu(@Nullable MenuProvider provider,
            @Nullable Consumer<RegistryFriendlyByteBuf> extraDataWriter) {
        if (provider == null) return OptionalInt.empty();
        closeContainer();
        int id = nextMenu = nextMenu % 100 + 1;
        var menu = provider.createMenu(id, getInventory(), this);
        if (menu == null) return OptionalInt.empty();
        containerMenu = menu;
        return OptionalInt.of(id);
    }
}
