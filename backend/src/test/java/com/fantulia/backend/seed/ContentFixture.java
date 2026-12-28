package com.fantulia.backend.seed;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import tools.jackson.databind.json.JsonMapper;

/**
 * Invented content for tests: the real questions are not in the repository. One
 * instance is a fandom with a valid pool of 30 questions that a test can break.
 */
final class ContentFixture {

	final String slug;

	final Map<String, Object> fandom = new LinkedHashMap<>();

	final List<Map<String, Object>> questions = new ArrayList<>();

	ContentFixture(String slug) {
		this.slug = slug;
		fandom.put("slug", slug);
		fandom.put("name", "Name of " + slug);
		fandom.put("accent_hex", "#abcdef");
		fandom.put("description", "Invented for tests");
		fandom.put("level_labels", List.of("One", "Two", "Three", "Four", "Five"));
		int[] usualTimeLimit = { 30, 25, 20, 20, 15 };
		for (int number = 0; number < 30; number++) {
			int difficulty = number / 6 + 1;
			Map<String, Object> question = new LinkedHashMap<>();
			question.put("external_key", "%s-%03d".formatted(slug, number + 1));
			question.put("difficulty", difficulty);
			question.put("time_limit_s", usualTimeLimit[difficulty - 1]);
			question.put("text", "Invented question " + (number + 1));
			question.put("options", List.of("North", "South", "East", "West"));
			question.put("correct_index", 0);
			questions.add(question);
		}
	}

	static void write(Path dir, ContentFixture... fixtures) throws IOException {
		JsonMapper json = JsonMapper.builder().build();
		Files.writeString(dir.resolve("fandoms.json"), json.writeValueAsString(
				Map.of("fandoms", Arrays.stream(fixtures).map(fixture -> fixture.fandom).toList())));
		for (ContentFixture fixture : fixtures) {
			Files.writeString(dir.resolve(fixture.slug + ".json"), json
				.writeValueAsString(Map.of("fandom_slug", fixture.slug, "questions", fixture.questions)));
		}
	}

}
