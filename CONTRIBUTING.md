# Contributing to Slingshot Organizer

Thanks for your interest in contributing to **Slingshot Organizer**! As an all-volunteer project of the **Slingshot Collective**, we welcome bug fixes, accessibility and platform improvements, translations, additions or corrections to daily radical historical dates, and original hand-drawn vector artwork.

## Ways to Contribute

- **Code & Bug Fixes**: Check open issues or open a new one if you're planning a larger change. Before opening a pull request, run the unit tests (`./gradlew :shared:jvmTest :shared:testAndroidHostTest`) to make sure everything builds and passes.
- **Privacy First**: Slingshot Organizer never collects analytics, telemetry, or user tracking data. Contributions should avoid adding network calls or device permissions that aren't strictly required by a user-initiated calendar feature.
- **Radical Historical Dates**: Historical entries live in `shared/src/commonMain/composeResources/files/historicalevents.txt`. When proposing new dates or corrections, please include a brief note or source in your pull request description so we can verify the date and year.
- **Hand-Drawn Artwork**: Monochrome vector drawings live in `shared/src/commonMain/composeResources/drawable/` (and standalone SVGs in `artwork_svgs/`). Drawings named with `month_*`, `day_*`, `number_*`, `year_*`, `divider_*`, `vertical_*`, or `art_*` are picked up automatically at build time.
- **License Headers**: Please include the standard `SPDX-License-Identifier: GPL-3.0-or-later` header at the top of any new source or script files.

## Licensing & App Store Distribution

Slingshot Organizer is distributed under the **GNU General Public License v3.0 or later** ([LICENSE](LICENSE)) so that the code always remains free software—and so third parties cannot turn it into proprietary or ad-supported App Store clones.

Because Apple's App Store and TestFlight terms impose platform restrictions that conflict with pure GPLv3 redistribution unless authorized by the copyright holders, we ask all contributors to grant the Slingshot Collective explicit permission to publish their contributions in official Slingshot Organizer builds on app stores.

By submitting a pull request, patch, artwork file, or other contribution to this repository, you agree that:

1. **Right to Contribute**: The contribution is your original work (or you otherwise have the legal right to submit it under these terms).
2. **GPLv3+ Licensing**: You license your contribution under the **GNU General Public License, version 3 or (at the recipient's option) any later version** ([LICENSE](LICENSE)).
3. **App Store Distribution Permission for Slingshot Collective**: In addition to the GPLv3+, you grant the **Slingshot Collective** a perpetual, worldwide, non-exclusive, royalty-free permission to reproduce, modify, link with platform SDKs, and distribute your contribution as part of **Slingshot Organizer** (in source and compiled binary forms) through any distribution channel—including the **Apple App Store**, **Apple TestFlight**, **Google Play**, **F-Droid**, and desktop package repositories—provided that the Slingshot Collective continues to make the full corresponding source code of those releases publicly available under the GNU GPLv3+.

You retain copyright ownership of your contribution. This agreement does not allow your work to be made proprietary; it simply ensures the Slingshot Collective can publish free-software releases of Slingshot Organizer on iOS and other app stores.

## Questions?

Reach out via GitHub issues or email us at `slingshotorganizer@gmail.com` (or `slingshotcollective@protonmail.com` for general collective & print inquiries).
