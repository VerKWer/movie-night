package dev.kwer.movienight;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

/// Helper class to send the necessary files for the in-browser FFmpeg distribution hosted on the server.
public final class Ffmpeg implements HttpHandler {

	private static final Ffmpeg INSTANCE = new Ffmpeg();
	private Ffmpeg() {}
	public static Ffmpeg get() { return INSTANCE; }


	/// Base path for all FFmpeg library files
	static final String FFMPEG = "/ffmpeg/";


	public void handle(HttpExchange ex) throws IOException {
		String path = ex.getRequestURI().getPath();  // starts with "/ffmpeg/"
		String fileName = path.substring(FFMPEG.length());
		switch(fileName) {
			case "ffmpeg.js", "814.ffmpeg.js", "ffmpeg-core.js" ->
					ex.getResponseHeaders().set("Content-Type", "text/javascript");
			case "ffmpeg-core.wasm" -> ex.getResponseHeaders().set("Content-Type", "application/wasm");
			default -> throw HttpException.NOT_FOUND;
		}
		ex.getResponseHeaders().set("Cache-Control", "max-age=86400");
		Path file = Path.of("ffmpeg", fileName);
		ex.sendResponseHeaders(200, Files.size(file));
		Files.copy(file, ex.getResponseBody());
	}

}
