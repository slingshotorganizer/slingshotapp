# Slingshot Organizer

**Slingshot Organizer** is a free, open-source calendar and daily planner published by the **Slingshot Collective**, an all-volunteer project based out of the Long Haul Infoshop in Berkeley, California.

Since 1988, Slingshot has published an independent quarterly newspaper alongside the annual *Slingshot Organizer* pocket planner. This app brings the artwork, radical history, moon phases, and spirit of the paper organizer to your phone, tablet, or computer—without ads, analytics, or surveillance.

## What It Does

- **Original Hand-Drawn Zine Artwork**: Month headers, days of the week, date numbers, lunar phases, and page dividers are drawn by Slingshot artists. Pick your own ink, historical-date, and background colors to personalize it and make it feel more like the paper version.
- **Month, Week, and Day Views**: Flip through your schedule across any date from 1900 to 2100, jump back to today in one tap, and manage recurring events, colors, and reminders. On larger tablet and desktop screens, event details and editors open side-by-side next to your calendar.
- **Daily Radical History**: Every day of the year includes moments from labor, anti-colonial, feminist, queer, ecological, and anarchist history with over 4,500 entries in total. Choose how many appear right on your calendar grid (or hide them when you need space), and tap any date to read everything that happened on that day.
- **Moon Phases & Eclipses**: Offline lunar phases plus solar and lunar eclipses through 2100, automatically adjusted to your local time zone.
- **Optional Menstrual Cycle Tracker**: Track flow days directly on your calendar (with either a blood-drop or flower icon), view your cycle history at a glance, and optionally enable ovulation and fertility window predictions. Everything stays on your device.
- **Syncs With Your Calendars**:
  - **Android**: Reads and writes events through Android's built-in system calendars.
  - **iOS (iPhone & iPad)**: Integrates directly with your device's native calendars.
  - **Desktop (Linux, macOS, Windows)**: Work completely offline with local calendars, sync two-way with CalDAV servers (Nextcloud, Radicale, Fastmail, and others), subscribe to read-only `.ics` calendar feeds, and import or export `.ics` files.

## Privacy

Your schedule is yours alone. Slingshot Organizer collects zero analytics, includes no trackers, and never sends your calendar or menstrual data to Slingshot or any third party. See the [Privacy Policy](PRIVACY_POLICY.md) for full details.

## Paper Copies & Supporting Slingshot

Prefer ink on paper—or want to support the collective? Pick up the annual printed *Slingshot Organizer* and *Slingshot Newspaper* at the **Long Haul Infoshop & bookstore** (**3124 Shattuck Avenue, Berkeley, CA 94705**), at your local radical bookstore or infoshop, or online at [slingshotcollective.org](https://slingshotcollective.org).

## For Developers

Contributions, bug reports, translations, new historical dates, and fresh hand-drawn artwork are always welcome! Before opening a pull request, please review [CONTRIBUTING.md](CONTRIBUTING.md) for guidelines and our GPLv3 / App Store contributor terms.

### Running & Building From Source

You'll need **JDK 17+** (and the **Android SDK** if building for Android, or **Xcode** on macOS if building for iOS).

```bash
# Run the Desktop app (Linux, macOS, or Windows)
./gradlew :desktopApp:run

# Build an Android debug APK (or install & launch on a connected phone via ADB)
./gradlew :androidApp:assembleDebug
./scripts/deploy_android.sh

# Build an unsigned Android release bundle (.aab) or Desktop installer (.deb / .dmg / .msi)
./gradlew :androidApp:bundleRelease
./gradlew :desktopApp:packageDistributionForCurrentOS

# Run the unit test suite
./gradlew :shared:jvmTest :shared:testAndroidHostTest
```

For **iOS**, open `iosApp/` in Xcode on macOS (which links the `Shared` framework built from `:shared`).

### Where Things Live

- `shared/` — Core calendar logic, UI screens, bundled radical history (`historicalevents.txt`), lunar tables (`moon_phases.tsv`), and hand-drawn vector artwork (`composeResources/drawable/`). New vector drawings dropped into `drawable/` following the naming pattern (`month_*`, `day_*`, `number_*`, `divider_*`) are picked up automatically at build time.
- `androidApp/` — Android app wrapper.
- `desktopApp/` — Desktop launcher and native installer packaging.
- `iosApp/` — SwiftUI wrapper for iPhone and iPad.
- `tools/` — Helper script (`extract_artwork.py`) for turning scanned 1200-DPI print artwork sheets into clean vector graphics (`artwork_svgs/`).

## Technology Used

Slingshot Organizer is written in **Kotlin** using **Compose Multiplatform**, sharing its UI and calendar engine across platforms while tying into native calendar standards on each operating system:

- **Android** (phones, tablets, foldables, and desktop mode) via Android's native Calendar Provider
- **Desktop** (**Linux**, **macOS**, and **Windows** on the JVM) with built-in CalDAV and iCalendar (`.ics`) support
- **iOS** (**iPhone** and **iPad**) via Kotlin/Native, SwiftUI, and Apple EventKit

## License

Copyright (C) 2021–2026 Slingshot Collective.

This program is free software: you can redistribute it and/or modify it under the terms of the **GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version**.

This program is distributed in the hope that it will be useful, but **WITHOUT ANY WARRANTY**; without even the implied warranty of **MERCHANTABILITY** or **FITNESS FOR A PARTICULAR PURPOSE**. See [LICENSE](LICENSE) for the full terms.
