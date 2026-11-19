package com.hobbycenter.dashboard.internal;

import java.util.ArrayList;
import java.util.List;

/**
 * Colocación de widgets en una rejilla de {@value #COLUMNS} columnas (ADR-039): cada
 * widget, en orden, va al primer hueco libre empezando por arriba a la izquierda. Es el
 * mismo algoritmo que CSS Grid con {@code grid-auto-flow: dense}, así que el frontend
 * pinta exactamente lo que se guarda.
 */
final class GridLayout {

	static final int COLUMNS = 12;

	static final int MAX_HEIGHT = 6;

	private GridLayout() {
	}

	record Size(int w, int h) {
	}

	record Cell(int x, int y, int w, int h) {
	}

	static List<Cell> place(List<Size> sizes) {
		List<boolean[]> rows = new ArrayList<>();
		List<Cell> cells = new ArrayList<>();
		for (Size size : sizes) {
			int w = Math.clamp(size.w(), 1, COLUMNS);
			int h = Math.clamp(size.h(), 1, MAX_HEIGHT);
			Cell cell = null;
			for (int y = 0; cell == null; y++) {
				for (int x = 0; x + w <= COLUMNS; x++) {
					if (free(rows, x, y, w, h)) {
						cell = new Cell(x, y, w, h);
						break;
					}
				}
			}
			for (int dy = 0; dy < h; dy++) {
				while (rows.size() <= cell.y() + dy) {
					rows.add(new boolean[COLUMNS]);
				}
				for (int dx = 0; dx < w; dx++) {
					rows.get(cell.y() + dy)[cell.x() + dx] = true;
				}
			}
			cells.add(cell);
		}
		return cells;
	}

	private static boolean free(List<boolean[]> rows, int x, int y, int w, int h) {
		for (int dy = 0; dy < h; dy++) {
			if (y + dy >= rows.size()) {
				return true;
			}
			boolean[] row = rows.get(y + dy);
			for (int dx = 0; dx < w; dx++) {
				if (row[x + dx]) {
					return false;
				}
			}
		}
		return true;
	}

}
