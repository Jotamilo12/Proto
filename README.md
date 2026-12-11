# Proto

Proto is a habit tracker for Android. You set a goal with an end date, add the habits that get you there and keep a streak going.

It used to be Protocolo 100, which followed my own personal plan. Since 3.0 it's a normal app that anyone can use.

Current version: **3.2.1**. It's not on the Play Store, I build the APK myself.

## What it does

- **A goal with a date.** The first time you open it, it asks for your goal, why you want it (optional) and how long: 21, 30, 66, 90, 100, 180 or 365 days, any number you want, or until a date.
- **Daily habits.** Pick the days of the week, a time and a note if you want. Some habits can have a counter, like 8 glasses of water.
- **Flexible activities.** Things you want to do X times a week or a month, whatever day works, like the gym 3 times a week. It shows how many you've done, how many are left and how many days you have.
- **Streaks.** A day counts when you finish your daily habits (all of them, 80% or 60%, you choose). Today doesn't break the streak until it's over. You get confetti when the day is done.
- **Streak freezes.** You earn one every 7 days in a row, up to 2. If you miss a day, one gets used and the streak keeps going. You can turn them off.
- **25 badges** for streaks, perfect days and weeks, finishing the goal and more.
- **Progress:** a monthly calendar, the last 14 days, stats for each habit, and your best and hardest day of the week.
- **Reminders:** at the habit's time if it's not done yet, a "streak at risk" alert at night, and an optional morning summary. You can mark a habit done right from the notification.
- **4 widgets:** Today, My goal, Streak and My habits. My habits lets you check things off, add reps and undo without opening the app.
- A note for each day, you can fix past days, swipe left and right to change days, light and dark theme, and backup and restore.

## How changes work

When you change a habit (days, amount or how often), the change starts tomorrow. For weekly and monthly habits it starts in the next week or month. Past days always keep the rules they had back then, so your history doesn't change. Renaming, icons, notes and reminders change right away.

The same goes for the streak rules. Archiving a habit happens at the end of the current day or period, and its history stays in Plan and Progress.

When the goal ends you can extend it or start a new one. The old one stays in the history with its streak, badges and records.

## Privacy

Proto doesn't even have the internet permission. Everything stays on the phone. It only asks to start on boot (to set up widgets and reminders again) and for notifications.

The old Protocolo 100 progress is still saved on the phone (the `state` key) but it isn't used or deleted. Proto's own data is in the `proto-state` key.

## Files

- `proto.html` is the whole app: HTML, CSS and JavaScript in one file. You can open it in a browser to try it. There it saves to `localStorage`.
- `build_native.py` copies `proto.html` into the Android project with the right version and checks that nothing in it needs the internet.
- `android/` is the Android side: a WebView in Java, plus the widgets and notifications.
- `assets/` has the icons. `hacer_iconos.py` makes them again (needs Pillow and NumPy).

The logo is a "p" drawn in one stroke, with a progress ring that goes from orange to mint.

## Building it

1. Run `python build_native.py`. It copies `proto.html` into the Android project.
2. Open the `android` folder in Android Studio and hit Run, or build it with Gradle 8.9 and JDK 17:

```
gradle assembleRelease
```

The release build is signed with the debug key on your computer, so it installs without setting up a keystore.

My own scripts to build, check and publish stay on my computer, they're not on GitHub.

Keep the package name `com.yourwebcrafter.protocolo100` and the same signing key. That's what lets the update install on top of the old Protocolo 100 without losing anything.

## Still need to test on a real phone

I tested the My habits widget on an Android 15 emulator. On a real phone I still need to check placing the widget, battery saving, if the reminders show up on time and the backup file picker.

---

Made by Camilo Calderón · [Instagram @jotamilo12](https://www.instagram.com/jotamilo12)
