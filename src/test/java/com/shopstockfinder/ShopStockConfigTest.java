package com.shopstockfinder;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.Set;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/** RuneLite serves settings through a generated proxy, which can only use public types. */
public class ShopStockConfigTest
{
	@Test
	public void everySettingTypeIsPublic()
	{
		for (Method method : ShopStockConfig.class.getMethods())
		{
			assertTrue(method.getName(), Modifier.isPublic(method.getReturnType().getModifiers()));
			for (Class<?> type : method.getParameterTypes())
			{
				assertTrue(method.getName(), Modifier.isPublic(type.getModifiers()));
			}
		}
	}

	/** Keeps the settings page short: two everyday settings, and the rest in sections that start closed. */
	@Test
	public void theSettingsPageStaysTidy() throws Exception
	{
		Set<String> sections = new HashSet<>();
		for (Field field : ShopStockConfig.class.getFields())
		{
			ConfigSection section = field.getAnnotation(ConfigSection.class);
			if (section != null)
			{
				assertTrue(section.name(), section.closedByDefault());
				sections.add((String) field.get(null));
			}
		}
		Set<String> outside = new HashSet<>();
		for (Method method : ShopStockConfig.class.getMethods())
		{
			ConfigItem item = method.getAnnotation(ConfigItem.class);
			if (item == null || item.hidden() || method.getReturnType() == void.class)
			{
				continue;
			}
			assertFalse(item.keyName(), item.name().isEmpty() || item.description().isEmpty());
			if (item.section().isEmpty())
			{
				outside.add(item.keyName());
			}
			else
			{
				assertTrue(item.keyName(), sections.contains(item.section()));
			}
			if (method.getReturnType() == int.class)
			{
				Range range = method.getAnnotation(Range.class);
				int value = (int) method.invoke(new TestConfig());
				assertTrue(item.keyName(), range != null && value >= range.min() && value <= range.max());
			}
		}
		assertEquals(Set.of("shareStock", "maxAge"), outside);
	}

	@Test
	public void theRankingSettingsAreUsed()
	{
		StockRow cautious = new StockRow(301, "Prif", "", 100, 200, 3600, new Tuning(0, 1, 3), false);
		assertEquals(100, cautious.likely());
		assertEquals(50, cautious.score(), 0.001);
		assertEquals(200, new StockRow(301, "Prif", "", 100, 200, 3600, new Tuning(100, 1, 3), false).likely());
		assertEquals(17, StockEstimate.ticks(10));
	}

	@Test
	public void settingsCanBeReadThroughAProxy()
	{
		ShopStockConfig config = (ShopStockConfig) Proxy.newProxyInstance(ShopStockConfig.class.getClassLoader(),
			new Class<?>[]{ShopStockConfig.class}, (proxy, method, args) -> SortOrder.NEWEST);
		assertEquals(SortOrder.NEWEST, config.sortOrder());
	}
}
