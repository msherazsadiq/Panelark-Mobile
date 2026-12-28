# Contributing

Thank you for helping.

## Before you write code

Open an issue first for anything larger than a small fix, so nobody works for nothing.

## Set up

1. Open this folder in Android Studio 2025.3 or newer. For iPhone work you also need a Mac with Xcode.
2. Run the tests: `./gradlew :panelark-compose:testAndroidHostTest`

## Rules for the library

- An app must never stop because of what arrives from the server. Leave out what is not understood.
- Never add a way to run code or formulas from a screen.
- Keep the library small. A new dependency needs a very good reason.
- A new component or action starts in the main [Panelark](https://github.com/msherazsadiq/Panelark) repository, in `format/`, so the editor, checker and phones agree.

## Pull requests

- One change per pull request, with a test.
- Say what changed and why, in a sentence or two.
- By sending a pull request you agree that it is licensed under the Apache License 2.0.
