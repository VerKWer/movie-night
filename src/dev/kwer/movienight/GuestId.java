package dev.kwer.movienight;

public final class GuestId extends Credential {

	private GuestId(String raw) { super(raw); }

	static GuestId of(String raw) { return (raw == null ? null : new GuestId(raw)); }

}
