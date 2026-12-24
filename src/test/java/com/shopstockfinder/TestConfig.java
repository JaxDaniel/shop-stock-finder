package com.shopstockfinder;

/** The settings as they are on a fresh install. */
class TestConfig implements ShopStockConfig
{
	static final Tuning TUNING = Tuning.of(new TestConfig());

	@Override
	public void setViewMode(ViewMode mode)
	{
	}

	@Override
	public void setSortOrder(SortOrder order)
	{
	}

	@Override
	public void setMinimumStock(int minimum)
	{
	}

	@Override
	public void setHideDangerous(boolean hide)
	{
	}
}
