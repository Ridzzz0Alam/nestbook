# Testing Notewren

## What the unit tests cover

`./gradlew test` runs 95 tests, without a phone or any API key:

- requests to all provider types, error messages and lost connections
- transcript splitting, citations, search terms, task lists and audio parsing
- prices, the monthly limit and the ElevenLabs credit
- the passages, request and answer for moments marked with "I'm lost"
- the terms learned from corrections
- the database, its upgrades, and backup and restore
- colour contrast in the light and dark themes

They don't cover the screens, recording, playback, notifications, permissions or any real provider. The tests below are for those.

---

## Tests to run

Go in order. Tests marked **costs money** use your API credit.

### A. Build

| # | Do this | Expected | OK? |
|---|---|---|---|
| A1 | Open in Android Studio and let Gradle sync | Sync finishes without errors | |
| A2 | Run `./gradlew test` (Windows: `gradlew test`) | 95 tests pass | |
| A3 | Press Run | The app opens on "No notebooks yet" | |

### B. Notebooks and recording (no keys needed)

| # | Do this | Expected | OK? |
|---|---|---|---|
| B1 | Create a notebook, language Hungarian | It appears in the list | |
| B2 | Press Record | Consent message once, then microphone and notification permission, then the timer runs | |
| B3 | Speak, then stay silent | The level bar follows your voice | |
| B4 | Pause for 10 seconds, resume, then Stop | The timer stands still while paused. The recording appears with the right length | |
| B5 | Open the recording. Play, drag the slider, change speed | Sound is clear and the position is right | |
| B6 | Record, lock the screen for 5 minutes, unlock, Stop | The full 5 minutes are there | |
| B7 | Pause and stop from the notification | Both work | |
| B8 | Refuse the microphone permission (reset it in Android settings first) | A message explains it, and the app doesn't crash | |
| B9 | Import a sound file from the notebook menu | It appears and plays | |

### C. The hard recording cases

| # | Do this | Expected | OK? |
|---|---|---|---|
| C1 | **Record 90 minutes with the screen locked, off the charger** | One file, about 45 MB, full length. Note the battery use | |
| C2 | While recording, take a phone call | A red warning during the call, and recording continues afterwards | |
| C3 | While recording, record in another app | The red warning appears while that app has the microphone | |
| C4 | While recording, use Force stop in Android's app settings, then open the app | The recording is recovered up to about that moment | |
| C5 | While recording, swipe the app away from recent apps | Recording continues; the notification stays | |
| C6 | While recording, rotate the phone and open other notebooks | Recording continues. Other notebooks say "in another notebook" | |

If C1 or C6 stops early, set the app's battery use to **Unrestricted** in Android's app settings and try again. Samsung, Xiaomi, Oppo and Huawei phones are known for closing background apps.

### D. Transcription (**costs money**: about $0.20 per hour of audio)

Start with a one-minute recording.

| # | Do this | Expected | OK? |
|---|---|---|---|
| D1 | Transcribe without a key | A message asks for the key | |
| D2 | Enter a wrong key and transcribe | "The API key was refused". You can try again | |
| D3 | Enter your real key and transcribe | A transcript with times appears | |
| D4 | Tap a word in the middle of a paragraph | Playback starts at that word, within about half a second | |
| D5 | Two people talk. Transcribe, then tap a speaker label and name them | The name changes everywhere in that recording | |
| D6 | Hold a paragraph and correct it | The correction stays after restarting the app | |
| D7 | Turn on flight mode, press Transcribe, turn it off after a minute | It starts by itself | |
| D8 | Transcribe the 90-minute recording and leave the app | It finishes, and scrolling the transcript is smooth | |
| D9 | Add technical terms in the notebook settings and transcribe again | The terms are spelled better. The estimate is 25% higher | |
| D10 | Try each language you need: Hungarian, English, German, Spanish, Bangla, Arabic | Note the quality of each. Arabic should read from right to left | |

### E. AI notes and chat (**costs money**: depends on the model)

| # | Do this | Expected | OK? |
|---|---|---|---|
| E1 | Settings: choose a provider, enter the key, Choose model, Test | "It works" | |
| E2 | Repeat E1 for each provider you have | Same. Note any that fail, with the message | |
| E3 | Open a transcript, Create note with AI, Summary | A note appears under Notes, in the notebook's language | |
| E4 | Tap a time in the note | The recording opens at that place and plays | |
| E5 | Check five citations against the audio | Each supports what the note says | |
| E6 | Ask something the lecture answers | A correct answer with times | |
| E7 | Ask something it doesn't cover | The AI says that it isn't in the sources | |
| E8 | Turn off all sources but one, and ask about another | It doesn't know | |
| E9 | Ask a question and leave the screen at once | The answer is there when you return | |
| E10 | Ask in flight mode | An error, and your question is back in the text field | |

### F. The rest

