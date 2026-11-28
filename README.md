<p align="center"><img src="branding/nex-logo.svg" width="120" alt="NEX logo"></p>

# NEX — Nekomo Extension Exchange

NEX is an open-source Android, Android TV and Google TV app from the Nekomo community. It manages the **repositories, extensions, plugins, sources and APIs** that other apps use. NEX is not a streaming or media app. It does not host or play anything, and it ships with **no third-party repositories**.

## Supported apps

Each app has its own adapter under `app/src/main/java/net/nekomo/nex/integrations/`. NEX only does what each app actually allows.

| App | Repository format | What NEX does |
| --- | --- | --- |
| **Nekomo** (`app.nekomo`, `.tv`, `.beta`, `.debug`) | `nekomoRepository` manifest (`repo/index.json`), plus the CloudStream / Zangetsu / Mihon / Aniyomi formats Nekomo reads | Detects all six packages. Browses and validates manifests and their linked repos, and imports manifest APIs. Checks and installs Nekomo app updates from `apks/latest.json` with SHA-256 verification. Repos are handed over with a `nekomo-repo://add?url=` link (Nekomo 2.8.1+), which opens Nekomo's own confirmation dialog; older versions get the URL copied. |
| **Mihon** | `index.min.json` | Detects installed extensions (`tachiyomi.extension` feature) and checks library compatibility. Installs, updates and uninstalls APKs through the system installer. Adds repos to Mihon with `tachiyomi://add-repo`. |
| **Aniyomi** | `index.min.json` (anime) | Same as Mihon, using the `tachiyomi.animeextension` feature and `aniyomi://add-repo`. |
| **CloudStream** | `repo.json` + plugin lists | Browses plugins and tracks versions. Hands the repo to CloudStream with `cloudstreamrepo://`. `.cs3` plugins live in CloudStream's private storage, so NEX can't install them itself. |
| **Zangetsu** (`com.spyou.watch_app`) | `index.json` (JS sources) | Browses and validates sources. Hands the repo over by copy or share, because Zangetsu has no add-repo link. |

### Known limitations
- Mihon's protobuf `index.pb` isn't parsed yet. Use the repo's `index.min.json`.
- CloudStream, Nekomo and Zangetsu keep plugins in app-private storage. NEX shows versions and updates for them, but you install from inside each app.
- Android always asks you to confirm installs and uninstalls. NEX never installs silently.

## Features
- **Developer warning**: NEX is built for developers; a reminder shows on every launch unless you turn it off in Settings.
- **Built-in updater**: checks NEX's own releases and installs updates with SHA-256 and package verification (release builds).
- **Open in Nekomo**: send any repository, CloudStream plugin, Zangetsu source or built-in metadata API to Nekomo 2.9.2+ (Nekomo asks you to confirm).
- **Private by default**: screenshots and screen recording are blocked inside NEX.
- **Home dashboard**: detected apps and versions, counts of installed extensions, updates and repositories, problems, and recent activity.
- **Extensions**: search, filter (installed, updates, available, problems), app filter, sort. Shows duplicate and incompatible states, and has a detail view with install, update, uninstall and app info.
- **Sources (repositories)**: add by URL (format and app are detected automatically, CloudStream shortcodes and `nex://add-repo?url=` work too), preview before adding, mark as trusted, enable or disable, rename, refresh, share, hand off to the target app, and spot duplicates and errors.
- **Updates**: manual and background checks (WorkManager), with configurable interval, Wi-Fi-only and notifications. Supports individual and bulk APK updates, the Nekomo app changelog, and an update history.
- **APIs & sources**: metadata, streaming and catalog endpoints with backup URLs and health checks. API keys are encrypted with an Android Keystore AES-GCM key and are never put in backups.
- **Backup and restore**: JSON export of repositories, APIs, preferences and the list of installed extensions (restore shows what to reinstall). Optionally include API keys, encrypted with a passphrase you choose (PBKDF2 + AES-256-GCM). Restore keeps what already exists and also accepts a plain list of URLs.
- **Security**: HTTPS required by default, size limits and timeouts on downloads, and checks of SHA-256, package name, version code, required feature and signature (against the installed APK) before the system installer opens. Optionally blocks untrusted repositories.
- **Diagnostics**: rolling log file, device and network report, and cache and database sizes.
- **Android TV**: navigation rail, larger type, D-pad focus rings, a leanback launcher entry and a banner.
- First-launch legal and DMCA notice, which you can review again in Settings → About & legal.

## Building
Requirements: JDK 17 and Android SDK platform 35.

```bash
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/
./gradlew :app:testDebugUnitTest    # parser, URL and version tests
./gradlew :app:lintDebug
```

Release builds use a `release` signing config if you define one locally (never commit keystores). Otherwise they fall back to the debug key.

## Project layout
```
app/src/main/java/net/nekomo/nex/
  integrations/  IntegrationAdapter + one adapter per app, Formats (parsers)
  data/          Models, Room (db/), SettingsStore (DataStore), SecureStore (Keystore), NexRepository
  net/           NexHttp (OkHttp, cache, size limits)
  pkg/           PackageManager helpers, ApkInstaller (PackageInstaller sessions)
  work/          UpdateWorker (background checks + notifications)
  ui/            Compose UI: theme, components, screens/
```
For more detail, see [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) and [docs/INTEGRATIONS.md](docs/INTEGRATIONS.md).

## Legal

Third-party libraries and their licenses: [docs/THIRD_PARTY.md](docs/THIRD_PARTY.md).
NEX is licensed under the [Apache License 2.0](LICENSE). It does not host, distribute or endorse any content. Repositories and extensions come from independent third parties, and you are responsible for what you add. Mihon, Aniyomi, CloudStream and Zangetsu are separate projects that are not affiliated with NEX. Copyright concerns about third-party content go to whoever hosts it. Issues with NEX itself go to [GitHub issues](https://github.com/Nekomo-App/NEX/issues).

## Links
- Nekomo community: https://github.com/Nekomo-App · https://nekomoapp.netlify.app
- Developer: MarshMeadow, https://github.com/marshmeadow2772 · https://marshmeadow.netlify.app

---

*This project is developed and maintained by [Nekosphere](https://github.com/Nekomo-App) — founded, developed, and led by [N3K0](https://github.com/MarshMeadow).*

## Verify your downloads

Before installing, you can confirm and scan any APK or file from this repository free:

- **SHA-256** &mdash; compare the file's checksum with the one published alongside the download (`certutil -hashfile app.apk SHA256` on Windows, `sha256sum app.apk` on macOS/Linux).
- **[VirusTotal](https://www.virustotal.com/)** &mdash; ~70-engine multi-scanner; paste the SHA-256 or upload the file.
- **[Hybrid Analysis](https://www.hybrid-analysis.com/)** &mdash; sandboxed behavior report (hash search or upload).
- **[MetaDefender Cloud](https://metadefender.opswat.com/)** &mdash; ~30-engine scan incl. Avira/ESET/Bitdefender.
- **[Jotti's malware scan](https://virusscan.jotti.org/)** &mdash; ~15 engines incl. Avast and ClamAV.
- **[Malwarebytes](https://www.malwarebytes.com/mwb-download)** / **[Avast One](https://www.avast.com/free-antivirus-download)** &mdash; free on-device antivirus; scan the APK directly before installing.

Official download pages: <https://nekomoapp.netlify.app> &middot; per-file SHA-256 + one-tap scan links on the [beta page](https://nekomoapp.netlify.app/beta#verify). Only install builds linked from this repository or the official site.

