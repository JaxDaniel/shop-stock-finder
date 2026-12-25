package com.shopstockfinder;

import com.google.gson.Gson;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import org.junit.Test;

public class ShoppingListTest
{
	private static final String PRIF = "Amlodd's Magical Supplies";
	private static final String LUNAR = "Baba Yaga's Magic Shop.";
	private static final int BLOOD = 565;
	private static final int DEATH = 560;
	private static final int BUCKET = 1925;
	private final Map<Integer, List<StockRow>> rows = new HashMap<>();
	private ShopCatalog catalog;
	private ShoppingList list;

	@Before
	public void load() throws Exception
	{
		catalog = ShopCatalog.load(new Gson());
		list = list(true, BLOOD, DEATH);
	}

	private ShoppingList list(boolean avoidWilderness, Integer... ids)
	{
		return new ShoppingList(Arrays.stream(ids).map(id -> new ShopCatalog.Item(id, "Item " + id)).collect(Collectors.toList()),
			catalog, avoidWilderness, TestConfig.TUNING);
	}

	private void saw(int world, String shop, int item, int stock, int age)
	{
		rows.merge(item, Collections.singletonList(new StockRow(world, shop, catalog.byName(shop).getLocation(), stock, stock, age, TestConfig.TUNING, false)),
			(a, b) -> java.util.stream.Stream.concat(a.stream(), b.stream()).collect(Collectors.toList()));
	}

	private void saw(int world, String shop, int blood, int death)
	{
		saw(world, shop, BLOOD, blood, 60);
		saw(world, shop, DEATH, death, 60);
	}

	private List<Integer> worlds(SortOrder order)
	{
		return list.worlds(rows, order).stream().map(ShoppingList.World::getWorld).collect(Collectors.toList());
	}

	@Test
	public void havingBothItemsBeatsAHugePileOfOne()
	{
		saw(301, PRIF, 5000, 0);
		saw(302, PRIF, 200, 200);
		saw(303, PRIF, 0, 0);
		assertEquals(Arrays.asList(302, 301, 303), worlds(SortOrder.BEST));
		ShoppingList.World best = list.worlds(rows, SortOrder.BEST).get(0);
		assertEquals(2, best.inStock());
		assertEquals(200, best.likely(DEATH));
		assertEquals(1, list.worlds(rows, SortOrder.BEST).get(1).inStock());
	}

	@Test
	public void sortOrdersApplyToTheWholeList()
	{
		saw(301, PRIF, BLOOD, 250, 30);
		saw(302, PRIF, BLOOD, 20, 3600);
		saw(302, PRIF, DEATH, 20, 3600);
		assertEquals(Arrays.asList(302, 301), worlds(SortOrder.MOST));
		assertEquals(Arrays.asList(301, 302), worlds(SortOrder.NEWEST));
		assertEquals(Arrays.asList(301, 302), worlds(SortOrder.BEST));
	}

	@Test
	public void placesAreRankedByAverageAcrossTheListWithTheCurrentShopFirst()
	{
		for (int world = 301; world <= 303; world++)
		{
			saw(world, PRIF, 100, 100);
			saw(world, LUNAR, 200, 200);
		}
		List<ShoppingList.World> worlds = list.worlds(rows, SortOrder.BEST);
		assertEquals(LUNAR, list.places(worlds, null).get(0).getShopName());
		List<ShoppingList.Place> places = list.places(worlds, PRIF);
		assertEquals(PRIF, places.get(0).getShopName());
		assertEquals("the suggestion ignores where you are", LUNAR, list.suggest(places).getShopName());
		assertEquals(100, places.get(0).average(BLOOD));
		assertEquals(460, places.get(0).averagePrice(BLOOD));
		assertEquals(-1, places.get(0).averagePrice(BUCKET));
	}

	@Test
	public void nothingIsSuggestedFromTooFewWorlds()
	{
		saw(301, PRIF, 100, 100);
		saw(302, PRIF, 100, 100);
		assertNull(list.suggest(list.places(list.worlds(rows, SortOrder.BEST), null)));
	}

	@Test
	public void unseenPlacesSellingMoreOfTheListComeFirst()
	{
		List<ShoppingList.Place> places = list.places(Collections.emptyList(), null);
		assertEquals(2, places.get(0).getSells().size());
		assertTrue(places.stream().anyMatch(p -> p.getShopName().equals(PRIF)));
		assertEquals("a shop is listed once", places.size(), places.stream().map(ShoppingList.Place::getShopName).distinct().count());
	}

	@Test
	public void wildernessShopsAreOnlySuggestedWhenDangerIsAllowed()
	{
		for (int world = 301; world <= 303; world++)
		{
			saw(world, "Battle Runes", 500, 500);
			saw(world, PRIF, 50, 50);
		}
		assertEquals(PRIF, list.suggest(list.places(list.worlds(rows, SortOrder.BEST), null)).getShopName());
		ShoppingList brave = list(false, BLOOD, DEATH);
		assertEquals("Battle Runes", brave.suggest(brave.places(brave.worlds(rows, SortOrder.BEST), null)).getShopName());
	}

	@Test
	public void theSameWorldInAnotherShopIsKeptApart()
	{
		saw(301, PRIF, 100, 0);
		saw(301, LUNAR, 0, 100);
		List<ShoppingList.World> worlds = list.worlds(rows, SortOrder.BEST);
		assertEquals(2, worlds.size());
		assertNotEquals(worlds.get(0).getShopName(), worlds.get(1).getShopName());
	}
}
