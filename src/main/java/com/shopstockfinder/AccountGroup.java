package com.shopstockfinder;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Accounts that see the same shop stock. Many shops keep separate stock for each of these. */
@Getter
@RequiredArgsConstructor
enum AccountGroup
{
	MAIN("main", "Main"),
	IRON("iron", "Ironman"),
	ULTIMATE("ultimate", "Ultimate ironman"),
	GROUP("group", "Group ironman");

	private final String key;
	private final String label;

	/** Maps VarbitID.IRONMAN: 0 none, 1 standard, 2 ultimate, 3 hardcore, 4-6 group variants. */
	static AccountGroup fromVarbit(int value)
	{
		switch (value)
		{
			case 1:
			case 3:
				return IRON;
			case 2:
				return ULTIMATE;
			case 4:
			case 5:
			case 6:
				return GROUP;
			default:
				return MAIN;
		}
	}
}
