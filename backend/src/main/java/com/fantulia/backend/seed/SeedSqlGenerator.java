package com.fantulia.backend.seed;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

/**
 * Turns the content files (fandoms.json plus one {@code <slug>.json} per fandom)
 * into one SQL script that brings the database in line with them.
 *
 * <p>Run by scripts/load-content.sh, never by the API: content is data, so it is
 * loaded into a database rather than shipped with the code.
 */
public final class SeedSqlGenerator {

	public record Result(String sql, List<String> warnings) {
	}

	record FandomsFile(List<FandomSeed> fandoms) {
	}

	record FandomSeed(String slug, String name, String accentHex, String description, List<String> levelLabels) {
	}

	record QuestionsFile(String fandomSlug, String note, List<QuestionSeed> questions) {
	}

	record QuestionSeed(String externalKey, Integer difficulty, Integer timeLimitS, String text, List<String> options,
			Integer correctIndex) {
	}

	private static final String FANDOMS_FILE = "fandoms.json";

	private static final Pattern SLUG = Pattern.compile("[a-z0-9-]{1,50}");

	private static final Pattern HEX_COLOUR = Pattern.compile("#[0-9a-fA-F]{6}");

	// A quiz draws 2 per difficulty; a few spares keep attempts from repeating.
	private static final int MIN_PER_DIFFICULTY = 6;

	private static final Map<Integer, Integer> USUAL_TIME_LIMIT = Map.of(1, 30, 2, 25, 3, 20, 4, 20, 5, 15);

	// Unknown keys fail: a typo such as "time_limit" must not be silently dropped.
	private static final JsonMapper JSON = JsonMapper.builder()
		.propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
		.enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.build();

	private SeedSqlGenerator() {
	}

	public static void main(String[] args) throws IOException {
		if (args.length != 2) {
			System.err.println("Usage: SeedSqlGenerator <content-dir> <output.sql>");
			System.exit(2);
		}
		try {
			Result result = generate(Path.of(args[0]));
			result.warnings().forEach(warning -> System.err.println("Warning: " + warning));
			Files.writeString(Path.of(args[1]), result.sql());
		}
		catch (IllegalArgumentException invalid) {
			System.err.println(invalid.getMessage());
			System.exit(1);
		}
	}

	/**
	 * @throws IllegalArgumentException listing every problem found, so a broken
	 * file is fixed in one pass and nothing reaches the database half-checked.
	 */
	public static Result generate(Path contentDir) {
		List<String> errors = new ArrayList<>();
		List<String> warnings = new ArrayList<>();

		List<FandomSeed> fandoms = read(contentDir.resolve(FANDOMS_FILE), FandomsFile.class).fandoms();
		if (fandoms == null || fandoms.isEmpty()) {
			throw new IllegalArgumentException(FANDOMS_FILE + ": no fandoms listed");
		}
		checkFandoms(fandoms, errors);
		Map<String, List<QuestionSeed>> questions = readQuestions(contentDir, fandoms, errors);
		questions.forEach((slug, list) -> checkQuestions(slug, list, errors, warnings));

		if (!errors.isEmpty()) {
			throw new IllegalArgumentException("Content not loaded:\n  " + String.join("\n  ", errors));
		}
		return new Result(toSql(fandoms, questions), warnings);
	}

	private static <T> T read(Path file, Class<T> type) {
		if (!Files.isRegularFile(file)) {
			throw new IllegalArgumentException("Missing file: " + file);
		}
		try {
			return JSON.readValue(file.toFile(), type);
		}
		catch (JacksonException invalid) {
			throw new IllegalArgumentException(file.getFileName() + ": " + invalid.getOriginalMessage(), invalid);
		}
	}

