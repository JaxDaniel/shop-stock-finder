package com.shopstockfinder;

import java.util.Map;
import lombok.Value;

/** One shop's stock on one world. Holds nothing about the player beyond their account group. */
@Value
class ShopReport
{
	int world;
	int shopId;
	String title;
	AccountGroup group;
	Map<Integer, Integer> stock;
}
