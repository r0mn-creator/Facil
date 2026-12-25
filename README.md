# Fácil

**Un teléfono que se maneja hablando.** Letras enormes, pocos botones y voz en español,
para personas que ya no ven bien.

**A phone you run by talking to it.** Huge words, few buttons and a Spanish-first voice
assistant, for people who are losing their sight.

> 🚧 Early work. The voice engine is written and tested; there is no app to install yet.

## What you can say

| Español | English |
| --- | --- |
| Llama a María | Call Maria |
| Videollamada con mi hija | Video call Maria |
| Contesta / Cuelga | Answer / Hang up |
| Lee mis mensajes | Read my messages |
| Dile a Ana que ya voy | Tell Ana I'm on my way |
| Contéstale que sí | Reply yes |
| Abre YouTube | Open YouTube |
| Mis aplicaciones | Show me my apps |
| ¿Qué hora es? | What time is it? |
| Ya tomé mis pastillas | I took my pills |
| Despiértame a las siete | Set an alarm for seven |
| Ponme a Pedro Infante | Play some music |
| ¿Quién me llamó? | Who called me? |
| Está muy oscuro | Turn on the light |
| Háblame más fuerte | Louder |
| Huele a gas | I smell gas |
| Ayuda / Me caí | Help / I fell |

## How it behaves

- Spanish is the default. The first start offers Español, then English, and both are understood afterwards.
- A message is always read back before it is sent.
- A name it is not sure about is never dialled without asking.
- After three misses it stops asking instead of trapping anyone in a loop.

Fácil is not an emergency service. Asking for help contacts family, so it should not be
anyone's only way to get help.

## Building

`voice/` is plain Kotlin with no Android in it, so every phrase can be tested on a PC:

```
./gradlew :voice:test
```

## Licence

Apache 2.0. See [LICENSE](LICENSE).
