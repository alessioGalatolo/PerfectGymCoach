# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

Elevate Fitness (formerly PerfectGymCoach) is a Material 3 Expressive gym workout tracker with a Wear OS companion. Package / applicationId: `agdesigns.elevatefitness` (debug builds add the `.debug` suffix and are named "EF (Debug)", so they install side by side with release). License: GPLv3.

## Build Commands

```bash
./gradlew assembleDebug            # all modules
./gradlew :app:assembleDebug       # phone only
./gradlew :wear:assembleDebug      # watch only
./gradlew assembleRelease          # R8 minify + resource shrinking enabled for app and wear
./gradlew lint
```

Tests:

```bash
./gradlew :app:testDebugUnitTest                                   # JVM unit tests (volume/load rules)
ANDROID_SERIAL=emulator-5554 ./gradlew --no-configuration-cache :app:connectedDebugAndroidTest
```

The instrumented tests (`app/src/androidTest`) cover the schema migrations from every exported schema, the data migrations (`ExerciseDataMigrator`), backup/restore and the drawing of the widgets; they use their own databases and DataStores, never the app's. `--no-configuration-cache` is needed because the test manifest task can't be cached. Set `ANDROID_SERIAL` so the tests don't also run on a connected phone. UI changes still need checking on a device/emulator.

Dependency versions live in `gradle/libs.versions.toml`; check the inline comments there before bumping (several versions are pinned on purpose). `app` targets SDK 36 on purpose (see the comment in `app/build.gradle.kts`). Only `app` uses the alphas of Compose (`compose-bom-alpha`, which need compileSdk 37.2), for the scrollbars that can be dragged: `shared` and `wear` stay on the stable BOM. All modules compile with JVM target 17. The app module enables the `-XXLanguage:+ContextParameters` compiler flag, which the navigation entry builders use (`context(sharedTransitionScope: SharedTransitionScope)`).

## Modules

- **app**: phone app (minSdk 26). Uses Firebase Crashlytics only (`app/google-services.json`), gated by the "Send crash reports" preference; Analytics was removed on purpose (it pulls in ad-ID permissions).
- **wear**: Wear OS app (minSdk 30). UI lives under `presentation/` (not `ui/`). Has its own small Room DB (`ExerciseParamsEntity`) and DataStores for calibration and permissions.
- **shared**: code used by both: protobuf definitions (`shared/src/main/proto/*.proto`), DataStore serializers, enums (`SetType`, `Equipment`, `BarbellType`), `SmartRestParams`, data-layer helpers, and shared string resources.

## Architecture

### Phone ↔ watch communication (Horologist Data Layer + gRPC)
All phone/watch sync goes through Horologist's `WearDataLayerRegistry`:
- **State** is pushed as proto DataStores (`WorkoutStaticData`/dynamic data in `workout.proto`, media in `media.proto`), with serializers in `shared` registered in `app/.../di/DataLayerBindings.kt` and on the wear side.
- **Events/RPCs** use gRPC services defined in the protos. The phone hosts `WorkoutService`, `MediaService`, and `PhoneInfoService` (implemented in `app/.../service/Wear*DataService.kt`, `PhoneInfoService.kt`). The watch hosts `WorkoutWearService` and `WearInfoService` (`wear/.../service/`). Clients are coroutine stubs created with `registry.grpcClient(...)` and injected (Metro on the phone, Hilt on the watch).
- Images (exercise and media artwork) are sent as DataClient Assets via `shared/.../BitmapDataStoreHelper.kt`.
- Adding a new phone↔watch interaction usually means editing the `.proto` in `shared`, then implementing both the server side and the client call.

Phone-side workout state shared with the watch is handled by `PhoneWorkoutRepository`. The ongoing workout also runs `WorkoutForegroundService` and a progress notification (`NotificationService`).

