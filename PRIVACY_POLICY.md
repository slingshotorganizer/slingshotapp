# Slingshot Organizer Application Privacy Policy

The Slingshot Collective (hereafter "Slingshot") values your privacy, and the **Slingshot Organizer** application across Android, iOS (iPhone and iPad), and Desktop (hereafter the "Application") was designed to protect your personal information. This document outlines how the Application accesses and stores your personal information on each platform.

## Zero Analytics, Tracking, or Third-Party Data Collection

Slingshot Organizer **does not** collect analytics, telemetry, crash reports, advertising identifiers, or usage tracking of any kind. No calendar events, menstrual cycle records, interface preferences, or other personal data accessed or stored by the Application are ever transmitted to Slingshot or any third party.

## Calendar Access & Synchronization

In order to display and manage your personal schedule, the Application integrates with the calendar services you configure on your device:

- **iOS (iPhone & iPad):** The Application requests iOS **Calendar** permission via Apple `EventKit`. When granted, this allows the Application to read and write calendar events across the calendar accounts configured in your device's iOS Settings (such as iCloud, CalDAV, Google Calendar, Exchange, `.ics` subscriptions, or On My iPhone). You may enable or disable individual calendar accounts and calendars at any time in the Application's Settings, or revoke Calendar access in iOS Settings (in which case the Application continues to work offline using a local on-device calendar).
- **Android:** The Application requests Android's **Calendar** permission (`READ_CALENDAR` and `WRITE_CALENDAR`). This allows the Application to read and write calendar accounts, calendars, and events managed by your device's built-in Android Calendar Provider (such as Google Calendar, DAVx⁵ CalDAV, or any other calendar service synced on your device). Unlike version 1.x, the Application does not request the "Contacts" (`GET_ACCOUNTS`) permission and never accesses your contacts.
- **Desktop (Linux, macOS, Windows):** By default, events are stored strictly locally on your computer. If you choose to connect a CalDAV account or subscribe to an iCalendar (`.ics`) feed in Settings, the Application communicates directly and exclusively with the calendar server URLs you configure.

The Application never accesses your contacts, location, photos, camera, or microphone.

## Local Settings, Menstrual Cycle Tracker, & System Backups

Your interface settings (colors, historical event preferences, default view) and optional menstrual cycle records are stored locally on your device:

- **iOS (iPhone & iPad):** Local preferences and menstrual cycle records are stored on your device in the Application's sandboxed storage. If you have iCloud Backup or encrypted computer backups enabled in your iOS system settings, iOS may include this local app data in your personal device backup so it can be restored when moving to a new device. This backup data is managed solely by your Apple account and is never accessible to Slingshot or any third party.
- **Android:** By default, the **"Google Play backup"** option in Settings is enabled. When enabled, your interface settings and menstrual calendar records are backed up using Android's standard system Auto Backup mechanism so they can be restored automatically if you reinstall the Application or move to a new device; this backup data is never accessed by Slingshot or any third party. Disabling **"Google Play backup"** in Settings keeps your interface settings and menstrual calendar data strictly in local device-only storage excluded from cloud backup and device transfer.
- **Desktop:** All local settings, menstrual cycle records, and local calendars remain in your user profile directory on your computer.

## Contact

If you have any privacy-related questions or concerns regarding the Application or Slingshot, please contact us at: **slingshotorganizer@gmail.com** (or visit [slingshotcollective.org](https://slingshotcollective.org)).
