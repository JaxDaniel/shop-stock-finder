package com.shopstockfinder;

import java.util.Collections;
import java.util.Map;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class ShopCaptureTest
{
	private static final int PRIF = 700;
	private static final Map<Integer, Integer> STOCK = Map.of(565, 250, 560, 250);
	private final ShopCapture capture = new ShopCapture();

	@Test
	public void stockArrivingBeforeTheWindowIsUsed()
	{
		capture.containerChanged(PRIF, STOCK, 10);
		capture.opened(10);
		assertTrue(capture.tick(10, STOCK.keySet(), 17));
		assertEquals(PRIF, capture.getShopId());
		assertEquals(STOCK, capture.getStock());
	}

	@Test
	public void stockArrivingAfterTheWindowIsUsed()
	{
		capture.opened(10);
		assertFalse(capture.tick(10, Collections.emptySet(), 17));
		capture.containerChanged(PRIF, STOCK, 11);
		assertTrue(capture.tick(11, STOCK.keySet(), 17));
	}

	@Test
	public void anUnrelatedContainerIsNotMistakenForTheShop()
	{
		capture.containerChanged(PRIF, STOCK, 10);
		capture.containerChanged(516, Map.of(995, 5), 10);
		capture.opened(10);
		assertTrue(capture.tick(10, STOCK.keySet(), 17));
		assertEquals(PRIF, capture.getShopId());
	}

	@Test
	public void nothingIsReportedWhenTheShopIsAmbiguous()
	{
		capture.containerChanged(PRIF, STOCK, 10);
		capture.containerChanged(516, Map.of(995, 5), 10);
		capture.opened(10);
		assertFalse(capture.tick(10, Collections.emptySet(), 17));
		assertFalse(capture.tick(13, Collections.emptySet(), 17));
	}

	@Test
	public void aSingleCandidateIsTrustedAfterAShortWait()
	{
		capture.containerChanged(PRIF, STOCK, 10);
		capture.opened(10);
		assertFalse(capture.tick(10, Collections.emptySet(), 17));
		assertTrue(capture.tick(12, Collections.emptySet(), 17));
	}

	@Test
	public void oldContainersAreIgnored()
	{
		capture.containerChanged(PRIF, STOCK, 10);
		capture.opened(20);
		assertFalse(capture.tick(20, STOCK.keySet(), 17));
	}

	@Test
	public void changesAreThrottledButTheFinalStockIsNotLost()
	{
		capture.containerChanged(PRIF, STOCK, 10);
		capture.opened(10);
		assertTrue(capture.tick(10, STOCK.keySet(), 17));
		capture.markReported(10);
		assertFalse(capture.tick(30, STOCK.keySet(), 17));

		capture.containerChanged(PRIF, Map.of(565, 0, 560, 250), 31);
		assertTrue(capture.tick(31, STOCK.keySet(), 17));
		capture.markReported(31);
		capture.containerChanged(PRIF, Map.of(565, 0, 560, 0), 32);
		assertFalse(capture.tick(32, STOCK.keySet(), 17));
		assertTrue(capture.hasUnreported());
		assertEquals(0, (int) capture.getStock().get(560));
	}

	@Test
	public void openingAnotherShopStartsOver()
	{
		capture.containerChanged(PRIF, STOCK, 10);
		capture.opened(10);
		capture.tick(10, STOCK.keySet(), 17);
		capture.markReported(10);
		capture.closed();
		assertFalse(capture.hasUnreported());
		capture.containerChanged(5, Map.of(556, 1000), 12);
		capture.opened(12);
		assertTrue(capture.tick(12, Collections.singleton(556), 17));
		assertEquals(5, capture.getShopId());
	}
}
