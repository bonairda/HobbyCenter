package com.hobbycenter.integration.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Random;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

/** Imágenes más ligeras al importar un catálogo entero (ADR-128). */
class CatalogImagesTests {

	@Test
	void heavyCardsBecomeJpegWithTheCornersFilled() throws IOException {
		byte[] png = card(734, 1024, 0);
		byte[] out = CatalogImages.compact(png);
		assertThat(out.length).isLessThan(png.length / 2);
		BufferedImage image = ImageIO.read(new ByteArrayInputStream(out));
		assertThat(image.getWidth()).isEqualTo(734);
		assertThat(image.getColorModel().hasAlpha()).isFalse();
		// La esquina era transparente: queda del color del borde, no blanca ni negra
		Color corner = new Color(image.getRGB(1, 1));
		assertThat(corner.getRed()).isBetween(210, 255);
		assertThat(corner.getBlue()).isLessThan(90);
	}

	@Test
	void lightOrTrulyTransparentImagesStayAsTheyAre() throws IOException {
		byte[] light = new byte[CatalogImages.LIGHT_BYTES];
		assertThat(CatalogImages.compact(light)).isSameAs(light);
		byte[] logo = card(734, 1024, 200);
		assertThat(CatalogImages.compact(logo)).isSameAs(logo);
		byte[] notAnImage = new byte[CatalogImages.LIGHT_BYTES + 1];
		assertThat(CatalogImages.compact(notAnImage)).isSameAs(notAnImage);
	}

	/** Carta con borde amarillo, ruido dentro y {@code gap} px transparentes alrededor (además de las esquinas). */
	private static byte[] card(int w, int h, int gap) throws IOException {
		BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		Random random = new Random(7);
		for (int x = gap; x < w - gap; x++) {
			for (int y = gap; y < h - gap; y++) {
				boolean corner = (x < 20 || x >= w - 20) && (y < 20 || y >= h - 20);
				boolean border = x < 40 || y < 40 || x >= w - 40 || y >= h - 40;
				image.setRGB(x, y, corner ? 0 : border ? 0xFFF0D030 : 0xFF000000 | 0x404040 + random.nextInt(0x1F) * 0x010101);
			}
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(image, "png", out);
		return out.toByteArray();
	}

}
