package cn.minerealms.astracivilization.bandfolk;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.loading.FMLPaths;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class BandConfig {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static BandConfig current = new BandConfig();
    static final int MAX_HANDS = 200;
    static final int MAX_PLAYERS = 30;
    private int rosterLimitsVersion = 1;
    public int maxHands=MAX_HANDS, maxPlayerMembers=MAX_PLAYERS, maxMarks=12, dailyWage=1;
    public int pickupDelayTicks=20, haulBatch=8, patrolRadius=12, farmRadius=4, brainInterval=20;
    // Optional local OpenAI-compatible endpoint. No player text leaves the server host.
    public int errandModelPort = 0;
    // Opt-in compatibility for older worlds with autonomous settlement work and patrols.
    public boolean legacyVillageAutonomy = false;
    public String errandModel = "";
    public int wardDurationTicks=600, wardBreakDurationTicks=1200;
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
            JsonObject saved = JSON.fromJson(Files.readString(file), JsonObject.class);
            BandConfig config=JSON.fromJson(saved,BandConfig.class);
            if (config==null || config.hireCost==null) throw new IllegalArgumentException("Empty configuration");
            if (!saved.has("rosterLimitsVersion")) {
                if (config.maxHands == 8) config.maxHands = MAX_HANDS;
                if (config.maxPlayerMembers == 4) config.maxPlayerMembers = MAX_PLAYERS;
                saved.addProperty("maxHands", config.maxHands);
                saved.addProperty("maxPlayerMembers", config.maxPlayerMembers);
                saved.addProperty("rosterLimitsVersion", config.rosterLimitsVersion);
                Files.writeString(file, JSON.toJson(saved) + System.lineSeparator());
            }
            new BandConfig().hireCost.forEach(config.hireCost::putIfAbsent);
            if (config.hireCost.values().stream().anyMatch(v->v==null || v<0)
                    || config.maxHands<0 || config.maxPlayerMembers<0 || config.maxMarks<0
                    || config.dailyWage<0 || config.pickupDelayTicks<0 || config.haulBatch<1 || config.haulBatch>64
                    || config.patrolRadius<1 || config.farmRadius<0 || config.farmRadius>4 || config.brainInterval<1
                    || config.wardDurationTicks<1 || config.wardBreakDurationTicks<1)
                throw new IllegalArgumentException("Invalid Bandfolk setting");
            config.maxHands = Math.min(config.maxHands, MAX_HANDS);
            config.maxPlayerMembers = Math.min(config.maxPlayerMembers, MAX_PLAYERS);
            current=config;
        } catch (Exception e) {
            LogUtils.getLogger().warn("Could not read {}, using Bandfolk defaults",file,e);
            current=new BandConfig();
        }
    }

    private BandConfig() {}
}
