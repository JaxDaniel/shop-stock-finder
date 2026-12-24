package com.shopstockfinder;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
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

	@ConfigItem(
		keyName = "serverUrl",
		name = "Server address",
		description = "The stock server to use",
		position = 3
	)
	default String serverUrl()
	{
		return "http://127.0.0.1:8787";
	}

	// The rest are remembered choices from the side panel.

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
