package com.shopstockfinder;

import lombok.Value;

/** The player's choices about how sightings are judged, read once per lookup. */
@Value
class Tuning
{
	/** How much of the possible restocking to count on, 0 to 100. */
	int restockPercent;
	/** A sighting counts half as much for every this many hours of age. */
	int trustHours;
	/** Fewer worlds than this say too little about a shop to recommend it. */
	int worldsToSuggest;

	static Tuning of(ShopStockConfig config)
	{
		return new Tuning(config.restockPercent(), Math.max(1, config.trustHours()), config.worldsToSuggest());
	}

	double trust(int ageSeconds)
	{
		return Math.pow(0.5, ageSeconds / (trustHours * 3600.0));
	}
}
