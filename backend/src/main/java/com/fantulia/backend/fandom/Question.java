package com.fantulia.backend.fandom;

import java.util.List;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

// Holds the answer key, so it must never be serialised to a client.
@Entity
@Immutable
@Table(name = "question")
public class Question {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	// @ManyToOne: many questions belong to one fandom (column fandom_id). LAZY:
	// the fandom row is only fetched if something actually asks for it.
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Fandom fandom;

	private String externalKey;

	// short, because the column is smallint and schema validation compares types.
	private short difficulty;

	// Named by hand: the automatic camelCase conversion would give "time_limits".
	@Column(name = "time_limit_s")
	private short timeLimitS;

	private String text;

	@JdbcTypeCode(SqlTypes.JSON)
	private List<String> options;

	private short correctIndex;

	private boolean active;

	protected Question() {
	}

	public Long getId() {
		return id;
	}

	public Fandom getFandom() {
		return fandom;
	}

	public String getExternalKey() {
		return externalKey;
	}

	public short getDifficulty() {
		return difficulty;
	}

	public short getTimeLimitS() {
		return timeLimitS;
	}

	public String getText() {
		return text;
	}

	public List<String> getOptions() {
		return options;
	}

	public short getCorrectIndex() {
		return correctIndex;
	}

	public boolean isActive() {
		return active;
	}

}
