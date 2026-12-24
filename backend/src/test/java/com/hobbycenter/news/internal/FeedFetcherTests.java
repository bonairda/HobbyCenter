package com.hobbycenter.news.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.Test;

class FeedFetcherTests {

	@Test
	void unzipsWhatComesZippedWithoutAsking() throws IOException {
		byte[] feed = "<rss/>".getBytes();
		assertThat(FeedFetcher.read(new ByteArrayInputStream(feed), 100)).isEqualTo(feed);
		assertThat(FeedFetcher.read(new ByteArrayInputStream(zip(feed)), 100)).isEqualTo(feed);
	}

	@Test
	void theLimitCountsUnzipped() throws IOException {
		byte[] bomb = zip(new byte[100_000]);
		assertThat(bomb.length).isLessThan(1000);
		assertThatThrownBy(() -> FeedFetcher.read(new ByteArrayInputStream(bomb), 1000))
			.isInstanceOf(FeedFetcher.FetchException.class)
			.hasMessageContaining("larger");
	}

	private static byte[] zip(byte[] plain) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (GZIPOutputStream gzip = new GZIPOutputStream(out)) {
			gzip.write(plain);
		}
		return out.toByteArray();
	}

}
