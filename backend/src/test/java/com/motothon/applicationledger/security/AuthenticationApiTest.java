package com.motothon.applicationledger.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 本物のトークン（テスト用の鍵で署名）を HTTP で送り、本番と同じ検証（署名、期限、issuer、aud、name）が
 * 401 を返すことを確かめる。Keycloak は使わない。
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Testcontainers
class AuthenticationApiTest {

	@Container
	static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

	@DynamicPropertySource
	static void registerProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", POSTGRES::getUsername);
		registry.add("spring.datasource.password", POSTGRES::getPassword);
		TestJwt.register(registry);
	}

	@LocalServerPort
	int port;

	@Autowired
	JdbcTemplate jdbc;

	private final ObjectMapper objectMapper = new ObjectMapper();

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

	@BeforeEach
	void clean() {
		jdbc.execute("TRUNCATE TABLE status_histories, applications RESTART IDENTITY");
		jdbc.execute("ALTER SEQUENCE application_no_seq RESTART WITH 1");
	}

	static Stream<Arguments> rejectedAuthorizationHeaders() {
		Instant now = Instant.now();
		String valid = TestJwt.token().roles("applicant").build();
		return Stream.of(
				Arguments.of("no header", null),
				Arguments.of("empty bearer", "Bearer "),
				Arguments.of("bearer without token", "Bearer"),
				Arguments.of("garbage", "Bearer not-a-jwt"),
				Arguments.of("basic scheme", "Basic dXNlcjpwYXNz"),
				Arguments.of("expired", TestJwt.token().roles("applicant").expiresAt(now.minusSeconds(120)).bearer()),
				Arguments.of("other issuer", TestJwt.token().roles("applicant")
						.issuer("http://localhost:5673/realms/other").bearer()),
				Arguments.of("no audience", TestJwt.token().roles("applicant").withoutAudience().bearer()),
				Arguments.of("other audience", TestJwt.token().roles("applicant").audience("another-api").bearer()),
				Arguments.of("audience list without ours",
						TestJwt.token().roles("applicant").audiences("account", "another-api").bearer()),
				Arguments.of("signed by an untrusted key",
						TestJwt.token().roles("applicant").signedByUntrustedKey().bearer()),
				Arguments.of("tampered payload", "Bearer " + tamperPayload(valid)),
				Arguments.of("alg none", "Bearer " + unsigned()),
				Arguments.of("name missing", TestJwt.token().roles("applicant").withoutName().bearer()),
				Arguments.of("name empty", TestJwt.token().roles("applicant").name("").bearer()),
				Arguments.of("name spaces only", TestJwt.token().roles("applicant").name("   ").bearer()),
				Arguments.of("name ideographic spaces only", TestJwt.token().roles("applicant").name("\u3000\u3000").bearer()),
				Arguments.of("name 101 characters", TestJwt.token().roles("applicant").name("a".repeat(101)).bearer()));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("rejectedAuthorizationHeaders")
	void rejectedTokenIsUnauthorizedOnEveryOperation(String label, String authorization) throws Exception {
		String body = "{\"applicantName\":\"a\",\"title\":\"t\",\"body\":\"b\"}";
		assertUnauthorized(send("GET", "/applications", authorization, null));
		assertUnauthorized(send("GET", "/applications/1", authorization, null));
		assertUnauthorized(send("POST", "/applications", authorization, body));
		assertUnauthorized(send("POST", "/applications/1/status-changes", authorization,
				"{\"toStatus\":\"IN_REVIEW\",\"version\":0}"));
		assertThat(count("applications")).isZero();
	}

	@Test
	void unauthorizedComesBeforeBadRequestAndNotFound() throws Exception {
		assertUnauthorized(send("POST", "/applications", null, "{"));
		assertUnauthorized(send("POST", "/applications/999999/status-changes", null, "{\"toStatus\":\"DONE\"}"));
		assertUnauthorized(send("GET", "/applications/not-a-number", null, null));
		assertUnauthorized(send("GET", "/applications?page=-1", null, null));
		String blankName = TestJwt.token().name(" ").bearer();
		assertUnauthorized(send("POST", "/applications", blankName, "{"));
		assertUnauthorized(send("POST", "/applications/999999/status-changes", blankName, "{\"toStatus\":\"DONE\"}"));
	}

	@Test
	void everyPathNeedsAuthentication() throws Exception {
		assertUnauthorized(send("GET", "/", null, null));
		assertUnauthorized(send("GET", "/nope", null, null));
		assertUnauthorized(send("GET", "/error", null, null));
		assertUnauthorized(send("GET", "/actuator/health", null, null));
	}

	static Stream<Arguments> nameLengths() {
		return Stream.of(
				Arguments.of("0 characters", "", false),
				Arguments.of("spaces only", "     ", false),
				Arguments.of("1 character", "a", true),
				Arguments.of("100 characters", "あ".repeat(100), true),
				Arguments.of("101 characters", "あ".repeat(101), false));
	}

	@ParameterizedTest(name = "name of {0}")
	@MethodSource("nameLengths")
	void operatorNameBoundary(String label, String name, boolean accepted) throws Exception {
		String authorization = TestJwt.token().name(name).roles("applicant").bearer();
		Result read = send("GET", "/applications", authorization, null);
		if (accepted) {
			assertThat(read.status()).isEqualTo(200);
			Result created = send("POST", "/applications", authorization,
					"{\"applicantName\":\"a\",\"title\":\"t\",\"body\":\"b\"}");
			assertThat(created.status()).as(created.body()).isEqualTo(201);
			assertThat(objectMapper.readTree(created.body()).get("history").get(0).get("changedBy").asText())
					.isEqualTo(name);
		}
		else {
			assertUnauthorized(read);
		}
	}

	@Test
	void nameIsTrimmedBeforeTheLengthCheckAndBeforeSaving() throws Exception {
		String padded = " \u3000" + "a".repeat(100) + "\u3000 ";
		Result created = send("POST", "/applications", TestJwt.token().name(padded).roles("applicant").bearer(),
				"{\"applicantName\":\"a\",\"title\":\"t\",\"body\":\"b\"}");
		assertThat(created.status()).as(created.body()).isEqualTo(201);
		assertThat(objectMapper.readTree(created.body()).get("history").get(0).get("changedBy").asText())
				.isEqualTo("a".repeat(100));
	}

	@Test
	void operatorNameComesFromTheTokenAndTheOldHeaderIsIgnored() throws Exception {
		Result created = send("POST", "/applications",
				TestJwt.token().name("申請 一郎").roles("applicant").bearer(),
				"{\"applicantName\":\"a\",\"title\":\"t\",\"body\":\"b\"}",
				Map.of("X-Operator-Name", "someone else"));
		assertThat(created.status()).as(created.body()).isEqualTo(201);
		assertThat(objectMapper.readTree(created.body()).get("history").get(0).get("changedBy").asText())
				.isEqualTo("申請 一郎");
		assertThat(jdbc.queryForObject("SELECT changed_by FROM status_histories", String.class)).isEqualTo("申請 一郎");
	}

	@Test
	void audienceAsStringOrArrayContainingOursIsAccepted() throws Exception {
		assertThat(send("GET", "/applications", TestJwt.token().roles("applicant").audience("application-ledger-api").bearer(), null)
				.status()).isEqualTo(200);
		assertThat(send("GET", "/applications",
				TestJwt.token().roles("applicant").audiences("account", "application-ledger-api").bearer(), null)
				.status()).isEqualTo(200);
	}

	@Test
	void rolesComeFromTheTopLevelClaimOnly() throws Exception {
		assertThat(send("GET", "/applications", TestJwt.token().rolesClaim("applicant").bearer(), null).status())
				.isEqualTo(200);
		assertThat(send("GET", "/applications", TestJwt.token().bearer(), null).status()).isEqualTo(403);
		assertThat(send("GET", "/applications", TestJwt.token().roles("administrator").bearer(), null).status())
				.isEqualTo(403);
	}

	@Test
	void unauthorizedAndForbiddenBodiesDoNotLeakInternals() throws Exception {
		String token = TestJwt.token().roles("applicant").signedByUntrustedKey().build();
		Result unauthorized = send("GET", "/applications", "Bearer " + token, null);
		Result forbidden = send("GET", "/applications", TestJwt.token().bearer(), null);
		for (Result result : List.of(unauthorized, forbidden)) {
			assertThat(result.body()).doesNotContain(
					token, "Exception", "org.springframework", "com.nimbusds", "Jwt", "invalid_token", "signature",
					"stack", "trace");
			JsonNode body = objectMapper.readTree(result.body());
			assertThat(body.has("trace")).isFalse();
			assertThat(body.has("exception")).isFalse();
			assertThat(body.get("title").asText()).isNotBlank();
			assertThat(result.headers().allValues("set-cookie")).isEmpty();
		}
	}

	@Test
	void corsIsNotEnabled() throws Exception {
		Result preflight = send("OPTIONS", "/applications", null, null, Map.of(
				"Origin", "http://localhost:5672",
				"Access-Control-Request-Method", "POST",
				"Access-Control-Request-Headers", "content-type"));
		assertThat(preflight.headers().firstValue("access-control-allow-origin")).isEmpty();
		Result actual = send("GET", "/applications", TestJwt.token().roles("applicant").bearer(), null,
				Map.of("Origin", "http://localhost:5672"));
		assertThat(actual.status()).isEqualTo(200);
		assertThat(actual.headers().firstValue("access-control-allow-origin")).isEmpty();
	}

	private void assertUnauthorized(Result result) throws Exception {
		assertThat(result.status()).as(result.body()).isEqualTo(401);
		assertThat(result.headers().allValues("www-authenticate")).containsExactly("Bearer");
		assertThat(result.headers().firstValue("content-type").orElse("").toLowerCase())
				.contains("application/problem+json");
		JsonNode body = objectMapper.readTree(result.body());
		assertThat(body.get("status").asInt()).isEqualTo(401);
		assertThat(body.get("title").asText()).isEqualTo("Unauthorized");
		assertThat(result.headers().allValues("set-cookie")).isEmpty();
	}

	private int count(String table) {
		Integer count = jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
		return count == null ? 0 : count;
	}

	private static String tamperPayload(String token) {
		String[] parts = token.split("\\.");
		String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
		String changed = payload.replace("\"roles\":[\"applicant\"]", "\"roles\":[\"approver\"]");
		assertThat(changed).isNotEqualTo(payload);
		return parts[0] + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(changed.getBytes(StandardCharsets.UTF_8))
				+ "." + parts[2];
	}

	private static String unsigned() {
		String header = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
		String signed = TestJwt.token().roles("approver").build();
		return header + "." + signed.split("\\.")[1] + ".";
	}

	private Result send(String method, String path, String authorization, String body) throws Exception {
		return send(method, path, authorization, body, Map.of());
	}

	private Result send(String method, String path, String authorization, String body, Map<String, String> headers)
			throws Exception {
		HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
				.timeout(Duration.ofSeconds(20));
		if (authorization != null) {
			builder.header("Authorization", authorization);
		}
		headers.forEach(builder::header);
		if (body != null) {
			builder.header("Content-Type", "application/json");
			builder.method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
		}
		else {
			builder.method(method, HttpRequest.BodyPublishers.noBody());
		}
		HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
		return new Result(response.statusCode(), response.headers(), response.body());
	}

	private record Result(int status, java.net.http.HttpHeaders headers, String body) {
	}

}
