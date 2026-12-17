package com.motothon.applicationledger.security;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import org.springframework.test.context.DynamicPropertyRegistry;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;

/**
 * Keycloak なしで、本物の署名つきトークンと、その公開鍵を配る小さな JWKS サーバーを用意する。
 * アプリは本番と同じ設定（jwk-set-uri、issuer、audiences）でトークンを検証する。検証を外す設定は使わない。
 */
public final class TestJwt {

	public static final String ISSUER = "http://localhost:5673/realms/application-ledger";

	public static final String AUDIENCE = "application-ledger-api";

	private static final RSAKey SIGNING_KEY = generate("test-key");

	private static final RSAKey UNTRUSTED_KEY = generate("untrusted-key");

	private static final HttpServer JWKS_SERVER = startJwksServer();

	private TestJwt() {
	}

	/** アプリの設定に、テスト用の JWKS と issuer を渡す。 */
	public static void register(DynamicPropertyRegistry registry) {
		registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> ISSUER);
		registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
				() -> "http://127.0.0.1:" + JWKS_SERVER.getAddress().getPort() + "/jwks");
		registry.add("spring.security.oauth2.resourceserver.jwt.audiences", () -> AUDIENCE);
	}

	public static Builder token() {
		return new Builder();
	}

	/** applicant と approver の両方をもつ、遷移の確認用のトークン。権限の確認には使わない。 */
	public static String bearerForAll(String name) {
		return token().name(name).roles("applicant", "approver").bearer();
	}

	private static RSAKey generate(String id) {
		try {
			return new RSAKeyGenerator(2048).keyID(id).generate();
		}
		catch (JOSEException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static HttpServer startJwksServer() {
		try {
			HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
			byte[] body = new JWKSet(SIGNING_KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
			server.createContext("/jwks", exchange -> {
				exchange.getResponseHeaders().add("Content-Type", "application/json");
				exchange.sendResponseHeaders(200, body.length);
				exchange.getResponseBody().write(body);
				exchange.close();
			});
			server.start();
			return server;
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	public static final class Builder {

		private Object name = "申請 一郎";

		private boolean nameSet = true;

		private Object roles;

		private Object audience = AUDIENCE;

		private String issuer = ISSUER;

		private Instant expiresAt = Instant.now().plusSeconds(300);

		private RSAKey key = SIGNING_KEY;

		public Builder name(String value) {
			this.name = value;
			this.nameSet = true;
			return this;
		}

		public Builder withoutName() {
			this.nameSet = false;
			return this;
		}

		public Builder roles(String... values) {
			this.roles = List.of(values);
			return this;
		}

		/** 配列ではない形（文字列など）の roles を入れる。 */
		public Builder rolesClaim(Object value) {
			this.roles = value;
			return this;
		}

		public Builder audience(String value) {
			this.audience = value;
			return this;
		}

		public Builder audiences(String... values) {
			this.audience = List.of(values);
			return this;
		}

		public Builder withoutAudience() {
			this.audience = null;
			return this;
		}

		public Builder issuer(String value) {
			this.issuer = value;
			return this;
		}

		public Builder expiresAt(Instant value) {
			this.expiresAt = value;
			return this;
		}

		public Builder signedByUntrustedKey() {
			this.key = UNTRUSTED_KEY;
			return this;
		}

		public String build() {
			try {
				Instant now = Instant.now();
				JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
						.issuer(issuer)
						.subject(UUID.randomUUID().toString())
						.issueTime(Date.from(now.minusSeconds(60)))
						.expirationTime(Date.from(expiresAt));
				if (audience != null) {
					claims.claim("aud", audience);
				}
				if (nameSet) {
					claims.claim("name", name);
				}
				if (roles != null) {
					claims.claim("roles", roles);
				}
				SignedJWT jwt = new SignedJWT(
						new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(),
						claims.build());
				jwt.sign(new RSASSASigner(key));
				return jwt.serialize();
			}
			catch (JOSEException ex) {
				throw new IllegalStateException(ex);
			}
		}

		public String bearer() {
			return "Bearer " + build();
		}

	}

}
