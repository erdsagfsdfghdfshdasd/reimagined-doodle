package com.auctionsniper;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;

public class AuctionSniperMod implements ClientModInitializer {
    public static Config cfg;
    public static Sniper sniper;

    @Override
    public void onInitializeClient() {
        cfg = Config.load();
        cfg.enabled = false; // never start buying on launch
        sniper = new Sniper();
        ClientTickEvents.END_CLIENT_TICK.register(sniper::tick);
        ClientPlayConnectionEvents.JOIN.register((h, s, c) -> cfg.enabled = false); // after a kick/rejoin, require /snipe on again
        HudRenderCallback.EVENT.register(Hud::render);
        ClientReceiveMessageEvents.GAME.register((msg, overlay) -> sniper.onChat(msg.getString()));
        ClientCommandRegistrationCallback.EVENT.register((d, r) -> Commands.register(d));
    }
}
