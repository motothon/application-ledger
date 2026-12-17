package com.motothon.applicationledger.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;

import com.motothon.applicationledger.operator.JwtOperatorFilter;

/**
 * OAuth2 Resource Server として JWT を検証するだけの設定（ログイン画面もセッションも持たない）。
 * issuer と audience の検証、鍵の取得は Spring Boot の設定
 * （spring.security.oauth2.resourceserver.jwt.*）に任せる。
 * <p>
 * 認証が要らない（permitAll）パスは置かない。CSRF の保護は有効のまま。Bearer を付けた要求は対象外になり、
 * 付けていない要求は {@link NoSessionCsrfTokenRepository} で確認に通らず、トークンなしの 401 になる
 * （{@link ProblemResponses#forbidden}）。
 * 権限は {@link AccessPolicy} を Controller のメソッドで呼んで決める。本文の形式の確認（400）より後、
 * 申請の有無の確認（404）より前に判定するため。
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

	@Bean
	SecurityFilterChain apiSecurity(HttpSecurity http) throws Exception {
		AuthenticationEntryPoint entryPoint = ProblemResponses.unauthorized();
		AccessDeniedHandler deniedHandler = ProblemResponses.forbidden(entryPoint);
		http
				.authorizeHttpRequests(requests -> requests.anyRequest().authenticated())
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.formLogin(AbstractHttpConfigurer::disable)
				.httpBasic(AbstractHttpConfigurer::disable)
				.logout(AbstractHttpConfigurer::disable)
				.requestCache(cache -> cache.disable())
				.csrf(csrf -> csrf.csrfTokenRepository(new NoSessionCsrfTokenRepository()))
				.oauth2ResourceServer(resource -> resource
						.authenticationEntryPoint(entryPoint)
						.accessDeniedHandler(deniedHandler)
						.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())))
				.exceptionHandling(handling -> handling
						.authenticationEntryPoint(entryPoint)
						.accessDeniedHandler(deniedHandler))
				.addFilterAfter(new JwtOperatorFilter(entryPoint), BearerTokenAuthenticationFilter.class);
		return http.build();
	}

	/** roles（トップレベルの文字列配列）を ROLE_ 付きの権限にする。realm_access は読まない。 */
	static JwtAuthenticationConverter jwtAuthenticationConverter() {
		JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
		authorities.setAuthoritiesClaimName("roles");
		authorities.setAuthorityPrefix("ROLE_");
		JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
		converter.setJwtGrantedAuthoritiesConverter(authorities);
		return converter;
	}

}
