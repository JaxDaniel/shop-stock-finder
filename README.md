# Shop Stock Finder

Shows which world, or which shop, has the item you want, using stock that other players have seen.

## How to use it

1. Turn on **Share and look up stock** in the plugin's settings. It is off until you do.
2. Open the shop icon in the side panel, type an item such as blood rune, and press Enter.
3. Pick a shop and see its best worlds, how old each sighting is, and roughly what an item costs there.

Every shop you open is added for everyone else, so results get better as more people use it.

- **By shop or by world:** results are grouped by place, so you can stay at one shop and go through its worlds. Switch the
  view to "All worlds" to compare everything. A shop seen on at least three worlds can be suggested at the top.
- **Going to a world:** click a world to copy the game's own command for it, such as `::hop 473`, and enter that in the chat.
- **Shopping list:** click the plus beside several items, then open the list to rank places and worlds by how much of it
  they have.
- **Favorites:** click a star to keep an item at hand. The panel also lists your recent searches and what you last bought.
- **Filters:** by place, by minimum stock, and to hide PvP and high risk worlds. Worlds that need a higher total level
  than yours are always hidden.

## What the numbers mean

- "Up to ~145 now" is the best case: it assumes nobody has bought any since the sighting.
- "Best bet" is the stock seen plus half of what could have restocked since, and counts half as much for every two hours
  of age. You can change these numbers in the settings.
- Prices are per item at that stock level, since shops charge more as they run low.
- Ironmen cannot buy an item while the shop holds more of it than usual, so for them such worlds are marked
  "overstocked" and count as empty until the extra should be gone.
- Five shops sell the cape for 99 in a skill. Players with that level get their own copy of the shop, with separate stock,
  and another copy once they have a second 99. You only see the copy that your levels give you.
- Only items a shop normally stocks are listed, not other things that players sold to it.
- Sightings come from other players and cannot be verified, so one may be wrong or out of date.

## What is shared

Nothing is sent while **Share and look up stock** is off. While it is on, the plugin sends to its own server, which is not
run by RuneLite or Jagex:

- **When you open a shop:** the world, the shop, its stock, and your account type (main, ironman, ultimate or group),
  because account types can have separate stock. In the five shops that sell a skillcape, the shop also shows whether you
  have 99 in that skill, and a second 99.
- **When you look up an item or open the shopping list:** which items, and your account type.

Your name is never sent. Your favorites, purchases and recent searches are kept in your RuneLite settings and are not
uploaded, though opening an item from them looks that item up.

As with any website, the server can see your IP address. It does not store it, but keeps a scrambled code of your network
to stop abuse. Both that code and the sightings are deleted within about 30 hours, though the host's automatic backups
keep them for up to 7 more days. Shops on Deadman, league, beta and other separate
worlds are never shared.

## Credits

Shop data comes from the [Old School RuneScape Wiki](https://oldschool.runescape.wiki), and is licensed
[CC BY-NC-SA 3.0](https://creativecommons.org/licenses/by-nc-sa/3.0/). See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
