package io.github.yutils.suishengji.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

object AppIcons {
    private fun stroke(name: String, vararg paths: String): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        for (p in paths) {
            b.addPath(
                pathData = addPathNodes(p),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
        }
        return b.build()
    }

    private fun fill(name: String, vararg paths: String): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        for (p in paths) {
            b.addPath(pathData = addPathNodes(p), fill = SolidColor(Color.Black))
        }
        return b.build()
    }

    val Home = stroke("home", "M3.5 10.5L12 3.5l8.5 7", "M5.5 9.5V20h13V9.5", "M9.5 20v-6h5v6")
    val History = stroke("history", "M4 5v4h4", "M4.5 9a8 8 0 1 1-0.2 5.5", "M12 8v4.5l3 2")
    val Chart = stroke("chart", "M4 20h16", "M6.5 16v-4", "M11 16V7", "M15.5 16v-6", "M20 16V4")
    val Gift = stroke("gift", "M4 12h16v9H4z", "M3 8h18v4H3z", "M12 8v13", "M12 8C9 8 7 6.8 7 5.3 7 4 8.5 3.5 9.5 4.2 11 5.2 12 8 12 8zm0 0c3 0 5-1.2 5-2.7 0-1.3-1.5-1.8-2.5-1.1-1.5 1-2.5 3.8-2.5 3.8z")
    val User = stroke("user", "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8z", "M4.5 20.5a7.5 7.5 0 0 1 15 0")
    val Users = stroke("users", "M9 11a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7z", "M2.5 19.5a6.5 6.5 0 0 1 13 0", "M16 11a3 3 0 0 0 1-5.8", "M17.5 14.5a5.5 5.5 0 0 1 4 5")
    val Mic = stroke("mic", "M12 15.5a3.5 3.5 0 0 0 3.5-3.5V6a3.5 3.5 0 0 0-7 0v6a3.5 3.5 0 0 0 3.5 3.5z", "M5.5 11.5a6.5 6.5 0 0 0 13 0", "M12 18v3.5", "M8.5 21.5h7")
    val Stop = fill("stop", "M7 6.5h10c.83 0 1.5.67 1.5 1.5v8c0 .83-.67 1.5-1.5 1.5H7c-.83 0-1.5-.67-1.5-1.5V8c0-.83.67-1.5 1.5-1.5z")
    val StopOutlined = stroke("stop_o", "M7 6.5h10c.83 0 1.5.67 1.5 1.5v8c0 .83-.67 1.5-1.5 1.5H7c-.83 0-1.5-.67-1.5-1.5V8c0-.83.67-1.5 1.5-1.5z")
    val Pause = stroke("pause", "M8.5 5.5v13", "M15.5 5.5v13")
    val Play = fill("play", "M7.5 4.8c0-.8.9-1.25 1.6-.8l10.3 6.6c.65.42.65 1.35 0 1.77l-10.3 6.6c-.7.45-1.6 0-1.6-.8z")
    val PlayCircle = stroke("play_c", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18z", "M10 8.5l6 3.5-6 3.5z")
    val Folder = stroke("folder", "M3.5 7.5c0-.83.67-1.5 1.5-1.5h4l2 2h8c.83 0 1.5.67 1.5 1.5v8.5c0 .83-.67 1.5-1.5 1.5H5c-.83 0-1.5-.67-1.5-1.5z")
    val AudioFile = stroke("audio_f", "M14 3H6.5C5.67 3 5 3.67 5 4.5v15c0 .83.67 1.5 1.5 1.5h11c.83 0 1.5-.67 1.5-1.5V8z", "M14 3v5h5", "M9 14v2", "M12 12v6", "M15 13.5v3")
    val Share = stroke("share", "M16 6a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5z", "M5.5 15a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5z", "M16 20.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5z", "M7.7 10.5l6.1-3.3", "M7.7 13l6.1 3.3")
    val Settings = stroke("settings", "M12 15.2a3.2 3.2 0 1 0 0-6.4 3.2 3.2 0 0 0 0 6.4z", "M12 3v2.2", "M12 18.8V21", "M3 12h2.2", "M18.8 12H21", "M5.6 5.6l1.6 1.6", "M16.8 16.8l1.6 1.6", "M5.6 18.4l1.6-1.6", "M16.8 7.2l1.6-1.6")
    val Search = stroke("search", "M10.5 17a6.5 6.5 0 1 0 0-13 6.5 6.5 0 0 0 0 13z", "M15.5 15.5L20 20")
    val Star = stroke("star", "M12 3.5l2.6 5.3 5.9.85-4.25 4.15 1 5.85L12 17.35l-5.25 2.75 1-5.85L3.5 9.65l5.9-.85z")
    val StarFilled = fill("star_f", "M12 3l2.75 5.58 6.15.9-4.45 4.34 1.05 6.12L12 17.05l-5.5 2.89 1.05-6.12L3.1 9.48l6.15-.9z")
    val Trash = stroke("trash", "M4 7h16", "M9.5 7V4.5h5V7", "M6.5 7l.8 13h9.4l.8-13", "M10 11v5.5", "M14 11v5.5")
    val Edit = stroke("edit", "M15.5 4.5l4 4L8 20H4v-4z", "M13.5 6.5l4 4")
    val Copy = stroke("copy", "M9 9.5A1.5 1.5 0 0 1 10.5 8h8A1.5 1.5 0 0 1 20 9.5v10a1.5 1.5 0 0 1-1.5 1.5h-8A1.5 1.5 0 0 1 9 19.5z", "M15 8V4.5A1.5 1.5 0 0 0 13.5 3h-9A1.5 1.5 0 0 0 3 4.5v9A1.5 1.5 0 0 0 4.5 15H9")
    val Download = stroke("download", "M12 4v11", "M7.5 10.5L12 15l4.5-4.5", "M4.5 16v3.5h15V16")
    val Check = stroke("check", "M5 12.5l4.5 4.5L19 7.5")
    val Close = stroke("close", "M6 6l12 12", "M18 6L6 18")
    val ChevronLeft = stroke("chev_l", "M14.5 5.5L8 12l6.5 6.5")
    val ChevronRight = stroke("chev_r", "M9.5 5.5L16 12l-6.5 6.5")
    val ChevronDown = stroke("chev_d", "M5.5 9.5L12 16l6.5-6.5")
    val ChevronUp = stroke("chev_u", "M5.5 14.5L12 8l6.5 6.5")
    val Shield = stroke("shield", "M12 3l7.5 3v5.5c0 4.7-3.2 8.2-7.5 9.5-4.3-1.3-7.5-4.8-7.5-9.5V6z", "M8.8 12l2.2 2.2 4.3-4.4")
    val Sparkles = stroke("sparkles", "M12 3.5l1.8 5.2 5.2 1.8-5.2 1.8-1.8 5.2-1.8-5.2-5.2-1.8 5.2-1.8z", "M19 3v4", "M17 5h4", "M19 17v4", "M17 19h4")
    val Book = stroke("book", "M12 6.5C10.5 5 8 4.5 3.5 4.5v14c4.5 0 7 .5 8.5 2 1.5-1.5 4-2 8.5-2v-14c-4.5 0-7 .5-8.5 2z", "M12 6.5v14")
    val Refresh = stroke("refresh", "M19.5 12a7.5 7.5 0 1 1-2.2-5.3", "M19.5 3.5v4.2h-4.2")
    val Info = stroke("info", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18z", "M12 11v5.5", "M12 7.8h.01")
    val Plus = stroke("plus", "M12 5v14", "M5 12h14")
    val MoreVert = fill("more_v", "M12 7.5a1.5 1.5 0 1 0 0-3 1.5 1.5 0 0 0 0 3z", "M12 13.5a1.5 1.5 0 1 0 0-3 1.5 1.5 0 0 0 0 3z", "M12 19.5a1.5 1.5 0 1 0 0-3 1.5 1.5 0 0 0 0 3z")
    val Wave = stroke("wave", "M4 10v4", "M8 7v10", "M12 4v16", "M16 7v10", "M20 10v4")
    val Pin = stroke("pin", "M9 4h6l-1 6 3 3v1H7v-1l3-3z", "M12 14v7")
    val Lock = stroke("lock", "M6 11h12v10H6z", "M8.5 11V7.5a3.5 3.5 0 0 1 7 0V11", "M12 14.5v3")
    val Unlock = stroke("unlock", "M6 11h12v10H6z", "M8.5 11V7.5a3.5 3.5 0 0 1 6.7-1.3")
    val Phone = stroke("phone", "M6 3.5h3l1.5 4-2 1.5a12 12 0 0 0 6.5 6.5l1.5-2 4 1.5v3c0 .83-.67 1.5-1.5 1.5C10.5 19.5 4.5 13.5 4.5 5c0-.83.67-1.5 1.5-1.5z")
    val FileText = stroke("file_t", "M14 3H6.5C5.67 3 5 3.67 5 4.5v15c0 .83.67 1.5 1.5 1.5h11c.83 0 1.5-.67 1.5-1.5V8z", "M14 3v5h5", "M8.5 12h7", "M8.5 16h5")
    val Filter = stroke("filter", "M4 6h16", "M7 12h10", "M10 18h4")
    val Undo = stroke("undo", "M8 6L4 10l4 4", "M4 10h10a6 6 0 0 1 0 12h-3")
    val Undo2 = stroke("undo2", "M7.5 5L3.5 9l4 4", "M3.5 9H14a5.5 5.5 0 0 1 0 11h-3")
    val Redo2 = stroke("redo2", "M16.5 5l4 4-4 4", "M20.5 9H10a5.5 5.5 0 0 0 0 11h3")
    val Globe = stroke("globe", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18z", "M3 12h18", "M12 3c2.5 2.5 3.8 5.5 3.8 9s-1.3 6.5-3.8 9c-2.5-2.5-3.8-5.5-3.8-9s1.3-6.5 3.8-9z")
    val Lightbulb = stroke("bulb", "M9 18h6", "M10 21h4", "M8.5 15a6 6 0 1 1 7 0c-.7.5-1 1.2-1 2h-5c0-.8-.3-1.5-1-2z")
    val Clock = stroke("clock", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18z", "M12 7v5.2l3.5 2")
    val SkipBack = stroke("skip_b", "M6 5v14", "M18 6l-9 6 9 6z")
    val SkipForward = stroke("skip_f", "M18 5v14", "M6 6l9 6-9 6z")
    val Eye = stroke("eye", "M2.5 12s3.5-6.5 9.5-6.5 9.5 6.5 9.5 6.5-3.5 6.5-9.5 6.5S2.5 12 2.5 12z", "M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z")
}
