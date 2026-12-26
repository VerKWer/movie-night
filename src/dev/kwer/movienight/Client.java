package dev.kwer.movienight;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;

import dev.kwer.movienight.Event.GuestEvent;
import dev.kwer.movienight.Event.GuestEvent.RoomGone;
import dev.kwer.movienight.Event.HostEvent;

public sealed abstract class Client<E extends Event> {

	private final BlockingQueue<E> _inbox;

	protected Client() { _inbox = new LinkedBlockingQueue<>(); }


	public final void send(E event) { _inbox.add(event); }

	/// Continuously polls this [Client]'s [#_inbox] and sends retrieved events to the client.
	/// If no events arrive for a while, a ping is sent to the client to keep the connection alive.
	public final void startEventStream(HttpExchange exchange) throws InterruptedException {
		Headers headers = exchange.getResponseHeaders();
		headers.set("Content-Type", "text/event-stream");
		headers.set("Cache-Control", "no-cache");
		try {
			exchange.sendResponseHeaders(200, 0);
			OutputStream out = exchange.getResponseBody();
			for(;;) {
				E event = _inbox.poll(5, TimeUnit.SECONDS);
				String chunk = (event == null ? ": ping\n\n" : "data: " + event.message() + "\n\n");
				out.write(chunk.getBytes(StandardCharsets.UTF_8));
				out.flush();
				if(event == RoomGone.get())  // Only happens for a `Guest`: room was cleaned up
					return;
			}
		} catch(IOException e) {
			// client disconnected
		}
	}


	public static final class Host extends Client<HostEvent> {
		private Host() {}
		public static Host of() { return new Host(); }
	}

	public static final class Guest extends Client<GuestEvent> {
		private Guest() {}
		public static Guest of() { return new Guest(); }
	}

}
