package com.shopstockfinder;

import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.Icon;
import lombok.RequiredArgsConstructor;
import net.runelite.client.ui.ColorScheme;

/** A plus to add an item to the shopping list, or a tick once it is there. */
@RequiredArgsConstructor
class ListIcon implements Icon
{
	private static final int SIZE = 14;
	private final boolean listed;

	@Override
	public void paintIcon(Component c, Graphics graphics, int x, int y)
	{
		Graphics2D g = (Graphics2D) graphics.create();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setStroke(new BasicStroke(2));
		g.setColor(listed ? ColorScheme.PROGRESS_COMPLETE_COLOR : ColorScheme.LIGHT_GRAY_COLOR);
		if (listed)
		{
			g.drawPolyline(new int[]{x + 2, x + 5, x + 12}, new int[]{y + 7, y + 11, y + 3}, 3);
		}
		else
		{
			g.drawLine(x + 7, y + 2, x + 7, y + 12);
			g.drawLine(x + 2, y + 7, x + 12, y + 7);
		}
		g.dispose();
	}

	@Override
	public int getIconWidth()
	{
		return SIZE;
	}

	@Override
	public int getIconHeight()
	{
		return SIZE;
	}
}
