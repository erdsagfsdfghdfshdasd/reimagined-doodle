package com.auctionsniper.mixin;

import com.auctionsniper.AuctionSniperMod;
import com.auctionsniper.Sniper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.OpenScreenS2CPacket;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Silent mode: when the sniper itself just ran /ah, accept the container on the server side
 * but never create or show a Screen, so you can keep building / moving / mining.
 */
@Mixin(ClientPlayNetworkHandler.class)
public abstract class ClientPlayNetworkHandlerMixin {
    @Shadow private MinecraftClient client;

    @Inject(method = "onOpenScreen", at = @At("HEAD"), cancellable = true)
    private void auctionsniper$silentOpen(OpenScreenS2CPacket packet, CallbackInfo ci) {
        // the packet is first received on the network thread and re-run on the main thread; only act on the main thread
        if (client == null || client.player == null || !client.isOnThread()) return;
        Sniper s = AuctionSniperMod.sniper;
        if (s == null || !s.shouldIntercept(client)) return;
        ScreenHandler h = packet.getScreenHandlerType().create(packet.getSyncId(), client.player.getInventory());
        if (h instanceof GenericContainerScreenHandler) {
            client.player.currentScreenHandler = h;
            s.silentTitle = packet.getName().getString();
            ci.cancel();
        }
    }
}
