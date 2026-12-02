# Daily Habits

A simple habit tracker for Android with a home-screen widget. Tap a habit on the widget to check it in for today, without opening the app.

Inspired by habit trackers such as Ripples: one colour per habit, a calendar grid of your history, and streaks.

## Features

**App**
- A card for each habit with a large check button for today
- Current streak and best streak
- Last 7 days as tappable buttons, so you can fix a day you forgot to log
- 20-week calendar grid (tap any past day to toggle it)
- Daily progress ring ("2/4 done today")
- Add, rename, recolour, reorder and delete habits
- Light and dark mode, following the phone's setting
- A button that adds the widget to the home screen

**Widget**
- Today's date and how many habits are done
- Up to 6 habits; tap a row to check in or undo
- Tap the header to open the app
- Resizable, and moves to the new day just after midnight

**Privacy**
- All data stays on the phone. No account, no ads, no internet permission.

Requires Android 8.0 (API 26) or later.

## Build the APK

### Option 1: Download the ready-made APK (easiest)
Every push to `main` builds the app with GitHub Actions (`.github/workflows/build-apk.yml`) and publishes it as a release.

1. On your phone, open this repository on github.com (signed in).
2. Tap **Releases** › **Daily Habits (latest build)**.
3. Under **Assets**, tap **DailyHabits.apk**.

The same file is also attached to each run in the **Actions** tab as **DailyHabits-apk** (a zip).

### Option 2: On the phone with Code on the Go
1. Install Code on the Go from appdevforall.org and let it finish its first-time setup.
2. Download this repository as a ZIP (**Code › Download ZIP**) and unzip it on the phone.
3. In Code on the Go, open the project folder, wait for the sync, then tap **Build**.
4. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

### Option 3: Android Studio on a computer
Open the project folder in Android Studio, wait for the Gradle sync, then choose **Build › Build App Bundle(s) / APK(s) › Build APK(s)**.

Or from a terminal:
```
./gradlew assembleDebug
```

## Install on the phone
1. Copy `app-debug.apk` to the phone (or download it there) and tap it.
2. When asked, allow **Install unknown apps** for your browser or file manager.
3. Updating later: install the new APK over the old one. Your habits are kept, because every build is signed with the same key (`app/debug.keystore`).
4. If Play Protect warns that the app is unknown, choose **Install anyway**. This happens because the app is self-built and not from the Play Store.
5. Open **Daily Habits** and add your habits.
6. Tap **Add the widget to your home screen**, or long-press the home screen › **Widgets** › **Daily Habits**.

## Project structure
```
app/src/main/
  java/app/dailyhabits/tracker/
    MainActivity.kt   app screen: habit cards, dialogs
    HabitWidget.kt    home-screen widget and its tap actions
    Store.kt          saving/loading habits, streak maths
    Views.kt          calendar grid and progress ring
  res/
    layout/           widget layouts
    xml/              widget settings (size, refresh)
    values*/          colours, themes, text
.github/workflows/build-apk.yml   builds the APK on GitHub
```

## Tech
- Kotlin, plain Android views (no extra libraries)
- Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Gradle 8.14.3
- Habits are stored as JSON in SharedPreferences; each check-in is an ISO date (`yyyy-MM-dd`)
