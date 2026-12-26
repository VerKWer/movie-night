package dev.kwer.movienight;


import java.util.Objects;

public sealed abstract class WrappedString permits Credential, RoomId {
	private final String _raw;

	protected WrappedString(String raw) { _raw = Objects.requireNonNull(raw); }

	public final String raw() { return _raw; }

	@Override
	public final int hashCode() { return _raw.hashCode(); }

	@Override
	public final boolean equals(Object obj) {
		return (obj != null && getClass() == obj.getClass() && _raw.equals(((WrappedString)obj)._raw));
	}
}
