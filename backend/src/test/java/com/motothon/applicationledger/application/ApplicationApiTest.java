package com.motothon.applicationledger.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.motothon.applicationledger.api.model.ApplicationDetail;
import com.motothon.applicationledger.api.model.ApplicationPage;
import com.motothon.applicationledger.api.model.ApplicationStatus;
import com.motothon.applicationledger.api.model.CreateApplicationRequest;
import com.motothon.applicationledger.api.model.StatusHistory;
import com.motothon.applicationledger.operator.OperatorContext;
import com.motothon.applicationledger.operator.OperatorNotBoundException;
import com.motothon.applicationledger.web.ApiExceptionHandler;
import com.motothon.applicationledger.web.ApplicationController;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Testcontainers
class ApplicationApiTest {

	private static final OffsetDateTime T0 = OffsetDateTime.of(2026, 4, 1, 0, 0, 0, 0, ZoneOffset.UTC);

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
	ApplicationController applicationController;

	@Autowired
	ApiExceptionHandler apiExceptionHandler;

	@Autowired
	JdbcTemplate jdbc;

	private final ObjectMapper objectMapper = new ObjectMapper();

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

	@BeforeEach
	void clean() {
		jdbc.execute("TRUNCATE TABLE status_histories, applications RESTART IDENTITY");
		jdbc.execute("ALTER SEQUENCE application_no_seq RESTART WITH 1");
	}

	@Test
	void createReturnsReceivedApplicationAndOneHistory() throws Exception {
		HttpResult result = post(validJson("山田 太郎", "出張申請", "本文です"), "yamada taro");

		assertThat(result.status()).isEqualTo(201);
		assertThat(result.contentType().toLowerCase()).contains("application/json");
		JsonNode body = objectMapper.readTree(result.body());
		assertThat(body.get("status").asText()).isEqualTo("RECEIVED");
		assertThat(body.get("applicationNo").asText()).matches("^A-[0-9]{6,}$").isEqualTo("A-000001");
		assertThat(body.get("applicantName").asText()).isEqualTo("山田 太郎");
		assertThat(body.get("title").asText()).isEqualTo("出張申請");
		assertThat(body.get("body").asText()).isEqualTo("本文です");
		assertThat(body.get("version").asLong()).isZero();
		assertOffsetDateTime(body.get("createdAt").asText());
		assertOffsetDateTime(body.get("updatedAt").asText());
		assertThat(body.get("createdAt").asText()).isEqualTo(body.get("updatedAt").asText());
		assertThat(body.get("history")).hasSize(1);
		JsonNode history = body.get("history").get(0);
		assertThat(history.get("fromStatus").isNull()).isTrue();
		assertThat(history.get("toStatus").asText()).isEqualTo("RECEIVED");
		assertThat(history.get("changedBy").asText()).isEqualTo("yamada taro");
		assertThat(history.get("reason").isNull()).isTrue();
		assertThat(history.get("changedAt").asText()).isEqualTo(body.get("createdAt").asText());

		assertThat(applicationCount()).isEqualTo(1);
		assertThat(historyCount()).isEqualTo(1);
		Map<String, Object> row = jdbc.queryForMap(
				"SELECT from_status, to_status, changed_by, reason FROM status_histories");
		assertThat(row.get("from_status")).isNull();
		assertThat(row.get("to_status")).isEqualTo("RECEIVED");
		assertThat(row.get("changed_by")).isEqualTo("yamada taro");
		assertThat(row.get("reason")).isNull();
	}

	@Test
	void acceptsTextAtOneCharacterAndAtExactMax() throws Exception {
		HttpResult shortest = post(validJson("あ", "題", "文"), "o");
		assertThat(shortest.status()).isEqualTo(201);

		clean();
		HttpResult longest = post(validJson("a".repeat(100), "t".repeat(200), "b".repeat(4000)), "o".repeat(100));
		assertThat(longest.status()).as(longest.body()).isEqualTo(201);
		JsonNode body = objectMapper.readTree(longest.body());
		assertThat(body.get("applicantName").asText()).hasSize(100);
		assertThat(body.get("title").asText()).hasSize(200);
		assertThat(body.get("body").asText()).hasSize(4000);
		assertThat(body.get("history").get(0).get("changedBy").asText()).hasSize(100);
	}

