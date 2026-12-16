# Auction Sniper (Fabric 1.21.11, client-side)

Build: `./gradlew build` (copy the wrapper from any Fabric template, or run `gradle wrapper`). Jar ends up in build/libs.
Check gradle.properties against https://fabricmc.net/develop for the exact yarn/loader/API versions.

Quick start:
/snipe add elytra 2m
/snipe enchant elytra unbreaking 3
/snipe enchant elytra mending 1
/snipe bestsettings
/snipe on

Server-specific parsing (price/seller lore format, sold message, confirm screen title/item) lives in
config/auctionsniper.json: pricePattern (default matches "$ 7" lore), sellerPattern, soldPattern, confirmTitle, confirmItem. Adjust these to the /ah layout.
