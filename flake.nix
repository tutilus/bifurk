{
  description = "Bifurk : environnement de développement Android";

  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";
    flake-utils.url = "github:numtide/flake-utils";
  };

  outputs = { self, nixpkgs, flake-utils }:
    flake-utils.lib.eachSystem [ "x86_64-linux" "aarch64-linux" ] (system:
      let
        pkgs = import nixpkgs {
          inherit system;
          config = {
            allowUnfree = true;              # SDK Android (licence Google)
            android_sdk.accept_license = true;
          };
        };

        # SDK Android déclaré ici : pour ajouter un composant, modifier cette liste
        # puis `nix flake lock` (le store est en lecture seule, pas de sdkmanager).
        android = pkgs.androidenv.composeAndroidPackages {
          platformVersions = [ "35" ];
          buildToolsVersions = [ "35.0.0" ];
          includeEmulator = true;
          includeSystemImages = true;
          # Image AOSP sans services Google : plus légère et plus rapide à démarrer ;
          # Bifurk n'utilise pas Google Play Services.
          systemImageTypes = [ "default" ];
          abiVersions = [ (if system == "aarch64-linux" then "arm64-v8a" else "x86_64") ];
          includeNDK = false;
          includeSources = false;
        };

        sdkRoot = "${android.androidsdk}/libexec/android-sdk";
        jdk = pkgs.jdk17;
      in {
        devShells.default = pkgs.mkShell {
          packages = [ jdk android.androidsdk android.platform-tools pkgs.git pkgs.go-task ];

          JAVA_HOME = jdk.home;
          ANDROID_HOME = sdkRoot;
          ANDROID_SDK_ROOT = sdkRoot;
          # aapt2 du SDK Nix plutôt que celui téléchargé par AGP depuis Maven
          GRADLE_OPTS = "-Dorg.gradle.project.android.aapt2FromMavenOverride=${sdkRoot}/build-tools/35.0.0/aapt2";

          shellHook = ''
            for v in JAVA_HOME ANDROID_HOME ANDROID_SDK_ROOT; do
              if [ -z "''${!v}" ] || [ ! -d "''${!v}" ]; then
                echo "⚠️  $v absent ou invalide" >&2
              fi
            done
            echo "Bifurk dev shell — JDK $(java -version 2>&1 | head -1 | cut -d'"' -f2), SDK: $ANDROID_HOME"
            echo "Tâches disponibles : task"
          '';
        };
      });
}
