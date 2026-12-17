package com.motothon.applicationledger.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.motothon.applicationledger.api.model.ApplicationStatus;
import com.motothon.applicationledger.api.model.StatusChangeRequest;
import com.motothon.applicationledger.operator.OperatorContext;
import com.motothon.applicationledger.operator.OperatorNotBoundException;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Testcontainers
class StatusChangeApiTest {

	private static final OffsetDateTime T0 = OffsetDateTime.of(2026, 4, 1, 0, 0, 0, 0, ZoneOffset.UTC);

	private static final String APPLICANT = "山田 太郎";

	private static final String TITLE = "出張申請";

	private static final String BODY = "本文です";

	@Container
	static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

	@DynamicPropertySource
	static void registerDataSourceProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", POSTGRES::getUsername);
		registry.add("spring.datasource.password", POSTGRES::getPassword);
	}

	@org.springframework.boot.test.web.server.LocalServerPort
	int port;

	@Autowired
	ApplicationService applicationService;

	@Autowired
	JdbcTemplate jdbc;

	private final ObjectMapper objectMapper = new ObjectMapper();

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

	@BeforeEach
	void clean() {
		jdbc.execute("TRUNCATE TABLE status_histories, applications RESTART IDENTITY");
		jdbc.execute("ALTER SEQUENCE application_no_seq RESTART WITH 1");
	}

	@ParameterizedTest(name = "{0} -> {1} => {2}")
	@CsvSource({
			"RECEIVED,RECEIVED,409",
			"RECEIVED,IN_REVIEW,200",
			"RECEIVED,APPROVED,409",
			"RECEIVED,RETURNED,409",
			"IN_REVIEW,RECEIVED,409",
			"IN_REVIEW,IN_REVIEW,409",
			"IN_REVIEW,APPROVED,200",
			"IN_REVIEW,RETURNED,200",
			"APPROVED,RECEIVED,409",
			"APPROVED,IN_REVIEW,409",
			"APPROVED,APPROVED,409",
			"APPROVED,RETURNED,409",
			"RETURNED,RECEIVED,200",
			"RETURNED,IN_REVIEW,409",
			"RETURNED,APPROVED,409",
			"RETURNED,RETURNED,409"
	})
	void transitionMatrix(String from, String to, int expectedStatus) throws Exception {
		long id = applicationIn(from);
		StoredApplication before = readStored(id);
		HttpResult result = change(id, changeJson(to, before.version(), "付けた理由"), "reviewer");

		if (expectedStatus == 200) {
			assertThat(result.status()).as(result.body()).isEqualTo(200);
			assertThat(result.contentType().toLowerCase()).contains("application/json");
			JsonNode body = objectMapper.readTree(result.body());
			assertThat(body.get("status").asText()).isEqualTo(to);
			assertThat(body.get("version").asLong()).isEqualTo(before.version() + 1);
			assertThat(body.get("applicantName").asText()).isEqualTo(APPLICANT);
			assertThat(body.get("title").asText()).isEqualTo(TITLE);
			assertThat(body.get("body").asText()).isEqualTo(BODY);
			assertThat(body.get("applicationNo").asText()).isEqualTo(before.applicationNo());
			assertThat(OffsetDateTime.parse(body.get("createdAt").asText()).toInstant())
					.isEqualTo(before.createdAt().toInstant());
			assertThat(OffsetDateTime.parse(body.get("updatedAt").asText()).toInstant())
					.isAfter(before.updatedAt().toInstant());
			assertHistoryGrew(body, from, to, "reviewer", "RETURNED".equals(to) ? "付けた理由" : null);

			StoredApplication after = readStored(id);
			assertThat(after.status()).isEqualTo(to);
			assertThat(after.version()).isEqualTo(before.version() + 1);
			assertThat(after.applicantName()).isEqualTo(APPLICANT);
			assertThat(after.title()).isEqualTo(TITLE);
			assertThat(after.body()).isEqualTo(BODY);
			assertThat(after.createdAt().toInstant()).isEqualTo(before.createdAt().toInstant());
			assertThat(after.updatedAt().toInstant()).isAfter(before.updatedAt().toInstant());
			assertThat(after.updatedAt().toInstant())
					.isEqualTo(OffsetDateTime.parse(body.get("updatedAt").asText()).toInstant());
			assertThat(after.historyCount()).isEqualTo(before.historyCount() + 1);
			HistoryRow latest = latestHistory(id);
			assertThat(latest.fromStatus()).isEqualTo(from);
			assertThat(latest.toStatus()).isEqualTo(to);
			assertThat(latest.changedBy()).isEqualTo("reviewer");
			assertThat(latest.reason()).isEqualTo("RETURNED".equals(to) ? "付けた理由" : null);
			assertThat(latest.changedAt().toInstant()).isEqualTo(after.updatedAt().toInstant());
			return;
		}

		assertConflict(result, "その状態変更はできません");
		assertThat(readStored(id)).isEqualTo(before);
	}

	@Test
	void walksReturnAndResubmitWithoutChangingContent() throws Exception {
		HttpResult created = post(validJson(), "registrar");
		assertThat(created.status()).isEqualTo(201);
		JsonNode createdBody = objectMapper.readTree(created.body());
		long id = createdBody.get("id").asLong();
		Thread.sleep(20);

		HttpResult review = change(id, changeJson("IN_REVIEW", 0, "無視してよい"), "reviewer");
		assertThat(review.status()).as(review.body()).isEqualTo(200);
		JsonNode reviewBody = objectMapper.readTree(review.body());
		assertThat(reviewBody.get("status").asText()).isEqualTo("IN_REVIEW");
		assertThat(reviewBody.get("version").asLong()).isEqualTo(1);
		assertThat(reviewBody.get("updatedAt").asText()).isNotEqualTo(createdBody.get("updatedAt").asText());
		assertThat(reviewBody.get("createdAt").asText()).isEqualTo(createdBody.get("createdAt").asText());
		assertHistoryGrew(reviewBody, "RECEIVED", "IN_REVIEW", "reviewer", null);

		HttpResult returned = change(id, changeJson("RETURNED", 1, "差戻し理由"), "returner");
		assertThat(returned.status()).as(returned.body()).isEqualTo(200);
		JsonNode returnedBody = objectMapper.readTree(returned.body());
		assertThat(returnedBody.get("status").asText()).isEqualTo("RETURNED");
		assertThat(returnedBody.get("version").asLong()).isEqualTo(2);
		assertHistoryGrew(returnedBody, "IN_REVIEW", "RETURNED", "returner", "差戻し理由");

		HttpResult resubmit = change(id, changeJson("RECEIVED", 2, "再提出のメモ"), "resubmitter");
		assertThat(resubmit.status()).as(resubmit.body()).isEqualTo(200);
		JsonNode body = objectMapper.readTree(resubmit.body());
		assertThat(body.get("status").asText()).isEqualTo("RECEIVED");
		assertThat(body.get("version").asLong()).isEqualTo(3);
		assertThat(body.get("applicantName").asText()).isEqualTo(APPLICANT);
		assertThat(body.get("title").asText()).isEqualTo(TITLE);
		assertThat(body.get("body").asText()).isEqualTo(BODY);
		assertThat(body.get("applicationNo").asText()).isEqualTo(createdBody.get("applicationNo").asText());
		assertThat(body.get("createdAt").asText()).isEqualTo(createdBody.get("createdAt").asText());
		assertThat(body.get("history")).hasSize(4);
		assertHistoryGrew(body, "RETURNED", "RECEIVED", "resubmitter", null);
		assertThat(historyEntry(body, "IN_REVIEW", "RETURNED").get("reason").asText()).isEqualTo("差戻し理由");

		StoredApplication stored = readStored(id);
		assertThat(stored.status()).isEqualTo("RECEIVED");
		assertThat(stored.version()).isEqualTo(3);
		assertThat(stored.body()).isEqualTo(BODY);
		assertThat(stored.historyCount()).isEqualTo(4);
	}

	@Test
	void versionNewerThanTheRowIsConflict() throws Exception {
		long id = applicationIn("RECEIVED");
		StoredApplication before = readStored(id);
		HttpResult result = change(id, changeJson("IN_REVIEW", before.version() + 1, null), "reviewer");
		assertConflict(result, "ほかの更新と重なりました。最新の内容を確認してください");
		StoredApplication after = readStored(id);
		assertThat(after.status()).isEqualTo(before.status());
		assertThat(after.version()).isEqualTo(before.version());
		assertThat(after.updatedAt()).isEqualTo(before.updatedAt());
		assertThat(after.historyCount()).isEqualTo(before.historyCount());
	}

	@Test
	void staleVersionOnAllowedTransitionIsConflict() throws Exception {
		long id = applicationIn("IN_REVIEW");
		jdbc.update("UPDATE applications SET version = 4 WHERE id = ?", id);
		StoredApplication before = readStored(id);
		HttpResult result = change(id, changeJson("APPROVED", 3, "古い"), "reviewer");
		assertConflict(result, "ほかの更新と重なりました。最新の内容を確認してください");
		assertThat(readStored(id)).isEqualTo(before);
	}

	@Test
	void illegalTransitionWinsOverVersionMismatch() throws Exception {
		long id = applicationIn("RECEIVED");
		StoredApplication before = readStored(id);
		HttpResult result = change(id, changeJson("APPROVED", before.version() + 9, null), "reviewer");
		assertConflict(result, "その状態変更はできません");
		assertThat(readStored(id)).isEqualTo(before);
	}

	@Test
	void concurrentSameVersionOneSucceeds() throws Exception {
		long id = applicationIn("RECEIVED");
		String json = changeJson("IN_REVIEW", 0, null);
		int threads = 2;
		ExecutorService pool = Executors.newFixedThreadPool(threads);
		CountDownLatch ready = new CountDownLatch(threads);
		CountDownLatch start = new CountDownLatch(1);
		try {
			List<Future<HttpResult>> futures = new ArrayList<>();
			for (int i = 0; i < threads; i++) {
				futures.add(pool.submit(() -> {
					ready.countDown();
					start.await();
					return change(id, json, "reviewer");
				}));
			}
			ready.await();
			start.countDown();
			List<Integer> statuses = new ArrayList<>();
			for (Future<HttpResult> future : futures) {
				HttpResult result = future.get();
				statuses.add(result.status());
				if (result.status() == 409) {
					assertThat(result.contentType().toLowerCase()).contains("application/problem+json");
				}
			}
			assertThat(statuses).containsExactlyInAnyOrder(200, 409);
		}
		finally {
			pool.shutdownNow();
		}
		StoredApplication stored = readStored(id);
		assertThat(stored.status()).isEqualTo("IN_REVIEW");
		assertThat(stored.version()).isEqualTo(1);
		assertThat(stored.historyCount()).isEqualTo(2);
		assertThat(stored.body()).isEqualTo(BODY);
	}

	@Test
	void whitespaceReasonOnDisallowedTransitionIsBadRequest() throws Exception {
		long id = applicationIn("RECEIVED");
		StoredApplication before = readStored(id);
		HttpResult result = change(id, changeJson("RETURNED", before.version(), " \t\n\u3000"), "reviewer");
		assertProblem(result, 400);
		assertThat(errorFields(result)).contains("reason");
		JsonNode reasonError = fieldError(result, "reason");
		assertThat(reasonError.get("message").asText()).contains("空白");
		assertThat(readStored(id)).isEqualTo(before);
	}

	@ParameterizedTest
	@ValueSource(strings = { " ", "\t", "\n", "\r\n", "\u3000", " \t\n\u3000 " })
	void rejectsWhitespaceOnlyReturnReason(String reason) throws Exception {
		long id = applicationIn("IN_REVIEW");
		StoredApplication before = readStored(id);
		HttpResult result = change(id, changeJson("RETURNED", before.version(), reason), "reviewer");
		assertProblem(result, 400);
		assertThat(fieldError(result, "reason").get("message").asText()).contains("空白");
		assertThat(readStored(id)).isEqualTo(before);
	}

	@Test
	void rejectsMissingEmptyAndTooLongReturnReason() throws Exception {
		assertReturnReasonRejected(null, "必須です");
		assertReturnReasonRejected("", "必須です");
		assertReturnReasonRejected("a".repeat(501), "文字数が上限を超えています");
	}

	@Test
	void acceptsReturnReasonAtOneAndAtExactMax() throws Exception {
		assertReturnReasonAccepted("あ");
		assertReturnReasonAccepted("a".repeat(500));
		assertReturnReasonAccepted(" 理由 ");
	}

	@Test
	void whitespaceReasonIsIgnoredUnlessReturned() throws Exception {
		long id = applicationIn("RECEIVED");
		HttpResult result = change(id, changeJson("IN_REVIEW", 0, "   "), "reviewer");
		assertThat(result.status()).as(result.body()).isEqualTo(200);
		JsonNode body = objectMapper.readTree(result.body());
		assertHistoryGrew(body, "RECEIVED", "IN_REVIEW", "reviewer", null);
		assertThat(latestHistory(id).reason()).isNull();
	}

	@Test
	void emptyOrTooLongReasonIsBadRequestEvenWhenNotReturned() throws Exception {
		long id = applicationIn("RECEIVED");
		StoredApplication before = readStored(id);
		HttpResult empty = change(id, changeJson("IN_REVIEW", before.version(), ""), "reviewer");
		assertProblem(empty, 400);
		assertThat(errorFields(empty)).contains("reason");
		assertThat(readStored(id)).isEqualTo(before);

		HttpResult tooLong = change(id, changeJson("APPROVED", before.version(), "a".repeat(501)), "reviewer");
		assertProblem(tooLong, 400);
		assertThat(errorFields(tooLong)).contains("reason");
		assertThat(readStored(id)).isEqualTo(before);
	}

	@Test
	void rejectsToStatusOutsideTheFourValues() throws Exception {
		long id = applicationIn("RECEIVED");
		StoredApplication before = readStored(id);
		HttpResult result = change(id, "{\"toStatus\":\"DONE\",\"version\":0}", "reviewer");
		assertProblem(result, 400);
		assertThat(fieldError(result, "toStatus").get("message").asText()).contains("RECEIVED");
		assertThat(readStored(id)).isEqualTo(before);
	}

	@Test
	void rejectsMissingToStatusAndVersion() throws Exception {
		long id = applicationIn("RECEIVED");
		StoredApplication before = readStored(id);

		HttpResult missingStatus = change(id, "{\"version\":0}", "reviewer");
		assertProblem(missingStatus, 400);
		assertThat(errorFields(missingStatus)).contains("toStatus");
		assertThat(readStored(id)).isEqualTo(before);

		HttpResult missingVersion = change(id, "{\"toStatus\":\"APPROVED\"}", "reviewer");
		assertProblem(missingVersion, 400);
		assertThat(errorFields(missingVersion)).contains("version");
		assertThat(fieldError(missingVersion, "version").get("message").asText()).contains("必須");
		assertThat(readStored(id)).isEqualTo(before);
	}

	@Test
	void missingOperatorIsBadRequest() throws Exception {
		long id = applicationIn("RECEIVED");
		StoredApplication before = readStored(id);
		HttpResult result = change(id, changeJson("IN_REVIEW", before.version(), null), null);
		assertProblem(result, 400);
		assertThat(errorFields(result)).contains("X-Operator-Name");
		assertThat(readStored(id)).isEqualTo(before);
	}

	@Test
	void blankOperatorIsBadRequest() throws Exception {
		long id = applicationIn("RECEIVED");
		StoredApplication before = readStored(id);
		// HttpClient は空白だけのヘッダーを落とすので、curl でサーバーまで届ける。
		HttpResult spaces = curlChange(id, changeJson("IN_REVIEW", before.version(), null), "   ");
		assertProblem(spaces, 400);
		assertThat(errorFields(spaces)).contains("X-Operator-Name");
		assertThat(readStored(id)).isEqualTo(before);

		HttpResult ideographic = curlChange(id, changeJson("IN_REVIEW", before.version(), null), "\u3000\u3000");
		assertProblem(ideographic, 400);
		assertThat(fieldError(ideographic, "X-Operator-Name").get("message").asText()).contains("空白");
		assertThat(readStored(id)).isEqualTo(before);
	}

	@Test
	void serviceRejectsWhitespaceOnlyOperator() {
		long id = withOperator("registrar", () -> applicationService.create(createRequest()).getId());
		StoredApplication before = readStored(id);
		StatusChangeRequest request = new StatusChangeRequest(ApplicationStatus.IN_REVIEW, 0L);
		for (String operator : List.of("   ", "\t", "\n", "\u3000", " \u3000 ")) {
			assertThatThrownBy(() -> withOperator(operator, () -> applicationService.changeStatus(id, request)))
					.isInstanceOfSatisfying(InvalidInputException.class, ex -> assertThat(ex.getErrors())
							.singleElement()
							.satisfies(error -> {
								assertThat(error.field()).isEqualTo("X-Operator-Name");
								assertThat(error.message()).contains("空白");
							}));
			assertThat(readStored(id)).isEqualTo(before);
		}
	}

	@Test
	void stripsOperatorNameOnStatusChange() throws Exception {
		long id = applicationIn("RECEIVED");
		HttpResult result = change(id, changeJson("IN_REVIEW", 0, null), "  reviewer  ");
		assertThat(result.status()).as(result.body()).isEqualTo(200);
		assertThat(latestHistory(id).changedBy()).isEqualTo("reviewer");
	}

	@Test
	void unknownIdIsNotFoundAndWritesNothing() throws Exception {
		long id = applicationIn("RECEIVED");
		StoredApplication before = readStored(id);
		HttpResult missing = change(999999L, changeJson("IN_REVIEW", 0, null), "reviewer");
		assertProblem(missing, 404);
		JsonNode body = objectMapper.readTree(missing.body());
		assertThat(body.has("errors")).isFalse();
		assertThat(body.get("detail").asText()).contains("見つかりません");
		assertThat(readStored(id)).isEqualTo(before);

		HttpResult badStatus = change(999999L, "{\"toStatus\":\"DONE\",\"version\":0}", "reviewer");
		assertProblem(badStatus, 400);
		assertThat(errorFields(badStatus)).contains("toStatus");
		assertThat(readStored(id)).isEqualTo(before);

		// 全角スペースはヘッダーとして届く。申請が無いので、空白の判定より先に 404。
		HttpResult blankOperator = curlChange(999999L, changeJson("IN_REVIEW", 0, null), "\u3000");
		assertProblem(blankOperator, 404);
		assertThat(readStored(id)).isEqualTo(before);

		// 半角空白だけのヘッダーはコンテナが欠落として扱うので、申請を探す前に 400。
		HttpResult asciiBlank = curlChange(999999L, changeJson("IN_REVIEW", 0, null), "   ");
		assertProblem(asciiBlank, 400);
		assertThat(errorFields(asciiBlank)).contains("X-Operator-Name");
		assertThat(readStored(id)).isEqualTo(before);
	}

	@Test
	void missingApplicationIsReportedBeforeOperatorErrors() {
		StatusChangeRequest request = new StatusChangeRequest(ApplicationStatus.IN_REVIEW, 0L);
		assertThatThrownBy(() -> withOperator("   ", () -> applicationService.changeStatus(999999L, request)))
				.isInstanceOf(ApplicationNotFoundException.class);
	}

	@Test
	void changeStatusReadsOperatorFromScopedValue() {
		long id = withOperator("registrar", () -> applicationService.create(createRequest()).getId());
		StatusChangeRequest request = new StatusChangeRequest(ApplicationStatus.IN_REVIEW, 0L);
		var detail = withOperator("  審査担当  ", () -> applicationService.changeStatus(id, request));
		assertThat(detail.getStatus()).isEqualTo(ApplicationStatus.IN_REVIEW);
		assertThat(detail.getHistory()).hasSize(2);
		assertThat(detail.getHistory().get(1).getChangedBy()).isEqualTo("審査担当");
		assertThat(latestHistory(id).changedBy()).isEqualTo("審査担当");
	}

	@Test
	void changeStatusDoesNotTakeOperatorAsArgument() {
		var methods = Arrays.stream(ApplicationService.class.getMethods())
				.filter(method -> method.getName().equals("changeStatus"))
				.toList();
		assertThat(methods).singleElement().satisfies(method -> assertThat(method.getParameterTypes())
				.containsExactly(long.class, StatusChangeRequest.class));
	}

	@Test
	void unboundChangeWritesNothing() {
		long id = withOperator("registrar", () -> applicationService.create(createRequest()).getId());
		StoredApplication before = readStored(id);
		StatusChangeRequest request = new StatusChangeRequest(ApplicationStatus.IN_REVIEW, 0L);
		assertThatThrownBy(() -> applicationService.changeStatus(id, request))
				.isInstanceOf(OperatorNotBoundException.class);
		assertThat(readStored(id)).isEqualTo(before);
	}

	private void assertReturnReasonRejected(String reason, String messagePart) throws Exception {
		clean();
		long id = applicationIn("IN_REVIEW");
		StoredApplication before = readStored(id);
		HttpResult result = change(id, changeJson("RETURNED", before.version(), reason), "reviewer");
		assertProblem(result, 400);
		assertThat(fieldError(result, "reason").get("message").asText()).contains(messagePart);
		assertThat(readStored(id)).isEqualTo(before);
	}

	private void assertReturnReasonAccepted(String reason) throws Exception {
		clean();
		long id = applicationIn("IN_REVIEW");
		HttpResult result = change(id, changeJson("RETURNED", 0, reason), "reviewer");
		assertThat(result.status()).as(result.body()).isEqualTo(200);
		JsonNode body = objectMapper.readTree(result.body());
		assertThat(body.get("status").asText()).isEqualTo("RETURNED");
		assertThat(body.get("version").asLong()).isEqualTo(1);
		assertHistoryGrew(body, "IN_REVIEW", "RETURNED", "reviewer", reason);
		assertThat(latestHistory(id).reason()).isEqualTo(reason);
	}

	private void assertHistoryGrew(JsonNode body, String from, String to, String changedBy, String reason) {
		JsonNode entry = historyEntry(body, from, to);
		assertThat(entry.get("changedBy").asText()).isEqualTo(changedBy);
		if (reason == null) {
			assertThat(entry.get("reason").isNull()).isTrue();
		}
		else {
			assertThat(entry.get("reason").asText()).isEqualTo(reason);
		}
		assertThat(entry.get("changedAt").asText()).matches(".*(?:Z|[+-]\\d{2}:\\d{2})$");
		OffsetDateTime.parse(entry.get("changedAt").asText());
	}

	private JsonNode historyEntry(JsonNode body, String from, String to) {
		List<JsonNode> matches = new ArrayList<>();
		body.get("history").forEach(entry -> {
			if (from.equals(jsonText(entry.get("fromStatus"))) && to.equals(entry.get("toStatus").asText())) {
				matches.add(entry);
			}
		});
		assertThat(matches).as(body.toString()).hasSize(1);
		return matches.get(0);
	}

	private static String jsonText(JsonNode node) {
		if (node == null || node.isNull()) {
			return null;
		}
		return node.asText();
	}

	private long applicationIn(String status) throws Exception {
		long id = createApplication();
		jdbc.update(
				"UPDATE applications SET status = ?, updated_at = ? WHERE id = ?",
				status,
				T0,
				id);
		return id;
	}

	private long createApplication() throws Exception {
		HttpResult created = post(validJson(), "registrar");
		assertThat(created.status()).as(created.body()).isEqualTo(201);
		return objectMapper.readTree(created.body()).get("id").asLong();
	}

	private StoredApplication readStored(long id) {
		Integer histories = jdbc.queryForObject(
				"SELECT count(*) FROM status_histories WHERE application_id = ?",
				Integer.class,
				id);
		return jdbc.queryForObject(
				"""
				SELECT application_no, applicant_name, title, body, status, version, created_at, updated_at
				FROM applications WHERE id = ?
				""",
				(rs, rowNum) -> new StoredApplication(
						rs.getString("application_no"),
						rs.getString("applicant_name"),
						rs.getString("title"),
						rs.getString("body"),
						rs.getString("status"),
						rs.getLong("version"),
						rs.getObject("created_at", OffsetDateTime.class),
						rs.getObject("updated_at", OffsetDateTime.class),
						histories == null ? 0 : histories),
				id);
	}

	private HistoryRow latestHistory(long id) {
		return jdbc.queryForObject(
				"""
				SELECT from_status, to_status, changed_by, reason, changed_at
				FROM status_histories
				WHERE application_id = ?
				ORDER BY id DESC
				LIMIT 1
				""",
				(rs, rowNum) -> new HistoryRow(
						rs.getString("from_status"),
						rs.getString("to_status"),
						rs.getString("changed_by"),
						rs.getString("reason"),
						rs.getObject("changed_at", OffsetDateTime.class)),
				id);
	}

	private void assertConflict(HttpResult result, String detail) throws Exception {
		assertProblem(result, 409);
		JsonNode body = objectMapper.readTree(result.body());
		assertThat(body.has("errors")).isFalse();
		assertThat(body.get("detail").asText()).isEqualTo(detail);
	}

	private void assertProblem(HttpResult result, int status) throws Exception {
		assertThat(result.status()).as(result.body()).isEqualTo(status);
		assertThat(result.contentType().toLowerCase()).contains("application/problem+json");
		JsonNode body = objectMapper.readTree(result.body());
		assertThat(body.get("status").asInt()).isEqualTo(status);
		assertThat(body.get("title").asText()).isNotBlank();
	}

	private List<String> errorFields(HttpResult result) throws Exception {
		JsonNode errors = objectMapper.readTree(result.body()).get("errors");
		assertThat(errors).as(result.body()).isNotNull().isNotEmpty();
		List<String> fields = new ArrayList<>();
		errors.forEach(node -> {
			assertThat(node.get("field").asText()).isNotBlank();
			assertThat(node.get("message").asText()).isNotBlank();
			fields.add(node.get("field").asText());
		});
		return fields;
	}

	private JsonNode fieldError(HttpResult result, String field) throws Exception {
		JsonNode errors = objectMapper.readTree(result.body()).get("errors");
		for (JsonNode error : errors) {
			if (field.equals(error.get("field").asText())) {
				return error;
			}
		}
		throw new AssertionError("missing field " + field + " in " + result.body());
	}

	private String changeJson(String toStatus, long version, String reason) throws Exception {
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("toStatus", toStatus);
		payload.put("version", version);
		if (reason != null) {
			payload.put("reason", reason);
		}
		return objectMapper.writeValueAsString(payload);
	}

	private String validJson() throws Exception {
		return objectMapper.writeValueAsString(Map.of(
				"applicantName", APPLICANT,
				"title", TITLE,
				"body", BODY));
	}

	private com.motothon.applicationledger.api.model.CreateApplicationRequest createRequest() {
		var request = new com.motothon.applicationledger.api.model.CreateApplicationRequest();
		request.setApplicantName(APPLICANT);
		request.setTitle(TITLE);
		request.setBody(BODY);
		return request;
	}

	private <T> T withOperator(String name, java.util.function.Supplier<T> supplier) {
		try {
			return ScopedValue.where(OperatorContext.OPERATOR_NAME, name).call(supplier::get);
		}
		catch (RuntimeException ex) {
			throw ex;
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	private HttpResult post(String json, String operator) throws Exception {
		HttpRequest.Builder builder = HttpRequest.newBuilder(uri("/applications"))
				.timeout(Duration.ofSeconds(20))
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
		if (operator != null) {
			builder.header(OperatorContext.HEADER_NAME, operator);
		}
		return exchange(builder.build());
	}

	private HttpResult change(long id, String json, String operator) throws Exception {
		HttpRequest.Builder builder = HttpRequest.newBuilder(uri("/applications/" + id + "/status-changes"))
				.timeout(Duration.ofSeconds(20))
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
		if (operator != null) {
			builder.header(OperatorContext.HEADER_NAME, operator);
		}
		return exchange(builder.build());
	}

	private HttpResult curlChange(long id, String json, String operator) throws Exception {
		Path dir = Files.createTempDirectory("al-status");
		Path headers = dir.resolve("headers");
		Path body = dir.resolve("body");
		ProcessBuilder builder = new ProcessBuilder(
				"curl",
				"-sS",
				"-D",
				headers.toString(),
				"-o",
				body.toString(),
				"-w",
				"%{http_code}",
				"-H",
				"Content-Type: application/json",
				"-H",
				"X-Operator-Name: " + operator,
				"--data-binary",
				"@-",
				"http://127.0.0.1:" + port + "/applications/" + id + "/status-changes");
		builder.environment().put("LC_ALL", "C.UTF-8");
		Process process = builder.start();
		process.getOutputStream().write(json.getBytes(StandardCharsets.UTF_8));
		process.getOutputStream().close();
		String code = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
		assertThat(process.waitFor()).isZero();
		String contentType = Files.readAllLines(headers).stream()
				.filter(line -> line.toLowerCase().startsWith("content-type:"))
				.map(line -> line.substring(line.indexOf(':') + 1).trim())
				.findFirst()
				.orElse("");
		return new HttpResult(Integer.parseInt(code), contentType, Files.readString(body));
	}

	private HttpResult exchange(HttpRequest request) throws Exception {
		HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
		String type = response.headers().firstValue("content-type").orElse("");
		return new HttpResult(response.statusCode(), type, response.body());
	}

	private URI uri(String path) {
		return URI.create("http://127.0.0.1:" + port + path);
	}

	private record HttpResult(int status, String contentType, String body) {
	}

	private record StoredApplication(
			String applicationNo,
			String applicantName,
			String title,
			String body,
			String status,
			long version,
			OffsetDateTime createdAt,
			OffsetDateTime updatedAt,
			int historyCount) {
	}

	private record HistoryRow(
			String fromStatus,
			String toStatus,
			String changedBy,
			String reason,
			OffsetDateTime changedAt) {
	}

}
