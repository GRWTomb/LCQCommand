# LLSCommand 1.3.0

Minecraft Bedrock command helper for Android.

## Unreleased
- Added a minimalist splash animation on cold start (vertical L/L/S → LCQ, Love → heart, SRX; tap to skip): `SplashView.java`.

## Changes in 1.3.0
- Item component JSON is now parsed level by level: once the outermost `}` closes, it reports "complete" and stops suggesting braces; extra `}` is reported as a format error. Components already used are not suggested again.
- Search matches the beginning only: typing `p` lists identifiers starting with `p` (no more `apple`). Two or more letters also match word initials with the same first letter (`ds` -> `diamond_sword`). Chinese input still matches names containing the text.
- Added the seven spear items to the offline dictionary.
- Online data: item/block identifiers and Chinese names are fetched from Mojang's `bedrock-samples` (jsDelivr mirror first, GitHub raw as backup), cached for 3 days, merged into the offline dictionary. If the network or the source is unavailable, the built-in dictionary is used silently.
- Item/block icons are shown next to suggestions (downloaded on demand and cached; the app works without them).
- New permission: INTERNET.

## Changes in 1.2.0
- Repository return control is now a thin-line magnifying glass.
- A syntax progress line shows entered parts in green, missing required parts in red, and missing optional parts in blue.
- Search results are alphabetically sorted and support identifier initials.
- Typing a value manually no longer creates a click-to-confirm row.
- Coordinate entry no longer asks the user to confirm a typed coordinate before continuing.
- Item component JSON suggestions are incremental: start with `{`, choose a component, then fill nested fields step by step.
- Added a selected set of newer non-weapon Bedrock item identifiers to the offline dictionary.

## Build environment
- JDK 17
- Gradle 8.9
- Android Gradle Plugin 8.5.2
- Android SDK 34 / Build Tools 34.0.0

The GitHub Actions workflow is in `.github/workflows/build.yml`.

## Limitations
- The offline item dictionary is curated and is not a guaranteed complete list of every identifier in every preview release.
- Online data and icons come from a public repository whose file layout could not be verified from the build environment; if a file moves, the app falls back to the built-in dictionary and icons are simply not shown.
- The command engine was compiled independently with `javac`; a full Android APK build and device test have not yet been completed.
