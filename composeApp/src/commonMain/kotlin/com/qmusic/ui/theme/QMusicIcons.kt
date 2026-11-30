package com.qmusic.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * QMusic monochrome icon set (24x24). Geometry matches the brand design system:
 * rounded ends, 2.2 stroke, same corner language as the "q" logo.
 * All icons are tintable (drawn in white, recolored via Icon tint).
 */
object QMusicIcons {
    private fun filled(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            paths.forEach { data ->
                addPath(
                    pathData = addPathNodes(data),
                    fill = SolidColor(Color.White),
                )
            }
        }.build()

    private fun stroked(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            paths.forEach { data ->
                addPath(
                    pathData = addPathNodes(data),
                    stroke = SolidColor(Color.White),
                    strokeLineWidth = 2.2f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    /** A television, for playing on a TV. */
    val Tv: ImageVector = stroked("Tv", "M3.5 5.5h17v11h-17z", "M8.5 20h7", "M12 16.5V20")

    /** A strip of film: the Film section. */
    val Film: ImageVector = stroked(
        "Film",
        "M4 5h16a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z",
        "M8 5v14M16 5v14M3 9.5h5M3 14.5h5M16 9.5h5M16 14.5h5",
    )

    val Play: ImageVector = filled(
        "Play",
        "M7.5 4.8a1.8 1.8 0 0 1 2.7-1.5l10.2 6.2a1.8 1.8 0 0 1 0 3l-10.2 6.2a1.8 1.8 0 0 1-2.7-1.5V4.8z",
    )

    val Pause: ImageVector = filled(
        "Pause",
        "M8 4h.5a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z",
        "M15.5 4h.5a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-.5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z",
    )

    val Next: ImageVector = filled(
        "Next",
        "M18 5a1 1 0 0 1 1 1v12a1 1 0 1 1-2 0V6a1 1 0 0 1 1-1zM6.6 6.2a1.5 1.5 0 0 0-2.4 1.2v9.2a1.5 1.5 0 0 0 2.4 1.2l6.2-4.6a1.5 1.5 0 0 0 0-2.4L6.6 6.2z",
    )

    val Previous: ImageVector = filled(
        "Previous",
        "M6 5a1 1 0 0 1 1 1v12a1 1 0 1 1-2 0V6a1 1 0 0 1 1-1zm11.4 1.2a1.5 1.5 0 0 1 2.4 1.2v9.2a1.5 1.5 0 0 1-2.4 1.2l-6.2-4.6a1.5 1.5 0 0 1 0-2.4l6.2-4.6z",
    )

    val Shuffle: ImageVector = stroked(
        "Shuffle",
        "M16 3h5v5M4 20L21 3M21 16v5h-5M15 15l6 6M4 4l5 5",
    )

    val Repeat: ImageVector = stroked(
        "Repeat",
        "M17 1l4 4-4 4M3 11V9a4 4 0 0 1 4-4h14M7 23l-4-4 4-4M21 13v2a4 4 0 0 1-4 4H3",
    )

    val Queue: ImageVector = stroked(
        "Queue",
        "M4 6H20M4 12H14M4 18H18",
    )

    val Volume: ImageVector = stroked(
        "Volume",
        "M11 5L6 9H2v6h4l5 4V5zM15.54 8.46a5 5 0 0 1 0 7.07M19.07 4.93a10 10 0 0 1 0 14.14",
    )

    val Home: ImageVector = stroked(
        "Home",
        "M3 9.5L12 3l9 6.5V20a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1V9.5z",
    )

    val Search: ImageVector = stroked(
        "Search",
        "M18 11a7 7 0 1 1-14 0a7 7 0 0 1 14 0zM20 20L16.2 16.2",
    )

    val Library: ImageVector = stroked(
        "Library",
        "M4.5 4h1A1.5 1.5 0 0 1 7 5.5v13A1.5 1.5 0 0 1 5.5 20h-1A1.5 1.5 0 0 1 3 18.5v-13A1.5 1.5 0 0 1 4.5 4z",
        "M11.5 4h1A1.5 1.5 0 0 1 14 5.5v13a1.5 1.5 0 0 1-1.5 1.5h-1A1.5 1.5 0 0 1 10 18.5v-13A1.5 1.5 0 0 1 11.5 4z",
        "M17 4l4 16",
    )

    private const val HEART_PATH =
        "M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z"

    val Heart: ImageVector = stroked("Heart", HEART_PATH)

    val HeartFilled: ImageVector = filled("HeartFilled", HEART_PATH)

    // Utility glyphs in the same visual language.
    val Close: ImageVector = stroked("Close", "M6 6L18 18M18 6L6 18")

    val Back: ImageVector = stroked("Back", "M15 5l-7 7 7 7")

    val Add: ImageVector = stroked("Add", "M12 5V19M5 12H19")

    val Settings: ImageVector = stroked(
        "Settings",
        // A gear: eight teeth around a ring, a hole in the middle.
        "M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.39a2 2 0 0 0-.73-2.73l-.15-.08a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z",
        "M15 12a3 3 0 1 1-6 0a3 3 0 0 1 6 0z",
    )

    val Account: ImageVector = stroked(
        "Account",
        "M20 21v-1a5 5 0 0 0-5-5H9a5 5 0 0 0-5 5v1M16 8a4 4 0 1 1-8 0a4 4 0 0 1 8 0z",
    )

    val Check: ImageVector = stroked("Check", "M5 12.5l4.5 4.5L19 7.5")

    val Refresh: ImageVector = stroked(
        "Refresh",
        "M20 11a8 8 0 1 0-2.34 5.66M20 4v7h-7",
    )

    val ChevronDown: ImageVector = stroked("ChevronDown", "M6 9l6 6 6-6")

    val Tune: ImageVector = stroked(
        "Tune",
        "M4 7H14M18 7H20M4 17H6M10 17H20M16 4V10M8 14V20",
    )

    val History: ImageVector = stroked(
        "History",
        "M12 7v5l3 2",
        "M21 12a9 9 0 1 1-18 0 9 9 0 0 1 18 0z",
    )

    /** Arrow that points up-left: copies a suggestion into the search box without searching. */
    val FillQuery: ImageVector = stroked("FillQuery", "M17 17L7 7M7 7v8M7 7h8")

    /** Three dots; the round caps of the zero-length segments draw them. */
    val More: ImageVector = stroked("More", "M12 5.5h.01M12 12h.01M12 18.5h.01")
    val Reply: ImageVector = stroked("Reply", "M10 7l-6 5 6 5", "M4 12h10a6 6 0 0 1 6 6v1")
    val Forward: ImageVector = stroked("Forward", "M14 7l6 5-6 5", "M20 12H10a6 6 0 0 0-6 6v1")
    val Copy: ImageVector = stroked("Copy", "M9 9h11v11H9z", "M5 15H4V4h11v1")

    val Moon: ImageVector = stroked("Moon", "M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8z")

    val Download: ImageVector = stroked("Download", "M12 4v11M7 11l5 5 5-5M5 20h14")

    val DownloadDone: ImageVector = stroked(
        "DownloadDone",
        "M21 12a9 9 0 1 1-18 0 9 9 0 0 1 18 0z",
        "M8 12.5l2.7 2.7L16 9.8",
    )

    val Lyrics: ImageVector = stroked("Lyrics", "M4 5h16M4 10h11M4 15h16M4 20h9")

    val ChevronRight: ImageVector = stroked("ChevronRight", "M9 5l7 7-7 7")

    val Bell: ImageVector = stroked("Bell", "M6 9a6 6 0 1 1 12 0c0 3.5 1 5 2 6.5H4c1-1.5 2-3 2-6.5z", "M10 19a2 2 0 0 0 4 0")

    val Samples: ImageVector = stroked("Samples", "M4 5.5l7.5 6.5L4 18.5zM12.5 5.5l7.5 6.5-7.5 6.5z")

    val Stats: ImageVector = stroked("Stats", "M5 20V11M12 20V4M19 20v-6")

    val Mic: ImageVector = stroked(
        "Mic",
        "M12 3a3 3 0 0 1 3 3v6a3 3 0 0 1-6 0V6a3 3 0 0 1 3-3z",
        "M5 11a7 7 0 0 0 14 0M12 18v3",
    )

    val Waveform: ImageVector = stroked("Waveform", "M4 10v4M8 6v12M12 3v18M16 7v10M20 10v4")

    val NewReleases: ImageVector = stroked(
        "NewReleases",
        "M12 2l2.4 2.2 3.2-.4.7 3.1 2.9 1.6-1.3 3 1.3 3-2.9 1.6-.7 3.1-3.2-.4L12 22l-2.4-2.2-3.2.4-.7-3.1-2.9-1.6 1.3-3-1.3-3 2.9-1.6.7-3.1 3.2.4z",
        "M11 15.5a1.5 1.5 0 1 1-1.5-1.5H11V8l3 1",
    )

    val Trending: ImageVector = stroked("Trending", "M3 17l6-6 4 4 8-8M15 7h6v6")

    val Mood: ImageVector = stroked(
        "Mood",
        "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z",
        "M8 14s1.5 2.5 4 2.5 4-2.5 4-2.5M9 9.5h.01M15 9.5h.01",
    )

    val CloudOff: ImageVector = stroked(
        "CloudOff",
        "M6.5 19A4.5 4.5 0 0 1 6 10a6 6 0 0 1 11.3-1.5A4 4 0 0 1 18 19z",
        "M4 4l16 16",
    )

    val Dice: ImageVector = stroked(
        "Dice",
        "M7 3h10a4 4 0 0 1 4 4v10a4 4 0 0 1-4 4H7a4 4 0 0 1-4-4V7a4 4 0 0 1 4-4z",
        "M8 8h.01M16 8h.01M12 12h.01M8 16h.01M16 16h.01",
    )

    val DragHandle: ImageVector = stroked("DragHandle", "M5 9h14M5 15h14")

    val Share: ImageVector = stroked("Share", "M12 3v12M8 7l4-4 4 4M5 12v7h14v-7")

    /** A speech bubble: the messages section. */
    val Chat: ImageVector = stroked("Chat", "M4 5h16v11H9l-5 4V5z")

    /** A handset: a voice call. */
    val Phone: ImageVector = stroked(
        "Phone",
        "M5 4h4l2 5-2.5 1.5a11 11 0 0 0 5 5L15 13l5 2v4a2 2 0 0 1-2 2A16 16 0 0 1 3 6a2 2 0 0 1 2-2z",
    )

    /** A filled handset, small: a call line in the chat list. */
    val PhoneFilled: ImageVector = filled(
        "PhoneFilled",
        "M20.01 15.38c-1.23 0-2.42-.2-3.53-.56-.35-.12-.74-.03-1.01.24l-1.57 1.97c-2.83-1.35-5.48-3.9-6.89-6.83l1.95-1.66c.27-.28.35-.67.24-1.02-.37-1.11-.56-2.3-.56-3.53 0-.54-.45-.99-.99-.99H4.19C3.65 3 3 3.24 3 3.99 3 13.28 10.73 21 20.01 21c.71 0 .99-.63.99-1.18v-3.45c0-.54-.45-.99-.99-.99z",
    )

    /** A filled camera, small: a video call line in the chat list. */
    val VideoCallFilled: ImageVector = filled(
        "VideoCallFilled",
        "M17 10.5V7c0-.55-.45-1-1-1H4c-.55 0-1 .45-1 1v10c0 .55.45 1 1 1h12c.55 0 1-.45 1-1v-3.5l4 4v-11l-4 4z",
    )

    /** The handset turned down: end the call. */
    val PhoneEnd: ImageVector = stroked(
        "PhoneEnd",
        "M3 14.5c5-5 13-5 18 0l-2.5 2.5-3.5-2v-2.5a10 10 0 0 0-6 0V15l-3.5 2z",
    )

    /** A camera: a video call, or the camera on. */
    val Camera: ImageVector = stroked("Camera", "M3 7h12v10H3zM15 10.5l6-3.5v10l-6-3.5")

    /** The camera crossed out. */
    val CameraOff: ImageVector = stroked("CameraOff", "M3 7h12v10H3zM15 10.5l6-3.5v10l-6-3.5M2 3l20 18")

    /** The microphone crossed out. */
    val MicOff: ImageVector = stroked(
        "MicOff",
        "M9 5a3 3 0 0 1 6 0v6a3 3 0 0 1-6 0zM5 11a7 7 0 0 0 14 0M12 18v3M3 3l18 18",
    )

    /** Two arrows round: the other camera. */
    val SwitchCamera: ImageVector = stroked("SwitchCamera", "M4 8a8 8 0 0 1 14-3l2 2M20 16a8 8 0 0 1-14 3l-2-2M20 3v4h-4M4 21v-4h4")

    /** A paper plane: send. */
    val Send: ImageVector = stroked("Send", "M4 12L20 4l-5 16-3-7-8-1z", "M12 13l8-9")

    val Radio: ImageVector = stroked("Radio", "M5 9a10 10 0 0 0 0 6M19 9a10 10 0 0 1 0 6M8.5 7a6 6 0 0 0 0 10M15.5 7a6 6 0 0 1 0 10", "M12 10.5a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3z")

    val Trash: ImageVector = stroked("Trash", "M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13M10 11v6M14 11v6")

    val Edit: ImageVector = stroked("Edit", "M4 20h4L19 9l-4-4L4 16v4zM13.5 6.5l4 4")

    val PlaylistAdd: ImageVector = stroked("PlaylistAdd", "M4 6h12M4 11h8M4 16h8M17 12v8M13 16h8")

    val RepeatOne: ImageVector = stroked(
        "RepeatOne",
        "M17 2l3 3-3 3M4 11V9a4 4 0 0 1 4-4h12M7 22l-3-3 3-3M20 13v2a4 4 0 0 1-4 4H4",
        "M11 10.5l1.5-1V15",
    )

    val Headphones: ImageVector = stroked(
        "Headphones",
        "M4 15v-3a8 8 0 0 1 16 0v3",
        "M4 15h3v5H5a1 1 0 0 1-1-1v-4zM20 15h-3v5h2a1 1 0 0 0 1-1v-4z",
    )

    val VideoPlay: ImageVector = stroked("VideoPlay", "M4 5h16v14H4z", "M10 9l5 3-5 3z")

    val Menu: ImageVector = stroked("Menu", "M4 6h16M4 12h16M4 18h16")

    val ChevronUp: ImageVector = stroked("ChevronUp", "M6 15l6-6 6 6")

    val VolumeMute: ImageVector = stroked(
        "VolumeMute",
        "M11 5L6 9H2v6h4l5 4V5z",
        "M22 9l-6 6M16 9l6 6",
    )

    /** A thumb up, filled: "Liked music". */
    val ThumbUpFilled: ImageVector = filled(
        "ThumbUpFilled",
        "M2 10h4v11H2zM8 21h9.6a2 2 0 0 0 1.96-1.6l1.4-7A2 2 0 0 0 19 10h-5.2l.9-4.4a1.6 1.6 0 0 0-2.8-1.4L8 9.6z",
    )

    /** Four squares: show as a grid. */
    val Grid: ImageVector = stroked("Grid", "M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z")

    /** Lines: show as a list. */
    val ListView: ImageVector = stroked("ListView", "M4 6h16M4 12h16M4 18h16")

    /** Two arrows: put next / add to the queue. */
    val PlayNext: ImageVector = stroked("PlayNext", "M4 6l7 6-7 6zM13 6l7 6-7 6z")

    val Pin: ImageVector = stroked("Pin", "M15 4l5 5-3 1-4 4 1 4-2 2-4-4-4 4M9 11l4-4 1-3")

    val Archive: ImageVector = stroked("Archive", "M3 5h18v4H3zM5 9v10h14V9M10 13h4")

    val Group: ImageVector = stroked(
        "Group",
        "M9 11a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7zM2.5 20a6.5 6.5 0 0 1 13 0",
        "M16 4.2a3.5 3.5 0 0 1 0 6.6M18 14.5a6.5 6.5 0 0 1 3.5 5.5",
    )

    /** A person with a plus: add someone (to a call). */
    val PersonAdd: ImageVector = stroked(
        "PersonAdd",
        "M10 11a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7zM3.5 20a6.5 6.5 0 0 1 13 0",
        "M19 8v6M16 11h6",
    )

    /** A screen with an arrow going up out of it: share the screen. */
    val ScreenShare: ImageVector = stroked(
        "ScreenShare",
        "M4 5h16a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1zM8 21h8M12 17v4",
        "M12 14V8M9.5 10.5L12 8l2.5 2.5",
    )

    val File: ImageVector = stroked("File", "M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8zM14 3v5h5M9 13h6M9 17h6")

    val Attach: ImageVector = stroked("Attach", "M21 11.5l-8.6 8.6a5 5 0 0 1-7.1-7.1l8.6-8.6a3.3 3.3 0 0 1 4.7 4.7l-8.6 8.6a1.7 1.7 0 0 1-2.4-2.4l7.9-7.9")
    val PhotoCamera: ImageVector = stroked("PhotoCamera", "M3 7h4l2-3h6l2 3h4v13H3z", "M12 9a4 4 0 1 0 0 8a4 4 0 0 0 0-8z")
    val PhotoGallery: ImageVector = stroked("PhotoGallery", "M4 4h16v16H4z", "M4 16l5-5 4 4 2-2 5 5", "M15.5 8.5h.01")

    /** Three bars: a poll. */
    val Poll: ImageVector = stroked("Poll", "M4 20h16M7 20V12M12 20V5M17 20v-5")

    /** A map pin. */
    val Location: ImageVector = stroked("Location", "M12 21s-7-6.2-7-11.5a7 7 0 0 1 14 0C19 14.8 12 21 12 21z", "M12 12.2a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5z")

    /** A person on a card: a contact. */
    val Contact: ImageVector = stroked("Contact", "M4 4h16v16H4z", "M12 12.5a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM7.5 18a4.5 4.5 0 0 1 9 0")

    /** A stopwatch: disappearing messages. */
    val Timer: ImageVector = stroked("Timer", "M12 21a8 8 0 1 0 0-16 8 8 0 0 0 0 16zM12 9v4l2.5 2.5M9.5 2.5h5")

    /** A star outline: starred messages. */
    val Star: ImageVector = stroked("Star", "M12 3.5l2.6 5.3 5.9.9-4.3 4.1 1 5.8L12 16.9l-5.2 2.7 1-5.8-4.3-4.1 5.9-.9z")

    /** A padlock. */
    val Lock: ImageVector = stroked("Lock", "M6 11h12v10H6z", "M8.5 11V8a3.5 3.5 0 0 1 7 0v3M12 15v2.5")

    /** A circle with a bar: deleted. */
    val Blocked: ImageVector = stroked("Blocked", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM5.6 5.6l12.8 12.8")
}
