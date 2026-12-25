package dev.nocturne;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Timed lyrics from lrclib.net. */
public record Lyrics(List<Line> lines) {
	public static final Lyrics NONE = new Lyrics(List.of());

	public record Word(String text, long start) {}

	public record Line(long start, long end, List<Word> words) {
		public String text() {
			return String.join(" ", words.stream().map(Word::text).toList());
		}

		/** Index of the word being sung, -1 before the first one. */
		public int wordAt(long ms) {
			int i = -1;
			while (i + 1 < words.size() && words.get(i + 1).start <= ms) i++;
			return i;
		}
	}

	public int indexAt(long ms) {
		int i = -1;
		while (i + 1 < lines.size() && lines.get(i + 1).start <= ms) i++;
		return i;
	}

	/** Blocking. Throws when the service cannot be reached, returns NONE when it has no synced lyrics. */
	public static Lyrics fetch(String title, String artist, String album, long lengthMs) throws Exception {
		String base = "track_name=" + enc(title) + "&artist_name=" + enc(artist);
		String exact = get("/api/get?" + base + "&album_name=" + enc(album) + "&duration=" + Math.round(lengthMs / 1000.0));
		if (exact != null) {
			Lyrics l = fromJson(JsonParser.parseString(exact).getAsJsonObject());
			if (!l.lines.isEmpty()) return l;
		}
		// "Song - Remastered 2011" and "Song (feat. X)" rarely match, so search with the plain title.
		String plain = title.replaceAll("(?i)\\s*[(\\[](feat|ft|with|remaster)[^)\\]]*[)\\]]|\\s+-\\s+.*(remaster|version|edit).*$", "");
		String found = get("/api/search?track_name=" + enc(plain) + "&artist_name=" + enc(artist));
		if (found == null) return NONE;
		JsonArray results = JsonParser.parseString(found).getAsJsonArray();
		for (JsonElement e : results) {
			JsonObject o = e.getAsJsonObject();
			boolean sameLength = lengthMs <= 0 || Math.abs(o.get("duration").getAsDouble() * 1000 - lengthMs) < 4000;
			if (sameLength) {
				Lyrics l = fromJson(o);
				if (!l.lines.isEmpty()) return l;
			}
		}
		return NONE;
	}

	private static String enc(String s) {
		return URLEncoder.encode(s, StandardCharsets.UTF_8);
	}

