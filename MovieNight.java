import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

/// Run with: `java MovieNight.java [--port 9000]`
/// OBS: `index.html` must be present in the working directory.
public final class MovieNight {

	private static final byte[] INDEX_HTML;

	static {
		try {
			INDEX_HTML = Files.readAllBytes(Path.of("index.html"));
		} catch(IOException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	private record Client(String id, boolean host, BlockingQueue<String> inbox) { }

	private final Map<String, Map<String, Client>> _rooms = new HashMap<>();

	public static void main(String[] args) throws Exception {
		new MovieNight().main(parsePort(args));
	}


	private static int parsePort(String[] args) {
		if(args.length == 0)
			return 8000;
		if(args.length == 2 && args[0].equals("--port") && args[1].matches("\\d{1,5}")) {
			int port = Integer.parseInt(args[1]);
			if(port >= 1 && port <= 65535) return port;
		}
		System.err.println("Usage: movie-night [--port 1-65535]");
		System.exit(1);
		return 0;  // not reached
	}

	private static final String MEDIABUNNY = "/mediabunny/";
	private static final String FFMPEG = "/ffmpeg/";

	private void main(int port) throws IOException {
		HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
		server.createContext("/", runHandler(this::indexHtml));
		server.createContext(FFMPEG, runHandler(this::ffmpeg));
		server.createContext(MEDIABUNNY, runHandler(this::mediabunny));
		server.createContext("/events", runHandler(this::events));
		server.createContext("/send", runHandler(this::send));
		server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
		server.start();
		IO.println("Open http://localhost:" + port);
	}

	/// Runs the specified [HttpHandler] and makes sure the [HttpExchange] passed in is closed at the end.
	private static HttpHandler runHandler(HttpHandler handler) {
		return exchange -> {
			try(exchange) {
				handler.handle(exchange);
			}
		};
	}

	private void indexHtml(HttpExchange ex) throws IOException {
		byte[] body = INDEX_HTML;
		ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
		ex.sendResponseHeaders(200, body.length);
		ex.getResponseBody().write(body);
	}

	private void ffmpeg(HttpExchange ex) throws IOException {
		String path = ex.getRequestURI().getPath();  // starts with "/ffmpeg/"
		String fileName = path.substring(FFMPEG.length());
		switch(fileName) {
			case "ffmpeg.js", "814.ffmpeg.js", "ffmpeg-core.js" ->
					ex.getResponseHeaders().set("Content-Type", "text/javascript");
			case "ffmpeg-core.wasm" -> ex.getResponseHeaders().set("Content-Type", "application/wasm");
			default -> {
				ex.sendResponseHeaders(404, -1);
				return;
			}
		}
		ex.getResponseHeaders().set("Cache-Control", "max-age=86400");
		Path file = Path.of("ffmpeg", fileName);
		ex.sendResponseHeaders(200, Files.size(file));
		Files.copy(file, ex.getResponseBody());
	}

	private static final Set<String> MEDIABUNNY_FILES = Set.of("mediabunny.js", "mediabunny-ac3.js", "mediabunny-dts.js",
			"mediabunny-truehd.js", "mediabunny-aac-encoder.js");

	private void mediabunny(HttpExchange ex) throws IOException {
		String path = ex.getRequestURI().getPath();  // starts with "/mediabunny/"
		String fileName = path.substring(MEDIABUNNY.length());
		if(!MEDIABUNNY_FILES.contains(fileName)) {
			ex.sendResponseHeaders(404, -1);
			return;
		}
		Headers headers = ex.getResponseHeaders();
		headers.set("Content-Type", "text/javascript");
		headers.set("Cache-Control", "max-age=86400");
		Path file = Path.of("mediabunny", fileName);
		ex.sendResponseHeaders(200, Files.size(file));
		Files.copy(file, ex.getResponseBody());
	}

	private Map<String, String> query(HttpExchange ex) {
		Map<String, String> result = new HashMap<>();
		String raw = Objects.requireNonNullElse(ex.getRequestURI().getQuery(), "");
		for(String pair : raw.split("&")) {
			String[] kv = pair.split("=", 2);
			if(kv.length == 2 && kv[1].matches("\\w{1,40}"))
				result.put(kv[0], kv[1]);
		}
		return result;
	}

	// One long-lived Server-Sent Events stream per browser
	private void events(HttpExchange ex) {
		Map<String, String> q = query(ex);
		String roomId = q.get("room"), id = q.get("id");
		var me = new Client(id, "host".equals(q.get("role")), new LinkedBlockingQueue<>());
		try {
			if(roomId == null || id == null || !join(roomId, me)) {
				ex.sendResponseHeaders(409, -1);
				return;
			}
			Headers headers = ex.getResponseHeaders();
			headers.set("Content-Type", "text/event-stream");
			headers.set("Cache-Control", "no-cache");
			ex.sendResponseHeaders(200, 0);
			OutputStream out = ex.getResponseBody();
			for(;;) {
				String msg = me.inbox().poll(5, TimeUnit.SECONDS);
				String chunk = msg == null ? ": ping\n\n" : "data: " + msg + "\n\n";
				out.write(chunk.getBytes(StandardCharsets.UTF_8));
				out.flush();
			}
		} catch(IOException | InterruptedException e) {
			// client disconnected
		} finally {
			if(roomId != null && id != null)
				leave(roomId, me);
		}
	}

	private synchronized boolean join(String roomId, Client me) {
		Map<String, Client> room = _rooms.computeIfAbsent(roomId, _ -> new HashMap<>());
		if(me.host() && room.values().stream().anyMatch(c -> c.host() && !c.id().equals(me.id())))
			return false;
		room.put(me.id(), me);
		room.values().forEach(other -> {
			if(me.host() && !other.host()) deliver(me, other.id(), "{\"type\":\"join\"}");
			if(!me.host() && other.host()) deliver(other, me.id(), "{\"type\":\"join\"}");
		});
		return true;
	}

	private synchronized void leave(String roomId, Client me) {
		Map<String, Client> room = _rooms.get(roomId);
		if(room == null || !room.remove(me.id(), me))
			return;
		for(Client other : room.values())
			if(other.host() != me.host())
				deliver(other, me.id(), "{\"type\":\"leave\"}");
		if(room.isEmpty())
			_rooms.remove(roomId);
	}

	private void deliver(Client to, String from, String json) {
		to.inbox().add("{\"from\":\"" + from + "\",\"msg\":" + json + "}");
	}

	// Relays offers, answers and ICE candidates
	private void send(HttpExchange ex) throws IOException {
		Map<String, String> q = query(ex);
		var body = new String(ex.getRequestBody().readNBytes(65536), StandardCharsets.UTF_8).replaceAll("[\r\n]", "");
		synchronized(this) {
			Map<String, Client> room = _rooms.getOrDefault(q.get("room"), Map.of());
			Client to = room.get(q.get("to"));
			if(to != null && room.containsKey(q.get("from")))
				deliver(to, q.get("from"), body);
		}
		ex.sendResponseHeaders(204, -1);
	}

}
