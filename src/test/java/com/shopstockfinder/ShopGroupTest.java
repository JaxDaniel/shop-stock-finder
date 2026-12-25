package com.shopstockfinder;

import com.google.gson.Gson;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import org.junit.Test;

public class ShopGroupTest
{
	private static final String PRIF = "Amlodd's Magical Supplies";
	private static final String LUNAR = "Baba Yaga's Magic Shop.";
	private static final StockRow PRIF_1 = new StockRow(301, PRIF, "Prifddinas", 120, 120, 60, TestConfig.TUNING, false);
	private static final StockRow PRIF_2 = new StockRow(302, PRIF, "Prifddinas", 150, 150, 60, TestConfig.TUNING, false);
	private static final StockRow LUNAR_1 = new StockRow(303, LUNAR, "Lunar Isle", 250, 250, 60, TestConfig.TUNING, false);
	private List<ShopCatalog.Supply> suppliers;

	@Before
	public void load() throws Exception
	{
		suppliers = ShopCatalog.load(new Gson()).suppliers(565);
	}

	private List<String> names(String current, StockRow... rows)
	{
		return ShopGroup.of(Arrays.asList(rows), Arrays.asList(rows), suppliers, current, TestConfig.TUNING).stream().map(ShopGroup::getShopName).collect(Collectors.toList());
	}

	private static StockRow row(int world, String shop, String location, int stock)
	{
		return new StockRow(world, shop, location, stock, stock, 60, TestConfig.TUNING, false);
	}

	private List<ShopGroup> groups(StockRow... rows)
	{
		return ShopGroup.of(Collections.emptyList(), Arrays.asList(rows), suppliers, null, TestConfig.TUNING);
	}

	private static final StockRow PRIF_3 = row(304, PRIF, "Prifddinas", 0);

	@Test
	public void averageCountsEveryRecordedWorldEvenEmptyOnes()
	{
		ShopGroup prif = groups(PRIF_1, PRIF_2, PRIF_3).get(0);
		assertEquals(PRIF, prif.getShopName());
		assertEquals(90, prif.average());
		assertEquals("every supplier is still listed", suppliers.size(), groups(PRIF_1).size());
	}

	@Test
	public void averagePriceIsNotSkewedByOneOverstockedWorld()
	{
		// 400 at 250, 500 at 0 (not counted, nothing to buy), 40 at 5,000
		ShopGroup prif = groups(row(1, PRIF, "", 250), row(2, PRIF, "", 0), row(3, PRIF, "", 250), row(4, PRIF, "", 5000)).get(0);
		assertEquals(280, prif.averagePrice());
		assertEquals(-1, groups(row(1, PRIF, "", 0)).get(0).averagePrice());
	}

	@Test
	public void oneGoodWorldDoesNotBeatAWellRecordedShop()
	{
		List<ShopGroup> groups = groups(LUNAR_1, PRIF_1, PRIF_2, PRIF_3);
		assertEquals(PRIF, groups.get(0).getShopName());
		assertEquals(LUNAR, groups.get(1).getShopName());
		assertEquals(PRIF, ShopGroup.suggest(groups, true, TestConfig.TUNING).getShopName());
	}

	@Test
	public void theHighestAverageIsSuggested()
	{
		List<ShopGroup> groups = groups(PRIF_1, PRIF_2, PRIF_3, LUNAR_1, row(305, LUNAR, "Lunar Isle", 200), row(306, LUNAR, "Lunar Isle", 30));
		assertEquals(LUNAR, ShopGroup.suggest(groups, true, TestConfig.TUNING).getShopName());
		assertEquals(160, ShopGroup.suggest(groups, true, TestConfig.TUNING).average());
	}

	@Test
	public void nothingIsSuggestedWithoutEnoughWorldsOrStock()
	{
		assertTrue(ShopGroup.suggest(groups(PRIF_1, PRIF_2), true, TestConfig.TUNING) == null);
		assertTrue(ShopGroup.suggest(groups(row(1, PRIF, "", 0), row(2, PRIF, "", 0), row(3, PRIF, "", 0)), true, TestConfig.TUNING) == null);
	}

	@Test
	public void wildernessShopsAreOnlySuggestedWhenDangerIsAllowed()
	{
		List<ShopGroup> groups = groups(row(1, "Battle Runes", "Wilderness", 500), row(2, "Battle Runes", "Wilderness", 500), row(3, "Battle Runes", "Wilderness", 500));
		assertTrue(ShopGroup.suggest(groups, true, TestConfig.TUNING) == null);
		assertEquals("Battle Runes", ShopGroup.suggest(groups, false, TestConfig.TUNING).getShopName());
	}

	@Test
	public void theShopYouAreUsingComesFirst()
	{
		assertEquals(LUNAR, names(LUNAR, LUNAR_1, PRIF_2, PRIF_1).get(0));
		assertEquals(PRIF, names("Some other shop", LUNAR_1, PRIF_2, PRIF_1, PRIF_3).get(0));
	}

	@Test
	public void worldsKeepTheirOrderInsideTheShop()
	{
		assertEquals(Arrays.asList(PRIF_2, PRIF_1), ShopGroup.of(Arrays.asList(PRIF_2, PRIF_1), Arrays.asList(PRIF_2, LUNAR_1, PRIF_1), suppliers, PRIF, TestConfig.TUNING).get(0).getWorlds());
	}

	@Test
	public void shopsTheWikiDoesNotListAreKept()
	{
		StockRow general = new StockRow(301, "Unlisted shop", "", 9, 9, 60, TestConfig.TUNING, false);
		List<ShopGroup> groups = ShopGroup.of(Collections.singletonList(general), Collections.emptyList(), Collections.emptyList(), null, TestConfig.TUNING);
		assertEquals(1, groups.size());
		assertTrue(groups.get(0).getSupply() == null);
	}
}
