package facil.app

/** Drawn on a 24 by 24 square. A [stroke] of 0 means filled in. */
class Shape(val path: String, val stroke: Float = 0f)
class Icon(val shapes: List<Shape>, val turn: Float = 0f)

private fun icon(vararg s: Shape, turn: Float = 0f) = Icon(s.toList(), turn)

object Icons {
    val phone = icon(
        Shape("M6.6 10.8c1.4 2.8 3.8 5.1 6.6 6.6l2.2-2.2c.3-.3.7-.4 1-.2 1.1.4 2.3.6 3.6.6.6 0 1 .4 1 1V20c0 .6-.4 1-1 1C10.6 21 3 13.4 3 4c0-.6.4-1 1-1h3.5c.6 0 1 .4 1 1 0 1.2.2 2.4.6 3.6.1.3 0 .7-.2 1z"),
    )
    val message = icon(
        Shape("M4 3h16a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H9l-6 4V5a2 2 0 0 1 1-2z"),
    )
    val pill = icon(
        Shape("M12 1.5a5 5 0 0 1 5 5v11a5 5 0 0 1-10 0v-11a5 5 0 0 1 5-5zM9.2 13v4.5a2.8 2.8 0 0 0 5.6 0V13z"),
        turn = 45f,
    )
    val help = icon(
        Shape("M9 2h6v7h7v6h-7v7H9v-7H2V9h7z"),
    )
    val mic = icon(
        Shape("M12 2h0a3.5 3.5 0 0 1 3.5 3.5v5a3.5 3.5 0 0 1 -3.5 3.5h-0a3.5 3.5 0 0 1 -3.5 -3.5v-5a3.5 3.5 0 0 1 3.5 -3.5z"),
        Shape("M5 11a7 7 0 0 0 14 0M12 18v4", 2.6f),
    )
    val home = icon(
        Shape("M12 2 1.5 11.5H5V21h5.5v-6h3v6H19v-9.5h3.5z"),
    )
    val cross = icon(
        Shape("M5 5l14 14M19 5 5 19", 4.5f),
    )
    val tick = icon(
        Shape("M4 13l5.5 5.5L20 6", 4.2f),
    )
    val video = icon(
        Shape("M3 6h11a2 2 0 0 1 2 2v2.5L22 7v10l-6-3.5V16a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z"),
    )
    val add = icon(
        Shape("M12 4v16M4 12h16", 4f),
    )
    val next = icon(
        Shape("M8 4l8 8-8 8", 4f),
    )
    val back = icon(
        Shape("M20 12H5M11 5l-7 7 7 7", 3.6f),
    )
    val shift = icon(
        Shape("M12 3l9 9h-5v8H8v-8H3z", 2.6f),
    )
    val keyboard = icon(
        Shape("M2 5h20v14H2z", 2.4f),
        Shape("M6.5 9.5h.1M10.2 9.5h.1M13.8 9.5h.1M17.5 9.5h.1M7.5 14.5h9", 2.4f),
    )
    val prev = icon(
        Shape("M16 4l-8 8 8 8", 4f),
    )
    val more = icon(
        Shape("M5 3h3.5a2 2 0 0 1 2 2v3.5a2 2 0 0 1 -2 2h-3.5a2 2 0 0 1 -2 -2v-3.5a2 2 0 0 1 2 -2z"),
        Shape("M15.5 3h3.5a2 2 0 0 1 2 2v3.5a2 2 0 0 1 -2 2h-3.5a2 2 0 0 1 -2 -2v-3.5a2 2 0 0 1 2 -2z"),
        Shape("M5 13.5h3.5a2 2 0 0 1 2 2v3.5a2 2 0 0 1 -2 2h-3.5a2 2 0 0 1 -2 -2v-3.5a2 2 0 0 1 2 -2z"),
        Shape("M15.5 13.5h3.5a2 2 0 0 1 2 2v3.5a2 2 0 0 1 -2 2h-3.5a2 2 0 0 1 -2 -2v-3.5a2 2 0 0 1 2 -2z"),
    )
    val keypad = icon(
        Shape("M1.1 4a2.9 2.9 0 1 0 5.8 0a2.9 2.9 0 1 0 -5.8 0z"),
        Shape("M9.1 4a2.9 2.9 0 1 0 5.8 0a2.9 2.9 0 1 0 -5.8 0z"),
        Shape("M17.1 4a2.9 2.9 0 1 0 5.8 0a2.9 2.9 0 1 0 -5.8 0z"),
        Shape("M1.1 12a2.9 2.9 0 1 0 5.8 0a2.9 2.9 0 1 0 -5.8 0z"),
        Shape("M9.1 12a2.9 2.9 0 1 0 5.8 0a2.9 2.9 0 1 0 -5.8 0z"),
        Shape("M17.1 12a2.9 2.9 0 1 0 5.8 0a2.9 2.9 0 1 0 -5.8 0z"),
        Shape("M1.1 20a2.9 2.9 0 1 0 5.8 0a2.9 2.9 0 1 0 -5.8 0z"),
        Shape("M9.1 20a2.9 2.9 0 1 0 5.8 0a2.9 2.9 0 1 0 -5.8 0z"),
        Shape("M17.1 20a2.9 2.9 0 1 0 5.8 0a2.9 2.9 0 1 0 -5.8 0z"),
    )
    val speaker = icon(
        Shape("M3 9v6h4l6 5V4L7 9z"),
        Shape("M16.5 8a5.5 5.5 0 0 1 0 8M19 5a9.5 9.5 0 0 1 0 14", 2.2f),
    )
    val sun = icon(
        Shape("M7.5 12a4.5 4.5 0 1 0 9 0a4.5 4.5 0 1 0 -9 0z"),
        Shape("M12 1.5v3M12 19.5v3M1.5 12h3M19.5 12h3M4.6 4.6l2 2M17.4 17.4l2 2M4.6 19.4l2-2M17.4 6.6l2-2", 2.4f),
    )
    val torch = icon(
        Shape("M7 2h10v4l-2.5 4v12h-5V10L7 6z"),
    )
    val pictures = icon(
        Shape("M4 4h16a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zm1 13h14l-4.5-7-3.5 5-2.5-3zM8 7a1.8 1.8 0 1 0 0 3.6A1.8 1.8 0 0 0 8 7z"),
    )
    val play = icon(
        Shape("M5 4h14a4 4 0 0 1 4 4v8a4 4 0 0 1-4 4H5a4 4 0 0 1-4-4V8a4 4 0 0 1 4-4zm4.5 4v8l7-4z"),
    )
    val chat = icon(
        Shape("M12 2a9.5 9.5 0 1 1-4.5 17.9L2 22l2-5.3A9.5 9.5 0 0 1 12 2z"),
    )
    val camera = icon(
        Shape("M8.5 4h7l1.5 2.5H20a2 2 0 0 1 2 2V18a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V8.5a2 2 0 0 1 2-2h3zM12 8.5a4.5 4.5 0 1 0 0 9 4.5 4.5 0 0 0 0-9z"),
    )
    val globe = icon(
        Shape("M2.5 12a9.5 9.5 0 1 0 19 0a9.5 9.5 0 1 0 -19 0z", 2f),
        Shape("M2.5 12h19M12 2.5c-6 5.5-6 13.5 0 19M12 2.5c6 5.5 6 13.5 0 19", 2f),
    )
    val map = icon(
        Shape("M12 1.5a7.5 7.5 0 0 1 7.5 7.5c0 5-7.5 13.5-7.5 13.5S4.5 14 4.5 9A7.5 7.5 0 0 1 12 1.5zM12 6a3 3 0 1 0 0 6 3 3 0 0 0 0-6z"),
    )
    val note = icon(
        Shape("M3 18a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0z"),
        Shape("M14 16a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0z"),
        Shape("M7.5 18V5l13.5-3v14h-3V7.5L10 9.3V18z"),
    )
    val people = icon(
        Shape("M4 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z"),
        Shape("M14 9a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z"),
        Shape("M1 20c0-5 3-7 7-7s7 2 7 7zM16.5 20c0-3-.7-5-2-6.6 5-1.4 8.5 1.2 8.5 6.6z"),
    )
    val gear = icon(
        Shape("M6 12a6 6 0 1 0 12 0a6 6 0 1 0 -12 0z", 3.2f),
        Shape("M12 2v4M12 18v4M2 12h4M18 12h4M5 5l2.8 2.8M16.2 16.2 19 19M5 19l2.8-2.8M16.2 7.8 19 5", 3.2f),
    )
}
