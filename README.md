<p align="center"><img src="docs/banner.png" alt="Panelark" width="100%"></p>

# Panelark for Android and iPhone

Shows app screens that your team designs and publishes with [Panelark](https://github.com/msherazsadiq/Panelark). Change layouts, text, colors and navigation in an app people already have, without a new store release.

Screens arrive as signed data and are drawn with native Compose components. No code is downloaded and there is no web view.

![The same screens on Android and iPhone, light and dark](docs/phones.png)

> Version 0.1. The library is new and not on Maven Central yet.

## Use it

```kotlin
val panelark = PanelarkClient(
    serverUrl = "https://panelark.mycompany.com",
    projectId = "plant-shop-x7k2",
    publicKey = "MFkwEwYHKoZIzj0C…",
    dataBaseUrl = "https://api.mycompany.com",
) {
    source("products.list", get("/products"))
    endpoint("order.create", post("/orders"))
}

setContent { PanelarkApp(panelark) }
```

Or show one screen inside your own app:

```kotlin
PanelarkScreen(panelark, screen = "offers")
```

## Add it to an app

Until the first release on Maven Central, build it once on your computer:

```bash
./gradlew :panelark-compose:publishToMavenLocal
```

Then add `mavenLocal()` to your repositories and:

```kotlin
implementation("com.panelark:panelark-compose:0.1.0")
```

It needs Android 7 (API 24) or newer, compileSdk 37 and Kotlin 2.4. On iPhone it works through Compose Multiplatform.

> Making screens needs only [Panelark](https://github.com/msherazsadiq/Panelark). Its demo app already contains this library. Use this repository to read or change the library.

## Run the example app

1. Open this folder in Android Studio 2025.3 or newer and wait for the sync.
2. Choose **androidApp** and a device, then press **Run**.
3. Scan a preview code from the editor, or put your project's values in `app/src/commonMain/kotlin/com/panelark/demo/PanelarkConfig.kt`.

For iPhone, open `iosApp/iosApp.xcodeproj` in Xcode and press **Run**.

## What is where

| Folder | What it holds |
| --- | --- |
| `sdk/` | The library, published as `com.panelark:panelark-compose` |
| `sdk/src/commonMain/…/core` | Reading, checking and running screens. No drawing |
| `sdk/src/commonMain/…/ui` | The 20 components |
| `app/` | The example app, shared by both phones. It also opens previews |
| `androidApp/`, `iosApp/` | The Android and iPhone starts of the example app |

## Build and test

```bash
./gradlew :panelark-compose:testAndroidHostTest   # library tests
./gradlew :androidApp:assembleDebug               # example app
./gradlew :panelark-compose:iosSimulatorArm64Test # iPhone tests, on a Mac
```

To make a release, read [RELEASING](RELEASING.md).

## License

[Apache License 2.0](LICENSE). The name and logo have [their own rules](TRADEMARKS.md).
