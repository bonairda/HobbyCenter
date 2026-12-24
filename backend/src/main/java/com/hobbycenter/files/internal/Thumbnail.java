package com.hobbycenter.files.internal;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

/**
 * Copia reducida de una imagen (ADR-285). Sale en JPEG, que pesa unas ocho veces menos que PNG. Solo sigue en
 * PNG si la transparencia es parte del dibujo (un logotipo); las esquinas redondeadas de una carta se rellenan
 * con el color de su borde.
 */
record Thumbnail(byte[] bytes, String contentType, String extension) {

	/** Hasta aquí, lo transparente son esquinas o bordes suavizados: en las cartas es en torno al 0,2 %. */
	private static final double CORNERS = 0.02;

	/** Con el lado mayor de {@code side} como mucho; nunca agranda. Null si no se pudo escribir. */
	static Thumbnail of(BufferedImage image, int side) {
		int w = image.getWidth();
		int h = image.getHeight();
		double scale = Math.min(1, (double) side / Math.max(w, h));
		int tw = Math.max(1, (int) Math.round(w * scale));
		int th = Math.max(1, (int) Math.round(h * scale));
		boolean alpha = image.getColorModel().hasAlpha();
		BufferedImage small = new BufferedImage(tw, th, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
		Graphics2D g = small.createGraphics();
		try {
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
			g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
			g.drawImage(image, 0, 0, tw, th, null);
		}
		finally {
			g.dispose();
		}
		boolean png = alpha && transparent(small) > CORNERS;
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try {
			if (!ImageIO.write(alpha && !png ? filled(small) : small, png ? "png" : "jpg", out)) {
				return null;
			}
		}
		catch (IOException ex) {
			return null;
		}
		return new Thumbnail(out.toByteArray(), png ? "image/png" : "image/jpeg", png ? ".png" : ".jpg");
	}

	/** Qué parte de la imagen deja ver el fondo. */
	private static double transparent(BufferedImage image) {
		int[] pixels = image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
		int n = 0;
		for (int p : pixels) {
			if (p >>> 24 < 250) {
				n++;
			}
		}
		return (double) n / pixels.length;
	}

	/** Lo transparente toma el color opaco más cercano de su fila. */
	private static BufferedImage filled(BufferedImage image) {
		int w = image.getWidth();
		int h = image.getHeight();
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		int[] row = new int[w];
		for (int y = 0; y < h; y++) {
			image.getRGB(0, y, w, 1, row, 0, w);
			int[] done = new int[w];
			for (int x = 0; x < w; x++) {
				done[x] = over(row[x], nearest(row, x));
			}
			out.setRGB(0, y, w, 1, done, 0, w);
		}
		return out;
	}

	private static int nearest(int[] row, int x) {
		if (row[x] >>> 24 >= 250) {
			return row[x];
		}
		for (int d = 1; d < row.length; d++) {
			if (x - d >= 0 && row[x - d] >>> 24 >= 250) {
				return row[x - d];
			}
			if (x + d < row.length && row[x + d] >>> 24 >= 250) {
				return row[x + d];
			}
		}
		return 0xFFFFFFFF;
	}

	/** El color {@code top}, medio transparente, sobre {@code base}. */
	private static int over(int top, int base) {
		int a = top >>> 24;
		int out = 0;
		for (int shift = 16; shift >= 0; shift -= 8) {
			out |= (((top >> shift & 0xFF) * a + (base >> shift & 0xFF) * (255 - a)) / 255) << shift;
		}
		return out;
	}

}
