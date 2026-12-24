# Security policy

## Reporting a vulnerability

Please do not open a public issue for a security problem. Use GitHub's private
vulnerability reporting:

<https://github.com/espi0207/tboidroid-duo/security/advisories/new>

Include the affected version or commit, a short description, reproduction
steps and any relevant logs. Do not attach game binaries, Steam tokens, save
files containing personal data, or other sensitive material.

This is a community project maintained on a best-effort basis. Reports are
reviewed as time allows, and fixes are released through normal GitHub releases.

## Scope

Relevant areas include:

- the Android application and its JNI/native platform layer;
- build, install and synchronization scripts;
- the Steam sign-in and its key;
- playing together: the messages between players, the meeting server (`meet/`) and TboiDroid Link (`pc-link/`);
- the mod library and how mods are opened;
- repository configuration and release artifacts.

The upstream game, Steam client and third-party projects are outside this
project's security scope. Please report issues in those projects to their
respective maintainers.

## Handling sensitive information

- Never commit Steam tokens, account identifiers, save files or personal logs.
- The Android app keeps its Steam key encrypted with the device's Keystore, in app-private storage that backups leave out.
- Issues and pull requests should use sanitized excerpts and synthetic paths.
- Suspected token exposure should be treated as compromised: revoke/regenerate
  the token and remove it from the affected device or service.

## Supported versions

Security fixes are provided for the latest published release. Older debug APKs
are not separately maintained.
