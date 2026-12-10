package cn.minerealms.ImmersiveAstra.bandfolk;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.loading.FMLPaths;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class BandConfig {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static BandConfig current = new BandConfig();
    public int maxHands=8, maxPlayerMembers=4, maxMarks=12, wandererCap=12, dailyWage=1;
    public int pickupDelayTicks=20, haulBatch=8, patrolRadius=12, farmRadius=4, brainInterval=20;
    public int wardDurationTicks=600, wardBreakDurationTicks=1200, spawnWeight=4;
    public boolean wardCreative=true, wardenAngersOnHopper=false, acceptUnknownContainers=false, debugHaul=false;
    public Map<String,Integer> hireCost=new HashMap<>(Map.of("trader",8,"farmhand",5,"hauler",5,"warden",10));

    public static BandConfig get() { return current; }
    public int hirePrice(BandData.Profession profession) { return hireCost.get(profession.name().toLowerCase(Locale.ROOT)); }
    public static void load() {
        var file=FMLPaths.CONFIGDIR.get().resolve("bandfolk.json");
        try {
            if (!Files.exists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, JSON.toJson(new BandConfig()) + System.lineSeparator());
            }
            BandConfig config=JSON.fromJson(Files.readString(file),BandConfig.class);
            if (config==null || config.hireCost==null) throw new IllegalArgumentException("Empty configuration");
            new BandConfig().hireCost.forEach(config.hireCost::putIfAbsent);
            if (config.hireCost.values().stream().anyMatch(v->v==null || v<0)
                    || config.maxHands<0 || config.maxPlayerMembers<0 || config.maxMarks<0 || config.wandererCap<0
                    || config.dailyWage<0 || config.pickupDelayTicks<0 || config.haulBatch<1 || config.haulBatch>64
                    || config.patrolRadius<1 || config.farmRadius<0 || config.farmRadius>4 || config.brainInterval<1
                    || config.wardDurationTicks<1 || config.wardBreakDurationTicks<1 || config.spawnWeight<0)
                throw new IllegalArgumentException("Invalid Bandfolk setting");
            current=config;
        } catch (Exception e) {
            LogUtils.getLogger().warn("Could not read {}, using Bandfolk defaults",file,e);
            current=new BandConfig();
        }
    }

    private BandConfig() {}
}
