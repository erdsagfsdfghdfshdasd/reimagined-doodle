package com.auctionsniper;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.slot.SlotActionType;

import java.time.LocalDate;
import java.util.*;
import java.util.regex.*;

public class Sniper {
    enum State { IDLE, WAIT_AH, WAIT_CONFIRM, RELIST }

    static class Listing {
        int slot; ItemStack stack; String id, key, name, seller; long unitPrice, total;
    }

    static class Cand {
        Listing l; Config.Target target; long expected, profit; double roi;
    }

    State state = State.IDLE;
    long stateAt, nextScan, relistAt;
    final Random rnd = new Random();
    Cand pending;

    public final Market market = new Market();
    public final Deque<String> recent = new ArrayDeque<>();
    public String liveTarget = "-";
    public long estProfit, dailySpent;
    public int snipes, sold, activeListings;
    String day = LocalDate.now().toString();

    Config cfg() { return AuctionSniperMod.cfg; }

    void schedule(long now) { nextScan = now + cfg().scanIntervalMs + rnd.nextInt(Math.max(1, cfg().jitterMs + 1)); }

    public void tick(MinecraftClient mc) {
        Config cfg = cfg();
        if (!cfg.enabled || mc.player == null || mc.interactionManager == null) return;
        long now = System.currentTimeMillis();
        String today = LocalDate.now().toString();
        if (!today.equals(day)) { day = today; dailySpent = 0; }

        switch (state) {
            case IDLE -> {
                if (now < nextScan) return;
                if (mc.currentScreen != null && !(mc.currentScreen instanceof GenericContainerScreen)) return;
                mc.player.networkHandler.sendChatCommand(nextSearch());
                state = State.WAIT_AH; stateAt = now;
            }
            case WAIT_AH -> {
                if (mc.currentScreen instanceof GenericContainerScreen s && !isConfirm(s)) {
                    GenericContainerScreenHandler h = s.getScreenHandler();
                    if (!hasItems(h)) { if (now - stateAt > 3000) { reset(mc, now); } return; }
                    Cand c = scan(h);
                    if (c != null) {
                        pending = c;
                        liveTarget = c.l.name + " @ " + Util.fmt(c.l.total);
                        mc.interactionManager.clickSlot(h.syncId, c.l.slot, 0, SlotActionType.PICKUP, mc.player);
                        state = State.WAIT_CONFIRM; stateAt = now;
                    } else {
                        reset(mc, now);
                    }
                } else if (now - stateAt > 3000) {
                    reset(mc, now);
                }
            }
            case WAIT_CONFIRM -> {
                if (cfg.externalAutoConfirm) {
                    if (!(mc.currentScreen instanceof GenericContainerScreen) && now - stateAt > 150) onBought(now);
                    else if (now - stateAt > 2500) reset(mc, now);
                    return;
                }
                if (mc.currentScreen instanceof GenericContainerScreen s && isConfirm(s)) {
                    if (now - stateAt < cfg.confirmDelayMs) return;
                    GenericContainerScreenHandler h = s.getScreenHandler();
                    int slot = findConfirm(h);
                    if (slot >= 0) {
                        mc.interactionManager.clickSlot(h.syncId, slot, 0, SlotActionType.PICKUP, mc.player);
                        onBought(now);
                    } else { reset(mc, now); }
                } else if (now - stateAt > 2000) {
                    reset(mc, now);
                }
            }
            case RELIST -> {
                if (now >= relistAt) { relist(mc); state = State.IDLE; schedule(now); }
            }
        }
    }

    int targetIdx = 0;

    /** Round-robin through whitelist targets: "/ah elytra", "/ah mace", ... */
    String nextSearch() {
        var ts = cfg().targets;
        if (ts.isEmpty()) return "ah";
        Config.Target t = ts.get(targetIdx++ % ts.size());
        String name = t.item.substring(t.item.indexOf(':') + 1).replace('_', ' ');
        return cfg().searchCommand.replace("{item}", name);
    }

    void reset(MinecraftClient mc, long now) {
        if (mc.currentScreen instanceof GenericContainerScreen) mc.player.closeHandledScreen();
        pending = null; state = State.IDLE; schedule(now);
    }

    boolean isConfirm(GenericContainerScreen s) {
        return Pattern.compile(cfg().confirmTitle).matcher(s.getTitle().getString()).find();
    }

    boolean hasItems(GenericContainerScreenHandler h) {
        int n = Math.min(h.getRows() * 9, cfg().listingSlots);
        for (int i = 0; i < n; i++) if (!h.getSlot(i).getStack().isEmpty()) return true;
        return false;
    }

    int findConfirm(GenericContainerScreenHandler h) {
        int n = h.getRows() * 9;
        for (int i = 0; i < n; i++) {
            ItemStack st = h.getSlot(i).getStack();
            if (!st.isEmpty() && Util.itemId(st).equals(cfg().confirmItem)) return i;
        }
        return -1;
    }

    // ---------- scanning ----------

    Long parsePrice(ItemStack st) {
        Pattern p = Pattern.compile(cfg().pricePattern);
        for (String line : Util.lore(st)) {
            Matcher m = p.matcher(line);
            if (m.find()) {
                long v = Util.parseAmount(m.group(1) + (m.groupCount() >= 2 && m.group(2) != null ? m.group(2) : ""));
                if (v > 0) return v;
            }
        }
        return null;
    }

    String parseSeller(ItemStack st) {
        Pattern p = Pattern.compile(cfg().sellerPattern);
        for (String line : Util.lore(st)) {
            Matcher m = p.matcher(line);
            if (m.find()) return m.group(1);
        }
        return null;
    }

