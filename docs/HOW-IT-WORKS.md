# How Dialtone works

A plain-language tour of what Dialtone does and where in the code each part lives. No
programming knowledge needed; file names are given so you can look closer if you want to.
All paths are under `app/src/main/java/app/dialtone/phone/`.

## The big picture

Dialtone is a **phone app** (a "dialer"): it places and answers calls, shows your call
history and contacts, and plays your voicemail. Android only lets one app do this at a time,
the **default phone app**, so the first thing Dialtone does is ask to become it
(`ui/onboarding/SetDefaultScreen.kt`). Until you say yes, nothing else works.

Dialtone doesn't make calls itself. Android has a built-in calling service ("Telecom") that
talks to the mobile network. Dialtone is the face of it: Telecom tells Dialtone when a call
starts, rings or ends, and Dialtone shows the screens and buttons and tells Telecom what you
tapped.

Most of the time Dialtone isn't even open. Android starts it in the background when
something happens (a call comes in, the carrier sends a voicemail alert, a scheduled job is
due), and `DialtoneApplication.kt` gets everything ready for that before anything else runs.

## The screens

| What you see | Where it lives |
|---|---|
| The whole app: search bar, the three tabs, the bottom bar | `ui/DialerApp.kt` |
| **Home**: call log filters, Favorites, Contacts button, recent calls | `ui/home/HomeScreen.kt` |
| **Keypad**: the dial pad and Suggested contacts | `ui/keypad/KeypadScreen.kt`, `ui/components/DialPad.kt` |
| **Voicemail**: your messages, playback, transcripts, Save and Share | `ui/voicemail/VoicemailScreen.kt`, `ui/voicemail/VoicemailPlayer.kt` |
| **Contacts** list (from Home), with Favorites and the A–Z strip | `ui/contacts/ContactsScreen.kt` |
| **Settings**, and its Change voicemail PIN dialog | `ui/settings/SettingsScreen.kt`, `ui/settings/ChangePinDialog.kt` |
| The screen during a call | `incall/InCallScreen.kt` |
| The one-time offer to turn on full-screen incoming calls | `ui/onboarding/FullScreenCallsDialog.kt` |
| Colours, font and shapes | `ui/theme/Theme.kt` |
| **Home screen widgets**: Favorites, Voicemail, Speed dial | `widget/FavoritesWidget.kt`, `widget/VoicemailWidget.kt`, `widget/SpeedDialWidget.kt` |
| Widget previews in the launcher's widget picker | `widget/WidgetPreviews.kt` |
| The Speed dial widget's contact picker | `widget/SpeedDialConfigActivity.kt` |
| **Long-press menu** on the app icon (Keypad, Voicemail, favorites) | `res/xml/shortcuts.xml`, `shortcuts/AppShortcuts.kt` |

The screens get their data (calls, contacts, voicemails) from `ui/DialerViewModel.kt`, which
in turn reads it from Android through the files in `data/`. When something changes in
Android (a new call in the log, a contact edited elsewhere), Dialtone notices and refreshes
by itself.

## Making and receiving calls

- **Placing a call:** tapping Call hands the number to Android's calling service
  (`telecom/Dialer.kt`).
- **During a call:** Android connects to Dialtone's in-call service
  (`telecom/DialtoneInCallService.kt`) and passes it every call. `telecom/CallManager.kt` keeps
  track of them (ringing, active, on hold) for the in-call screen (`incall/InCallScreen.kt`),
  which offers mute, keypad, audio, hold, add call and hang up.
- **Audio:** with only the phone's earpiece and speaker, the button is a simple Speaker switch.
  With a wired headset or Bluetooth device connected it becomes **Audio**, listing every place
  the call can play, so switching the speaker off never drops your headset.
- **Two calls at once:** if someone calls while you're on a call, you can **Hold & answer**,
  **End & answer** or **Decline**. A call on hold shows in a card with **Swap**, and **Merge**
  when the network allows joining them into a conference call. **Add call** opens the keypad to
  call someone else; Android puts the first call on hold for you.
