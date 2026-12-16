package com.auctionsniper;

import com.google.gson.*;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.*;
import java.util.*;

public class Config {
    public static class Target {
        public String item = "minecraft:elytra";
        public long maxPrice = 0;            // 0 = no per-item cap
        public int minDurabilityPct = 0;
        public Map<String, Integer> minEnchants = new HashMap<>(); // e.g. unbreaking:3, mending:1
        public int buyCap = 0;               // per session, 0 = unlimited
        public transient int bought = 0;
    }

    public boolean enabled = false;

    // profit filters
    public long minProfit = 1000;
    public double minRoi = 10;
    public long maxSpend = 1_000_000_000L;
    public long dailyCap = 10_000_000_000L;
    public double sellFeePct = 0;

    // timings (client acts on ticks, so effective resolution is ~50 ms)
    public int scanIntervalMs = 300;
    public int confirmDelayMs = 0;
    public int jitterMs = 20;

    // price check
    public int minSamples = 3;
    public double baitBelowPct = 15;         // listing under this % of average = suspicious

    // anti-bait
    public List<String> blacklistSellers = new ArrayList<>();
    public List<String> nameBlacklistRegex = new ArrayList<>(List.of("(?i)free|gift|giveaway|\\.gg|discord|vote"));

    // flipper
    public boolean autoRelist = true;
    public double relistMarginPct = 12;
    public long relistUndercut = 0;
    public boolean useFixedUndercut = false;
    public int maxActiveListings = 5;

    // server-specific parsing, adjust to the server's /ah lore format
    public String pricePattern = "(?i)\\$\\s*([0-9][0-9,]*\\.?[0-9]*)\\s*([kmb])?";
    public String sellerPattern = "(?i)seller:?\\s*(\\w{3,16})";
    public String soldPattern = "(?i)\\bsold\\b";
    public boolean externalAutoConfirm = true; // another mod/server confirms for us; we just wait for the screen to close
    public String confirmTitle = "(?i)confirm";
    public String searchCommand = "ah {item}"; // {item} = target item name, e.g. "ah elytra"
    public int listingSlots = 45;      // /ah: slots 0-44 are listings, 45-53 are the control row
    public int nextPageSlot = 53;      // arrow in the control row
    public String confirmItem = "minecraft:lime_stained_glass_pane";

    public String webhook = "";

    // hud
    public int hudX = 6, hudY = 6;
    public float hudScale = 1f, hudOpacity = 0.55f;

    public List<Target> targets = new ArrayList<>();

    static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    static Path path() { return FabricLoader.getInstance().getConfigDir().resolve("auctionsniper.json"); }

    public static Config load() {
        try {
            if (Files.exists(path())) {
                Config c = GSON.fromJson(Files.readString(path()), Config.class);
                if (c != null) return c;
            }
        } catch (Exception e) { e.printStackTrace(); }
        Config c = new Config();
        c.save();
        return c;
    }

    public void save() {
        try { Files.writeString(path(), GSON.toJson(this)); } catch (Exception e) { e.printStackTrace(); }
    }

    public void bestSettings() {
        minProfit = 5000; minRoi = 8; maxSpend = 1_000_000_000L;
        scanIntervalMs = 300; jitterMs = 25; confirmDelayMs = 0;
        baitBelowPct = 20; minSamples = 3;
        relistMarginPct = 12; maxActiveListings = 5; autoRelist = true;
    }

    public Target target(String id) {
        for (Target t : targets) if (t.item.equals(id)) return t;
        return null;
    }
}
