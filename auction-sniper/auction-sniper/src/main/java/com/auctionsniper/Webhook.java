package com.auctionsniper;

import com.google.gson.JsonObject;

import java.net.URI;
import java.net.http.*;

public class Webhook {
    static final HttpClient HTTP = HttpClient.newHttpClient();

    public static void send(String content) {
        String url = AuctionSniperMod.cfg.webhook;
        if (url == null || url.isBlank()) return;
        JsonObject o = new JsonObject();
        o.addProperty("content", content);
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(o.toString())).build();
        HTTP.sendAsync(req, HttpResponse.BodyHandlers.discarding());
    }
}
