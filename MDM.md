# Deploying Profile Picker with an MDM

You deploy two things:

1. **The app** (`com.profilepicker.app`), as a required app.
2. **A policy** listing the web apps. Profile Picker turns each one into a home-screen
   icon that asks *"who's using the scanner?"* before the web app opens.

When the policy changes, the device follows it: new web apps are added, renamed ones
update their existing icon, and removed ones disappear from the app.

## What happens on the device

| Step | What happens |
|---|---|
| MDM installs the app and pushes the policy | Nothing visible yet. Android doesn't run an app before it's opened once. |
| Profile Picker is opened the first time (by a person, or by the MDM, see *Launching it once*) | The web apps from the policy appear in the app. Android's **"Add to home screen"** sheet comes up once per icon (each web app, plus a Profile Picker icon). Tap **Add** on each one. |
| Later policy changes | Applied the next time the app is opened, or straight away if it's running. New web apps get the same one-time prompt. |
| Anyone long-presses the Profile Picker icon | All web apps are listed there, and can be dragged onto the home screen. This needs no prompt. |

### Why there's one tap per icon

On Android 8 and newer, **no app can put an icon on the standard home screen
silently**. Only the launcher decides, and it always asks for confirmation. Profile Picker
asks once per web app, by itself, the first time it sees it. If someone taps Cancel, a banner in
the app ("Add to home screen") lets them do it later. After that, Profile Picker *can*
silently rename, re-point or grey out icons it already placed.

