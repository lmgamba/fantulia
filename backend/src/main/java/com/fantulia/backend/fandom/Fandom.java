package com.fantulia.backend.fandom;

import java.util.List;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

// @Entity: each instance is one row; Hibernate translates between the two.
// @Table: names the table explicitly instead of deriving it from the class.
// @Immutable: the API only reads content (scripts/load-content.sh writes it), so
// Hibernate skips change tracking and never sends an UPDATE for these objects.
@Entity
@Immutable
@Table(name = "fandom")
public class Fandom {

	// @Id: the primary key. IDENTITY: Postgres generates the value.
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String slug;

	private String name;

	private String accentHex;

	private String description;

	// @JdbcTypeCode(JSON): store the list in a jsonb column.
	@JdbcTypeCode(SqlTypes.JSON)
	private List<String> levelLabels;

	private boolean active;

	// JPA creates instances itself and needs a no-argument constructor.
	protected Fandom() {
	}

	public Long getId() {
		return id;
	}

	public String getSlug() {
		return slug;
	}

	public String getName() {
		return name;
	}

	public String getAccentHex() {
		return accentHex;
	}

	public String getDescription() {
		return description;
	}

	public List<String> getLevelLabels() {
		return levelLabels;
	}

	public boolean isActive() {
		return active;
	}

}
