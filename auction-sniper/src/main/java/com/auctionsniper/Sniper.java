package com.auctionsniper;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.text.Text;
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
        Listing l; Config.Target target; long expected, profit; double roi, ref;
    }

    State state = State.IDLE;
    long stateAt, nextScan, relistAt;
    final Random rnd = new Random();
    Cand pending;

    public final Market market = new Market();
    public final Deque<String> recent = new ArrayDeque<>();
    public String liveTarget = "-";
    public long estProfit, dailySpent, sessionSpent;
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
                if (!allowCommand(now)) return;
                mc.player.networkHandler.sendChatCommand(nextSearch());
                noteCommand(now);
                refreshCount = 0; refreshWaitUntil = 0; openedAt = now; onPage2 = false;
                state = State.WAIT_AH; stateAt = now;
            }
            case WAIT_AH -> {
                GenericContainerScreenHandler h = handler(mc);
                if (h != null && !isConfirmTitle(titleOf(mc))) {
                    if (!hasItems(h)) { if (now - stateAt > 3000) { reset(mc, now); } return; }
                    if (now < refreshWaitUntil) return;
                    Cand c = scan(h);
                    if (c != null) {
                        pending = c;
                        liveTarget = c.l.name + " @ " + Util.fmt(c.l.total);
                        mc.interactionManager.clickSlot(h.syncId, c.l.slot, 0, SlotActionType.PICKUP, mc.player);
                        sawConfirm = false; state = State.WAIT_CONFIRM; stateAt = now;
                    } else if ((cfg.refreshSlot >= 0 || cfg.pageFlip) && refreshCount < cfg.refreshesPerSearch) {
                        int slot = cfg.pageFlip ? (onPage2 ? cfg.prevPageSlot : cfg.nextPageSlot) : cfg.refreshSlot;
                        if (cfg.pageFlip) onPage2 = !onPage2;
                        mc.interactionManager.clickSlot(h.syncId, slot, 0, SlotActionType.PICKUP, mc.player);
                        refreshCount++;
                        refreshWaitUntil = now + cfg.scanIntervalMs + rnd.nextInt(Math.max(1, cfg.jitterMs + 1));
                        stateAt = now;
                    } else if (cfg.liveHoldMs > 0 && now - openedAt < cfg.liveHoldMs) {
                        refreshWaitUntil = now + cfg.scanIntervalMs + rnd.nextInt(Math.max(1, cfg.jitterMs + 1));
                        stateAt = now;
                    } else {
                        reset(mc, now);
                    }
                } else if (now - stateAt > 3000) {
                    reset(mc, now);
                }
            }
            case WAIT_CONFIRM -> {
                if (cfg.externalAutoConfirm) {
                    if (mc.currentScreen instanceof GenericContainerScreen) sawConfirm = true;
                    else if (sawConfirm && now - stateAt > 150) { onBought(now); return; }
                    if (now - stateAt > 2500) reset(mc, now);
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

    long openedAt;
    boolean sawConfirm;
    boolean onPage2;
    public String silentTitle = "";

    /** Called from the mixin: swallow the next container window only while we are waiting for our own /ah. */
    public boolean shouldIntercept(MinecraftClient mc) {
        return cfg().silentMode && cfg().enabled && state == State.WAIT_AH && mc.currentScreen == null;
    }

    GenericContainerScreenHandler handler(MinecraftClient mc) {
        if (mc.currentScreen instanceof GenericContainerScreen s) return s.getScreenHandler();
        if (mc.currentScreen == null && mc.player != null && mc.player.currentScreenHandler instanceof GenericContainerScreenHandler h) return h;
        return null;
    }

    String titleOf(MinecraftClient mc) {
        return mc.currentScreen instanceof GenericContainerScreen s ? s.getTitle().getString() : silentTitle;
    }

    boolean isConfirmTitle(String t) { return Pattern.compile(cfg().confirmTitle).matcher(t).find(); }

    int refreshCount;
    long refreshWaitUntil, lastCmd, pauseUntil, gapExtra;
    final Deque<Long> cmdTimes = new ArrayDeque<>();

    boolean allowCommand(long now) {
        if (now < pauseUntil) return false;
        if (now - lastCmd < cfg().minCommandGapMs + gapExtra) return false;
        while (!cmdTimes.isEmpty() && now - cmdTimes.peekFirst() > 60000) cmdTimes.pollFirst();
        return cmdTimes.size() < cfg().maxCommandsPerMinute;
    }

    void noteCommand(long now) {
        lastCmd = now; cmdTimes.addLast(now); gapExtra = rnd.nextInt(600);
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
        if (handler(mc) != null) mc.player.closeHandledScreen();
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
        c.l = l; c.target = t; c.ref = ref; c.expected = expected; c.profit = profit; c.roi = roi;
        return c;
    }

    // ---------- buying / flipping ----------

    void onBought(long now) {
        Cand c = pending;
        if (c == null) return;
        dailySpent += c.l.total;
        sessionSpent += c.l.total;
        c.target.bought++;
        snipes++;
        estProfit += c.profit;
        String line = c.l.name + " " + Util.fmt(c.l.total) + " (+" + Util.fmt(c.profit) + ", " + String.format("%.0f", c.roi) + "%)";
        recent.addFirst(line);
        while (recent.size() > 5) recent.removeLast();
        Webhook.send("Sniped " + line);
        relistAt = Math.max(now + 1200, lastCmd + cfg().minCommandGapMs + 600);
        state = State.RELIST;
    }

    void selectSlot(MinecraftClient mc, int slot) {
        mc.player.getInventory().setSelectedSlot(slot);
        mc.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(slot));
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
        int cnt = Math.max(1, c.l.stack.getCount());
        if ("average".equals(cfg.relistMode)) {
            boolean haveAvg = market.count(c.l.key) >= cfg.minSamples && market.avg(c.l.key) > 0;
            double base = haveAvg ? market.avg(c.l.key) : c.ref;
            // gross up so the amount received after the sell tax equals the average price
            price = (long) Math.ceil(base * cnt / (1 - cfg.sellFeePct / 100.0));
        } else if (cfg.useFixedUndercut) price = Math.max(c.expected - cfg.relistUndercut, c.l.total + 1);
        else price = (long) (c.l.total * (1 + cfg.relistMarginPct / 100.0));
        price = Math.max(price, c.l.total + 1);

        int sel = mc.player.getInventory().getSelectedSlot();
        int resv = cfg.relistHotbarSlot;
        if (resv >= 0 && resv <= 8) {
            // use a dedicated hotbar slot, then put your selected slot back, so building isn't interrupted
            if (found != 36 + resv && !handler.getSlot(36 + resv).getStack().isEmpty()) {
                mc.player.sendMessage(Text.literal("[Sniper] Keep hotbar slot " + (resv + 1) + " empty so I can relist. The item is in your inventory."), false);
                return;
            }
            if (found != 36 + resv) mc.interactionManager.clickSlot(handler.syncId, found, resv, SlotActionType.SWAP, mc.player);
            selectSlot(mc, resv);
            mc.player.networkHandler.sendChatCommand("ah list " + price);
            selectSlot(mc, sel);
        } else {
            if (found >= 36) {
                mc.player.getInventory().setSelectedSlot(found - 36);
            } else {
                mc.interactionManager.clickSlot(handler.syncId, found, sel, SlotActionType.SWAP, mc.player);
            }
            mc.player.networkHandler.sendChatCommand("ah list " + price);
        }
        noteCommand(System.currentTimeMillis());
        activeListings++;
        Webhook.send("Relisted " + c.l.name + " for " + Util.fmt(price));
    }

    public void onChat(String msg) {
        if (!cfg().enabled) return;
        if (Pattern.compile(cfg().spamWarnPattern).matcher(msg).find()) pauseUntil = System.currentTimeMillis() + 15000;
        if (Pattern.compile(cfg().soldPattern).matcher(msg).find() && activeListings > 0) {
            activeListings--; sold++;
            Webhook.send("Sale: " + msg);
        }
    }
}
