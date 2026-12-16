package com.hobbycenter.collection.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.hobbycenter.collection.internal.ForeignFormats.Format;
import com.hobbycenter.collection.internal.ForeignFormats.Table;
import com.hobbycenter.shared.web.ApiException;

/** Exportaciones de otras apps (ADR-105) traducidas a las columnas del importador. */
class ForeignFormatsTests {

	private static List<String> row(Table t, int i) {
		return t.rows().get(i);
	}

	private static String col(Table t, int i, String name) {
		return row(t, i).get(ForeignFormats.HEADER.indexOf(name));
	}

	@Test
	void goodreads() {
		// Goodreads exporta los ISBN como ="..." (con las comillas dobladas del CSV)
		String csv = "Book Id,Title,Author,ISBN,ISBN13,My Rating,Date Read,Exclusive Shelf,Owned Copies\n"
				+ "1,Dune,Frank Herbert,\"=\"\"0441172717\"\"\",\"=\"\"9780441172719\"\"\",4,2024/03/02,read,1\n"
				+ "2,Hyperion,Dan Simmons,\"=\"\"\"\"\",\"=\"\"\"\"\",0,,to-read,0\n"
				+ "3,Neuromante,William Gibson,,,5,,currently-reading,0\n";
		Table t = ForeignFormats.read(csv, Format.AUTO);
		assertThat(t.source()).isEqualTo(Format.GOODREADS);
		assertThat(col(t, 1, "code")).isEqualTo("9780441172719");
		assertThat(col(t, 1, "personal_rating")).isEqualTo("8");
		assertThat(col(t, 1, "tracking_status")).isEqualTo("COMPLETED");
		assertThat(col(t, 1, "finished_at")).isEqualTo("2024-03-02");
		assertThat(col(t, 1, "in_collection")).isEqualTo("true");
		assertThat(col(t, 2, "in_wishlist")).isEqualTo("true");
		assertThat(col(t, 2, "in_collection")).isEqualTo("false");
		assertThat(col(t, 2, "personal_rating")).isEmpty();
		assertThat(col(t, 3, "tracking_status")).isEqualTo("IN_PROGRESS");
	}

	@Test
	void letterboxdDiaryAndWatchlist() {
		String csv = """
				Date,Name,Year,Letterboxd URI,Rating,Rewatch,Tags,Watched Date
				2024-05-01,Alien,1979,https://boxd.it/x,4.5,,,2024-04-30
				""";
		Table diary = ForeignFormats.read(csv, Format.AUTO);
		assertThat(diary.source()).isEqualTo(Format.LETTERBOXD);
		assertThat(col(diary, 1, "title")).isEqualTo("Alien");
		assertThat(col(diary, 1, "personal_rating")).isEqualTo("9");
		assertThat(col(diary, 1, "finished_at")).isEqualTo("2024-04-30");
		Table watchlist = ForeignFormats.read("Date,Name,Year,Letterboxd URI\n2024-01-01,Ran,1985,https://boxd.it/y\n",
				Format.LETTERBOXD_WATCHLIST);
		assertThat(col(watchlist, 1, "in_wishlist")).isEqualTo("true");
		assertThat(col(watchlist, 1, "tracking_status")).isEmpty();
	}

	@Test
	void boardGameGeek() {
		Table t = ForeignFormats.read("""
				objectname,objectid,rating,numplays,own,fortrade,want,wanttobuy,prevowned,wishlist,wishlistpriority,comment
				Catan,13,7.5,10,1,1,0,0,0,0,,Con la expansión
				Brass,28720,N/A,0,0,0,0,0,0,1,2,
				Monopoly,1406,3,2,0,0,0,0,1,0,,
				""", Format.AUTO);
		assertThat(t.source()).isEqualTo(Format.BGG);
		assertThat(t.rows()).hasSize(3); // Monopoly ni se tiene ni se quiere
		assertThat(col(t, 1, "personal_rating")).isEqualTo("8");
		assertThat(col(t, 1, "for_trade")).isEqualTo("true");
		assertThat(col(t, 1, "notes")).isEqualTo("Con la expansión");
		assertThat(col(t, 2, "in_wishlist")).isEqualTo("true");
		assertThat(col(t, 2, "wishlist_priority")).isEqualTo("2");
		assertThat(col(t, 2, "personal_rating")).isEmpty();
	}

	@Test
	void myAnimeList() {
		Table t = ForeignFormats.read("""
				<?xml version="1.0" encoding="UTF-8" ?>
				<myanimelist>
				  <anime><series_title><![CDATA[Cowboy Bebop]]></series_title><my_score>9</my_score>
				    <my_status>Completed</my_status><my_start_date>2020-01-02</my_start_date>
				    <my_finish_date>2020-02-03</my_finish_date></anime>
				  <anime><series_title>Mushishi</series_title><my_score>0</my_score><my_status>Plan to Watch</my_status>
				    <my_start_date>0000-00-00</my_start_date></anime>
				  <manga><manga_title>Berserk</manga_title><my_score>10</my_score><my_status>Reading</my_status><my_read_chapters>364</my_read_chapters></manga>
				</myanimelist>
				""", Format.AUTO);
		assertThat(t.source()).isEqualTo(Format.MAL);
		assertThat(col(t, 1, "title")).isEqualTo("Cowboy Bebop");
		assertThat(col(t, 1, "personal_rating")).isEqualTo("9");
		assertThat(col(t, 1, "started_at")).isEqualTo("2020-01-02");
		assertThat(col(t, 2, "in_wishlist")).isEqualTo("true");
		assertThat(col(t, 2, "personal_rating")).isEmpty();
		assertThat(col(t, 3, "tracking_status")).isEqualTo("IN_PROGRESS");
		assertThat(col(t, 3, "progress")).isEqualTo("364");
	}

	@Test
	void rejectsXmlWithEntitiesAndOtherXml() {
		assertThatThrownBy(() -> ForeignFormats.read("""
				<?xml version="1.0"?><!DOCTYPE x [<!ENTITY e SYSTEM "file:///etc/passwd">]>
				<myanimelist><anime><series_title>&e;</series_title></anime></myanimelist>
				""", Format.AUTO)).isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> ForeignFormats.read("<html><body/></html>", Format.AUTO))
			.isInstanceOf(ApiException.class);
	}

	@Test
	void plainCsvIsLeftAsIs() {
		Table t = ForeignFormats.read("title,quantity\nCatan,2\n", Format.AUTO);
		assertThat(t.source()).isEqualTo(Format.CSV);
		assertThat(row(t, 0)).containsExactly("title", "quantity");
	}

	@Test
	void ratingsAndStatesAreAdapted() {
		assertThat(ForeignFormats.scale("2.5", 5)).isEqualTo("5");
		assertThat(ForeignFormats.scale("0.5", 5)).isEqualTo("1");
		assertThat(ForeignFormats.scale("0", 10)).isEmpty();
		assertThat(CollectionImportService.adaptStatus("IN_PROGRESS", List.of("PLAYING", "COMPLETED")))
			.isEqualTo("PLAYING");
		assertThat(CollectionImportService.adaptStatus("PLANNED", List.of("BACKLOG", "COMPLETED"))).isEqualTo("BACKLOG");
		assertThat(CollectionImportService.adaptStatus("COMPLETED", List.of("COMPLETED"))).isEqualTo("COMPLETED");
		assertThat(CollectionImportService.adaptStatus("DROPPED", List.of("COMPLETED"))).isNull();
	}

}
