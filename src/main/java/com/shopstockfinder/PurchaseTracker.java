package com.shopstockfinder;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Notices purchases: items the open shop sells that appear in the inventory while it is open.
 * Item ids must be canonical, so that noted and unnoted copies count as the same item.
 */
class PurchaseTracker
{
	private Map<Integer, Integer> inventory;

	void opened(Map<Integer, Integer> inventory)
	{
		this.inventory = new HashMap<>(inventory);
	}

	void closed()
	{
		inventory = null;
	}

	/** Returns what was bought since the last call, as item id to quantity. */
	Map<Integer, Integer> inventoryChanged(Map<Integer, Integer> now, Set<Integer> soldHere)
	{
		Map<Integer, Integer> bought = new HashMap<>();
		if (inventory == null)
		{
			return bought;
		}
		now.forEach((id, quantity) ->
		{
			int gained = quantity - inventory.getOrDefault(id, 0);
			if (gained > 0 && soldHere.contains(id))
			{
				bought.put(id, gained);
			}
		});
		inventory = new HashMap<>(now);
		return bought;
	}
}
