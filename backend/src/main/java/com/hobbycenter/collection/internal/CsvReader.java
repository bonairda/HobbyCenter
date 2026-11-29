package com.hobbycenter.collection.internal;

import java.util.ArrayList;
import java.util.List;

/**
 * Lector de CSV (RFC 4180): comillas dobles, comillas escapadas ({@code ""}) y saltos de línea dentro
 * de un campo entre comillas. Separador {@code ,} o {@code ;} (el que más aparezca en la primera
 * línea, como exporta Excel en español). Quita el BOM inicial.
 */
final class CsvReader {

	private CsvReader() {
	}

	static List<List<String>> parse(String text) {
		List<List<String>> rows = new ArrayList<>();
		if (text == null || text.isBlank()) {
			return rows;
		}
		String s = text.startsWith("﻿") ? text.substring(1) : text;
		char sep = separator(s);
		List<String> row = new ArrayList<>();
		StringBuilder field = new StringBuilder();
		boolean quoted = false;
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (quoted) {
				if (c == '"') {
					if (i + 1 < s.length() && s.charAt(i + 1) == '"') {
						field.append('"');
						i++;
					}
					else {
						quoted = false;
					}
				}
				else {
					field.append(c);
				}
			}
			else if (c == '"' && field.isEmpty()) {
				quoted = true;
			}
			else if (c == sep) {
				row.add(field.toString().strip());
				field.setLength(0);
			}
			else if (c == '\n' || c == '\r') {
				if (c == '\r' && i + 1 < s.length() && s.charAt(i + 1) == '\n') {
					i++;
				}
				row.add(field.toString().strip());
				field.setLength(0);
				if (row.stream().anyMatch(f -> !f.isEmpty())) {
					rows.add(row);
				}
				row = new ArrayList<>();
			}
			else {
				field.append(c);
			}
		}
		row.add(field.toString().strip());
		if (row.stream().anyMatch(f -> !f.isEmpty())) {
			rows.add(row);
		}
		return rows;
	}

	private static char separator(String s) {
		int end = s.indexOf('\n');
		String first = end < 0 ? s : s.substring(0, end);
		long semicolons = first.chars().filter(c -> c == ';').count();
		long commas = first.chars().filter(c -> c == ',').count();
		return semicolons > commas ? ';' : ',';
	}

}
