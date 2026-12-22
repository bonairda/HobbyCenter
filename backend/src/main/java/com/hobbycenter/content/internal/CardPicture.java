package com.hobbycenter.content.internal;

import java.awt.image.BufferedImage;
import java.util.Base64;

/**
 * Huella de la imagen de una carta para reconocerla por su dibujo (ADR-159).
 *
 * <p>
 * Se toma la zona del dibujo (la parte de arriba de la carta, la misma para todos los
 * juegos), se divide en una cuadrícula y se guarda el color medio de cada celda en rojo,
 * verde y azul, centrado y normalizado por canal para que dé igual la luz y el tono de la
 * foto. Dos huellas se comparan con el coseno: 1 es la misma imagen.
 *
 * <p>
 * El móvil calcula lo mismo (<code>shared/scan/card-picture.ts</code>) desde la foto
 * recortada y manda {@link #VARIANTS} variantes, con la zona un poco movida y escalada,
 * porque el recorte de la foto nunca es exacto; aquí se queda la mejor. Las dos
 * implementaciones tienen que dar los mismos números: si se cambia algo, en las dos.
 */
final class CardPicture {

	/** Zona del dibujo en fracciones de la carta: x0, y0, x1, y1. */
	static final double[] REGION = { 0.05, 0.06, 0.95, 0.62 };

	/** Celdas por lado de la huella fina y de la gruesa (para descartar rápido). */
	static final int FINE = 12;

	static final int COARSE = 6;

	static final int FINE_BYTES = FINE * FINE * 3;

	static final int COARSE_BYTES = COARSE * COARSE * 3;

	/** Bytes de una variante en lo que manda el móvil: la fina y luego la gruesa. */
	static final int VARIANT_BYTES = FINE_BYTES + COARSE_BYTES;

	/** Desplazamientos (fracción de la carta) y escalas de las variantes. */
	static final double[] SHIFTS = { -0.02, 0, 0.02 };

	static final double[] SCALES = { 0.97, 1, 1.03 };

	static final int VARIANTS = SHIFTS.length * SHIFTS.length * SCALES.length;

	private CardPicture() {
	}

	/** Huella de la portada del catálogo: fina y gruesa, sin variantes. */
	static Print of(BufferedImage image) {
		Pixels px = Pixels.of(image);
		return new Print(describe(px, REGION, FINE), describe(px, REGION, COARSE));
	}

	/** Lo que mandaría el móvil para esta imagen: todas las variantes (para los tests). */
	static Query query(BufferedImage image) {
		Pixels px = Pixels.of(image);
		byte[] all = new byte[VARIANTS * VARIANT_BYTES];
		int v = 0;
		for (double[] region : variantRegions()) {
			System.arraycopy(describe(px, region, FINE), 0, all, v * VARIANT_BYTES, FINE_BYTES);
			System.arraycopy(describe(px, region, COARSE), 0, all, v * VARIANT_BYTES + FINE_BYTES, COARSE_BYTES);
			v++;
		}
		return Query.decode(Base64.getEncoder().encodeToString(all));
	}

	/** Zonas de las variantes, en el mismo orden que el móvil: desplazamiento x, y, escala. */
	static double[][] variantRegions() {
		double cx = (REGION[0] + REGION[2]) / 2;
		double cy = (REGION[1] + REGION[3]) / 2;
		double hw = (REGION[2] - REGION[0]) / 2;
		double hh = (REGION[3] - REGION[1]) / 2;
		double[][] out = new double[VARIANTS][];
		int i = 0;
		for (double dx : SHIFTS) {
			for (double dy : SHIFTS) {
				for (double s : SCALES) {
					out[i++] = new double[] { cx + dx - hw * s, cy + dy - hh * s, cx + dx + hw * s, cy + dy + hh * s };
				}
			}
		}
		return out;
	}

