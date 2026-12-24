package com.shopstockfinder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import lombok.Value;

/** One place to stand, with the worlds worth hopping between while standing there. */
@Value
class ShopGroup
{
	String shopName;
	String location;
	/** Usual stock, or null when the wiki does not list this item for the shop. */
	@Nullable
	ShopCatalog.Supply supply;
	List<StockRow> worlds;
	/** Every usable world with a recent sighting, including those hidden by the minimum stock filter. */
	List<StockRow> recorded;

	/** Fewer worlds than this say too little about a shop to recommend it. */
	static final int ENOUGH_WORLDS = 3;

	/** Average likely stock across the recorded worlds, or 0 when there are none. */
	int average()
	{
		return (int) Math.round(recorded.stream().mapToInt(StockRow::likely).average().orElse(0));
	}

	/** Average price of the next item across recorded worlds that have any, or -1 when not known. */
	int averagePrice()
	{
		return supply == null ? -1 : (int) Math.round(recorded.stream()
			.filter(row -> row.likely() > 0)
			.mapToInt(row -> supply.priceAt(row.likely()))
			.average().orElse(-1));
	}

	boolean hasEnoughWorlds()
	{
		return recorded.size() >= ENOUGH_WORLDS;
	}

	/** The shop with the highest average stock among those seen on enough worlds, or null. */
	@Nullable
	static ShopGroup suggest(List<ShopGroup> groups, boolean avoidWilderness)
	{
		return groups.stream()
			.filter(g -> g.supply != null && g.hasEnoughWorlds() && g.average() > 0)
			.filter(g -> !avoidWilderness || !g.location.contains("Wilderness"))
			.max(Comparator.comparingInt(ShopGroup::average))
			.orElse(null);
	}

	/**
	 * Groups sightings by shop, keeping their order within each shop.
	 *
	 * @param recorded sightings to base averages on
	 * @param suppliers shops that normally sell the item, included even without sightings
	 * @param current the shop the player last opened, listed first so that they can stay where they are
	 */
	static List<ShopGroup> of(List<StockRow> rows, List<StockRow> recorded, List<ShopCatalog.Supply> suppliers, @Nullable String current)
	{
		Map<String, ShopGroup> groups = new LinkedHashMap<>();
		for (ShopCatalog.Supply supply : suppliers)
		{
			ShopCatalog.Shop shop = supply.getShop();
			groups.put(shop.getName(), new ShopGroup(shop.getName(), shop.getLocation(), supply, new ArrayList<>(), new ArrayList<>()));
		}
		for (StockRow row : rows)
		{
			group(groups, row).worlds.add(row);
		}
		for (StockRow row : recorded)
		{
			group(groups, row).recorded.add(row);
		}
		List<ShopGroup> result = new ArrayList<>(groups.values());
		// stable, so shops nobody has reported stay ordered by usual stock
		result.sort(Comparator.comparing((ShopGroup g) -> !g.shopName.equals(current))
			.thenComparing(g -> !g.hasEnoughWorlds())
			.thenComparing(Comparator.comparingInt(ShopGroup::average).reversed()));
		return result;
	}

	private static ShopGroup group(Map<String, ShopGroup> groups, StockRow row)
	{
		return groups.computeIfAbsent(row.getShopName(),
			name -> new ShopGroup(name, row.getLocation(), null, new ArrayList<>(), new ArrayList<>()));
	}
}
