package com.shopstockfinder;

import java.util.EnumMap;
import java.util.Map;
import javax.annotation.Nullable;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import net.runelite.client.plugins.worldhopper.WorldHopperPlugin;
import net.runelite.client.util.ImageUtil;
import net.runelite.http.api.worlds.World;
import net.runelite.http.api.worlds.WorldRegion;

/** The globe and flags from RuneLite's World Hopper, so that hopping looks the way players expect. */
final class WorldIcons
{
	static final Icon HOP = new ImageIcon(ImageUtil.resizeImage(ImageUtil.loadImageResource(WorldHopperPlugin.class, "icon.png"), 18, 18));
	private static final Map<WorldRegion, Icon> FLAGS = new EnumMap<>(WorldRegion.class);

	static
	{
		flag(WorldRegion.UNITED_STATES_OF_AMERICA, "us");
		flag(WorldRegion.UNITED_KINGDOM, "uk");
		flag(WorldRegion.AUSTRALIA, "aus");
		flag(WorldRegion.GERMANY, "ger");
		flag(WorldRegion.BRAZIL, "br");
		flag(WorldRegion.JAPAN, "jp");
		flag(WorldRegion.SINGAPORE, "sg");
		flag(WorldRegion.SOUTH_AFRICA, "za");
	}

	private WorldIcons()
	{
	}

	private static void flag(WorldRegion region, String name)
	{
		FLAGS.put(region, new ImageIcon(ImageUtil.loadImageResource(WorldHopperPlugin.class, "flag_" + name + ".png")));
	}

	@Nullable
	static Icon flag(@Nullable World world)
	{
		return world == null || world.getRegion() == null ? null : FLAGS.get(world.getRegion());
	}
}
