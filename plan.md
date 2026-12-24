# Owlgenda: plan

The single source of truth for this app. If code and this file disagree, this file wins.
To change a decision, edit this file first, then the code.

Status: **version 1.0.0, 2026-12-24. All phases built.**

## 1. What it is

An Android app that keeps track of school assignments and shows them together with the calendar
already on your phone.

**Main loop:** add an assignment in seconds → see it next to your classes and events → get reminded
in time → mark it done → record the grade.

**For:** students. Installed directly as an APK. No ads, no tracking. An account is optional.

## 2. Decisions

"Chosen" was picked by the user. "Proposed" is a sensible default that the user can still change.

| Topic | Decision | State |
|---|---|---|
| Name | Owlgenda | Chosen |
| Icon | Calendar owl, `design/icon.svg` | Chosen |
| Calendar | The phone's own calendar, two-way | Chosen |
| Assignment details | Priority, type, checklist, notes, links, photos, repeating | Chosen |
| Reminders | 1 day and 2 hours before, editable, with Done and Snooze | Chosen |
| Easy extras | Quick add by typing, widget, swipe actions, share into the app | Chosen |
| School tools | Coloured subjects, class timetable, grades | Chosen |
| Grades | Weighted categories, any scale | Chosen |
| More | Busy-week warning, class schedule import, streaks and stats | Chosen |
| Data | Same as PomoCard: on the phone, backup file, optional Google sign-in with sync | Chosen |
| Updates | In-app updater using GitHub Releases | Chosen |
| Themes | Light and Dark, in the icon's colours | Chosen |
| License | None. The code can be read, but all rights are reserved | Chosen |
| App ID | `com.owlgenda` | Proposed |
| Devices | Android 8.0 and up, phones first, must also work on tablets | Proposed |
| Language | English | Proposed |

## 3. Features in version 1

### 3.1 Assignments
- Title, subject, due date and time. Only the title and due date are required.
- **Type:** homework, quiz, exam, project, other. **Priority:** low, medium, high.
- **Checklist:** small steps with a progress bar.
- **Notes, links and photos.** Photos come from the camera or Android's photo picker and are copied into the app.
- **Repeating:** every day, chosen weekdays, or every few weeks, until a date. Each repeat can be done or
  changed by itself. Editing asks: only this one, or this and later ones.
- List grouped as Overdue, Today, This week, Later and Done. Filter by subject, type and priority. Search.
- **Swipe** right to finish, left to snooze or delete. Always with Undo. The same actions are in a menu, so
  nobody has to swipe.

### 3.2 Quick add
- Type `Math worksheet Friday 5pm` and the app fills in subject, title, date and time.
- Shows what it understood before saving, and every part can be corrected.
- Works offline with simple rules, no AI. A date it can't read is left empty, never guessed.
- **Share into Owlgenda:** share text, a link or a photo from another app to start a new assignment.

### 3.3 Calendar
- Month and week views showing assignments, classes and events from the phone's calendar.
- **Out:** each due date is added to the one calendar the user picks. Changing or deleting the assignment
  changes or deletes its event.
- **In:** events from the calendars the user ticks are shown but never edited.
- **Moved in the calendar app:** Owlgenda notices and asks whether to use the new time.
- Owlgenda only ever changes events that it made.
- Uses Android's built-in calendar storage, so it works with Google, Samsung and other calendars that sync to
  the phone. No separate login.
- Asks for calendar permission only when the user turns this on. If refused, everything else still works.
- **Known risk:** with sync on, two phones could both add the same event. Each event carries the assignment's
  ID, and the app looks for it before adding. Test this early in phase 4.

### 3.4 Reminders
- By default 1 day and 2 hours before. Defaults can be changed in Settings and per assignment.
- **Done** and **Snooze** (1 hour, tonight, tomorrow) are on the notification itself.
- Nothing is sent for finished work. Reminders are set again after a restart, an app update, or a time zone change.
- Settings shows a warning with a fix button when Android is blocking notifications.
- **Busy-week warning:** a notice when 3 or more things are due within 2 days. The number can be changed.

### 3.5 Subjects and timetable
- Each subject has a name, colour, teacher and room. Colour always comes with the name, never alone.
- Weekly timetable with class days, times and room, and a start and end date for the term.
- Home shows today's classes next to what is due.
- **Import an `.ics` file** from a school site. The app shows what it found and the user picks what to keep:
  classes go to the timetable, due dates become assignments. Importing the same file again does not make copies.

### 3.6 Grades
- Each subject has categories with weights, such as quizzes 30%, exams 40%, projects 30%.
- Scores are entered as points, such as 18 out of 20, by hand or when finishing an assignment.
- Categories without scores yet are left out, and the rest are scaled up. The screen says the grade is
  "so far". Weights that don't add up to 100% show a warning.
- Shown as a percent or on the school's own scale, using a table the user edits. Works both when higher is
  better and when lower is better (such as 1.0 to 5.0).

### 3.7 Streaks and stats
- Finished on time per week, on-time percent, and work per subject.
- **Streak:** assignments in a row finished on time. Days with nothing due never break it.

