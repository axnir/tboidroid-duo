# Legal and attribution notice

TboiDroid Duo is an **unofficial, non-commercial fan port** of The Binding of Isaac: Repentance+ to Android, built on
TBOI Recomp.

- **Not affiliated with Nicalis, Edmund McMillen or Valve.** The Binding of
  Isaac and all related names, art, audio and other game assets are the property
  of Nicalis, Inc. and their respective owners.
- **No game data is bundled.** The app reads the game payload from a legitimate
  Steam copy that you own and import locally on your own device. Do not
  redistribute game data, the unpacked executable, or extracted assets.
- **Source code:** GPL-3.0 (see `LICENSE`). The Windows layer and the Android base are derived from
  `caos-obliquo/tboi-recomp`, `chiikabu/the-browsing-of-isaac` and
  `erofey88/isaac-repentance-plus-native-aarch64` v1.2, also under GPL-3.0.
- **No game code is bundled either.** The app translates the program of the player's own copy, on the player's device,
  into code that stays there (`translator/`, `android/jit/`). What the app knows of the program are addresses: where it
  steps in to draw the second screen or to replace a Windows function.
- **Third parties in the APK:** National Park, the start menu's letters (SIL Open Font License, `android/assets/fonts/`); OpenAL Soft (LGPL);
  Cranelift (Apache 2.0 with the LLVM exception) and iced-x86 (MIT), inside the translator; part of musl's libm (MIT, `android/libm/`).
- **Pictures:** the ones in `docs/` show the game running and remain the property of its owners. The icon is this
  project's own.
- **Rights holders** may open an issue to request a change or a removal.
- **No warranty.** This software is provided “as is”, without warranty of any
  kind. Use at your own risk.
- **Do not sell** the APK or otherwise commercially exploit this project or
  Nicalis-owned content. If you enjoy the game, buy it on Steam.
