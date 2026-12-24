package com.shopstockfinder;

import java.util.Collection;
import java.util.List;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import lombok.Value;

/** Which sightings to show, and in what order. */
@Value
class ResultFilter
{
	SortOrder order;
	/** Only this shop, or null for all. */
	@Nullable
	String shopName;
	/** Fewest items the shop must be likely to hold now, or 0. */
	int minimum;
	boolean hideDangerous;
	/** The player's total level, or 0 when not known. */
	int totalLevel;

	List<StockRow> apply(Collection<StockRow> rows, IntFunction<WorldInfo> worlds)
	{
		return rows.stream()
			.filter(r -> shopName == null || shopName.equals(r.getShopName()))
			.filter(r -> r.likely() >= minimum)
			.filter(r ->
			{
				WorldInfo world = worlds.apply(r.getWorld());
				return !(hideDangerous && world.isDangerous()) && (totalLevel <= 0 || world.getRequiredTotal() <= totalLevel);
			})
			.sorted(order.comparator())
			.collect(Collectors.toList());
	}
}
