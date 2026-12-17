package com.motothon.applicationledger.operator;

import java.io.IOException;
import java.util.Optional;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 認証済みのトークンの name を、そのリクエストの間だけ ScopedValue に束縛する。
 * name がない・空白だけ・100文字超なら、権限の判定や本文の解釈より前に 401 にする。
 * 認証されていないリクエストは何もしない（認証が必要なパスは、後ろの認可で 401 になる）。
 */
public class JwtOperatorFilter extends OncePerRequestFilter {

	static final String NAME_CLAIM = "name";

	private final AuthenticationEntryPoint entryPoint;

	public JwtOperatorFilter(AuthenticationEntryPoint entryPoint) {
		this.entryPoint = entryPoint;
	}

	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain chain) throws ServletException, IOException {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (!(authentication instanceof JwtAuthenticationToken token) || !authentication.isAuthenticated()) {
			chain.doFilter(request, response);
			return;
		}
		Optional<String> name = OperatorName.normalize(token.getToken().getClaimAsString(NAME_CLAIM));
		if (name.isEmpty()) {
			SecurityContextHolder.clearContext();
			entryPoint.commence(request, response, new BadCredentialsException("operator name is not acceptable"));
			return;
		}
		ScopedValue.CallableOp<Void, Exception> action = () -> {
			chain.doFilter(request, response);
			return null;
		};
		try {
			ScopedValue.where(OperatorContext.OPERATOR_NAME, name.get()).call(action);
		}
		catch (ServletException | IOException | RuntimeException ex) {
			throw ex;
		}
		catch (Exception ex) {
			throw new ServletException(ex);
		}
	}

}
