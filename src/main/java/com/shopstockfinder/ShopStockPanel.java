package com.shopstockfinder;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import lombok.Value;
import net.runelite.api.Skill;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.WorldService;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.IconTextField;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.util.QuantityFormatter;
import net.runelite.http.api.worlds.World;
import net.runelite.http.api.worlds.WorldResult;
import okhttp3.Call;

/** Search box, then saved items; or for a chosen item or the shopping list, the shops that sell it and their worlds. Swing thread only. */
class ShopStockPanel extends PluginPanel
{
	private static final String OVERSTOCKED = "Ironmen can't buy an item while the shop holds more of it than usual";

	/** A line in the shop filter, location first. */
	@Value
	private static class ShopChoice
	{
		/** Null for all shops. */
		String shopName;
		String label;

		@Override
		public String toString()
		{
			return label;
		}
	}

	private final ShopCatalog catalog;
	private final ItemMemory memory;
	private final StockClient stockClient;
	private final ShopStockConfig config;
	private final ItemManager itemManager;
	private final WorldService worldService;
	private final IntConsumer hopCopier;

	private final IconTextField search = new IconTextField();
	private final JPanel results = new JPanel();
	private AccountGroup group;
	private Set<Skill> mastered = Collections.emptySet();
	/** The item being looked at, or null. */
	private ShopCatalog.Item selected;
	/** Whether the shopping list is being looked at instead. */
	private boolean listOpen;
	/** Search results on screen, or null. */
	private List<ShopCatalog.Item> matches;
	private Call pending;
	private int requestId;
	private boolean atHome;
	private int currentWorld;

	private final JPanel filters = new JPanel();
	private final JComboBox<ViewMode> viewBox = new JComboBox<>(ViewMode.values());
	private final JComboBox<SortOrder> sortBox = new JComboBox<>(SortOrder.values());
	private final JComboBox<ShopChoice> shopBox = new JComboBox<>();
	private final JSpinner minimumBox = new JSpinner(new SpinnerNumberModel(0, 0, 1000000, 10));
	private final JCheckBox dangerousBox = new JCheckBox("Hide PvP and high risk");
	private boolean updatingFilters;
	private final Set<String> expandedShops = new HashSet<>();
	private String visitedShop;
	private int totalLevel;
	private int freeTotalLevel;
	/** Sightings by item id, or null when not known. */
	private Map<Integer, List<StockRow>> found;
	private JPanel minimumRow;
	private String message;

	ShopStockPanel(ShopCatalog catalog, ItemMemory memory, StockClient stockClient, ShopStockConfig config, ItemManager itemManager, WorldService worldService,
		IntConsumer hopCopier)
	{
		this.catalog = catalog;
		this.memory = memory;
		this.stockClient = stockClient;
		this.config = config;
		this.itemManager = itemManager;
		this.worldService = worldService;
		this.hopCopier = hopCopier;

		setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
		setLayout(new BorderLayout(0, 8));

		search.setIcon(IconTextField.Icon.SEARCH);
		search.setPreferredSize(new Dimension(PANEL_WIDTH - 20, 30));
		search.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		search.setHoverBackgroundColor(ColorScheme.DARK_GRAY_HOVER_COLOR);
		search.addActionListener(e -> showMatches());
		search.addClearListener(this::clear);

		results.setOpaque(false);
		results.setLayout(new BoxLayout(results, BoxLayout.Y_AXIS));
		add(search, BorderLayout.NORTH);
		add(results, BorderLayout.CENTER);
		buildFilters();
		clear();
	}

	private void buildFilters()
	{
		readFilters();
		dangerousBox.setFont(FontManager.getRunescapeSmallFont());
		dangerousBox.setOpaque(false);
		sortBox.setToolTipText("Best bet weighs the stock seen, likely restocking and how old the sighting is");
		minimumBox.setToolTipText("Only shops likely to hold at least this many now");

		viewBox.setToolTipText("Pick one place and hop worlds there, or compare every world and shop together");
		viewBox.addActionListener(e -> filterChanged(() -> config.setViewMode((ViewMode) viewBox.getSelectedItem())));
		sortBox.addActionListener(e -> filterChanged(() -> config.setSortOrder((SortOrder) sortBox.getSelectedItem())));
		shopBox.addActionListener(e -> filterChanged(() ->
		{
		}));
		minimumBox.addChangeListener(e -> filterChanged(() -> config.setMinimumStock((Integer) minimumBox.getValue())));
		dangerousBox.addActionListener(e -> filterChanged(() -> config.setHideDangerous(dangerousBox.isSelected())));

		filters.setLayout(new BoxLayout(filters, BoxLayout.Y_AXIS));
		filters.setOpaque(false);
		filters.setAlignmentX(LEFT_ALIGNMENT);
		filters.add(labelled("View", viewBox));
		filters.add(Box.createVerticalStrut(4));
		filters.add(labelled("Sort by", sortBox));
		filters.add(Box.createVerticalStrut(4));
		filters.add(labelled("Place", shopBox));
		filters.add(Box.createVerticalStrut(4));
		minimumRow = labelled("At least", minimumBox);
		filters.add(minimumRow);
		filters.add(dangerousBox);
	}