	@ParameterizedTest
	@CsvSource({
			"applicantName,MISSING",
			"applicantName,NULL",
			"applicantName,EMPTY",
			"applicantName,BLANK",
			"applicantName,TOO_LONG",
			"title,MISSING",
			"title,NULL",
			"title,EMPTY",
			"title,BLANK",
			"title,TOO_LONG",
			"body,MISSING",
			"body,NULL",
			"body,EMPTY",
			"body,BLANK",
			"body,TOO_LONG"
	})
	void rejectsInvalidBody(String field, String kind) throws Exception {
		HttpResult result = post(bodyJson(field, kind), "operator");
		assertProblem(result, 400);
		assertThat(errorFields(result)).contains(field);
		assertThat(applicationCount()).isZero();
		assertThat(historyCount()).isZero();
	}

	@Test
	void rejectsAllMissingFieldsTogether() throws Exception {
		HttpResult result = post("{}", "operator");
		assertProblem(result, 400);
		assertThat(errorFields(result)).contains("applicantName", "title", "body");
		assertThat(applicationCount()).isZero();
	}

	@Test
	void malformedJsonIsProblemDetailAndWritesNothing() throws Exception {
		HttpResult result = post("{", "operator");
		assertProblem(result, 400);
		assertThat(errorFields(result)).contains("body");
		assertThat(applicationCount()).isZero();
	}

	@ParameterizedTest
	@CsvSource({ "MISSING", "BLANK", "TOO_LONG" })
	void rejectsInvalidOperator(String kind) throws Exception {
		String header = switch (kind) {
			case "MISSING" -> null;
			case "BLANK" -> "   ";
			case "TOO_LONG" -> "a".repeat(101);
			default -> throw new IllegalArgumentException(kind);
		};
		HttpResult result = post(validJson("applicant", "title", "body"), header);
		assertProblem(result, 400);
		assertThat(errorFields(result)).contains("X-Operator-Name");
		assertThat(applicationCount()).isZero();
		assertThat(historyCount()).isZero();
	}

	@Test
	void rejectsOperatorOfOnlyIdeographicSpaces() throws Exception {
		HttpResult result = curlPost("\u3000\u3000", validJson("申請者", "題名", "本文"));
		assertProblem(result, 400);
		assertThat(errorFields(result)).contains("X-Operator-Name");
		assertThat(applicationCount()).isZero();
		assertThat(historyCount()).isZero();
	}

	@Test
	void rejectsBodyOfOnlyIdeographicSpaces() throws Exception {
		String json = objectMapper.writeValueAsString(Map.of(
				"applicantName", "\u3000",
				"title", "題名",
				"body", "本文"));
		HttpResult result = post(json, "operator");
		assertProblem(result, 400);
		assertThat(errorFields(result)).contains("applicantName");
		assertThat(applicationCount()).isZero();
	}

	@Test
	void duplicateApplicationNumberIsProblemDetail500() throws Exception {
		jdbc.update(
				"""
				INSERT INTO applications
				  (application_no, applicant_name, title, body, status, version, created_at, updated_at)
				VALUES ('A-000001', '申請者', '既存', '本文', 'RECEIVED', 0, ?, ?)
				""",
				T0,
				T0);
		HttpResult result = post(validJson("申請者", "題名", "本文"), "operator");
		assertProblem(result, 500);
		assertThat(result.body()).doesNotContain(
				"DataIntegrityViolation",
				"PSQLException",
				"duplicate",
				"Exception",
				"stack");
		JsonNode body = objectMapper.readTree(result.body());
		assertThat(body.has("trace")).isFalse();
		assertThat(body.has("exception")).isFalse();
		assertThat(body.has("errors")).isFalse();
		assertThat(applicationCount()).isEqualTo(1);
	}

	@Test
	void trimsOperatorNameBeforeSaving() throws Exception {
		HttpResult result = post(validJson("申請者", "題名", "本文"), "  yamada  ");
		assertThat(result.status()).isEqualTo(201);
		assertThat(objectMapper.readTree(result.body()).get("history").get(0).get("changedBy").asText())
				.isEqualTo("yamada");
	}

