package com.shopstockfinder;

import lombok.Value;

/** Something the player bought. Kept on this computer only, never sent to the stock server. */
@Value
class Purchase
{
	int itemId;
	String itemName;
	int quantity;
	String shopName;
	int world;
	long time;
}
