# Super Vision

Super Vision is a native Android AI assistant built with Kotlin and Jetpack Compose. Users add their own API endpoints, model IDs, and encrypted API keys. Connections can use OpenAI-compatible, Anthropic-compatible, or Gemini request formats.

## Current app slice

- Pure black-and-white light and dark themes
- Two-row message composer with model selection and send controls
- Full-width assistant responses rendered with GitHub-flavored Markdown
- Sidebar with chat history and Settings, plus a top-bar new-chat action
- Settings tabs for user-added Providers, Models, Skills, and Tools
- Fetch model IDs from a selected provider, including public model lists without an API key, mark favorites, and show only favorites in the chat model picker
- User-managed provider endpoints and model IDs, with multiple encrypted API keys per connection and automatic fallback when a request fails
- Existing saved provider keys and models migrate into editable user-owned connections
- Provider settings, API keys, and chat history encrypted at rest with Android Keystore
- Skills that seed editable prompts for writing, research, planning, explanations, and brainstorming
- Provider requests sent from the device directly to the user-configured endpoint over HTTPS

The skills are prompt starters in this first slice. App integrations and agent tool execution are not implemented yet.

## Build

Pushes and pull requests targeting `main` run the Android build workflow on GitHub Actions. The workflow uses the runner's Android SDK platform 35 and publishes the debug APK as the `super-vision-debug-apk` artifact. You can also start a build from the Actions tab with **Android build**.

For a local build, use JDK 17, install Android SDK platform 35, then run:

```sh
./gradlew :app:assembleDebug
```

The generated APK is at `app/build/outputs/apk/debug/app-debug.apk`.
