package com.shopstockfinder;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.Value;
import net.runelite.api.Skill;

/** Shops, their usual stock and restock times, bundled from the OSRS Wiki by tools/build-catalog.mjs. */
class ShopCatalog
{
	private static class Data
	{
		private List<String> currencies;
		private Map<Integer, String> items;
		private List<Shop> shops;
	}

	/**
	 * Some shops sell the cape for 99 in a skill. Players with that level get their own copy of the shop, and a different
	 * one once they have a second 99. The copies look alike, but do not share stock.
	 */
	enum Copy
	{
		REGULAR,
		CAPE,
		TRIMMED
	}

	static class Shop
	{
		private String name;
		private List<String> titles;
		private String location;
		private List<int[]> items;
		/** The skill whose cape is sold here, or null for ordinary shops. */
		private Skill skill;
		private Copy copy;

		String getName()
		{
			return name;
		}

		String getLocation()
		{
			return location;
		}

		private boolean isFor(Set<Skill> mastered)
		{
			return skill == null || copy == (!mastered.contains(skill) ? Copy.REGULAR : mastered.size() == 1 ? Copy.CAPE : Copy.TRIMMED);
		}

		/** {item id, usual stock or -1, restock ticks or 0, value or -1, price multiplier, price delta, currency}, or null. */
		private int[] line(int itemId)
		{
			for (int[] line : items)
			{
				if (line[0] == itemId)
				{
					return line;
				}
			}
			return null;
		}
	}

	@Value
	static class Item
	{
		int id;
		String name;
	}

	@Value
	static class Supply
	{
		Shop shop;
		int baseStock;
		int restockTicks;
		int value;
		int multiplier;
		int delta;
		String currency;

		/** Price of the next item when the shop holds this many, or -1 when not known. Prices rise as stock drops. */
		int priceAt(int stock)
		{
			if (value < 0)
			{
				return -1;
			}
			long missing = baseStock < 0 ? 0 : (long) baseStock - stock;
			long permille = Math.max(MIN_PERMILLE, multiplier + delta * missing);
			return (int) Math.min(Integer.MAX_VALUE, Math.max(1, value * permille / 1000));
		}
	}

	private static final int MIN_PERMILLE = 100;

	private final Data data;
	private final Map<String, Shop> byName = new HashMap<>();
	private final Map<String, List<Shop>> byTitle = new HashMap<>();
	/** Only used on the Swing thread. */
	private Set<Skill> mastered = EnumSet.noneOf(Skill.class);

	private ShopCatalog(Data data)
	{
		this.data = data;
		for (Shop shop : data.shops)
		{
			byName.put(shop.name, shop);
			for (String title : shop.titles)
			{
				byTitle.computeIfAbsent(normalize(title), k -> new ArrayList<>()).add(shop);
			}
		}
	}

	static ShopCatalog load(Gson gson) throws IOException
	{
		try (InputStream in = ShopCatalog.class.getResourceAsStream("catalog.json"))
		{
			if (in == null)
			{
				throw new IOException("catalog.json is missing");
			}
			return new ShopCatalog(gson.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), Data.class));
		}
	}

	private static String normalize(String s)
	{
		return s.toLowerCase(Locale.ENGLISH).replaceAll("[^a-z0-9]", "");
	}

	/** Matching items: exact name first, then names that start with the text, then the rest. */
	List<Item> search(String text, int limit)
	{
		String query = text.trim().toLowerCase(Locale.ENGLISH);
		if (query.isEmpty())
		{
			return new ArrayList<>();
		}
		return data.items.entrySet().stream()
			.filter(e -> e.getValue().toLowerCase(Locale.ENGLISH).contains(query))
			.map(e -> new Item(e.getKey(), e.getValue()))
			.sorted(Comparator
				.comparingInt((Item i) ->
				{
					String name = i.getName().toLowerCase(Locale.ENGLISH);
					return name.equals(query) ? 0 : name.startsWith(query) ? 1 : 2;
				})
				.thenComparing(Item::getName))
			.limit(limit)
			.collect(Collectors.toList());
	}

	/**
	 * Finds the shop for an in-game window title. Shops sharing a title are told apart by what they sell, and then by
	 * what is missing, since a shop shows everything it normally sells even when it has run out. Items that players sold
	 * to the shop say nothing about which one it is.
	 */
	Shop identify(String title, Collection<Integer> itemIds)
	{
		Shop best = null;
		long bestShared = 0;
		long bestMissing = 0;
		boolean tied = false;
		for (Shop shop : byTitle.getOrDefault(normalize(title), new ArrayList<>()))
		{
			long shared = itemIds.stream().filter(id -> shop.line(id) != null).count();
			long missing = shop.items.size() - shared;
			if (shared > bestShared || shared > 0 && shared == bestShared && missing < bestMissing)
			{
				best = shop;
				bestShared = shared;
				bestMissing = missing;
				tied = false;
			}
			else if (shared == bestShared && missing == bestMissing)
			{
				tied = true;
			}
		}
		return tied ? null : best;
	}

	/** Shops this player can use that normally sell an item, biggest usual stock first. */
	List<Supply> suppliers(int itemId)
	{
		List<Supply> result = new ArrayList<>();
		for (Shop shop : data.shops)
		{
			int[] line = shop.line(itemId);
			if (line != null && shop.isFor(mastered))
			{
				result.add(supply(shop, line));
			}
		}
		result.sort(Comparator.comparingInt(Supply::getBaseStock).reversed());
		return result;
	}

	Supply supply(String shopName, int itemId)
	{
		Shop shop = shopName == null ? null : byName.get(shopName);
		int[] line = shop == null ? null : shop.line(itemId);
		return line == null ? null : supply(shop, line);
	}

	/** Whether getting to a shop means going into the Wilderness. The wiki names the nearest landmark for some. */
	static boolean isWilderness(String shopName, String location)
	{
		return location.contains("Wilderness") || location.equals("Mage Arena") || shopName.contains("Wilderness Cape Shop");
	}

	private Supply supply(Shop shop, int[] line)
	{
		return new Supply(shop, line[1], line[2], line[3], line[4], line[5], data.currencies.get(line[6]));
	}

	/** The skills in which the player has reached 99, which decide the copy of a skillcape shop that they get. */
	void setMastered(Set<Skill> skills)
	{
		mastered = skills;
	}

	/** False for the copies of a shop that other players get. Shops that are not in the catalog are assumed usable. */
	boolean isUsable(String shopName)
	{
		Shop shop = byName(shopName);
		return shop == null || shop.isFor(mastered);
	}

	Shop byName(String shopName)
	{
		return shopName == null ? null : byName.get(shopName);
	}
}