	@Test
	void invalidInputDoesNotConsumeApplicationNumber() throws Exception {
		HttpResult rejected = post(bodyJson("title", "BLANK"), "operator");
		assertProblem(rejected, 400);
		HttpResult created = post(validJson("申請者", "題名", "本文"), "operator");
		assertThat(created.status()).isEqualTo(201);
		assertThat(objectMapper.readTree(created.body()).get("applicationNo").asText()).isEqualTo("A-000001");
	}

	@Test
	void listDefaultsToFirstPageOfTwenty() throws Exception {
		insertApplications(3);
		HttpResult result = get("/applications");
		assertThat(result.status()).isEqualTo(200);
		JsonNode body = objectMapper.readTree(result.body());
		assertThat(body.get("page").asInt()).isZero();
		assertThat(body.get("size").asInt()).isEqualTo(20);
		assertThat(body.get("totalElements").asLong()).isEqualTo(3);
		assertThat(body.get("totalPages").asInt()).isEqualTo(1);
		assertThat(body.get("items")).hasSize(3);
		assertThat(body.get("items").get(0).has("body")).isFalse();
	}

	@Test
	void listPagesAndCounts() throws Exception {
		insertApplications(21);
		JsonNode first = objectMapper.readTree(get("/applications?page=0&size=20").body());
		assertThat(first.get("page").asInt()).isZero();
		assertThat(first.get("size").asInt()).isEqualTo(20);
		assertThat(first.get("totalElements").asLong()).isEqualTo(21);
		assertThat(first.get("totalPages").asInt()).isEqualTo(2);
		assertThat(first.get("items")).hasSize(20);
		assertThat(first.get("items").get(0).get("title").asText()).isEqualTo("title-21");

		JsonNode second = objectMapper.readTree(get("/applications?page=1&size=20").body());
		assertThat(second.get("items")).hasSize(1);
		assertThat(second.get("items").get(0).get("title").asText()).isEqualTo("title-1");
		assertThat(second.get("totalElements").asLong()).isEqualTo(21);
		assertThat(second.get("totalPages").asInt()).isEqualTo(2);
	}

	@Test
	void emptyListHasZeroPages() throws Exception {
		JsonNode body = objectMapper.readTree(get("/applications").body());
		assertThat(body.get("items")).isEmpty();
		assertThat(body.get("totalElements").asLong()).isZero();
		assertThat(body.get("totalPages").asInt()).isZero();
	}

	@Test
	void listOrdersByCreatedAtThenId() throws Exception {
		OffsetDateTime same = T0.plusDays(2);
		insertApplication("A-000001", "older", "RECEIVED", T0);
		insertApplication("A-000002", "tie-low", "RECEIVED", same);
		insertApplication("A-000003", "tie-high", "RECEIVED", same);

		JsonNode items = objectMapper.readTree(get("/applications").body()).get("items");
		assertThat(titles(items)).containsExactly("tie-high", "tie-low", "older");
	}

	@Test
	void listFiltersByStatus() throws Exception {
		insertApplication("A-000001", "received-1", "RECEIVED", T0);
		insertApplication("A-000002", "review", "IN_REVIEW", T0.plusMinutes(1));
		insertApplication("A-000003", "received-2", "RECEIVED", T0.plusMinutes(2));

		JsonNode review = objectMapper.readTree(get("/applications?status=IN_REVIEW").body());
		assertThat(review.get("totalElements").asLong()).isEqualTo(1);
		assertThat(titles(review.get("items"))).containsExactly("review");

		JsonNode received = objectMapper.readTree(get("/applications?status=RECEIVED").body());
		assertThat(received.get("totalElements").asLong()).isEqualTo(2);
		assertThat(titles(received.get("items"))).containsExactly("received-2", "received-1");

		JsonNode approved = objectMapper.readTree(get("/applications?status=APPROVED").body());
		assertThat(approved.get("totalElements").asLong()).isZero();
		assertThat(approved.get("totalPages").asInt()).isZero();
		assertThat(approved.get("items")).isEmpty();
	}

