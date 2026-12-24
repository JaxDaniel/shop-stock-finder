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
	static final int MAX_RECENT = 8;
	/** The server answers for up to 20 items at once. */
	static final int MAX_LISTED = 12;
	static final int MAX_PURCHASES = 8;
	/** Buying the same item again this soon adds to the earlier purchase. */
	static final long SAME_TRIP_MILLIS = 10 * 60 * 1000;

	private static final String FAVORITES = "favorites";
	private static final String SHOPPING_LIST = "shoppingList";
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
	private final List<ShopCatalog.Item> favorites;
	private final List<ShopCatalog.Item> shoppingList;
	private final List<ShopCatalog.Item> recent;
	private List<Purchase> purchases;

	ItemMemory(Gson gson, Store shared, Store account)
	{
		this.gson = gson;
		this.shared = shared;
		this.account = account;
		favorites = load(shared, FAVORITES, ITEMS);
		shoppingList = load(shared, SHOPPING_LIST, ITEMS);
		trim(shoppingList, MAX_LISTED);
		recent = load(shared, RECENT, ITEMS);
		loadAccount();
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
		result.removeIf(i -> isFavorite(i.getId()));
		return result;
	}

	/** Newest first, one per item. */
	List<Purchase> getPurchases()
	{
		return Collections.unmodifiableList(purchases);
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

	/** Adds or removes an item. Does nothing when the list is full. */
	void toggleListed(ShopCatalog.Item item)
	{
		if (!shoppingList.removeIf(i -> i.getId() == item.getId()) && shoppingList.size() < MAX_LISTED)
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
		trim(recent, MAX_RECENT);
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
				&& purchase.getTime() - last.getTime() <= SAME_TRIP_MILLIS)
			{
				entry = new Purchase(purchase.getItemId(), purchase.getItemName(), last.getQuantity() + purchase.getQuantity(),
					purchase.getShopName(), purchase.getWorld(), purchase.getTime());
			}
		}
		purchases.add(0, entry);
		trim(purchases, MAX_PURCHASES);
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
