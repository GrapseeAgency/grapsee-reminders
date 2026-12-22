# Grapsee Reminders

Keep a to-do list without opening an account. Add an optional due date and time, mark something complete, or reopen it later. Android is written in Kotlin and Jetpack Compose; iOS is written in Swift and SwiftUI.

## Use the app

1. Open **Reminders** and choose **Add reminder** (the plus button on iOS).
2. Enter a title. To give it a deadline, turn on **Set due time**, then choose the date and time.
3. Save it. Open reminders with dates appear first, in due order. Undated items follow. A due time is one particular instant; the displayed time follows the device’s current time zone.
4. Use the check control to complete it. In **Completed**, tap the check control to reopen it. Tap a title to edit it or choose **Delete reminder**; deletion asks for confirmation.

**Due times organize the list. This version doesn’t send alarms, push notifications or background alerts.** It doesn’t integrate with Apple Reminders, Google Tasks or the system calendar.

The app saves in its own local files, without cloud sync, a Grapsee account, analytics or network permissions on Android. Device backups are controlled by the OS; the app is not an independent backup. If it can’t read existing data, it refuses to replace the file. A list supports 500 items, each with a title of up to 120 Unicode code points.

## Develop

- **Android:** JDK 17, Gradle 8.9 (included wrapper), Android SDK platform 35 and Build Tools 34.0.0. Minimum Android API 26. Open `android/` in Android Studio, or run `cd android && ./gradlew :app:testDebugUnitTest :app:assembleDebug`. The development APK is at `android/app/build/outputs/apk/debug/app-debug.apk`. It is not a store release.
- **iOS:** iOS 16+, Xcode 15+. Open `ios/GrapseeReminders.xcodeproj` and run **GrapseeReminders** on an iPhone Simulator. In `ios/`, `swift test` exercises the same core and filesystem store the app uses. The GitHub check also builds the unsigned simulator app. Host tests alone do not exercise SwiftUI, Android Compose, or a device.

The public main-branch workflow uses standard hosted runners, read-only repository permissions and no release keys. The workflow compiles the Android debug APK but does not retain a downloadable artifact. There are no deploy, publication, or account-configuration steps.
