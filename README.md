# Nest Notebook

An Android app by Binary Nest that records lectures and meetings, transcribes them with ElevenLabs Scribe, and answers questions about them with the AI provider of your choice. Version 0.1.0.

## Set up

1. Unzip the project and open the `NestNotebook` folder in Android Studio (Narwhal 3 Feature Drop 2025.1.3 or newer).
2. Wait for the Gradle sync. The first one downloads the libraries. If Android Studio offers to upgrade the Gradle plugin, decline until the app has run once.
3. Connect a phone with Android 10 or newer and USB debugging on, then press Run.
4. In the app, open **Settings** (the sliders icon):
   - **ElevenLabs API key**, for transcription.
   - **AI provider**, its key, and a model. Press **Choose model**, then **Test**.

You can record and play back without any key.

Set a spending limit with each provider if they offer one. Never put a key in the source code or in a shared copy of this project.

## What works in this version

- Notebooks with their own language, technical terms and AI instructions
- Recording with the screen locked, with pause, a level meter and a warning when another app takes the microphone
- Import of existing sound files
- Transcripts with speakers. Tap a word to hear it, tap a speaker to name them, hold a paragraph to correct it
- AI notes: summary, key terms, exam questions, decisions and tasks
- Chat with a notebook, using only the sources you choose, with links to the moment in the recording
- Search across all transcripts and notes, with or without accents
- Markdown export

Providers: OpenRouter, Anthropic, OpenAI, Gemini, Ollama Cloud, DeepSeek, and any other OpenAI-compatible address that uses https.

## Not in this version

Live transcript while recording, flashcards, PDF and slide import, a different AI model per notebook, and cloud sync. AI answers appear when complete, not word by word.

## Good to know

- **There is no backup.** Everything is on the phone, and uninstalling the app deletes it. Export what matters.
- Phone and video calls can't be recorded; Android gives other apps silence during a call.
- Citations are checked against the transcript. If the AI points at something that doesn't exist, the app shows "(source not found)". A citation that exists can still be the wrong one, so check what matters.

## How the code is organised

| Folder | Contents |
|---|---|
| `core` | Networking, transcript and citation logic, prompts, database definition. No Android code, covered by unit tests |
| `data` | Database access and encrypted settings |
| `record` | Recording service and audio files |
| `ai` | Transcription in the background, notes and chat |
| `ui` | Screens, in Jetpack Compose |

To add a provider with an OpenAI-compatible API, add one line to `ProviderPreset` in `core/Llm.kt`.

Two choices differ from the original plan. The app uses Android's built-in SQLite, HTTP and media player instead of Room, Hilt, OkHttp and Media3, because fewer build plugins means less that can go wrong in a project that couldn't be built where it was written. AI notes are Markdown with checked citations instead of JSON.
