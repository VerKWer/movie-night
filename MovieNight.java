import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

/// Run with: `java MovieNight.java [--port 9000]`
/// OBS: `host.html` and `guest.html` must be present in the working directory.
public final class MovieNight {

	private static final byte[] HOST_HTML;
	private static final byte[] GUEST_HTML;

	static {
		try {
			HOST_HTML = Files.readAllBytes(Path.of("host.html"));
			GUEST_HTML = Files.readAllBytes(Path.of("guest.html"));
		} catch(IOException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	private static final class ClientException extends RuntimeException {
		static final ClientException INSTANCE = new ClientException();
		private ClientException() { super(null, null, false, false); }
	}

	private static final class Client {
		private final BlockingQueue<String> inbox;

		private Client() { inbox = new LinkedBlockingQueue<>(); }

		public BlockingQueue<String> inbox() { return inbox; }
	}


	private static final byte[] BASE64_ALPHABET = new byte[] { '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'a', 'b',
			'c', 'd', 'e', 'f', 'g', 'h', 'i', 'j', 'k', 'l', 'm', 'n', 'o', 'p', 'q', 'r', 's', 't', 'u', 'v', 'w', 'x', 'y',
			'z', 'A', 'B', 'C', 'D', 'E', 'F', 'G', 'H', 'I', 'J', 'K', 'L', 'M', 'N', 'O', 'P', 'Q', 'R', 'S', 'T', 'U', 'V',
			'W', 'X', 'Y', 'Z', '-', '_'};

	// Prototype-only, non-cryptographic randomness; see README.md's security assumptions.
	private static String randomString(int length, byte[] alphabet) {
		ThreadLocalRandom rng = ThreadLocalRandom.current();
		byte[] ascii = new byte[length];
		for(int i = 0; i < length; ++i)
			ascii[i] = alphabet[rng.nextInt(alphabet.length)];
		return new String(ascii, StandardCharsets.US_ASCII);
	}

	private static String checkValidBase64(String raw, int expectedLength) {
		int length = raw.length();
		if(length != expectedLength)
			throw ClientException.INSTANCE;
		for(int i = 0; i < length; ++i) {
			char c = raw.charAt(i);
			if(!(c >= '0' && c <= '9' || c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c == '-' || c == '_'))
				throw ClientException.INSTANCE;
		}
		return raw;
	}

	private static sealed abstract class WrappedString {
		private final String _raw;

		private WrappedString(String raw) { _raw = raw; }

		final String raw() { return _raw; }

		@Override
		public final int hashCode() { return _raw.hashCode(); }

		@Override
		public final boolean equals(Object obj) {
			return (obj != null && getClass() == obj.getClass() && _raw.equals(((WrappedString)obj)._raw));
		}
	}

	private static final class RoomId extends WrappedString {
		private static final byte[] ALPHABET = new byte[] { '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'a', 'b', 'c',
				'd', 'e', 'f', 'g', 'h', 'i', 'j', 'k', 'l', 'm', 'n', 'o', 'p', 'q', 'r', 's', 't', 'u', 'v', 'w', 'x', 'y',
				'z' };
		private static final int N_CHARS = 16;

		private RoomId(String raw) { super(raw); }

		static RoomId of(String raw) { return new RoomId(checkValid(raw)); }

		static RoomId random() {
			return new RoomId(randomString(N_CHARS, ALPHABET));
		}

		static String checkValid(String raw) {
			if(raw == null)
				throw ClientException.INSTANCE;
			int length = (raw = raw.toLowerCase(Locale.ROOT)).length();
			if(length != N_CHARS)
				throw ClientException.INSTANCE;
			for(int i = 0; i < length; ++i) {
				char c = raw.charAt(i);
				if(!(c >= '0' && c <= '9' || c >= 'a' && c <= 'z'))
					throw ClientException.INSTANCE;
			}
			return raw;
		}
	}

	private static final class HostSecret extends WrappedString {
		private static final int N_CHARS = 20;

		private HostSecret(String raw) { super(raw); }

		static HostSecret of(String raw) { return (raw == null ? null : new HostSecret(checkValid(raw))); }

		static HostSecret random() { return new HostSecret(randomString(N_CHARS, BASE64_ALPHABET)); }

		static String checkValid(String raw) { return checkValidBase64(raw, N_CHARS); }
	}

	private static final class GuestId extends WrappedString {
		private static final int N_CHARS = 20;

		private GuestId(String raw) { super(raw); }

		static GuestId of(String raw) { return (raw == null ? null : new GuestId(checkValid(raw))); }

		static String checkValid(String raw) { return checkValidBase64(raw, N_CHARS); }
	}


	private static final class Room {
		private final HostSecret _secret;
		private Client _host;
		private final Map<GuestId, Client> _guests = new HashMap<>();

		private Room(HostSecret secret) { _secret = secret; }
	}

	private final Map<RoomId, Room> _rooms = new HashMap<>();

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
	private static final String JOIN = "/join/";
	private static final String ROOM = "/room";


	private void main(int port) throws IOException {
		HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
		server.createContext("/", runHandler(this::hostHtml));
		server.createContext(JOIN, runHandler(this::guestHtml));
		server.createContext(ROOM, runHandler(this::createRoom));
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
			try {
				handler.handle(exchange);
			} catch(ClientException _) {
				exchange.sendResponseHeaders(400, -1);
			} catch(Exception e) {
				e.printStackTrace();
				exchange.sendResponseHeaders(500, -1);
			} finally {
				exchange.close();
			}
		};
	}

	private void hostHtml(HttpExchange ex) throws IOException {
		String path = ex.getRequestURI().getPath();
		if(!path.equals("/") && !path.equals("/host.html")) {
			ex.sendResponseHeaders(404, -1);
			return;
		}
		serveHtml(ex, HOST_HTML);
	}

	private void guestHtml(HttpExchange ex) throws IOException {
		String path = ex.getRequestURI().getPath();  // starts with "/join/"
		String roomId = path.substring(JOIN.length()).toLowerCase(Locale.ROOT);
		RoomId.checkValid(roomId);
		serveHtml(ex, GUEST_HTML);
	}

	private static void serveHtml(HttpExchange ex, byte[] body) throws IOException {
		ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
		ex.sendResponseHeaders(200, body.length);
		ex.getResponseBody().write(body);
	}

	private void createRoom(HttpExchange ex) throws IOException {
		if(!ex.getRequestURI().getPath().equals(ROOM)) {  // could also be `/room/foobar` or something silly
			ex.sendResponseHeaders(404, -1);
			return;
		}
		if(!ex.getRequestMethod().equals("POST")) {
			ex.getResponseHeaders().set("Allow", "POST");
			ex.sendResponseHeaders(405, -1);
			return;
		}
		RoomId roomId;
		HostSecret secret = HostSecret.random();
		synchronized(this) {
			do {
				roomId = RoomId.random();
			} while(_rooms.containsKey(roomId));
			_rooms.put(roomId, new Room(secret));
		}
		String json = "{\"room\":\"" + roomId.raw() + "\",\"secret\":\"" + secret.raw() + "\"}";
		byte[] body = json.getBytes(StandardCharsets.UTF_8);
		ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
		ex.getResponseHeaders().set("Cache-Control", "no-store");
		ex.sendResponseHeaders(201, body.length);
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

	private Map<String, String> queryParams(HttpExchange ex) {
		Map<String, String> result = new HashMap<>();
		String raw = Objects.requireNonNullElse(ex.getRequestURI().getQuery(), "");
		for(String pair : raw.split("&")) {
			String[] kv = pair.split("=", 2);
			if(kv.length == 2)
				result.put(kv[0], kv[1]);
			else
				throw ClientException.INSTANCE;
		}
		return result;
	}

	// One long-lived Server-Sent Events stream per browser
	private void events(HttpExchange ex) {
		Map<String, String> params = queryParams(ex);
		RoomId roomId = RoomId.of(params.get("room"));
		HostSecret secret = HostSecret.of(params.get("secret"));
		GuestId guestId = GuestId.of(params.get("guest"));

		var me = new Client();
		boolean joined = false;
		try {
			if((secret == null) == (guestId == null) || !join(roomId, secret, guestId, me)) {
				ex.sendResponseHeaders(409, -1);
				return;
			}
			joined = true;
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
			if(joined)
				leave(roomId, guestId, me);
		}
	}

	private synchronized boolean join(RoomId roomId, HostSecret secret, GuestId guestId, Client me) {
		Room room = _rooms.get(roomId);
		if(room == null)
			return false;
		if(secret != null) {
			if(!secret.equals(room._secret))
				return false;
			room._host = me;
			for(GuestId id : room._guests.keySet())
				deliverToHost(room, id, "{\"type\":\"join\"}");
		} else {
			room._guests.put(guestId, me);
			if(room._host != null)
				deliverToHost(room, guestId, "{\"type\":\"join\"}");
		}
		return true;
	}

	private synchronized void leave(RoomId roomId, GuestId guestId, Client me) {
		Room room = _rooms.get(roomId);
		if(room == null)
			return;
		if(guestId == null) {  // this is the host leaving
			if(room._host != me)
				return;
			room._host = null;
			for(Client guest : room._guests.values())
				deliverToGuest(guest, "{\"type\":\"leave\"}");
		} else {  // this is a guest leaving
			if(!room._guests.remove(guestId, me))
				return;
			if(room._host != null)
				deliverToHost(room, guestId, "{\"type\":\"leave\"}");
		}
		// Keep the room and secret so the host can reconnect with the same invite.
	}

	private void deliverToHost(Room room, GuestId guestId, String json) {
		Client host = room._host;
		if(host != null)
			host.inbox().add("{\"from\":\"" + guestId.raw() + "\",\"msg\":" + json + "}");
	}

	private static void deliverToGuest(Client guest, String json) {
		guest.inbox().add("{\"msg\":" + json + "}");
	}

	private static boolean isHostAuthorized(Map<String, String> params, Room room) {
		String secret = params.get("secret");
		return secret != null && room._secret.raw().equals(secret);
	}

	// Relays offers, answers and ICE candidates
	private void send(HttpExchange ex) throws IOException {
		if(!ex.getRequestMethod().equals("POST")) {
			ex.getResponseHeaders().set("Allow", "POST");
			ex.sendResponseHeaders(405, -1);
			return;
		}
		Map<String, String> params = queryParams(ex);
		var body = new String(ex.getRequestBody().readNBytes(65536), StandardCharsets.UTF_8).replaceAll("[\r\n]", "");
		int status = 204;
		synchronized(this) {
			Room room = _rooms.get(RoomId.of(params.get("room")));
			if(room != null) {
				GuestId guestId = GuestId.of(params.get("from"));
				if(guestId != null) {
					if(room._host != null && room._guests.containsKey(guestId))
						deliverToHost(room, guestId, body);
				} else if(!isHostAuthorized(params, room)) {
					status = 401;
				} else if(room._host != null) {
					Client to = room._guests.get(GuestId.of(params.get("to")));
					if(to != null)
						deliverToGuest(to, body);
				}
			}
		}
		ex.sendResponseHeaders(status, -1);
	}

}
