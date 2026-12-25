# CRP-Optimizer Android (`crp-optimizer-android`)

Kotlin / Jetpack Compose Android app that configures **Cartier RP (Minecraft Java 26.3, Fabric Loader 0.20.1)** safely on Android devices using **MJ Launcher**, **PojavLauncher**, or **ZalithLauncher**.

## Download

Get the latest signed APK and checksum from [Releases](https://github.com/VgamerV3/crp-optimizer-android/releases/latest):

- `CRP-Optimizer-android.apk`
- `CRP-Optimizer-android.apk.sha256`

## Key Features

- **Storage Access Framework (SAF) Workflow**: pick your launcher folder directly without needing root access.
- **Bundled Clean-Room Engine**: ships `crpoptimizerengine-1.0.2+mc26.3.jar` (zero Cartier RP resource pack assets) verified by `EngineJarVerifier` (SHA-256 check + archive inspection) before writing anything to `<mc>/mods/`.
- **Automatic Legacy Replacement**: backs up and removes older `crppackoptimizer-*.jar` and `crpengine-*.jar` files when installing `crpoptimizerengine`.
- **Renderer Selection**: choose the renderer that works best for your GPU (`Holy GL4ES`, `MobileGlues`, or `Zink`).
- **Mobile Low-RAM Profile**: writes `config/crpoptimizerengine.json` (`mobileLowRamMode: true`, `4096x4096` atlas limit, `1` worker), tuned `config/sodium-options.json`, `options.txt` (preserving keybinds and language), and `servers.dat` (`play.cartier-rp.com`).
- **LMK-Proof JVM Memory Tuning**: computes `-Xms`, `-Xmx`, `SoftMaxHeapSize`, and direct memory caps from detected RAM to reduce Android Low Memory Killer crashes.
- **SHA-256 Backup and 1-Tap Rollback**: backs up every modified or removed file before changing anything; rollback verifies checksums and fails loudly if any backup is corrupted.

## Supported Launchers

1. **MJ Launcher**
2. **PojavLauncher**
3. **ZalithLauncher**

### Quick Steps for Players

1. Install MJ Launcher (or PojavLauncher / ZalithLauncher) and launch a **Fabric 26.3 (loader 0.20.1)** profile once, then close the game.
2. Open **CRP-Optimizer Android**, select the launcher folder via SAF, pick your renderer, and tap **Optimizeaza si Injecteaza**.
3. Start the **Cartier RP 26.3 (Optimisat)** profile and connect to `play.cartier-rp.com`.

## Requirements

- Android 8.0+ (`minSdk = 26`, `targetSdk = 35`)
- JDK 17 for building Gradle

## Build and Test

```bash
./gradlew test assembleRelease
```

Release signing reads credentials from `~/.config/crp/crp-optimizer-android/signing.properties` or environment variables (`CRP_KEYSTORE_PATH`, `CRP_KEYSTORE_PASS`, `CRP_KEY_ALIAS`, `CRP_KEY_PASS`).

Output APK: `app/build/outputs/apk/release/app-release.apk` (packaged to `dist/CRP-Optimizer-android.apk` with `.sha256`).

## Related Repositories

- Clean-Room Fabric Mod: [VgamerV3/crpoptimizerengine](https://github.com/VgamerV3/crpoptimizerengine)
- Desktop Optimizer (Windows and Linux): [VgamerV3/CRP-Optimizer](https://github.com/VgamerV3/CRP-Optimizer)
- Website and Downloads: [VgamerV3/cartierrpwebsite](https://github.com/VgamerV3/cartierrpwebsite)

## License

All Rights Reserved. Cartier RP (`https://cartier-rp.com`).
