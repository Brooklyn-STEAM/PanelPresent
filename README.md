<div align="center">

<img src="docs/panelpresent-icon.svg" width="104" alt="">

# PanelPresent

**A full-screen web viewer for Promethean ActivPanels running the XBH Android build, where no
app is allowed to hide the taskbar.**

<img src="docs/screenshot-launcher.png" width="880">

</div>

## The problem

On this firmware the window manager forces the status bar and taskbar to stay visible in every
app, and ignores immersive-mode requests. The cause is in XBH's modified
`com.android.server.wm.DisplayPolicy.updateSystemBarsLw()`: it passes `forcesShowingNavBars`
into `InsetsPolicy.updateSystemBars()`, and that flag is true for everything outside a
hard-coded allowlist of Promethean's own apps. The bars end up owned by a
`PermanentControlTarget`, so a browser asking to hide them is simply ignored. There is no root
on a retail panel, and the relevant overlays and properties are read-only.

So a presentation in Chrome keeps a status bar across the top and a taskbar across the bottom,
and nothing the browser does will change that.

## The approach

Don't ask Android to hide the bars — draw on top of them.

A `TYPE_ACCESSIBILITY_OVERLAY` window sits in a higher display-area layer than Launcher3's
taskbar. PanelPresent registers an accessibility service whose only job is to add one such
window, containing a `WebView` sized to the full display with `fitInsetsTypes = 0`. The bars
are still there; they're just underneath.

The service does nothing else. It requests no window-content access, handles no events, and
reads nothing from the screen.

## What it does

- Presents one page at a time, full screen, over the taskbar and status bar.
- A launcher screen with a URL field and a list of saved sites.
- Home-screen shortcuts: pin a saved site and one tap presents it, skipping the launcher.
- A toolbar you summon mid-presentation, with back, refresh and exit.
- HTML5 and YouTube full-screen video.
- Keeps the screen awake while presenting.
- Optional desktop user-agent, for sites that serve a worse mobile layout.

It is deliberately not a browser: no tabs, no history, no downloads, no file upload.

## Requirements

- JDK 17. Newer JDKs will not run the Gradle version this project pins.
- Android SDK with platform 36 and build-tools 36.0.0, and `adb`.
- An Android 13+ panel that allows sideloading.

The Gradle wrapper is checked in, so a separate Gradle install isn't needed.

## Build

Point the build at your SDK, either by exporting `ANDROID_HOME` or by creating
`local.properties` in the project root:

```
sdk.dir=/path/to/android-sdk
```

Then, with `JAVA_HOME` set to a JDK 17:

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Over Wi-Fi instead of USB: `adb connect <panel-ip>:5555` first.

## Releasing

Pushing a `v*` tag builds a signed release APK and publishes it as a GitHub release.

The version lives in one place: `appVersionName` in `app/build.gradle.kts`. `versionCode` is
derived from it (`1.2.3` becomes `10203`), and the workflow refuses to publish unless the tag
matches that value exactly — first against the source, then against the version the built APK
actually reports. So bump it in the commit you tag:

```bash
# edit appVersionName in app/build.gradle.kts to 1.2.3
git commit -am "Release 1.2.3"
git tag v1.2.3
git push origin main --tags
```

A tag with a suffix, like `v1.2.0-rc1`, is published as a pre-release.

## Home-screen shortcuts

**Add to home** on a saved site asks the launcher to pin it. Tapping the pinned icon goes
straight to the overlay — the launcher screen never draws, because the shortcut targets a
translucent trampoline activity that finishes before it lays anything out.

Each shortcut carries its own copy of the desktop-mode setting, taken when it was pinned, so a
pinned site keeps presenting the way it did on the day it was added.

The trampoline is **not exported**. Pinned shortcuts are started by the launcher through
`LauncherApps`, which launches them as this package, so no other app and no web link can hand
the overlay a URL. Adding a `panelpresent://` scheme or verified App Links would change that,
and would want a host allowlist first.

If the accessibility service isn't bound when a shortcut is tapped — after a force-stop or a
reinstall — the shortcut opens the launcher with the URL already in the box rather than
failing on a blank screen.

## Enabling the accessibility service

The overlay only works once the service is enabled: Settings → Accessibility →
**PanelPresent presentation window**.

