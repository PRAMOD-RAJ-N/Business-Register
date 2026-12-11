# Daily Notes (Business Book)

Shown on the phone as **Daily Notes** for privacy (package id unchanged, so updates keep data). Recent-apps preview is hidden and screenshots are blocked.

Offline personal daily business register for Android (Kotlin, Jetpack Compose, Room).

- Balance = Business − Expenses; Online (all non-cash accounts: UPI, card, bank transfer…) + Cash must equal Balance; difference shown as Short/Excess.
- Other payment types (Party amount, Scale coin, …) are recorded separately with monthly totals.
- Payments tab: record money paid from a UPI account or Cash; per account Remaining = Collected − Paid (per month).
- Expenses tab (Expense register): monthly expense names from Settings (Vegetable, Gas, Ration…), each with its own payments and total, plus one-off "Other expenses"; paid with one or more payment options (split allowed). Independent of other tabs.
- Payment options (Settings): Cash, UPI, Online transfer, Card, Cheque, Other by default; add your own, rename, turn off, reorder. Used by the Expenses tab (nothing ticked by default; you choose each time), daily expense details and the optional "Paid by" on payments. "Default for daily expense details" in Settings picks which option new detail lines start with (Cash until changed; falls back to Cash if the chosen one is turned off).
- Home "+ Add" button: one menu to add Today's entry, an entry for another day (opens a date picker), a payment, or an expense (pick the expense name first, or "Other expense").
- Date pickers show a green dot under days that already have data (daily entry, payments, Expense Register; anything recorded in the Day-wise report), with a count for the month; today is ringed and dates outside "Keep data for" are greyed out.
- Cash on the daily entry auto-fills as Balance − all UPI and can be corrected.
- Expense details (optional): on the daily entry, "Add in detail" adds lines such as Ration 5000, Water 125 (any number of lines), each with an optional "Adv" (advance) tick; while details exist the day's Expenses total is their sum. Advance lines are highlighted in the Day-wise report with an Advance total.
- Day-wise report (Month tab > "Day-wise report"): pick a date on the calendar to see that day's entry, expense details (or a note that none were added), online/cash/difference, other payments, payments and Expense Register entries. View only.
- Month, Payments and Expenses reports can be shared or downloaded as PDF.
- Multiple businesses: each business has its own database (entries, payments, expenses, accounts). The business list opens after the locks; existing data becomes "My Business".
- Business password (optional) asked after the phone lock; encrypted backup/restore of all businesses (AES-256, protected by the business password) from App settings.
- Keep data for 2 months or more (no upper limit), set per business in Settings (default 2 = current + previous month); older entries are deleted automatically, with a warning showing what will be deleted when the setting is reduced. "Keep all data" turns automatic deletion off; month lists then go back to the oldest record.
- No internet permission, no cloud backup. All data stays on the phone.
- Developed by Vayuntra Technologies (Imagine. Engineer. Evolve.). Developer details live in `Branding.kt` and are shown in App settings > About and on the lock screens. Support: vayuntra.support@gmail.com

## Build
Requires JDK 17+ and the Android SDK (path in `local.properties`).

    gradlew testDebugUnitTest     # unit + Robolectric scenario tests (data, ViewModels, UI flows); no phone needed
    gradlew assembleDebug         # test APK: app/build/outputs/apk/debug/app-debug.apk

The test build installs as "Daily Notes (Test)" with its own separate data.

## Install on phone over USB
1. Phone: Settings > About phone > tap "Build number" 7 times; then Developer options > USB debugging ON.
2. Connect USB, allow the prompt on the phone.
3. `C:\Android\sdk\platform-tools\adb install -r app\build\outputs\apk\debug\app-debug.apk`
