# Movie Night

Watch a video together. The host plays a local file and streams it to participants over WebRTC. The server only serves the web page and browser libraries, and passes connection messages.

This is a prototype, not ready for public use.

## Requirements

- Java 27 on the server
- Current Chrome or Edge for the host (WebCodecs, Media Source Extensions and WebRTC); a current browser with WebRTC for participants
- Node.js and npm, only if you need to fetch the browser library files

## Build

Build the server with `./build.sh`. There are no external Java dependencies. The project layout is:

    src/dev/kwer/movienight/MovieNight.java
    host.html      host page, served at / and /host.html
    guest.html     guest page, served at /join/<room-ID>
    ffmpeg/        ffmpeg.js, 814.ffmpeg.js, ffmpeg-core.js, ffmpeg-core.wasm (subtitles)
    mediabunny/    browser bundles for media inspection and progressive audio/video
    licenses/      third-party license texts

If the library folders are missing:

    npm install @ffmpeg/ffmpeg@0.12.15 @ffmpeg/core@0.12.10 \
      mediabunny@1.66.8 @mediabunny/ac3@1.66.8 @mediabunny/dts@1.66.8 \
      @mediabunny/truehd@1.66.8 @mediabunny/aac-encoder@1.66.8
    mkdir -p ffmpeg mediabunny
    cp node_modules/@ffmpeg/ffmpeg/dist/umd/*.js ffmpeg/
    cp node_modules/@ffmpeg/core/dist/umd/ffmpeg-core.* ffmpeg/
    cp node_modules/mediabunny/dist/bundles/mediabunny.min.cjs mediabunny/mediabunny.js
    cp node_modules/@mediabunny/ac3/dist/bundles/mediabunny-ac3.min.js mediabunny/mediabunny-ac3.js
    cp node_modules/@mediabunny/dts/dist/bundles/mediabunny-dts.min.js mediabunny/mediabunny-dts.js
    cp node_modules/@mediabunny/truehd/dist/bundles/mediabunny-truehd.min.js mediabunny/mediabunny-truehd.js
    cp node_modules/@mediabunny/aac-encoder/dist/bundles/mediabunny-aac-encoder.min.js mediabunny/mediabunny-aac-encoder.js

The codec workers are embedded in the Mediabunny browser bundles. If you add a Content Security Policy, allow the required blob workers and WebAssembly.

## Run

From the project folder, after building:

    ./run.sh

Then open http://localhost:8000 to host a movie night. The server generates a room ID and a private host secret when the host starts a movie. Only the room ID is included in the `/join/<room-ID>` invite link. The default port is 8000. To use another one, set `MOVIE_NIGHT_PORT` to an integer from 1 to 65535:

    MOVIE_NIGHT_PORT=9000 ./run.sh

## Limits

- `MOVIE_NIGHT_MAX_ROOM_COUNT` (default `100`) limits the total number of rooms. When the limit is reached, `POST /room` returns 503; cleaning up a room frees a slot.
- `MOVIE_NIGHT_MAX_GUEST_COUNT` (default `10`) limits the number of guests per room. Additional guests receive 503. Reconnecting with an existing guest ID does not consume an additional slot.

When running directly, set either variable to zero or a negative value to disable that limit. Values must be integers. The NixOS options accept only non-negative values. For example:

    MOVIE_NIGHT_MAX_ROOM_COUNT=50 MOVIE_NIGHT_MAX_GUEST_COUNT=4 ./run.sh

## Run with Nix

With flakes enabled, run it straight from the repository (replace the address):

    nix run git+https://example.com/you/movie-night.git

As a NixOS service, add the flake as an input:

    inputs.movie-night = {
      url = "git+https://example.com/you/movie-night.git";
      # Build with your system's nixpkgs (the name of your own nixpkgs input)
      inputs.nixpkgs.follows = "nixpkgs";
    };

`follows` avoids downloading a second set of dependencies, and updates then arrive with your system updates. Your nixpkgs release must provide `jdk27_headless`. Remove the line to use the versions locked by this repository instead.

Then add these to your system's modules. Adding the Movie Night module enables the service; there is no `enable` option:

    inputs.movie-night.nixosModules.default
    {
      services.movie-night.port = 9000;  # optional, default 8000
      services.movie-night.maxRoomCount = 50;   # optional, default 100; 0 = unlimited
      services.movie-night.maxGuestCount = 4;   # optional, default 10; 0 = unlimited
      services.caddy = {
        enable = true;
        virtualHosts."movies.example.com".extraConfig = "reverse_proxy localhost:9000";
      };
      networking.firewall.allowedTCPPorts = [ 80 443 ];
    }

The module passes these options through `MOVIE_NIGHT_PORT`, `MOVIE_NIGHT_MAX_ROOM_COUNT`, and `MOVIE_NIGHT_MAX_GUEST_COUNT`.

To pick a port with `nix run`, set `MOVIE_NIGHT_PORT`:

    MOVIE_NIGHT_PORT=9000 nix run git+https://example.com/you/movie-night.git

The service port stays closed to the outside unless you set `services.movie-night.openFirewall = true`.

## Updating media libraries

1. Look up the latest versions and their hashes (without npm, first run `nix shell nixpkgs#nodejs`):

       npm view @ffmpeg/ffmpeg version dist.integrity
       npm view @ffmpeg/core version dist.integrity

2. In `flake.nix`, set `ffmpegVersion` and `ffmpegHash` from the first result, and `coreVersion` and `coreHash` from the second. Use the whole `sha512-...` string.
3. Update the versions in the `npm install` command under Build.
4. Check the file names in `dist/umd`. The number in `814.ffmpeg.js` can change between releases. If it does, rename it in `flake.nix` and in the `allowed` list in `MovieNight.java`.

       npm pack @ffmpeg/ffmpeg
       tar -tzf ffmpeg-ffmpeg-*.tgz | grep dist/umd

5. For Mediabunny, look up each package's version and `dist.integrity`, then update `mediaVersion` and the hashes in `flake.nix`:

       npm view mediabunny version dist.integrity
       npm view @mediabunny/ac3 version dist.integrity
       npm view @mediabunny/dts version dist.integrity
       npm view @mediabunny/truehd version dist.integrity
       npm view @mediabunny/aac-encoder version dist.integrity

6. Update the versions and bundle filenames under Build, in `flake.nix`, and in the `allowed` list in `MovieNight.java`.
7. Run `nix build`, then test subtitle extraction and progressive audio/video in the browser.

## Deploy

1. Copy the project to your server and run it as a service (for example with systemd), with the project folder as the working directory.
2. Put it behind a reverse proxy that provides HTTPS so the host secret and guest IDs are not exposed in transit. With Caddy:

       movies.example.com {
           reverse_proxy localhost:8000
       }

   If you use nginx, turn off `proxy_buffering` for `/events`.
3. Block direct access to the server port with a firewall.
4. Set up a TURN server (such as coturn) and add it to `config` in both `host.html` and `guest.html`. Without it, some participants cannot connect. TURN traffic uses your bandwidth.
5. If you add a Content Security Policy, permit the Mediabunny blob workers and WebAssembly, or host the optional worker files and configure their worker URLs.

Run a single instance: rooms are kept in memory and are lost on restart.

## Use

**Host**

1. Open the site and choose a video. Audio and embedded subtitle streams are found automatically.
2. Optionally use the Subtitles drop-down to select an embedded track or choose "Custom file" to pick a `.vtt` or `.srt` file. Each custom file is added below "Custom file" and remains available for selection. Choose "None" to turn subtitles off. Use "Delay (seconds)" to show subtitles earlier (negative seconds) or later (positive seconds); the setting applies to the host and all guests. Ctrl+Shift+Left Arrow and Ctrl+Shift+Right Arrow decrease and increase the delay by 100 ms, respectively.
3. Optionally set "Audio transcoding" to "On" to force stereo AAC conversion or "Off" to attempt direct audio streaming without compatibility checks. "Auto" is the default and transcodes only when needed.
4. Click "Start movie night". `POST /room` returns a room ID and a private host secret; share only the invite link containing the room ID.
5. Control playback with the video controls. Press play once the initial buffer is ready; conversion continues in the background. Keep the page open.
6. Audio and subtitle controls remain available during playback. Changing the audio stream, or changing the transcoding mode in a way that alters the effective conversion, restarts conversion near the current position and replaces the WebRTC tracks. Mode changes that preserve the current copy/transcode decision only update the saved setting. Subtitle selections and delay changes apply immediately; selecting an embedded track runs extraction on demand if it has not run already.

**Participants**

Open the invite link and click "Join movie" to reveal the player and connect. Participants get the usual mute and fullscreen controls. Pause events are ignored by immediately resuming playback.

## How it works

1. The host page captures the playing video with `captureStream()`. Progressive sources are played through Media Source Extensions before capture.
2. Starting a movie calls `POST /room`, which returns a room ID and a private host secret. Room IDs contain 16 random lowercase Base36 symbols (`0–9`, `a–z`), and host secrets contain 20 Base64-URL characters. The server generates both with `ThreadLocalRandom`, not a cryptographically secure random generator (see **Security assumptions**). Join links and signaling room IDs are case-insensitive and normalized to lowercase.
3. The host opens `/events?room=<room-ID>&secret=<secret>`. Each guest generates its own 120-bit Base64-URL guest ID with the browser's `crypto.getRandomValues()` and opens `/events?room=<room-ID>&guest=<guest-ID>`. The guest ID is an ephemeral bearer credential. Both roles receive server messages over Server-Sent Events and send messages by POST (`/send`).
4. The host and each participant exchange a WebRTC offer, answer and ICE candidates through these. Session descriptions use the `rtc` message type, with the complete `RTCSessionDescription` JSON object (including its `type` and `sdp` members) as `<data>`; ICE candidates use `ice`. Since the server does not inspect the nested description type, `rtc` is accepted in both directions. Signaling POST bodies use `<type>[|<data>]`, where `<data>` is JSON when present and is opaque to the server. Events sent to the host use `<guest-ID>|<type>[|<data>]`; the server prepends the authenticated guest ID rather than trusting one supplied by the guest. Events sent to guests use `<type>[|<data>]`. Host sends authenticate with a `secret=<secret>` query parameter. Guest sends rely only on possession of the guest ID. Guests do not receive the host secret, and the server routes their messages to the room's host. A public Google STUN server helps them find each other.
5. Picture and sound go over a WebRTC media connection, and subtitle text over a data channel.
6. Embedded subtitles are extracted in the host's browser with `ffmpeg.wasm`, either before startup or when selected during playback. Mediabunny inspects the audio and video tracks and incrementally writes fragmented MP4 for playback. In Auto mode, compatible tracks are copied where MSE supports them, while explicitly selected or incompatible audio is transcoded to stereo AAC. On mode always transcodes audio; Off mode attempts to copy it without compatibility-based transcoding. MSE plays the chunks while conversion continues, preserving audio/video synchronization. The original file is not uploaded to the server.
7. Seeks inside buffered ranges are immediate. A seek outside them cancels the current conversion and restarts about two minutes before the target, snapped to a nearby keyframe when possible. Sparse keyframes may require transcoding from the exact trim point. Repeated backward seeks inside that two-minute window wait for the active conversion instead of restarting it again. MSE timestamp offsets preserve the original timeline, WebRTC tracks are replaced without dropping participants, and the prior play/pause state is preserved. Audio changes use this same restart path at the current position; subtitle changes only replace the text track and its data-channel updates.

### Media flow and the two codec stages

The original movie file is never uploaded to the Java server. There are two separate media pipelines. One uses Mediabunny and **Media Source Extensions (MSE)** to prepare and play the file on the host; the other uses **Web Real-Time Communication (WebRTC)** to carry the captured playback to each guest.

    Local file
      → Mediabunny inspection and conversion
      → fragmented media chunks
      → MSE
      → host video element
      → captureStream()
      → one WebRTC connection per guest
      → guest video element

1. **Inspect and prepare the local file.** Mediabunny reads the file in the host browser and reports its tracks, codecs, and duration. A container holds the streams, while a codec specifies how their audio or video samples are compressed. The Moving Picture Experts Group (MPEG) defines the MPEG-4 Part 14 (MP4) container format; Matroska (MKV) is another example. The host selects the desired tracks, which Mediabunny either copies or transcodes according to the host browser's capabilities and the selected settings. The result is written incrementally as fragmented MP4 (fMP4).
2. **Play and capture on the host.** MSE feeds the fMP4 chunks to the host's video element, whose browser pipeline decodes them for display. Conversion continues in the background while the host watches. `captureStream()` taps the playing media and exposes it as tracks that can be added to WebRTC peer connections. The host's playback therefore drives what the guests receive.
3. **Create and join a room.** `POST /room` returns a room identifier (ID) and a private host secret. The host and guests receive coordination messages through **Server-Sent Events (SSE)** and send them with HyperText Transfer Protocol (HTTP) POST requests. When a guest joins, the server notifies the host and relays subsequent signaling messages. It does not relay the movie itself.
4. **Negotiate each WebRTC connection.** The host sends an offer and the guest returns an answer. Their **Session Description Protocol (SDP)** describes media directions, codecs, the data channel, and transport and security parameters. **Interactive Connectivity Establishment (ICE)** uses network candidates exchanged by the browsers to find a usable route through **Network Address Translation (NAT)**. **Session Traversal Utilities for NAT (STUN)** helps discover externally visible addresses; a separately configured **Traversal Using Relays around NAT (TURN)** server can relay traffic when direct connectivity fails. `rtc` and ICE messages pass through the Java server, but media does not.
5. **Play media and subtitles on the guest.** The guest assigns the incoming WebRTC `MediaStream` to its video element. It does not need the original file, Mediabunny, or MSE. Media is encrypted with **Secure Real-time Transport Protocol (SRTP)**, with **Datagram Transport Layer Security (DTLS)** securing the connection. FFmpeg running in **WebAssembly (Wasm)** can extract embedded subtitles on the host as **Web Video Text Tracks (WebVTT or VTT)**; the current subtitle text travels separately over a WebRTC data channel, commonly using **Stream Control Transmission Protocol (SCTP)**. The host's subtitle-delay setting shifts VTT cue timestamps before they are displayed or broadcast.
6. **Distinguish the two codec stages.** Encoding turns raw frames or samples into compressed media, decoding reverses that operation, and transcoding converts compressed media into another compressed representation. Mediabunny may transcode during the first stage so the host can play the file. After the host browser decodes media for display, `captureStream()` supplies media tracks and the browser may encode the captured frames or samples again for WebRTC. This second encode is possible, not guaranteed, and is not another explicit Mediabunny conversion; the existing fMP4 packets are not simply forwarded.

Guests do not report playback preferences to Mediabunny, and the host's preprocessing is shared by all guests. Guests do, however, report their WebRTC capabilities in SDP answers. The browser stacks use those capabilities automatically during offer/answer negotiation, even though the application passes SDP through without inspecting it. Each guest connection can therefore negotiate independently, and playback can still fail if no mutually supported configuration exists. Seeks and audio-track changes restart host conversion as needed and replace the outgoing WebRTC tracks without requiring guests to process the original file.

## Limitations

- The host encodes and uploads for each participant, so keep rooms small (about 4), regardless of the configured guest limit.
- The host's browser must support MSE and WebCodecs, with a usable video decoder/encoder when a track cannot be copied.
- MSE keeps a moving buffer with roughly two minutes of pre-roll and pauses conversion when it is full. Complete old fragments are evicted. Seeks outside the retained ranges or beyond the active two-minute restart window restart conversion and wait for it to reach the target.
- Playback can stall if conversion is slower than playback or is catching up after a seek or audio change.
- Video is copied when possible, but an incompatible video codec may require a full video transcode.
- Audio transcoding Off can produce a stream that the host or participants cannot decode.
- Only text subtitles are supported, and everyone sees the same ones.
- To change the movie, the host reloads the page and starts a new room, which creates a new invite link.

## Security assumptions

This prototype assumes low-stakes sessions, trusted participants, and no determined attackers.

- Server-generated room IDs and host secrets use `ThreadLocalRandom`, not a cryptographically secure random generator. Their encoded lengths are not cryptographic security guarantees.
- Guest IDs are generated with the browser's cryptographic `crypto.getRandomValues()`, but possession alone authenticates a guest. Anyone who obtains an ID can send messages as that guest and open a replacement `/events` connection. Guest IDs and the host secret appear in URL query strings and may be recorded in logs.
- Anyone with the invite link can join. Guest→host `/send` requests have no credential beyond the guest ID; host→guest requests require the host secret. Use HTTPS and protect access to logs.
- Do not use this prototype for sensitive content or hostile/public deployments.

## Legal

Share only content you have the right to share. The FFmpeg core is GPL-licensed. Mediabunny is MPL-2.0-licensed, and its codec extensions include LGPL-licensed FFmpeg components; check your obligations before distributing them. License texts are included under `licenses/`.
