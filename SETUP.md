# Profile Picker

A small Android app that sits in front of a web app on shared scanners.
Tapping a shortcut shows **"Open <app> – who's using the scanner?"**, the person taps
their tile (and types a 4-digit PIN, if they set one), and the web app opens
inside *their own* browser profile. Everyone's Microsoft sign-in stays separate, so
nobody logs anyone else out.

## How it keeps people apart

Each profile gets its own WebView **Profile** (AndroidX WebKit multi-profile API):
separate cookies, localStorage, IndexedDB, cache and service workers. Several people
can be signed in at once, and switching is instant.

This needs **Android System WebView 123 or newer** on the scanner (update it through
Play Store or the MDM). On an older WebView the app shows a yellow warning and falls
back to wiping the web data whenever a *different* person is picked, so nobody lands
in someone else's account, but people then have to sign in again after a switch.

## Using it

1. Open **Profile Picker** → *Web apps* → **+ Add** → name + URL (e.g. `Picking`, `https://picking.example.com`).
2. Say yes to **Add to home screen**. That shortcut always opens the profile picker.
3. People make their profile on first use (**+ New profile** on the picker), or you add them under *Profiles*.
   The PIN is optional: leave it empty for no PIN.
4. In the web app, the coloured top bar shows who is signed in. Tap the name or the
   people icon to switch person.
5. The keyboard button in the top bar turns on **scanner mode**: the on-screen keyboard stays
   hidden so it doesn't cover the screen, but fields still take focus and scans still land in them.
   It's remembered per profile. Microsoft/ADFS sign-in pages always get the keyboard, so people
   can type their password without switching it back on.

Profile menu (tap a profile in settings): edit name/PIN (asks for the PIN first), *Sign out
of everything* (clears that person's logins), *Delete profile*. Forgot the PIN? Delete the
profile and create it again.

## Language

The app ships in English and Norwegian (bokmål). By default it follows the scanner's
language. To override it, go to *Manage apps & profiles* → **Language**. On Android 13+ the same choice
is also under *Settings → Apps → Profile Picker → Language*.
Texts live in `app/src/main/res/values/strings.xml` (English) and `values-nb/strings.xml`
(Norwegian, where "scanner" is "håndterminalen"). Keep the two files in step.

## Rolling out with an MDM

The web apps can come from an MDM policy instead of being typed in on each scanner.
Profile Picker then adds them, keeps them up to date, and asks the launcher to put their
icons on the home screen. See **[MDM.md](MDM.md)**.

## Locked-down launchers (Zebra Enterprise Home Screen, MDM kiosks)

If the launcher won't let apps add shortcuts, point a launcher tile at a deep link instead:

```
profilepicker://open?site=Picking
profilepicker://open?url=https://picking.example.com&name=Picking
```

`site=` matches the web app's name in Profile Picker; `url=` works even if the app hasn't
been added in settings, unless the MDM policy sets `allow_user_webapps` to `false` (then `url=`
only opens web apps that are already set up). *Copy deep link* in a web app's menu copies the
first form.

## Building the APK

With Android Studio: **File → Open** this folder, let Gradle sync, then
**Build → Build App Bundle(s) / APK(s) → Build APK(s)**. The APK lands in
`app/build/outputs/apk/debug/`.

The release build is signed with the debug key so it installs straight away. Use your own
keystore before rolling it out through MDM.

For launchers that only show installed apps (Workspace ONE Launcher), `gradle assembleLauncherSlots`
builds 4 fixed tile apps (Slot N opens the web app with policy id N, otherwise the Nth web app
in the policy; nothing to configure).
See *Launcher stub APKs* in [MDM.md](MDM.md).

Requirements: Android 7.0+ (minSdk 24). Targets Android 15 (targetSdk 35) and draws
edge-to-edge with window insets, as newer Android versions require. Built with AGP 8.7,
Kotlin 2.0, compileSdk 35.

## Good to know

- **Scanning:** DataWedge (Zebra) / keyboard-wedge scanning types into the focused web field as usual.
- **Microsoft sign-in:** works in a WebView with normal Entra ID logins. Microsoft sign-in
  popups open in a full-screen window inside the same profile. If your tenant has
  Conditional Access that needs a *compliant device* or an app-protection policy, an embedded
  WebView may be blocked. Check that with one test user first.
- **Google sign-in** is blocked in embedded WebViews by Google; this is for Microsoft logins.
- Downloads go to the Downloads folder (with the person's cookies). On Android 7–9 they go to
  Profile Picker's own folder instead (`Android/data/com.profilepicker.app/files/Download`, open
  them from the download notification), because the shared Downloads folder needs a storage
  permission there. File-upload fields work.
- No camera/microphone access is passed to web pages. Ask if a web app needs it.
