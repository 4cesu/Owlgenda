<p align="center">
  <img src="design/icon.svg" width="128" alt="Owlgenda icon: an owl whose body is a calendar page">
</p>

<h1 align="center">Owlgenda</h1>

<p align="center">An Android assignment tracker that works with the calendar already on your phone.</p>

> **Status: 1.0.** Google sign-in is new and has not been tried on a real phone yet. Everything else has been tested on an emulator. See the [plan](plan.md#8-phases) for how it was built.

<p align="center">
  <img src="design/screenshots/home.png" width="200" alt="Home: the owl calendar, a busy-day warning and what is due next">
  <img src="design/screenshots/calendar.png" width="200" alt="Calendar: a month with due dates, and the chosen day's work and classes">
  <img src="design/screenshots/grades.png" width="200" alt="A subject with its grade, weighted parts and scores">
  <img src="design/screenshots/dark.png" width="200" alt="Assignments in the dark theme">
</p>
<p align="center">
  <img src="design/screenshots/tablet.png" width="640" alt="Home on a tablet, with the menu at the side and two columns">
</p>

## Features

**Assignments**
- Type, priority, checklist, notes, links and photos
- Repeating work, such as weekly quizzes
- Quick add: type `Math worksheet Friday 5pm` and the details are filled in
- Share text, links or photos from other apps to make an assignment
- Swipe to finish, snooze or delete, with undo

**Calendar and reminders**
- Due dates appear in your phone's calendar, and your events appear in Owlgenda
- Reminders 1 day and 2 hours before, which you can change, with Done and Snooze buttons
- A warning when many things are due close together
- Home screen widget

**School**
- Colour-coded subjects and a weekly class timetable
- Import a class schedule from an `.ics` file
- Grades with weighted categories, on your school's own scale
- Streaks and on-time stats

**Your data**
- Works offline, with no account needed, no ads and no tracking
- Backup file you can keep anywhere
- Optional Google sign-in keeps assignments, subjects, grades and settings the same on all your devices. Photos stay on the phone

## Install

1. On your Android phone or tablet (Android 8.0 or newer), open the [latest release](../../releases/latest).
2. Download `Owlgenda.apk` and open it.
3. If Android asks, allow your browser to install apps.

After that, Owlgenda tells you when there is a new version and installs it if you agree.

## Built with

Kotlin, Jetpack Compose, Room, WorkManager, Jetpack Glance and biweekly.

## Build it yourself

You need JDK 17 or newer and the Android SDK.

```
./gradlew assembleDebug        # builds the app
./gradlew testDebugUnitTest    # runs the tests
```

## Feedback

Ideas and bug reports are welcome in [Issues](../../issues).

## License

No license is given. You can read the code here, but all rights are reserved.
