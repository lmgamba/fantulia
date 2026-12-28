package com.fantulia.backend.seed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.fantulia.backend.TestcontainersConfiguration;
import com.fantulia.backend.fandom.Fandom;
import com.fantulia.backend.fandom.FandomRepository;
import com.fantulia.backend.fandom.Question;
import com.fantulia.backend.fandom.QuestionRepository;

// Runs the generated script with psql, as scripts/load-content.sh does, on the
// schema Flyway built. Starting the context also checks that the entities match
// that schema (ddl-auto: validate).
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class SeedContentIT {

	@Autowired
	private PostgreSQLContainer postgres;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private FandomRepository fandoms;

	@Autowired
	private QuestionRepository questions;

	@TempDir
	Path dir;

	private final ContentFixture realm = new ContentFixture("test-realm");

	// @BeforeEach: the database is shared, so every test starts from empty tables.
	@BeforeEach
	void emptyContent() {
		jdbc.sql("TRUNCATE question, fandom CASCADE").update();
	}

	@Test
	void loadsContentThatTheEntitiesCanReadBack() throws Exception {
		load();

		Fandom fandom = fandoms.findBySlug("test-realm").orElseThrow();
		assertThat(fandom.getLevelLabels()).containsExactly("One", "Two", "Three", "Four", "Five");
		assertThat(fandom.getAccentHex()).isEqualTo("#abcdef");
		assertThat(questions.findAll()).hasSize(30).allSatisfy(question -> {
			assertThat(question.getOptions()).containsExactly("North", "South", "East", "West");
			assertThat(question.getTimeLimitS()).isBetween((short) 15, (short) 30);
			assertThat(question.isActive()).isTrue();
		});
	}

	@Test
	void reloadingAnEditedQuestionKeepsItsRow() throws Exception {
		load();
		long idBefore = id("test-realm-001");
		realm.questions.get(0).put("text", "Reworded");
		realm.questions.get(0).put("correct_index", 2);

		load();

		Question edited = questions.findById(idBefore).orElseThrow();
		assertThat(edited.getText()).isEqualTo("Reworded");
		assertThat(edited.getCorrectIndex()).isEqualTo((short) 2);
		assertThat(questions.count()).isEqualTo(30);
	}

	@Test
	void contentRemovedFromTheFilesIsSwitchedOffNotDeleted() throws Exception {
		ContentFixture other = new ContentFixture("other-realm");
		ContentFixture extra = new ContentFixture("test-realm");
		// A seventh question, so the pool is still large enough without it.
		extra.questions.add(new LinkedHashMap<>(extra.questions.get(0)));
		extra.questions.get(30).put("external_key", "test-realm-031");
		load(extra, other);
		long retired = id("test-realm-031");

		load(realm);

		assertThat(questions.findById(retired)).get().extracting(Question::isActive).isEqualTo(false);
		assertThat(fandoms.findBySlug("other-realm")).get().extracting(Fandom::isActive).isEqualTo(false);
		assertThat(questions.count()).isEqualTo(61);

		load(extra, other);

		assertThat(questions.findById(retired)).get().extracting(Question::isActive).isEqualTo(true);
	}

	@Test
	void textArrivesExactlyAsWritten() throws Exception {
		String awkward = "Who said \"it's\" \\ ${name} :var; -- \\q Ñandú?\nSecond line";
		realm.questions.get(0).put("text", awkward);
		realm.questions.get(0).put("options", List.of("O'Neil", "a\\b", "${x}", "\"quoted\""));

		load();

		Question question = questions.findById(id("test-realm-001")).orElseThrow();
		assertThat(question.getText()).isEqualTo(awkward);
		assertThat(question.getOptions()).containsExactly("O'Neil", "a\\b", "${x}", "\"quoted\"");
	}

	@Test
	void aLoadThatFailsHalfwayChangesNothing() throws Exception {
		ContentFixture.write(dir, realm);
		String sql = SeedSqlGenerator.generate(dir).sql().replace("COMMIT;", "SELECT 1/0;\nCOMMIT;");

		assertThat(psql(sql).getExitCode()).isNotZero();
		assertThat(fandoms.count()).isZero();
		assertThat(questions.count()).isZero();
	}

	@Test
	void theDatabaseItselfRefusesBrokenRows() throws Exception {
		load();

		for (String change : List.of("options = '[\"only\", \"three\", \"here\"]'", "correct_index = 4",
				"difficulty = 6", "time_limit_s = 4")) {
			assertThatThrownBy(() -> jdbc.sql("UPDATE question SET " + change).update()).as(change)
				.isInstanceOf(DataIntegrityViolationException.class);
		}
		assertThatThrownBy(() -> jdbc.sql("DELETE FROM fandom").update())
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	private void load() throws IOException, InterruptedException {
		load(realm);
	}

	private void load(ContentFixture... fixtures) throws IOException, InterruptedException {
		// A fresh folder each time, so files from an earlier load do not linger.
		Path content = Files.createTempDirectory(dir, "content");
		ContentFixture.write(content, fixtures);
		ExecResult result = psql(SeedSqlGenerator.generate(content).sql());
		assertThat(result.getExitCode()).as(result.getStderr()).isZero();
	}

	private ExecResult psql(String sql) throws IOException, InterruptedException {
		postgres.copyFileToContainer(Transferable.of(sql), "/tmp/content.sql");
		return postgres.execInContainer("psql", "-X", "-q", "-v", "ON_ERROR_STOP=1", "-U", postgres.getUsername(),
				"-d", postgres.getDatabaseName(), "-f", "/tmp/content.sql");
	}

	private long id(String externalKey) {
		return jdbc.sql("SELECT id FROM question WHERE external_key = ?").param(externalKey).query(Long.class).single();
	}

}