- **Incoming calls** ring through a full-screen notification that shows over the lock screen
  (`telecom/CallNotifications.kt`). Answer opens the in-call screen; Decline and Hang up are
  handled without opening the app (`telecom/CallActionReceiver.kt`).
- **If Android has full-screen calls turned off** for Dialtone, a call on a locked phone only shows
  as a notification. An app can't turn this on by itself, so after setup Dialtone checks and, if
  it's off, offers once to open the right Android page (`telecom/FullScreenCalls.kt`). Settings ›
  Calls shows a **Full-screen incoming calls** row for as long as it's off.
- **Reply with message:** on an incoming call you can decline and text back one of your
  quick responses (`telecom/QuickResponses.kt`). Android sends the text through your default
  messaging app, so Dialtone needs no texting permission for it.
- **Missed calls** get Dialtone's own notification, with Call back and Message
  (`telecom/MissedCalls.kt`). It clears once you open the Home tab, dismiss it, or call back.
- **Notification icons** tell the notifications apart in the status bar: a ringing handset for
  an incoming call, a plain handset during a call, a paused handset when it's on hold, a
  handset with a missed arrow for missed calls, and the voicemail symbol for voicemail
  (`res/drawable/ic_stat_*.xml`).
- **Notification groups:** missed calls and voicemail are kept in separate groups
  (`util/NotificationGroups.kt`). Without this, Android bundles an app's notifications together
  under the app's own icon, so a missed call and a voicemail would sit together under a plain
  handset.
- **Caller names** come from your contacts (`telecom/CallerLookup.kt`).

## The call log

The Home tab shows Android's call log (`data/CallLogRepository.kt`), with back-to-back calls
from the same person grouped into one row. Long-press a call to send that number to voicemail,
block it, copy it, add it to your contacts, or delete it from the call log (a grouped row
deletes all its calls). Blocking uses Android's own block list (`screening/Blocking.kt`), the
same one as Settings › Specific numbers › Blocked numbers: blocked callers are rejected outright
and don't reach voicemail. Favorites are added with the **+ Add** button and removed by long-pressing them.

## Call screening and suspected spam

Before any call rings, Android asks the default phone app what to do with it
(`screening/DialtoneScreeningService.kt`). Dialtone checks the caller against your choices in
Settings › Call screening (saved by `screening/CallScreening.kt`) using a short set of rules
(`screening/ScreeningRules.kt`):

- **Suspected spam:** the phone network can check whether a caller's number is genuine. If it
  tells your phone the check failed, Dialtone labels the call "Suspected spam". This needs Android
  11 or later and a carrier that passes the result on. You can also have it suspect numbers that
  resemble yours (same area code and next three digits), a trick scammers use to look local; it's
  off to begin with, because real neighbours match too.
- **Unknown callers:** people not in your contacts whom you've never called.
- **Hidden numbers:** callers who withhold their number.

For each kind you choose with the buttons on its row: **Ring** as normal, **Silent** (show the call
without ringing), or **Voicemail**. To begin with everything rings, and suspected spam is only
labelled.

Some phones have switches of their own that block unknown callers. Android rejects those calls
whatever you choose in Dialtone, and the caller can't leave a voicemail, so leave them off if you
want Dialtone's choices to apply. Dialtone can't see or change them, but **Android's blocking
options** opens their page.

Your contacts, numbers you've called and emergency numbers are never screened
(`screening/KnownCallers.kt`), so a scammer faking a contact's number isn't caught. If you call
an emergency number, screening pauses for two days so they can ring you back
(`screening/EmergencyCalls.kt`). And if Dialtone can't tell who's calling, the call rings.

The label shows on the incoming call screen, its notification and the call log. Android's call log
can't store it, so Dialtone remembers which calls it labelled (`screening/SuspectedCalls.kt`). If
it's wrong, long-press the call and choose **Not spam**: that number always rings from then on
(`screening/NotSpam.kt`), and you can undo it in Settings.

