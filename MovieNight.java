import com.sun.net.httpserver.*;
import java.util.concurrent.*;

// Run with: java MovieNight.java [--port 9000]   (index.html must be in the same folder)
record Client(String id, boolean host, BlockingQueue<String> inbox) {}

final Map<String, Map<String, Client>> rooms = new HashMap<>();

void main(String[] args) throws IOException {
    int port = parsePort(args);
    var server = HttpServer.create(new InetSocketAddress(port), 0);
    server.createContext("/", this::page);
    server.createContext("/events", this::events);
    server.createContext("/send", this::send);
    server.createContext("/ffmpeg/", this::library);
    server.createContext("/mediabunny/", this::library);
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.start();
    IO.println("Open http://localhost:" + port);
}

int parsePort(String[] args) {
    if (args.length == 0) return 8000;
    if (args.length == 2 && args[0].equals("--port") && args[1].matches("\\d{1,5}")) {
        int port = Integer.parseInt(args[1]);
        if (port >= 1 && port <= 65535) return port;
    }
    System.err.println("Usage: movie-night [--port 1-65535]");
    System.exit(2);
    return 0;  // not reached
}

void page(HttpExchange ex) throws IOException {
    try (ex) {
        byte[] body = Files.readAllBytes(Path.of("index.html"));
        ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        ex.sendResponseHeaders(200, body.length);
        ex.getResponseBody().write(body);
    }
}

// Serves the vendored browser libraries from their respective folders
void library(HttpExchange ex) throws IOException {
    try (ex) {
        var path = ex.getRequestURI().getPath();
        var folder = path.startsWith("/mediabunny/") ? "mediabunny" : "ffmpeg";
        var name = path.substring(folder.length() + 2);
        var allowed = folder.equals("mediabunny")
            ? List.of("mediabunny.js", "mediabunny-ac3.js", "mediabunny-dts.js",
                "mediabunny-truehd.js", "mediabunny-aac-encoder.js")
            : List.of("ffmpeg.js", "814.ffmpeg.js", "ffmpeg-core.js", "ffmpeg-core.wasm");
        var file = Path.of(folder, name);
        if (!allowed.contains(name) || !Files.exists(file)) {
            ex.sendResponseHeaders(404, -1);
            return;
        }
        ex.getResponseHeaders().set("Content-Type", name.endsWith(".wasm") ? "application/wasm" : "text/javascript");
        ex.getResponseHeaders().set("Cache-Control", "max-age=86400");
        ex.sendResponseHeaders(200, Files.size(file));
        Files.copy(file, ex.getResponseBody());
    }
}

Map<String, String> query(HttpExchange ex) {
    var result = new HashMap<String, String>();
    var raw = Objects.requireNonNullElse(ex.getRequestURI().getQuery(), "");
    for (var pair : raw.split("&")) {
        var kv = pair.split("=", 2);
        if (kv.length == 2 && kv[1].matches("\\w{1,40}")) result.put(kv[0], kv[1]);
    }
    return result;
}

// One long-lived Server-Sent Events stream per browser
void events(HttpExchange ex) throws IOException {
    var q = query(ex);
    String roomId = q.get("room"), id = q.get("id");
    var me = new Client(id, "host".equals(q.get("role")), new LinkedBlockingQueue<>());
    try (ex) {
        if (roomId == null || id == null || !join(roomId, me)) {
            ex.sendResponseHeaders(409, -1);
            return;
        }
        ex.getResponseHeaders().set("Content-Type", "text/event-stream");
        ex.getResponseHeaders().set("Cache-Control", "no-cache");
        ex.sendResponseHeaders(200, 0);
        var out = ex.getResponseBody();
        while (true) {
            var msg = me.inbox().poll(5, TimeUnit.SECONDS);
            var chunk = msg == null ? ": ping\n\n" : "data: " + msg + "\n\n";
            out.write(chunk.getBytes("UTF-8"));
            out.flush();
        }
    } catch (IOException | InterruptedException e) {
        // the browser disconnected
    } finally {
        if (roomId != null && id != null) leave(roomId, me);
    }
}

synchronized boolean join(String roomId, Client me) {
    var room = rooms.computeIfAbsent(roomId, _ -> new HashMap<>());
    if (me.host() && room.values().stream().anyMatch(c -> c.host() && !c.id().equals(me.id())))
        return false;
    room.put(me.id(), me);
    for (var other : room.values()) {
        if (me.host() && !other.host()) deliver(me, other.id(), "{\"type\":\"join\"}");
        if (!me.host() && other.host()) deliver(other, me.id(), "{\"type\":\"join\"}");
    }
    return true;
}

synchronized void leave(String roomId, Client me) {
    var room = rooms.get(roomId);
    if (room == null || !room.remove(me.id(), me)) return;
    for (var other : room.values())
        if (other.host() != me.host()) deliver(other, me.id(), "{\"type\":\"leave\"}");
    if (room.isEmpty()) rooms.remove(roomId);
}

void deliver(Client to, String from, String json) {
    to.inbox().add("{\"from\":\"" + from + "\",\"msg\":" + json + "}");
}

// Relays offers, answers and ICE candidates
void send(HttpExchange ex) throws IOException {
    try (ex) {
        var q = query(ex);
        var body = new String(ex.getRequestBody().readNBytes(65536), "UTF-8").replaceAll("[\r\n]", "");
        synchronized (this) {
            var room = rooms.getOrDefault(q.get("room"), Map.of());
            var to = room.get(q.get("to"));
            if (to != null && room.containsKey(q.get("from"))) deliver(to, q.get("from"), body);
        }
        ex.sendResponseHeaders(204, -1);
    }
}