package com.motothon.applicationledger.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 契約の権限表と判定の順番（401 → 400 形式 → 403 → 404 → 400 理由 → 409）を確かめる。
 * トークンの検証は AuthenticationApiTest が見る。ここでは検証済みのトークンを spring-security-test の jwt() で渡す。
 * roles は本番と同じ変換（SecurityConfig の JwtAuthenticationConverter）で権限にする。
 */
@SpringBootTest
@Testcontainers
class AuthorizationApiTest {

	private static final OffsetDateTime T0 = OffsetDateTime.of(2026, 4, 1, 0, 0, 0, 0, ZoneOffset.UTC);

	private static final String CREATE_BODY = "{\"applicantName\":\"申請者\",\"title\":\"題名\",\"body\":\"本文\"}";

	@Container
	static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

	@DynamicPropertySource
	static void registerProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", POSTGRES::getUsername);
		registry.add("spring.datasource.password", POSTGRES::getPassword);
	}

	@Autowired
	WebApplicationContext context;

	@Autowired
	JdbcTemplate jdbc;

	private final ObjectMapper objectMapper = new ObjectMapper();

	private MockMvc mvc;

	@BeforeEach
	void setUp() {
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		jdbc.execute("TRUNCATE TABLE status_histories, applications RESTART IDENTITY");
		jdbc.execute("ALTER SEQUENCE application_no_seq RESTART WITH 1");
	}

	@ParameterizedTest(name = "{0} can {1}: expect {2}")
	@CsvSource({
			"applicant,list,200",
			"approver,list,200",
			"none,list,403",
			"applicant,detail,200",
			"approver,detail,200",
			"none,detail,403",
			"applicant,register,201",
			"approver,register,403",
			"none,register,403"
	})
	void readAndRegisterByRole(String role, String operation, int expected) throws Exception {
		long id = insert("RECEIVED");
		MockHttpServletRequestBuilder request = switch (operation) {
			case "list" -> MockMvcRequestBuilders.get("/applications");
			case "detail" -> MockMvcRequestBuilders.get("/applications/" + id);
			case "register" -> MockMvcRequestBuilders.post("/applications")
					.contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY);
			default -> throw new IllegalArgumentException(operation);
		};
		MvcResult result = mvc.perform(request.with(token(role, "操作 者"))).andReturn();
		assertThat(result.getResponse().getStatus()).as(result.getResponse().getContentAsString()).isEqualTo(expected);
		if (expected == 403) {
			assertForbidden(result);
		}
		assertThat(count("applications")).isEqualTo(expected == 201 ? 2 : 1);
	}

	/** 申請は、その行き先へ進める今の状態にしておく。権限は行き先だけで決まるので、許されるときは必ず 200 になる。 */
	@ParameterizedTest(name = "{1} to {0}: expect {2}")
	@CsvSource({
			"RECEIVED,applicant,200",
			"RECEIVED,approver,403",
			"RECEIVED,none,403",
			"IN_REVIEW,applicant,403",
			"IN_REVIEW,approver,200",
			"IN_REVIEW,none,403",
			"APPROVED,applicant,403",
			"APPROVED,approver,200",
			"APPROVED,none,403",
			"RETURNED,applicant,403",
			"RETURNED,approver,200",
			"RETURNED,none,403"
	})
	void changeStatusByDestinationAndRole(String to, String role, int expected) throws Exception {
		String current = switch (to) {
			case "RECEIVED" -> "RETURNED";
			case "IN_REVIEW" -> "RECEIVED";
			case "APPROVED", "RETURNED" -> "IN_REVIEW";
			default -> throw new IllegalArgumentException(to);
		};
		long id = insert(current);
		String json = changeJson(to, 0, "RETURNED".equals(to) ? "理由" : null);
		MvcResult result = mvc.perform(post(id, json).with(token(role, "操作 者"))).andReturn();
		assertThat(result.getResponse().getStatus()).as(result.getResponse().getContentAsString()).isEqualTo(expected);
		if (expected == 403) {
			assertForbidden(result);
			assertThat(statusOf(id)).isEqualTo(current);
			assertThat(count("status_histories")).isZero();
		}
		else {
			assertThat(statusOf(id)).isEqualTo(to);
			assertThat(jdbc.queryForObject("SELECT changed_by FROM status_histories", String.class)).isEqualTo("操作 者");
		}
	}

	/** 行き先が RECEIVED・IN_REVIEW・APPROVED・RETURNED のどれでも、権限は今の状態を見ない。 */
	@ParameterizedTest(name = "applicant to {0} from {1}: forbidden, not a conflict")
	@CsvSource({
			"IN_REVIEW,RECEIVED",
			"APPROVED,RECEIVED",
			"RETURNED,RECEIVED",
			"APPROVED,IN_REVIEW",
			"IN_REVIEW,APPROVED"
	})
	void roleDecisionIgnoresTheCurrentStatus(String to, String current) throws Exception {
		long id = insert(current);
		MvcResult result = mvc.perform(post(id, changeJson(to, 0, "理由")).with(token("applicant", "操作 者")))
				.andReturn();
		assertThat(result.getResponse().getStatus()).isEqualTo(403);
	}

	@Test
	void forbiddenComesBeforeNotFound() throws Exception {
		MvcResult detailNoRole = mvc.perform(MockMvcRequestBuilders.get("/applications/999999").with(token("none", "x")))
				.andReturn();
		assertThat(detailNoRole.getResponse().getStatus()).isEqualTo(403);
		MvcResult detailApprover = mvc.perform(
				MockMvcRequestBuilders.get("/applications/999999").with(token("approver", "x"))).andReturn();
		assertThat(detailApprover.getResponse().getStatus()).isEqualTo(404);
		MvcResult noRole = mvc.perform(post(999999, changeJson("IN_REVIEW", 0, null)).with(token("none", "x")))
				.andReturn();
		assertThat(noRole.getResponse().getStatus()).isEqualTo(403);
		MvcResult applicantToReview = mvc.perform(post(999999, changeJson("IN_REVIEW", 0, null))
				.with(token("applicant", "x"))).andReturn();
		assertThat(applicantToReview.getResponse().getStatus()).isEqualTo(403);
	}

	@Test
	void permittedRoleOnMissingApplicationIsNotFound() throws Exception {
		MvcResult approver = mvc.perform(post(999999, changeJson("IN_REVIEW", 0, null)).with(token("approver", "x")))
				.andReturn();
		assertThat(approver.getResponse().getStatus()).isEqualTo(404);
		MvcResult applicant = mvc.perform(post(999999, changeJson("RECEIVED", 0, null)).with(token("applicant", "x")))
				.andReturn();
		assertThat(applicant.getResponse().getStatus()).isEqualTo(404);
	}

	@Test
	void badRequestShapeComesBeforeForbidden() throws Exception {
		long id = insert("RECEIVED");
		JwtRequestPostProcessor noRole = token("none", "x");
		assertThat(mvc.perform(post(id, "{").with(noRole)).andReturn().getResponse().getStatus()).isEqualTo(400);
		assertThat(mvc.perform(post(id, "{\"toStatus\":\"DONE\",\"version\":0}").with(noRole)).andReturn()
				.getResponse().getStatus()).isEqualTo(400);
		assertThat(mvc.perform(post(id, "{\"version\":0}").with(noRole)).andReturn().getResponse().getStatus())
				.isEqualTo(400);
		assertThat(mvc.perform(post(id, "{\"toStatus\":\"IN_REVIEW\"}").with(noRole)).andReturn().getResponse()
				.getStatus()).isEqualTo(400);
		assertThat(mvc.perform(MockMvcRequestBuilders.post("/applications").contentType(MediaType.APPLICATION_JSON)
				.content("{").with(token("approver", "x"))).andReturn().getResponse().getStatus()).isEqualTo(400);
		assertThat(mvc.perform(MockMvcRequestBuilders.post("/applications").contentType(MediaType.APPLICATION_JSON)
				.content("{}").with(token("none", "x"))).andReturn().getResponse().getStatus()).isEqualTo(400);
		assertThat(mvc.perform(MockMvcRequestBuilders.get("/applications?status=DONE").with(noRole)).andReturn()
				.getResponse().getStatus()).isEqualTo(400);
		assertThat(mvc.perform(MockMvcRequestBuilders.get("/applications/abc").with(noRole)).andReturn()
				.getResponse().getStatus()).isEqualTo(400);
		assertThat(statusOf(id)).isEqualTo("RECEIVED");
	}

	@Test
	void forbiddenComesBeforeReasonRequiredAndConflict() throws Exception {
		long inReview = insert("IN_REVIEW");
		MvcResult noReason = mvc.perform(post(inReview, changeJson("RETURNED", 0, null)).with(token("applicant", "x")))
				.andReturn();
		assertThat(noReason.getResponse().getStatus()).isEqualTo(403);
		long received = insert("RECEIVED");
		MvcResult conflict = mvc.perform(post(received, changeJson("APPROVED", 0, null)).with(token("applicant", "x")))
				.andReturn();
		assertThat(conflict.getResponse().getStatus()).isEqualTo(403);
	}

	@Test
	void reasonRequiredComesBeforeConflict() throws Exception {
		long received = insert("RECEIVED");
		MvcResult noReason = mvc.perform(post(received, changeJson("RETURNED", 0, null)).with(token("approver", "x")))
				.andReturn();
		assertThat(noReason.getResponse().getStatus()).isEqualTo(400);
		MvcResult conflict = mvc.perform(post(received, changeJson("APPROVED", 0, null)).with(token("approver", "x")))
				.andReturn();
		assertThat(conflict.getResponse().getStatus()).isEqualTo(409);
		long inReview = insert("IN_REVIEW");
		MvcResult staleVersion = mvc.perform(post(inReview, changeJson("APPROVED", 5, null)).with(token("approver", "x")))
				.andReturn();
		assertThat(staleVersion.getResponse().getStatus()).isEqualTo(409);
	}

	@Test
	void invalidOperatorNameIsUnauthorizedBeforeEverythingElse() throws Exception {
		for (String name : new String[] { "", "   ", "a".repeat(101) }) {
			JwtRequestPostProcessor bad = token("none", name);
			assertThat(mvc.perform(post(999999, "{").with(bad)).andReturn().getResponse().getStatus()).isEqualTo(401);
			assertThat(mvc.perform(MockMvcRequestBuilders.get("/applications").with(bad)).andReturn().getResponse()
					.getStatus()).isEqualTo(401);
		}
		for (String name : new String[] { "a", "a".repeat(100) }) {
			assertThat(mvc.perform(MockMvcRequestBuilders.get("/applications").with(token("approver", name)))
					.andReturn().getResponse().getStatus()).isEqualTo(200);
		}
	}

	@Test
	void forbiddenBodyIsProblemDetailWithoutInternals() throws Exception {
		MvcResult result = mvc.perform(MockMvcRequestBuilders.get("/applications").with(token("none", "x")))
				.andReturn();
		assertForbidden(result);
		assertThat(result.getResponse().getContentAsString()).doesNotContain("Exception", "AuthorizationDenied", "springframework");
	}

	private void assertForbidden(MvcResult result) throws Exception {
		assertThat(result.getResponse().getContentType()).contains("application/problem+json");
		JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
		assertThat(body.get("status").asInt()).isEqualTo(403);
		assertThat(body.get("title").asText()).isEqualTo("Forbidden");
		assertThat(result.getResponse().getHeader("WWW-Authenticate")).isNull();
	}

	private static MockHttpServletRequestBuilder post(long id, String json) {
		return MockMvcRequestBuilders.post("/applications/" + id + "/status-changes")
				.contentType(MediaType.APPLICATION_JSON)
				.content(json);
	}

	/** none はロールなし。roles を持たないトークンと同じになる。 */
	private static JwtRequestPostProcessor token(String role, String name) {
		return jwt()
				.jwt(builder -> {
					builder.claim("name", name);
					if (!role.equals("none")) {
						builder.claim("roles", List.of(role));
					}
				})
				.authorities(AuthorizationApiTest::authoritiesOf);
	}

	private static java.util.Collection<org.springframework.security.core.GrantedAuthority> authoritiesOf(Jwt jwt) {
		return SecurityConfig.jwtAuthenticationConverter().convert(jwt).getAuthorities();
	}

	private String changeJson(String toStatus, long version, String reason) throws Exception {
		Map<String, Object> payload = new java.util.LinkedHashMap<>();
		payload.put("toStatus", toStatus);
		payload.put("version", version);
		if (reason != null) {
			payload.put("reason", reason);
		}
		return objectMapper.writeValueAsString(payload);
	}

	private long insert(String status) {
		return jdbc.queryForObject(
				"""
				INSERT INTO applications
				  (application_no, applicant_name, title, body, status, version, created_at, updated_at)
				VALUES (?, '申請者', '題名', '本文', ?, 0, ?, ?) RETURNING id
				""",
				Long.class,
				"A-" + String.format("%06d", jdbc.queryForObject("SELECT nextval('application_no_seq')", Long.class)),
				status,
				T0,
				T0);
	}

	private String statusOf(long id) {
		return jdbc.queryForObject("SELECT status FROM applications WHERE id = ?", String.class, id);
	}

	private int count(String table) {
		Integer count = jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
		return count == null ? 0 : count;
	}

}
