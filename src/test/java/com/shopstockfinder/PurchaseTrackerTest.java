package com.shopstockfinder;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class PurchaseTrackerTest
{
	private static final Set<Integer> SOLD = Set.of(565, 560);
	private final PurchaseTracker tracker = new PurchaseTracker();

	@Test
	public void onlyNewItemsTheShopSellsCount()
	{
		tracker.opened(Map.of(565, 100, 995, 50000));
		assertEquals(Map.of(565, 10), tracker.inventoryChanged(Map.of(565, 110, 995, 46000), SOLD));
		assertEquals(Map.of(565, 50), tracker.inventoryChanged(Map.of(565, 160, 995, 20000), SOLD));
	}

	@Test
	public void sellingIsNotBuying()
	{
		tracker.opened(Map.of(565, 100));
		assertTrue(tracker.inventoryChanged(Map.of(565, 50, 995, 11000), SOLD).isEmpty());
	}

	@Test
	public void nothingCountsWhileNoShopIsOpen()
	{
		assertTrue(tracker.inventoryChanged(Map.of(565, 10), SOLD).isEmpty());
		tracker.opened(Collections.emptyMap());
		tracker.closed();
		assertTrue(tracker.inventoryChanged(Map.of(565, 10), SOLD).isEmpty());
	}
}
