package com.shopstockfinder;

import java.util.Comparator;
import lombok.RequiredArgsConstructor;

/** Public because RuneLite reads it through a generated settings proxy. */
@RequiredArgsConstructor
public enum SortOrder
{
	BEST("Best bet", Comparator.comparingDouble(StockRow::score).reversed()),
	MOST("Most seen", Comparator.comparingInt((StockRow r) -> r.isOverstocked() ? 0 : r.getSeen()).reversed()),
	NEWEST("Newest", Comparator.comparingInt(StockRow::getAgeSeconds));

	private final String label;
	private final Comparator<StockRow> order;

	Comparator<StockRow> comparator()
	{
		return order.thenComparing(Comparator.comparingDouble(StockRow::score).reversed())
			.thenComparingInt(StockRow::getAgeSeconds).thenComparingInt(StockRow::getWorld);
	}

	@Override
	public String toString()
	{
		return label;
	}
}