	/**
	 * Color medio de cada celda (un píxel cuenta en la celda donde cae su centro), centrado y
	 * normalizado por canal, y pasado a bytes con signo (el mayor valor absoluto, 127). Los
	 * bordes de las celdas se calculan igual que en el móvil.
	 */
	static byte[] describe(Pixels px, double[] region, int cells) {
		int[] xs = new int[cells + 1];
		int[] ys = new int[cells + 1];
		for (int c = 0; c <= cells; c++) {
			xs[c] = firstPixel(region[0] + (region[2] - region[0]) * c / cells, px.width);
			ys[c] = firstPixel(region[1] + (region[3] - region[1]) * c / cells, px.height);
		}
		int n = cells * cells;
		double[] v = new double[n * 3];
		for (int cy = 0; cy < cells; cy++) {
			for (int cx = 0; cx < cells; cx++) {
				long r = 0;
				long g = 0;
				long b = 0;
				for (int y = ys[cy]; y < ys[cy + 1]; y++) {
					for (int x = xs[cx]; x < xs[cx + 1]; x++) {
						int rgb = px.rgb[y * px.width + x];
						r += (rgb >> 16) & 0xff;
						g += (rgb >> 8) & 0xff;
						b += rgb & 0xff;
					}
				}
				long count = (long) (xs[cx + 1] - xs[cx]) * (ys[cy + 1] - ys[cy]);
				int c = cy * cells + cx;
				v[c] = count > 0 ? (double) r / count : 0;
				v[n + c] = count > 0 ? (double) g / count : 0;
				v[2 * n + c] = count > 0 ? (double) b / count : 0;
			}
		}
		for (int ch = 0; ch < 3; ch++) {
			double mean = 0;
			for (int c = 0; c < n; c++) {
				mean += v[ch * n + c];
			}
			mean /= n;
			double norm = 0;
			for (int c = 0; c < n; c++) {
				v[ch * n + c] -= mean;
				norm += v[ch * n + c] * v[ch * n + c];
			}
			norm = Math.sqrt(norm);
			for (int c = 0; c < n; c++) {
				v[ch * n + c] = norm < 1e-6 ? 0 : v[ch * n + c] / norm;
			}
		}
		double max = 0;
		for (double d : v) {
			max = Math.max(max, Math.abs(d));
		}
		byte[] out = new byte[v.length];
		for (int i = 0; i < v.length; i++) {
			out[i] = max == 0 ? 0 : (byte) Math.round(v[i] / max * 127);
		}
		return out;
	}

	/** Primer píxel cuyo centro cae en o después del borde {@code edge} (fracción de {@code size}). */
	private static int firstPixel(double edge, int size) {
		return (int) Math.min(size, Math.max(0, Math.ceil(edge * size - 0.5)));
	}

	/** Coseno entre dos huellas de la misma longitud. */
	static double similarity(byte[] a, byte[] b) {
		return similarity(a, norm(a), b, norm(b));
	}

	/** Con las normas ya calculadas: son 27 variantes contra todo el catálogo. */
	private static double similarity(byte[] a, double normA, byte[] b, double normB) {
		int dot = 0;
		for (int i = 0; i < a.length; i++) {
			dot += a[i] * b[i];
		}
		return normA == 0 || normB == 0 ? 0 : dot / (normA * normB);
	}

	private static double norm(byte[] a) {
		int sum = 0;
		for (byte x : a) {
			sum += x * x;
		}
		return Math.sqrt(sum);
	}

	/** Parte de las celdas que se descarta: lo que suele tapar un brillo. */
	static final double GLARE = 0.25;

	/** Variantes (las más parecidas) que se comparan sin el brillo. */
	private static final int CLOSEST = 4;

