package com.fantulia.backend.seed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SeedSqlGeneratorTest {

	@TempDir
	Path dir;

	private final ContentFixture realm = new ContentFixture("test-realm");

	@Test
	void writesOneTransactionWithEveryFandomBeforeAnyQuestionAndAlwaysTheSameWay() throws IOException {
		ContentFixture.write(dir, realm, new ContentFixture("other-realm"));

		String sql = SeedSqlGenerator.generate(dir).sql();

		assertThat(sql).startsWith("BEGIN;").endsWith("COMMIT;\n");
		assertThat(sql.lastIndexOf("INSERT INTO fandom")).isLessThan(sql.indexOf("INSERT INTO question"));
		assertThat(SeedSqlGenerator.generate(dir).sql()).isEqualTo(sql);
	}

	@Test
	void rejectsQuestionsThatCouldNotBeAnswered() throws IOException {
		realm.questions.get(0).put("correct_index", 4);
		realm.questions.get(1).put("options", List.of("Same", "same ", "East", "West"));
		realm.questions.get(2).put("options", List.of("North", "South", "East"));
		ContentFixture.write(dir, realm);

		assertThatThrownBy(() -> SeedSqlGenerator.generate(dir))
			.hasMessageContaining("test-realm.json test-realm-001: correct_index")
			.hasMessageContaining("test-realm.json test-realm-002: options")
			.hasMessageContaining("test-realm.json test-realm-003: options");
	}

	@Test
	void rejectsKeysThatWouldOverwriteAnotherQuestion() throws IOException {
		realm.questions.get(1).put("external_key", "test-realm-001");
		realm.questions.get(2).put("external_key", "other-realm-003");
		ContentFixture.write(dir, realm);

		assertThatThrownBy(() -> SeedSqlGenerator.generate(dir))
			.hasMessageContaining("test-realm-001: external_key used twice")
			.hasMessageContaining("other-realm-003: external_key must start with");
	}

	@Test
	void rejectsAPoolTooSmallToDrawFrom() throws IOException {
		// Question 13 is the first of the six at difficulty 3.
		realm.questions.remove(12);
		ContentFixture.write(dir, realm);

		assertThatThrownBy(() -> SeedSqlGenerator.generate(dir))
			.hasMessageContaining("difficulty 3 has 5 questions, needs 6");
	}

	@Test
	void rejectsFandomsAndQuestionFilesThatDoNotMatch() throws IOException {
		ContentFixture.write(dir, realm, new ContentFixture("no-questions"));
		Files.delete(dir.resolve("no-questions.json"));
		Files.writeString(dir.resolve("orphan.json"), "{}");

		assertThatThrownBy(() -> SeedSqlGenerator.generate(dir))
			.hasMessageContaining("no-questions.json: missing")
			.hasMessageContaining("orphan.json: no fandom with this slug");
	}

	@Test
	void rejectsAMisspelledFieldInsteadOfIgnoringIt() throws IOException {
		realm.questions.get(0).put("time_limit", 10);
		ContentFixture.write(dir, realm);

		assertThatThrownBy(() -> SeedSqlGenerator.generate(dir)).isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("test-realm.json")
			.hasMessageContaining("time_limit");
	}

	@Test
	void acceptsAnUnusualTimeLimitButPointsItOut() throws IOException {
		realm.questions.get(0).put("time_limit_s", 25);
		ContentFixture.write(dir, realm);

		assertThat(SeedSqlGenerator.generate(dir).warnings()).singleElement()
			.asString()
			.contains("test-realm-001: 25 s");
	}

}
