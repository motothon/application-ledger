package com.motothon.applicationledger.security;

import java.util.UUID;

import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.DefaultCsrfToken;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * この API はセッションも Cookie も持たない。CSRF のトークンを保存する場所もないので、何も保存しない。
 * 既定の保存先（HTTP セッション）だと、トークンのない要求にも JSESSIONID を発行してしまう。
 * Bearer を付けた要求は Spring Security が CSRF の対象から外す。付けていない要求は、保存済みのトークンが
 * 存在しないので確認に通らない。
 */
final class NoSessionCsrfTokenRepository implements CsrfTokenRepository {

	@Override
	public CsrfToken generateToken(HttpServletRequest request) {
		return new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", UUID.randomUUID().toString());
	}

	@Override
	public void saveToken(CsrfToken token, HttpServletRequest request, HttpServletResponse response) {
	}

	@Override
	public CsrfToken loadToken(HttpServletRequest request) {
		return null;
	}

}
