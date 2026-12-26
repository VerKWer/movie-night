package dev.kwer.movienight;

public final class HostSecret extends Credential {

	private HostSecret(String raw) { super(raw); }

	static HostSecret of(String raw) { return (raw == null ? null : new HostSecret(raw)); }

	static HostSecret random() { return new HostSecret(Utils.randomString(N_CHARS, BASE64_ALPHABET)); }

}
