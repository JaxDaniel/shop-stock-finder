# Shop Stock Finder

A RuneLite plugin that shows which world, or which shop, has the item you want.

Search for an item in the side panel. It lists the worlds where players recently saw it in stock, how old each
sighting is, and how far the shop could have restocked since. Below that is every shop that normally sells it.

By default, results are grouped by place: pick one shop, then hop between its worlds. The shop you opened last comes first,
then the shops with the highest average stock across their recorded worlds. A shop seen on at least three worlds can be
suggested at the top. Prices are per item at that stock level, since shops charge more as they run low. Switch the view to "All worlds" to compare everything.

Sort worlds by best bet, most seen or newest, and filter by place, minimum stock, and PvP or high risk worlds. Worlds that
need a higher total level than yours are always hidden. "Best bet" is the stock seen plus half of what could have
restocked since, counted half as much for every two hours of age. Those numbers, and how much the panel lists, can be
changed in the plugin's settings.

To buy several things on one trip, click the plus beside each item, then open the shopping list. Places, and the worlds
inside them, are ranked by how much of the whole list they have. Each item counts equally: its stock is compared with the
biggest usual stock any shop has of it, with diminishing returns, so some of everything beats a lot of one thing. The list holds up to 12 items, or 20 if you raise the setting.

Before you search, the panel lists your favorites (click a star to add one), the items you last bought from shops, and your
recent searches. These stay in your RuneLite settings and are never sent to the stock server.

## What is shared

Sharing is off until you turn on "Share and look up stock". While it is on, opening a shop sends the world, the shop,
its stock and your account type (main, ironman, ultimate or group), because those can have separate stock. Your name
is never sent. As with any website, the server can see your IP address. It does not store it, but keeps
a scrambled code of your network for about a day to stop abuse. Deadman, league, beta and other separate
worlds are never reported.

## Good to know

- "Up to ~145 now" is the best case: it assumes nobody has bought any since the sighting.
- Click a world with a globe beside it, or double-click its row, to hop there. PvP and high risk worlds cannot be clicked. RuneLite restricts the API
  this uses, so a Plugin Hub submission will need manual review.

## Development

    ./gradlew build                  # compile and test (needs Java 11)
    ./gradlew run                    # start RuneLite with the plugin loaded
    node tools/build-catalog.mjs     # refresh the shop list from the OSRS Wiki

After refreshing the shop list, copy `src/main/resources/com/shopstockfinder/catalog.json` to the server too.

Shop data in `catalog.json` comes from the [Old School RuneScape Wiki](https://oldschool.runescape.wiki) and is
licensed CC BY-NC-SA 3.0. The code is BSD 2-Clause.
