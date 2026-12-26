package dev.kwer.movienight;

import java.io.IOException;
import java.nio.file.Path;

public final class GuestHtml extends Html {

	private static final GuestHtml INSTANCE;

	static {
		try {
			INSTANCE = new GuestHtml();
		} catch(IOException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	public static GuestHtml get() { return INSTANCE; }

	private GuestHtml() throws IOException { super(Path.of("guest.html")); }

}
