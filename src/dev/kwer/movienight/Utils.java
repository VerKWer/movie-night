package dev.kwer.movienight;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;

import com.sun.net.httpserver.HttpExchange;

public final class Utils {

	private Utils() { throw new UnsupportedOperationException(); }

	// Prototype-only, non-cryptographic randomness; see README.md's security assumptions.
	public static String randomString(int length, byte[] alphabet) {
		ThreadLocalRandom rng = ThreadLocalRandom.current();
		byte[] ascii = new byte[length];
		for(int i = 0; i < length; ++i)
			ascii[i] = alphabet[rng.nextInt(alphabet.length)];
		return new String(ascii, StandardCharsets.US_ASCII);
	}

	public static Map<String, String> parseQueryParams(HttpExchange ex) {
		Map<String, String> result = new HashMap<>();
		String raw = Objects.requireNonNullElse(ex.getRequestURI().getQuery(), "");
		for(String pair : raw.split("&")) {
			String[] kv = pair.split("=", 2);
			if(kv.length == 2)
				result.put(kv[0], kv[1]);
			else
				throw HttpException.of(400, "Illegal query parameter");
		}
		return result;
	}

}
