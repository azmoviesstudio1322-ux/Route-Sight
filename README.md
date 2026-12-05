# RouteSight for Android

## What's new in version 5

- **Dark mode and large text.** Profile → *Display and feedback*: System / Light / Dark theme, a large-text mode (+25%), and switches for vibration and scan sound. Changes apply instantly and are remembered.
- **Vibration feedback.** One short buzz for a correct code or label, a double buzz for a wrong one, on scans and on every confirmation.
- **Hindi (हिन्दी).** Every screen, message and practice question is translated; switch in Profile. A unit test fails the build if any on-screen string lacks a Hindi translation. (The PDF shift report stays in English for head-office records.)
- **Find by shelf code.** Type or scan a location such as `E09` in the Work search to see the products confirmed there now and the transfers heading there next.
- **Shift dashboard.** Profile → *Shift dashboard*: today's handoffs and placements, an hourly chart, average time per stage, transfers waiting longest, undos, corrections, open reviews and handoffs per operator.
- **PDF shift report.** *Export PDF report* on the dashboard writes an A4 report (summary, stage times, every transfer, today's handoffs, corrections and reviews) using Android's built-in PDF engine.
- **Backup and restore.** Profile → *Backup and restore* saves the whole database to a file you choose and restores it on any phone. Files are checked before anything is replaced; older backups are upgraded automatically.
- **Tablet layout.** On screens 840 dp and wider the transfer queue stays on the left while the open transfer shows on the right.
- **Practice.** Generated map questions now slide in like the original set, with a progress bar and an animated map reveal.

## What's new in version 4

- **Live label scanning.** *Scan product label* and the scan icon in the shelf-code field now open an in-app viewfinder (CameraX 1.4). Every frame is decoded on the phone with ZXing; a match beeps and vibrates instantly. A torch button appears on phones with a flash. Camera permission is asked the first time; frames are never stored or sent.
- **Smarter, learning photo search.** Each product can keep up to 5 reference photos. Matching compares colour (HSV histogram), shape (edge-orientation histogram) and layout (difference hash), and shows *Strong / Possible / Weak match* with a score. Tapping **Confirm match** in Photo search saves that photo as a new reference, so recognition improves with use. Existing reference photos are migrated automatically (database version 4).
- **Undo and supervisor correction.** After each confirmation an **Undo** button is available for 15 seconds. Later changes use **Correct last record** in Movement history, which needs a supervisor name and reason. Both reopen the checkpoint and stay in the history and the CSV export.

## What's new in version 3

- **Animated, swipeable interface.** A four-slide introduction on first launch (swipe or tap *Next*), swipe left/right between **Work**, **Floor**, **Photo** and **Profile**, direction-aware slide transitions into and out of every screen, staggered card entrances, counters that count up, and routes that draw themselves on the floor map with a pulsing destination.
- **Label scanning, fully offline.** *Scan product label* checks a printed barcode or QR code before pickup. The scan icon in the location field reads shelf codes. Decoding uses ZXing on the phone, with no Play services and no network. *Show label* renders a printable Code 128 and QR label and saves it as a PNG.
- **Mismatch review.** A wrong shelf code now opens a location check card (assigned vs reported). *Check again* clears it; *Request a review* stores a discrepancy that stays listed in Profile until marked resolved.
- **Photo search scores.** On-device visual matching now shows a similarity percentage for each match. You can also take the photo with the camera.
- **Polish.** Android 12+ splash with an exit animation (backported to Android 8), adaptive and themed launcher icon, edge-to-edge layout, snackbars after each confirmation, and a minified release build.
- **Offline guarantee.** The manifest removes the INTERNET permission, so the app cannot reach the network. Database version 3 adds the reviews table and upgrades existing installs in place.

Test offline: install, turn on airplane mode and run through the steps below.

Open this folder in Android Studio. Install Android SDK Platform 35 and use JDK 17 or newer. Select the app configuration and press Run on an Android 8 or newer phone or emulator. The project uses native Kotlin, Jetpack Compose and SQLite. It works offline after installation.

## Try a transfer

In version 2, **Work**, **Floor**, **Photo** and **Profile** are the main destinations. On wider windows they appear in a side rail. Open **Profile → Edit profile** to set the name and role used on this device. Each new movement stores the display name used at confirmation. Existing movements survive the database upgrade.

1. Open **Work → Cable harness kits**. The route leads from dock A05 to pickup M05.
2. At the shelf, enter **M05** and press **Confirm pickup**.
3. At the staging area, enter **I05** and confirm drop-off.
4. At the destination shelf, enter **E09** and confirm placement. Reopen the transfer to see all three timestamps.
5. Use **Create transfer** to assign your own product and three walkable locations on this floor. The floor runs from A01 in the top left to M09 in the bottom right. Dark squares are racks.
6. In **Floor**, select **Central crossing** to close G05. For an unstarted cable harness transfer the first route increases from 12 to 20 moves. Choose **Open floor** to restore normal routing.
7. **Practice** scores six visual reasoning questions from the original paired-map dataset. Choose **Generate fresh map pairs** for a new six-question session. A direction-aware shortest-path search calculates the answers for each generated pair.
8. In **Work**, choose **Export movement report** to save planned locations, confirmed events and timestamps as a CSV.

## Find products and document handoffs with photos

Open a transfer and choose **Set reference photo**. Pick a close, evenly lit photo with the product filling the frame. In **Photo**, choose a search image. The app ranks up to five transfers by the colour and layout of their reference photos. Inspect the packaging and label, then open the correct transfer to see its last confirmed location and next destination.

At pickup, drop-off or placement, use **Attach checkpoint photo** before confirming. The photo stays with that stage in the movement history. You can replace a pending checkpoint photo before confirmation. The reference photo can be updated separately. Image copies are resized and stored in the app’s private SQLite database. A photo alone does not establish identity or physical location. The app has no gaze sensor or continuous camera tracking.

A location confirmation is an operator report. The ledger records one checkpoint per stage per transfer on this device. Demo transfers refer to product batches, with independent transfer IDs for repeat movements. Scheduled trips affect the floor impact estimate. They do not create extra movement records.

## Design

Work queue → pickup confirmation → staging confirmation → final placement → history.

Each checkpoint is validated against its planned location and route availability inside a SQLite transaction. Ordered stage numbers and the unique transfer-stage key prevent accidental duplicate records. A breadth-first search reconstructs the shortest four-direction path around racks and the selected closure. Baseline and active path lengths drive the detour estimate at 2.5 metres per move. The new staging areas and final bins are sample assignments for this facility.

## Build and verification

Run `gradlew.bat testDebugUnitTest assembleDebug` on Windows or `bash gradlew testDebugUnitTest assembleDebug` on Linux/macOS. The installable debug build is under `app/build/outputs/apk/debug/`. GitHub Actions runs the same checks and publishes the APK as a workflow artifact. Store distribution requires a release signing key.

With a test emulator connected, run `gradlew.bat connectedDebugAndroidTest` to exercise transfer creation, wrong-label rejection, all three confirmations and history after recreating the activity. The workflow also runs this test on a virtual phone.

The Android application includes the demonstration floor, a local transfer ledger, six reference maps and an offline generator for paired reasoning exercises. The original web project's external model evaluation and dataset packaging tools remain separate.
