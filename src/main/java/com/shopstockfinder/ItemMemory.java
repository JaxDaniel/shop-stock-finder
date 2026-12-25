package com.shopstockfinder;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import javax.annotation.Nullable;
import lombok.extern.slf4j.Slf4j;

/** Favorites, the shopping list, recent searches and purchases. Saved in RuneLite's settings; purchases are kept per account. */
@Slf4j
class ItemMemory
{
	/** The server refuses to look up more items than this at once. */
	static final int SERVER_LIMIT = 20;

	static final String FAVORITES = "favorites";
	static final String SHOPPING_LIST = "shoppingList";
	private static final String RECENT = "recentSearches";
	private static final String PURCHASES = "purchases";
	private static final Type ITEMS = new TypeToken<List<ShopCatalog.Item>>()
	{
	}.getType();
	private static final Type PURCHASE_LIST = new TypeToken<List<Purchase>>()
	{
	}.getType();

	interface Store
	{
		@Nullable
		String get(String key);

		void set(String key, String value);
	}

	private final Gson gson;
	private final Store shared;
	private final Store account;
	private final ShopStockConfig config;
	private List<ShopCatalog.Item> favorites;
	private List<ShopCatalog.Item> shoppingList;
	private List<ShopCatalog.Item> recent;
	private List<Purchase> purchases;

	ItemMemory(Gson gson, Store shared, Store account, ShopStockConfig config)
	{
		this.config = config;
		this.gson = gson;
		this.shared = shared;
		this.account = account;
		loadShared();
		loadAccount();
	}

	/** Call after switching RuneLite profile. */
	void loadShared()
	{
		favorites = load(shared, FAVORITES, ITEMS);
		shoppingList = load(shared, SHOPPING_LIST, ITEMS);
		trim(shoppingList, SERVER_LIMIT);
		recent = load(shared, RECENT, ITEMS);
	}

	/** Call after switching account. */
	void loadAccount()
	{
		purchases = load(account, PURCHASES, PURCHASE_LIST);
	}

	private <T> List<T> load(Store store, String key, Type type)
	{
		String json = store.get(key);
		List<T> list = null;
		try
		{
			list = json == null ? null : gson.fromJson(json, type);
		}
		catch (JsonParseException e)
		{
			log.debug("Ignoring unreadable {}", key, e);
		}
		List<T> result = list == null ? new ArrayList<>() : new ArrayList<>(list);
		result.removeIf(Objects::isNull);
		return result;
	}

	List<ShopCatalog.Item> getFavorites()
	{
		return Collections.unmodifiableList(favorites);
	}

	/** Newest first, without the favorites, which are listed separately. */
	List<ShopCatalog.Item> getRecent()
	{
		List<ShopCatalog.Item> result = new ArrayList<>(recent);
		trim(result, config.maxRecent());
		result.removeIf(i -> isFavorite(i.getId()));
		return result;
	}

	/** Newest first, one per item. */
	List<Purchase> getPurchases()
	{
		return Collections.unmodifiableList(purchases.subList(0, Math.min(purchases.size(), config.maxPurchases())));
	}

	boolean isFavorite(int itemId)
	{
		return favorites.stream().anyMatch(i -> i.getId() == itemId);
	}

	void toggleFavorite(ShopCatalog.Item item)
	{
		if (!favorites.removeIf(i -> i.getId() == item.getId()))
		{
			favorites.add(item);
		}
		shared.set(FAVORITES, gson.toJson(favorites));
	}

	List<ShopCatalog.Item> getShoppingList()
	{
		return Collections.unmodifiableList(shoppingList);
	}

	boolean isListed(int itemId)
	{
		return shoppingList.stream().anyMatch(i -> i.getId() == itemId);
	}

	/** A list that is already longer, because the setting was lowered, keeps its items. */
	int maxListed()
	{
		return Math.min(SERVER_LIMIT, config.maxListed());
	}

	/** Adds or removes an item. Does nothing when the list is full. */
	void toggleListed(ShopCatalog.Item item)
	{
		if (!shoppingList.removeIf(i -> i.getId() == item.getId()) && shoppingList.size() < maxListed())
		{
			shoppingList.add(item);
		}
		shared.set(SHOPPING_LIST, gson.toJson(shoppingList));
	}

	void clearShoppingList()
	{
		shoppingList.clear();
		shared.set(SHOPPING_LIST, gson.toJson(shoppingList));
	}

	void searched(ShopCatalog.Item item)
	{
		recent.removeIf(i -> i.getId() == item.getId());
		recent.add(0, item);
		trim(recent, config.maxRecent());
		shared.set(RECENT, gson.toJson(recent));
	}

	void clearRecent()
	{
		recent.clear();
		shared.set(RECENT, gson.toJson(recent));
	}

	void bought(Purchase purchase)
	{
		Purchase last = lastPurchase(purchase.getItemId());
		Purchase entry = purchase;
		if (last != null)
		{
			purchases.remove(last);
			if (last.getWorld() == purchase.getWorld() && Objects.equals(last.getShopName(), purchase.getShopName())
				&& purchase.getTime() - last.getTime() <= config.sameTripMinutes() * 60_000L)
			{
				entry = new Purchase(purchase.getItemId(), purchase.getItemName(), last.getQuantity() + purchase.getQuantity(),
					purchase.getShopName(), purchase.getWorld(), purchase.getTime());
			}
		}
		purchases.add(0, entry);
		trim(purchases, config.maxPurchases());
		account.set(PURCHASES, gson.toJson(purchases));
	}

	void clearPurchases()
	{
		purchases.clear();
		account.set(PURCHASES, gson.toJson(purchases));
	}

	@Nullable
	Purchase lastPurchase(int itemId)
	{
		return purchases.stream().filter(p -> p.getItemId() == itemId).findFirst().orElse(null);
	}

	private static void trim(List<?> list, int max)
	{
		while (list.size() > max)
		{
			list.remove(list.size() - 1);
		}
	}
}
