# Movie Night

Watch a video together. The host plays a local file and streams it to participants over WebRTC. The server only serves the web page and passes connection messages.

This is a prototype, not ready for public use.

## Requirements

- Java 25 on the server
- Chrome or Edge for the host; a current browser with WebRTC for participants
- Node.js and npm, only if you need to fetch the `ffmpeg` files

## Build

There is no build step and no Java dependency. The project layout is:

    MovieNight.java
    index.html
    ffmpeg/        ffmpeg.js, 814.ffmpeg.js, ffmpeg-core.js, ffmpeg-core.wasm

If the `ffmpeg` folder is missing:

    npm install @ffmpeg/ffmpeg@0.12.15 @ffmpeg/core@0.12.10
    mkdir ffmpeg
    cp node_modules/@ffmpeg/ffmpeg/dist/umd/*.js ffmpeg/
    cp node_modules/@ffmpeg/core/dist/umd/ffmpeg-core.* ffmpeg/

## Run

From the project folder:

    java MovieNight.java

Then open http://localhost:8000. The default port is 8000. To use another one:

    java MovieNight.java --port 9000

## Run with Nix

With flakes enabled, run it straight from the repository (replace the address):

    nix run git+https://example.com/you/movie-night.git

As a NixOS service, add the flake as an input:

    inputs.movie-night = {
      url = "git+https://example.com/you/movie-night.git";
      # Build with your system's nixpkgs (the name of your own nixpkgs input)
      inputs.nixpkgs.follows = "nixpkgs";
    };

`follows` avoids downloading a second set of dependencies, and updates then arrive with your system updates. Your nixpkgs release must provide `jdk25_headless`. Remove the line to use the versions locked by this repository instead.

Then add these to your system's modules. Adding the Movie Night module enables the service; there is no `enable` option:

    inputs.movie-night.nixosModules.default
    {
      services.movie-night.port = 9000;  # optional, default 8000
      services.caddy = {
        enable = true;
        virtualHosts."movies.example.com".extraConfig = "reverse_proxy localhost:9000";
      };
      networking.firewall.allowedTCPPorts = [ 80 443 ];
    }

To pick a port with `nix run`, put it after `--`:

    nix run git+https://example.com/you/movie-night.git -- --port 9000

The service port stays closed to the outside unless you set `services.movie-night.openFirewall = true`.

## Updating ffmpeg.wasm

1. Look up the latest versions and their hashes (without npm, first run `nix shell nixpkgs#nodejs`):

       npm view @ffmpeg/ffmpeg version dist.integrity
       npm view @ffmpeg/core version dist.integrity

2. In `flake.nix`, set `ffmpegVersion` and `ffmpegHash` from the first result, and `coreVersion` and `coreHash` from the second. Use the whole `sha512-...` string.
3. Update the versions in the `npm install` command under Build.
4. Check the file names in `dist/umd`. The number in `814.ffmpeg.js` can change between releases. If it does, rename it in `flake.nix` and in the `allowed` list in `MovieNight.java`.

       npm pack @ffmpeg/ffmpeg
       tar -tzf ffmpeg-ffmpeg-*.tgz | grep dist/umd

5. Run `nix build`, then test subtitle extraction and audio transcoding in the browser.

## Deploy

1. Copy the project to your server and run it as a service (for example with systemd), with the project folder as the working directory.
2. Put it behind a reverse proxy that provides HTTPS. With Caddy:

       movies.example.com {
           reverse_proxy localhost:8000
       }

   If you use nginx, turn off `proxy_buffering` for `/events`.
3. Block direct access to the server port with a firewall.
4. Set up a TURN server (such as coturn) and add it to `config` in `index.html`. Without it, some participants cannot connect. TURN traffic uses your bandwidth.

Run a single instance: rooms are kept in memory and are lost on restart.

## Use

**Host**

1. Open the site and choose a video.
2. Optionally choose a `.vtt` or `.srt` file, or click "Find subtitles and audio streams" and pick embedded tracks.
3. Optionally check "Force audio transcoding" to test the compatibility path or work around a browser codec issue.
4. Click "Start movie night" and share the invite link.
5. Control playback with the video controls. Keep the page open.

**Participants**

Open the invite link and click "Join movie".

## How it works

1. The host page captures the playing video with `captureStream()`. When needed, a synchronized external audio track is combined with the video track.
2. Each browser receives server messages over Server-Sent Events (`/events`) and sends messages by POST (`/send`).
3. The host and each participant exchange a WebRTC offer, answer and ICE candidates through these. A public Google STUN server helps them find each other.
4. Picture and sound go over a WebRTC media connection, and subtitle text over a data channel.
5. Embedded subtitles are extracted in the host's browser with `ffmpeg.wasm`. Audio codecs other than AAC, MP3, Opus, Vorbis and FLAC are transcoded to stereo AAC and played as a separate, synchronized source. Explicitly selected audio tracks are also externalized so the browser plays the requested track. The video is not uploaded to the server.

## Limitations

- The host encodes and uploads for each participant, so keep rooms small (about 4).
- The host's browser must be able to play the video track, even when its original audio is incompatible.
- Audio transcoding buffers the extracted audio in browser memory, so very large files may exhaust the tab's memory.
- Only text subtitles are supported, and everyone sees the same ones.
- No authentication: anyone with the link can join, and a participant could forge signaling messages as the host.
- If the movie ends and is restarted, participants may need to reload.
- To change the movie, the host reloads the page, which creates a new invite link.

## Legal

Share only content you have the right to share. The FFmpeg core is GPL-licensed; check your obligations before distributing it.