| # | Do this | Expected | OK? |
|---|---|---|---|
| F1 | Search `valoszinuseg` when the transcript says "valószínűség" | Found, and it opens at that place | |
| F2 | Write a note, press Back without saving | The text is saved | |
| F3 | Export a transcript and a whole notebook | The .md files open and have readable times | |
| F4 | Delete a recording, a note and a notebook | They are gone after a restart too | |
| F5 | Use dark mode, and the largest font size | Everything is readable and nothing is cut off | |
| F6 | Restart the phone | Notebooks and keys are still there | |

### G. New in 0.1.1

| # | Do this | Expected | OK? |
|---|---|---|---|
| G1 | Install over 0.1.0 | The app is called Notewren. All notebooks, recordings and keys are still there | |
| G2 | With backup already on, press Back up now | It uses the old "Nest Notebook" folder in Drive and makes no second one | |
| G3 | Make a recording. Then make the next one fail to start, for example with almost no free space | A message explains it. Nothing new is in the list or the trash, and the first recording is untouched | |
| G4 | Choose more recordings than fit in one request, then create a note, and find tasks | Both say the sources are too long, and no request is sent. Chat still works | |

### H. Spending (new in 0.2.0)

H1 to H6 are free. The others **cost money**.

| # | Do this | Expected | OK? |
|---|---|---|---|
| H1 | Update from 0.1.1 | Everything is still there. Settings → Spending shows $0.00 of $15.00 | |
| H2 | Enter a price for your AI model if it says "Unknown". Set the limit to $0.01 and try a note, Find tasks and a chat question | Each asks before going over. Cancel sends nothing, and the chat question comes back | |
| H3 | Add prepaid credit of $0.01 and transcribe a recording longer than 5 minutes | A warning about the credit, then one about the limit. Nothing is uploaded unless you agree to both | |
| H4 | Correct the balance to another amount | The amount left is exactly what you typed. This month's total doesn't change | |
| H5 | Press Go over once in flight mode | An error, and nothing is added to this month | |
| H6 | With backup on, look at the last backup time after a chat answer | The answer itself is backed up. The cost list isn't in the backup | |
| H7 | Enter your real ElevenLabs balance, then transcribe one lecture | The balance here and on their site fall by the same amount | |
| H8 | Create a note, and compare the cost with your AI provider's usage page | About the same | |
| H9 | Choose a second model for chat, then ask a question and create a note | Last requests shows the right model for each | |
| H10 | Force stop the app while a transcription uploads, then open it | It continues or fails with a message. Last requests shows it only once | |

### I. "I'm lost" (new in 0.3.0)

I1 to I6 are free. The others **cost money**. I8 needs a known price for your AI model: see Settings → Spending.

| # | Do this | Expected | OK? |
|---|---|---|---|
| I1 | Update from 0.2.0 | Everything is still there | |
| I2 | While recording, press "I'm lost" twice in a row | One short vibration and "1 moment marked" | |
| I3 | Lock the screen while recording. Open the recording's notification on the lock screen and press "I'm lost" | A vibration, without unlocking. The notification counts the moment | |
| I4 | Mark, pause, press "I'm lost", resume, wait 15 seconds, mark | Nothing is marked while paused. Both times match what you hear | |
| I5 | Force stop the app while recording, then open it | The recording and its marks are there | |
| I6 | Open that recording before transcribing it | The marked times are listed and can be played | |
| I7 | Turn off "Explain marked moments automatically" and transcribe | Nothing is explained until you press Explain in the Marked tab | |
| I8 | Turn it on again and transcribe a recording with two marks | Both are explained within a few minutes. Spending shows one request for them | |
| I9 | Read an explanation | It is about the right moment, its links work, and additions start with "Not from the lecture:" | |
| I10 | Press "I get it now" | The moment moves down, and the count on the home screen goes down by one | |
| I11 | Transcribe that recording again | The marks stay and are explained again, except those you understood | |
| I12 | Set the limit to $0.01 and transcribe again, agreeing to go over once | The Marked tab says why nothing was explained, and Explain asks first | |
| I13 | Export the transcript | It starts with the moments and their explanations | |

### J. Vocabulary (new in 0.4.0)

J1 to J5 are free. J6 **costs money**.

| # | Do this | Expected | OK? |
|---|---|---|---|
| J1 | In a notebook without terms, hold a paragraph and correct one misheard name | It asks to add the name to the notebook's terms, and says what custom terms cost | |
| J2 | Press Add, then look in the notebook's settings | The name is on its own line | |
| J3 | Correct a word that is wrong in other paragraphs too | It lists the other places. Only the ones you leave ticked change | |
| J4 | Correct the same word again in another recording of that notebook | It doesn't ask about the term again | |
| J5 | Rewrite a whole paragraph, or change only a comma | It asks nothing | |
| J6 | Transcribe the next lecture | The name is spelled right more often. The estimate includes custom terms | |

## If something fails

Send me:

1. The test number and what happened instead.
2. For a build error: the text from the **Build** window, from the first line with `error:` or `e:`.
3. For a crash: in **Logcat**, filter by `package:com.binarynest.nestnotebook level:error` and copy from `FATAL EXCEPTION`.
4. Phone model and Android version.

Check that no API key is in what you copy.
