package dev.kwer.movienight;

import java.util.Objects;

import dev.kwer.movienight.Client.Host;

/// Server-sent events that can be sent to a [Client]
public sealed abstract class Event {

	public abstract String message();

	public abstract String type();


	/// [Event]s sent to a [Host]
	public static sealed abstract class HostEvent extends Event {
		private final GuestId _from;

		protected HostEvent(GuestId from) { _from = Objects.requireNonNull(from); }

		public String message() { return _from.raw() + '|' + type(); }

		public static final class GuestJoined extends HostEvent {
			public static final String TYPE = "join";

			private GuestJoined(GuestId from) { super(from); }
			public static GuestJoined of(GuestId from) { return new GuestJoined(from); }

			@Override
			public String type() { return "join"; }
		}

		public static final class GuestLeft extends HostEvent {
			public static final String TYPE = "leave";

			private GuestLeft(GuestId from) { super(from); }
			public static GuestLeft of(GuestId from) { return new GuestLeft(from); }

			@Override
			public String type() { return TYPE; }
		}

		/// An event sent from a guest to the host, relayed by this server.
		public static sealed abstract class GuestToHostEvent extends HostEvent {
			private final String _data;

			private GuestToHostEvent(GuestId from, String data) {
				super(from);
				_data = data;
			}

			public static GuestToHostEvent of(GuestId from, String message) {
				if(message == null)
					throw HttpException.of(400, "No message");
				int sep = message.indexOf('|');
				if(sep < 0)
					throw HttpException.of(400, "Illegal message: '" + message + '\'');
				int length = message.length();
				String type = message.substring(0, sep);
				String data = message.substring(sep + 1, length);
				if(data.isBlank())
					throw HttpException.of(400, "Missing message data");
				return switch(type) {
					case GuestRtcSessionDescription.TYPE -> new GuestRtcSessionDescription(from, data);
					case GuestIceCandidate.TYPE -> new GuestIceCandidate(from, data);
					default -> throw HttpException.of(400, "Unknown message type: " + type);
				};
			}

			@Override
			public final String message() { return super.message() + '|' + _data; }

			/// Message containing an `RTCSessionDescription` JSON object, sent from a guest to a host.
			public static final class GuestRtcSessionDescription extends GuestToHostEvent {
				public static final String TYPE = "rtc";

				private GuestRtcSessionDescription(GuestId from, String data) { super(from, data); }

				@Override
				public String type() { return TYPE; }
			}

			/// An ICE-candidate to reach a guest, sent to the host
			public static final class GuestIceCandidate extends GuestToHostEvent {
				public static final String TYPE = "ice";

				private GuestIceCandidate(GuestId from, String data) { super(from, data); }

				@Override
				public String type() { return TYPE; }
			}
		}

	}


	/// [Event]s sent to a [Client]
	public static sealed abstract class GuestEvent extends Event {

		@Override
		public String message() { return type(); }

		public static final class HostLeft extends GuestEvent {
			public static final String TYPE = "leave";

			private static final HostLeft INSTANCE = new HostLeft();
			private HostLeft() {}
			public static HostLeft get() { return INSTANCE; }

			@Override
			public String type() { return TYPE; }
		}

		public static final class RoomGone extends GuestEvent {
			public static final String TYPE = "gone";

			private static final RoomGone INSTANCE = new RoomGone();
			private RoomGone() {}
			public static RoomGone get() { return INSTANCE; }

			@Override
			public String type() { return TYPE; }
		}

		/// An event sent from the host to a guest, relayed by this server.
		public static sealed abstract class HostToGuestEvent extends GuestEvent {
			private final String _data;

			private HostToGuestEvent(String data) { _data = data; }

			public static HostToGuestEvent of(String message) {
				if(message == null)
					throw HttpException.of(400, "No message");
				int sep = message.indexOf('|');
				if(sep < 0)
					throw HttpException.of(400, "Illegal message: '" + message + '\'');
				int length = message.length();
				String type = message.substring(0, sep);
				String data = message.substring(sep + 1, length);
				if(data.isBlank())
					throw HttpException.of(400, "Missing message data");
				return switch(type) {
					case HostRtcSessionDescription.TYPE -> new HostRtcSessionDescription(data);
					case HostIceCandidate.TYPE -> new HostIceCandidate(data);
					default -> throw HttpException.of(400, "Unknown message type: " + type);
				};
			}

			@Override
			public final String message() { return super.message() + '|' + _data; }

			/// Message containing an `RTCSessionDescription` JSON object, sent from a host to a guest.
			public static final class HostRtcSessionDescription extends HostToGuestEvent {
				public static final String TYPE = "rtc";

				private HostRtcSessionDescription(String data) { super(data); }

				@Override
				public String type() { return TYPE; }
			}

			/// An ICE-candidate to reach a host, sent to the guest
			public static final class HostIceCandidate extends HostToGuestEvent {
				public static final String TYPE = "ice";

				private HostIceCandidate(String data) { super(data); }

				@Override
				public String type() { return TYPE; }
			}
		}
	}

}
