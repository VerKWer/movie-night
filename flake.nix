{
  description = "Movie Night: watch videos together";

  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";

  outputs = { self, nixpkgs }:
    let
      # ffmpeg.wasm subtitle packages; see "Updating media libraries" in README.md
      ffmpegVersion = "0.12.15";
      ffmpegHash = "sha512-1C8Obr4GsN3xw+/1Ww6PFM84wSQAGsdoTuTWPOj2OizsRDLT4CXTaVjPhkw6ARyDus1B9X/L2LiXHqYYsGnRFw==";
      coreVersion = "0.12.10";
      coreHash = "sha512-dzNplnn2Nxle2c2i2rrDhqcB19q9cglCkWnoMTDN9Q9l3PvdjZWd1HfSPjCNWc/p8Q3CT+Es9fWOR0UhAeYQZA==";

      # Mediabunny browser bundles and codec extensions
      mediaVersion = "1.66.8";
      mediabunnyHash = "sha512-/1FZuI/nWLOxvDSNTyTh5dYaVenQvAzfBm3c+jkVCiaPeuR1rSoEKS5plM8l8cJxp2TLD3BhNNtYVp4lHkh4Og==";
      ac3Hash = "sha512-CCQPIRmLTiWP0/uNpc4N69o65bsYPm6XKDSZD7gh9sUBCEg6QyEBPWQQatv8QELILvYujeV1uM8xawqSnc6CDQ==";
      dtsHash = "sha512-Yu0MnOX4z+oQYx1ZRwpNBUMcwKIGuJJhnW+GIbmNLcDhMYNg3rxZU45/I4zd3m5zwU1VYhiVjKa9T0Wg5aRBZg==";
      truehdHash = "sha512-ov/Q0vtKMhGtIgZskGvdCYVmjZwsnt63zbixoWUufMjl1EX9GvQkxxiRbU9VOABPj0apVzAWH8pR8RusVEWQEQ==";
      aacEncoderHash = "sha512-5hmiSA0KRHbQh8K+xvVBIjzfLQUckiNPpv8Kw9DQ7tbj0xZlTHsx9VMblF11afxnHjcsYdIHQRh+MV5djPbFCA==";

      systems = [ "x86_64-linux" "aarch64-linux" ];
      forAll = f: nixpkgs.lib.genAttrs systems (s: f nixpkgs.legacyPackages.${s});
    in {
      packages = forAll (pkgs:
        let
          ffmpeg = pkgs.fetchurl {
            url = "https://registry.npmjs.org/@ffmpeg/ffmpeg/-/ffmpeg-${ffmpegVersion}.tgz";
            hash = ffmpegHash;
          };
          core = pkgs.fetchurl {
            url = "https://registry.npmjs.org/@ffmpeg/core/-/core-${coreVersion}.tgz";
            hash = coreHash;
          };
          mediabunny = pkgs.fetchurl {
            url = "https://registry.npmjs.org/mediabunny/-/mediabunny-${mediaVersion}.tgz";
            hash = mediabunnyHash;
          };
          ac3 = pkgs.fetchurl {
            url = "https://registry.npmjs.org/@mediabunny/ac3/-/ac3-${mediaVersion}.tgz";
            hash = ac3Hash;
          };
          dts = pkgs.fetchurl {
            url = "https://registry.npmjs.org/@mediabunny/dts/-/dts-${mediaVersion}.tgz";
            hash = dtsHash;
          };
          truehd = pkgs.fetchurl {
            url = "https://registry.npmjs.org/@mediabunny/truehd/-/truehd-${mediaVersion}.tgz";
            hash = truehdHash;
          };
          aacEncoder = pkgs.fetchurl {
            url = "https://registry.npmjs.org/@mediabunny/aac-encoder/-/aac-encoder-${mediaVersion}.tgz";
            hash = aacEncoderHash;
          };
        in {
          default = pkgs.stdenv.mkDerivation {
            pname = "movie-night";
            version = "0.1.0";
            src = self;
            nativeBuildInputs = [ pkgs.jdk27_headless pkgs.makeWrapper ];

            buildPhase = ''
              bash build.sh
            '';

            installPhase = ''
              app=$out/share/movie-night
              mkdir -p $app/ffmpeg $app/mediabunny
              cp -r classes host.html guest.html run.sh $app/
              cp -r licenses $app/
              tar -xzf ${ffmpeg} -C $app/ffmpeg --strip-components=3 \
                package/dist/umd/ffmpeg.js package/dist/umd/814.ffmpeg.js
              tar -xzf ${core} -C $app/ffmpeg --strip-components=3 \
                package/dist/umd/ffmpeg-core.js package/dist/umd/ffmpeg-core.wasm
              tar -xzf ${mediabunny} -C $app/mediabunny --strip-components=3 \
                package/dist/bundles/mediabunny.min.cjs
              mv $app/mediabunny/mediabunny.min.cjs $app/mediabunny/mediabunny.js
              tar -xzf ${ac3} -C $app/mediabunny --strip-components=3 \
                package/dist/bundles/mediabunny-ac3.min.js
              tar -xzf ${dts} -C $app/mediabunny --strip-components=3 \
                package/dist/bundles/mediabunny-dts.min.js
              tar -xzf ${truehd} -C $app/mediabunny --strip-components=3 \
                package/dist/bundles/mediabunny-truehd.min.js
              tar -xzf ${aacEncoder} -C $app/mediabunny --strip-components=3 \
                package/dist/bundles/mediabunny-aac-encoder.min.js
              mv $app/mediabunny/mediabunny-ac3.min.js $app/mediabunny/mediabunny-ac3.js
              mv $app/mediabunny/mediabunny-dts.min.js $app/mediabunny/mediabunny-dts.js
              mv $app/mediabunny/mediabunny-truehd.min.js $app/mediabunny/mediabunny-truehd.js
              mv $app/mediabunny/mediabunny-aac-encoder.min.js $app/mediabunny/mediabunny-aac-encoder.js
              makeWrapper ${pkgs.bash}/bin/bash $out/bin/movie-night \
                --chdir $app \
                --add-flags "$app/run.sh" \
                --set JAVA ${pkgs.jdk27_headless}/bin/java
            '';

            meta.mainProgram = "movie-night";
          };
        });

      nixosModules.default = { config, lib, pkgs, ... }:
        let cfg = config.services.movie-night;
        in {
          options.services.movie-night = {
            port = lib.mkOption {
              type = lib.types.port;
              default = 8000;
              description = "Port the server listens on.";
            };
            maxRoomCount = lib.mkOption {
              type = lib.types.ints.unsigned;
              default = 100;
              description = "Maximum number of rooms; 0 means unlimited.";
            };
            maxGuestCount = lib.mkOption {
              type = lib.types.ints.unsigned;
              default = 10;
              description = "Maximum number of guests per room; 0 means unlimited.";
            };
            openFirewall = lib.mkEnableOption "access to the server port";
          };

          config = {
            systemd.services.movie-night = {
              description = "Movie Night";
              wantedBy = [ "multi-user.target" ];
              after = [ "network.target" ];
              environment = {
                MOVIE_NIGHT_PORT = toString cfg.port;
                MOVIE_NIGHT_MAX_ROOM_COUNT = toString cfg.maxRoomCount;
                MOVIE_NIGHT_MAX_GUEST_COUNT = toString cfg.maxGuestCount;
              };
              serviceConfig = {
                ExecStart = "${lib.getExe self.packages.${pkgs.stdenv.hostPlatform.system}.default}";
                DynamicUser = true;
                Restart = "on-failure";
              };
            };
            networking.firewall.allowedTCPPorts = lib.mkIf cfg.openFirewall [ cfg.port ];
          };
        };
    };
}