All of this happens on your phone. Dialtone has no list of spam numbers and looks nothing up online.

## Send to voicemail

You can put numbers on a **Send to voicemail** list (`screening/SendToVoicemail.kt`). Before
any call rings, Android asks the default phone app whether to let it through
(`screening/DialtoneScreeningService.kt`). If the number is on the list, Dialtone
declines it, exactly as if you had tapped Decline, and your carrier then sends the caller to
voicemail. The call still shows in your call log, but your phone doesn't ring.

## Visual voicemail

"Visual voicemail" means your voicemails appear in the app as a list you can play in any
order, instead of you calling in to listen.

How it works with your carrier:

1. Your carrier runs a mail server that holds your voicemails as audio attachments.
2. When a new voicemail arrives, the carrier sends your phone a hidden text message.
3. Android passes that text to the default phone app, and Dialtone's **voicemail engine**
   connects to the carrier's server over mobile data, downloads the new message, and saves it
   into Android's voicemail store.
4. The Voicemail tab reads from that store, and a notification tells you a message arrived
   (`voicemail/VoicemailNotifier.kt`).

The voicemail engine lives in the `vvm/` folder. It's Google's own, from the Android Open
Source Project (via GrapheneOS), adapted to run inside Dialtone. It knows the
different systems carriers use (called OMTP, CVVM and VVM3; Spectrum and Verizon use VVM3).
It's written in Java, while the rest of Dialtone is Kotlin, and it's kept close to Google's
original so fixes can be copied across. When you read, delete or mark a voicemail in
Dialtone, the engine passes that back to the carrier on its next sync.

If another phone app (like the stock dialer) also downloaded your voicemails, the same
message can be stored twice. Dialtone matches the copies and shows each message once
(`data/VoicemailDuplicates.kt`).

### Saving and sharing a voicemail

An open voicemail has **Save** and **Share** (`voicemail/VoicemailExport.kt`). Save copies the
recording to a folder you choose with Android's own file picker; Share hands a copy to any app.
Both only copy the audio: the message stays on the carrier's server, and the saved file stays
even if you uninstall Dialtone or turn visual voicemail off (which clears Dialtone's own copies).

Dialtone deliberately doesn't do the stock dialer's "archive", which deletes the oldest messages
from the carrier once the mailbox is three-quarters full and keeps them only on the phone.

### Voicemail PIN and mailbox space

**Change voicemail PIN** (`ui/settings/ChangePinDialog.kt`, rules in `voicemail/VoicemailPin.kt`)
sends the carrier your current PIN and the new one, over mobile data. Dialtone checks the new PIN
against the length rules the carrier sent during setup, and turns the carrier's answer (too short,
too easy to guess, wrong current PIN) into a plain sentence. When the engine sets up a brand-new
Verizon-style (VVM3) mailbox, it swaps the carrier's guessable default PIN for a random one that
only Dialtone knows; the PIN screen fills that in for you, so you just choose your own.

Each sync also asks the carrier how full the mailbox is, and the SIM's row in Settings shows it,
for example "4 of 20 messages in mailbox". The Voicemail tab shows the same at the top right,
opposite "All caught up".

## Voicemail transcription

If your carrier sends a written transcript with a voicemail, Dialtone shows it, and never
replaces it.

If the carrier doesn't, and you've turned on **Transcribe voicemail**, Dialtone asks your
phone's speech-to-text app (for example Distillery) to transcribe the recording
(`transcription/`):

- `AudioDecoder.kt` converts the voicemail audio into the format Android's speech system
  expects.
- `SystemRecognizer.kt` hands it to whichever speech-to-text app you've chosen as your voice
  input, and collects the text it sends back.
- `VoicemailTranscriber.kt` finds voicemails that need a transcript and saves the results.
- `TranscriptionJobService.kt` runs all this in the background whenever a new voicemail
  arrives. It runs separately from the rest of Dialtone, so a slow or stuck speech app can
  never hold up calls, voicemail downloads or notifications.

