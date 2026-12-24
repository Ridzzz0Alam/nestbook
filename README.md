# Notewren

An Android app by Binary Nest that records lectures and meetings, transcribes them with ElevenLabs Scribe, and answers questions about them with the AI provider of your choice. Version 0.4.0.

<p align="center">
  <img src="docs/nest-demo.gif" width="300" alt="A tour of the app: recording a lecture and marking a confusing moment, the AI's explanation of such a moment, a summary with tasks, a chat answer that jumps to its place in the transcript, search, and the task list">
</p>

<p align="center">
  <a href="docs/nest-demo.mp4">Watch it as a sharper video</a>. The lectures, AI answers and sound level shown are sample data.
</p>

## Set up

1. Unzip the project and open the `NestNotebook` folder in Android Studio (Narwhal 3 Feature Drop 2025.1.3 or newer).
2. Wait for the Gradle sync. The first one downloads the libraries. If Android Studio offers to upgrade the Gradle plugin, decline until the app has run once.
3. Connect a phone with Android 10 or newer and USB debugging on, then press Run.
4. In the app, open **Settings** at the bottom right:
   - **ElevenLabs API key**, for transcription.
   - **AI provider**, its key, and a model. Press **Choose model**, then **Test**.

You can record and play back without any key.

Set a spending limit with each provider if they offer one. The app has its own monthly limit too ($15 to start with, in **Settings → Spending**), but that one works with estimates. Never put a key in the source code or in a shared copy of this project.

## What works in this version

- Notebooks with their own language, technical terms and AI instructions, grouped in folders
- Recording with the screen locked, with pause and a warning when another app takes the microphone. A live page shows the time and the sound as a moving wave; hide it to use the rest of the app while it records
- An "I'm lost" button while recording, also on the lock screen. After the transcription the AI explains those moments in simpler words, with links to where they were said
- Import of existing sound files, also by sharing them from another app
- Playback from 0.75× to 2×, with adjustable skip buttons, that continues where you stopped
- Transcripts with speakers. Tap a word to hear it, tap a speaker to name them, hold a paragraph to correct it
- Vocabulary that learns: correct a misheard name once, and the app offers to fix it elsewhere in the recording and to add it to the notebook's terms for the next lecture
- AI notes: summary, key terms, exam questions, decisions and tasks
- Chat with a notebook, using only the sources you choose, with links to the moment in the recording
- A cost counter with a monthly limit: anything that would go over it asks first. It also keeps count of prepaid ElevenLabs credit
- A separate, cheaper model for chat if you want one
- Search across all transcripts and notes, with or without accents
- A task list per notebook. The AI can fill it from your recordings, with links to the moment each task was said
- Highlights and comments on transcripts
- Markdown export, including tasks, highlights, comments and the moments you were lost
- Light and true black themes, or whatever your phone uses
- Trash for notebooks, recordings and notes, emptied automatically after 30 days unless you change it

Providers: OpenRouter, Anthropic, OpenAI, Gemini, Ollama Cloud, DeepSeek, and any other OpenAI-compatible address that uses https.

## Not in this version

Live transcript while recording, flashcards, PDF and slide import, a different AI model per notebook, and sync between devices. AI answers appear when complete, not word by word.

## Good to know

- **Backup is off until you sign in.** Settings → Google Drive backup copies recordings, transcripts, notes, tasks and chats to a "Notewren" folder in your own Drive. If you backed up before version 0.1.1, that folder keeps its old name, "Nest Notebook". Without it, uninstalling the app deletes everything. API keys are never in the backup.
- **Building it yourself?** Google sign-in only works for an app it knows. Make a Google Cloud project, turn on the Drive API and add an Android OAuth client with your package name and signing fingerprint (SHA-1). The app asks only for `drive.file`: the files it made itself.
- Phone and video calls can't be recorded; Android gives other apps silence during a call.
- Citations are checked against the transcript. If the AI points at something that doesn't exist, the app shows "(source not found)". A citation that exists can still be the wrong one, so check what matters.

## How the code is organised

| Folder | Contents |
|---|---|
| `core` | Networking, transcript and citation logic, prompts, database definition. No Android code, covered by unit tests |
| `data` | Database access and encrypted settings |
| `record` | Recording service and audio files |
| `ai` | Transcription and explanations in the background, notes and chat |
| `ui` | Screens, in Jetpack Compose |

To try something without touching your own data, build with `./gradlew installDebug -PappIdSuffix=.uitest`. That installs a separate copy of the app. Gradle needs JDK 17 or 21; it doesn't run on 25.

When you change the database, raise `Schema.VERSION`, add a step to `upgradeFrom` and cover it in `SchemaTest`.

Prices are in `core/Prices.kt`, with the date each one starts. Every paid request must go through `SpendGuard`.

To add a provider with an OpenAI-compatible API, add one line to `ProviderPreset` in `core/Llm.kt`.

Two choices differ from the original plan. The app uses Android's built-in SQLite, HTTP and media player instead of Room, Hilt, OkHttp and Media3, because fewer build plugins means less that can go wrong in a project that couldn't be built where it was written. AI notes are Markdown with checked citations instead of JSON.

The fonts Inter and JetBrains Mono are used under the SIL Open Font License. The licence texts are in `app/src/main/assets/licenses`.

## Privacy

See the [privacy policy](PRIVACY.md).
