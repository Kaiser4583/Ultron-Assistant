# Open Ultron for Android

A native Android take on OpenUltron (github.com/codeWithNitish01/OpenUltron): say "Ultron, ..." and control your phone.

## Free setup
1. Get a free key: build.nvidia.com (NVIDIA Nemotron, key starts nvapi-) and/or openrouter.ai (use a model ending in :free, key starts sk-or-).
2. Open this folder in Android Studio, let Gradle sync, run on your phone.
3. In the app: paste key(s), tap the numbered buttons 1-6 in order, then START ULTRON.

## What it does
- Instant offline commands (no internet, no model): flashlight, volume, time, open/call, timers, back/home, media, screenshot...
- Anything else goes to the free brain, tried in order: NVIDIA -> OpenRouter -> local Ollama (Termux, http://127.0.0.1:11434/v1).
- Calls, texts and lock-screen are held until you say "yes".
- Secrets (API keys, card numbers, OTPs) are stripped from text before it leaves the phone.

## Not ported from the PC version
Voice ID (only answers you), the WebGL orb/HUD, Gmail/Calendar/Telegram tools, local vision. Free-tier model ids change: edit them in the app if one stops working.
