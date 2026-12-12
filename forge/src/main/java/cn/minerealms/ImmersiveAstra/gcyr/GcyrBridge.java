package cn.minerealms.ImmersiveAstra.gcyr;

public final class GcyrBridge {
    public static final String MOD_ID = "gcyr";

    private static Boolean loaded;

    private GcyrBridge() {}

    public static boolean isLoaded() {
        if (loaded == null) loaded = detect();
        return loaded;
    }

    private static boolean detect() {
        try {
            var loading = net.minecraftforge.fml.loading.FMLLoader.getLoadingModList();
            if (loading != null && loading.getModFileById(MOD_ID) != null) return true;
        } catch (Throwable ignored) {
        }
        try {
            var mods = net.minecraftforge.fml.ModList.get();
            return mods != null && mods.isLoaded(MOD_ID);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
