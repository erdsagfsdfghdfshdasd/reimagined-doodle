package com.auctionsniper;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.text.Text;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

public class Commands {
    static void msg(CommandContext<FabricClientCommandSource> c, String s) {
        c.getSource().sendFeedback(Text.literal("[Sniper] " + s));
    }

    static String id(String s) { return s.contains(":") ? s : "minecraft:" + s.toLowerCase(); }

    static Config.Target tgt(String item) {
        Config cfg = AuctionSniperMod.cfg;
        Config.Target t = cfg.target(id(item));
        if (t == null) { t = new Config.Target(); t.item = id(item); cfg.targets.add(t); }
        return t;
    }

    public static void register(CommandDispatcher<FabricClientCommandSource> d) {
        var root = literal("snipe");

        root.then(literal("on").executes(c -> { AuctionSniperMod.cfg.enabled = true; AuctionSniperMod.cfg.save(); msg(c, "ON"); return 1; }));
        root.then(literal("off").executes(c -> { AuctionSniperMod.cfg.enabled = false; AuctionSniperMod.cfg.save(); msg(c, "OFF"); return 1; }));

        root.then(literal("status").executes(c -> {
            Config g = AuctionSniperMod.cfg; Sniper s = AuctionSniperMod.sniper;
            msg(c, (g.enabled ? "ON" : "OFF") + " | targets " + g.targets.size() + " | snipes " + s.snipes
                    + " | est profit " + Util.fmt(s.estProfit) + " | spent today " + Util.fmt(s.dailySpent));
            return 1;
        }));

        root.then(literal("bestsettings").executes(c -> { AuctionSniperMod.cfg.bestSettings(); AuctionSniperMod.cfg.save(); msg(c, "Best settings applied"); return 1; }));

        root.then(literal("hud")
            .then(literal("on").executes(c -> { AuctionSniperMod.cfg.hudVisible = true; AuctionSniperMod.cfg.save(); msg(c, "HUD shown"); return 1; }))
            .then(literal("off").executes(c -> { AuctionSniperMod.cfg.hudVisible = false; AuctionSniperMod.cfg.save(); msg(c, "HUD hidden (sniper keeps running)"); return 1; }))
            .then(literal("toggle").executes(c -> { AuctionSniperMod.cfg.hudVisible = !AuctionSniperMod.cfg.hudVisible; AuctionSniperMod.cfg.save(); msg(c, AuctionSniperMod.cfg.hudVisible ? "HUD shown" : "HUD hidden"); return 1; }))
            .then(argument("x", IntegerArgumentType.integer(0))
            .then(argument("y", IntegerArgumentType.integer(0))
            .then(argument("scale", FloatArgumentType.floatArg(0.5f, 3f))
            .then(argument("opacity", FloatArgumentType.floatArg(0f, 1f)).executes(c -> {
                Config g = AuctionSniperMod.cfg;
                g.hudX = IntegerArgumentType.getInteger(c, "x"); g.hudY = IntegerArgumentType.getInteger(c, "y");
                g.hudScale = FloatArgumentType.getFloat(c, "scale"); g.hudOpacity = FloatArgumentType.getFloat(c, "opacity");
                g.save(); msg(c, "HUD updated"); return 1;
            }))))));

        root.then(literal("add").then(argument("item", StringArgumentType.word())
            .executes(c -> { tgt(StringArgumentType.getString(c, "item")); AuctionSniperMod.cfg.save(); msg(c, "Target added"); return 1; })
            .then(argument("maxprice", StringArgumentType.word()).executes(c -> {
                Config.Target t = tgt(StringArgumentType.getString(c, "item"));
                t.maxPrice = Math.max(0, Util.parseAmount(StringArgumentType.getString(c, "maxprice")));
                AuctionSniperMod.cfg.save(); msg(c, "Target added, max " + Util.fmt(t.maxPrice)); return 1;
            }))));

        root.then(literal("remove").then(argument("item", StringArgumentType.word()).executes(c -> {
            AuctionSniperMod.cfg.targets.removeIf(t -> t.item.equals(id(StringArgumentType.getString(c, "item"))));
            AuctionSniperMod.cfg.save(); msg(c, "Removed"); return 1;
        })));

        root.then(literal("list").executes(c -> {
            for (Config.Target t : AuctionSniperMod.cfg.targets)
                msg(c, t.item + " max=" + Util.fmt(t.maxPrice) + " dur>=" + t.minDurabilityPct + "% ench=" + t.minEnchants + " cap=" + t.buyCap);
            if (AuctionSniperMod.cfg.targets.isEmpty()) msg(c, "No targets. Use /snipe add <item> [maxprice]");
            return 1;
        }));

        root.then(literal("enchant").then(argument("item", StringArgumentType.word())
            .then(argument("name", StringArgumentType.word())
            .then(argument("level", IntegerArgumentType.integer(1, 10)).executes(c -> {
                Config.Target t = tgt(StringArgumentType.getString(c, "item"));
                t.minEnchants.put(StringArgumentType.getString(c, "name").toLowerCase(), IntegerArgumentType.getInteger(c, "level"));
                AuctionSniperMod.cfg.save(); msg(c, "Rule set"); return 1;
            })))));

        root.then(literal("durability").then(argument("item", StringArgumentType.word())
            .then(argument("pct", IntegerArgumentType.integer(0, 100)).executes(c -> {
                tgt(StringArgumentType.getString(c, "item")).minDurabilityPct = IntegerArgumentType.getInteger(c, "pct");
                AuctionSniperMod.cfg.save(); msg(c, "Rule set"); return 1;
            }))));

        root.then(literal("cap").then(argument("item", StringArgumentType.word())
            .then(argument("n", IntegerArgumentType.integer(0)).executes(c -> {
                tgt(StringArgumentType.getString(c, "item")).buyCap = IntegerArgumentType.getInteger(c, "n");
                AuctionSniperMod.cfg.save(); msg(c, "Buy cap set"); return 1;
            }))));

        root.then(literal("minprofit").then(argument("v", StringArgumentType.word()).executes(c -> {
            AuctionSniperMod.cfg.minProfit = Util.parseAmount(StringArgumentType.getString(c, "v")); AuctionSniperMod.cfg.save(); msg(c, "Saved"); return 1; })));
        root.then(literal("maxspend").then(argument("v", StringArgumentType.word()).executes(c -> {
            AuctionSniperMod.cfg.maxSpend = Util.parseAmount(StringArgumentType.getString(c, "v")); AuctionSniperMod.cfg.save(); msg(c, "Saved"); return 1; })));
        root.then(literal("dailycap").then(argument("v", StringArgumentType.word()).executes(c -> {
            AuctionSniperMod.cfg.dailyCap = Util.parseAmount(StringArgumentType.getString(c, "v")); AuctionSniperMod.cfg.save(); msg(c, "Saved"); return 1; })));
        root.then(literal("minroi").then(argument("pct", DoubleArgumentType.doubleArg(0)).executes(c -> {
            AuctionSniperMod.cfg.minRoi = DoubleArgumentType.getDouble(c, "pct"); AuctionSniperMod.cfg.save(); msg(c, "Saved"); return 1; })));
        root.then(literal("delay").then(argument("scanMs", IntegerArgumentType.integer(50))
            .then(argument("confirmMs", IntegerArgumentType.integer(0))
            .then(argument("jitterMs", IntegerArgumentType.integer(0)).executes(c -> {
                Config g = AuctionSniperMod.cfg;
                g.scanIntervalMs = IntegerArgumentType.getInteger(c, "scanMs");
                g.confirmDelayMs = IntegerArgumentType.getInteger(c, "confirmMs");
                g.jitterMs = IntegerArgumentType.getInteger(c, "jitterMs");
                g.save(); msg(c, "Delays saved"); return 1;
            })))));

        root.then(literal("relist").then(argument("on", BoolArgumentType.bool()).executes(c -> {
            AuctionSniperMod.cfg.autoRelist = BoolArgumentType.getBool(c, "on"); AuctionSniperMod.cfg.save(); msg(c, "Saved"); return 1; })));
        root.then(literal("autoconfirm").then(argument("on", BoolArgumentType.bool()).executes(c -> {
            AuctionSniperMod.cfg.externalAutoConfirm = BoolArgumentType.getBool(c, "on"); AuctionSniperMod.cfg.save(); msg(c, "Saved"); return 1; })));
        root.then(literal("live").then(argument("ms", IntegerArgumentType.integer(0, 120000)).executes(c -> {
            AuctionSniperMod.cfg.liveHoldMs = IntegerArgumentType.getInteger(c, "ms"); AuctionSniperMod.cfg.save(); msg(c, "Live hold saved (0 = off)"); return 1; })));
        root.then(literal("pageflip").then(argument("on", BoolArgumentType.bool()).executes(c -> {
            AuctionSniperMod.cfg.pageFlip = BoolArgumentType.getBool(c, "on"); AuctionSniperMod.cfg.save(); msg(c, AuctionSniperMod.cfg.pageFlip ? "Page-flip refresh ON" : "Page-flip refresh OFF"); return 1; })));
        root.then(literal("prevslot").then(argument("slot", IntegerArgumentType.integer(0, 53)).executes(c -> {
            AuctionSniperMod.cfg.prevPageSlot = IntegerArgumentType.getInteger(c, "slot"); AuctionSniperMod.cfg.save(); msg(c, "Previous-page slot saved"); return 1; })));
        root.then(literal("refreshes").then(argument("n", IntegerArgumentType.integer(1, 500)).executes(c -> {
            AuctionSniperMod.cfg.refreshesPerSearch = IntegerArgumentType.getInteger(c, "n"); AuctionSniperMod.cfg.save(); msg(c, "Refreshes per search saved"); return 1; })));
        root.then(literal("refreshslot").then(argument("slot", IntegerArgumentType.integer(-1, 53)).executes(c -> {
            AuctionSniperMod.cfg.refreshSlot = IntegerArgumentType.getInteger(c, "slot"); AuctionSniperMod.cfg.save(); msg(c, "Refresh slot saved (-1 = off)"); return 1; })));
        root.then(literal("cmdgap").then(argument("gapMs", IntegerArgumentType.integer(500))
            .then(argument("perMinute", IntegerArgumentType.integer(1, 120)).executes(c -> {
                AuctionSniperMod.cfg.minCommandGapMs = IntegerArgumentType.getInteger(c, "gapMs");
                AuctionSniperMod.cfg.maxCommandsPerMinute = IntegerArgumentType.getInteger(c, "perMinute");
                AuctionSniperMod.cfg.save(); msg(c, "Command limits saved"); return 1;
            }))));
        root.then(literal("relistaverage").executes(c -> {
            AuctionSniperMod.cfg.relistMode = "average"; AuctionSniperMod.cfg.save(); msg(c, "Relisting at average price plus sell tax"); return 1; }));
        root.then(literal("tax").then(argument("pct", DoubleArgumentType.doubleArg(0, 50)).executes(c -> {
            AuctionSniperMod.cfg.sellFeePct = DoubleArgumentType.getDouble(c, "pct"); AuctionSniperMod.cfg.save(); msg(c, "Sell tax saved"); return 1; })));
        root.then(literal("silent").then(argument("on", BoolArgumentType.bool()).executes(c -> {
            AuctionSniperMod.cfg.silentMode = BoolArgumentType.getBool(c, "on"); AuctionSniperMod.cfg.save(); msg(c, AuctionSniperMod.cfg.silentMode ? "Silent mode ON (no window shown)" : "Silent mode OFF (window opens)"); return 1; })));
        root.then(literal("relistslot").then(argument("n", IntegerArgumentType.integer(0, 9)).executes(c -> {
            int n = IntegerArgumentType.getInteger(c, "n");
            AuctionSniperMod.cfg.relistHotbarSlot = n - 1; AuctionSniperMod.cfg.save(); msg(c, n == 0 ? "Relist uses your selected slot" : "Relist uses hotbar slot " + n + " (keep it empty)"); return 1; })));
        root.then(literal("margin").then(argument("pct", DoubleArgumentType.doubleArg(0)).executes(c -> {
            AuctionSniperMod.cfg.relistMarginPct = DoubleArgumentType.getDouble(c, "pct"); AuctionSniperMod.cfg.useFixedUndercut = false; AuctionSniperMod.cfg.relistMode = "margin"; AuctionSniperMod.cfg.save(); msg(c, "Margin set"); return 1; })));
        root.then(literal("undercut").then(argument("v", StringArgumentType.word()).executes(c -> {
            AuctionSniperMod.cfg.relistUndercut = Util.parseAmount(StringArgumentType.getString(c, "v")); AuctionSniperMod.cfg.useFixedUndercut = true; AuctionSniperMod.cfg.relistMode = "undercut"; AuctionSniperMod.cfg.save(); msg(c, "Undercut set"); return 1; })));
        root.then(literal("maxlistings").then(argument("n", IntegerArgumentType.integer(1, 50)).executes(c -> {
            AuctionSniperMod.cfg.maxActiveListings = IntegerArgumentType.getInteger(c, "n"); AuctionSniperMod.cfg.save(); msg(c, "Saved"); return 1; })));

        root.then(literal("blacklist").then(argument("seller", StringArgumentType.word()).executes(c -> {
            AuctionSniperMod.cfg.blacklistSellers.add(StringArgumentType.getString(c, "seller")); AuctionSniperMod.cfg.save(); msg(c, "Seller blacklisted"); return 1; })));

        root.then(literal("webhook").then(argument("url", StringArgumentType.greedyString()).executes(c -> {
            AuctionSniperMod.cfg.webhook = StringArgumentType.getString(c, "url"); AuctionSniperMod.cfg.save(); msg(c, "Webhook saved"); return 1; })));

        root.then(literal("stats").executes(c -> {
            Market m = AuctionSniperMod.sniper.market;
            int n = 0;
            for (String k : m.keys()) {
                if (n++ >= 10) break;
                msg(c, k + " floor24h=" + Util.fmt(m.min(k)) + " avg=" + Util.fmt((long) m.avg(k)) + " peak=" + Util.fmt(m.peak(k)));
            }
            if (n == 0) msg(c, "No samples yet. Turn the sniper on first.");
            return 1;
        }));

        d.register(root);
    }
}
