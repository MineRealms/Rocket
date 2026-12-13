package cn.minerealms.ImmersiveAstra.mining;

import com.gregtechceu.gtceu.api.GTValues;
import net.minecraft.resources.ResourceLocation;

public final class MiningDeposits {
    private MiningDeposits() {}

    public static boolean isExpeditionSite(ResourceLocation dimension) {
        if (!dimension.getNamespace().equals("immersiveastra")) return false;
        return switch (dimension.getPath()) {
            case "asteroid_belt", "ceres", "jupiter_orbit", "io", "europa", "ganymede",
                 "saturn_rings", "enceladus", "titan", "pluto", "barnarda_c" -> true;
            default -> false;
        };
    }

    public static boolean isGasCollectionSite(ResourceLocation dimension) {
        return dimension.getNamespace().equals("immersiveastra") && dimension.getPath().equals("jupiter_orbit");
    }

    public static boolean isExpeditionDeposit(ResourceLocation dimension, ResourceLocation deposit) {
        return isExpeditionSite(dimension) && deposit != null && deposit.getNamespace().equals("immersiveastra")
                && deposit.getPath().startsWith("mining/");
    }

    public static int tier(ResourceLocation deposit) {
        if (deposit == null || !deposit.getNamespace().equals("immersiveastra")) return GTValues.EV;
        var path = deposit.getPath();
        if (path.startsWith("mining/iv/")) return GTValues.IV;
        if (path.startsWith("mining/luv/")) return GTValues.LuV;
        if (path.startsWith("mining/zpm/")) return GTValues.ZPM;
        if (path.startsWith("mining/uv/")) return GTValues.UV;
        return GTValues.EV;
    }
}
