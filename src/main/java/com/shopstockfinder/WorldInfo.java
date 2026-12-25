package com.shopstockfinder;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import lombok.Value;
import net.runelite.http.api.worlds.World;
import net.runelite.http.api.worlds.WorldType;

/** What matters about a world when deciding whether to hop there. */
@Value
class WorldInfo
{
	private static final Pattern TOTAL = Pattern.compile("(\\d+) skill total");
	private static final Set<WorldType> SEPARATE_GAMES = EnumSet.of(
		WorldType.DEADMAN, WorldType.SEASONAL, WorldType.TOURNAMENT, WorldType.BETA_WORLD, WorldType.NOSAVE_MODE,
		WorldType.QUEST_SPEEDRUNNING, WorldType.FRESH_START_WORLD, WorldType.LAST_MAN_STANDING, WorldType.PVP_ARENA);
	static final WorldInfo UNKNOWN = new WorldInfo("", false, false, true, 0);

	/** Short label shown beside the world number, or empty. */
	String note;
	boolean dangerous;
	/** Its shops have nothing to do with the normal game. */
	boolean separateGame;
	boolean members;
	/** Total level needed to log in, or 0. */
	int requiredTotal;

	static WorldInfo of(@Nullable World world)
	{
		if (world == null)
		{
			return UNKNOWN;
		}
		boolean pvp = world.getTypes().contains(WorldType.PVP);
		boolean risky = world.getTypes().contains(WorldType.HIGH_RISK) || world.getTypes().contains(WorldType.BOUNTY);
		int total = 0;
		if (world.getTypes().contains(WorldType.SKILL_TOTAL) && world.getActivity() != null)
		{
			Matcher m = TOTAL.matcher(world.getActivity());
			total = m.find() ? Integer.parseInt(m.group(1)) : 0;
		}
		boolean members = world.getTypes().contains(WorldType.MEMBERS);
		String note = pvp ? "PvP" : risky ? "High risk" : total > 0 ? total + "+"
			: members ? "" : "F2P";
		return new WorldInfo(note, pvp || risky, !Collections.disjoint(world.getTypes(), SEPARATE_GAMES), members, total);
	}
}
