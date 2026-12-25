package com.shopstockfinder;

import com.google.gson.Gson;
import com.google.inject.Provides;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.World;
import net.runelite.api.WorldType;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.WorldService;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.Text;
import net.runelite.client.util.WorldUtil;
import net.runelite.http.api.worlds.WorldResult;

@Slf4j
@PluginDescriptor(
	name = "Shop Stock Finder",
	description = "Find which world or shop has the item you want, using stock seen by other players",
	tags = {"shop", "stock", "store", "world", "hop", "crowdsourcing", "runes", "ironman"}
)
public class ShopStockPlugin extends Plugin
{
	/** Worlds whose shops have nothing to do with the normal game. */
	private static final Set<WorldType> SEPARATE_GAMES = EnumSet.of(
		WorldType.DEADMAN, WorldType.SEASONAL, WorldType.TOURNAMENT_WORLD, WorldType.BETA_WORLD, WorldType.NOSAVE_MODE,
		WorldType.QUEST_SPEEDRUNNING, WorldType.FRESH_START_WORLD, WorldType.LAST_MAN_STANDING, WorldType.PVP_ARENA);

	/** Settings that need a new lookup. The panel handles its own filters. */
	private static final Set<String> LOOKUP_SETTINGS = Set.of("shareStock", "maxAge", "stockServer", "restockPercent", "trustHours");

	/** Settings that only change what is drawn. */
	private static final Set<String> DISPLAY_SETTINGS = Set.of(
		"worldsPerShop", "maxWorlds", "maxRecent", "maxPurchases", "worldsToSuggest", "maxListed");

	private static final int SAVE_DELAY_MILLIS = 1000;

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private ShopStockConfig config;

	@Inject
	private StockClient stockClient;

	@Inject
	private ItemManager itemManager;

	@Inject
	private WorldService worldService;

	@Inject
	private Gson gson;

	@Inject
	private ConfigManager configManager;

	@Inject
	private ScheduledExecutorService executor;

	private ScheduledFuture<?> pendingSave;

	private final ShopCapture capture = new ShopCapture();
	private final PurchaseTracker purchases = new PurchaseTracker();
	private ShopCatalog catalog;
	private ShopStockPanel panel;
	private NavigationButton navigationButton;
	private AccountGroup group;
	private int totalLevel;
	private int currentWorld;
	/** Set only by the player clicking a world, and used once. */
	private World hopTarget;
	private int hopAttempts;
	private int world;
	private boolean normalWorld;
	private String title;