## Presenting

Tap **Present**, or tap a saved site. The launcher drops to the back and the page takes the
whole display.

Two ways to bring in the toolbar, both starting in the **top-right corner**:

- **Hold for 1.5 seconds.** A ring fills clockwise as you hold. Lifting early rewinds it.
- **Drag inward** — left, down, or diagonally — past 64 dp, which fires immediately. A short
  wobble or an outward flick does nothing.

<img src="docs/screenshot-gesture.png" width="420" alt="The reveal ring part-filled in the top-right corner of a page">

The ring is timed against the system clock rather than a `ValueAnimator`, because
`animator_duration_scale` is not 1.0 on every panel — at 0.5 the hold would fire in half the
time, and at 0.0 a bare tap would open the toolbar.

| Control | Does |
|---|---|
| **Exit** | Closes the overlay and returns to the launcher |
| **Back** | Goes back in the page's history |
| **Refresh** | Reloads the current page |
| *(middle)* | The current URL, read live from the WebView |
| **Hide bar** | Dismisses the toolbar, leaving the page presenting |

<img src="docs/screenshot-toolbar.png" width="100%" alt="The toolbar: a solid blue band across the top with Exit, Back, Refresh, the live URL, and Hide bar">

The bar hides itself after 8 seconds without a tap; using any control restarts that countdown.
While it's up, the corner hotspot is hidden so the two never fight over the same corner.

Exit sits at the far left, away from the corner the finger just left, so releasing the reveal
hold can't land on it. The toolbar is the last child of the overlay, above the HTML5
full-screen video view, so it stays reachable mid-video.

### If the gesture fails

The overlay covers everything, including the launcher's own Stop button, so there is no way
out by touch:

```bash
adb shell am force-stop org.brooklynsteam.panelpresent
```

A reboot also clears it, since nothing re-shows the overlay on boot.

## Known limits

- **No key events.** The overlay window is `FLAG_NOT_FOCUSABLE`, so it takes touches but not
  keystrokes: a physical keyboard's arrow keys won't advance slides. That same flag is what
  stops an IME being summoned under the overlay, where it would be invisible — on this
  firmware the keyboard draws *below* accessibility overlays. All typing happens on the
  launcher screen.
- **Nothing is preserved on exit.** The WebView is destroyed, so presenting again reloads the
  page from scratch.

## Layout

```
app/src/main/java/org/brooklynsteam/panelpresent/
  MainActivity.kt              launcher: URL field, saved sites, desktop toggle, status
  PresentOverlayService.kt     the accessibility service, the overlay window, the toolbar
  RevealHotspot.kt             the invisible corner target and its progress ring
  PresentActivity.kt           shortcut trampoline: URL in, overlay out, no UI
  Shortcuts.kt                 pinned home-screen shortcuts and their generated icons
  Brand.kt                     colour, type, radius and spacing, from the design system
app/src/main/res/
  drawable/ic_launcher_*.xml   the adaptive icon's foreground and monochrome layers
  mipmap-anydpi-v26/           the adaptive icon
  font/dosis_regular.ttf       display face
  values/colors.xml            the palette
  xml/present_service.xml      accessibility service declaration
  xml/network_security_config.xml
docs/                          logos and screenshots
```

No third-party dependencies: plain `android.app.Activity` and framework views, no AndroidX, no
AppCompat, no Compose. The launcher is built in code rather than from a layout XML.

## Brand

The interface follows the Brooklyn STEAM Center design system: brand blue `#004BB6`, Dosis for
display type, the device's nearest Helvetica for running text, the fixed 6 / 12 / 16 / 24 dp
corner radii, and borders instead of shadows. Display type is set in caps throughout, with one
exception — the app's own name, because the capital in the middle of *PanelPresent* is doing
work that upper-casing would destroy.

The app icon is Lucide's `fullscreen` glyph (ISC licence) on the 108 dp Android adaptive grid,
over a flat brand-blue background layer. Only its stroke weight is changed, from Lucide's UI
weight to roughly 6 dp, which is what an icon this size needs. Dosis ships under the SIL Open
Font License.

<div align="center">
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/steamctr-primary-white.svg">
  <img src="docs/steamctr-primary-blue.svg" width="440" alt="Brooklyn STEAM Center">
</picture>
</div>
