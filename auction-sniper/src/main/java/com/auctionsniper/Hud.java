package com.auctionsniper;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;

import java.util.ArrayList;
import java.util.List;

public class Hud {
    public static void render(DrawContext ctx, RenderTickCounter tc) {
        Config cfg = AuctionSniperMod.cfg;
        Sniper s = AuctionSniperMod.sniper;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.options.hudHidden || !cfg.hudVisible) return;

        List<String> lines = new ArrayList<>();
        lines.add("Auction Sniper [" + (cfg.enabled ? "ON" : "OFF") + "]");
        lines.add("Target: " + s.liveTarget);
        lines.add("Snipes: " + s.snipes + "  Sold: " + s.sold + "  Active: " + s.activeListings + "/" + cfg.maxActiveListings);
        lines.add("Spent: " + Util.fmt(s.sessionSpent));
        lines.add("Profit: " + Util.fmt(s.estProfit));
        lines.add("Spent + Profit: " + Util.fmt(s.sessionSpent + s.estProfit));
        for (String r : s.recent) lines.add("  " + r);

        int w = 0;
        for (String l : lines) w = Math.max(w, mc.textRenderer.getWidth(l));
        int h = lines.size() * 10 + 4;
        int alpha = (int) (Math.max(0, Math.min(1, cfg.hudOpacity)) * 255);

        var m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(cfg.hudX, cfg.hudY);
        m.scale(cfg.hudScale, cfg.hudScale);
        ctx.fill(0, 0, w + 8, h, (alpha << 24));
        int y = 3;
        for (int i = 0; i < lines.size(); i++) {
            int color = i == 0 ? (cfg.enabled ? 0xFF55FF55 : 0xFFFF5555) : 0xFFFFFFFF;
            ctx.drawTextWithShadow(mc.textRenderer, lines.get(i), 4, y, color);
            y += 10;
        }
        m.popMatrix();
    }
}
