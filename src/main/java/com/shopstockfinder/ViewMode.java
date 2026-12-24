package com.shopstockfinder;

import lombok.RequiredArgsConstructor;

/** Public because RuneLite reads it through a generated settings proxy. */
@RequiredArgsConstructor
public enum ViewMode
{
	BY_SHOP("Shop, then world"),
	BY_WORLD("All worlds");

	private final String label;

	@Override
	public String toString()
	{
		return label;
	}
}
