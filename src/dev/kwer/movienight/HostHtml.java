package dev.kwer.movienight;

import java.io.IOException;
import java.nio.file.Path;

public final class HostHtml extends Html {

	private static final HostHtml INSTANCE;

	static {
		try {
			INSTANCE = new HostHtml();
		} catch(IOException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	public static HostHtml get() { return INSTANCE; }

	private HostHtml() throws IOException { super(Path.of("host.html")); }

}
