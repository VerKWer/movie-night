package dev.kwer.movienight;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

/// Helper class to send the necessary files for the Mediabunny library hosted on the server.
public final class Mediabunny implements HttpHandler {

	private static final Mediabunny INSTANCE = new Mediabunny();
	private Mediabunny() {}
	public static Mediabunny get() { return INSTANCE; }


	/// Base path for all Mediabunny library files
	static final String MEDIABUNNY = "/mediabunny/";

	private static final Set<String> FILES = Set.of("mediabunny.js", "mediabunny-ac3.js", "mediabunny-dts.js",
			"mediabunny-truehd.js", "mediabunny-aac-encoder.js");


	public void handle(HttpExchange ex) throws IOException {
		String path = ex.getRequestURI().getPath();  // starts with "/mediabunny/"
		String fileName = path.substring(MEDIABUNNY.length());
		if(!FILES.contains(fileName))
			throw HttpException.NOT_FOUND;
		Headers headers = ex.getResponseHeaders();
		headers.set("Content-Type", "text/javascript");
		headers.set("Cache-Control", "max-age=86400");
		Path file = Path.of("mediabunny", fileName);
		ex.sendResponseHeaders(200, Files.size(file));
		Files.copy(file, ex.getResponseBody());
	}

}
