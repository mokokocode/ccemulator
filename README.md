# ccemulator

A practice app for anyone waiting on a Clicks Communicator. It puts a copy of the Communicator's keyboard on the bottom of your Android phone and limits the visible screen to the Communicator's shape (1080 x 1200), so you can get used to the layout and the smaller screen before the real phone arrives.

Unofficial fan project. Not made by or affiliated with Clicks Technology.

## Features

- Full Communicator key layout, including the 123, ctrl, meta, Clicks, emoji and alt keys
- Types into any text box
- Swipe up or down on the keys to scroll, like the Communicator's touch-sensitive keyboard
- Clicks' published Android shortcuts (Meta + letter)
- Clicks Mode: press the Clicks key, then a letter, to open an app or run an action you choose
- Adjustable screen height, keyboard size and keyboard position, so it fits any phone
- Optional real key press mode through Shizuku

## Install

1. Download the APK from the latest successful run in the **Actions** tab (under **Artifacts**), unzip it and install it.
2. Android blocks accessibility access for sideloaded apps. Allow it first: Settings > Apps > ccemulator (listed as Communicator Trainer) > three-dot menu > **Allow restricted settings**.
3. Settings > Accessibility > Installed apps > Communicator Trainer > turn it on.

Requires Android 11 or newer.

## Using it

**Typing**

- Shift and 123: tap once for one character, twice to lock, a third time to turn off.
- 123 + a letter types the small character printed on that key. 123 + ctrl types 0.
- Hold backspace to keep deleting.
- Modifier keys work held down or tapped before the next key.

**Shortcuts**

| Keys | Action |
| --- | --- |
| Meta + L | Lock phone |
| Meta + N | Notifications |
| Meta + Return or Meta + H | Home |
| Meta + Backspace | Back |
| Alt + Clicks | Recent apps |
| Meta + ctrl | Home (launcher) |
| Meta + B / C / G / K / P / S / Y / U / I / M | Browser / Contacts / Email / Calendar / Music / Messages / YouTube / Calculator / Settings / Maps |
| Meta + A | Assistant |
| Meta + ctrl + S | Screenshot |
| ctrl + A / C / X / V | Select all / Copy / Cut / Paste |
| Clicks, then a letter | Your custom shortcut for that letter |

**Menu and settings**

Tap the small dots at the top right of the keyboard for **Turn off** and **Settings**. When it's off, a small round button stays in the bottom corner. Tap it to turn the keyboard back on.

The Settings screen (the app's icon) has the on/off switch, the size and position sliders, the real key press switch and the Clicks key shortcut list. The keyboard covers the bottom of every screen, so scroll down to reach settings that are hidden behind it.

## Real key press mode (optional)

By default the app writes text straight into the selected text box. That covers normal typing, but nothing happens when no text box is selected, and app shortcuts like Ctrl+T in Chrome don't work.

With [Shizuku](https://shizuku.rikka.app/) running, the keyboard sends real key presses like a hardware keyboard:

1. Install Shizuku and start it through wireless debugging. The Shizuku app explains how.
2. In ccemulator's settings, turn on **Real key presses** and accept the Shizuku prompt.
3. After a phone restart, start Shizuku again. The keyboard reconnects by itself.

If Shizuku isn't running, the keyboard falls back to normal typing.

## Limitations

- Apps don't know the screen is smaller. Android doesn't let a regular app change the screen size other apps see, so the keyboard covers the bottom of each app.
- No swipe typing.
- The emoji key does nothing. Android has no emoji picker that other apps can open.
- The fingerprint reader, Prompt Key, side keys and kill switch are hardware, so they aren't emulated.
- A few apps don't accept typing from accessibility services. Real key press mode works around this.
- Portrait only. The keyboard hides in landscape.

## Build it yourself

Fork this repo. GitHub Actions builds the APK on every push using `.github/workflows/build.yml`, which unzips `communicator-trainer.zip` and runs Gradle. To change the code, edit the files inside the zip and upload it again.
