{
  description = "Movie Night: watch videos together";

  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";

  outputs = { self, nixpkgs }:
    let
      # ffmpeg.wasm packages; see "Updating ffmpeg.wasm" in README.md
      ffmpegVersion = "0.12.15";
      ffmpegHash = "sha512-1C8Obr4GsN3xw+/1Ww6PFM84wSQAGsdoTuTWPOj2OizsRDLT4CXTaVjPhkw6ARyDus1B9X/L2LiXHqYYsGnRFw==";
      coreVersion = "0.12.10";
      coreHash = "sha512-dzNplnn2Nxle2c2i2rrDhqcB19q9cglCkWnoMTDN9Q9l3PvdjZWd1HfSPjCNWc/p8Q3CT+Es9fWOR0UhAeYQZA==";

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
        in {
          default = pkgs.stdenv.mkDerivation {
            pname = "movie-night";
            version = "0.1.0";
            src = self;
            nativeBuildInputs = [ pkgs.jdk25_headless pkgs.makeWrapper ];

            buildPhase = ''
              javac -d classes MovieNight.java
            '';

            installPhase = ''
              app=$out/share/movie-night
              mkdir -p $app/ffmpeg
              cp -r classes index.html $app/
              tar -xzf ${ffmpeg} -C $app/ffmpeg --strip-components=3 \
                package/dist/umd/ffmpeg.js package/dist/umd/814.ffmpeg.js
              tar -xzf ${core} -C $app/ffmpeg --strip-components=3 \
                package/dist/umd/ffmpeg-core.js package/dist/umd/ffmpeg-core.wasm
              makeWrapper ${pkgs.jdk25_headless}/bin/java $out/bin/movie-night \
                --chdir $app --add-flags "-cp $app/classes MovieNight"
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
            openFirewall = lib.mkEnableOption "access to the server port";
          };

          config = {
            systemd.services.movie-night = {
              description = "Movie Night";
              wantedBy = [ "multi-user.target" ];
              after = [ "network.target" ];
              serviceConfig = {
                ExecStart = "${lib.getExe self.packages.${pkgs.stdenv.hostPlatform.system}.default} --port ${toString cfg.port}";
                DynamicUser = true;
                Restart = "on-failure";
              };
            };
            networking.firewall.allowedTCPPorts = lib.mkIf cfg.openFirewall [ cfg.port ];
          };
        };
    };
}