### Widgets (Remote Compose)
- **Phone** (`app/.../widget/`): "Next workout" and "This week". `WidgetUpdater` (started by `MainApplication`) observes the database, redraws the widgets and pushes `WidgetData` (`workout.proto`) to the watch. `WidgetContent.kt` has the layouts, `WidgetRenderer.kt` turns them into `RemoteViews`: a document played by the launcher on Android 16+, a bitmap below it (whole widget is one tap target, so no start button). Disabled below Android 10 (`@bool/widgets_supported`), where the library does not run.
- The player of Android 16 is older than the library and fails only when drawing. Do not use `background(color, shape)` or `background(painter)` (infinite recursion: use `clip` + `background(color)`, and `RemoteCanvas` for icons), themed colors (not drawn: on Android 16 there is a light and a dark document, picked by `layout`/`layout-night`), text overflow (no ellipsis: see `ellipsize`) or overlapping clickables (all of them run). Android 17 instead throws when a document is nested in other views, so there it is a single document with the themed colors of the system palette (`createThemedRemoteColor` with color resources: the variant with two colors is not drawn properly). Test on both versions. `WidgetRendererTest` draws every size and state; its drawings are in the app's `files/widgets`.
- **Watch** (`wear/.../widget/`): a Glance Wear widget (small and large; a tile on older versions) that reads the last `WidgetData` item, so it works without the phone. Newer renderers also apply the wide font of the theme, which emulators do not show: use `regularWidth()` on text styles. "Start" opens `WearActivity`, which checks with the phone before starting the program.

### AI coach (Gemini Nano, ML Kit Prompt API)
`OnDeviceAiRepository` writes a summary of generated plans and a recap of finished workouts (a smart feature, off by default, Gemini Nano 3 and 4). The model draws wrong conclusions from raw numbers, so `utils/AiCoach.kt` (pure Kotlin, `AiCoachTest`) decides what happened and what to advise (`nextTimeAdvice`), and the prompt only asks to put it into words; answers with made up numbers or missing guidelines are asked for again.
- The Play Store translates the app to languages that are not in the repository: never hardcode the list (`isTranslated` checks the strings) and never look for words in the answers, only at their structure.
- It writes best in English: in any other language the user has to accept a warning to turn it on, and again if the language changes later (`OnDeviceAiLanguageCard` in the AI coach page of the "You" tab, the dialog of `OnDeviceAiLanguageCheck`; nothing is written until then).
- Nano 3 was only tried through Gemma 3n E2B, the closest open model: it can write the whole list again (`dropRepeatedList`).
- Never download the model without the user knowing and agreeing: `downloadModel()` is only called when `OnDeviceAiDownloadDialog` is confirmed (AI coach page, and the `OnDeviceAiMissingModelCard` the plan and recap screens show instead of the summary), not to retry, warm up or after restoring the preferences.
- AICore only works for the app in the foreground (error 30 otherwise, e.g. a workout finished from the watch with the phone locked): the plan and recap screens call `ensure...Summary` on resume to write what is missing.
- Naming a word in a prompt to forbid it makes the model use it.
- `androidTest/.../ai`: `OnDeviceAiTest` runs the real model (skipped without Gemini Nano, the phone must be unlocked), `AiEvalTest` dumps the prompts of `AiScenarios` and runs any requests pushed to `files/ai-eval/requests.json`, to try prompts without rebuilding. On a personal phone install the APKs with `adb install -r` and use `am instrument`: `connectedAndroidTest` uninstalls the debug app and its data.

### Navigation (Navigation 3, custom navigator)
The project does **not** use Compose Destinations or NavController. It uses Navigation 3 with a custom `DestinationsNavigator` (`ui/navigation/DestinationsNavigator.kt`):
- Routes are Kotlin classes implementing `Route` / `TopLevelRoute` (defined in `TopLevel.kt`, `DeepScreens.kt`, `BottomBar.kt`). `BOTTOM_BAR_ROUTES` are the top-level tabs.
- The navigator keeps one back stack per top-level route and exposes `backStack` (all entries, so hidden stacks keep their state) and `visibleBackStack` (what `NavDisplay` shows).
- The stacks are saved with the activity, so the same screens are open after Android closes the app (e.g. when a permission is removed). Only `SavedRoute`s are: a stack ends before the first route that is not one, and nothing is saved during a workout (Home offers to resume it). Make a new route a `@Serializable` `SavedRoute` if it only holds ids and small values and its screen has no unsaved input, results or work that runs on open. Never put a view model in a route.
- Screen results use `ResultKey<T>` (e.g. `AddExerciseDialogDestination.ADDITION_OUTCOME_KEY`).
- `RootGraph.kt` wires up `NavigationSuiteScaffold` (bar or rail depending on window size), the FAB/primary action per screen, and adaptive scene strategies (list-detail and supporting pane, plus `utils/SceneStrategies.kt`). Entries are marked for panes through metadata (`DETAIL_PANE_METADATA_KEY`).
- Deep links are matched in `DeepLinkMatcher.kt`.
- The "You" tab (`ui/screens/profile/`, still `Profile*` in the code) is a list of pages: add settings to the right `ProfilePage`, not to the tab itself. Pages use one route (`ProfilePageDestination`) and the view model of the tab (`sharedProfileViewModel()`, scoped to the activity), so exports and restores go on when a page is closed.