    Cand scan(GenericContainerScreenHandler h) {
        Config cfg = cfg();
        Map<String, List<Listing>> byKey = new HashMap<>();
        int n = Math.min(h.getRows() * 9, cfg.listingSlots);
        for (int i = 0; i < n; i++) {
            ItemStack st = h.getSlot(i).getStack();
            if (st.isEmpty()) continue;
            Long price = parsePrice(st);
            if (price == null) continue;
            Listing l = new Listing();
            l.slot = i; l.stack = st; l.id = Util.itemId(st); l.key = Util.keyOf(st);
            l.name = st.getName().getString(); l.seller = parseSeller(st);
            l.total = price; l.unitPrice = price / Math.max(1, st.getCount());
            byKey.computeIfAbsent(l.key, k -> new ArrayList<>()).add(l);
        }

        // record page floors for analytics
        for (var e : byKey.entrySet())
            market.observe(e.getKey(), e.getValue().stream().mapToLong(x -> x.unitPrice).min().orElse(0));

        Cand best = null;
        for (var e : byKey.entrySet()) {
            List<Listing> list = e.getValue();
            list.sort(Comparator.comparingLong(x -> x.unitPrice));
            for (int idx = 0; idx < list.size(); idx++) {
                Listing l = list.get(idx);
                Cand c = evaluate(l, list, idx);
                if (c != null && (best == null || c.profit > best.profit)) best = c;
            }
        }
        return best;
    }

    Cand evaluate(Listing l, List<Listing> sorted, int idx) {
        Config cfg = cfg();
        Config.Target t = cfg.target(l.id);
        if (t == null) return null;
        if (t.buyCap > 0 && t.bought >= t.buyCap) return null;
        if (t.maxPrice > 0 && l.total > t.maxPrice) return null;
        if (l.total > cfg.maxSpend) return null;
        if (dailySpent + l.total > cfg.dailyCap) return null;

        // enchant / durability rules
        Map<String, Integer> have = Util.enchants(l.stack);
        for (var req : t.minEnchants.entrySet())
            if (have.getOrDefault(req.getKey(), 0) < req.getValue()) return null;
        if (Util.durabilityPct(l.stack) < t.minDurabilityPct) return null;

        // anti-bait: scam names, blacklisted sellers
        var custom = l.stack.get(DataComponentTypes.CUSTOM_NAME);
        if (custom != null) {
            String cn = custom.getString();
            for (String rx : cfg.nameBlacklistRegex) if (Pattern.compile(rx).matcher(cn).find()) return null;
        }
        if (l.seller != null) for (String s : cfg.blacklistSellers) if (s.equalsIgnoreCase(l.seller)) return null;

        // price check: compare against next-cheapest other listing and 24h average
        double ref = -1;
        long other = -1;
        for (int j = 0; j < sorted.size(); j++) if (j != idx) { other = sorted.get(j).unitPrice; break; }
        if (other > 0) ref = other;
        double avg = market.avg(l.key);
        boolean haveAvg = market.count(l.key) >= cfg.minSamples && avg > 0;
        if (haveAvg) {
            ref = ref > 0 ? Math.min(ref, avg) : avg;
            if (l.unitPrice < avg * cfg.baitBelowPct / 100.0) return null; // too good to be true
        }
        if (ref <= 0) return null;

        long expected = (long) (ref * (1 - cfg.sellFeePct / 100.0)) * Math.max(1, l.stack.getCount());
        long profit = expected - l.total;
        double roi = 100.0 * profit / Math.max(1, l.total);
        if (profit < cfg.minProfit || roi < cfg.minRoi) return null;

        Cand c = new Cand();
        c.l = l; c.target = t; c.expected = expected; c.profit = profit; c.roi = roi;
        return c;
    }

    // ---------- buying / flipping ----------

    void onBought(long now) {
        Cand c = pending;
        if (c == null) return;
        dailySpent += c.l.total;
        c.target.bought++;
        snipes++;
        estProfit += c.profit;
        String line = c.l.name + " " + Util.fmt(c.l.total) + " (+" + Util.fmt(c.profit) + ", " + String.format("%.0f", c.roi) + "%)";
        recent.addFirst(line);
        while (recent.size() > 5) recent.removeLast();
        Webhook.send("Sniped " + line);
        relistAt = now + 1200;
        state = State.RELIST;
    }

    void relist(MinecraftClient mc) {
        Config cfg = cfg();
        Cand c = pending;
        pending = null;
        if (c == null || !cfg.autoRelist || activeListings >= cfg.maxActiveListings || mc.player == null) return;

        var handler = mc.player.playerScreenHandler;
        int found = -1;
        for (int i = 9; i <= 44; i++) {
            ItemStack st = handler.getSlot(i).getStack();
            if (!st.isEmpty() && Util.keyOf(st).equals(c.l.key)) { found = i; break; }
        }
        if (found < 0) return;

        long price;
        if (cfg.useFixedUndercut) price = Math.max(c.expected - cfg.relistUndercut, c.l.total + 1);
        else price = (long) (c.l.total * (1 + cfg.relistMarginPct / 100.0));
        price = Math.max(price, c.l.total + 1);

        int sel = mc.player.getInventory().getSelectedSlot();
        if (found >= 36) {
            mc.player.getInventory().setSelectedSlot(found - 36);
        } else {
            mc.interactionManager.clickSlot(handler.syncId, found, sel, SlotActionType.SWAP, mc.player);
        }
        mc.player.networkHandler.sendChatCommand("ah list " + price);
        activeListings++;
        Webhook.send("Relisted " + c.l.name + " for " + Util.fmt(price));
    }

    public void onChat(String msg) {
        if (!cfg().enabled) return;
        if (Pattern.compile(cfg().soldPattern).matcher(msg).find() && activeListings > 0) {
            activeListings--; sold++;
            Webhook.send("Sale: " + msg);
        }
    }
}
