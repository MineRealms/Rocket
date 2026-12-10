package cn.minerealms.ImmersiveAstra.orbitalmagic.astral;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;

final class OrbitalSpectrumItem extends Item {
    OrbitalSpectrumItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.RARE));
    }

    static ItemStack capture(UUID observer, UUID station, String body, ResourceLocation focus, double seconds) {
        var sample = OrbitalAstral.SPECTRUM.get().getDefaultInstance();
        var data = sample.getOrCreateTag();
        data.putUUID("Observer", observer);
        data.putUUID("Station", station);
        data.putString("Body", body);
        data.putString("Focus", focus.toString());
        data.putDouble("ObservedSeconds", seconds);
        return sample;
    }

    static Component constellation(ResourceLocation focus) {
        return Component.translatable(focus.getNamespace() + ".constellation." + focus.getPath());
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flags) {
        var data = stack.getTag();
        var focus = data == null ? null : ResourceLocation.tryParse(data.getString("Focus"));
        if (focus == null) {
            tooltip.add(Component.translatable("immersiveastra.orbital.astral.blank").withStyle(ChatFormatting.GRAY));
            return;
        }
        var body = Component.translatable("immersiveastra.orbital.astral.body." + data.getString("Body"));
        tooltip.add(Component.translatable("immersiveastra.orbital.astral.spectrum", constellation(focus), body)
                .withStyle(ChatFormatting.GRAY));
    }
}
