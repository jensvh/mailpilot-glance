# MailPilot Glance

The Android side of MailPilot's coding agents, for two things:

- **On the phone, the board.** Every run in one list: what waits on you, what the agent works on, what is finished and waits in a pull request, what sits in dev. Answer a question, send a prompt, merge a pull request or release, from where you are.
- **On Meta Ray-Ban Display glasses, the question.** When an agent waits on you and you're away from your desk, its question is on the lens, and you answer it with a pinch or a word.

MailPilot (a separate, private app on a PC) decides everything: what waits, how it is worded, where a run stands, what can be done to it, who is told, and what each answer does. This app is the thin part in your pocket. It draws what MailPilot sends, reads the cards out, listens for your answer and sends it back. It holds no rules about agents and stores nothing.

```
Glasses ──Bluetooth── Android phone (this app) ──wss──► your speech-to-text server
 lens, microphone,        │
 speakers                 └──wss──► relay (Azure Web PubSub) ◄──wss── MailPilot on the PC
                                    sees ciphertext only
```

It replaces MailPilot Lens (the walk through mail, tasks and runs), which is no longer worked on.

> **The iPhone app is no longer worked on.** Glance began as an iPhone app (Swift, in `Sources/`, up to 0.3.0). From 0.4.0 it is an Android app (Kotlin, in `android/`), with the same screens, the same cards and the same link, so MailPilot works with either. The Swift code stays in the repository for the record; its workflow runs only when started by hand.

> **Status: not yet tried on a phone or on the glasses.** It compiles, the build proves that this app and MailPilot seal and read each other's messages the same way, and it draws every screen on made-up data. Its link, voice and glasses code is a line-for-line port of the iPhone app's, which came from MailPilot Lens. What has to be found out on the device is in [docs/device-check.md](docs/device-check.md).

## The board

One list, grouped by what a run needs. A colour means a lane; a project keeps its own colour on its square.

| Lane | What is in it | On the row |
|---|---|---|
| **Needs you** (amber) | a permission question, the agent's questions, an outline, a run on hold | the question; yes or no right on the row for a permission |
| **Working** (cyan) | queued, preparing, coding, testing, opening the pull request | where it is, the model, how long |
| **Review** (violet) | a finished branch, an open or draft pull request, conflicts, a job's result | its number, lines added and removed, tests, the merge |
| **In dev** (green) | one row per repo with merged work that isn't on main yet | `dev → main`, how many changes, the release |
| **Recent** (grey) | what went live, failed or was stopped in the last week | folded away until you open it |

- The four counts at the top also filter: a tap shows only that lane.
- **A tap on a run** opens it: what waits on you first, then its way from code to main, its commits, lines and tests, its branch and pull request, the model and thinking level, and what can be done now.
- **The plus** sends a prompt: a new run in a project (bug, feature or chore), or another round for a run. The model and the thinking level are on Auto until you pick one; MailPilot then chooses as it does at the desk.
- **A merge is a slide**, not a tap. A release first shows what dev holds right now, then asks for the slide, and releases exactly that: when dev moved since, MailPilot and GitHub both refuse.

What the phone may do is switched on in MailPilot (Glasses page, *From the phone*): prompts, merge into dev, release to main, each on its own and all off until you turn them on. What is off shows with a lock. Answering what waits and stopping a run need no switch.

The board is sent only while Glance is on the screen.

## What a card is

One thing an agent can't go on without:

| Card | What you can say or pinch |
|---|---|
| **Permission**: the agent wants to run a command | **Allow once** ("yes", "allow") · **No** |
| **Question**: the agent asks before it goes on | one of its answers (the recommended one first), **Let it decide**, or your own words |
| **Outline**: a plan is ready | **Build it** · **Later**, or a change in your own words |
| **Stuck**: a run couldn't continue after a restart | **Continue** · **Later** |
| **Sign-in**: Claude's sign-in expired | shown once; only the desk can sign in |

Everywhere: "later" (off the glasses until it changes), "why" (read it again), "next" (the next card).

- A yes is only ever one of the card's own words (MailPilot sends them with the card), never a guess. "Always allow" and a command Claude Code's safety check flagged are never offered here: only the desk can do them. On the glasses nothing is merged or released; that is on the phone's board, behind its switches and a slide.
- Your own words are read back ("Heard: … Send it?") and only go after "send" or a pinch on **Send**.
- A card that changed while you answered (it went on hold, it was answered at the desk) refuses the answer and says so.

## What you need

- Meta Ray-Ban Display glasses, connected to the Meta AI app, with **Developer Mode** on there (Settings → App Info → tap the version number five times). In Developer Mode no Meta app ID is needed.
- An Android phone with Android 12 or newer.
- MailPilot running, with a relay set up on its Glasses page, and a speech-to-text server set in its settings.

The app also works without glasses: the phone reads the card and shows it on its own screen.

## Install

GitHub Actions builds a signed `MailPilotGlance.apk` on every push. Download the newest one:

```powershell
gh run download --repo jensvh/mailpilot-glance --name MailPilotGlance --dir build-out
```

Copy it to the phone and open it; Android asks once to allow installs from that app (the browser or the file manager). Every build is signed with the same key, so a new one installs over the last and keeps the pairing.

The build holds no keys and no addresses. The app gets them when you pair it.

## First start