**For zero taps, use a managed launcher** (Zebra Enterprise Home Screen, Workspace ONE
Launcher, SOTI Lockdown, Intune Managed Home Screen, etc.) and put the tiles in the launcher's
own configuration. See [Managed launchers](#managed-launchers-zero-taps).

## Option A: Managed configuration (recommended)

Profile Picker declares a managed-configuration schema (`app/src/main/res/xml/app_restrictions.xml`),
so MDMs that support Android Enterprise app config show these fields in their console:

| Key | Type | Default | Meaning |
|---|---|---|---|
| `webapps` | list of { `name`, `url`, `id` } | – | The web apps. `id` is optional (see below). |
| `webapps_list` | text | – | Same thing as plain text, for consoles without list support: one `Name \| https://url` per line, or a JSON array. Combined with `webapps`. |
| `allow_user_webapps` | bool | `true` | `false` hides the **+ Add** button and the **Edit** option of web apps added on the device, and `url=` links only open web apps that are already set up (see *Managed launchers*). Web apps people added before the policy arrived stay until someone deletes them. |
| `prompt_add_shortcuts` | bool | `true` | Ask the launcher to add an icon for each new web app. |
| `pin_app_icon` | bool | `true` | Also add a Profile Picker icon in the same prompts. Turn off if the launcher already shows it. |

Web apps from the policy are marked *Managed* in the app and can't be edited or deleted
on the device. Profiles and PINs stay local to each device.

**Use `https://` addresses.** A URL without a scheme gets `https://` in front. Plain `http://`
pages don't load: Android blocks unencrypted traffic for this app, and the page shows
`net::ERR_CLEARTEXT_NOT_PERMITTED`.

**About `id`:** give each web app a short, stable id (`picking`, `receiving`). If you later
rename "Picking" to "Plukk" and keep `id: picking`, the existing home-screen icon is
renamed in place. Without an id, the name is the id, so a rename leaves the old icon greyed
out ("This web app was removed") and adds a new one. Launcher tiles and links can point at
the id too (`site=picking`), so they also survive a rename. Ids are optional for the launcher
stub APKs too (see below).

### Example (JSON, e.g. Intune "Enter JSON data")

```json
{
  "kind": "androidenterprise#managedConfiguration",
  "productId": "app:com.profilepicker.app",
  "managedProperty": [
    {
      "key": "webapps",
      "valueBundleArray": [
        { "managedProperty": [
          { "key": "id",   "valueString": "picking" },
          { "key": "name", "valueString": "Picking" },
          { "key": "url",  "valueString": "https://picking.example.com" }
        ]},
        { "managedProperty": [
          { "key": "id",   "valueString": "receiving" },
          { "key": "name", "valueString": "Varemottak" },
          { "key": "url",  "valueString": "https://wms.example.com/receiving" }
        ]}
      ]
    },
    { "key": "allow_user_webapps", "valueBool": false }
  ]
}
```

Using the text field instead (works in any console that has a plain string field):

```
Picking    | https://picking.example.com      | picking
Varemottak | https://wms.example.com/receiving | receiving
```

(The third column, the id, is optional.)

### Getting the app to your MDM

- **Intune (Android Enterprise) and most other EMMs:** managed configuration is delivered
  through **managed Google Play**. Publish Profile Picker as a **private app** in managed
  Google Play (from the Intune/EMM console, or Play Console → *Managed Google Play*), then
  assign it and create an *app configuration policy* for it. This needs a **release build
  signed with your own key** (see *Signing* below).
- **MDMs that install APKs directly** (Workspace ONE, SOTI, Zebra StageNow, Intune for
  AOSP/device administrator): upload the signed APK. If the MDM can't set managed
  configuration for directly-installed apps, use Option B.

## Option B: Policy file

For MDMs that can copy files to the device but not set app config. Put the same settings
in a JSON file at one of these paths:

```
/sdcard/Android/data/com.profilepicker.app/files/managed_config.json
/enterprise/usr/profilepicker/managed_config.json      (Zebra persistent folder)
```

```json
{
  "webapps": [
    { "id": "picking",   "name": "Picking",    "url": "https://picking.example.com" },
    { "id": "receiving", "name": "Varemottak", "url": "https://wms.example.com/receiving" }
  ],
  "allow_user_webapps": false,
  "prompt_add_shortcuts": true,
  "pin_app_icon": true
}
```

The file can also be just the array of web apps. The app re-reads it every time its settings
screen opens and every time the app starts. If both managed configuration and a file exist,
managed configuration wins.

Notes:
- On Android 11+ only privileged MDM agents (StageNow, SOTI, Workspace ONE with system
  rights) can write into `Android/data/…`. Check that your agent can.
- Whether apps may read `/enterprise/usr/` depends on the Zebra device and image. Test it once.

## Managed launchers (zero taps)

If the scanners run a managed launcher, add one tile per web app in the launcher's own
config. Each tile can open Profile Picker's picker directly, in either of two ways:

**Link** (for launchers that can open a URL/link tile):

```
profilepicker://open?site=picking          ← web app id (or name) from the policy
profilepicker://open?url=https://picking.example.com&name=Picking   ← needs no policy
```

`url=` opens any web address only while `allow_user_webapps` is `true`. With `false`, it only
opens the address of a web app that is already in Profile Picker, so a link on a web page or
another app can't open a site you didn't set up. Use `site=` in that case.

**App + extra** (for launchers that start an activity with extras):

```
package:  com.profilepicker.app
activity: com.profilepicker.app.PickerActivity
extra:    site = picking            (string; web app id or name)
```

`site` accepts the web app's policy `id` or its `name` (case doesn't matter for either). Use
the `id`: it keeps working when you rename the web app in the policy. If an id and another web
app's name are the same, the id wins.

Add `com.profilepicker.app` itself to the launcher's allowed apps if you want the Profile
Picker icon too. In this setup, set `prompt_add_shortcuts` to `false`, because the launcher
already has the tiles.

The exact tile syntax differs per launcher (EHS XML, Workspace ONE Launcher profile,
SOTI Lockdown, etc.). Test one tile before rolling out.

## Launcher stub APKs (alternative to links and shortcuts)

Some launchers, like the Workspace ONE Launcher, can only show *installed apps* as tiles: no
links, no extras. For those, the repo builds 4 tiny **launcher stub** apps. They are fixed
dummies: there is nothing to configure, and every build gives the same 4 apps. Tapping one
opens Profile Picker's picker for one web app (a fresh picker every time) and closes itself.
A stub has no screen, no permissions and no network access, and is about 10 KB. Profile Picker
works the same with or without them.

**Which web app Slot N opens**, decided by Profile Picker from its MDM policy:

