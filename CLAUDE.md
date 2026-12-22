# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

zSMTH-Android is an open-source Android client for the Tsinghua BBS (水木社区 / newsmth.net). It is a Java-based Android application using Retrofit2 + OkHttp3 + RxJava2 for networking, Jsoup for HTML parsing, Fresco/PhotoView for images, and RecyclerView-based lists.

Root Gradle modules: `app` (the application), `multiple-images-selector` (image picker library), and `device_model_to_marketing_name` (device signature helper library).

## Build & Development Commands

Requires JDK 17 (per CI) and the Android SDK configured in `local.properties` (`sdk.dir`).

```bash
# Debug build
./gradlew assembleDebug

# Release build (signed with app/zsmth.release.jks; outputs app/build/outputs/apk/release/zSMTH-release-v<date>.apk)
./gradlew assembleRelease

# Run unit tests (currently no test sources exist under app/src/test)
./gradlew testDebugUnitTest
# Single test
./gradlew testDebugUnitTest --tests "com.zfdang.zsmth_android.SomeTest.methodName"

# Lint (lint.abortOnError is false, so lint failures do not fail the build)
./gradlew lint
```

Build config: AGP 7.4.2, Gradle wrapper 8.9, compileSdk 31, targetSdk 29, minSdk 17, Java 8 source/target compatibility. `versionCode` is derived from `git rev-list HEAD --count + 100`, so a full git history is required (CI uses `fetch-depth: 0`). `versionName` is the current `yy.MM.dd` date. Responses parsed by Jsoup can be inspected in `responses/` (sample HTML fixtures, not automated tests).

## Architecture

### App initialization and global state
- `com.zfdang.SMTHApplication` initializes singletons in `onCreate()`: `SMTHHelper` (network), `Settings`, GEODatabase (IP lookup, `assets/databases/qqwry.db`), MobSDK, Umeng analytics, Fresco (using `SMTHHelper`'s OkHttpClient), and night mode via `AppCompatDelegate`.
- Global runtime state lives on `SMTHApplication`: `activeUser` (`UserStatus`), `displayedUserId`, `mUserStatusReceiver`, plus intent extra keys such as `BOARD_OBJECT`, `TOPIC_OBJECT`, `MAIL_OBJECT`, `ATTACHMENT_URLS`, `COMPOSE_POST_CONTEXT`.

### Networking and HTML parsing (`newsmth/`)
- `SMTHWWWService` is the Retrofit interface for `https://www.newsmth.net/` nForum endpoints (login/logout, boards, topics, posts, mail, favorites, likes, moderation). Most AJAX endpoints require the `X-Requested-With: XMLHttpRequest` header; several endpoints return HTML fragments/JSON as `ResponseBody`/`Observable<ResponseBody>` and raw `Call`.
- `SMTHHelper` is a singleton owning the configured `OkHttpClient` and `Retrofit` service (`wService`). It sets a desktop browser User-Agent, disables SSL certificate validation, uses a 250 MiB HTTP cache (only large successful responses are cached), and uses `WebviewCookieHandler` as its CookieJar so OkHttp and WebView share cookies (important for the WebView-based login flow).
- `SMTHHelper` contains all Jsoup parsing logic as static `Parse*FromWWW` methods (topics, posts, boards, mails, search results) plus board-list caching with Kryo (`LoadBoardListFromCache`/`SaveBoardListToCache`, `BOARD_TYPE_*`). WWW responses may be GB2312; see `DecodeResponseFromWWW`.
- Image URLs from SMTH can be protocol-relative or relative; always run them through `SMTHHelper.preprocessSMTHImageURL()`, which also switches between the SMTH direct host and CDN based on `Settings.isImageSourceCDN()`.
- Models in `models/` (`Board`, `Topic`, `Post`, `Mail`, `ContentSegment`, etc.) are plain data classes shared between parsers and UI adapters.

### Settings
- `Settings` is a singleton SharedPreferences wrapper (`ZSMTH_Config`). Add a setting by defining a key constant and field, loading it in `initSettings()`, and exposing getter/setter; UI preferences are declared in `res/xml/preferences.xml` and wired in `MyPreferenceFragment` (which also handles cache clearing and some preference-dependent behavior).
- Login credentials and login preferences (save info, last login success, user online, verification login mode) are also stored in `Settings`.

### Authentication, session status, and background work
- Login has two paths selected by `Settings.isLoginWithVerification()`: `LoginActivity` performs a direct `ajax_login.json` request (simple login), or launches `WebviewLoginActivity` which loads the web login page so cookies land in the shared `CookieManager` (verification / gesture login). Effective identity is resolved via `wService.queryActiveUserStatus()` (`UserStatus`), with `guest` as the unauthenticated state.
- `services/MaintainUserStatusWorker` is a WorkManager worker (re-enqueued every `SMTHApplication.INTERVAL_TO_CHECK_MESSAGE` = 2 minutes while the app is alive). It refreshes user status, optionally auto-logs in (unless verification login mode is enabled), fills avatar URL, detects new mail/@/reply/like notifications, updates `SMTHApplication.activeUser`, and pushes results to `SMTHApplication.mUserStatusReceiver` for the UI.
- `services/KeepAliveService` is a foreground service that pings a board page periodically via WorkManager to keep the session alive.

### UI structure
- `SMTHBaseActivity` is the base for all activities: manages the progress dialog and applies the user-selected global font scale in `getResources()`.
- `MainActivity` hosts a DrawerLayout/NavigationView and swaps fragments: `HotTopicFragment` (导读), `FavoriteBoardFragment` (收藏), `AllBoardFragment` (全部版面), `MailListFragment` (邮件), and `MyPreferenceFragment` (设置). The drawer header and menu update from user status via `UserStatusReceiver`.
- Navigation flow: board -> `BoardTopicActivity` (topic list) -> `PostListActivity` (posts, including images/attachments, actions like reply/edit/like/forward/delete/moderation) -> `ComposePostActivity`; mail list -> `MailContentActivity`; fullscreen images via `FSImageViewerActivity` (Fresco + PhotoView, `FSImagePagerAdapter`). Adapters follow the `*RecyclerViewAdapter` naming; list fragments implement the `listeners/On*FragmentInteractionListener` interfaces.
- Shared helpers live in `helpers/` (string/date/regex, file size, GEO DB, endless scroll listener, etc.) and `fresco/` (image wrappers and utilities). UI strings are primarily Chinese in `res/values` with English overrides in `res/values-en`; night-mode resources are under `*-night` directories.