	@Provides
	ShopStockConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(ShopStockConfig.class);
	}

	@Override
	protected void startUp() throws IOException
	{
		catalog = ShopCatalog.load(gson);
		ItemMemory memory = new ItemMemory(gson, new ItemMemory.Store()
		{
			@Override
			public String get(String key)
			{
				return configManager.getConfiguration(ShopStockConfig.GROUP, key);
			}

			@Override
			public void set(String key, String value)
			{
				configManager.setConfiguration(ShopStockConfig.GROUP, key, value);
			}
		}, new ItemMemory.Store()
		{
			@Override
			public String get(String key)
			{
				return configManager.getRSProfileConfiguration(ShopStockConfig.GROUP, key);
			}

			@Override
			public void set(String key, String value)
			{
				configManager.setRSProfileConfiguration(ShopStockConfig.GROUP, key, value);
			}
		}, config);
		panel = new ShopStockPanel(catalog, memory, stockClient, config, itemManager, worldService, this::requestHop);
		BufferedImage icon = ImageUtil.loadImageResource(ShopStockPlugin.class, "icon.png");
		navigationButton = NavigationButton.builder()
			.tooltip("Shop Stock Finder")
			.icon(icon)
			.priority(8)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navigationButton);
		group = null;
		totalLevel = 0;
		currentWorld = 0;
	}

	@Override
	protected void shutDown()
	{
		cancelSave();
		// either can be missing if starting up failed
		if (navigationButton != null)
		{
			clientToolbar.removeNavigation(navigationButton);
		}
		if (panel != null)
		{
			panel.shutDown();
		}
		clientThread.invoke(() ->
		{
			capture.closed();
			purchases.closed();
			hopTarget = null;
		});
		panel = null;
		navigationButton = null;
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		int id = event.getContainerId();
		if (id == InventoryID.INV)
		{
			recordPurchases();
			return;
		}
		if (event.getItemContainer() == null || id == InventoryID.WORN || id == InventoryID.BANK)
		{
			return;
		}
		Map<Integer, Integer> contents = new HashMap<>();
		for (Item item : event.getItemContainer().getItems())
		{
			if (item.getId() >= 0)
			{
				contents.merge(item.getId(), Math.max(0, item.getQuantity()), Integer::sum);
			}
		}
		if (!contents.isEmpty())
		{
			capture.containerChanged(id, contents, client.getTickCount());
		}
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded event)
	{
		if (event.getGroupId() == InterfaceID.SHOPMAIN)
		{
			reportIfChanged();
			capture.opened(client.getTickCount());
			purchases.opened(inventory());
			title = null;
		}
	}

	@Subscribe
	public void onWidgetClosed(WidgetClosed event)
	{
		if (event.getGroupId() == InterfaceID.SHOPMAIN)
		{
			reportIfChanged();
			capture.closed();
			purchases.closed();
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		GameState state = event.getGameState();
		if (state != GameState.LOGGED_IN && state != GameState.LOADING)
		{
			hopTarget = null;
		}
		if (state == GameState.HOPPING || state == GameState.LOGIN_SCREEN || state == GameState.CONNECTION_LOST)
		{
			// uses the world remembered while the shop was open, not the one being joined
			reportIfChanged();
			capture.closed();
			purchases.closed();
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		AccountGroup current = AccountGroup.fromVarbit(client.getVarbitValue(VarbitID.IRONMAN));
		int total = client.getTotalLevel();
		if (current != group || total != totalLevel)
		{
			group = current;
			totalLevel = total;
			ShopStockPanel target = panel;
			SwingUtilities.invokeLater(() -> target.setAccount(current, total));
		}
		if (client.getWorld() != currentWorld)
		{
			currentWorld = client.getWorld();
			int here = currentWorld;
			ShopStockPanel target = panel;
			SwingUtilities.invokeLater(() -> target.setCurrentWorld(here));
		}
		continueHop();
		if (!capture.isOpen())
		{
			return;
		}
		world = client.getWorld();
		normalWorld = Collections.disjoint(client.getWorldType(), SEPARATE_GAMES);
		title = readTitle();
		if (capture.tick(client.getTickCount(), shownItems(), StockEstimate.ticks(config.updateSeconds())))
		{
			report();
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!ShopStockConfig.GROUP.equals(event.getGroup()))
		{
			return;
		}
		saveSoon();
		if (LOOKUP_SETTINGS.contains(event.getKey()))
		{
			ShopStockPanel target = panel;
			SwingUtilities.invokeLater(target::refresh);
		}
		else if (DISPLAY_SETTINGS.contains(event.getKey()))
		{
			ShopStockPanel target = panel;
			SwingUtilities.invokeLater(target::settingsChanged);
		}
	}

	@Subscribe
	public void onRuneScapeProfileChanged(RuneScapeProfileChanged event)
	{
		ShopStockPanel target = panel;
		SwingUtilities.invokeLater(target::accountChanged);
	}

	/** The inventory with noted items counted as their normal version. */
	private Map<Integer, Integer> inventory()
	{
		Map<Integer, Integer> contents = new HashMap<>();
		ItemContainer container = client.getItemContainer(InventoryID.INV);
		if (container != null)
		{
			for (Item item : container.getItems())
			{
				if (item.getId() >= 0)
				{
					contents.merge(itemManager.canonicalize(item.getId()), item.getQuantity(), Integer::sum);
				}
			}
		}
		return contents;
	}

	private void recordPurchases()
	{
		if (!capture.hasStock())
		{
			return;
		}
		Set<Integer> stock = capture.getStock().keySet();
		Set<Integer> soldHere = new HashSet<>();
		for (int id : stock)
		{
			soldHere.add(itemManager.canonicalize(id));
		}
		Map<Integer, Integer> bought = purchases.inventoryChanged(inventory(), soldHere);
		if (bought.isEmpty())
		{
			return;
		}
		String windowTitle = title == null ? "" : title;
		ShopCatalog.Shop shop = catalog.identify(windowTitle, stock);
		String shopName = shop == null ? windowTitle : shop.getName();
		ShopStockPanel target = panel;
		bought.forEach((id, quantity) ->
		{
			Purchase purchase = new Purchase(id, itemManager.getItemComposition(id).getName(), quantity, shopName, client.getWorld(),
				System.currentTimeMillis());
			SwingUtilities.invokeLater(() -> target.bought(purchase));
		});
	}

	/**
	 * RuneLite only writes settings to disk every few minutes and on a clean exit, so a favorite could be lost if the
	 * client is killed. This writes them shortly after a change, off the client and Swing threads.
	 */
	private synchronized void saveSoon()
	{
		cancelSave();
		pendingSave = executor.schedule(configManager::sendConfig, SAVE_DELAY_MILLIS, TimeUnit.MILLISECONDS);
	}

	private synchronized void cancelSave()
	{
		if (pendingSave != null)
		{
			pendingSave.cancel(false);
			pendingSave = null;
		}
	}

	private void requestHop(int worldId)
	{
		clientThread.invoke(() ->
		{
			WorldResult worlds = worldService.getWorlds();
			net.runelite.http.api.worlds.World found = worlds == null ? null : worlds.findWorld(worldId);
			if (hopTarget != null || found == null || worldId == client.getWorld() || WorldInfo.of(found).isDangerous())
			{
				return;
			}
			World target = client.createWorld();
			target.setActivity(found.getActivity());
			target.setAddress(found.getAddress());
			target.setId(found.getId());
			target.setPlayerCount(found.getPlayers());
			if (found.getRegion() != null)
			{
				target.setLocation(found.getRegion().getId());
			}
			target.setTypes(WorldUtil.toWorldTypes(found.getTypes()));
			if (client.getGameState() == GameState.LOGIN_SCREEN)
			{
				client.changeWorld(target);
			}
			else if (client.getGameState() == GameState.LOGGED_IN)
			{
				message("Hopping to world " + worldId + "...");
				hopTarget = target;
				hopAttempts = 0;
			}
		});
	}

	/** The game's world switcher has to be open before it accepts a hop, which can take a tick or two. */
	private void continueHop()
	{
		if (hopTarget == null)
		{
			return;
		}
		if (client.getWidget(InterfaceID.Worldswitcher.BUTTONS) != null)
		{
			client.hopToWorld(hopTarget);
			hopTarget = null;
		}
		else if (hopAttempts++ < config.hopAttempts())
		{
			client.openWorldHopper();
		}
		else
		{
			hopTarget = null;
			message("Could not open the world switcher. Finish what you are doing and try again.");
		}
	}

	private void message(String text)
	{
		client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", text, null);
	}

	private Set<Integer> shownItems()
	{
		Set<Integer> ids = new HashSet<>();
		Widget items = client.getWidget(InterfaceID.Shopmain.ITEMS);
		if (items != null && items.getDynamicChildren() != null)
		{
			for (Widget child : items.getDynamicChildren())
			{
				// blank slots use -1 or the empty placeholder with no quantity shown
				if (child.getItemId() >= 0 && !child.isHidden())
				{
					ids.add(child.getItemId());
				}
			}
		}
		return ids;
	}

	private String readTitle()
	{
		Widget frame = client.getWidget(InterfaceID.Shopmain.FRAME);
		if (frame != null && frame.getDynamicChildren() != null)
		{
			for (Widget child : frame.getDynamicChildren())
			{
				String text = child.getText();
				if (text != null && !text.trim().isEmpty())
				{
					return Text.removeTags(text).trim();
				}
			}
		}
		return title;
	}

	private void reportIfChanged()
	{
		if (capture.hasUnreported())
		{
			report();
		}
	}

	private void report()
	{
		Map<Integer, Integer> stock = capture.getStock();
		capture.markReported(client.getTickCount());
		String windowTitle = title == null ? "" : title;
		ShopCatalog.Shop shop = catalog.identify(windowTitle, stock.keySet());
		ShopStockPanel target = panel;
		if (shop != null)
		{
			SwingUtilities.invokeLater(() -> target.visited(shop.getName()));
		}
		if (!config.shareStock() || group == null || !normalWorld)
		{
			return;
		}
		ShopReport report = new ShopReport(world, capture.getShopId(), windowTitle, group, stock);
		log.debug("Reporting shop {} '{}' as {} on world {}: {}", report.getShopId(), report.getTitle(),
			shop == null ? "unknown" : shop.getName(), world, stock);
		if (shop == null)
		{
			// the server only keeps shops that others can find
			return;
		}
		stockClient.submit(config.serverUrl(), report, shop.getName(),
			() -> SwingUtilities.invokeLater(target::refresh));
	}
}