	private static Map<String, List<QuestionSeed>> readQuestions(Path contentDir, List<FandomSeed> fandoms,
			List<String> errors) {
		Set<String> slugs = fandoms.stream().map(FandomSeed::slug).collect(Collectors.toSet());
		try (Stream<Path> files = Files.list(contentDir)) {
			files.map(file -> file.getFileName().toString())
				.filter(name -> name.endsWith(".json") && !name.equals(FANDOMS_FILE))
				.filter(name -> !slugs.contains(name.substring(0, name.length() - ".json".length())))
				.sorted()
				.forEach(name -> errors.add(name + ": no fandom with this slug in " + FANDOMS_FILE));
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}

		// Insertion order is kept so the same files always give the same script.
		Map<String, List<QuestionSeed>> bySlug = new LinkedHashMap<>();
		for (FandomSeed fandom : fandoms) {
			String fileName = fandom.slug() + ".json";
			Path file = contentDir.resolve(fileName);
			if (!Files.isRegularFile(file)) {
				errors.add(fileName + ": missing, but the fandom is listed in " + FANDOMS_FILE);
				continue;
			}
			QuestionsFile content = read(file, QuestionsFile.class);
			if (!Objects.equals(content.fandomSlug(), fandom.slug())) {
				errors.add(fileName + ": fandom_slug must be \"" + fandom.slug() + "\"");
			}
			bySlug.put(fandom.slug(), content.questions() == null ? List.of() : content.questions());
		}
		return bySlug;
	}

	private static void checkFandoms(List<FandomSeed> fandoms, List<String> errors) {
		Set<String> seen = new HashSet<>();
		for (FandomSeed fandom : fandoms) {
			String where = FANDOMS_FILE + " " + fandom.slug() + ": ";
			if (fandom.slug() == null || !SLUG.matcher(fandom.slug()).matches()) {
				errors.add(where + "slug must be lowercase letters, digits and hyphens");
			}
			else if (!seen.add(fandom.slug())) {
				errors.add(where + "listed twice");
			}
			if (isBlank(fandom.name()) || fandom.name().length() > 120) {
				errors.add(where + "name must have 1 to 120 characters");
			}
			if (fandom.accentHex() == null || !HEX_COLOUR.matcher(fandom.accentHex()).matches()) {
				errors.add(where + "accent_hex must look like #a855f7");
			}
			List<String> labels = fandom.levelLabels();
			if (labels == null || labels.size() != 5
					|| labels.stream().anyMatch(label -> isBlank(label) || label.length() > 60)) {
				errors.add(where + "level_labels must be 5 labels of at most 60 characters");
			}
		}
	}

	private static void checkQuestions(String slug, List<QuestionSeed> questions, List<String> errors,
			List<String> warnings) {
		Set<String> keys = new HashSet<>();
		Map<Integer, Integer> perDifficulty = new LinkedHashMap<>();
		for (QuestionSeed question : questions) {
			String key = question.externalKey();
			String where = slug + ".json " + key + ": ";
			if (key == null || !key.startsWith(slug + "-") || key.length() > 40) {
				errors.add(where + "external_key must start with \"" + slug + "-\" and fit in 40 characters");
			}
			else if (!keys.add(key)) {
				errors.add(where + "external_key used twice");
			}
			Integer difficulty = question.difficulty();
			if (difficulty == null || difficulty < 1 || difficulty > 5) {
				errors.add(where + "difficulty must be 1 to 5");
			}
			else {
				perDifficulty.merge(difficulty, 1, Integer::sum);
			}
			Integer timeLimit = question.timeLimitS();
			if (timeLimit == null || timeLimit < 5 || timeLimit > 120) {
				errors.add(where + "time_limit_s must be 5 to 120");
			}
			else if (difficulty != null && USUAL_TIME_LIMIT.containsKey(difficulty)
					&& !timeLimit.equals(USUAL_TIME_LIMIT.get(difficulty))) {
				warnings.add(where + timeLimit + " s, where difficulty " + difficulty + " usually has "
						+ USUAL_TIME_LIMIT.get(difficulty) + " s");
			}
			if (isBlank(question.text())) {
				errors.add(where + "text is empty");
			}
			if (!hasFourDifferentOptions(question.options())) {
				errors.add(where + "options must be 4 different, non-empty answers");
			}
			if (question.correctIndex() == null || question.correctIndex() < 0 || question.correctIndex() > 3) {
				errors.add(where + "correct_index must be 0 to 3");
			}
		}
		for (int difficulty = 1; difficulty <= 5; difficulty++) {
			int count = perDifficulty.getOrDefault(difficulty, 0);
			if (count < MIN_PER_DIFFICULTY) {
				errors.add(slug + ".json: difficulty " + difficulty + " has " + count + " questions, needs "
						+ MIN_PER_DIFFICULTY);
			}
		}
	}