	@ParameterizedTest
	@CsvSource({
			"size=0,size",
			"size=101,size",
			"page=-1,page",
			"status=NOPE,status",
			"page=abc,page",
			"size=xx,size"
	})
	void rejectsInvalidListQuery(String query, String field) throws Exception {
		HttpResult result = get("/applications?" + query);
		assertProblem(result, 400);
		assertThat(errorFields(result)).contains(field);
	}

	@ParameterizedTest
	@CsvSource({ "1", "100" })
	void acceptsListSizeBoundaries(String size) throws Exception {
		insertApplications(1);
		HttpResult result = get("/applications?page=0&size=" + size);
		assertThat(result.status()).isEqualTo(200);
		JsonNode body = objectMapper.readTree(result.body());
		assertThat(body.get("size").asInt()).isEqualTo(Integer.parseInt(size));
		assertThat(body.get("page").asInt()).isZero();
		assertThat(body.get("totalElements").asLong()).isEqualTo(1);
	}

	@Test
	void detailReturnsBodyAndHistoryInOrder() throws Exception {
		HttpResult created = post(validJson("申請者", "題名", "詳細の本文"), "registrar");
		assertThat(created.status()).isEqualTo(201);
		JsonNode createdBody = objectMapper.readTree(created.body());
		long id = createdBody.get("id").asLong();
		OffsetDateTime createdAt = OffsetDateTime.parse(createdBody.get("createdAt").asText());
		jdbc.update(
				"""
				INSERT INTO status_histories
				  (application_id, from_status, to_status, changed_by, reason, changed_at)
				VALUES (?, 'RECEIVED', 'IN_REVIEW', '別の人', NULL, ?)
				""",
				id,
				createdAt);
		jdbc.update(
				"""
				INSERT INTO status_histories
				  (application_id, from_status, to_status, changed_by, reason, changed_at)
				VALUES (?, 'RECEIVED', 'APPROVED', '過去の人', NULL, ?)
				""",
				id,
				createdAt.minusDays(1));

		HttpResult result = get("/applications/" + id);
		assertThat(result.status()).isEqualTo(200);
		JsonNode body = objectMapper.readTree(result.body());
		assertThat(body.get("body").asText()).isEqualTo("詳細の本文");
		assertThat(body.get("history")).hasSize(3);
		assertThat(body.get("history").get(0).get("toStatus").asText()).isEqualTo("APPROVED");
		assertThat(body.get("history").get(1).get("fromStatus").isNull()).isTrue();
		assertThat(body.get("history").get(1).get("toStatus").asText()).isEqualTo("RECEIVED");
		assertThat(body.get("history").get(1).get("changedBy").asText()).isEqualTo("registrar");
		assertThat(body.get("history").get(2).get("toStatus").asText()).isEqualTo("IN_REVIEW");
		assertThat(body.get("history").get(1).get("id").asLong())
				.isLessThan(body.get("history").get(2).get("id").asLong());
		assertThat(OffsetDateTime.parse(body.get("history").get(1).get("changedAt").asText()).toInstant())
				.isEqualTo(OffsetDateTime.parse(body.get("history").get(2).get("changedAt").asText()).toInstant());
		assertThat(OffsetDateTime.parse(body.get("history").get(0).get("changedAt").asText()).toInstant())
				.isBefore(OffsetDateTime.parse(body.get("history").get(1).get("changedAt").asText()).toInstant());
	}

	@Test
	void missingApplicationIsProblemDetail() throws Exception {
		HttpResult result = get("/applications/999999");
		assertProblem(result, 404);
		JsonNode body = objectMapper.readTree(result.body());
		assertThat(body.has("errors")).isFalse();
		assertThat(body.get("detail").asText()).contains("見つかりません");
	}

