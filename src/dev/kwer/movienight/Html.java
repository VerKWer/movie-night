package dev.kwer.movienight;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

import com.sun.net.httpserver.HttpExchange;

public sealed abstract class Html permits GuestHtml, HostHtml {

	private final byte[] _body;

	protected Html(byte[] body) { _body = Objects.requireNonNull(body); }

	protected Html(Path file) throws IOException { this(Files.readAllBytes(file)); }


	public final void send(HttpExchange exchange) throws IOException {
		byte[] body = _body;
		exchange.getResponseHeaders().set("Content-Type", "text/html;charset=UTF-8");
		exchange.sendResponseHeaders(200, body.length);
		exchange.getResponseBody().write(body);
	}

}
