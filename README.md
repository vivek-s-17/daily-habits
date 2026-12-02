# Daily Habits

A simple habit tracker for Android with a home-screen widget. Tap a habit on the widget to check it in for today, without opening the app.

Inspired by habit trackers such as Ripples: one colour per habit, a calendar grid of your history, and streaks.

## Features

**Habits**
- Yes/no habits or counting habits ("8 glasses of water", "20 pages")
- Schedule: every day, specific weekdays, or a number of times per week
- Icon and colour per habit; reorder, archive and restore, delete
- Current and best streak (in days, or weeks for "times per week" habits)
- Last 7 days and a 20-week calendar grid; tap a day to fix it
- Long-press a day for notes ("ran 5 km") and rest / sick-day skips that keep the streak

**Reminders**
- A daily reminder time per habit, only on days the habit is due and not yet done
- The notification has a **Done** button (or **+1** for counting habits)
- Optional evening summary of habits still left

**Stats**
- Completion rate this month and over the last 30 days
- Check-ins by day of the week, completion over the last 6 months, and a 12-month grid
- Recent notes

**Widgets**
- Habit list (4×2): progress bar, up to 5 habits each with a mini 13-week heatmap; tap to check in; + New habit
- Habit grid (4×2, resizable): GitHub-style contribution grid with month and weekday labels for one habit, or all habits combined in GitHub's green shades; fits as many weeks as the widget is wide; tap to check in
- Single habit (1×1): pick a habit; shows its ring and streak; tap to check in
- Today's progress (2×2): ring with how much of today is done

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
    Model.kt          Habit data, saving/loading, streaks and stats maths
    MainActivity.kt   main screen, add/edit and day dialogs, settings
    StatsActivity.kt  stats screen
    Reminders.kt      reminder alarms and notifications
    Widgets.kt        the three home-screen widgets and the habit picker
    Views.kt          calendar grid, progress ring, bar chart
  res/
    layout/           widget layouts
    xml/              widget settings (size, refresh)
    values*/          colours, themes, text
.github/workflows/build-apk.yml   builds the APK on GitHub
```

## Tech
- Kotlin, plain Android views (no extra libraries)
- Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Gradle 8.14.3
- Habits are stored as JSON in SharedPreferences, keyed by ISO date (`yyyy-MM-dd`); data from older versions is migrated automatically
- Reminders use inexact alarms (no exact-alarm permission needed) and are re-set after a reboot
