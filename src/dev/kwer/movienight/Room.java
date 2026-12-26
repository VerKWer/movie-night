package dev.kwer.movienight;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import com.sun.net.httpserver.HttpExchange;

import dev.kwer.movienight.Client.Guest;
import dev.kwer.movienight.Client.Host;
import dev.kwer.movienight.Event.GuestEvent;
import dev.kwer.movienight.Event.GuestEvent.HostLeft;
import dev.kwer.movienight.Event.GuestEvent.HostToGuestEvent;
import dev.kwer.movienight.Event.GuestEvent.RoomGone;
import dev.kwer.movienight.Event.HostEvent;
import dev.kwer.movienight.Event.HostEvent.GuestJoined;
import dev.kwer.movienight.Event.HostEvent.GuestLeft;
import dev.kwer.movienight.Event.HostEvent.GuestToHostEvent;

public final class Room {

	/// Time after which a [Room] is cleaned up after the host left
	private static final long ROOM_TIMEOUT_MS = 300_000L;  // 5 min in `ms`

	/// The [Rooms] instance containing this [Room]
	private final Rooms _rooms;
	private final RoomId _id;
	private final HostSecret _secret;
	private final Map<GuestId, Guest> _guests = new HashMap<>();
	/// Can be in one of three states:
	/// 1. A [Host] object indicates an active host.
	/// 2. A [Thread] object indicates that the host has left and the room is scheduled for cleanup (the [Thread] being
	///    responsible for that). If the host rejoins in good time, cleanup is aborted, and we go back to state 1.
	/// 3. `null` functions as a tombstone and means the room has been cleaned up.
	private Object _host;

	private Room(Rooms rooms, RoomId id, HostSecret secret) {
		_rooms = Objects.requireNonNull(rooms);
		_id = Objects.requireNonNull(id);
		_secret = Objects.requireNonNull(secret);
		_host = scheduleCleanup();
	}

	public static Room of(Rooms rooms, RoomId id, HostSecret secret) {
		return new Room(rooms, id, secret);
	}


	private Thread scheduleCleanup() {
		return Thread.ofVirtual().start(() -> {
			try {
				Thread.sleep(ROOM_TIMEOUT_MS);
				synchronized(this) {
					if(_host == Thread.currentThread()) {
						_guests.forEach((_, guest) -> guest.send(RoomGone.get()));
						_rooms.removeRoom(this);
						_host = null;
					}
				}
			} catch(InterruptedException e) {
				// Do nothing: cleanup was aborted and this thread is done
			}
		});
	}

	public RoomId id() { return _id; }

	private Host host() {
		if(_host instanceof Client.Host host)
			return host;
		throw (_host == null ? HttpException.of(410, "Room gone") : HttpException.of(409, "Host left"));
	}

	public void hostJoined(HostSecret secret, Host host) {
		if(!secret.equals(_secret))
			throw HttpException.UNAUTHORIZED;
		synchronized(this) {
			if(_host == null)  // host took too long to rejoin
				throw HttpException.of(410, "Room gone");
			if(_host instanceof Thread cleaner)  // host successfully rejoined => abort cleanup
				cleaner.interrupt();  // abort previously scheduled cleanup
			_host = host;
			_guests.forEach((id, _) -> host.send(GuestJoined.of(id)));
		}
	}

	public void guestJoined(GuestId guestId, Guest guest) {
		synchronized(this) {
			Map<GuestId, Guest> guests = _guests;
			Host host = host();
			int maxGuestCount = _rooms.getMaxGuestCount();
			if(maxGuestCount <= 0 || guests.size() < maxGuestCount) {
				guests.put(guestId, guest);
			} else {
				guests.compute(guestId, (_, prev) -> {
					if(prev == null)
						throw HttpException.of(503, "Maximum guest count reached");
					return guest;
				});
			}

			host.send(GuestJoined.of(guestId));
		}
	}

	public void hostLeft(Host host) {
		synchronized(this) {
			/* It could happen that a host disconnects and immediately reconnects, but the reconnect is handled first,
			 * overriding the `_host` instance. */
			if(_host != host)
				return;
			_host = scheduleCleanup();
			_guests.forEach((_, guest) -> guest.send(HostLeft.get()));
		}
	}

	public void guestLeft(GuestId guestId, Guest guest) {
		synchronized(this) {
			if(_guests.remove(guestId, guest) && _host instanceof Host host)  // OBS: unconditionally call `remove`
				host.send(GuestLeft.of(guestId));
		}
	}

	public void sendMessage(HttpExchange exchange, Map<String, String> params) throws IOException {
		GuestId from = GuestId.of(params.get("from"));
		if(from == null)  // message from host to a guest
			sendMessageToGuest(exchange, params);
		else  // message from a guest to the host
			sendMessageToHost(exchange, from);
		exchange.sendResponseHeaders(204, -1);
	}

	private void sendMessageToHost(HttpExchange exchange, GuestId from) throws IOException {
		String body = readBody(exchange);
		synchronized(this) {
			if(!_guests.containsKey(from))  // guest-ID serves as authorization token, so we need to check it
				throw HttpException.of(401, "Unrecognized guest-ID: " + from.raw());
			Host host = host();
			host.send(GuestToHostEvent.of(from, body));
		}
	}

	private void sendMessageToGuest(HttpExchange exchange, Map<String, String> params) throws IOException {
		if(!_secret.raw().equals(params.get("secret")))
			throw HttpException.UNAUTHORIZED;
		String to = params.get("to");
		if(to == null)
			throw HttpException.of(400, "Missing query parameter: 'to'");
		String body = readBody(exchange);
		synchronized(this) {
			// Improbable, but it could happen that host left in the meantime and room has been cleaned up.
			if(_host == null)
				throw HttpException.of(410, "Room gone");
			Guest guest = _guests.get(GuestId.of(to));
			if(guest == null)
				throw HttpException.of(404, "Guest not found: " + to);
			guest.send(HostToGuestEvent.of(body));
		}
	}

	private static String readBody(HttpExchange exchange) throws IOException {
		return new String(exchange.getRequestBody().readNBytes(65536), StandardCharsets.UTF_8).replaceAll("[\r\n]", "");
	}

}
