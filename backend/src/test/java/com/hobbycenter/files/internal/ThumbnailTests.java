package com.hobbycenter.files.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

class ThumbnailTests {

	/** Una carta con las esquinas redondeadas sale en JPEG, y la esquina, del color de su borde. */
	@Test
	void roundedCornersAreFilledWithTheBorder() throws IOException {
		Thumbnail thumb = Thumbnail.of(card(600, 840, 40), 320);
		assertThat(thumb.contentType()).isEqualTo("image/jpeg");
		assertThat(thumb.extension()).isEqualTo(".jpg");
		BufferedImage image = ImageIO.read(new ByteArrayInputStream(thumb.bytes()));
		assertThat(image.getHeight()).isEqualTo(320);
		assertThat(image.getWidth()).isEqualTo(229);
		Color corner = new Color(image.getRGB(0, 0));
		assertThat(corner.getRed()).isGreaterThan(200);
		assertThat(corner.getGreen()).isGreaterThan(170);
		assertThat(corner.getBlue()).isLessThan(60);
	}

	/** Un logotipo sin fondo lo sigue teniendo transparente, y nada se agranda. */
	@Test
	void transparentDrawingsStayInPng() throws IOException {
		Thumbnail thumb = Thumbnail.of(card(200, 100, 100), 480);
		assertThat(thumb.contentType()).isEqualTo("image/png");
		BufferedImage image = ImageIO.read(new ByteArrayInputStream(thumb.bytes()));
		assertThat(image.getWidth()).isEqualTo(200);
		assertThat(image.getRGB(0, 0) >>> 24).isZero();
	}

	private static BufferedImage card(int w, int h, int radius) {
		BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setComposite(AlphaComposite.Src);
		g.setColor(new Color(240, 205, 30));
		g.fill(new RoundRectangle2D.Float(0, 0, w, h, radius, radius));
		g.dispose();
		return image;
	}

}
