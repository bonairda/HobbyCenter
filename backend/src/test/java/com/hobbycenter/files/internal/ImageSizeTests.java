package com.hobbycenter.files.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.zip.CRC32;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import com.hobbycenter.shared.web.ApiException;

/** Una imagen pequeña que dice medir muchísimo no se llega a abrir (ADR-207). */
class ImageSizeTests {

	@Test
	void refusesHugeDimensionsWithoutDecoding() throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(8, 6, BufferedImage.TYPE_INT_RGB), "png", out);
		byte[] png = out.toByteArray();
		assertThat(FileService.read(png).getWidth()).isEqualTo(8);
		ByteBuffer.wrap(png).putInt(16, 60_000).putInt(20, 60_000);
		CRC32 crc = new CRC32();
		crc.update(png, 12, 17);
		ByteBuffer.wrap(png).putInt(29, (int) crc.getValue());
		assertThatThrownBy(() -> FileService.read(png)).isInstanceOf(ApiException.class)
			.hasMessageContaining("too many pixels");
	}

}
