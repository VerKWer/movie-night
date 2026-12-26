package dev.kwer.movienight;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import com.sun.net.httpserver.HttpExchange;

public final class HttpException extends RuntimeException {

	public static final HttpException UNAUTHORIZED = new HttpException(401, "Unauthorized");
	public static final HttpException NOT_FOUND = new HttpException(404, "Not Found");
	public static final HttpException METHOD_NOT_ALLOWED = new HttpException(405, "Method Not Allowed");

	private final int _statusCode;

	private HttpException(int statusCode, String message) {
		_statusCode = statusCode;
		super(message, null, false, false);
	}

	public static HttpException of(int statusCode, String message) {
		return new HttpException(statusCode, message);
	}

	public void respond(HttpExchange exchange) throws IOException {
		byte[] body = getMessage().getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "text/plain;charset=UTF-8");
		exchange.sendResponseHeaders(_statusCode, body.length);
		exchange.getResponseBody().write(body);
	}

}