Whether it works depends on your speech-to-text app: not every app can transcribe a
recording, and some send audio to an online service.

## Widgets and the long-press menu

Dialtone has three home screen widgets (long-press the home screen › Widgets › Dialtone):

- **Favorites:** your favorite contacts as a grid of faces, in the same order as on Home. Tap a
  face to call that person's first number. Make it wider for more columns.
- **Voicemail:** your voicemail inbox, the same messages as the Voicemail tab, newest first:
  caller, time, length and the start of the transcript, with new ones in bold. It scrolls. Tap a
  message to open it in the Voicemail tab (expanded and marked as heard); tap the header to open
  the tab. Shrunk to one row, it shows just how many are new and the newest caller.
- **Speed dial:** one person. When you place it, Dialtone asks who (and which number, if they
  have more than one); tap it to call them. Long-press it and choose
  reconfigure to pick someone else.

The widget picker shows each widget filled in with made-up people and
messages, so you can see what it looks like before placing it (`widget/WidgetPreviews.kt`).
Dialtone sends these previews when a new version first starts.

Long-pressing Dialtone's app icon offers **Keypad**, **Voicemail**, and up to three favorites:
the ones you call most, with recent calls counting more (`data/FavoriteRanking.kt`). Tap a
favorite there to call them.

Widgets don't update by themselves, so Dialtone watches your contacts, call log and voicemail
and redraws the widgets and the favorites in the long-press menu a few seconds after any of them
changes, whether Dialtone is open or not (`widget/Widgets.kt`). Calls from a widget or the
long-press menu go through a small invisible screen that just places the call
(`widget/QuickCallActivity.kt`). Other apps can't use it.

## Settings

Settings (`ui/settings/SettingsScreen.kt`) gathers:

- **Visual voicemail:** turn it on or off for each SIM, see how full the carrier mailbox is
  (when the carrier reports it), change your voicemail PIN, and check for new messages.
- **Transcription:** the Transcribe voicemail switch, and a link to choose your voice input.
- **Call screening:** what to do with suspected spam, unknown callers and hidden numbers, a
  link to Android's own blocking options, and the numbers you've marked Not spam.
- **Specific numbers:** the Send to voicemail list and ways to add to it, and the blocked numbers
  (`ui/settings/BlockedNumbersSheet.kt`), which are Android's own list. The first kind can still leave a voicemail; blocked callers can't.
- **Calls:** a link to Android's calling accounts, and your quick responses.
  If Android has full-screen incoming calls turned off, a row to turn them on.
- **Troubleshooting:** the voicemail log, which records what the voicemail engine,
  transcription and call screening did. It stays on your phone, has passwords removed, and is
  the first thing to look at if voicemail stops working.

## Privacy

Dialtone has no servers, accounts, ads or analytics. It only talks to:

- your **carrier**, to place calls and download your voicemail;
- the **apps you choose**: your speech-to-text app for transcripts, your messaging app for
  quick responses.

It deliberately has no microphone permission of its own, so it can't record anything
(Android's calling service handles the microphone during calls).

## Building and releasing

GitHub builds Dialtone automatically. Every change first runs the automated tests
(`app/src/test/`), which check things like matching one phone number written different ways,
spotting duplicate voicemails, the call screening rules, grouping the call log, the call log filters and which favorites
go in the long-press menu. If a test fails,
no app is built. Then it produces a signed test build. A release is made by adding release
notes or using the **Build release** button under Actions. See the README for details.
Releases reach Zapstore, the Nostr app store, through the **Zapstore publish** button under
Actions (`.github/workflows/zapstore-publish.yml`, with `.github/zapstore/`), and
`zapstore.yaml` is the store listing. See the README's Zapstore section.
The store pictures are taken by the **Screenshots** button under Actions
(`.github/workflows/screenshots.yml`, which runs `.github/scripts/screenshots.sh` on an emulator
with made-up contacts, calls and voicemails, and Distillery as the voice input) and kept in `fastlane/metadata/android/en-US/images/`.
