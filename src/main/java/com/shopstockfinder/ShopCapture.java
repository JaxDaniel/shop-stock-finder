package com.shopstockfinder;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Works out which item container belongs to the open shop, and when its stock is worth reporting.
 * The stock can arrive just before or just after the shop window, so recent containers are kept briefly.
 */
class ShopCapture
{
	static final int MATCH_WINDOW = 2;
	private static final int NONE = -1;

	private static class Seen
	{
		private final int tick;
		private final Map<Integer, Integer> stock;

		private Seen(int tick, Map<Integer, Integer> stock)
		{
			this.tick = tick;
			this.stock = stock;
		}
	}

	private final Map<Integer, Seen> recent = new LinkedHashMap<>();
	private boolean open;
	private int openedTick = NONE;
	private int shopId = NONE;
	private Map<Integer, Integer> stock;
	private Map<Integer, Integer> reported;
	private int reportedTick;

	void containerChanged(int id, Map<Integer, Integer> contents, int tick)
	{
		if (open && id == shopId)
		{
			stock = new HashMap<>(contents);
			return;
		}
		if (shopId == NONE)
		{
			recent.values().removeIf(s -> tick - s.tick > MATCH_WINDOW);
			// reinsert so that the newest container is last
			recent.remove(id);
			recent.put(id, new Seen(tick, new HashMap<>(contents)));
		}
	}

	void opened(int tick)
	{
		open = true;
		openedTick = tick;
		shopId = NONE;
		stock = null;
		reported = null;
		recent.values().removeIf(s -> tick - s.tick > MATCH_WINDOW);
	}

	/**
	 * Call once per tick. Returns true when the current stock should be reported.
	 *
	 * @param updateTicks shortest time between reports while the shop stays open
	 */
	boolean tick(int tick, Set<Integer> shownItems, int updateTicks)
	{
		if (!open)
		{
			return false;
		}
		if (shopId == NONE)
		{
			identify(tick, shownItems);
		}
		if (stock == null || stock.equals(reported))
		{
			return false;
		}
		return reported == null || tick - reportedTick >= updateTicks;
	}

	private void identify(int tick, Set<Integer> shownItems)
	{
		for (Map.Entry<Integer, Seen> e : recent.entrySet())
		{
			if (!shownItems.isEmpty() && e.getValue().stock.keySet().equals(shownItems))
			{
				adopt(e.getKey(), e.getValue());
				return;
			}
		}
		// Without an exact match, only trust it when there is a single possibility.
		if (tick - openedTick >= MATCH_WINDOW && recent.size() == 1)
		{
			Map.Entry<Integer, Seen> only = recent.entrySet().iterator().next();
			adopt(only.getKey(), only.getValue());
		}
	}

	private void adopt(int id, Seen seen)
	{
		shopId = id;
		stock = seen.stock;
		recent.clear();
	}

	/** True when the stock changed since the last report, for example after buying it out and closing the shop. */
	boolean hasUnreported()
	{
		return open && stock != null && !stock.equals(reported);
	}

	void markReported(int tick)
	{
		reported = new HashMap<>(stock);
		reportedTick = tick;
	}

	void closed()
	{
		open = false;
		shopId = NONE;
		stock = null;
		reported = null;
		recent.clear();
	}

	boolean isOpen()
	{
		return open;
	}

	int getShopId()
	{
		return shopId;
	}

	boolean hasStock()
	{
		return open && stock != null;
	}

	Map<Integer, Integer> getStock()
	{
		return new HashMap<>(stock);
	}
}
