package com.negovia.app.ui.common

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Iconos de trazo de la maqueta, dibujados en una cuadrícula de 24. */
object NIcons {
    private fun stroke(name: String, vararg paths: String, width: Float = 2f, mirror: Boolean = false) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirror).apply {
            paths.forEach {
                addPath(
                    addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = width,
                    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    private fun circle(cx: Double, cy: Double, r: Double) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

    val Home = stroke("home", "M4 11l8-7 8 7v9h-5v-6H9v6H4z")
    val Add = stroke("add", circle(12.0, 12.0, 9.0), "M12 8v8M8 12h8")
    val Plus = stroke("plus", "M12 5v14M5 12h14", width = 2.6f)
    val Minus = stroke("minus", "M5 12h14", width = 2.4f)
    val Docs = stroke("docs", "M6 3h9l4 4v14H6zM9 12h7M9 16h7")
    val Person = stroke("person", circle(12.0, 8.0, 4.0), "M4 20c1-4 4-6 8-6s7 2 8 6")
    val Settings = stroke("settings", "M4 7h9M19 7h1M4 17h1M11 17h9", circle(16.0, 7.0, 3.0), circle(8.0, 17.0, 3.0))
    val Back = stroke("back", "M15 5l-7 7 7 7", width = 2.2f, mirror = true)
    val Next = stroke("next", "M9 5l7 7-7 7", width = 2.2f, mirror = true)
    val Up = stroke("up", "M5 15l7-7 7 7", width = 2.2f)
    val Down = stroke("down", "M5 9l7 7 7-7", width = 2.2f)
    val Edit = stroke("edit", "M4 20l1-4L16 5l3 3L8 19z")
    val Delete = stroke("delete", "M5 7h14M9 7V4h6v3M7 7l1 13h8l1-13M10 11v5M14 11v5")
    val Close = stroke("close", "M6 6l12 12M18 6L6 18", width = 2.2f)
    val Check = stroke("check", "M5 13l4 4L19 7", width = 2.4f)
    val Camera = stroke("camera", "M3 8h4l2-3h6l2 3h4v11H3z", circle(12.0, 13.0, 3.5))
    val Image = stroke("image", "M4 5h16v14H4zM4 16l5-5 4 4 3-3 4 4", circle(15.0, 9.0, 1.2))
    val Share = stroke("share", "M12 15V4M8 7l4-4 4 4M5 12v8h14v-8")
    val Print = stroke("print", "M7 8V3h10v5M7 17H3V8h18v9h-4M7 14h10v7H7z")
    val Chat = stroke("chat", "M4 20l1.500-4.500A8 8 0 1 1 9 19zM9 11h6M9 14h4")
    val Mail = stroke("mail", "M3 6h18v13H3zM3 7l9 7 9-7")
    val File = stroke("file", "M6 3h9l4 4v14H6z")
    val Save = stroke("save", "M12 4v11M8 11l4 4 4-4M5 16v4h14v-4")
    val Copy = stroke("copy", "M9 9h11v11H9zM5 15H4V4h11v1")
    val Search = stroke("search", circle(11.0, 11.0, 6.5), "M16 16l5 5")
    val Scan = stroke("scan", "M4 8V4h4M16 4h4v4M20 16v4h-4M8 20H4v-4M8 9v6M11 9v6M13.500 9v6M16 9v6")
    val More = stroke("more", circle(12.0, 5.0, 0.8), circle(12.0, 12.0, 0.8), circle(12.0, 19.0, 0.8))
    val Calendar = stroke("calendar", "M4 6h16v14H4zM4 10h16M8 3v4M16 3v4")
    val Chart = stroke("chart", "M4 20h16M7 20v-7M12 20V6M17 20v-10")
    val Money = stroke("money", "M3 7h18v10H3z", circle(12.0, 12.0, 2.5))
    val Void = stroke("void", circle(12.0, 12.0, 9.0), "M6 6l12 12")
    val Pen = stroke("pen", "M4 20c4 0 3-5 6-5s2 4 5 4 3-2 5-2M8 11l8-8 3 3-8 8H8z")
    val Swap = stroke("swap", "M4 8h15M15 4l4 4-4 4M20 16H5M9 12l-4 4 4 4")
    val Lock = stroke("lock", "M5 11h14v9H5zM8 11V8a4 4 0 0 1 8 0v3")
    val Warning = stroke("warning", "M12 4l9 16H3zM12 10v4M12 17v.1")
    val Bluetooth = stroke("bluetooth", "M7 8l10 8-5 4V4l5 4L7 16")
    val Wifi = stroke("wifi", "M3 9a13 13 0 0 1 18 0M6 13a8.500 8.500 0 0 1 12 0M9 16.500a4 4 0 0 1 6 0M12 20v.1")
    val Box = stroke("box", "M4 8l8-4 8 4v8l-8 4-8-4zM4 8l8 4 8-4M12 12v8")
    val Truck = stroke("truck", "M3 6h11v10H3zM14 10h4l3 3v3h-7", circle(7.0, 17.5, 1.8), circle(17.0, 17.5, 1.8))
    val Bolt = stroke("bolt", "M13 3L5 14h6l-1 7 8-11h-6z")
    val People = stroke("people", circle(9.0, 9.0, 3.0), "M3 19c1-3 3-4.500 6-4.500s5 1.500 6 4.500M15 6.500a3 3 0 0 1 0 5.500M17 14.800c2 .6 3.400 2 4 4.200")
    val Building = stroke("building", "M5 20V5h9v15M14 10h5v10M3 20h18M8 9h3M8 13h3")
    val Tool = stroke("tool", "M14 6a4 4 0 0 1 5-2l-2.500 2.500 1.500 1.500L20.500 5.500a4 4 0 0 1-5.500 5L7 19l-2.500-2.500L12.500 8.500A4 4 0 0 1 14 6z")
    val Cart = stroke("cart", "M3 4h3l2 11h10l2-8H7", circle(9.0, 19.0, 1.4), circle(17.0, 19.0, 1.4))
    val Food = stroke("food", "M7 3v7M5 3v4a2 2 0 0 0 4 0V3M7 10v11M16 3c-2 2-2.500 5-2 9h3v9M17 3v9")
    val Heart = stroke("heart", "M12 20C5 15 3 12 3 9a4.500 4.500 0 0 1 9-1 4.500 4.500 0 0 1 9 1c0 3-2 6-9 11z")
    val Star = stroke("star", "M12 4l2.500 5 5.500.8-4 3.900 1 5.500-5-2.600-5 2.600 1-5.500-4-3.900 5.500-.8z")
    val Dots = stroke("dots", circle(6.0, 12.0, 0.9), circle(12.0, 12.0, 0.9), circle(18.0, 12.0, 0.9))

    /** Iconos elegibles para categorías. Las claves iniciales coinciden con las que siembra la base de datos. */
    val categories: Map<String, ImageVector> = linkedMapOf(
        "materials" to Box, "transport" to Truck, "utilities" to Bolt, "payroll" to People, "rent" to Building,
        "services" to Tool, "sales" to Cart, "advance" to Money, "food" to Food, "health" to Heart, "star" to Star, "other" to Dots,
    )
}