	private void readFilters()
	{
		updatingFilters = true;
		viewBox.setSelectedItem(config.viewMode());
		sortBox.setSelectedItem(config.sortOrder());
		minimumBox.setValue(Math.max(0, config.minimumStock()));
		dangerousBox.setSelected(config.hideDangerous());
		updatingFilters = false;
	}

	private void filterChanged(Runnable save)
	{
		if (!updatingFilters)
		{
			save.run();
			render();
		}
	}

	void setCurrentWorld(int world)
	{
		currentWorld = world;
		render();
	}

	/**
	 * A world's flag and label, then a globe that copies the command to hop there. The whole group is clickable.
	 * Dangerous worlds cannot be clicked, to rule out misclicks.
	 */
	private JComponent worldLink(JLabel label, int id)
	{
		JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		panel.setOpaque(false);
		label.setIcon(WorldIcons.flag(world(id)));
		label.setIconTextGap(6);
		panel.add(label);
		if (id == currentWorld)
		{
			label.setText(label.getText() + " (here)");
		}
		if (!canHop(id))
		{
			return panel;
		}

		label.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 6));
		panel.add(new JLabel(WorldIcons.HOP));
		panel.setToolTipText("Click to copy \"::hop " + id + "\", the game's command to go there");
		panel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		Color normal = label.getForeground();
		panel.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 1)
				{
					hopCopier.accept(id);
				}
			}

			@Override
			public void mouseEntered(MouseEvent e)
			{
				label.setForeground(ColorScheme.BRAND_ORANGE);
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				label.setForeground(normal);
			}
		});
		return panel;
	}

	private boolean canHop(int id)
	{
		return id != currentWorld && !worldInfo(id).isDangerous();
	}

	/** Double-clicking the row does the same, as in the World Hopper. */
	private void copyOnDoubleClick(JPanel row, int id)
	{
		if (!canHop(id))
		{
			return;
		}
		row.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2)
				{
					hopCopier.accept(id);
				}
			}
		});
	}

	void setAccount(AccountGroup group, int totalLevel, int freeTotalLevel, Set<Skill> mastered)
	{
		boolean newStock = this.group != group || !this.mastered.equals(mastered);
		this.mastered = mastered;
		catalog.setMastered(mastered);
		this.group = group;
		this.totalLevel = totalLevel;
		this.freeTotalLevel = freeTotalLevel;
		if (newStock)
		{
			// another account type sees different stock, and so do players with a skillcape in the shop that sells it
			found = null;
			if (isLookingUp())
			{
				listShops();
			}
			refresh();
		}
		else
		{
			render();
		}
	}

	/** Looks the current item or list up again. */
	void refresh()
	{
		if (isLookingUp())
		{
			lookUp();
		}
	}

	private boolean isLookingUp()
	{
		return selected != null || listOpen;
	}

	private List<ShopCatalog.Item> wanted()
	{
		return listOpen ? memory.getShoppingList() : Collections.singletonList(selected);
	}

	/** Redraws after a change on the settings page. */
	void settingsChanged()
	{
		memoryChanged();
	}

	void shutDown()
	{
		// also forgets the item, so that nothing can look it up again
		SwingUtilities.invokeLater(this::leave);
	}

	private void cancelPending()
	{
		requestId++;
		if (pending != null)
		{
			pending.cancel();
			pending = null;
		}
	}

	/** Forgets what was on screen, before showing something else. */
	private void leave()
	{
		shopBox.setSelectedItem(null);
		expandedShops.clear();
		cancelPending();
		selected = null;
		listOpen = false;
		matches = null;
		found = null;
		atHome = false;
	}

	private void clear()
	{
		leave();
		renderHome();
	}

	/** Remembers the shop being used, so that its worlds are listed first. */
	void visited(String shopName)
	{
		if (!shopName.equals(visitedShop))
		{
			visitedShop = shopName;
			render();
		}
	}

	void bought(Purchase purchase)
	{
		memory.bought(purchase);
		memoryChanged();
	}

	void accountChanged()
	{
		memory.loadAccount();
		memoryChanged();
	}

	void profileChanged()
	{
		memory.loadShared();
		memory.loadAccount();
		readFilters();
		if (listOpen)
		{
			// the list itself is another one now
			openList();
			return;
		}
		memoryChanged();
	}

	private void memoryChanged()
	{
		if (isLookingUp())
		{
			render();
		}
		else if (matches != null)
		{
			renderMatches();
		}
		else if (atHome)
		{
			renderHome();
		}
	}

	/** Favorites, purchases and recent searches, shown while nothing is being searched. */
	private void renderHome()
	{
		atHome = true;
		results.removeAll();
		results.add(note("Type an item, such as blood rune, and press Enter. Click a star to keep an item here, or a plus to add it to a shopping list."));
		addListLink();
		if (!memory.getFavorites().isEmpty())
		{
			results.add(Box.createVerticalStrut(8));
			results.add(heading("Favorites"));
			memory.getFavorites().forEach(item -> addItemCard(item, null));
		}
		if (!memory.getPurchases().isEmpty())
		{
			results.add(Box.createVerticalStrut(8));
			results.add(heading("Last bought", memory::clearPurchases));
			for (Purchase p : memory.getPurchases())
			{
				addItemCard(new ShopCatalog.Item(p.getItemId(), p.getItemName()), p);
			}
		}
		if (!memory.getRecent().isEmpty())
		{
			results.add(Box.createVerticalStrut(8));
			results.add(heading("Recent searches", memory::clearRecent));
			memory.getRecent().forEach(item -> addItemCard(item, null));
		}
		redraw();
	}

	private void addItemCard(ShopCatalog.Item item, Purchase purchase)
	{
		JPanel card = clickable(item.getName(), () -> open(item));
		card.removeAll();
		card.add(line(text(item.getName(), Color.WHITE), marks(item)));
		if (purchase != null)
		{
			card.add(text(purchaseSummary(purchase), ColorScheme.LIGHT_GRAY_COLOR));
			ShopCatalog.Shop shop = catalog.byName(purchase.getShopName());
			card.add(text(shop == null ? purchase.getShopName() : shop.getLocation() + ", " + shop.getName(), ColorScheme.LIGHT_GRAY_COLOR));
		}
		results.add(fit(card));
		results.add(Box.createVerticalStrut(4));
	}

	private static String purchaseSummary(Purchase purchase)
	{
		long seconds = Math.max(0, (System.currentTimeMillis() - purchase.getTime()) / 1000);
		return QuantityFormatter.formatNumber(purchase.getQuantity()) + " on W" + purchase.getWorld() + ", "
			+ StockEstimate.age((int) Math.min(Integer.MAX_VALUE, seconds));
	}

	private JLabel star(ShopCatalog.Item item)
	{
		boolean favorite = memory.isFavorite(item.getId());
		JLabel star = new JLabel(new StarIcon(favorite));
		star.setToolTipText(favorite ? "Remove from favorites" : "Add to favorites");
		star.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				memory.toggleFavorite(item);
				memoryChanged();
			}
		});
		return star;
	}

	/** Shopping list and favorite buttons for an item. */
	private JPanel marks(ShopCatalog.Item item)
	{
		boolean listed = memory.isListed(item.getId());
		boolean full = !listed && memory.getShoppingList().size() >= memory.maxListed();
		JLabel add = new JLabel(new ListIcon(listed));
		add.setToolTipText(listed ? "Remove from shopping list"
			: full ? "The shopping list is full (" + memory.maxListed() + " items)" : "Add to shopping list");
		add.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				memory.toggleListed(item);
				memoryChanged();
			}
		});
		JPanel panel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
		panel.setOpaque(false);
		add.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 8));
		panel.add(add);
		panel.add(star(item));
		return panel;
	}

	/** A way to the shopping list from any other view. */
	private void addListLink()
	{
		int size = memory.getShoppingList().size();
		if (size == 0)
		{
			return;
		}
		JPanel link = clickable("Shopping list (" + size + (size == 1 ? " item)" : " items)"), this::openList);
		link.setToolTipText("Find the best place and world to buy everything on it");
		link.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(0, 3, 0, 0, ColorScheme.PROGRESS_COMPLETE_COLOR), link.getBorder()));
		results.add(Box.createVerticalStrut(6));
		results.add(fit(link));
		results.add(Box.createVerticalStrut(6));
	}

	private void openList()
	{
		leave();
		search.setText("");
		listOpen = true;
		listShops();
		lookUp();
	}

	private void open(ShopCatalog.Item item)
	{
		search.setText(item.getName());
		memory.searched(item);
		select(item);
	}

	private void showMatches()
	{
		List<ShopCatalog.Item> found = catalog.search(search.getText(), config.maxMatches());
		if (!found.isEmpty() && (found.size() == 1 || found.get(0).getName().equalsIgnoreCase(search.getText().trim())))
		{
			open(found.get(0));
			return;
		}
		if (search.getText().trim().isEmpty())
		{
			clear();
			return;
		}
		leave();
		matches = found;
		renderMatches();
	}

	private void renderMatches()
	{
		results.removeAll();
		addListLink();
		if (matches.isEmpty())
		{
			results.add(note("No shop is known to sell that."));
		}
		for (ShopCatalog.Item item : matches)
		{
			addItemCard(item, null);
		}
		redraw();
	}

	private void select(ShopCatalog.Item item)
	{
		boolean same = item.equals(selected);
		if (!same)
		{
			leave();
			selected = item;
			listShops();
		}
		lookUp();
	}

	/** Asks the server about everything wanted, in one request. */
	private void lookUp()
	{
		cancelPending();
		List<ShopCatalog.Item> items = wanted();
		if (items.isEmpty())
		{
			show(null, null);
			return;
		}
		if (!config.shareStock())
		{
			show(null, "Turn on \"Share and look up stock\" in this plugin's settings to see worlds.");
			return;
		}
		AccountGroup lookupGroup = group == null ? AccountGroup.MAIN : group;
		// keep showing what we have while refreshing
		if (found == null)
		{
			show(null, "Looking up worlds...");
		}
		int id = requestId;
		Consumer<Runnable> ifCurrent = update -> SwingUtilities.invokeLater(() ->
		{
			if (id == requestId)
			{
				pending = null;
				update.run();
			}
		});
		List<Integer> ids = items.stream().map(ShopCatalog.Item::getId).collect(Collectors.toList());
		pending = stockClient.find(config.serverUrl(), ids, lookupGroup,
			sightings -> ifCurrent.accept(() ->
			{
				// a made-up report can name a world that does not exist, or one that is a separate game
				List<StockClient.Sighting> real = sightings.stream()
					.filter(s -> worldService.getWorlds() == null || world(s.getWorld()) != null && !worldInfo(s.getWorld()).isSeparateGame())
					.collect(Collectors.toList());
				Map<Integer, List<StockRow>> result = new HashMap<>();
				Tuning tuning = Tuning.of(config);
				ids.forEach(item -> result.put(item, StockRow.from(real, item, catalog, config.maxAge() * 3600, tuning, lookupGroup)));
				boolean none = result.values().stream().allMatch(List::isEmpty);
				show(result, none ? "Nobody has reported this on any world recently." : null);
			}),
			() -> ifCurrent.accept(() -> show(found, "The stock server did not answer. Try again in a minute.")));
	}

	/** Fills the place filter with every shop that sells something wanted, keeping the choice if it is still there. */
	private void listShops()
	{
		String chosen = isLookingUp() ? onlyShop() : null;
		updatingFilters = true;
		shopBox.removeAllItems();
		shopBox.addItem(new ShopChoice(null, "Everywhere"));
		Map<String, ShopChoice> choices = new LinkedHashMap<>();
		for (ShopCatalog.Item item : wanted())
		{
			for (ShopCatalog.Supply supply : catalog.suppliers(item.getId()))
			{
				ShopCatalog.Shop shop = supply.getShop();
				choices.putIfAbsent(shop.getName(), new ShopChoice(shop.getName(), shop.getLocation() + ": " + shop.getName()));
			}
		}
		choices.values().forEach(shopBox::addItem);
		if (chosen != null)
		{
			showOnly(chosen);
		}
		updatingFilters = false;
	}

	private String onlyShop()
	{
		ShopChoice choice = (ShopChoice) shopBox.getSelectedItem();
		return choice == null ? null : choice.getShopName();
	}

	private void show(Map<Integer, List<StockRow>> found, String message)
	{
		this.found = found;
		this.message = message;
		render();
	}

	/** Draws the current item or list with the current filters, without asking the server again. */
	private void render()
	{
		// one item's minimum says nothing about a whole list
		minimumRow.setVisible(!listOpen);
		if (listOpen)
		{
			renderList();
		}
		else if (selected != null)
		{
			renderItem();
		}
	}

	private void addFilters()
	{
		fit(filters);
		results.add(Box.createVerticalStrut(8));
		results.add(filters);
		results.add(Box.createVerticalStrut(8));
		if (message != null)
		{
			results.add(note(message));
			results.add(Box.createVerticalStrut(8));
		}
	}

	private void addFooter(int hidden)
	{
		if (hidden > 0)
		{
			results.add(note(hidden + (hidden == 1 ? " world" : " worlds") + " hidden by your filters or total level."));
		}
		results.add(note("Shop list from the Old School RuneScape Wiki, CC BY-NC-SA 3.0"));
		redraw();
	}

	private void renderItem()
	{
		results.removeAll();
		results.add(header(selected));
		addListLink();
		Purchase last = memory.lastPurchase(selected.getId());
		if (last != null)
		{
			JPanel bought = heading("You bought " + purchaseSummary(last));
			bought.setToolTipText(last.getShopName());
			results.add(Box.createVerticalStrut(6));
			results.add(bought);
		}
		addFilters();

		Tuning tuning = Tuning.of(config);
		String onlyShop = onlyShop();
		List<StockRow> all = found == null ? Collections.emptyList() : found.getOrDefault(selected.getId(), Collections.emptyList());
		List<StockRow> shown = filter(onlyShop, (Integer) minimumBox.getValue()).apply(all, this::worldInfo);
		// averages include worlds that are low on stock, or every shop would look full
		List<StockRow> recorded = filter(null, 0).apply(all, this::worldInfo);
		List<ShopCatalog.Supply> suppliers = catalog.suppliers(selected.getId());
		if (found != null && onlyShop == null)
		{
			addSuggestion(ShopGroup.suggest(ShopGroup.of(shown, recorded, suppliers, visitedShop, tuning), dangerousBox.isSelected(), tuning));
		}
		if (viewBox.getSelectedItem() == ViewMode.BY_WORLD)
		{
			results.add(heading("All worlds (" + stockLabel() + ")"));
			for (StockRow row : shown.subList(0, Math.min(config.maxWorlds(), shown.size())))
			{
				addWorld(row, true);
			}
		}
		else
		{
			results.add(heading("Places (" + stockLabel() + ")"));
			for (ShopGroup shop : ShopGroup.of(shown, recorded, suppliers, visitedShop, tuning))
			{
				if (onlyShop == null || onlyShop.equals(shop.getShopName()))
				{
					addShop(shop, onlyShop != null);
				}
			}
		}
		addFooter(all.size() - shown.size());
	}

	private String stockLabel()
	{
		return (group == null ? AccountGroup.MAIN : group).getLabel() + " stock";
	}

	private void renderList()
	{
		List<ShopCatalog.Item> items = memory.getShoppingList();
		results.removeAll();
		results.add(listHeader(items));
		if (items.isEmpty())
		{
			results.add(note("Your list is empty. Search for items and click their plus to add them."));
			redraw();
			return;
		}
		addFilters();

		String onlyShop = onlyShop();
		ShoppingList list = new ShoppingList(items, catalog, dangerousBox.isSelected(), Tuning.of(config));
		Map<Integer, List<StockRow>> usable = new HashMap<>();
		if (found != null)
		{
			found.forEach((id, rows) -> usable.put(id, filter(null, 0).apply(rows, this::worldInfo)));
		}
		SortOrder order = (SortOrder) sortBox.getSelectedItem();
		List<ShoppingList.World> worlds = list.worlds(usable, order);
		int hidden = found == null ? 0 : list.worlds(found, order).size() - worlds.size();
		List<ShoppingList.Place> places = list.places(worlds, visitedShop);
		if (found != null && onlyShop == null)
		{
			addListSuggestion(list.suggest(places), items);
		}
		if (viewBox.getSelectedItem() == ViewMode.BY_WORLD)
		{
			results.add(heading("All worlds (" + stockLabel() + ")"));
			worlds.stream().filter(w -> onlyShop == null || onlyShop.equals(w.getShopName())).limit(config.maxWorlds()).forEach(w ->
			{
				results.add(listWorldRow(w, items, true));
				results.add(Box.createVerticalStrut(4));
			});
		}
		else
		{
			results.add(heading("Places (" + stockLabel() + ")"));
			for (ShoppingList.Place place : places)
			{
				if (onlyShop == null || onlyShop.equals(place.getShopName()))
				{
					results.add(listPlaceHeader(place, items));
					results.add(Box.createVerticalStrut(1));
					addWorldRows(place.getShopName(), place.getWorlds(), onlyShop != null, w ->
					{
						results.add(listWorldRow(w, items, false));
						results.add(Box.createVerticalStrut(1));
					});
				}
			}
		}
		addFooter(hidden);
	}

	private JPanel listHeader(List<ShopCatalog.Item> items)
	{
		JPanel panel = new JPanel(new DynamicGridLayout(0, 1, 0, 4));
		panel.setOpaque(false);
		JLabel title = text("Shopping list", Color.WHITE);
		title.setFont(FontManager.getRunescapeBoldFont());
		JLabel clear = text(items.isEmpty() ? "" : "Clear", ColorScheme.LIGHT_GRAY_COLOR);
		clear.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				memory.clearShoppingList();
				listChanged();
			}
		});
		panel.add(line(title, clear));
		panel.add(buttons());
		for (ShopCatalog.Item item : items)
		{
			JLabel remove = text("Remove", ColorScheme.LIGHT_GRAY_COLOR);
			remove.setToolTipText("Remove " + item.getName() + " from the list");
			remove.addMouseListener(new MouseAdapter()
			{
				@Override
				public void mousePressed(MouseEvent e)
				{
					memory.toggleListed(item);
					listChanged();
				}
			});
			panel.add(line(text(item.getName(), Color.WHITE), remove));
		}
		return fit(panel);
	}

	/** Items can only be removed while the list is open, so what we already looked up is still enough. */
	private void listChanged()
	{
		listShops();
		render();
	}

	private void addListSuggestion(ShoppingList.Place place, List<ShopCatalog.Item> items)
	{
		if (place == null)
		{
			addSuggestionHint();
			return;
		}
		JPanel panel = suggestionCard(place.getShopName(), place.getLocation());
		addPlaceItems(panel, place, items);
		results.add(fit(panel));
		results.add(Box.createVerticalStrut(10));
	}

	private JPanel listPlaceHeader(ShoppingList.Place place, List<ShopCatalog.Item> items)
	{
		JPanel panel = placeCard(place.getShopName(), place.getLocation());
		addPlaceItems(panel, place, items);
		if (place.getWorlds().isEmpty() && found != null)
		{
			panel.add(text("No worlds to show yet", ColorScheme.LIGHT_GRAY_COLOR));
		}
		return fit(panel);
	}

	/** How much of the list a place sells, then the average (or usual) stock and price of each item. */
	private void addPlaceItems(JPanel panel, ShoppingList.Place place, List<ShopCatalog.Item> items)
	{
		int recorded = place.getWorlds().size();
		panel.add(line(text("Sells " + place.getSells().size() + " of " + items.size(), Color.WHITE),
			text(recorded == 0 ? "Usual stock" : "Avg on " + recorded + (recorded == 1 ? " world" : " worlds"), ColorScheme.LIGHT_GRAY_COLOR)));
		for (ShopCatalog.Item item : items)
		{
			ShopCatalog.Supply supply = place.getSells().get(item.getId());
			if (supply == null)
			{
				panel.add(line(text(item.getName(), ColorScheme.MEDIUM_GRAY_COLOR), text("not sold here", ColorScheme.MEDIUM_GRAY_COLOR)));
				continue;
			}
			int amount = recorded == 0 ? supply.getBaseStock() : place.average(item.getId());
			int price = recorded == 0 ? supply.priceAt(Math.max(0, amount)) : place.averagePrice(item.getId());
			panel.add(line(text(item.getName(), ColorScheme.LIGHT_GRAY_COLOR),
				text(amount < 0 ? "stock unknown" : amountAt(QuantityFormatter.formatNumber(amount), supply, price), ColorScheme.LIGHT_GRAY_COLOR)));
		}
	}

	private static String amountAt(String amount, ShopCatalog.Supply supply, int price)
	{
		return supply == null || price < 0 ? amount : amount + " at " + currency(supply, price);
	}

	private JPanel listWorldRow(ShoppingList.World row, List<ShopCatalog.Item> items, boolean showPlace)
	{
		int inStock = row.inStock();
		Color color = inStock == items.size() ? ColorScheme.PROGRESS_COMPLETE_COLOR
			: inStock > 0 ? ColorScheme.PROGRESS_INPROGRESS_COLOR : ColorScheme.PROGRESS_ERROR_COLOR;
		JPanel panel = card(row.getLocation() + ", " + row.getShopName());
		panel.add(line(worldLabel(row.getWorld()), text(inStock + " of " + items.size(), color)));
		if (showPlace)
		{
			panel.add(placeName(row.getLocation()));
			panel.add(text(row.getShopName(), ColorScheme.LIGHT_GRAY_COLOR));
		}
		for (ShopCatalog.Item item : items)
		{
			ShopCatalog.Supply supply = catalog.supply(row.getShopName(), item.getId());
			StockRow stock = row.getStock().get(item.getId());
			if (stock == null)
			{
				// the place header already says so when the shop never sells it
				if (supply != null || showPlace)
				{
					panel.add(line(text(item.getName(), ColorScheme.LIGHT_GRAY_COLOR),
						text(supply == null ? "not sold here" : "none", ColorScheme.MEDIUM_GRAY_COLOR)));
				}
				continue;
			}
			int likely = stock.likely();
			String amount = (likely == stock.getSeen() ? "" : "~") + QuantityFormatter.formatNumber(likely);
			JLabel value = text(stock.isOverstocked() ? "overstocked" : likely == 0 ? "none" : amountAt(amount, supply, supply == null ? -1 : supply.priceAt(likely)),
				likely == 0 ? ColorScheme.PROGRESS_ERROR_COLOR : Color.WHITE);
			value.setToolTipText(QuantityFormatter.formatNumber(stock.getSeen()) + " seen " + StockEstimate.age(stock.getAgeSeconds())
				+ (stock.isOverstocked() ? ". " + OVERSTOCKED : ""));
			panel.add(line(text(item.getName(), ColorScheme.LIGHT_GRAY_COLOR), value));
		}
		panel.add(text(StockEstimate.age(row.getAgeSeconds()), ColorScheme.LIGHT_GRAY_COLOR));
		copyOnDoubleClick(panel, row.getWorld());
		return fit(panel);
	}

	private ResultFilter filter(String shop, int minimum)
	{
		return new ResultFilter((SortOrder) sortBox.getSelectedItem(), shop, minimum, dangerousBox.isSelected(), totalLevel, freeTotalLevel);
	}

	private World world(int id)
	{
		WorldResult worlds = worldService.getWorlds();
		return worlds == null ? null : worlds.findWorld(id);
	}

	private WorldInfo worldInfo(int id)
	{
		return WorldInfo.of(world(id));
	}

	private void addWorld(StockRow row, boolean showPlace)
	{
		results.add(worldRow(row, showPlace));
		results.add(Box.createVerticalStrut(showPlace ? 4 : 1));
	}

	private void addSuggestionHint()
	{
		results.add(note("Once a shop has been seen on " + config.worldsToSuggest() + (config.worldsToSuggest() == 1 ? " world" : " worlds") + ", the best one is suggested here."));
		results.add(Box.createVerticalStrut(8));
	}

	private void addSuggestion(ShopGroup shop)
	{
		if (shop == null)
		{
			addSuggestionHint();
			return;
		}
		JPanel panel = suggestionCard(shop.getShopName(), shop.getLocation());
		panel.add(line(text(averageText(shop), Color.WHITE), text(priceText(shop.getSupply(), shop.averagePrice()), Color.WHITE)));
		results.add(fit(panel));
		results.add(Box.createVerticalStrut(10));
	}

	/** The start of a suggestion; clicking it shows only that place. */
	private JPanel suggestionCard(String shopName, String location)
	{
		JPanel panel = clickable(shopName, () -> showOnly(shopName));
		panel.removeAll();
		panel.setToolTipText("Click to show only this place");
		panel.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(ColorScheme.PROGRESS_COMPLETE_COLOR), panel.getBorder()));
		panel.add(text(shopName.equals(visitedShop) ? "Suggested: stay here" : "Suggested", ColorScheme.PROGRESS_COMPLETE_COLOR));
		panel.add(placeName(location));
		panel.add(text(shopName, Color.WHITE));
		return panel;
	}

	private void showOnly(String shopName)
	{
		for (int i = 0; i < shopBox.getItemCount(); i++)
		{
			if (shopName.equals(shopBox.getItemAt(i).getShopName()))
			{
				shopBox.setSelectedIndex(i);
				return;
			}
		}
	}

	private static String averageText(ShopGroup shop)
	{
		int worlds = shop.getRecorded().size();
		return "Avg " + QuantityFormatter.formatNumber(shop.average()) + " on " + worlds + (worlds == 1 ? " world" : " worlds");
	}

	/** Price for one item when the shop holds this many, or empty when not known. */
	private static String price(ShopCatalog.Supply supply, int stock)
	{
		return supply == null ? "" : priceText(supply, supply.priceAt(stock));
	}

	private static String priceText(ShopCatalog.Supply supply, int price)
	{
		if (price < 0)
		{
			return "";
		}
		return currency(supply, price) + " each";
	}

	private static String currency(ShopCatalog.Supply supply, int price)
	{
		return QuantityFormatter.formatNumber(price) + " " + (supply.getCurrency().equals("Coins") ? "gp" : supply.getCurrency());
	}

	/** A place, then its best worlds. */
	private void addShop(ShopGroup shop, boolean showAll)
	{
		results.add(shopHeader(shop));
		results.add(Box.createVerticalStrut(1));
		addWorldRows(shop.getShopName(), shop.getWorlds(), showAll, row -> addWorld(row, false));
	}

	/** The best worlds of a place, and a way to see the rest. */
	private <T> void addWorldRows(String shopName, List<T> worlds, boolean showAll, Consumer<T> add)
	{
		boolean expanded = showAll || expandedShops.contains(shopName);
		int limit = Math.min(worlds.size(), expanded ? config.maxWorlds() : config.worldsPerShop());
		worlds.subList(0, limit).forEach(add);
		if (!expanded && worlds.size() > limit)
		{
			results.add(clickable("Show " + (worlds.size() - limit) + " more worlds", () ->
			{
				expandedShops.add(shopName);
				render();
			}));
		}
		results.add(Box.createVerticalStrut(10));
	}

	private static JPanel labelled(String label, JComponent field)
	{
		JLabel text = text(label, ColorScheme.LIGHT_GRAY_COLOR);
		text.setPreferredSize(new Dimension(50, 24));
		field.setFont(FontManager.getRunescapeSmallFont());
		// long shop names must not widen the panel
		field.setPreferredSize(new Dimension(100, 24));
		JPanel panel = new JPanel(new BorderLayout(4, 0));
		panel.setOpaque(false);
		panel.add(text, BorderLayout.WEST);
		panel.add(field, BorderLayout.CENTER);
		return fit(panel);
	}

	private JPanel header(ShopCatalog.Item item)
	{
		JLabel icon = new JLabel();
		AsyncBufferedImage image = itemManager.getImage(item.getId());
		image.addTo(icon);
		JLabel name = text(item.getName(), Color.WHITE);
		name.setFont(FontManager.getRunescapeBoldFont());

		JPanel panel = new JPanel(new BorderLayout(6, 6));
		panel.setOpaque(false);
		panel.add(icon, BorderLayout.WEST);
		panel.add(name, BorderLayout.CENTER);
		panel.add(marks(item), BorderLayout.EAST);
		panel.add(buttons(), BorderLayout.SOUTH);
		return fit(panel);
	}

	private JPanel buttons()
	{
		JButton back = new JButton("Back");
		back.setFont(FontManager.getRunescapeSmallFont());
		back.addActionListener(e ->
		{
			search.setText("");
			clear();
		});
		JButton refresh = new JButton("Refresh");
		refresh.setFont(FontManager.getRunescapeSmallFont());
		refresh.addActionListener(e -> refresh());
		JPanel buttons = new JPanel(new GridLayout(1, 2, 6, 0));
		buttons.setOpaque(false);
		buttons.add(back);
		buttons.add(refresh);
		return buttons;
	}

	private JComponent worldLabel(int id)
	{
		WorldInfo world = worldInfo(id);
		return worldLink(text(world.getNote().isEmpty() ? "W" + id : "W" + id + " (" + world.getNote() + ")",
			world.isDangerous() ? ColorScheme.PROGRESS_ERROR_COLOR : Color.WHITE), id);
	}

	private JPanel worldRow(StockRow row, boolean showPlace)
	{
		Color color = row.isOverstocked() ? ColorScheme.PROGRESS_ERROR_COLOR : row.getSeen() > 0 ? ColorScheme.PROGRESS_COMPLETE_COLOR
			: row.getBestCase() > 0 ? ColorScheme.PROGRESS_INPROGRESS_COLOR : ColorScheme.PROGRESS_ERROR_COLOR;
		String now = row.getBestCase() > row.getSeen()
			? "up to ~" + QuantityFormatter.formatNumber(row.getBestCase()) + " now" : "";
		String place = row.getLocation().isEmpty() ? row.getShopName() : row.getLocation() + ", " + row.getShopName();

		JPanel panel = card(place);
		panel.add(line(worldLabel(row.getWorld()),
			text(QuantityFormatter.formatNumber(row.getSeen()) + " seen", color)));
		if (showPlace)
		{
			if (!row.getLocation().isEmpty())
			{
				panel.add(placeName(row.getLocation()));
			}
			panel.add(text(row.getShopName(), ColorScheme.LIGHT_GRAY_COLOR));
		}
		ShopCatalog.Supply supply = catalog.supply(row.getShopName(), selected.getId());
		panel.add(line(text(StockEstimate.age(row.getAgeSeconds()), ColorScheme.LIGHT_GRAY_COLOR),
			text(row.likely() > 0 ? price(supply, row.likely()) : "", ColorScheme.LIGHT_GRAY_COLOR)));
		if (!now.isEmpty())
		{
			panel.add(text(now, ColorScheme.LIGHT_GRAY_COLOR));
		}
		if (row.isOverstocked())
		{
			JLabel warning = text("Overstocked, can't buy yet", ColorScheme.PROGRESS_ERROR_COLOR);
			warning.setToolTipText(OVERSTOCKED);
			panel.add(warning);
		}
		copyOnDoubleClick(panel, row.getWorld());
		return fit(panel);
	}

	private JPanel shopHeader(ShopGroup shop)
	{
		JPanel panel = placeCard(shop.getShopName(), shop.getLocation());
		ShopCatalog.Supply supply = shop.getSupply();
		if (supply != null)
		{
			String base = supply.getBaseStock() < 0 ? "Stock unknown" : "Usually " + QuantityFormatter.formatNumber(supply.getBaseStock());
			String restock = supply.getRestockTicks() <= 0 ? "" : "1 per " + formatSeconds(supply.getRestockTicks());
			panel.add(line(text(base, ColorScheme.LIGHT_GRAY_COLOR), text(price(supply, Math.max(0, supply.getBaseStock())), ColorScheme.LIGHT_GRAY_COLOR)));
			panel.add(line(text(shop.getRecorded().isEmpty() ? "" : averageText(shop), Color.WHITE), text(restock, ColorScheme.LIGHT_GRAY_COLOR)));
		}
		if (shop.getWorlds().isEmpty() && found != null)
		{
			panel.add(text("No worlds to show yet", ColorScheme.LIGHT_GRAY_COLOR));
		}
		return fit(panel);
	}

	/** The start of a place header: its location, then the shop's name. */
	private JPanel placeCard(String shopName, String location)
	{
		boolean here = shopName.equals(visitedShop);
		JPanel panel = card(shopName);
		panel.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(0, 3, 0, 0, here ? ColorScheme.PROGRESS_COMPLETE_COLOR : ColorScheme.BRAND_ORANGE), panel.getBorder()));
		panel.add(line(placeName(location.isEmpty() ? shopName : location), text(here ? "Last visited" : "", ColorScheme.PROGRESS_COMPLETE_COLOR)));
		if (!location.isEmpty())
		{
			panel.add(text(shopName, Color.WHITE));
		}
		return panel;
	}

	private static JLabel placeName(String location)
	{
		JLabel label = text(location, ColorScheme.BRAND_ORANGE);
		label.setFont(FontManager.getRunescapeBoldFont());
		return label;
	}

	static String formatSeconds(int ticks)
	{
		int tenths = ticks * 6;
		return tenths % 10 == 0 ? tenths / 10 + "s" : tenths / 10 + "." + tenths % 10 + "s";
	}

	private JPanel clickable(String label, Runnable action)
	{
		JPanel panel = card(label);
		panel.add(text(label, Color.WHITE));
		panel.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				action.run();
			}

			@Override
			public void mouseEntered(MouseEvent e)
			{
				panel.setBackground(ColorScheme.DARK_GRAY_HOVER_COLOR);
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				panel.setBackground(ColorScheme.DARKER_GRAY_COLOR);
			}
		});
		return fit(panel);
	}

	private static JPanel card(String tooltip)
	{
		JPanel panel = new JPanel(new DynamicGridLayout(0, 1));
		panel.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		panel.setBorder(BorderFactory.createEmptyBorder(5, 7, 5, 7));
		panel.setToolTipText(tooltip);
		return panel;
	}

	private static JPanel line(JComponent left, JComponent right)
	{
		JPanel panel = new JPanel(new BorderLayout(4, 0));
		panel.setOpaque(false);
		panel.add(left, BorderLayout.CENTER);
		panel.add(right, BorderLayout.EAST);
		return panel;
	}

	private static JLabel text(String value, Color color)
	{
		JLabel label = new JLabel(value);
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(color);
		return label;
	}

	private JPanel heading(String value, Runnable clear)
	{
		JLabel action = text("Clear", ColorScheme.LIGHT_GRAY_COLOR);
		action.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				clear.run();
				memoryChanged();
			}
		});
		JPanel panel = heading(value);
		panel.add(action, BorderLayout.EAST);
		return fit(panel);
	}

	private static JPanel heading(String value)
	{
		JPanel panel = new JPanel(new BorderLayout());
		panel.setOpaque(false);
		panel.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));
		panel.add(text(value, ColorScheme.BRAND_ORANGE));
		return fit(panel);
	}

	private static JPanel note(String value)
	{
		// only ever called with our own fixed text, so HTML is safe here and gives line wrapping
		JLabel label = text("<html><body style='width:150px'>" + value + "</body></html>", ColorScheme.LIGHT_GRAY_COLOR);
		JPanel panel = new JPanel(new BorderLayout());
		panel.setOpaque(false);
		panel.add(label);
		return fit(panel);
	}

	/** Stops BoxLayout from stretching a row vertically. */
	private static JPanel fit(JPanel panel)
	{
		panel.setAlignmentX(LEFT_ALIGNMENT);
		panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, panel.getPreferredSize().height));
		return panel;
	}

	private void redraw()
	{
		results.revalidate();
		results.repaint();
	}
}
