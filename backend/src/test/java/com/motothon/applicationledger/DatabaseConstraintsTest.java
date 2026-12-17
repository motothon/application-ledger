package com.motothon.applicationledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers
class DatabaseConstraintsTest {

	private static final OffsetDateTime FIXED_TIME = OffsetDateTime.parse("2025-01-15T10:00:00+09:00");

	@Container
	static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

	@DynamicPropertySource
	static void registerDataSourceProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", POSTGRES::getUsername);
		registry.add("spring.datasource.password", POSTGRES::getPassword);
	}

	@Autowired
	JdbcTemplate jdbcTemplate;

	@BeforeEach
	void cleanTables() {
		jdbcTemplate.execute("TRUNCATE status_histories, applications RESTART IDENTITY");
	}

	@Test
	void flywayCreatesApplicationTables() {
		Integer applications = jdbcTemplate.queryForObject(
				"""
				SELECT count(*) FROM information_schema.tables
				WHERE table_schema = 'public' AND table_name = 'applications'
				""",
				Integer.class);
		Integer histories = jdbcTemplate.queryForObject(
				"""
				SELECT count(*) FROM information_schema.tables
				WHERE table_schema = 'public' AND table_name = 'status_histories'
				""",
				Integer.class);
		assertThat(applications).isEqualTo(1);
		assertThat(histories).isEqualTo(1);
	}

	@ParameterizedTest
	@ValueSource(strings = { "RECEIVED", "IN_REVIEW", "APPROVED", "RETURNED" })
	void applicationsStatusAcceptsAllowedValues(String status) {
		insertApplication("A-000001", status);
		String saved = jdbcTemplate.queryForObject(
				"SELECT status FROM applications WHERE application_no = ?",
				String.class,
				"A-000001");
		assertThat(saved).isEqualTo(status);
	}

	@Test
	void applicationsStatusRejectsUnknownValue() {
		assertThatThrownBy(() -> insertApplication("A-000002", "UNKNOWN"))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void applicationNoRejectsDuplicate() {
		insertApplication("A-000003", "RECEIVED");
		assertThatThrownBy(() -> insertApplication("A-000003", "RECEIVED"))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void statusHistoriesRejectMissingApplication() {
		assertThatThrownBy(() -> insertHistory(99L, null, "RECEIVED", "operator", null))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void statusHistoriesToStatusRejectsUnknownValue() {
		long applicationId = insertApplication("A-000004", "RECEIVED");
		assertThatThrownBy(() -> insertHistory(applicationId, null, "BAD", "operator", null))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void statusHistoriesFromStatusAcceptsNull() {
		long applicationId = insertApplication("A-000005", "RECEIVED");
		insertHistory(applicationId, null, "IN_REVIEW", "operator", null);
		String fromStatus = jdbcTemplate.queryForObject(
				"SELECT from_status FROM status_histories WHERE application_id = ?",
				String.class,
				applicationId);
		assertThat(fromStatus).isNull();
	}

	@Test
	void statusHistoriesFromStatusRejectsUnknownValue() {
		long applicationId = insertApplication("A-000006", "RECEIVED");
		assertThatThrownBy(() -> insertHistory(applicationId, "BAD", "IN_REVIEW", "operator", null))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { " ", "\t", "\n", " \t\n\r " })
	void statusHistoriesReturnedRejectsWhitespaceOnlyReason(String reason) {
		long applicationId = insertApplication("A-000007", "RETURNED");
		assertThatThrownBy(() -> insertHistory(applicationId, "IN_REVIEW", "RETURNED", "operator", reason))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void statusHistoriesReturnedAcceptsReason() {
		long applicationId = insertApplication("A-000008", "RETURNED");
		assertThatCode(() -> insertHistory(applicationId, "IN_REVIEW", "RETURNED", "operator", "差戻し理由"))
				.doesNotThrowAnyException();
	}

	@Test
	void statusHistoriesNonReturnedAllowsNullReason() {
		long applicationId = insertApplication("A-000009", "IN_REVIEW");
		assertThatCode(() -> insertHistory(applicationId, "RECEIVED", "IN_REVIEW", "operator", null))
				.doesNotThrowAnyException();
	}

	@Test
	void notNullColumnsRejectMissingRequiredValues() {
		assertThatThrownBy(() -> jdbcTemplate.update(
				"""
				INSERT INTO applications (application_no, applicant_name, title, body, status, version, created_at)
				VALUES (?, ?, ?, ?, ?, ?, ?)
				""",
				"A-000010",
				"申請者",
				"タイトル",
				"本文",
				"RECEIVED",
				1L,
				FIXED_TIME))
				.isInstanceOf(DataIntegrityViolationException.class);

		long applicationId = insertApplication("A-000011", "RECEIVED");
		assertThatThrownBy(() -> jdbcTemplate.update(
				"""
				INSERT INTO status_histories (application_id, to_status, changed_at)
				VALUES (?, ?, ?)
				""",
				applicationId,
				"IN_REVIEW",
				FIXED_TIME))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	private long insertApplication(String applicationNo, String status) {
		jdbcTemplate.update(
				"""
				INSERT INTO applications
				  (application_no, applicant_name, title, body, status, version, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?)
				""",
				applicationNo,
				"申請者",
				"タイトル",
				"本文",
				status,
				1L,
				FIXED_TIME,
				FIXED_TIME);
		return jdbcTemplate.queryForObject(
				"SELECT id FROM applications WHERE application_no = ?",
				Long.class,
				applicationNo);
	}

	private void insertHistory(
			long applicationId, String fromStatus, String toStatus, String changedBy, String reason) {
		jdbcTemplate.update(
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
				FIXED_TIME);
	}

}
