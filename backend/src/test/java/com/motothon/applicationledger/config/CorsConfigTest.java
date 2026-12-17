package com.motothon.applicationledger.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorsConfigTest {

	@Test
	void preflightFromAllowedOriginReturnsAllowOriginHeader() throws Exception {
		MockHttpServletResponse response = preflight("/applications", "http://127.0.0.1:5672");

		assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
		assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isEqualTo("http://127.0.0.1:5672");
	}

	@Test
	void preflightFromDisallowedOriginIsForbidden() throws Exception {
		MockHttpServletResponse outsidePort = preflight("/applications", "http://127.0.0.1:5700");
		MockHttpServletResponse otherHost = preflight("/applications", "http://evil.example");

		assertThat(outsidePort.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
		assertThat(outsidePort.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isNull();
		assertThat(otherHost.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
		assertThat(otherHost.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isNull();
	}

	@Test
	void preflightOutsideApplicationApiDoesNotApplyCors() throws Exception {
		MockHttpServletResponse response = preflight("/other", "http://evil.example");

		assertThat(response.getStatus()).isNotEqualTo(HttpStatus.FORBIDDEN.value());
		assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isNull();
	}

	@Test
	void wildcardHostIsRejectedWhenBuildingConfig() {
		assertThatThrownBy(() -> new CorsConfig("*", 5671, 5699)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> new CorsConfig("127.0.0.1,*", 5671, 5699)).isInstanceOf(IllegalStateException.class);
	}

	private static MockHttpServletResponse preflight(String path, String origin) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("OPTIONS", path);
		request.setRequestURI(path);
		request.setServletPath(path);
		request.addHeader(HttpHeaders.ORIGIN, origin);
		request.addHeader(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST");
		request.addHeader(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "content-type,x-operator-name");
		MockHttpServletResponse response = new MockHttpServletResponse();
		new CorsConfig("127.0.0.1,localhost", 5671, 5699).corsFilter().getFilter()
				.doFilter(request, response, (req, res) -> {
				});
		return response;
	}

}
