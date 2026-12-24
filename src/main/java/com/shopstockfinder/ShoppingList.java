package com.shopstockfinder;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import lombok.Value;

/**
 * Ranks shops, and worlds within each shop, by how much of several items can be bought there at once.
 *
 * Each item scores 0 to 1: the square root of the amount in stock over the biggest usual stock any shop has of it.
 * Every item therefore counts equally, and having some of everything beats having a lot of one thing.
 */
class ShoppingList
{
	/** One shop on one world, with the listed items seen there. */
	@Value
	static class World
	{
		int world;
		String shopName;
		String location;
		/** By item id. Items that were not in the shop are absent. */
		Map<Integer, StockRow> stock;
		/** Sum of the item scores. */
		double share;
		/** The share, trusted less the older the sighting is. */
		double score;
		int ageSeconds;

		int likely(int itemId)
		{
			StockRow row = stock.get(itemId);
			return row == null ? 0 : row.likely();
		}

		int inStock()
		{
			return (int) stock.values().stream().filter(r -> r.likely() > 0).count();
		}

		private static Comparator<World> comparator(SortOrder order)
		{
			Comparator<World> best = Comparator.comparingDouble(World::getScore).reversed()
				.thenComparingInt(World::getAgeSeconds).thenComparingInt(World::getWorld);
			switch (order)
			{
				case MOST:
					return Comparator.comparingInt(World::inStock).reversed()
						.thenComparing(Comparator.comparingDouble(World::getShare).reversed()).thenComparing(best);
				case NEWEST:
					return Comparator.comparingInt(World::getAgeSeconds).thenComparing(best);
				default:
					return best;
			}
		}
	}

	/** One place to stand, with its worlds in order. */
	@Value
	static class Place
	{
		String shopName;
		String location;
		/** What the shop normally sells from the list, by item id. */
		Map<Integer, ShopCatalog.Supply> sells;
		/** Sum of the item scores when fully stocked. */
		double usualShare;
		List<World> worlds;

		private double averageShare()
		{
			return worlds.stream().mapToDouble(World::getShare).average().orElse(0);
		}

		/** Average likely stock of an item across recorded worlds, counting those that have none. */
		int average(int itemId)
		{
			return (int) Math.round(worlds.stream().mapToInt(w -> w.likely(itemId)).average().orElse(0));
		}

		/** Average price of the next one across recorded worlds that have any, or -1 when not known. */
		int averagePrice(int itemId)
		{
			ShopCatalog.Supply supply = sells.get(itemId);
			return supply == null ? -1 : (int) Math.round(worlds.stream()
				.filter(w -> w.likely(itemId) > 0)
				.mapToInt(w -> supply.priceAt(w.likely(itemId)))
				.average().orElse(-1));
		}
	}

	private final Map<Integer, List<ShopCatalog.Supply>> suppliers = new LinkedHashMap<>();
	private final Map<Integer, Integer> fullStock = new HashMap<>();
	private final boolean avoidWilderness;
	private final Tuning tuning;

	/** @param avoidWilderness never suggest shops there, nor compare other shops with their stock */
	ShoppingList(Collection<ShopCatalog.Item> items, ShopCatalog catalog, boolean avoidWilderness, Tuning tuning)
	{
		this.tuning = tuning;
		this.avoidWilderness = avoidWilderness;
		for (ShopCatalog.Item item : items)
		{
			List<ShopCatalog.Supply> all = catalog.suppliers(item.getId());
			suppliers.put(item.getId(), all);
			List<ShopCatalog.Supply> safe = all.stream()
				.filter(s -> !avoidWilderness || !isWilderness(s.getShop().getLocation())).collect(Collectors.toList());
			fullStock.put(item.getId(), (safe.isEmpty() ? all : safe).stream()
				.mapToInt(ShopCatalog.Supply::getBaseStock).max().orElse(0));
		}
	}

