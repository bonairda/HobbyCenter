package com.hobbycenter.integration.internal;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

/**
 * Imágenes del catálogo externo, más ligeras (ADR-128): algunos proveedores sirven PNG de casi 1 MB y
 * un catálogo entero son decenas de miles. Las que pesan se guardan como JPEG; si no se gana nada o
 * la imagen usa la transparencia de verdad, se queda como está.
 */
final class CatalogImages {

	/** Por debajo no se toca. */
	static final int LIGHT_BYTES = 300_000;

	private static final int MAX_SIDE = 1400;

	private static final float QUALITY = 0.85f;

	private CatalogImages() {
	}

	static byte[] compact(byte[] content) {
		if (content == null || content.length <= LIGHT_BYTES) {
			return content;
		}
		try {
			BufferedImage image = ImageIO.read(new ByteArrayInputStream(content));
			if (image == null || !opaqueEdges(image)) {
				return content;
			}
			byte[] jpeg = jpeg(flatten(image));
			return jpeg.length < content.length ? jpeg : content;
		}
		catch (IOException | RuntimeException ex) {
			// Quien la guarda decide si la imagen vale
			return content;
		}
	}

	/** Una carta solo es transparente en las esquinas: el centro de cada borde es opaco. */
	private static boolean opaqueEdges(BufferedImage image) {
		if (!image.getColorModel().hasAlpha()) {
			return true;
		}
		int w = image.getWidth();
		int h = image.getHeight();
		int margin = margin(image);
		for (int[] p : new int[][] { { w / 2, margin }, { w / 2, h - 1 - margin }, { margin, h / 2 },
				{ w - 1 - margin, h / 2 }, { w / 2, h / 2 } }) {
			if (image.getRGB(p[0], p[1]) >>> 24 < 250) {
				return false;
			}
		}
		return true;
	}

	private static int margin(BufferedImage image) {
		return Math.min(image.getWidth(), image.getHeight()) / 50;
	}

	/** Sin transparencia (las esquinas, del color del borde) y como mucho de {@value #MAX_SIDE} px. */
	private static BufferedImage flatten(BufferedImage image) {
		double scale = Math.min(1, (double) MAX_SIDE / Math.max(image.getWidth(), image.getHeight()));
		int w = Math.max(1, (int) Math.round(image.getWidth() * scale));
		int h = Math.max(1, (int) Math.round(image.getHeight() * scale));
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = out.createGraphics();
		try {
			g.setColor(new Color(image.getRGB(image.getWidth() / 2, margin(image))));
			g.fillRect(0, 0, w, h);
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
			g.drawImage(image, 0, 0, w, h, null);
		}
		finally {
			g.dispose();
		}
		return out;
	}

	private static byte[] jpeg(BufferedImage image) throws IOException {
		ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ImageOutputStream out = ImageIO.createImageOutputStream(bytes)) {
			ImageWriteParam params = writer.getDefaultWriteParam();
			params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			params.setCompressionQuality(QUALITY);
			writer.setOutput(out);
			writer.write(null, new IIOImage(image, null, null), params);
		}
		finally {
			writer.dispose();
		}
		return bytes.toByteArray();
	}

}
