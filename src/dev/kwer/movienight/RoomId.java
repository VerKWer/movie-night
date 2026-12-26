package dev.kwer.movienight;

import java.util.Locale;
import java.util.Objects;

public final class RoomId extends WrappedString {
	private static final byte[] ALPHABET = new byte[] { '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'a', 'b', 'c',
			'd', 'e', 'f', 'g', 'h', 'i', 'j', 'k', 'l', 'm', 'n', 'o', 'p', 'q', 'r', 's', 't', 'u', 'v', 'w', 'x', 'y',
			'z' };
	private static final int N_CHARS = 16;

	private RoomId(String raw) { super(checkValid(raw)); }

	public static RoomId of(String raw) { return new RoomId(raw); }

	public static RoomId random() {
		return new RoomId(Utils.randomString(N_CHARS, ALPHABET));
	}

	public static String checkValid(String raw) {
		Objects.requireNonNull(raw);
		int length = (raw = raw.toLowerCase(Locale.ROOT)).length();
		if(length != N_CHARS)
			throw HttpException.of(422, "Illegal room-ID length: " + length + " (expected: " + N_CHARS + ')');
		for(int i = 0; i < length; ++i) {
			char c = raw.charAt(i);
			if(!(c >= '0' && c <= '9' || c >= 'a' && c <= 'z'))
				throw HttpException.of(422, "Illegal character in room-ID: '" + c + '\'');
		}
		return raw;
	}
}
