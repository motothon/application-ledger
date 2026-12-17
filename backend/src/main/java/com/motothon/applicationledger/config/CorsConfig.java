package com.motothon.applicationledger.config;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

/**
 * 画面から API を直接呼ぶための CORS。
 * 許可オリジンは設定のホストとポート範囲から1つずつ組み立て、{@code *} は使わない。
 */
@Configuration
public class CorsConfig {

	private final List<String> allowedOrigins;

	public CorsConfig(
			@Value("${app.cors.allowed-hosts}") String hosts,
			@Value("${app.cors.allowed-port-min}") int portMin,
			@Value("${app.cors.allowed-port-max}") int portMax) {
		if (portMin > portMax) {
			throw new IllegalStateException("CORS のポート範囲が逆です");
		}
		List<String> origins = new ArrayList<>();
		for (String host : hosts.split(",")) {
			String trimmed = host.trim();
			if (trimmed.isEmpty()) {
				continue;
			}
			if (trimmed.indexOf('*') >= 0) {
				throw new IllegalStateException("CORS のホストに * は使えません");
			}
			for (int port = portMin; port <= portMax; port++) {
				origins.add("http://" + trimmed + ":" + port);
			}
		}
		if (origins.isEmpty()) {
			throw new IllegalStateException("CORS の許可オリジンが空です");
		}
		this.allowedOrigins = List.copyOf(origins);
	}

	@Bean
	public FilterRegistrationBean<CorsFilter> corsFilter() {
		CorsConfiguration configuration = new CorsConfiguration();
		configuration.setAllowedOrigins(allowedOrigins);
		configuration.setAllowedMethods(List.of("GET", "POST", "OPTIONS"));
		configuration.setAllowedHeaders(List.of("Accept", "Content-Type", "X-Operator-Name"));
		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/applications/**", configuration);
		FilterRegistrationBean<CorsFilter> registration = new FilterRegistrationBean<>(new CorsFilter(source));
		registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
		return registration;
	}

}
