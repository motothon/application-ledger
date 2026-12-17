package com.motothon.applicationledger.security;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

/**
 * Security のフィルターで返す 401 と 403。本文は ProblemDetail（application/problem+json）で、
 * 文面は固定。例外名・トークンの中身・検証の失敗理由は書かない。
 */
final class ProblemResponses {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private static final String BEARER = "Bearer";

	private ProblemResponses() {
	}

	static AuthenticationEntryPoint unauthorized() {
		return (request, response, exception) -> write(
				request, response, HttpStatus.UNAUTHORIZED, "Unauthorized", "認証が必要です");
	}

	/**
	 * Bearer を付けていない要求が CSRF の確認で止まったときは、認証が無いことが原因なので 401 にする。
	 * Bearer を付けた要求は CSRF の対象外なので、ここに来る 403 は権限か Origin の問題。
	 */
	static AccessDeniedHandler forbidden(AuthenticationEntryPoint entryPoint) {
		return (request, response, exception) -> {
			if (!hasBearerCredentials(request)) {
				entryPoint.commence(request, response, null);
				return;
			}
			write(request, response, HttpStatus.FORBIDDEN, "Forbidden", "この操作をする権限がありません");
		};
	}

	static void write(
			HttpServletRequest request,
			HttpServletResponse response,
			HttpStatus status,
			String title,
			String detail) throws IOException {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("type", "about:blank");
		body.put("title", title);
		body.put("status", status.value());
		body.put("detail", detail);
		String path = request.getRequestURI();
		if (path != null && !path.isBlank()) {
			body.put("instance", instance(path));
		}
		byte[] bytes = JSON.writeValueAsString(body).getBytes(StandardCharsets.UTF_8);
		response.setStatus(status.value());
		if (status == HttpStatus.UNAUTHORIZED) {
			response.setHeader(HttpHeaders.WWW_AUTHENTICATE, BEARER);
		}
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		response.setContentLength(bytes.length);
		response.getOutputStream().write(bytes);
	}

	private static String instance(String path) {
		try {
			return URI.create(path).toString();
		}
		catch (IllegalArgumentException ex) {
			return "about:blank";
		}
	}

	private static boolean hasBearerCredentials(HttpServletRequest request) {
		String header = request.getHeader(HttpHeaders.AUTHORIZATION);
		return header != null && header.regionMatches(true, 0, BEARER + " ", 0, BEARER.length() + 1);
	}

}
