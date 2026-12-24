package com.shopstockfinder;

import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import javax.swing.Icon;
import lombok.RequiredArgsConstructor;
import net.runelite.client.ui.ColorScheme;

/** Drawn rather than typed, because the RuneScape fonts have no star. */
@RequiredArgsConstructor
class StarIcon implements Icon
{
	private static final int SIZE = 14;
	private final boolean filled;

	@Override
	public void paintIcon(Component c, Graphics graphics, int x, int y)
	{
		Path2D star = new Path2D.Double();
		for (int i = 0; i < 10; i++)
		{
			double radius = i % 2 == 0 ? SIZE / 2.0 - 0.5 : SIZE / 5.0;
			double angle = Math.PI * i / 5 - Math.PI / 2;
			double px = x + SIZE / 2.0 + radius * Math.cos(angle);
			double py = y + SIZE / 2.0 + radius * Math.sin(angle);
			if (i == 0)
			{
				star.moveTo(px, py);
			}
			else
			{
				star.lineTo(px, py);
			}
		}
		star.closePath();
		Graphics2D g = (Graphics2D) graphics.create();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setColor(filled ? new Color(255, 205, 70) : ColorScheme.LIGHT_GRAY_COLOR);
		if (filled)
		{
			g.fill(star);
		}
		g.draw(star);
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
