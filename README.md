# Slingshot Organizer

An open-source, radical calendar planner published by the **Slingshot Collective** (an all-volunteer project of the Long Haul Infoshop in Berkeley, California).

Built with **Kotlin Multiplatform**, **Compose Multiplatform**, **Jetpack Navigation 3**, and **Material 3 Adaptive** layouts for phones, tablets, foldables, Android Desktop, JVM Desktop, and iOS.

## Features

- **Hand-Drawn Vector Artwork**: Month headers, day-of-week lettering, day numbers, lunar phases, menstrual icons, and dozens of radical zine-style dividers rendered as scalable, dynamically tinted vector drawables across Android, iOS, and Desktop.
- **Monthly, Weekly, and Daily Views**: Horizontal swipe paging across the full 1900–2100 calendar range with today highlighting and instant jumping.
- **Radical Historical Dates**: Over 4,500 daily labour, anti-colonial, feminist, ecological, and anarchist historical milestones (`historicalevents.txt`), configurable from 0–10 displayed per day plus a full daily history dialog.
- **Lunar Phases & Eclipses**: Offline 1900–2100 lunar phase and solar/lunar eclipse database (`moon_phases.tsv`) adjusted automatically from GMT to your local timezone.
- **Menstrual Cycle Calendar**: Optional on-device flow tracking (Blood Drop or Flower icon) with configurable irregular-cycle filtering, ovulation and fertility window predictions, and a 14×28 cycle matrix view.
- **Privacy-First Calendar Sync (Android) & Local Persistence**: Native Android Calendar Provider (`CalendarContract`) integration that syncs seamlessly with Google Calendar and other device calendar adapters (such as DAVx5/Nextcloud) with live updates, offline support, optional Google Play backup for interface settings and menstrual tracking, and **zero** direct Internet or Contacts permissions (see [PRIVACY_POLICY.md](PRIVACY_POLICY.md)). Includes local JSON persistence on Desktop and iOS (structured for drop-in `EventKit` integration).

## Project Structure

```text
SlingshotOrganizer/
├── shared/          # Kotlin Multiplatform library (commonMain, androidMain, iosMain, jvmMain)
│   └── src/commonMain/composeResources/
│       ├── drawable/    # 280+ monochrome XML Vector Drawables (auto-discovered by prefix)
│       ├── files/       # historicalevents.txt & moon_phases.tsv (1900-2100)
│       └── values/      # Localized strings
├── androidApp/      # Android application entry point (:androidApp)
├── desktopApp/      # JVM Desktop application entry point (:desktopApp)
├── iosApp/          # SwiftUI Xcode wrapper consuming Shared.framework
├── PRIVACY_POLICY.md
└── LICENSE          # GNU General Public License v3.0
```

## Building & Running

```bash
# Run multiplatform unit tests (JVM & Android Host)
./gradlew :shared:jvmTest :shared:testAndroidHostTest

# Build Android debug APK (or deploy & launch directly on a connected phone via ADB)
./gradlew :androidApp:assembleDebug
./scripts/deploy_android.sh

# Build unsigned Android Release App Bundle (.aab)
./gradlew :androidApp:bundleRelease

# Launch JVM Desktop app
./gradlew :desktopApp:run
```

## Paper Copies & Support

Want to support the Slingshot Collective? Visit the **Long Haul Infoshop & bookstore** at **3124 Shattuck Avenue, Berkeley, CA 94705** (or check [slingshotcollective.org](https://slingshotcollective.org) and your local radical bookstore/infoshop) to pick up paper copies of the annual *Slingshot Organizer* and *Slingshot Newspaper*!

## Privacy

Slingshot Organizer does not request direct Internet access, does not collect analytics, and never shares or transmits your schedule or menstrual calendar data to Slingshot or any third party. Read the full [Privacy Policy](PRIVACY_POLICY.md) for details.

## License

Copyright (C) 2021–2026 Slingshot Collective.

This program is free software: you can redistribute it and/or modify it under the terms of the **GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version**.

This program is distributed in the hope that it will be useful, but **WITHOUT ANY WARRANTY**; without even the implied warranty of **MERCHANTABILITY** or **FITNESS FOR A PARTICULAR PURPOSE**. See [LICENSE](LICENSE) for the full terms.
