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
  `erofey88/isaac-repentance-plus-native-aarch64` v1.2, also under GPL-3.0. The Steam client that sends the achievements and saves
  (`android/steam/cm/`) is erofey88's, with changes listed at its top.
- **No game code is bundled either.** The app translates the program of the player's own copy, on the player's device,
  into code that stays there (`translator/`, `android/jit/`). What the app knows of the program are addresses: where it
  steps in to draw the second screen or to replace a Windows function.
- **Third parties in the APK** (all their licenses can be read in the app: *More options*, *Licenses*): National Park, the start menu's letters (SIL Open Font License, `android/assets/fonts/`); OpenAL Soft (LGPL);
  Cranelift (Apache 2.0 with the LLVM exception) and iced-x86 (MIT), inside the translator; part of musl's libm (MIT, `android/libm/`);
  Monocypher (CC0 or BSD-2-Clause, `android/monocypher/`).
- **Mods:** the library shows what is published on GameBanana, downloaded from there. Each mod belongs to its author; none is part
  of this project.
- **Pictures:** the ones in `docs/` show the game running and remain the property of its owners. The icon is this
  project's own.
- **Rights holders** may open an issue to request a change or a removal.
- **No warranty.** This software is provided “as is”, without warranty of any
  kind. Use at your own risk.
- **Do not sell** the APK or otherwise commercially exploit this project or
  Nicalis-owned content. If you enjoy the game, buy it on Steam.

## If you share your own version

Please do, that is what the license is for. The GPL asks you to publish the complete source code of what you share (an APK
included) under the GPL too, to keep the copyright and license notices, and to say that you changed it, and when.

Additional terms (GPL section 7), only for the parts by espi0207, © 2026 espi0207 (the second screen, the start menu, the
translator, the item texts, playing together, TboiDroid Link and the achievements):

- **7(b):** keep the attribution "Based on TboiDroid Duo by espi0207, https://github.com/espi0207/tboidroid-duo" in the README and,
  if the app has an "About" text or similar, there too.
- **7(c):** do not misrepresent where it comes from. A modified version has to be marked as different from the original.
- **7(e):** the license gives no right to use the name "TboiDroid Duo" or its logo as the name or logo of another app.

And a request, so that both apps can be installed and nobody mixes them up: use your own name, icon and application id, not
`io.github.espi0207.tboidroidduo`.
