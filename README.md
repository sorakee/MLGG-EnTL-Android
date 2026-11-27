# GGX EN Patch for Android

A fan English patch for **マブラヴ ガールズガーデンX** (Muv-Luv Girls Garden X) and its all-ages version
**マブラヴ ガールズガーデン**, the Japanese DMM GAMES / FANZA GAMES Android apps (the all-ages version is also on
[Google Play](#google-play-version)). It's the Android edition of the [PC patch](https://github.com/sorakee/MLGG-EnTL)
and uses the same translations.

**GGX EN Patcher** builds an English copy of the game from the official app on your phone. You play the copy,
"Muv-Luv Girls Garden X (EN)". It's installed next to the official app, which stays installed so its store can keep
updating it.

Unofficial and not affiliated with the publishers. No game files are distributed here since the patcher uses the copy
already on your phone.

> [!WARNING]
> **Use at your own risk.** Modding the client may break the game's terms of service. We are not responsible for
> bans or any other consequences.

The patch only changes what your phone displays and never alters what the game sends. Its own network use
(translations, patch updates, [reports](#reports)) goes only to the patch's hosts. Note that the (EN) copy is still
the full game, so the game's analytics may report its different package name (`….en`) and signature.

## Requirements

- An arm64 Android phone, Android 8 or newer.
- The official game from the DMM GAMES STORE, or the all-ages version from Google Play.
- About 4 GB free, since the English copy downloads its own game data.

## Install

1. Install the game from the DMM GAMES STORE (or Google Play). You don't need to open it.
2. Install `GGXEnPatcher-<version>.apk` from [Releases](../../releases).
3. Open the patcher, set your [options](#options), and tap **Install the English version** under your game. Allow
   it to install apps. Building takes a minute or two.
4. Tap **Install** when Android asks.
5. Open the (EN) app, log in with your DMM account (Google Play: [see below](#google-play-version)), and let it
   download its data.

From now on, play the (EN) app. Keep the official app installed, but you don't need to open it.

## Updates

- **Game updates:** after the store updates the official app, open the patcher and tap **Update the English
  version**, then **Install**. Your data and login are kept.
- **Translations** download automatically on every launch.
- **Patch fixes** (patcher 0.2.0+) also download automatically. They only run if signed by the translators,
  which is checked on every start. Otherwise, or after three failed starts in a row, the built-in version is used.
  If a fix needs a new patcher, the log says so: install it and tap **Rebuild**.

## Google Play version

Google Play has the all-ages game too (`com.dmm.games.muvluvgg`), the same build as the DMM one. Use the button
under **Muv-Luv Girls Garden (Google Play)**; its English copy is called **Muv-Luv Girls Garden (Play EN)**.

- **Sign in:** the login offers **Sign in with Google** or **Guest Login**. Tap the three-bar button at the top
  right, choose **Account Link**, complete the linkage, then pick **Sign in with Google**. Guest play alone can't
  purchase or transfer data.
- **Purchases** only work in the official Play app. Once linked, the account is shared.
- **Play Protect** may warn that the (EN) copy is unrecognized, since it's signed with your key. Open it anyway if
  Android offers that.
- **License check:** the Play version checks that Google Play installed it, which a re-signed copy can never pass,
  so the patcher removes that check from the (EN) copy. This may also break Google Play's terms.
- **Archived app:** on Android 15+, Google Play may archive an official app you never open. The patcher then says
  so: tap the app's icon to restore it, then come back to the patcher.

> [!TIP]
> Your account can be signed in on the official Play app and the (EN) copy at the same time. You don't have to
> unlink one to use the other.

## Options

Set in the patcher. Tap **Rebuild** after changing any.

| Option | Default | Notes |
| --- | --- | --- |
| Adult scene text (X only) | on | |
| Turn off the mosaic (X only) | off | Only changes what your phone draws. |
| Let voice lines finish when you advance | off | |
| Shrink long English labels to fit | on | |
| Download fixes to the patch itself | on | If off, only a new patcher + **Rebuild** updates it. |
| Share links to story scenes the translators lack | on | See [Reports](#reports). |
| Send untranslated menu text to the translators | on | See [Reports](#reports). |

## Your signing key

Each English copy is signed with a key made on your phone, and Android only accepts updates signed with the same
key. **Tap Export key and keep the file somewhere safe.** If you reinstall the patcher or switch phones, use
**Import key** first. Without it, you'll have to uninstall the English copy, along with its data, before installing
a new one.

## Reports

Unless you turn them off, the English copy sends two kinds of report to the patch's report service:

- the id and the game's own download link for any story scene the translators don't have yet;
- Japanese menu text with no English yet (player names, chat and news are left out).

Nothing about you or your account is sent.

## Troubleshooting

- **The (EN) app closes right at startup** while the official app works: copies built by patcher 0.2.0 or older
  don't start on phones with 16 KB memory pages. Install patcher 0.2.1 or newer and tap **Rebuild**. Still
  closing? Open an issue with your phone model and the log.
- **"Install failed … signatures"**: the copy on your phone uses a different key. Import that key, or uninstall
  the copy and reinstall.
- **"…engine build the patcher doesn't know yet"**: the game changed its Unity version. Wait for a patcher update.
- **"…adds Google Play … that the patcher can't remove yet"**: a Play update changed its protection. Wait for a
  patcher update; your current (EN) copy keeps working until the game requires the new version.
- **"Get this app from Google Play"** in the official Play app: it came from a side source (APKPure, QooApp…).
  Install it from Google Play itself.
- **"already a patched copy"**: an early test build is installed under the official name. Uninstall it and
  reinstall the official app.
- Log: `Android/data/<package>/files/ggxen/log.txt` (readable from a PC over USB).

To uninstall, remove the (EN) app like any other. The official app and the patcher are separate.

## How it works

The patcher reads the official APK, renames the package to `<official package>.en`, and adds:

- `libggxen.so`: [Frida Gadget](https://frida.re), added to `libmain.so`'s dependencies;
- `libggxen-loader.so` ([`agent/loader`](agent/loader)): starts the built-in agent, or a downloaded one whose
  Ed25519 signature and SHA-256 match (kept in `files/ggxen-agent/`);
- `libggxen-agent.so` ([`agent/src`](agent/src)): a TypeScript port of the PC plugin on
  [frida-il2cpp-bridge](https://github.com/vfsfitvnm/frida-il2cpp-bridge);
- `libggxen.config.so` and `libggxen-settings.so`: gadget config (no network port) and your options.

It then signs the result with your key and installs it. A Google Play build is a base APK plus a split: the patcher
patches and signs each, installs them together, and swaps Play's license-check wrapper for the plain Android
`Application`. Like the PC plugin, the agent matches exact Japanese text: story lines as they play, data tables
after they load, and menu labels as they're drawn. Translations are stored in
`Android/data/<package>/files/ggxen/translations/`. Agent updates are listed in `android/manifest-android.json` on
the pack host and signed with `agent/publish.mjs`.

## Building from source

- **Agent and loader:** `cd agent && npm ci && npm run build`. For your own builds, run `node publish.mjs keygen`
  to replace the trusted key in `agent/loader/key.ts`.
- **Patcher assets:** add a decompressed `frida-gadget-17.26.2-android-arm64.so`
  ([release](https://github.com/frida/frida/releases/tag/17.26.2)) and at least one official APK in `apk/<name>/`
  (`base.apk`; for Google Play, also the split that holds `libmain.so`), then:
  `python -m venv .venv && .venv/Scripts/pip install -r requirements.txt && .venv/Scripts/python -I make_patcher_assets.py`
- **Patcher app:** JDK 17, Android SDK 36, Gradle 9.9: `cd patcher && gradle assembleRelease`, with `GGXEN_SIGNING`
  pointing to a properties file (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`). On Windows, the
  project path must be ASCII-only.
- **Development:** `build.sh --dev` builds a copy whose gadget listens on loopback, and `dev_attach.py` attaches over
  `adb forward`. **Never share a dev build:** any app on the phone can connect to it.

Commits follow [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/).

## License

MIT ([LICENSE](LICENSE)). Third-party components: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