	private static String get(String path) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create("https://lrclib.net" + path))
			.header("User-Agent", "nocturne-minecraft-mod").timeout(Duration.ofSeconds(15)).build();
		HttpResponse<String> response = Music.HTTP.send(request, HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() == 404) return null;
		if (response.statusCode() != 200) throw new java.io.IOException("lrclib answered " + response.statusCode());
		return response.body();
	}

	private static Lyrics fromJson(JsonObject o) {
		Lyrics words = parseWordSync(string(o, "lyricsfile"));
		return words.lines.isEmpty() ? parseLrc(string(o, "syncedLyrics")) : words;
	}

	private static String string(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e == null || e.isJsonNull() ? "" : e.getAsString();
	}

	private static final Pattern LRC = Pattern.compile("\\[(\\d+):(\\d+(?:\\.\\d+)?)]");

	static Lyrics parseLrc(String lrc) {
		record Raw(long start, String text) {}
		List<Raw> raw = new ArrayList<>();
		for (String row : lrc.split("\n")) {
			Matcher m = LRC.matcher(row);
			List<Long> starts = new ArrayList<>();
			int end = 0;
			while (m.find() && m.start() == end) {
				starts.add(Long.parseLong(m.group(1)) * 60000 + Math.round(Double.parseDouble(m.group(2)) * 1000));
				end = m.end();
			}
			String text = row.substring(end).replaceAll("<[\\d:.]+>", "").trim();
			for (long s : starts) raw.add(new Raw(s, text));
		}
		raw.sort(java.util.Comparator.comparingLong(Raw::start));
		List<Line> lines = new ArrayList<>();
		for (int i = 0; i < raw.size(); i++) {
			Raw r = raw.get(i);
			if (r.text.isEmpty()) continue;
			long next = i + 1 < raw.size() ? raw.get(i + 1).start : r.start + 5000;
			lines.add(estimate(r.text, r.start, next));
		}
		return new Lyrics(lines);
	}

	/** Spreads words over a line by their length, for songs that only have line timing. */
	private static Line estimate(String text, long start, long next) {
		String[] parts = text.trim().split("\\s+");
		int letters = 0;
		for (String p : parts) letters += p.length() + 2;
		long sung = Math.min((long) ((next - start) * 0.9), letters * 95L);
		List<Word> words = new ArrayList<>();
		int before = 0;
		for (String p : parts) {
			words.add(new Word(p, start + sung * before / letters));
			before += p.length() + 2;
		}
		return new Line(start, Math.min(next, start + sung + 1200), words);
	}

	private static final Pattern YAML = Pattern.compile("^(\\s*)(- )?(text|start_ms|end_ms|words):\\s?(.*)$");

	/** One line of the word timing file while it is being read. */
	private static class RawLine {
		final StringBuilder text;
		final List<StringBuilder> words = new ArrayList<>();
		final List<Long> starts = new ArrayList<>();
		long start = -1, end = -1;
		boolean inWords;

		RawLine(String text) {
			this.text = new StringBuilder(text);
		}

		void addTo(List<Line> lines) {
			if (start < 0) return;
			long stop = end > start ? end : start + 4000;
			List<Word> timed = new ArrayList<>();
			for (int i = 0; i < Math.min(words.size(), starts.size()); i++) {
				String w = unquote(words.get(i).toString()).trim();
				if (!w.isEmpty()) timed.add(new Word(w, starts.get(i)));
			}
			String plain = unquote(text.toString()).trim();
			if (!timed.isEmpty()) lines.add(new Line(Math.min(start, timed.getFirst().start), stop, timed));
			else if (!plain.isEmpty()) lines.add(estimate(plain, start, stop));
		}
	}

	/**
	 * Reads the "lines:" part of lrclib's YAML word timing file.
	 * shortcut: only the keys lrclib writes, use a YAML library if the format grows.
	 */
	static Lyrics parseWordSync(String yaml) {
		int from = yaml.indexOf("\nlines:");
		if (from < 0) return NONE;
		List<Line> lines = new ArrayList<>();
		RawLine line = null;
		StringBuilder open = null; // text that may continue on the next row
		for (String row : yaml.substring(from + 7).split("\n")) {
			if (row.matches("^[a-z_]+:.*")) break; // next top level section
			Matcher m = YAML.matcher(row);
			if (!m.matches()) {
				if (open != null) open.append(' ').append(row.trim());
				continue;
			}
			String key = m.group(3), value = m.group(4);
			if (key.equals("text") && m.group(1).isEmpty()) {
				if (line != null) line.addTo(lines);
				line = new RawLine(value);
				open = line.text;
			} else if (line == null) {
				continue;
			} else if (key.equals("text")) {
				line.words.add(open = new StringBuilder(value));
			} else {
				open = null;
				if (key.equals("words")) line.inWords = true;
				else if (!value.matches("\\d+")) continue;
				else if (key.equals("start_ms") && line.inWords) line.starts.add(Long.parseLong(value));
				else if (key.equals("start_ms")) line.start = Long.parseLong(value);
				else if (!line.inWords) line.end = Long.parseLong(value);
			}
		}
		if (line != null) line.addTo(lines);
		lines.sort(java.util.Comparator.comparingLong(Line::start));
		return new Lyrics(lines);
	}

	private static String unquote(String s) {
		s = s.trim();
		if (s.length() >= 2 && s.startsWith("'") && s.endsWith("'")) return s.substring(1, s.length() - 1).replace("''", "'");
		if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
			try {
				return JsonParser.parseString(s).getAsString();
			} catch (RuntimeException e) {
				return s.substring(1, s.length() - 1);
			}
		}
		return s;
	}
}
