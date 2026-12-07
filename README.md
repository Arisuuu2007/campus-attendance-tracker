# Campus Attendance (Android)

A native, single-user attendance tracker written in Kotlin and Jetpack Compose. All application records live in a local Room database. The app has no account, internet permission, analytics, advertisements, network client, or cloud integration. Backups are written or read only when the user chooses a file in Android's document picker.

The first launch inserts the sample subject list and weekly class blocks transcribed from the attached Anjuman College of Engineering & Technology IV-semester timetable. The Settings screen can erase all local data; individual subjects and classes can also be edited or removed. Class times and some room/combined lab details in the source timetable are simplified into one subject slot.

## Build in Android Studio

1. Install Android Studio and its bundled JDK 17.
2. In SDK Manager, install Android SDK Platform 35 and Build Tools 35.x.
3. Open this project directory (`build-a-complete-native-android-college`) in Android Studio and allow Gradle sync to finish. Gradle may need internet access once to fetch AndroidX/Compose/Room build dependencies. The installed app itself has no network permission and runs offline.
4. Select **Build > Build Bundle(s) / APK(s) > Build APK(s)**. Android Studio creates a debug-signed APK at `app/build/outputs/apk/debug/app-debug.apk`.
5. Connect an Android phone with USB debugging enabled and choose **Run**, or copy the APK to the phone and open it to install. If prompted, allow installation from that file manager.

For a distributable release APK, select **Build > Generate Signed Bundle / APK > APK**, create or select a keystore, choose the `release` variant, and complete the wizard. Keep the keystore and passwords private and backed up. The debug APK is already signed with Android's standard debug key, but is intended for testing.

## Offline verification checklist

Build and install first, then enable airplane mode. Confirm Wi-Fi and mobile data remain off throughout these steps:

1. Add a subject under **Subjects**, edit it, and verify its minimum attendance setting.
2. Add a weekly class under **Timetable** and confirm it appears under the correct weekday.
3. On that weekday, mark it Present, Absent, Late, or Cancelled. Change the status and confirm only one record exists for that class and date.
4. Open **Subjects** and confirm the counts and percentage update. Present and Late count as attended; Cancelled is shown separately and excluded from the percentage denominator.
5. Open **History**, select the date and subject, then edit or delete the record.
6. In **Settings**, export JSON to device storage. Import that JSON and confirm subjects, timetable, and attendance are restored.
7. Switch dark mode, restart the app, and confirm settings and local data persist offline.

## Implementation notes

- Room database: `campus-attendance.db` (subjects, timetable, attendance).
- Duplicate schedule entries for the same subject/day/start and duplicate attendance for a timetable slot/date are rejected by SQLite unique indexes.
- Attendance percentage is `(Present + Late) / (Present + Absent + Late)`. Cancelled classes are excluded. An empty history displays 0%.
- The backup format is version-tagged JSON (`campus-attendance-v1`). Import validates IDs and references before replacing local data.
- The manifest intentionally declares no permissions.

## Build status

The project source has not yet been compiled or run on an Android emulator or phone. Follow the steps above to build it and complete the offline verification checklist.
