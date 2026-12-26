package dev.kwer.movienight;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

/// OBS: `host.html` and `guest.html` must be present in the working directory.
public final class MovieNight {

	public static void main(String[] args) throws Exception {
		new MovieNight(determineMaxRoomCount(), determineMaxGuestCount()).main(determinePort(args));
	}

	private static String getenv(String envVar, String defaultValue) {
		String s = System.getenv(envVar);
		return (s == null ? defaultValue : s);
	}

	private static int determinePort(String[] args) {
		String portStr = getenv("MOVIE_NIGHT_PORT", "8000");
		try {
			int port = Integer.parseInt(portStr);
			if(port >= 1 && port <= 65535)
				return port;
		} catch(NumberFormatException e) {
			// fall through
		}
		System.err.println("Illegal value of $MOVIE_NIGHT_PORT: '" + portStr + '\'');
		System.exit(1);
		return 0;  // not reached
	}

	private static int determineMaxRoomCount() {
		String maxRoomCountStr = getenv("MOVIE_NIGHT_MAX_ROOM_COUNT", "100");
		try {
			return Integer.parseInt(maxRoomCountStr);
		} catch(NumberFormatException e) {
			// fall through
		}
		System.err.println("Illegal value of $MOVIE_NIGHT_MAX_ROOM_COUNT: '" + maxRoomCountStr + '\'');
		System.exit(1);
		return 0;  // not reached
	}

	private static int determineMaxGuestCount() {
		String maxGuestCountStr = getenv("MOVIE_NIGHT_MAX_GUEST_COUNT", "10");
		try {
			return Integer.parseInt(maxGuestCountStr);
		} catch(NumberFormatException e) {
			// fall through
		}
		System.err.println("Illegal value of $MOVIE_NIGHT_MAX_GUEST_COUNT: '" + maxGuestCountStr + '\'');
		System.exit(1);
		return 0;  // not reached
	}

	private static final String EVENTS = "/events";
	private static final String JOIN = "/join/";
	private static final String ROOM = "/room";
	private static final String SEND = "/send";

	private final Rooms _rooms;

	private MovieNight(int maxRoomCount, int maxGuestCount) {
		_rooms = Rooms.of(maxRoomCount, maxGuestCount);
	}

	private void main(int port) throws IOException {
		HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
		server.createContext("/", runHandler(this::hostHtml));
		server.createContext(JOIN, runHandler(this::guestHtml));
		server.createContext(ROOM, runHandler(this::createRoom));
		server.createContext(Ffmpeg.FFMPEG, runHandler(Ffmpeg.get()));
		server.createContext(Mediabunny.MEDIABUNNY, runHandler(Mediabunny.get()));
		server.createContext(EVENTS, runHandler(this::events));
		server.createContext(SEND, runHandler(this::send));
		server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
		server.start();
		System.out.println("Open http://localhost:" + port);
	}

	/// Runs the specified [HttpHandler] and makes sure the [HttpExchange] passed in is closed at the end.
	private static HttpHandler runHandler(HttpHandler handler) {
		return exchange -> {
			try {
				handler.handle(exchange);
			} catch(HttpException e) {
				e.respond(exchange);
			} catch(Exception e) {
				e.printStackTrace();
				exchange.sendResponseHeaders(500, -1);
			} finally {
				exchange.close();
			}
		};
	}

	private static void checkMethod(HttpExchange exchange, String method) {
		if(exchange.getRequestMethod().equals(method))
			return;
		exchange.getResponseHeaders().set("Allow", method);
		throw HttpException.METHOD_NOT_ALLOWED;
	}

	private void hostHtml(HttpExchange exchange) throws IOException {
		String path = exchange.getRequestURI().getPath();
		if(!path.equals("/") && !path.equals("/host.html"))
			throw HttpException.NOT_FOUND;
		checkMethod(exchange, "GET");
		HostHtml.get().send(exchange);
	}

	private void guestHtml(HttpExchange exchange) throws IOException {
		String path = exchange.getRequestURI().getPath();
		RoomId.checkValid(path.substring(JOIN.length()));
		checkMethod(exchange, "GET");
		GuestHtml.get().send(exchange);
	}

	private void createRoom(HttpExchange exchange) throws IOException {
		if(!exchange.getRequestURI().getPath().equals(ROOM))  // could also be `/room/foobar` or something silly
			throw HttpException.NOT_FOUND;
		checkMethod(exchange, "POST");
		_rooms.createRoom(exchange);
	}

	private void events(HttpExchange exchange) {
		if(!exchange.getRequestURI().getPath().equals(EVENTS))
			throw HttpException.NOT_FOUND;
		checkMethod(exchange, "GET");
		_rooms.startEventStream(exchange);
	}

	// Relays offers, answers and ICE candidates
	private void send(HttpExchange exchange) throws IOException {
		if(!exchange.getRequestURI().getPath().equals(SEND))
			throw HttpException.NOT_FOUND;
		checkMethod(exchange, "POST");
		_rooms.sendMessage(exchange);
	}

}