	@Test
	void concurrentCreatesAssignDistinctApplicationNumbers() throws Exception {
		int count = 8;
		ExecutorService pool = Executors.newFixedThreadPool(count);
		CountDownLatch ready = new CountDownLatch(count);
		CountDownLatch start = new CountDownLatch(1);
		try {
			List<Future<HttpResult>> futures = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				int index = i;
				futures.add(pool.submit(() -> {
					ready.countDown();
					start.await();
					return post(validJson("申請者" + index, "同時" + index, "本文" + index), "op" + index);
				}));
			}
			ready.await();
			start.countDown();
			List<String> numbers = new ArrayList<>();
			for (Future<HttpResult> future : futures) {
				HttpResult result = future.get();
				assertThat(result.status()).as(result.body()).isEqualTo(201);
				String number = objectMapper.readTree(result.body()).get("applicationNo").asText();
				assertThat(number).matches("^A-[0-9]{6,}$");
				numbers.add(number);
			}
			assertThat(numbers).doesNotHaveDuplicates();
			assertThat(Set.copyOf(numbers)).hasSize(count);
			assertThat(applicationCount()).isEqualTo(count);
			Integer distinct = jdbc.queryForObject(
					"SELECT count(DISTINCT application_no) FROM applications",
					Integer.class);
			assertThat(distinct).isEqualTo(count);
		}
		finally {
			pool.shutdownNow();
		}
	}

	@Test
	void statusChangeDoesNotModifyApplication() throws Exception {
		HttpResult created = post(validJson("申請者", "題名", "本文"), "operator");
		long id = objectMapper.readTree(created.body()).get("id").asLong();
		HttpRequest request = HttpRequest.newBuilder(uri("/applications/" + id + "/status-changes"))
				.timeout(Duration.ofSeconds(20))
				.header("Content-Type", "application/json")
				.header("X-Operator-Name", "operator")
				.POST(HttpRequest.BodyPublishers.ofString("{\"toStatus\":\"IN_REVIEW\",\"version\":0}"))
				.build();
		HttpResult result = exchange(request);
		assertProblem(result, 501);
		assertThat(jdbc.queryForObject("SELECT status FROM applications WHERE id = ?", String.class, id))
				.isEqualTo("RECEIVED");
		assertThat(historyCount()).isEqualTo(1);
	}

	@Test
	void serviceRejectsTextOverMaxBlankAndEmpty() {
		assertServiceField(request("a".repeat(101), "題", "本文"), "担当者", "applicantName");
		assertServiceField(request("名", "t".repeat(201), "本文"), "担当者", "title");
		assertServiceField(request("名", "題", "b".repeat(4001)), "担当者", "body");
		assertServiceField(request("  ", "題", "本文"), "担当者", "applicantName");
		assertServiceField(request("名", " \n ", "本文"), "担当者", "title");
		assertServiceField(request("名", "題", "\t"), "担当者", "body");
		assertServiceField(request("", "題", "本文"), "担当者", "applicantName");
		assertServiceField(request(null, "題", "本文"), "担当者", "applicantName");
		assertThat(applicationCount()).isZero();
	}

	@Test
	void serviceAcceptsTextAtExactMax() {
		ApplicationDetail detail = withOperator("担当者", () -> applicationService.create(
				request("a".repeat(100), "t".repeat(200), "b".repeat(4000))));
		assertThat(detail.getApplicantName()).hasSize(100);
		assertThat(detail.getTitle()).hasSize(200);
		assertThat(detail.getBody()).hasSize(4000);
		assertThat(detail.getStatus()).isEqualTo(ApplicationStatus.RECEIVED);
	}

	@Test
	void serviceRejectsOperatorBlankAndTooLong() {
		assertServiceField(request("名", "題", "本文"), "   ", "X-Operator-Name");
		assertServiceField(request("名", "題", "本文"), "\u3000\u3000", "X-Operator-Name");
		assertServiceField(request("名", "題", "本文"), "a".repeat(101), "X-Operator-Name");
		assertThat(applicationCount()).isZero();
	}

	@Test
	void stripsSurroundingWhitespaceFromOperatorName() {
		ApplicationDetail detail = withOperator("\u3000 yamada \u3000", () -> applicationService.create(
				request("名", "題", "本文")));
		assertThat(detail.getHistory()).singleElement()
				.extracting(StatusHistory::getChangedBy)
				.isEqualTo("yamada");
	}

	@Test
	void serviceAcceptsOperatorAtMaxLength() {
		String name = "a".repeat(100);
		ApplicationDetail detail = withOperator(name, () -> applicationService.create(request("名", "題", "本文")));
		assertThat(detail.getHistory()).singleElement()
				.extracting(StatusHistory::getChangedBy)
				.isEqualTo(name);
	}

	@Test
	void serviceReportsEveryInvalidField() {
		assertThatThrownBy(() -> withOperator("担当者", () -> applicationService.create(request(" ", "", null))))
				.isInstanceOfSatisfying(InvalidInputException.class, ex -> assertThat(ex.getErrors())
						.extracting(InputError::field)
						.containsExactly("applicantName", "title", "body"));
	}

	@Test
	void serviceRejectsPagingBounds() {
		assertThatThrownBy(() -> applicationService.list(null, -1, 20))
				.isInstanceOfSatisfying(InvalidInputException.class, ex -> assertThat(ex.getErrors())
						.extracting(InputError::field)
						.contains("page"));
		assertThatThrownBy(() -> applicationService.list(null, 0, 0))
				.isInstanceOfSatisfying(InvalidInputException.class, ex -> assertThat(ex.getErrors())
						.extracting(InputError::field)
						.contains("size"));
		assertThatThrownBy(() -> applicationService.list(null, 0, 101))
				.isInstanceOfSatisfying(InvalidInputException.class, ex -> assertThat(ex.getErrors())
						.extracting(InputError::field)
						.contains("size"));
	}

	@Test
	void serviceAcceptsPagingBoundsAndDefaults() {
		ApplicationPage defaults = applicationService.list(null, null, null);
		assertThat(defaults.getPage()).isZero();
		assertThat(defaults.getSize()).isEqualTo(20);
		assertThat(defaults.getTotalPages()).isZero();
		assertThat(applicationService.list(null, 0, 1).getSize()).isEqualTo(1);
		assertThat(applicationService.list(null, 0, 100).getSize()).isEqualTo(100);
		assertThat(applicationService.list(ApplicationStatus.RECEIVED, 0, 20).getTotalElements()).isZero();
	}

	@Test
	void writeInitialHistoryWithoutBoundOperatorThrows() throws Exception {
		assertThatThrownBy(() -> applicationService.writeInitialHistory(1L, T0))
				.isInstanceOf(OperatorNotBoundException.class)
				.hasMessageContaining("ScopedValue");
		assertUnboundCreateIsProblem500();
		assertThat(applicationCount()).isZero();
		assertThat(historyCount()).isZero();
	}

	@Test
	void createWithoutBoundOperatorThrowsAndWritesNothing() throws Exception {
		assertThatThrownBy(() -> applicationService.create(request("名", "題", "本文")))
				.isInstanceOf(OperatorNotBoundException.class);
		assertUnboundCreateIsProblem500();
		assertThat(applicationCount()).isZero();
		assertThat(historyCount()).isZero();
	}

	private void assertUnboundCreateIsProblem500() throws Exception {
		MockMvc mockMvc = MockMvcBuilders.standaloneSetup(applicationController)
				.setControllerAdvice(apiExceptionHandler)
				.setMessageConverters(new JacksonJsonHttpMessageConverter())
				.build();
		var mvcResult = mockMvc.perform(MockMvcRequestBuilders.post("/applications")
						.header(OperatorContext.HEADER_NAME, "operator")
						.contentType(MediaType.APPLICATION_JSON)
						.content(validJson("申請者", "題名", "本文")))
				.andReturn();
		HttpResult result = new HttpResult(
				mvcResult.getResponse().getStatus(),
				String.valueOf(mvcResult.getResponse().getContentType()),
				mvcResult.getResponse().getContentAsString());
		assertProblem(result, 500);
		assertThat(result.body()).doesNotContain("ScopedValue", "OperatorNotBoundException");
	}

	@Test
	void createAndHistoryDoNotTakeOperatorAsArgument() {
		var create = Arrays.stream(ApplicationService.class.getMethods())
				.filter(method -> method.getName().equals("create"))
				.toList();
		assertThat(create).singleElement().satisfies(method -> assertThat(method.getParameterTypes())
				.containsExactly(CreateApplicationRequest.class));
		var history = Arrays.stream(ApplicationService.class.getDeclaredMethods())
				.filter(method -> method.getName().equals("writeInitialHistory"))
				.toList();
		assertThat(history).singleElement().satisfies(method -> assertThat(method.getParameterTypes())
				.containsExactly(long.class, OffsetDateTime.class));
	}

	private void assertServiceField(CreateApplicationRequest request, String operator, String field) {
		assertThatThrownBy(() -> withOperator(operator, () -> applicationService.create(request)))
				.isInstanceOfSatisfying(InvalidInputException.class, ex -> assertThat(ex.getErrors())
						.extracting(InputError::field)
						.contains(field));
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

	private static CreateApplicationRequest request(String applicantName, String title, String body) {
		CreateApplicationRequest request = new CreateApplicationRequest();
		request.setApplicantName(applicantName);
		request.setTitle(title);
		request.setBody(body);
		return request;
	}

	private void insertApplications(int count) {
		for (int n = 1; n <= count; n++) {
			insertApplication(
					String.format("A-%06d", n),
					"title-" + n,
					"RECEIVED",
					T0.plusSeconds(n));
		}
	}

	private void insertApplication(String applicationNo, String title, String status, OffsetDateTime at) {
		jdbc.update(
				"""
				INSERT INTO applications
				  (application_no, applicant_name, title, body, status, version, created_at, updated_at)
				VALUES (?, '申請者', ?, '本文', ?, 0, ?, ?)
				""",
				applicationNo,
				title,
				status,
				at,
				at);
	}

	private static List<String> titles(JsonNode items) {
		List<String> titles = new ArrayList<>();
		items.forEach(item -> titles.add(item.get("title").asText()));
		return titles;
	}

	private String validJson(String applicantName, String title, String body) throws Exception {
		return objectMapper.writeValueAsString(Map.of(
				"applicantName", applicantName,
				"title", title,
				"body", body));
	}

	private String bodyJson(String field, String kind) throws Exception {
		Map<String, Object> payload = new java.util.LinkedHashMap<>();
		payload.put("applicantName", "申請者");
		payload.put("title", "題名");
		payload.put("body", "本文");
		switch (kind) {
			case "MISSING" -> payload.remove(field);
			case "NULL" -> payload.put(field, null);
			case "EMPTY" -> payload.put(field, "");
			case "BLANK" -> payload.put(field, " \t ");
			case "TOO_LONG" -> payload.put(field, "a".repeat(maxOf(field) + 1));
			default -> throw new IllegalArgumentException(kind);
		}
		return objectMapper.writeValueAsString(payload);
	}

	private static int maxOf(String field) {
		return switch (field) {
			case "applicantName" -> 100;
			case "title" -> 200;
			case "body" -> 4000;
			default -> throw new IllegalArgumentException(field);
		};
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
		assertThat(errors).as(result.body()).isNotNull();
		assertThat(errors.isArray()).isTrue();
		List<String> fields = new ArrayList<>();
		errors.forEach(node -> {
			assertThat(node.get("field").asText()).isNotBlank();
			assertThat(node.get("message").asText()).isNotBlank();
			fields.add(node.get("field").asText());
		});
		return fields;
	}

	private static void assertOffsetDateTime(String value) {
		OffsetDateTime parsed = OffsetDateTime.parse(value);
		assertThat(parsed.getOffset()).isNotNull();
		assertThat(value).matches(".*(?:Z|[+-]\\d{2}:\\d{2})$");
	}

	private int applicationCount() {
		Integer count = jdbc.queryForObject("SELECT count(*) FROM applications", Integer.class);
		return count == null ? 0 : count;
	}

	private int historyCount() {
		Integer count = jdbc.queryForObject("SELECT count(*) FROM status_histories", Integer.class);
		return count == null ? 0 : count;
	}

	private HttpResult curlPost(String operator, String json) throws Exception {
		Path dir = Files.createTempDirectory("al-curl");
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
				"http://127.0.0.1:" + port + "/applications");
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

	private HttpResult post(String json, String operator) throws Exception {
		HttpRequest.Builder builder = HttpRequest.newBuilder(uri("/applications"))
				.timeout(Duration.ofSeconds(20))
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(json));
		if (operator != null) {
			builder.header(OperatorContext.HEADER_NAME, operator);
		}
		return exchange(builder.build());
	}

	private HttpResult get(String path) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(uri(path))
				.timeout(Duration.ofSeconds(20))
				.GET()
				.build();
		return exchange(request);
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

}