	/**
	 * Parecido sin contar las celdas que menos casan (ADR-218): un reflejo tapa un trozo del dibujo y
	 * estropea la media de todo. Dos vueltas: se quitan las peores y se vuelve a medir con el resto.
	 */
	static double similarityWithoutGlare(byte[] photo, byte[] print) {
		int n = photo.length / 3;
		boolean[] out = new boolean[n];
		double[] off = new double[n];
		for (int round = 0;; round++) {
			double[] meanA = new double[3];
			double[] meanB = new double[3];
			int kept = 0;
			for (int i = 0; i < n; i++) {
				if (out[i]) {
					continue;
				}
				kept++;
				for (int ch = 0; ch < 3; ch++) {
					meanA[ch] += photo[ch * n + i];
					meanB[ch] += print[ch * n + i];
				}
			}
			double aa = 0;
			double bb = 0;
			double ab = 0;
			for (int ch = 0; ch < 3; ch++) {
				meanA[ch] /= kept;
				meanB[ch] /= kept;
				for (int i = 0; i < n; i++) {
					if (!out[i]) {
						double x = photo[ch * n + i] - meanA[ch];
						double y = print[ch * n + i] - meanB[ch];
						aa += x * x;
						bb += y * y;
						ab += x * y;
					}
				}
			}
			if (aa == 0 || bb == 0) {
				return 0;
			}
			if (round == 2) {
				return ab / Math.sqrt(aa * bb);
			}
			double scale = ab / bb;
			for (int i = 0; i < n; i++) {
				off[i] = 0;
				for (int ch = 0; ch < 3; ch++) {
					double d = photo[ch * n + i] - meanA[ch] - scale * (print[ch * n + i] - meanB[ch]);
					off[i] += d * d;
				}
			}
			double[] sorted = off.clone();
			java.util.Arrays.sort(sorted);
			double limit = sorted[(int) (n * (1 - GLARE))];
			for (int i = 0; i < n; i++) {
				out[i] = off[i] >= limit && limit > 0;
			}
		}
	}

	/** Huella de una portada del catálogo. */
	record Print(byte[] fine, byte[] coarse, double fineNorm, double coarseNorm) {

		Print(byte[] fine, byte[] coarse) {
			this(fine, coarse, norm(fine), norm(coarse));
		}

	}

	/** Lo que manda el móvil: {@link #VARIANTS} variantes de la foto. */
	record Query(byte[][] fine, byte[][] coarse, double[] fineNorm, double[] coarseNorm) {

		Query(byte[][] fine, byte[][] coarse) {
			this(fine, coarse, java.util.Arrays.stream(fine).mapToDouble(CardPicture::norm).toArray(),
					java.util.Arrays.stream(coarse).mapToDouble(CardPicture::norm).toArray());
		}

		/** Lee el base64 del móvil; null si no tiene la forma esperada. */
		static Query decode(String base64) {
			if (base64 == null || base64.isBlank()) {
				return null;
			}
			byte[] all;
			try {
				all = Base64.getDecoder().decode(base64.trim());
			}
			catch (IllegalArgumentException e) {
				return null;
			}
			if (all.length != VARIANTS * VARIANT_BYTES) {
				return null;
			}
			byte[][] fine = new byte[VARIANTS][FINE_BYTES];
			byte[][] coarse = new byte[VARIANTS][COARSE_BYTES];
			for (int v = 0; v < VARIANTS; v++) {
				System.arraycopy(all, v * VARIANT_BYTES, fine[v], 0, FINE_BYTES);
				System.arraycopy(all, v * VARIANT_BYTES + FINE_BYTES, coarse[v], 0, COARSE_BYTES);
			}
			return new Query(fine, coarse);
		}

		/** El mejor coseno de las variantes gruesas con una portada. */
		double coarseScore(Print print) {
			double best = -1;
			for (int v = 0; v < coarse.length; v++) {
				best = Math.max(best, similarity(coarse[v], coarseNorm[v], print.coarse(), print.coarseNorm()));
			}
			return best;
		}

		/** El mejor parecido de las variantes finas con una portada, sin contar los brillos. */
		double fineScore(Print print) {
			double[] all = new double[fine.length];
			for (int v = 0; v < fine.length; v++) {
				all[v] = similarity(fine[v], fineNorm[v], print.fine(), print.fineNorm());
			}
			double[] sorted = all.clone();
			java.util.Arrays.sort(sorted);
			double from = sorted[sorted.length - CLOSEST];
			double best = -1;
			for (int v = 0; v < fine.length; v++) {
				if (all[v] >= from) {
					best = Math.max(best, similarityWithoutGlare(fine[v], print.fine()));
				}
			}
			return best;
		}

	}

	/** Píxeles RGB de una imagen, leídos una vez. */
	record Pixels(int width, int height, int[] rgb) {

		static Pixels of(BufferedImage image) {
			int w = image.getWidth();
			int h = image.getHeight();
			return new Pixels(w, h, image.getRGB(0, 0, w, h, null, 0, w));
		}

	}

}
