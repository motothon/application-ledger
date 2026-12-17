package com.motothon.applicationledger.operator;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

/**
 * ヘッダーがあるリクエストの間だけ、操作した人を ScopedValue に束縛する。
 * 値の正誤（空白だけ、長すぎ）は Service が判断する。ヘッダーが無いときは束縛しない。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class OperatorNameFilter extends OncePerRequestFilter {

	/**
	 * Tomcat はヘッダーバイトを ISO-8859-1 として読む。curl が UTF-8 で送った日本語を戻す。
	 * ASCII はそのまま。
	 */
	static String decodeUtf8(String headerValue) {
		return new String(headerValue.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
	}

	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain chain) throws ServletException, IOException {
		HttpServletRequest decoded = new Utf8OperatorRequest(request);
		String header = decoded.getHeader(OperatorContext.HEADER_NAME);
		if (header == null) {
			chain.doFilter(decoded, response);
			return;
		}
		ScopedValue.CallableOp<Void, Exception> action = () -> {
			chain.doFilter(decoded, response);
			return null;
		};
		try {
			ScopedValue.where(OperatorContext.OPERATOR_NAME, header).call(action);
		}
		catch (ServletException | IOException ex) {
			throw ex;
		}
		catch (RuntimeException ex) {
			throw ex;
		}
		catch (Exception ex) {
			throw new ServletException(ex);
		}
	}

	private static final class Utf8OperatorRequest extends HttpServletRequestWrapper {

		private Utf8OperatorRequest(HttpServletRequest request) {
			super(request);
		}

		@Override
		public String getHeader(String name) {
			String value = super.getHeader(name);
			if (value == null || name == null || !OperatorContext.HEADER_NAME.equalsIgnoreCase(name)) {
				return value;
			}
			return decodeUtf8(value);
		}

		@Override
		public Enumeration<String> getHeaders(String name) {
			if (name != null && OperatorContext.HEADER_NAME.equalsIgnoreCase(name)) {
				String value = getHeader(name);
				if (value == null) {
					return Collections.emptyEnumeration();
				}
				return Collections.enumeration(List.of(value));
			}
			return super.getHeaders(name);
		}

	}

}