	private static boolean hasFourDifferentOptions(List<String> options) {
		if (options == null || options.size() != 4 || options.stream().anyMatch(SeedSqlGenerator::isBlank)) {
			return false;
		}
		return options.stream().map(option -> option.strip().toLowerCase(Locale.ROOT)).distinct().count() == 4;
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

	// One transaction: either every change applies or none. Rows are matched on
	// their stable identity and switched off, never deleted.
	private static String toSql(List<FandomSeed> fandoms, Map<String, List<QuestionSeed>> questions) {
		StringBuilder sql = new StringBuilder("""
				BEGIN;
				SET LOCAL client_encoding = 'UTF8';
				SET LOCAL standard_conforming_strings = on;
				""");

		for (FandomSeed fandom : fandoms) {
			sql.append("""

					INSERT INTO fandom (slug, name, accent_hex, description, level_labels)
					VALUES (%s, %s, %s, %s, %s)
					ON CONFLICT (slug) DO UPDATE SET name = EXCLUDED.name, accent_hex = EXCLUDED.accent_hex,
					    description = EXCLUDED.description, level_labels = EXCLUDED.level_labels, active = true;
					""".formatted(quote(fandom.slug()), quote(fandom.name()), quote(fandom.accentHex()),
					quote(fandom.description()), jsonb(fandom.levelLabels())));
		}
		sql.append("UPDATE fandom SET active = false WHERE active AND slug NOT IN (%s);\n"
			.formatted(quoteAll(fandoms.stream().map(FandomSeed::slug))));

		questions.forEach((slug, list) -> {
			String fandomId = "(SELECT id FROM fandom WHERE slug = " + quote(slug) + ")";
			for (QuestionSeed question : list) {
				sql.append("""

						INSERT INTO question (fandom_id, external_key, difficulty, time_limit_s, text, options, correct_index)
						VALUES (%s, %s, %d, %d, %s, %s, %d)
						ON CONFLICT (fandom_id, external_key) DO UPDATE SET difficulty = EXCLUDED.difficulty,
						    time_limit_s = EXCLUDED.time_limit_s, text = EXCLUDED.text, options = EXCLUDED.options,
						    correct_index = EXCLUDED.correct_index, active = true;
						""".formatted(fandomId, quote(question.externalKey()), question.difficulty(),
						question.timeLimitS(), quote(question.text()), jsonb(question.options()),
						question.correctIndex()));
			}
			sql.append("UPDATE question SET active = false WHERE active AND fandom_id = %s AND external_key NOT IN (%s);\n"
				.formatted(fandomId, quoteAll(list.stream().map(QuestionSeed::externalKey))));
		});

		return sql.append("\nCOMMIT;\n").toString();
	}

	// With standard_conforming_strings on, a quote is the only special character
	// inside a literal; backslashes and "${...}" stay as written.
	private static String quote(String value) {
		return value == null ? "NULL" : "'" + value.replace("'", "''") + "'";
	}

	private static String quoteAll(Stream<String> values) {
		return values.map(SeedSqlGenerator::quote).collect(Collectors.joining(", "));
	}

	private static String jsonb(List<String> values) {
		return quote(JSON.writeValueAsString(values)) + "::jsonb";
	}

}
