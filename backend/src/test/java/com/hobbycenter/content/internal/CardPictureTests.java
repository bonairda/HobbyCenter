package com.hobbycenter.content.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.AffineTransformOp;
import java.awt.image.BufferedImage;
import java.util.Base64;
import java.util.Random;

import org.junit.jupiter.api.Test;

/** Huella del dibujo de una carta (ADR-159). */
class CardPictureTests {

	@Test
	void theSameCardIsRecognisedThroughLightAndCroppingChanges() {
		BufferedImage card = CardPictureFixtures.card(1);
		CardPicture.Print print = CardPicture.of(card);
		assertThat(CardPicture.query(card).fineScore(print)).isGreaterThan(0.99);

		// Foto más oscura, con otro tono y recortada un poco movida y grande
		BufferedImage photo = CardPictureFixtures.photo(card, 0.6f, 12, 0.02);
		double same = CardPicture.query(photo).fineScore(print);
		assertThat(same).isGreaterThan(0.85);
		for (int seed = 2; seed < 8; seed++) {
			assertThat(CardPicture.query(photo).fineScore(CardPicture.of(CardPictureFixtures.card(seed))))
				.isLessThan(same - 0.2);
		}
	}

	/** Un reflejo sobre un trozo del dibujo (ADR-218). */
	@Test
	void aGlareOverPartOfTheArtDoesNotHideTheCard() {
		BufferedImage card = CardPictureFixtures.card(1);
		CardPicture.Print print = CardPicture.of(card);
		BufferedImage photo = CardPictureFixtures.photo(card, 0.7f, 8, 0.01);
		Graphics2D g = photo.createGraphics();
		g.setColor(Color.WHITE);
		g.fillOval(40, 60, 120, 80);
		g.dispose();
		CardPicture.Query query = CardPicture.query(photo);
		double plain = java.util.Arrays.stream(query.fine())
			.mapToDouble(f -> CardPicture.similarity(f, print.fine()))
			.max()
			.orElseThrow();
		assertThat(plain).isLessThan(0.85);
		assertThat(query.fineScore(print)).isGreaterThan(0.9);
		for (int seed = 2; seed < 12; seed++) {
			assertThat(query.fineScore(CardPicture.of(CardPictureFixtures.card(seed)))).isLessThan(0.8);
		}
	}

	@Test
	void theThumbnailGivesTheSamePrint() {
		BufferedImage card = CardPictureFixtures.card(3);
		BufferedImage thumb = new BufferedImage(card.getWidth() / 2, card.getHeight() / 2, BufferedImage.TYPE_INT_RGB);
		new AffineTransformOp(AffineTransform.getScaleInstance(0.5, 0.5), AffineTransformOp.TYPE_BILINEAR).filter(card,
				thumb);
		assertThat(CardPicture.similarity(CardPicture.of(card).fine(), CardPicture.of(thumb).fine())).isGreaterThan(0.97);
	}

	@Test
	void aFlatImageHasNoPrintToCompare() {
		BufferedImage flat = new BufferedImage(63, 88, BufferedImage.TYPE_INT_RGB);
		CardPicture.Print print = CardPicture.of(flat);
		assertThat(print.fine()).containsOnly((byte) 0);
		assertThat(CardPicture.similarity(print.fine(), CardPicture.of(CardPictureFixtures.card(1)).fine())).isZero();
	}

	/** Los mismos números que el móvil ({@code card-picture.spec.ts}): si cambia uno, los dos. */
	@Test
	void matchesWhatThePhoneComputes() {
		BufferedImage image = new BufferedImage(40, 56, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < 56; y++) {
			for (int x = 0; x < 40; x++) {
				image.setRGB(x, y, ((x * 6) << 16) | ((y * 4) << 8) | ((x * y) % 256));
			}
		}
		CardPicture.Query query = CardPicture.query(image);
		assertThat(java.util.Arrays.copyOf(query.fine()[13], 12))
			.containsExactly(-101, -82, -64, -46, -27, -9, 9, 27, 46, 64, 82, 101);
		assertThat(java.util.Arrays.copyOf(query.coarse()[0], 12))
			.containsExactly(-75, -46, -17, 14, 46, 77, -75, -46, -17, 14, 46, 77);
		assertThat(java.util.Arrays.copyOfRange(query.fine()[26], 200, 212))
			.containsExactly(-27, -27, -27, -27, -11, -11, -11, -11, -11, -11, -11, -11);
	}

	@Test
	void onlyTheExpectedSizeIsAccepted() {
		assertThat(CardPicture.Query.decode(null)).isNull();
		assertThat(CardPicture.Query.decode("no es base64!")).isNull();
		assertThat(CardPicture.Query.decode(Base64.getEncoder().encodeToString(new byte[100]))).isNull();
		byte[] ok = new byte[CardPicture.VARIANTS * CardPicture.VARIANT_BYTES];
		assertThat(CardPicture.Query.decode(Base64.getEncoder().encodeToString(ok))).isNotNull();
		assertThat(CardPicture.VARIANTS).isEqualTo(27);
	}

	/** Cartas inventadas: un marco igual para todas y un dibujo de manchas al azar. */
	static final class CardPictureFixtures {

		private CardPictureFixtures() {
		}

		static BufferedImage card(int seed) {
			Random random = new Random(seed);
			BufferedImage image = new BufferedImage(315, 440, BufferedImage.TYPE_INT_RGB);
			Graphics2D g = image.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setColor(new Color(200, 190, 60));
			g.fillRect(0, 0, 315, 440);
			g.setColor(new Color(random.nextInt(256), random.nextInt(256), random.nextInt(256)));
			g.fillRect(16, 26, 283, 250);
			for (int i = 0; i < 14; i++) {
				g.setColor(new Color(random.nextInt(256), random.nextInt(256), random.nextInt(256)));
				g.fillOval(16 + random.nextInt(240), 26 + random.nextInt(210), 20 + random.nextInt(110),
						20 + random.nextInt(110));
			}
			g.setColor(Color.WHITE);
			g.fillRect(16, 290, 283, 130);
			g.dispose();
			return image;
		}

		/** Como una foto: más luz o menos, otro tono y el recorte un poco movido y ampliado. */
		static BufferedImage photo(BufferedImage card, float light, int tint, double shift) {
			int w = card.getWidth();
			int h = card.getHeight();
			BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
			Graphics2D g = out.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g.drawImage(card, (int) (-shift * w), (int) (shift * h), (int) (w * 1.02), (int) (h * 1.02), null);
			g.dispose();
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					int rgb = out.getRGB(x, y);
					int r = Math.min(255, (int) (((rgb >> 16) & 0xff) * light) + tint);
					int gg = Math.min(255, (int) (((rgb >> 8) & 0xff) * light));
					int b = Math.min(255, (int) ((rgb & 0xff) * light));
					out.setRGB(x, y, (r << 16) | (gg << 8) | b);
				}
			}
			return out;
		}

	}

}
