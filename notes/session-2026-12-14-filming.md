# Filming run sheet for Price Lens 2.0.0 (Dec 14, when Abraham is up)

Goal: a new demo video of the 2.0 app that needs as little of Abraham as possible, with **no new real payment**
(his call, Dec 13). The one real payment in the video is the Dec 12 one (0.0035 SOL to Corner Cafe, tx `5aJLarA8…r4b9ntk`,
finalized), shown two honest ways: the new app's receipt, which asks Solana about that transaction while the camera rolls, and
the original Dec 12 phone clip of Solflare approving it (`video/work/clips/`, labelled on screen "Recorded 12 Dec 2026, app
version 1.3").

Rule kept throughout: nothing animated or re-created is shown as live. If a recreation is ever added, it carries an on-screen
label "Recreation of the 12 Dec payment" with the transaction link.

## What is filmed where

| # | Scene | Where | Needs Abraham? |
|---|---|---|---|
| 1 | First launch: the welcome screen, Start | Emulator (release build, x86_64) | No |
| 2 | Home: SOL's live price, live prices row, "Nothing to scan? Try one" | Emulator | No |
| 3 | Type a price, the Price screen: coins, week and month, "On 13 Nov this cost..." | Emulator | No |
| 4 | Watch a price: the sheet, "Watching" on the price, the Watching row on Home | Emulator | No |
| 5 | Photo: pick the test card, "In this photo": pay code + 5 prices | Emulator | No |
| 6 | Settings: money, network, alerts | Emulator | No |
| 7 | **The camera on the test card: prices outlined, the pay code card, Review** | **Phone** (a real camera) | Phone propped facing the monitor; no taps by him |
| 8 | Pay screen from that code: the checks, the price hold. Stops before Pay | Phone | No taps by him |
| 9 | Activity: the Dec 12 real payment, its receipt ("Solana says: finalized"), See it on Solscan | Phone (the payment is in his app's history) | No taps by him |
| 10 | The wallet approving the Dec 12 payment | The Dec 12 clip, labelled with its date | No |
| 11 | Split the bill: 3 people, the codes | Phone if his wallet is still connected in the app (no approval needed), else cut | No taps by him |
| 12 | An alert arriving for a watched price | Only if a real alert fires before filming; never staged | No |

Scenes 7 to 9 and 11 are one phone session of about 10 minutes: Abraham plugs the phone in (or leaves it on Tailscale), props it
facing the monitor, and says go. The session installs 2.0.0 over 1.4.1 (same signing key, history kept), drives the app over adb
and records the screen. Nothing is paid and no wallet sheet opens. If he would rather not, scenes 7 to 9 are replaced by scene 5
(photo of the same card) plus the Dec 12 clip, and the video says the live camera was not re-filmed.

## Before the session (no phone needed)

1. Release build for the emulator: `./gradlew --no-daemon assembleRelease -Pabis=arm64-v8a,x86_64` with the signing property
   (see `../../notes/mobile.md`), under `CC\.locks\heavy.lock`. This APK is for filming only; the published APK stays arm64.
2. Emulator: AVD `pl` (created Dec 13, `~/.android/avd/pl.avd`), headless on port 5560. Give each screen 10 s or more the first
   time it opens: software rendering is slow, and a recording should start after one dry run of the same taps.
3. Put `research/testcard.png` in the emulator's Pictures folder for scene 5.
4. Record with `adb -s emulator-5560 shell screenrecord` in 3-minute pieces (its limit), pulled over adb from PowerShell.

## What was NOT checked on a phone before this session

2.0.0's screens were checked on the emulator only (Dec 13). On a real phone, still to see for the first time: the outlines
landing on the prices and the code in the live camera, the torch button, the haptic tick, a wallet connecting from the new Home,
and a notification arriving. Scene 7 is also that check: if an outline is off, it is fixed before anything is filmed.
