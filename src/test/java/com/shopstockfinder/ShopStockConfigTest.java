package com.shopstockfinder;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import static org.junit.Assert.assertEquals;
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

	@Test
	public void settingsCanBeReadThroughAProxy()
	{
		ShopStockConfig config = (ShopStockConfig) Proxy.newProxyInstance(ShopStockConfig.class.getClassLoader(),
			new Class<?>[]{ShopStockConfig.class}, (proxy, method, args) -> SortOrder.NEWEST);
		assertEquals(SortOrder.NEWEST, config.sortOrder());
	}
}
