package com.shopstockfinder;

/** What a shop could hold now, given what was seen and how it restocks. */
final class StockEstimate
{
	private static final int TICK_MILLIS = 600;

	private StockEstimate()
	{
	}

	/**
	 * Best case, assuming nobody traded since: stock moves one unit towards its base every restock interval.
	 *
	 * @param base usual stock, or negative when unknown
	 * @param restockTicks ticks per unit, or 0 when unknown
	 */
	static int bestCase(int seen, int base, int restockTicks, int ageSeconds)
	{
		if (base < 0 || restockTicks <= 0)
		{
			return seen;
		}
		long moved = ageSeconds * 1000L / ((long) restockTicks * TICK_MILLIS);
		return seen < base
			? (int) Math.min(base, seen + moved)
			: (int) Math.max(base, seen - moved);
	}

	/** Game ticks that cover at least this many seconds. */
	static int ticks(int seconds)
	{
		return (seconds * 1000 + TICK_MILLIS - 1) / TICK_MILLIS;
	}

	static String age(int seconds)
	{
		if (seconds < 60)
		{
			return "just now";
		}
		int minutes = seconds / 60;
		return minutes < 60 ? minutes + "m ago" : minutes / 60 + "h " + minutes % 60 + "m ago";
	}
}
