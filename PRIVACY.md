# Notewren: Privacy Policy

*Last updated: 24 December 2026*

Notewren is an Android app that records lectures and meetings, turns them into text, and helps you study from them. It is made by an independent developer ("Ridzzz0Alam" on GitHub).

**In short:** your recordings and notes stay on your phone unless you use a feature that sends them somewhere. The developer has no server and never receives your content. The app has no ads or analytics.

## What is stored on your phone

- Recordings and audio files you import
- Transcripts, speaker names, highlights and comments
- The moments you marked with "I'm lost", and their explanations
- Notes, tasks, chats, notebooks and folders
- Your settings, recent searches and, if you use backup, your Google email address
- The API keys you enter, encrypted with Android Keystore
- A list of paid requests with their time, model, length and estimated cost, and the ElevenLabs credit you enter. It never leaves the phone and isn't in the backup

## What is sent, and when

**Transcription (ElevenLabs).** When you ask for a transcript, the audio file, the notebook's language and any custom terms (those you type, and those you add after a correction) are sent to ElevenLabs, using your own API key.

**AI notes, chat and tasks (the provider you choose).** When you use these features, the app sends your request, text from the transcripts and notes you selected, speaker names, the notebook's name and instructions, and recent chat messages. They go to the provider you set up: OpenRouter, Anthropic, OpenAI, Google Gemini, Ollama Cloud, DeepSeek or another address you enter.

**Moments you marked with "I'm lost" (the same provider).** When a recording with marked moments has been transcribed, the app sends the passages around them, speaker names, the notebook's name and instructions, and that recording's AI summary if there is one. This happens by itself. You can turn it off with **Explain marked moments automatically** in Settings; the app then sends them only when you press Explain.

**Backup (Google Drive).** Backup is off until you sign in with Google. It then copies your recordings, transcripts, marked moments, notes, tasks, chats, notebooks and trash to a folder in your own Google Drive, along with your phone's model name. API keys are never included.

These companies handle the data under their own terms and privacy policies.

## How Google data is used

- The app asks only for access to files it created in your Google Drive. It can't see your other files.
- It reads your email address to show which account is used and to sign in to the same one again.
- This data is used only for backup and restore. It is not sold, used for advertising, used to train AI models or shared with the developer.
- The app's use of information received from Google APIs adheres to the [Google API Services User Data Policy](https://developers.google.com/terms/api-services-user-data-policy), including the Limited Use requirements.

## Permissions

- **Microphone:** to record when you start a recording
- **Notifications:** to show recording, transcription and backup status
- **Internet:** for the features above
- **Vibration:** to let you feel that a moment was marked

## Deleting your data

- **On the phone:** deleted items go to the app's trash. By default they are removed for good after 30 days, or sooner if you empty the trash. Uninstalling the app removes everything it stored on the phone.
- **In Google Drive:** when you delete a recording for good, the next backup normally moves its audio file to Drive's trash. Drive may keep earlier versions of the backed-up text for a time. Turning off backup leaves existing copies in place; you can delete the "Notewren" folder ("Nest Notebook" if you backed up before version 0.1.1) yourself.
- **Google access:** you can remove it at any time in your [Google Account settings](https://myaccount.google.com/connections).
- **ElevenLabs and AI providers:** use your account with them to delete what they hold.

## Recording other people

You are responsible for having permission to record. The rules depend on where you are and on your school or workplace.

## Children

The app is not directed at children under 13.

## Changes and contact

Changes will be posted on this page with a new date. For questions, open an issue at [github.com/Ridzzz0Alam/nestbook](https://github.com/Ridzzz0Alam/nestbook/issues). Issues are public, so please don't include private information.