### Large screens, foldables and desktop
The app follows the adaptive quality guidelines up to tier 1. Look for what Compose provides before writing something new. In a new screen:
- Lists: `Modifier.verticalScrollbar(state)`. Icon-only buttons: wrap them in `LabelTooltip`. Cards with actions: the same actions in a right-click menu (`Modifier.contextMenu` + `ContextMenu`).
- Keyboard shortcuts are all in the `Shortcut` enum (Android lists them with Meta+/): use `OnShortcut`, or `Modifier.onShortcutPreview` if it has Enter, which Compose uses to press what has the focus.
- Panes can be resized (`PaneDragHandle`): decide the layout from the size of the pane, not of the window. Images use `heroImage`, lists `readableContentPadding`.
- The app can have several windows (`openNewWindow`), but the workout is only in one: `isWorkoutInOtherWindow` shows that one instead. `MainActivity` is singleTop, so a window can only be added through `NewWindowActivity`.
- The workout also has a layout for half-folded phones (`TabletopPanes`), picture-in-picture and full screen (`pictureInPictureAction`, `fullscreenAction`): they are in the menu of the exercise, keep the image free of buttons.
- Back and close buttons of screens: `NavigateUpButton`, which hides when the title bar of the window has its own back button (desktops up to Android 14, apps can't remove it). Bar icons: `setDarkStatusBarIcons`, which also colors the buttons of that title bar. Keep content out of `WindowInsets.captionBar` (`statusBarsPadding` does not include it).
- To test a mouse below Android 15 use a virtual one (`adb shell uinput -`): `input mouse` has no wheel and does not press the button.
- Emulators report a fold only with `adb shell settings put global display_features "'hinge-[0,1318,1080,1319]-half-opened'"` (bounds of the hinge in px), not with the hinge sensor alone.

### MVVM / state
Screens under `ui/screens/<feature>/` pair a composable with a view model that exposes a `StateFlow` of a state data class and takes UI actions through `onEvent(SomeEvent)`, where `SomeEvent` is a sealed class.

Repositories in `app/.../data/`: `Repository` (main DB access), `PhoneWorkoutRepository` (active workout plus watch sync), `PreferenceRepository` (DataStore prefs), `SearchesRepository`, `BackupRepository`, `AutoBackupRepository`, `HealthConnectRepository` (exports workouts to Health Connect), `MediaPlayingRepository` (media controls mirrored to the watch, fed by `NotificationListener`).

### Dependency injection
The phone app uses **Metro** (a compiler plugin, chosen because it also works on iOS), the watch app still uses Hilt.
- `di/AppGraph.kt` is the only graph (`AppScope`), created by `MainApplication.graph`; `di/DataLayerBindings.kt` adds the communication with the watch. The only `Context` in it is the application. Classes with `@Inject` need nothing else: write a `@Provides` only for what needs code to be created. Use `@SingleIn(AppScope::class)` for a single instance.
- View models have `@Inject`, `@ViewModelKey` and `@ContributesIntoMap(AppScope::class)`, and screens get them with `metroViewModel()`. Without the last two it compiles and crashes when the screen opens.
- Classes created by Android (activities, services, workers, widgets) read what they need from `Context.appGraph`: add a property to `AppGraph` if it is missing.

### Database
Room `WorkoutDatabase` (`data/db/WorkoutDatabase.kt`), **currently version 21**, with 10 entities: WorkoutPlan, WorkoutProgram, ProgramExercise, Exercise, ExerciseRecord, WorkoutRecord, WorkoutExercise, WorkoutAchievement, Gym, BodyWeight. The current body weight is still in the preferences: change it only through `HealthConnectRepository`, which also writes the history. Deleted weights are only hidden, or Health Connect would bring them back. Achievements (PRs, milestones) are computed once in `Repository.computeWorkoutAchievements` when a workout finishes (logic in `utils/Achievements.kt`) and never recomputed. Exported schemas are in `app/schemas/`. Migrations are hand-written `MIGRATION_x_y` objects listed in `ALL_MIGRATIONS`. To change the schema, bump `version`, add a migration to `ALL_MIGRATIONS`, commit the newly exported schema JSON and run the migration tests. Data changes that need context (e.g. resource lookups) go in `ExerciseDataMigrator` as a step gated on its own data version (`LATEST_DATA_VERSION`), which is stored in the old `settings` DataStore (`context.dataStore`), not in the `app_prefs` one the graph provides. Restoring an older backup lowers it so the later steps run again: steps must be idempotent. Built-in exercise names are matched by English name only for the oldest databases: when renaming one in English, add the old name to `LEGACY_EXERCISE_NAMES`. Built-in exercises are seeded from `InitialExerciseData.kt` in the DB `onCreate` callback.

### Backups
- A backup is one zip with the database and the settings (`DatabaseBackupManager`). `restore` finds the kind of file from its content and must keep accepting the separate `.db` and `.json` files of older versions: with only one of the two it restores nothing and the page asks for the other (`RestoreResult.Incomplete`).
- **Google backup** (Android Auto Backup) includes everything except what `backup_rules.xml` (up to Android 11) and `data_extraction_rules.xml` (Android 12+) exclude: keep the two in sync. Over 25 MB nothing is backed up, so exclude new files that can get big.
- **Automatic backup**: `AutoBackupRepository` writes the same file as a manual export to a folder chosen by the user, `AutoBackupWorker` (WorkManager) runs it. Its preferences (`PrefKeys.autoBackupKeys`) only make sense on one phone: exports leave them out and imports keep them. Only files matched by `AutoBackupFile` (the names of older versions too) may be deleted from the folder.

## Conventions

- User-facing strings belong in resources, including plurals. Locales are default (English) and Italian (`values-it`); add both when adding a string. Strings used by both apps go in `shared/src/main/res`.
- Icons are Material Symbols **Outlined** (weight 400, 24dp) vector drawables in `shared/src/main/res/drawable`, named `ic_<symbol_name>` (unfilled) and `ic_<symbol_name>_filled` (FILL 1). Use them via `painterResource(sharedR.drawable.ic_x)` (`import agdesigns.elevatefitness.shared.R as sharedR`) and pass icons around as `@DrawableRes Int`. Do not use `androidx.compose.material.icons` (removed). Download new ones from `https://raw.githubusercontent.com/google/material-design-icons/master/symbols/android/<name>/materialsymbolsoutlined/<name>[_fill1]_24px.xml`, then remove the `android:tint` attribute and use a black `fillColor`. Use the filled variant only for selected nav items, on/off toggles in the "on" state, status indicators (`check_circle`, `circle`), heart rate (`favorite`) and media transport controls. Keep one symbol per concept: volume = `weight`, body weight = `monitor_weight`, calories = `local_fire_department`, streak = `whatshot`, workout duration = `schedule`, rest/set timers = `timer`, sets = `repeat`, records = `trophy`, current plan = `push_pin`, dumbbell equipment = `exercise`.
- Accessibility: give an icon a `contentDescription` only when it is the only label of something actionable or meaningful (icon buttons, icon-only FABs). Use `null` when text next to it, a button or menu label, a dialog title, or the component's own state (navigation items and chips announce "selected") already says it: otherwise TalkBack reads it twice.
- Weights are stored per load and without tare. Use `loadsPerSet`/`totalLoad`/`computeVolume` (`utils/StatsUtils.kt`) instead of re-deriving the barbell/dumbbell ×2 rule (two-cable exercises also count twice).
- Health Connect: every permission is optional and can be granted alone, "connected" means any of them. Read them through `HealthConnectRepository.getStatus()` (`HealthConnectStatus`), again on every resume: they can change from the settings of Health Connect. Never turn the "Sync body weight" preference off because a permission is missing. `READ_HEALTH_DATA_HISTORY` (weights from more than 30 days before connecting) does not exist in older versions of Health Connect: get it from `pastDataPermissions`. Request permissions only with `rememberHealthConnectRequester`, at the top of a screen (not in a lazy item): it explains them first, and offers the settings when Health Connect silently refuses to ask (a permission denied twice blocks the whole request).
- Experimental features (e.g. HR-based smart rest) are gated behind "developer options" / smart-feature preferences that are passed to the watch through `WorkoutStaticData` flags.