1. **Glasses.** Open Glance, tap the gear, then **Register with the Meta AI app**. Allow *Nearby devices* when Android asks, then allow Glance in the Meta AI app.
2. **MailPilot.** On the PC, open MailPilot's Glasses page and choose **Pair a phone**. Scan the code with the phone's camera (or Google Lens): it opens Glance, and a few seconds later it says "connected". The code works once and for 10 minutes.

Pairing gives the phone its own key, its address on the relay and the speech server's address and key, all sealed with the code's secret. They are kept in the app's storage, sealed with a key in the phone's Android Keystore, on this device only. To remove a phone, use **Revoke** on MailPilot's Glasses page.

## On duty

Tap the glasses at the top of the board. The first time, Android asks for the microphone and for notifications: allow both. Then lock the phone and put it away. While on duty one quiet notification, "On duty", shows that Glance keeps running. From then on:

- When an agent starts waiting on you and you're away from the desk, you hear a short sound, the card is read out and is on the lens, and the microphone listens for a few seconds.
- At the desk you hear nothing: MailPilot shows it there. A permission question you leave at the desk for 90 seconds comes to the glasses as well, before it puts its run on hold.
- In an Outlook meeting only permission questions come through.
- Answered or put off, the lens goes dark.

Tap **On duty** again to stop. On duty with the screen off, MailPilot sends only what waits, not the board.

## Off duty: notifications

Without the glasses on, MailPilot tells you through a notification instead, so an agent never waits unnoticed. It goes through the free [ntfy](https://play.google.com/store/apps/details?id=io.heckel.ntfy) app on Google Play.

- **When.** An agent waits on you, you're away from the desk (or a permission question waited there 90 seconds), and no phone shows it: Glance is off duty and not on the screen. About 10 seconds after the card came; what was answered at the desk in those seconds is never mentioned.
- **How often.** Each card once, at most one notification a minute (what comes in between goes with the next one), and one reminder when a permission question puts its run on hold. A card that came while you were on duty or had Glance open was shown there and is never notified.
- **What it says.** Only the kind of thing: "An agent asks for permission", "2 things wait on you". Never the project, the command or the question: those stay between MailPilot and this app. Permission questions come with ntfy's high priority.
- **A tap** opens Glance, which connects at once and shows the most urgent card. Answer it here as always.

To set it up: on MailPilot's Glasses page, under Notifications, choose **Make a topic**. In Glance, Settings, Notifications, **Copy the topic**; in ntfy, tap **+**, paste it and Subscribe. **Test** on the Glasses page puts one on the phone.

Glance tells MailPilot whether it watches (on duty, or on the screen) after every connect and whenever that changes. If the phone goes quiet without saying so, MailPilot stops counting it after 70 seconds and notifies.

## How it is built

Kotlin and Jetpack Compose, one module in `android/app`, with Meta's Wearables Device Access Toolkit for Android (`com.meta.wearable:mwdat-*`). Each Swift file has a Kotlin file of the same name and place, so the two read side by side. Under `android/app/src/main/kotlin/io/github/jensvh/mailpilot/glance/`:

| Folder | What |
|---|---|
| `link` | Pairing, the relay connection and the sealed messages (AES-GCM, a key per phone, kept sealed by the Android Keystore). |
| `voice` | The microphone through the glasses (Bluetooth headset link), the speech server, the phone's voices. |
| `glasses` | The toolkit's session and display, and the card on the lens. |
| `attention` | The cards as MailPilot sent them, and the fixed rules from a sentence to an answer. |
| `board` | The board as MailPilot sent it, and what this phone asked of the runs and still waits on. |
| `ui` | Every screen. They only know plain values and functions (`Shell`) and the board: not the link, the glasses or the microphone. |
| `support` | Settings, the log, timers. |
| `OnDuty.kt` | What happens when a card comes, and what an answer does. `DutyService.kt` keeps it running with the screen off. |
| `MainActivity.kt`, `GlanceApp.kt`, `Live.kt` | The app's entry, its links and permissions, and the one place that joins the screens to the real things. |

| Elsewhere | What |
|---|---|
| `android/app/src/test` | The link checked against `tools/interop/vectors.json` (messages sealed by MailPilot's own code), the answer rules, and the 13 screens drawn on made-up data. |
| `android/app/src/debug` | Pretend Ray-Ban Display glasses from the toolkit, for trying a card without the real ones. |
| `android/docker` | The build container: JDK 17, the Android SDK and Gradle. |
| `Sources/`, `tools/answer`, `tools/icon`, `project.yml` | The iPhone app, no longer worked on. |

Build, check and draw on Windows without Android Studio (needs Docker):

```powershell
android\build.ps1 test
```

```powershell
android\build.ps1 screens
```

```powershell
android\build.ps1 apk
```

Results land in `android/out/main/`. The release APK is signed when `~/.mailpilot/glance-android/signing.properties` names a key (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`); in GitHub Actions the key comes from the `GLANCE_KEYSTORE` and `GLANCE_KEY_PASSWORD` secrets. No key is ever in the repository.

The screens are drawn on the JVM (Robolectric and Roborazzi), so the look is checked without a phone; GitHub Actions keeps them as the `screens` artifact:

```powershell
gh run download --repo jensvh/mailpilot-glance --name screens --dir screens
```

Debug builds can pair with pretend glasses: `adb shell am start -n io.github.jensvh.mailpilot.glance/.MainActivity --ez mock true`.

The messages are MailPilot's link, version 1, with `can: ["attention", "board"]` in the hello, `watch` after it, and no walk. MailPilot's `docs/AGENT-UNBLOCKER.md` describes them under "On the link".