1. the web app whose `id` is `N`, if there is one;
2. otherwise the **Nth web app in the policy**, in policy order (`webapps` entries first, then
   `webapps_list` lines). With no ids at all, Slot 1 is the first web app, Slot 2 the second,
   and so on;
3. otherwise Profile Picker shows *"Slot N has no web app in the Profile Picker policy"* once
   and closes, leaving the launcher in front.

So ids are optional. Use them if you want a slot to stay on the same web app when you add,
remove or reorder web apps in the policy:

```
Picking    | https://picking.example.com       | 1
Varemottak | https://wms.example.com/receiving | 2
```

or, in `webapps` / a policy file: `{ "id": "1", "name": "Picking", "url": "https://picking.example.com" }`.

What you change is the policy, never the stubs. Profile Picker doesn't need to have been opened
before: tapping a stub starts it, and it reads the current policy every time.

**1. Get the APKs.** Build once from the repo root:

```
gradle assembleLauncherSlots
```

(or `./gradlew assembleLauncherSlots` if you have the wrapper; `gradle assembleRelease` builds
the main app and the stubs together), or reuse the APKs from an earlier build. They land in
`launcher-slots/build/slots/`: `profilepicker-slot1.apk` … `profilepicker-slot4.apk`, package
names `com.profilepicker.slot1` … `com.profilepicker.slot4`.

**2. Deploy in Workspace ONE.**

1. **Resources → Apps → Native → Internal → Add Application**, upload `profilepicker-slot1.apk`,
   and save. Assign it to the same smart group as Profile Picker, **Delivery Method: Auto**.
   Repeat for each slot you use. Only deploy the stubs you need.
2. In the **Launcher profile**, use **Add Application** and add each stub as a tile, next to
   (or instead of) the Profile Picker app.
3. Profile Picker itself must be installed. If it is missing, the stub shows "Profile Picker
   is not installed".

The tiles show a plain, neutral app icon (a white grid on blue-grey, the same for every slot and
not the Profile Picker icon) with the label "Slot 1" … "Slot 4" under it. If your launcher lets
you rename the tile, do it there.

**Signing.** The stubs are signed automatically with the Android debug key, so no keystore is
needed. They can't be unsigned: Android and Workspace ONE refuse unsigned APKs. That's fine here,
because the stubs are separate apps with nothing to protect. One rule still applies: an update to
a stub must be signed with the same key as the installed copy. If you build on another PC (with a
different debug key), uninstall the old stubs first or reuse `~/.android/debug.keystore`.
The stubs' `versionCode` is fixed in `launcher-slots/build.gradle.kts`; only if the stub code
itself ever changes, raise it before rebuilding so devices accept the update. It is now 3
(`1.2`, which replaced the old blank icon with the plain one). Upload the new APKs over the old
ones in Workspace ONE (same app, new version); version 1 stubs also only found web apps with ids
`1` to `4`.

Limits: 4 slots.

## Launching it once after install

The web apps and prompts appear the first time Profile Picker runs. Either tell users to open
it once from the app drawer, or let the MDM start it after install, if it can send an intent:

```
am start -n com.profilepicker.app/.MainActivity
```

(StageNow *Intent* CSP, SOTI script `start_app`, Workspace ONE product with a
launch step, etc.)

## Signing

The repo's release build is signed with the Android debug key so it installs without setup.
For MDM, and **always** for managed Google Play, sign with your own key, and keep using
the same key for every update (Android refuses updates signed with a different key):

1. In Android Studio: **Build → Generate Signed App Bundle / APK** → create a new keystore.
2. Keep the keystore and its passwords somewhere safe (not in git; `.gitignore` already
   excludes `*.jks` / `*.keystore`).

## Testing without an MDM

On a test phone or emulator with USB debugging:

```powershell
adb shell mkdir -p /sdcard/Android/data/com.profilepicker.app/files
adb push managed_config.json /sdcard/Android/data/com.profilepicker.app/files/managed_config.json
adb shell am start -n com.profilepicker.app/.MainActivity
```

To test real managed configuration, install Google's **Test DPC** app on a test phone, set
it up as the work profile or device owner, and use *Managed configurations* in Test DPC to
set the keys above for `com.profilepicker.app`.