### 3.8 Home screen widget
- What is due next, with a **+** button. Several sizes, in light and dark.

### 3.9 Backup, account and sync
- Works fully offline and without an account.
- **Backup file:** everything, photos included, in one file saved wherever the user likes. Restoring checks the
  file first and asks before replacing anything.
- **Optional Google sign-in** syncs assignments, subjects, timetable, grades and settings between devices.
- If the same thing changed on two devices, the newest edit wins.
- **Not synced:** photos (they stay on the phone and in backup files), phone calendar events, and which calendars
  are ticked.
- Settings has **Sync now**, **Sign out** and **Delete account and cloud data**.
- Runs on Supabase's free plan, reusing PomoCard's design with a **separate** database.

### 3.10 App updates
- Looks for a new GitHub release when opened and about every 12 hours. Shows what changed, then **Update now** or **Later**.
- The download is checked against its fingerprint. Android only accepts an app signed with the same key.

## 4. Screens

0. **Welcome:** continue with Google, or use without an account. Then add subjects, or skip
1. **Home:** today's classes, what is due, busy-week warning
2. **Assignments** → **Details** → **Edit**
3. **Calendar:** month and week
4. **Subjects** → **Subject:** its assignments, timetable and grades
5. **Settings:** calendar, reminders, theme, account, backup, import, updates

Stats open from Home. Bottom bar: Home, Assignments, Calendar, Subjects. A **+** button is on the first three.

## 5. Look

Starting point from the icon. Final colours, fonts and spacing are recorded here after the mock-up is approved.

| Use | Colour |
|---|---|
| Forest green, main | `#1F5C4D` |
| Cream, paper | `#FFF6E0` |
| Amber, eyes | `#F4B13E` |
| Orange, due | `#E4653A` |

- Text contrast at least 4.5:1 in both themes. Tap targets at least 48 dp.
- Works with 200% text size and TalkBack. Respects "remove animations".
- Layout follows the window size: small phone, phone on its side, foldable, tablet both ways.

## 6. Privacy and safety

- Without an account, nothing leaves the phone except the update check, and whatever the user's own calendar
  app syncs.
- With an account, the items listed in 3.9 are stored in Supabase. The Welcome screen says so.
- Every database table only lets a person read and write their own rows, proven by automated tests.
- Events read from the phone's calendar are never stored, synced, or put in the backup file.
- Shared text, imported files and backups are checked and size-limited before use.
- Android's automatic cloud backup is off. Signing keys and secrets never go in this repo, which is public.

## 7. How it is built

- **Kotlin + Jetpack Compose**, starting from PomoCard's build setup, which already works on this PC.
- **Room** for data, **SharedPreferences** for phone settings, **WorkManager** for sync and update checks.
- **AlarmManager** for reminders, so they arrive on time.
- **CalendarContract** (part of Android) for the phone's calendar.
- **Jetpack Glance** for the widget.
- **Supabase and Google sign-in** for sync, adapted from PomoCard.
- `.ics` reading: compare existing libraries before writing any code for it.
- Date reading, grade maths, repeats and streaks are plain Kotlin with no Android parts, so they are easy to test.
- Tests come first. Goal: at least 80% covered overall.

## 8. Phases

Each phase ends with something that works and is checked on the emulator.

- [x] **0. Setup:** name, icon, folder, plan, public GitHub repo
- [x] **1. Mock-up:** phone-sized pictures of the main screens. Built on the go-ahead of 2026-12-24, and the look can still change
- [x] **2. Core:** project, subjects, assignments, checklist, notes, photos, list, swipe, repeating
- [x] **3. Reminders:** notifications, Done and Snooze, restart handling, busy-week warning
- [x] **4. Calendar:** month and week views, two-way phone calendar
- [x] **5. Fast adding:** quick add, share into the app, widget
- [x] **6. School tools:** timetable, `.ics` import, grades, streaks and stats
- [x] **7. Backup and updates:** backup file, in-app updater
- [x] **8. Account and sync:** Supabase project `Owlgenda` (Singapore, free plan) and Google Cloud project `owlgenda`. The Google project stays in Testing mode: apps that only ask for name, email and profile are open to everyone ([rules](https://support.google.com/cloud/answer/15549945)). Asking for anything more ends that. `supabase/tests/privacy.sql` passes
- [x] **9. Release 1.0:** signing key, screenshots, release notes. **Still open:** a real Google sign-in with sync, and a test on a real phone

## 9. Needs the user

- Say what to change about the look, if anything.
- Test on a real phone, because battery savers can delay reminders and the emulator can't show that.
- Keep a safe copy of the signing key. Without it, installed apps can't be updated.

**Keeping the database awake:** Supabase pauses unused free projects after about a week. A scheduled GitHub job
(`.github/workflows/keep-awake.yml`) makes a tiny request every two or three days. GitHub switches such jobs off in public
repos after 60 days without activity, and emails first. Turn it back on in the repo's Actions tab.

## 10. Later, not in version 1

Photo sync, focus timer, group projects, direct Google Classroom or Canvas connection, more languages,
iPhone version.