	private boolean hasEnoughWorlds(Place place)
	{
		return place.worlds.size() >= tuning.getWorldsToSuggest();
	}

	private static boolean isWilderness(String location)
	{
		return location.contains("Wilderness");
	}

	private double share(int itemId, int amount)
	{
		return Math.sqrt(Math.min(1, Math.max(0, amount) / (double) Math.max(1, fullStock.get(itemId))));
	}

	/** Joins the sightings of each item into one entry per shop and world, best first. */
	List<World> worlds(Map<Integer, List<StockRow>> rows, SortOrder order)
	{
		Map<String, Map<Integer, StockRow>> byPlace = new LinkedHashMap<>();
		rows.forEach((itemId, found) ->
		{
			for (StockRow row : found)
			{
				// a shop we cannot name has no location either, so nobody could go there
				if (suppliers.containsKey(itemId) && !row.getLocation().isEmpty())
				{
					byPlace.computeIfAbsent(row.getWorld() + " " + row.getShopName(), k -> new HashMap<>())
						.merge(itemId, row, (a, b) -> a.getAgeSeconds() <= b.getAgeSeconds() ? a : b);
				}
			}
		});
		List<World> result = new ArrayList<>();
		for (Map<Integer, StockRow> stock : byPlace.values())
		{
			StockRow any = stock.values().iterator().next();
			int age = stock.values().stream().mapToInt(StockRow::getAgeSeconds).max().orElse(0);
			double share = total(stock, StockRow::likely);
			result.add(new World(any.getWorld(), any.getShopName(), any.getLocation(), stock, share, share * tuning.trust(age), age));
		}
		result.sort(World.comparator(order));
		return result;
	}

	private <T> double total(Map<Integer, T> byItem, ToDoubleFunction<T> amount)
	{
		return byItem.entrySet().stream().mapToDouble(e -> share(e.getKey(), (int) amount.applyAsDouble(e.getValue()))).sum();
	}

	/**
	 * Groups worlds by shop, keeping their order.
	 *
	 * @param current the shop the player last opened, listed first so that they can stay where they are
	 */
	List<Place> places(List<World> worlds, @Nullable String current)
	{
		Map<String, String> locations = new LinkedHashMap<>();
		Map<String, Map<Integer, ShopCatalog.Supply>> sells = new HashMap<>();
		suppliers.forEach((itemId, supplies) -> supplies.forEach(s ->
		{
			locations.put(s.getShop().getName(), s.getShop().getLocation());
			sells.computeIfAbsent(s.getShop().getName(), k -> new HashMap<>()).put(itemId, s);
		}));
		worlds.forEach(w -> locations.putIfAbsent(w.getShopName(), w.getLocation()));

		List<Place> result = new ArrayList<>();
		locations.forEach((shop, location) ->
		{
			Map<Integer, ShopCatalog.Supply> sold = sells.getOrDefault(shop, new HashMap<>());
			result.add(new Place(shop, location, sold, total(sold, ShopCatalog.Supply::getBaseStock),
				worlds.stream().filter(w -> w.getShopName().equals(shop)).collect(Collectors.toList())));
		});
		result.sort(Comparator.comparing((Place p) -> !p.shopName.equals(current))
			.thenComparing(p -> !hasEnoughWorlds(p))
			.thenComparing(Comparator.comparingDouble(Place::averageShare).reversed())
			.thenComparing(Comparator.comparingDouble(Place::getUsualShare).reversed()));
		return result;
	}

	/** The place that averages the most of the whole list, among those seen on enough worlds, or null. */
	@Nullable
	Place suggest(List<Place> places)
	{
		return places.stream()
			.filter(p -> hasEnoughWorlds(p) && p.averageShare() > 0)
			.filter(p -> !avoidWilderness || !isWilderness(p.location))
			.max(Comparator.comparingDouble(Place::averageShare))
			.orElse(null);
	}
}
