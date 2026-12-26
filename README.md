# Fácil

**Un teléfono que se maneja hablando.** Letras enormes, pocos botones y voz en español,
para personas que ya no ven bien.

**A phone you run by talking to it.** Huge words, few buttons and a Spanish-first voice
assistant, for people who are losing their sight.

> 🚧 Early work. The app runs on phones and can be built from here, but there is no release yet
> and it has not been tried by enough people to be relied on.

<p align="center"><img src="docs/demo/es-demo.gif" width="760" alt="Fácil: «¿Qué necesita?» «Llama a María» «Llamando a María»"></p>

▶ **[Vea el video con sonido](docs/demo/es-demo.mp4)** · **[Watch it in English, with sound](docs/demo/en-demo.mp4)**:
making a call, answering one, and reading and answering a text without touching the words.

<p align="center"><img src="docs/demo/en-strip.png" width="760" alt="Four screens in English: home, María is calling, a message from Ana, and Fácil asking whether to send the answer"></p>

<sub>Recorded from the real app. The people's names and voices are made up.</sub>

## What you can say

| Español | English |
| --- | --- |
| Llama a María | Call Maria |
| Videollamada con mi hija | Video call Maria |
| Contesta / Cuelga | Answer / Hang up |
| Lee mis mensajes | Read my messages |
| Dile a Ana que ya voy | Tell Ana I'm on my way |
| Contéstale que sí | Reply yes |
| Abre YouTube (o WhatsApp, Netflix, el banco…) | Open YouTube (or about 60 other popular apps, however they are pronounced) |
| Mis aplicaciones | Show me my apps |
| ¿Qué hora es? | What time is it? |
| Ya tomé mis pastillas | I took my pills |
| Despiértame a las siete | Set an alarm for seven |
| Ponme a Pedro Infante | Play some music |
| ¿Quién me llamó? | Who called me? |
| Está muy oscuro | Turn on the light |
| Háblame más fuerte | Louder |
| ¿Quién fue Benito Juárez? | Who was Abraham Lincoln? |
| Atrás | Go back |
| Huele a gas | I smell gas |
| Ayuda / Me caí | Help / I fell |

## How it behaves

- Spanish is the default. The first start offers Español, then English. Afterwards it answers in whichever of the two it is spoken to.
- A message is always read back before it is sent.
- A name it is not sure about is never dialled without asking.
- Deleting anything takes two answers.
- A question it cannot answer is only taken to the browser after a yes.
- After three misses it stops asking instead of trapping anyone in a loop.

Fácil is not an emergency service. Asking for help contacts family, so it should not be
anyone's only way to get help.

## The keyboard

Fácil brings its own keyboard, and it works in every app. It has the usual letters, large, and one big button: hold it, talk, let go.
The words appear while they are being said, and are read back at the end. Nothing listens unless the button is held.

- "borra" takes back the last thing said, "otra vez" starts over, "cambia domingo por lunes" fixes a word, "listo" closes the keyboard.
- Hold a vowel for its accent.
- Phone numbers get a number pad and are read digit by digit.
- Passwords are typed with the letters and never read aloud.
- Nothing that is typed or said is kept or sent anywhere, and "Listo" never sends a message.

Turn it on during setup, or later in Ajustes.

## Messages

Fácil reads and sends text messages next to the phone's own messaging app, which keeps
picture messages and group chats. That app still shows its own banners, so turn its pop-ups
off in the phone's notification settings.

## What leaves the phone

Speech is recognised and spoken on the phone itself, once the voices have been downloaded
(about 250 MB). Phones with 8 GB of memory or more also bring a larger speech model by themselves, over
Wi-Fi only (another 490 MB), and hear whole sentences better with it. There is no account and nothing
is collected. The internet is used only for:

- the weather: an approximate location goes to [Open-Meteo](https://open-meteo.com)
- "who was" and "what is": the topic goes to Wikipedia
- other questions, after a yes: the browser opens DuckDuckGo
- help: family members get a text message with the location

## Building

`voice/` is plain Kotlin with no Android in it, so every phrase can be tested on a PC:

```
./gradlew :voice:test
```

The app itself, one APK per processor type in `app/build/outputs/apk/debug/`:

```
./gradlew :app:assembleDebug
```

## Licence

The source is Apache 2.0. See [LICENSE](LICENSE).

Speech uses [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (Apache 2.0), whose library contains
[espeak-ng](https://github.com/espeak-ng/espeak-ng) (GPL 3.0), so a built APK has to be passed on under the
GPL's terms. The downloaded voices have licences of their own. The large
speech model is [Parakeet TDT 0.6B v3](https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3) by NVIDIA (CC BY 4.0). The typeface is
[Atkinson Hyperlegible](https://www.brailleinstitute.org/freefont/).
