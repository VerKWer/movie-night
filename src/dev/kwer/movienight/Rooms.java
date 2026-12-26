package dev.kwer.movienight;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import com.sun.net.httpserver.HttpExchange;

import dev.kwer.movienight.Client.Guest;
import dev.kwer.movienight.Client.Host;

public final class Rooms {

	static {
		try {
			ROOM_COUNT = MethodHandles.lookup().findVarHandle(Rooms.class, "_roomCount", int.class);
		} catch(ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	private final int _maxRoomCount;
	private final int _maxGuestCount;
	private final ConcurrentMap<RoomId, Room> _rooms = new ConcurrentHashMap<>();
	private int _roomCount;
	private static final VarHandle ROOM_COUNT;

	private Rooms(int maxRoomCount, int maxGuestCount) {
		_maxRoomCount = maxRoomCount;
		_maxGuestCount = maxGuestCount;
	}

	public static Rooms of(int maxRoomCount, int maxGuestCount) { return new Rooms(maxRoomCount, maxGuestCount); }


	public int getMaxGuestCount() { return _maxGuestCount; }


	private Room getRoom(RoomId roomId) {
		Room room = _rooms.get(roomId);
		if(room == null)
			throw HttpException.of(404, "Room not found: " + roomId.raw());
		return room;
	}

	public void createRoom(HttpExchange exchange) throws IOException {
		int maxRoomCount = _maxRoomCount;
		if(maxRoomCount > 0) {
			int roomCount = (int)ROOM_COUNT.getAndAdd(this, 1);
			if(roomCount >= maxRoomCount) {
				ROOM_COUNT.getAndAdd(this, -1);
				throw HttpException.of(503, "Room limit reached");
			}
		}

		HostSecret secret = HostSecret.random();
		RoomId roomId;
		while(_rooms.putIfAbsent(roomId = RoomId.random(), Room.of(this, roomId, secret)) != null);

		String json = "{\"room\":\"" + roomId.raw() + "\",\"secret\":\"" + secret.raw() + "\"}";
		byte[] body = json.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
		exchange.getResponseHeaders().set("Cache-Control", "no-store");
		exchange.sendResponseHeaders(201, body.length);
		exchange.getResponseBody().write(body);
	}

	public void removeRoom(Room room) {
		if(_rooms.remove(room.id(), room) && _maxRoomCount > 0)
			ROOM_COUNT.getAndAdd(this, -1);
	}


	/// One long-lived Server-Sent Events stream per client
	public void startEventStream(HttpExchange exchange) {
		Map<String, String> params = Utils.parseQueryParams(exchange);
		RoomId roomId = getRoomId(params);
		HostSecret secret = HostSecret.of(params.get("secret"));
		GuestId guestId = GuestId.of(params.get("guest"));

		if(guestId == null) {
			if(secret == null)
				throw HttpException.of(400, "You must either provide a host secret or a guest-ID");
			startHostEventStream(exchange, roomId, secret);
		} else if(secret == null) {
			startGuestEventStream(exchange, roomId, guestId);
		} else {
			throw HttpException.of(400, "Both a host secret and a guest-ID were provided");
		}
	}

	private void startHostEventStream(HttpExchange exchange, RoomId roomId, HostSecret secret) {
		Host host = Host.of();
		Room room = getRoom(roomId);
		room.hostJoined(secret, host);
		try {
			host.startEventStream(exchange);
		} catch(InterruptedException e) {  // server is shutting down
			Thread.currentThread().interrupt();
		} finally {
			room.hostLeft(host);
		}
	}

	private void startGuestEventStream(HttpExchange exchange, RoomId roomId, GuestId guestId) {
		Guest guest = Guest.of();
		Room room = getRoom(roomId);
		room.guestJoined(guestId, guest);
		try {
			guest.startEventStream(exchange);
		} catch(InterruptedException e) {  // server is shutting down
			Thread.currentThread().interrupt();
		} finally {
			room.guestLeft(guestId, guest);
		}
	}


	public void sendMessage(HttpExchange exchange) throws IOException {
		Map<String, String> params = Utils.parseQueryParams(exchange);
		RoomId roomId = getRoomId(params);
		Room room = _rooms.get(roomId);
		if(room == null)
			throw HttpException.of(404, "Room not found: " + roomId.raw());
		room.sendMessage(exchange, params);
	}


	private static RoomId getRoomId(Map<String, String> params) {
		String roomIdStr = params.get("room");
		if(roomIdStr == null)
			throw HttpException.of(400, "Missing query parameter 'room'");
		return RoomId.of(roomIdStr);
	}

}
