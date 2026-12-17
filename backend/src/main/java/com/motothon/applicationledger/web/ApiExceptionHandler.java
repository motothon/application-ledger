package com.motothon.applicationledger.web;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.fasterxml.jackson.databind.JsonMappingException;

import com.motothon.applicationledger.application.ApplicationNotFoundException;
import com.motothon.applicationledger.application.InputError;
import com.motothon.applicationledger.application.InvalidInputException;
import com.motothon.applicationledger.application.StatusConflictException;
import com.motothon.applicationledger.operator.OperatorContext;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;

import tools.jackson.core.JacksonException;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ApiExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	@ExceptionHandler(InvalidInputException.class)
	ResponseEntity<ProblemDetail> invalidInput(InvalidInputException ex, HttpServletRequest request) {
		return badRequest(request, ex.getErrors());
	}

	@ExceptionHandler(MissingRequestHeaderException.class)
	ResponseEntity<ProblemDetail> missingHeader(MissingRequestHeaderException ex, HttpServletRequest request) {
		return badRequest(request, List.of(new InputError(ex.getHeaderName(), "必須です")));
	}

	@ExceptionHandler(ApplicationNotFoundException.class)
	ResponseEntity<ProblemDetail> notFound(ApplicationNotFoundException ex, HttpServletRequest request) {
		return problem(HttpStatus.NOT_FOUND, "Not Found", "申請が見つかりません", request, null);
	}

	@ExceptionHandler(StatusConflictException.class)
	ResponseEntity<ProblemDetail> conflict(StatusConflictException ex, HttpServletRequest request) {
		return problem(HttpStatus.CONFLICT, "Conflict", ex.getMessage(), request, null);
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	ResponseEntity<ProblemDetail> bodyInvalid(MethodArgumentNotValidException ex, HttpServletRequest request) {
		List<InputError> errors = new ArrayList<>();
		for (org.springframework.validation.FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
			add(errors, fieldError.getField(), messageForRejected(fieldError.getRejectedValue(), fieldError.getCode()));
		}
		if (errors.isEmpty()) {
			add(errors, "body", "入力内容を確認してください");
		}
		return badRequest(request, errors);
	}

	@ExceptionHandler(HandlerMethodValidationException.class)
	ResponseEntity<ProblemDetail> methodValidation(HandlerMethodValidationException ex, HttpServletRequest request) {
		List<InputError> errors = new ArrayList<>();
		ex.visitResults(new HandlerMethodValidationException.Visitor() {
			@Override
			public void requestHeader(RequestHeader header, org.springframework.validation.method.ParameterValidationResult result) {
				String name = header.value().isEmpty() ? OperatorContext.HEADER_NAME : header.value();
				add(errors, name, messageForHeader(result.getArgument()));
			}

			@Override
			public void requestParam(RequestParam param, org.springframework.validation.method.ParameterValidationResult result) {
				add(errors, param.value(), messageForQuery(param.value()));
			}

			@Override
			public void requestBody(
					org.springframework.web.bind.annotation.RequestBody body,
					org.springframework.validation.method.ParameterErrors result) {
				for (org.springframework.validation.FieldError fieldError : result.getFieldErrors()) {
					add(errors, fieldError.getField(), messageForRejected(fieldError.getRejectedValue(), fieldError.getCode()));
				}
			}

			@Override
			public void pathVariable(
					org.springframework.web.bind.annotation.PathVariable variable,
					org.springframework.validation.method.ParameterValidationResult result) {
				String name = variable.value().isEmpty() ? "id" : variable.value();
				add(errors, name, "値が不正です");
			}

			@Override
			public void modelAttribute(
					org.springframework.web.bind.annotation.ModelAttribute attribute,
					org.springframework.validation.method.ParameterErrors result) {
				for (org.springframework.validation.FieldError fieldError : result.getFieldErrors()) {
					add(errors, fieldError.getField(), messageForRejected(fieldError.getRejectedValue(), fieldError.getCode()));
				}
			}

			@Override
			public void requestPart(
					org.springframework.web.bind.annotation.RequestPart part,
					org.springframework.validation.method.ParameterErrors result) {
				add(errors, part.value(), "値が不正です");
			}

			@Override
			public void cookieValue(
					org.springframework.web.bind.annotation.CookieValue cookie,
					org.springframework.validation.method.ParameterValidationResult result) {
				add(errors, cookie.value(), "値が不正です");
			}

			@Override
			public void matrixVariable(
					org.springframework.web.bind.annotation.MatrixVariable variable,
					org.springframework.validation.method.ParameterValidationResult result) {
				add(errors, variable.value(), "値が不正です");
			}

			@Override
			public void other(org.springframework.validation.method.ParameterValidationResult result) {
				String name = result.getMethodParameter().getParameterName();
				add(errors, name == null ? "request" : name, "値が不正です");
			}
		});
		if (errors.isEmpty()) {
			add(errors, "request", "入力内容を確認してください");
		}
		return badRequest(request, errors);
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	ResponseEntity<ProblemDetail> typeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
		String name = ex.getName() == null ? "request" : ex.getName();
		return badRequest(request, List.of(new InputError(name, messageForQuery(name))));
	}

	@ExceptionHandler(ConstraintViolationException.class)
	ResponseEntity<ProblemDetail> constraintViolation(ConstraintViolationException ex, HttpServletRequest request) {
		List<InputError> errors = new ArrayList<>();
		ex.getConstraintViolations().forEach(violation -> {
			String path = violation.getPropertyPath() == null ? "request" : violation.getPropertyPath().toString();
			int dot = path.lastIndexOf('.');
			String field = dot >= 0 ? path.substring(dot + 1) : path;
			if ("xOperatorName".equals(field)) {
				field = OperatorContext.HEADER_NAME;
			}
			add(errors, field, messageForRejected(violation.getInvalidValue(), null));
		});
		if (errors.isEmpty()) {
			add(errors, "request", "入力内容を確認してください");
		}
		return badRequest(request, errors);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	ResponseEntity<ProblemDetail> unreadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
		String field = jsonField(ex);
		String message = switch (field) {
			case "toStatus" -> "状態は RECEIVED、IN_REVIEW、APPROVED、RETURNED のいずれかです";
			case "body" -> "JSONとして読めません";
			default -> "値が不正です";
		};
		return badRequest(request, List.of(new InputError(field, message)));
	}

	@ExceptionHandler(Exception.class)
	ResponseEntity<ProblemDetail> unexpected(Exception ex, HttpServletRequest request) {
		if (ex instanceof ErrorResponse response && response.getStatusCode().is4xxClientError()) {
			return clientError(response);
		}
		log.error("Unhandled error", ex);
		return problem(
				HttpStatus.INTERNAL_SERVER_ERROR,
				"Internal Server Error",
				"サーバーで問題が発生しました",
				request,
				null);
	}

	private static ResponseEntity<ProblemDetail> clientError(ErrorResponse response) {
		HttpStatusCode status = response.getStatusCode();
		ProblemDetail body = response.getBody();
		if (body == null) {
			body = ProblemDetail.forStatus(status);
		}
		return ResponseEntity.status(status)
				.contentType(MediaType.APPLICATION_PROBLEM_JSON)
				.body(body);
	}

	private static ResponseEntity<ProblemDetail> badRequest(HttpServletRequest request, List<InputError> errors) {
		return problem(HttpStatus.BAD_REQUEST, "Bad Request", "入力内容を確認してください", request, errors);
	}

	private static ResponseEntity<ProblemDetail> problem(
			HttpStatus status,
			String title,
			String detail,
			HttpServletRequest request,
			List<InputError> errors) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setTitle(title);
		problem.setType(URI.create("about:blank"));
		String path = request.getRequestURI();
		if (path != null && !path.isBlank()) {
			problem.setInstance(URI.create(path));
		}
		if (errors != null) {
			problem.setProperty("errors", errors);
		}
		return ResponseEntity.status(status)
				.contentType(MediaType.APPLICATION_PROBLEM_JSON)
				.body(problem);
	}

	private static void add(List<InputError> errors, String field, String message) {
		for (InputError error : errors) {
			if (error.field().equals(field)) {
				return;
			}
		}
		errors.add(new InputError(field, message));
	}

	private static String jsonField(Throwable error) {
		for (Throwable current = error; current != null; current = current.getCause()) {
			if (current instanceof JacksonException jackson && jackson.getPath() != null) {
				for (int i = jackson.getPath().size() - 1; i >= 0; i--) {
					String name = jackson.getPath().get(i).getPropertyName();
					if (name != null && !name.isBlank()) {
						return name;
					}
				}
			}
			if (current instanceof JsonMappingException mapping && mapping.getPath() != null) {
				for (int i = mapping.getPath().size() - 1; i >= 0; i--) {
					String name = mapping.getPath().get(i).getFieldName();
					if (name != null && !name.isBlank()) {
						return name;
					}
				}
			}
			if (current.getCause() == current) {
				break;
			}
		}
		return "body";
	}

	private static String messageForQuery(String name) {
		return switch (name) {
			case "page" -> "0以上で指定してください";
			case "size" -> "1以上100以下で指定してください";
			case "status" -> "状態は RECEIVED、IN_REVIEW、APPROVED、RETURNED のいずれかです";
			case "id" -> "値が不正です";
			default -> "値が不正です";
		};
	}

	private static String messageForHeader(Object value) {
		if (value == null || (value instanceof String text && text.isBlank())) {
			return "必須です";
		}
		return "100文字以内で指定してください";
	}

	private static String messageForRejected(Object rejected, String code) {
		if (rejected == null || (rejected instanceof String text && text.isEmpty())) {
			return "必須です";
		}
		if (rejected instanceof String text && text.isBlank()) {
			return "空白のみは指定できません";
		}
		if ("NotNull".equals(code) || "NotBlank".equals(code)) {
			return "必須です";
		}
		if (rejected instanceof String) {
			return "文字数が上限を超えています";
		}
		return "値が不正です";
	}

}
