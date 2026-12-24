package com.shopstockfinder;

import java.util.ArrayList;
import java.util.List;
import lombok.Value;

/** One line of results: a shop on a world, as last seen and as it might be now. */
@Value
class StockRow
{
	int world;
	String shopName;
	String location;
	int seen;
	int bestCase;
	int ageSeconds;

	private static final double HALF_LIFE_SECONDS = 2 * 60 * 60;

	/** Middle ground between what was seen and the best case, since somebody may have bought some since. */
	int likely()
	{
		return bestCase > seen ? seen + (bestCase - seen) / 2 : bestCase;
	}

	/** Likely stock, trusted less the older the sighting is: half as much after two hours. */
	double score()
	{
		return likely() * trust(ageSeconds);
	}

	static double trust(int ageSeconds)
	{
		return Math.pow(0.5, ageSeconds / HALF_LIFE_SECONDS);
	}

	static List<StockRow> from(List<StockClient.Sighting> sightings, int itemId, ShopCatalog catalog, int maxAgeSeconds)
	{
		List<StockRow> rows = new ArrayList<>();
		for (StockClient.Sighting s : sightings)
		{
			if (s.getItem() != itemId || s.getAgeSeconds() > maxAgeSeconds)
			{
				continue;
			}
			ShopCatalog.Shop shop = catalog.byName(s.getName());
			ShopCatalog.Supply supply = catalog.supply(s.getName(), itemId);
			int bestCase = supply == null
				? s.getQty()
				: StockEstimate.bestCase(s.getQty(), supply.getBaseStock(), supply.getRestockTicks(), s.getAgeSeconds());
			rows.add(new StockRow(s.getWorld(), shop == null ? "Unlisted shop" : shop.getName(),
				shop == null ? "" : shop.getLocation(), s.getQty(), bestCase, s.getAgeSeconds()));
		}
		return rows;
	}
}
