package dev.kwer.movienight;

/// A 120 bit, base64url encoded credential (a.k.a. secret).
public sealed abstract class Credential extends WrappedString permits GuestId, HostSecret {

	protected Credential(String raw) { super(checkValid(raw)); }


	static final byte[] BASE64_ALPHABET = new byte[] { '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'a', 'b',
			'c', 'd', 'e', 'f', 'g', 'h', 'i', 'j', 'k', 'l', 'm', 'n', 'o', 'p', 'q', 'r', 's', 't', 'u', 'v', 'w', 'x', 'y',
			'z', 'A', 'B', 'C', 'D', 'E', 'F', 'G', 'H', 'I', 'J', 'K', 'L', 'M', 'N', 'O', 'P', 'Q', 'R', 'S', 'T', 'U', 'V',
			'W', 'X', 'Y', 'Z', '-', '_'};

	protected static final int N_CHARS = 20;

	private static String checkValid(String raw) {
		int length = raw.length();
		if(length != N_CHARS)
			throw HttpException.of(422, "Illegal number secret length: " + length + " (expected: " + N_CHARS + ')');
		for(int i = 0; i < length; ++i) {
			char c = raw.charAt(i);
			if(!(c >= '0' && c <= '9' || c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c == '-' || c == '_'))
				throw HttpException.of(422, "Illegal character in secret: '" + c + '\'');
		}
		return raw;
	}

}
