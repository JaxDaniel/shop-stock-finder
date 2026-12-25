package com.shopstockfinder;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

@ConfigGroup(ShopStockConfig.GROUP)
public interface ShopStockConfig extends Config
{
	String GROUP = "shop-stock-finder";

	@ConfigItem(
		keyName = "shareStock",
		name = "Share and look up stock",
		description = "Sends the stock of shops you open (world, shop, items and account type, never your name) and shows what others have seen",
		warning = "This feature submits your IP address to a 3rd-party server not controlled or verified by RuneLite developers",
		position = 1
	)
	default boolean shareStock()
	{
		return false;
	}

	@Range(min = 1, max = 24)
	@Units(" hours")
	@ConfigItem(
		keyName = "maxAge",
		name = "Hide sightings after",
		description = "Older sightings are left out of the results",
		position = 2
	)
	default int maxAge()
	{
		return 6;
	}

	@ConfigSection(
		name = "Side panel",
		description = "How much the side panel shows",
		position = 10,
		closedByDefault = true
	)
	String DISPLAY = "display";

	@Range(min = 1, max = 50)
	@ConfigItem(
		keyName = "worldsPerShop",
		name = "Worlds per shop",
		description = "Best worlds listed under each shop before \"Show more\"",
		position = 1,
		section = DISPLAY
	)
	default int worldsPerShop()
	{
		return 5;
	}

	@Range(min = 10, max = 200)
	@ConfigItem(
		keyName = "maxWorlds",
		name = "Most worlds listed",
		description = "Limit after \"Show more\", for a single shop, and in the \"All worlds\" view",
		position = 2,
		section = DISPLAY
	)
	default int maxWorlds()
	{
		return 50;
	}

	@Range(min = 5, max = 50)
	@ConfigItem(
		keyName = "maxMatches",
		name = "Search results",
		description = "Items listed when a search has several matches",
		position = 3,
		section = DISPLAY
	)
	default int maxMatches()
	{
		return 12;
	}

	@Range(min = 0, max = 20)
	@ConfigItem(
		keyName = "maxRecent",
		name = "Recent searches",
		description = "Searches to remember. 0 turns this off",
		position = 4,
		section = DISPLAY
	)
	default int maxRecent()
	{
		return 8;
	}

	@Range(min = 0, max = 20)
	@ConfigItem(
		keyName = "maxPurchases",
		name = "Last bought items",
		description = "Purchases to remember. 0 turns this off",
		position = 5,
		section = DISPLAY
	)
	default int maxPurchases()
	{
		return 8;
	}

	@ConfigSection(
		name = "Ranking",
		description = "How worlds and shops are compared",
		position = 20,
		closedByDefault = true
	)
	String RANKING = "ranking";

	@Range(min = 1, max = 20)
	@ConfigItem(
		keyName = "worldsToSuggest",
		name = "Worlds before suggesting",
		description = "A shop must have been seen on this many worlds to be suggested",
		position = 1,
		section = RANKING
	)
	default int worldsToSuggest()
	{
		return 3;
	}

	@Range(min = 0, max = 100)
	@Units(Units.PERCENT)
	@ConfigItem(
		keyName = "restockPercent",
		name = "Count on restocking",
		description = "How much of the stock that could have come back since a sighting to count on. 0% uses only what was seen",
		position = 2,
		section = RANKING
	)
	default int restockPercent()
	{
		return 50;
	}

	@Range(min = 1, max = 24)
	@Units(" hours")
	@ConfigItem(
		keyName = "trustHours",
		name = "Halve trust every",
		description = "Older sightings count for less in \"Best bet\": half as much each time this long passes",
		position = 3,
		section = RANKING
	)
	default int trustHours()
	{
		return 2;
	}

	@ConfigSection(
		name = "Advanced",
		description = "Most players never need these",
		position = 30,
		closedByDefault = true
	)
	String ADVANCED = "advanced";

	@ConfigItem(
		keyName = "stockServer",
		name = "Server address",
		description = "The stock server to use. Must start with https:// unless it runs on this computer",
		position = 1,
		section = ADVANCED
	)
	default String serverUrl()
	{
		return "https://shop-stock.shop-stock-finder.workers.dev";
	}

	@Range(min = 5, max = 60)
	@Units(Units.SECONDS)
	@ConfigItem(
		keyName = "updateSeconds",
		name = "Update open shop every",
		description = "How often to share changes while you keep a shop open",
		position = 2,
		section = ADVANCED
	)
	default int updateSeconds()
	{
		return 10;
	}

	@Range(min = 2, max = 20)
	@ConfigItem(
		keyName = "maxListed",
		name = "Shopping list size",
		description = "Most items on the shopping list",
		position = 3,
		section = ADVANCED
	)
	default int maxListed()
	{
		return 12;
	}

	@Range(min = 1, max = 60)
	@Units(Units.MINUTES)
	@ConfigItem(
		keyName = "sameTripMinutes",
		name = "Combine purchases within",
		description = "Buying the same item again this soon, in the same shop and world, adds to the earlier purchase",
		position = 4,
		section = ADVANCED
	)
	default int sameTripMinutes()
	{
		return 10;
	}

	@Range(min = 1, max = 10)
	@ConfigItem(
		keyName = "hopAttempts",
		name = "World switcher tries",
		description = "Times to try opening the world switcher before giving up on a hop",
		position = 5,
		section = ADVANCED
	)
	default int hopAttempts()
	{
		return 3;
	}

	// The rest are chosen in the side panel itself, so the settings page does not repeat them.

	@ConfigItem(keyName = "viewMode", name = "View", description = "", hidden = true)
	default ViewMode viewMode()
	{
		return ViewMode.BY_SHOP;
	}

	@ConfigItem(keyName = "viewMode", name = "", description = "")
	void setViewMode(ViewMode mode);

	@ConfigItem(keyName = "sortOrder", name = "Sort order", description = "", hidden = true)
	default SortOrder sortOrder()
	{
		return SortOrder.BEST;
	}

	@ConfigItem(keyName = "sortOrder", name = "", description = "")
	void setSortOrder(SortOrder order);

	@ConfigItem(keyName = "minimumStock", name = "Minimum stock", description = "", hidden = true)
	default int minimumStock()
	{
		return 0;
	}

	@ConfigItem(keyName = "minimumStock", name = "", description = "")
	void setMinimumStock(int minimum);

	@ConfigItem(keyName = "hideDangerous", name = "Hide PvP and high risk worlds", description = "", hidden = true)
	default boolean hideDangerous()
	{
		return true;
	}

	@ConfigItem(keyName = "hideDangerous", name = "", description = "")
	void setHideDangerous(boolean hide);
}
