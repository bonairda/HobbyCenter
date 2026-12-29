package com.hobbycenter.news.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.hobbycenter.news.internal.FeedParser.FeedEntry;

class FeedParserTests {

	private static List<FeedEntry> parse(String xml) {
		return FeedParser.parse(xml.getBytes(StandardCharsets.UTF_8), 50);
	}

	@Test
	void readsRss1WithDublinCoreDatesAndMediaThumbnails() {
		List<FeedEntry> entries = parse("""
				<rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#" xmlns="http://purl.org/rss/1.0/"
				         xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:media="http://search.yahoo.com/mrss/">
				  <item rdf:about="https://a.example/1">
				    <title>Uno &#233;pico &#x2014; dos</title>
				    <link>https://a.example/1</link>
				    <dc:date>2026-11-01T10:00:00+02:00</dc:date>
				    <media:thumbnail url="https://a.example/1.jpg"/>
				  </item>
				</rdf:RDF>
				""");
		assertThat(entries).singleElement().satisfies(e -> {
			assertThat(e.title()).isEqualTo("Uno épico — dos");
			assertThat(e.externalId()).isEqualTo("https://a.example/1");
			assertThat(e.publishedAt()).isEqualTo(Instant.parse("2026-11-01T08:00:00Z"));
			assertThat(e.imageUrl()).isEqualTo("https://a.example/1.jpg");
		});
	}

	@Test
	void ignoresNonHttpLinksAndLimitsEntries() {
		String item = "<item><title>T%d</title><link>%s</link></item>";
		String xml = "<rss><channel>" + item.formatted(1, "javascript:alert(1)") + item.formatted(2, "https://b.example/2")
				+ item.formatted(3, "https://b.example/3") + "</channel></rss>";
		assertThat(FeedParser.parse(xml.getBytes(StandardCharsets.UTF_8), 1)).extracting(FeedEntry::url)
			.containsExactly("https://b.example/2");
	}

	@Test
	void rejectsDoctypeAndNonFeeds() {
		assertThatThrownBy(() -> parse("""
				<?xml version="1.0"?>
				<!DOCTYPE rss [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
				<rss><channel><item><title>&xxe;</title><link>https://x.example</link></item></channel></rss>
				""")).isInstanceOf(FeedParser.InvalidFeedException.class);
		assertThatThrownBy(() -> parse("<html/>")).isInstanceOf(FeedParser.InvalidFeedException.class);
	}

	@Test
	void readsAThumbnailWrittenInsideTheTag() {
		String xml = """
				<rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/"><channel><item><title>A</title>
				<link>https://a.example/1</link><media:thumbnail>https://img.example/a.jpg</media:thumbnail></item></channel></rss>
				""";
		assertThat(FeedParser.parse(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8), 5).getFirst().imageUrl())
			.isEqualTo("https://img.example/a.jpg");
	}

	@Test
	void findsTheImageAPageSharesInAnyOrder() {
		String page = "https://a.example/news/1";
		assertThat(FeedParser.pageImage(
				"<head><meta property=\"og:image:width\" content=\"9\"><meta content='/img/b.jpg?x=1&amp;y=2' property='og:image'/>", page))
			.isEqualTo("https://a.example/img/b.jpg?x=1&y=2");
		assertThat(FeedParser.pageImage("<meta property=\"og:image\" content=\"javascript:alert(1)\">", page)).isNull();
		assertThat(FeedParser.pageImage("<title>Nada</title>", page)).isNull();
	}

	@Test
	void blocksPrivateAddressesUnlessAllowed() {
		FeedFetcher strict = new FeedFetcher(new NewsProperties(Duration.ofSeconds(1), 1000, 10, false, Duration.ofDays(1)));
		for (String url : List.of("http://127.0.0.1/feed", "http://10.0.0.5/feed", "http://192.168.1.1/",
				"http://169.254.169.254/latest", "http://[::1]/", "file:///etc/passwd")) {
			assertThatThrownBy(() -> strict.check(URI.create(url))).as(url).isInstanceOf(FeedFetcher.FetchException.class);
		}
		FeedFetcher lenient = new FeedFetcher(new NewsProperties(Duration.ofSeconds(1), 1000, 10, true, Duration.ofDays(1)));
		lenient.check(URI.create("http://127.0.0.1/feed"));
	}

}
