package com.shopstockfinder;

import com.google.gson.Gson;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import static org.junit.Assert.assertFalse;
import org.junit.Test;

public class ShopCatalogTest
{
	private static final int BLOOD_RUNE = 565;
	private static final String PRIF = "Amlodd's Magical Supplies";
	private ShopCatalog catalog;

	@Before
	public void load() throws Exception
	{
		catalog = ShopCatalog.load(new Gson());
	}

	@Test
	public void searchPutsTheExactNameFirst()
	{
		ShopCatalog.Item first = catalog.search(" Blood RUNE ", 5).get(0);
		assertEquals("Blood rune", first.getName());
		assertEquals(BLOOD_RUNE, first.getId());
		assertTrue(catalog.search("", 5).isEmpty());
	}

	@Test
	public void bloodRuneSuppliersIncludePrifWithItsRestockRate()
	{
		List<ShopCatalog.Supply> suppliers = catalog.suppliers(BLOOD_RUNE);
		assertTrue(suppliers.stream().map(s -> s.getShop().getName()).collect(Collectors.toList()).contains(PRIF));
		ShopCatalog.Supply prif = catalog.supply(PRIF, BLOOD_RUNE);
		assertEquals(250, prif.getBaseStock());
		assertEquals(30, prif.getRestockTicks());
		assertEquals("Prifddinas", prif.getShop().getLocation());
	}

	@Test
	public void pricesRiseAsStockDrops()
	{
		ShopCatalog.Supply prif = catalog.supply(PRIF, BLOOD_RUNE);
		assertEquals("Coins", prif.getCurrency());
		assertEquals(400, prif.priceAt(250));
		assertEquals(457, prif.priceAt(106));
		assertEquals(500, prif.priceAt(0));
		assertEquals("overstocked shops are cheaper", 380, prif.priceAt(300));
		assertEquals("a flat-price shop", 500, catalog.supply("Ali's Discount Wares.", BLOOD_RUNE).priceAt(3));
	}

	@Test
	public void windowTitlesAreMatchedLoosely()
	{
		assertEquals(PRIF, catalog.identify("AMLODD\u2019S Magical Supplies", Arrays.asList(565, 560)).getName());
		assertNull(catalog.identify("No Such Shop", Collections.singleton(565)));
	}

	@Test
	public void shopsSharingATitleAreToldApartByStock()
	{
		assertEquals("Magic Guild Store (Runes and Staves)",
			catalog.identify("Magic Guild Store", Arrays.asList(565, 560, 554)).getName());
	}

	@Test
	public void sightingsAreEstimatedAndRankedByLikelyStock()
	{
		List<StockRow> rows = StockRow.from(Arrays.asList(
			new StockClient.Sighting(BLOOD_RUNE, 301, PRIF, 12, 2400),
			new StockClient.Sighting(BLOOD_RUNE, 302, PRIF, 200, 60),
			new StockClient.Sighting(BLOOD_RUNE, 303, null, 9, 60),
			new StockClient.Sighting(BLOOD_RUNE, 304, PRIF, 250, 99999)), BLOOD_RUNE, catalog, 6 * 3600, TestConfig.TUNING);
		rows.sort(SortOrder.BEST.comparator());
		assertEquals(Arrays.asList(302, 301, 303), rows.stream().map(StockRow::getWorld).collect(Collectors.toList()));
		assertEquals(145, rows.get(1).getBestCase());
		assertEquals("Unlisted shop", rows.get(2).getShopName());
	}

	@Test
	public void estimatesMoveTowardsTheBaseAndStopThere()
	{
		assertEquals(250, StockEstimate.bestCase(0, 250, 30, 75 * 60));
		assertEquals(250, StockEstimate.bestCase(0, 250, 30, 999999));
		assertEquals(290, StockEstimate.bestCase(300, 250, 30, 180));
		assertEquals(7, StockEstimate.bestCase(7, -1, 30, 9000));
		assertEquals(7, StockEstimate.bestCase(7, 250, 0, 9000));
		assertEquals("1h 5m ago", StockEstimate.age(3900));
	}

	@Test
	public void wildernessShopsAreRecognisedByNameOrPlace()
	{
		assertTrue(ShopCatalog.isWilderness("Battle Runes", "Wilderness"));
		assertTrue(ShopCatalog.isWilderness("Lundail's Arena-side Rune Shop.", "Mage Arena"));
		assertTrue(ShopCatalog.isWilderness("Simon's Wilderness Cape Shop.", "Chaos Temple"));
		assertFalse(ShopCatalog.isWilderness("Bandit Bargains", "Bandit Camp"));
	}
}
