package com.shopstockfinder;

import com.google.gson.Gson;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.runelite.api.Skill;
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
			new StockClient.Sighting(BLOOD_RUNE, 304, PRIF, 250, 99999)), BLOOD_RUNE, catalog, 6 * 3600, TestConfig.TUNING, AccountGroup.MAIN);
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

	private static final String AUBURY = "Aubury's Rune Shop.";
	private static final String AUBURY_CAPE = AUBURY + " (Runecraft cape)";
	private static final String AUBURY_TRIMMED = AUBURY + " (Runecraft cape(t))";
	private static final int FIRE_RUNE = 554;

	/** Players with 99 in the shop's skill get their own copy of it, whose stock is separate. */
	@Test
	public void skillcapeCopiesAreToldApartByTheCapeInTheWindow()
	{
		assertEquals(AUBURY, catalog.identify(AUBURY, Arrays.asList(FIRE_RUNE, 555, 556)).getName());
		assertEquals(AUBURY_CAPE, catalog.identify(AUBURY, Arrays.asList(FIRE_RUNE, 555, 556, 9765)).getName());
		assertEquals(AUBURY_TRIMMED, catalog.identify(AUBURY, Arrays.asList(FIRE_RUNE, 555, 556, 9766)).getName());
	}

	@Test
	public void itemsSoldByPlayersDoNotConfuseTheShop()
	{
		// a whip and a bronze sword sold to Martin Thwait
		assertEquals("Martin Thwait's Lost and Found.",
			catalog.identify("Martin Thwait's Lost and Found.", Arrays.asList(954, 1523, 1755, 4151, 1277)).getName());
	}

	@Test
	public void shopsThatCannotBeToldApartAreNotGuessed()
	{
		List<Integer> stock = Arrays.asList(9440, 9442, 9444);
		assertNull(catalog.identify("Crossbow Shop", stock));
	}

	private List<String> auburys()
	{
		return catalog.suppliers(FIRE_RUNE).stream().map(s -> s.getShop().getName()).filter(n -> n.startsWith(AUBURY)).collect(Collectors.toList());
	}

	@Test
	public void onlyTheCopyThePlayerGetsIsListed()
	{
		assertEquals("nothing known yet", Collections.singletonList(AUBURY), auburys());
		catalog.setMastered(EnumSet.of(Skill.MAGIC, Skill.COOKING));
		assertEquals(Collections.singletonList(AUBURY), auburys());
		catalog.setMastered(EnumSet.of(Skill.RUNECRAFT));
		assertEquals(Collections.singletonList(AUBURY_CAPE), auburys());
		catalog.setMastered(EnumSet.of(Skill.RUNECRAFT, Skill.COOKING));
		assertEquals(Collections.singletonList(AUBURY_TRIMMED), auburys());
	}

	@Test
	public void everySkillcapeShopHasThreeCopies()
	{
		int fiveShops = 5;
		for (Set<Skill> mastered : Arrays.asList(EnumSet.noneOf(Skill.class), EnumSet.of(Skill.RANGED), EnumSet.allOf(Skill.class)))
		{
			catalog.setMastered(mastered);
			long capes = catalog.search("cape", 1000).stream().filter(i -> i.getId() >= 9747 && i.getId() <= 9812)
				.mapToLong(i -> catalog.suppliers(i.getId()).size()).sum();
			assertEquals(mastered.isEmpty() ? 0 : mastered.size() == 1 ? 1 : fiveShops, capes);
		}
	}

	private List<StockRow> auburyRows(AccountGroup group)
	{
		return StockRow.from(Arrays.asList(
			new StockClient.Sighting(FIRE_RUNE, 301, AUBURY, 10, 60),
			new StockClient.Sighting(FIRE_RUNE, 301, AUBURY_TRIMMED, 20, 60)), FIRE_RUNE, catalog, 3600, TestConfig.TUNING, group);
	}

	@Test
	public void stockInACopyThePlayerCannotOpenIsNotShown()
	{
		assertEquals(Collections.singletonList(10), auburyRows(AccountGroup.MAIN).stream().map(StockRow::getSeen).collect(Collectors.toList()));
	}

	private StockRow prif(AccountGroup group, int seen, int ageSeconds)
	{
		return StockRow.from(Collections.singletonList(new StockClient.Sighting(BLOOD_RUNE, 301, PRIF, seen, ageSeconds)),
			BLOOD_RUNE, catalog, 24 * 3600, TestConfig.TUNING, group).get(0);
	}

	@Test
	public void ironmenCannotBuyFromOverstockedShops()
	{
		for (AccountGroup iron : EnumSet.complementOf(EnumSet.of(AccountGroup.MAIN)))
		{
			assertTrue(prif(iron, 400, 0).isOverstocked());
			assertEquals(0, prif(iron, 400, 0).likely());
			assertFalse("exactly full is fine", prif(iron, 250, 0).isOverstocked());
			assertEquals(250, prif(iron, 250, 0).likely());
		}
		assertFalse(prif(AccountGroup.MAIN, 400, 0).isOverstocked());
		assertEquals(400, prif(AccountGroup.MAIN, 400, 0).likely());
	}

	@Test
	public void ironmenCanBuyAgainOnceTheExtraStockIsGone()
	{
		// 10 too many, and one goes every 18 seconds
		assertTrue(prif(AccountGroup.IRON, 260, 170).isOverstocked());
		assertFalse(prif(AccountGroup.IRON, 260, 180).isOverstocked());
		assertEquals(250, prif(AccountGroup.IRON, 260, 180).likely());
	}

	@Test
	public void overstockedWorldsComeLastForIronmen()
	{
		for (SortOrder order : new SortOrder[]{SortOrder.BEST, SortOrder.MOST})
		{
			List<StockRow> rows = Arrays.asList(prif(AccountGroup.IRON, 5000, 0), prif(AccountGroup.IRON, 40, 0));
			rows.sort(order.comparator());
			assertEquals(order.toString(), 40, rows.get(0).getSeen());
		}
	}

	@Test
	public void unknownUsualStockIsNeverCalledOverstocked()
	{
		// Grace's graceful clothing, whose usual stock the wiki does not give
		StockRow row = StockRow.from(Collections.singletonList(new StockClient.Sighting(11850, 301, "Grace's Graceful Clothing", 50, 0)),
			11850, catalog, 3600, TestConfig.TUNING, AccountGroup.IRON).get(0);
		assertFalse(row.isOverstocked());
	}
}
