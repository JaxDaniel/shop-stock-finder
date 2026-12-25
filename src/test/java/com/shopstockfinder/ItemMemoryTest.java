package com.shopstockfinder;

import com.google.gson.Gson;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class ItemMemoryTest
{
	private static final ShopCatalog.Item BLOOD = new ShopCatalog.Item(565, "Blood rune");
	private static final ShopCatalog.Item DEATH = new ShopCatalog.Item(560, "Death rune");
	private final MapStore shared = new MapStore();
	private MapStore account = new MapStore();
	private ShopStockConfig config = new TestConfig();

	private static class MapStore implements ItemMemory.Store
	{
		private final Map<String, String> values = new HashMap<>();

		@Override
		public String get(String key)
		{
			return values.get(key);
		}

		@Override
		public void set(String key, String value)
		{
			values.put(key, value);
		}
	}

	private ItemMemory open()
	{
		return new ItemMemory(new Gson(), shared, account, config);
	}

	private static Purchase buy(int quantity, int world, long time)
	{
		return new Purchase(565, "Blood rune", quantity, "Prif", world, time);
	}

	private static List<Integer> ids(List<ShopCatalog.Item> items)
	{
		return items.stream().map(ShopCatalog.Item::getId).collect(Collectors.toList());
	}

	@Test
	public void everythingSurvivesARestart()
	{
		ItemMemory memory = open();
		memory.toggleFavorite(DEATH);
		memory.searched(BLOOD);
		memory.bought(buy(50, 512, 1000));
		ItemMemory again = open();
		assertEquals(Collections.singletonList(DEATH), again.getFavorites());
		assertEquals(Collections.singletonList(BLOOD), again.getRecent());
		assertEquals(50, again.lastPurchase(565).getQuantity());
	}

	@Test
	public void recentSearchesAreNewestFirstWithoutRepeatsOrFavorites()
	{
		ItemMemory memory = open();
		for (int i = 0; i < 12; i++)
		{
			memory.searched(new ShopCatalog.Item(i, "Item " + i));
		}
		memory.searched(new ShopCatalog.Item(9, "Item 9"));
		assertEquals(Arrays.asList(9, 11, 10, 8, 7, 6, 5, 4), ids(memory.getRecent()));
		memory.toggleFavorite(new ShopCatalog.Item(11, "Item 11"));
		assertEquals(Arrays.asList(9, 10, 8, 7, 6, 5, 4), ids(memory.getRecent()));
		memory.toggleFavorite(new ShopCatalog.Item(11, "Item 11"));
		assertTrue(memory.getFavorites().isEmpty());
	}

	@Test
	public void buyingAgainOnTheSameTripAddsUp()
	{
		ItemMemory memory = open();
		memory.bought(buy(50, 512, 0));
		memory.bought(buy(50, 512, 60_000));
		assertEquals(100, memory.lastPurchase(565).getQuantity());
		memory.bought(buy(10, 330, 120_000));
		assertEquals("another world starts over", 10, memory.lastPurchase(565).getQuantity());
		memory.bought(buy(5, 330, 120_000 + config.sameTripMinutes() * 60_000L + 1));
		assertEquals("so does a later trip", 5, memory.lastPurchase(565).getQuantity());
		assertEquals(1, memory.getPurchases().size());
	}

	@Test
	public void purchasesBelongToTheAccount()
	{
		MapStore other = new MapStore();
		MapStore[] current = {account};
		ItemMemory memory = new ItemMemory(new Gson(), shared, new ItemMemory.Store()
		{
			@Override
			public String get(String key)
			{
				return current[0].get(key);
			}

			@Override
			public void set(String key, String value)
			{
				current[0].set(key, value);
			}
		}, config);
		memory.bought(buy(50, 512, 0));
		current[0] = other;
		memory.loadAccount();
		assertNull(memory.lastPurchase(565));
	}

	@Test
	public void theShoppingListIsKeptInOrderAndLimited()
	{
		ItemMemory memory = open();
		memory.toggleListed(DEATH);
		memory.toggleListed(BLOOD);
		assertEquals(Arrays.asList(560, 565), ids(open().getShoppingList()));
		memory.toggleListed(DEATH);
		assertEquals(Collections.singletonList(BLOOD), open().getShoppingList());
		for (int i = 0; i < 20; i++)
		{
			memory.toggleListed(new ShopCatalog.Item(i, "Item " + i));
		}
		assertEquals(config.maxListed(), memory.getShoppingList().size());
		memory.clearShoppingList();
		assertTrue(open().getShoppingList().isEmpty());
	}

	@Test
	public void loweringTheLimitsHidesHistoryButKeepsTheShoppingList()
	{
		ItemMemory memory = open();
		for (int i = 0; i < 5; i++)
		{
			memory.toggleListed(new ShopCatalog.Item(i, "Item " + i));
			memory.searched(new ShopCatalog.Item(i, "Item " + i));
		}
		memory.bought(buy(50, 512, 1000));
		config = new TestConfig()
		{
			@Override
			public int maxListed()
			{
				return 2;
			}

			@Override
			public int maxRecent()
			{
				return 3;
			}

			@Override
			public int maxPurchases()
			{
				return 0;
			}
		};
		ItemMemory smaller = open();
		assertEquals(5, smaller.getShoppingList().size());
		smaller.toggleListed(BLOOD);
		assertEquals("a full list takes no more", 5, smaller.getShoppingList().size());
		assertEquals(3, smaller.getRecent().size());
		assertTrue(smaller.getPurchases().isEmpty());
	}

	@Test
	public void damagedSettingsAreIgnored()
	{
		shared.set("favorites", "{not json");
		shared.set("recentSearches", "[null]");
		assertTrue(open().getFavorites().isEmpty());
		assertTrue(open().getRecent().isEmpty());
	}

	@Test
	public void anotherProfileKeepsItsOwnLists()
	{
		ItemMemory memory = open();
		memory.toggleFavorite(BLOOD);
		memory.toggleListed(BLOOD);
		// RuneLite now reads and writes the other profile
		shared.values.clear();
		shared.set(ItemMemory.FAVORITES, "[{\"id\":560,\"name\":\"Death rune\"}]");
		memory.loadShared();
		assertEquals(Collections.singletonList(560), ids(memory.getFavorites()));
		assertTrue(memory.getShoppingList().isEmpty());
	}
}
