package com.hobbycenter.shared.web;

import java.util.Map;

import org.springframework.http.HttpStatus;

/**
 * Error de negocio que se traduce a Problem Details (RFC 9457). El {@code type}
 * es un código corto (p.ej. {@code invalid-credentials}) que se completa con
 * {@link GlobalExceptionHandler#PROBLEM_BASE}.
 */
public class ApiException extends RuntimeException {

	private final HttpStatus status;

	private final String type;

	private final Map<String, Object> properties;

	public ApiException(HttpStatus status, String type, String detail) {
		this(status, type, detail, Map.of());
	}

	public ApiException(HttpStatus status, String type, String detail, Map<String, Object> properties) {
		super(detail);
		this.status = status;
		this.type = type;
		this.properties = properties;
	}

	public HttpStatus status() {
		return status;
	}

	public String type() {
		return type;
	}

	public Map<String, Object> properties() {
		return properties;
	}

	public static ApiException notFound(String what) {
		return new ApiException(HttpStatus.NOT_FOUND, "not-found", what + " not found");
	}

	public static ApiException conflict(String type, String detail) {
		return new ApiException(HttpStatus.CONFLICT, type, detail);
	}

	public static ApiException badRequest(String type, String detail) {
		return new ApiException(HttpStatus.BAD_REQUEST, type, detail);
	}

	public static ApiException forbidden(String type, String detail) {
		return new ApiException(HttpStatus.FORBIDDEN, type, detail);
	}

	public static ApiException unprocessable(String type, String detail) {
		return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, type, detail);
	}

}
