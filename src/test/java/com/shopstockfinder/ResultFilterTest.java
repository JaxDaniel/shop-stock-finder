package com.shopstockfinder;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.stream.Collectors;
import net.runelite.http.api.worlds.World;
import net.runelite.http.api.worlds.WorldType;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class ResultFilterTest
{
	private static final StockRow FRESH = new StockRow(301, "Prif", "", 200, 200, 60, TestConfig.TUNING, false);
	private static final StockRow OLD_FULL = new StockRow(302, "Prif", "", 250, 250, 4 * 3600, TestConfig.TUNING, false);
	private static final StockRow EMPTY = new StockRow(303, "Lunar", "", 0, 0, 10, TestConfig.TUNING, false);
	private static final StockRow RESTOCKING = new StockRow(304, "Lunar", "", 0, 100, 1800, TestConfig.TUNING, false);
	private static final StockRow PVP = new StockRow(305, "Prif", "", 240, 240, 30, TestConfig.TUNING, false);
	private static final StockRow TOTAL = new StockRow(306, "Prif", "", 245, 245, 30, TestConfig.TUNING, false);

	private static List<Integer> worlds(SortOrder order, String shop, int minimum, boolean hideDangerous, int total)
	{
		return new ResultFilter(order, shop, minimum, hideDangerous, total, 700)
			.apply(Arrays.asList(EMPTY, OLD_FULL, PVP, RESTOCKING, FRESH, TOTAL), id -> id == 305
				? new WorldInfo("PvP", true, false, true, 0) : id == 306 ? new WorldInfo("2200 total", false, false, true, 2200) : WorldInfo.UNKNOWN)
			.stream().map(StockRow::getWorld).collect(Collectors.toList());
	}

	@Test
	public void bestPrefersFreshStockOverSlightlyMoreOldStock()
	{
		assertEquals(Arrays.asList(301, 302, 304, 303), worlds(SortOrder.BEST, null, 0, true, 1500));
	}

	@Test
	public void otherOrders()
	{
		assertEquals(Arrays.asList(302, 301, 304, 303), worlds(SortOrder.MOST, null, 0, true, 1500));
		assertEquals(Arrays.asList(303, 301, 304, 302), worlds(SortOrder.NEWEST, null, 0, true, 1500));
	}

	@Test
	public void filtersByShopAndLikelyStock()
	{
		assertEquals(Arrays.asList(304, 303), worlds(SortOrder.BEST, "Lunar", 0, true, 1500));
		assertEquals(Arrays.asList(301, 302, 304), worlds(SortOrder.BEST, null, 50, true, 1500));
		assertTrue(worlds(SortOrder.BEST, null, 51, true, 1500).stream().noneMatch(w -> w == 304));
	}

	@Test
	public void worldsYouCannotOrWillNotJoinAreHidden()
	{
		assertTrue(worlds(SortOrder.BEST, null, 0, false, 1500).contains(305));
		assertTrue(worlds(SortOrder.BEST, null, 0, true, 2200).contains(306));
		assertTrue("unknown level hides nothing", worlds(SortOrder.BEST, null, 0, true, 0).contains(306));
	}

	@Test
	public void worldDetailsAreReadFromTheWorldList()
	{
		WorldInfo total = WorldInfo.of(World.builder().id(618).activity("2350 skill total")
			.types(EnumSet.of(WorldType.MEMBERS, WorldType.SKILL_TOTAL)).build());
		assertEquals(2350, total.getRequiredTotal());
		assertEquals("2350+", total.getNote());
		assertTrue(WorldInfo.of(World.builder().id(474).activity("High Risk World")
			.types(EnumSet.of(WorldType.MEMBERS, WorldType.HIGH_RISK)).build()).isDangerous());
	}

	@Test
	public void freeWorldsCountOnlyFreeSkills()
	{
		List<StockRow> rows = Arrays.asList(FRESH);
		ResultFilter filter = new ResultFilter(SortOrder.BEST, null, 0, true, 800, 600);
		assertTrue(filter.apply(rows, id -> new WorldInfo("750+", false, false, false, 750)).isEmpty());
		assertEquals(rows, filter.apply(rows, id -> new WorldInfo("750+", false, false, true, 750)));
	}

	@Test
	public void separateGamesAreRecognised()
	{
		assertTrue(WorldInfo.of(World.builder().id(345).types(EnumSet.of(WorldType.MEMBERS, WorldType.DEADMAN)).build()).isSeparateGame());
		assertFalse(WorldInfo.of(World.builder().id(512).types(EnumSet.of(WorldType.MEMBERS)).build()).isSeparateGame());
	}
}
