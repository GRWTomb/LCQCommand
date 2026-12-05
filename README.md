# LCQCommand 1.2.0

Minecraft Bedrock command helper for Android.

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
- A live, continuously updated online identifier service is not included.
- The command engine was compiled independently with `javac`; a full Android APK build and device test have not yet been completed.
