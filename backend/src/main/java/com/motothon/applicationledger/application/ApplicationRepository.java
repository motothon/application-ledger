package com.motothon.applicationledger.application;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class ApplicationRepository {

	private final JdbcTemplate jdbc;

	public ApplicationRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public long nextSequenceValue() {
		Long sequence = jdbc.queryForObject("SELECT nextval('application_no_seq')", Long.class);
		if (sequence == null) {
			throw new IllegalStateException("application_no_seq did not return a value");
		}
		return sequence;
	}

	public long insert(
			String applicationNo,
			String applicantName,
			String title,
			String body,
			String status,
			long version,
			OffsetDateTime createdAt,
			OffsetDateTime updatedAt) {
		Long id = jdbc.queryForObject(
				"""
				INSERT INTO applications
				  (application_no, applicant_name, title, body, status, version, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?)
				RETURNING id
				""",
				Long.class,
				applicationNo,
				applicantName,
				title,
				body,
				status,
				version,
				createdAt,
				updatedAt);
		if (id == null) {
			throw new IllegalStateException("application insert did not return id");
		}
		return id;
	}

	public Optional<ApplicationDetailRow> findById(long id) {
		List<ApplicationDetailRow> rows = jdbc.query(
				"""
				SELECT id, application_no, applicant_name, title, body, status, version, created_at, updated_at
				FROM applications
				WHERE id = ?
				""",
				DETAIL_MAPPER,
				id);
		return rows.stream().findFirst();
	}

	/**
	 * status と version と updated_at を更新する。
	 * version が expectedVersion の行だけを書き、書けたとき true。
	 * どの状態へ進めてよいかはここでは見ない。
	 */
	public boolean updateIfVersionMatches(long id, String status, long expectedVersion, OffsetDateTime updatedAt) {
		int updated = jdbc.update(
				"""
				UPDATE applications
				SET status = ?, version = version + 1, updated_at = ?
				WHERE id = ? AND version = ?
				""",
				status,
				updatedAt,
				id,
				expectedVersion);
		return updated == 1;
	}

	public long count(String status) {
		Long total = jdbc.queryForObject(
				"""
				SELECT count(*)
				FROM applications
				WHERE (CAST(? AS VARCHAR) IS NULL OR status = CAST(? AS VARCHAR))
				""",
				Long.class,
				status,
				status);
		return total == null ? 0L : total;
	}

	public List<ApplicationSummaryRow> findPage(String status, int page, int size) {
		long offset = (long) page * (long) size;
		return jdbc.query(
				"""
				SELECT id, application_no, applicant_name, title, status, version, created_at, updated_at
				FROM applications
				WHERE (CAST(? AS VARCHAR) IS NULL OR status = CAST(? AS VARCHAR))
				ORDER BY created_at DESC, id DESC
				LIMIT ? OFFSET ?
				""",
				SUMMARY_MAPPER,
				status,
				status,
				size,
				offset);
	}

	private static final RowMapper<ApplicationSummaryRow> SUMMARY_MAPPER = (rs, rowNum) -> new ApplicationSummaryRow(
			rs.getLong("id"),
			rs.getString("application_no"),
			rs.getString("applicant_name"),
			rs.getString("title"),
			rs.getString("status"),
			rs.getLong("version"),
			readTime(rs, "created_at"),
			readTime(rs, "updated_at"));

	private static final RowMapper<ApplicationDetailRow> DETAIL_MAPPER = (rs, rowNum) -> new ApplicationDetailRow(
			rs.getLong("id"),
			rs.getString("application_no"),
			rs.getString("applicant_name"),
			rs.getString("title"),
			rs.getString("body"),
			rs.getString("status"),
			rs.getLong("version"),
			readTime(rs, "created_at"),
			readTime(rs, "updated_at"));

	private static OffsetDateTime readTime(ResultSet rs, String column) throws SQLException {
		return rs.getObject(column, OffsetDateTime.class);
	}

}

record ApplicationSummaryRow(
		long id,
		String applicationNo,
		String applicantName,
		String title,
		String status,
		long version,
		OffsetDateTime createdAt,
		OffsetDateTime updatedAt) {
}

record ApplicationDetailRow(
		long id,
		String applicationNo,
		String applicantName,
		String title,
		String body,
		String status,
		long version,
		OffsetDateTime createdAt,
		OffsetDateTime updatedAt) {
}
