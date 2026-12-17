package com.motothon.applicationledger.application;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * 状態履歴は追加だけ。更新・削除のメソッドは置かない。
 */
@Repository
public class StatusHistoryRepository {

	private final JdbcTemplate jdbc;

	public StatusHistoryRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public void insert(
			long applicationId,
			String fromStatus,
			String toStatus,
			String changedBy,
			String reason,
			OffsetDateTime changedAt) {
		jdbc.update(
				"""
				INSERT INTO status_histories
				  (application_id, from_status, to_status, changed_by, reason, changed_at)
				VALUES (?, ?, ?, ?, ?, ?)
				""",
				applicationId,
				fromStatus,
				toStatus,
				changedBy,
				reason,
				changedAt);
	}

	public List<StatusHistoryRow> findByApplicationId(long applicationId) {
		return jdbc.query(
				"""
				SELECT id, from_status, to_status, changed_by, reason, changed_at
				FROM status_histories
				WHERE application_id = ?
				ORDER BY changed_at ASC, id ASC
				""",
				HISTORY_MAPPER,
				applicationId);
	}

	private static final RowMapper<StatusHistoryRow> HISTORY_MAPPER = (rs, rowNum) -> new StatusHistoryRow(
			rs.getLong("id"),
			rs.getString("from_status"),
			rs.getString("to_status"),
			rs.getString("changed_by"),
			rs.getString("reason"),
			readTime(rs, "changed_at"));

	private static OffsetDateTime readTime(ResultSet rs, String column) throws SQLException {
		return rs.getObject(column, OffsetDateTime.class);
	}

}

record StatusHistoryRow(
		long id,
		String fromStatus,
		String toStatus,
		String changedBy,
		String reason,
		OffsetDateTime changedAt) {
}
