package com.hc05.companion.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The DESIGN.md icon set: simple outlines, 2px stroke, rounded ends. */
object SakhiIcons {
    private fun outline(name: String, vararg paths: String): Lazy<ImageVector> = lazy {
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            paths.forEach { data ->
                addPath(
                    pathData = addPathNodes(data),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 2f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round
                )
            }
        }.build()
    }

    val Warning by outline("Warning", "M12 4 L21.5 20 H2.5 Z", "M12 10 V14", "M12 17 V17.1")
    val Drop by outline("Drop", "M12 3 C12 3 5.5 10.5 5.5 14.5 C5.5 18.1 8.4 21 12 21 C15.6 21 18.5 18.1 18.5 14.5 C18.5 10.5 12 3 12 3 Z")
    val Bolt by outline("Bolt", "M13 2.5 L5 13.5 H11 L10 21.5 L19 10 H13 Z")
    val EyeOff by outline(
        "EyeOff",
        "M2.5 12 C4.5 8 8 6 12 6 C16 6 19.5 8 21.5 12 C19.5 16 16 18 12 18 C8 18 4.5 16 2.5 12 Z",
        "M12 9.5 A2.5 2.5 0 1 0 12 14.5 A2.5 2.5 0 1 0 12 9.5 Z",
        "M4 4 L20 20"
    )
    val BottleOff by outline(
        "BottleOff",
        "M10 3 H14 V6 H10 Z",
        "M9 6 H15 L16 9 V19 C16 20.1 15.1 21 14 21 H10 C8.9 21 8 20.1 8 19 V9 Z",
        "M8 13 H11",
        "M4 4 L20 20"
    )
    val Wind by outline(
        "Wind",
        "M3 8 H12 C14 8 15 7 15 5.8 C15 4.7 14.1 4 13.2 4 C12.4 4 11.8 4.4 11.5 5",
        "M3 12 H18 C19.7 12 21 10.9 21 9.5 C21 8.1 20 7.3 19 7.3 C18 7.3 17.3 7.9 17 8.5",
        "M3 16 H14 C15.7 16 17 17 17 18.5 C17 19.8 16 20.5 15 20.5 C14.2 20.5 13.6 20.1 13.3 19.5"
    )
    val Thermometer by outline(
        "Thermometer",
        "M10 5 C10 3.9 10.9 3 12 3 C13.1 3 14 3.9 14 5 V13.5 C15.2 14.3 16 15.5 16 17 C16 19.2 14.2 21 12 21 C9.8 21 8 19.2 8 17 C8 15.5 8.8 14.3 10 13.5 Z",
        "M12 9 V16.5"
    )
    val Mic by outline(
        "Mic",
        "M9 6 C9 4.3 10.3 3 12 3 C13.7 3 15 4.3 15 6 V11 C15 12.7 13.7 14 12 14 C10.3 14 9 12.7 9 11 Z",
        "M5.5 11 C5.5 14.6 8.4 17.5 12 17.5 C15.6 17.5 18.5 14.6 18.5 11",
        "M12 17.5 V21",
        "M8.5 21 H15.5"
    )
    val Book by outline("Book", "M12 6 C10 4.5 7 4 3 4.5 V18.5 C7 18 10 18.5 12 20 C14 18.5 17 18 21 18.5 V4.5 C17 4 14 4.5 12 6 Z", "M12 6 V20")
    val Stethoscope by outline(
        "Stethoscope",
        "M5 3 V8 C5 11.3 7.2 13.5 10 13.5 C12.8 13.5 15 11.3 15 8 V3",
        "M10 13.5 V16 C10 19 12 21 14.5 21 C17 21 19 19 19 16 V14",
        "M19 10 A2 2 0 1 0 19 14 A2 2 0 1 0 19 10 Z"
    )
    val Syringe by outline("Syringe", "M17 3 L21 7", "M19 5 L16 8", "M14 6 L18 10 L9 19 H5 V15 Z", "M5 19 L3 21", "M11 9 L13 11", "M8.5 11.5 L10.5 13.5")
    val House by outline("House", "M3.5 11 L12 4 L20.5 11", "M5.5 10 V20 H18.5 V10", "M10 20 V14.5 H14 V20")
    val Envelope by outline("Envelope", "M3 6 H21 V18 H3 Z", "M3.5 6.5 L12 13 L20.5 6.5")
    val Cap by outline("Cap", "M2 9 L12 4.5 L22 9 L12 13.5 Z", "M6 11 V16 C6 16 8 18.5 12 18.5 C16 18.5 18 16 18 16 V11", "M22 9 V15")
    val Gauge by outline("Gauge", "M3.5 17 C3.2 16 3 15 3 14 C3 9 7 5 12 5 C17 5 21 9 21 14 C21 15 20.8 16 20.5 17", "M12 14 L16 10", "M7 19 H17")
    val WifiOff by outline(
        "WifiOff",
        "M2.5 9 C5 6.7 8.3 5.5 12 5.5 C15.7 5.5 19 6.7 21.5 9",
        "M6 12.5 C7.6 11.1 9.7 10.3 12 10.3 C14.3 10.3 16.4 11.1 18 12.5",
        "M9.5 16 C10.2 15.4 11.1 15 12 15 C12.9 15 13.8 15.4 14.5 16",
        "M12 19.5 V19.6",
        "M4 3 L20 21"
    )
    val Shield by outline("Shield", "M12 3 L19 6 V11.5 C19 16.2 15.9 19.8 12 21 C8.1 19.8 5 16.2 5 11.5 V6 Z", "M9 11.8 L11.2 14 L15.2 9.8")
    val Check by outline("Check", "M5 12.5 L10 17.5 L19.5 7")
    val Clock by outline("Clock", "M12 3 A9 9 0 1 0 12 21 A9 9 0 1 0 12 3 Z", "M12 7.5 V12 L15 14")
    val Person by outline("Person", "M12 4 A3.5 3.5 0 1 0 12 11 A3.5 3.5 0 1 0 12 4 Z", "M5 20 C5 16.5 8 14.5 12 14.5 C16 14.5 19 16.5 19 20")
    val Pregnant by outline("Pregnant", "M11 3 A2 2 0 1 0 11 7 A2 2 0 1 0 11 3 Z", "M10 9 C9 11 9 13 9 15 H11 V21", "M11 9 C13.5 9.5 16 12 16 14 C16 16 14 16 13 16 V21")
    val Baby by outline("Baby", "M12 4 A4 4 0 1 0 12 12 A4 4 0 1 0 12 4 Z", "M7 20 C7 16 9 14 12 14 C15 14 17 16 17 20", "M10.5 8 V8.1", "M13.5 8 V8.1")
    val Heart by outline("Heart", "M12 20 C6 16 3 12.5 3 9 C3 6.5 5 4.5 7.5 4.5 C9.5 4.5 11.2 5.7 12 7.3 C12.8 5.7 14.5 4.5 16.5 4.5 C19 4.5 21 6.5 21 9 C21 12.5 18 16 12 20 Z")
    val HeartPulse by outline(
        "HeartPulse",
        "M12 20 C6 16 3 12.5 3 9 C3 6.5 5 4.5 7.5 4.5 C9.5 4.5 11.2 5.7 12 7.3 C12.8 5.7 14.5 4.5 16.5 4.5 C19 4.5 21 6.5 21 9 C21 12.5 18 16 12 20 Z",
        "M4 11.5 H8.5 L10 8.5 L13 14.5 L14.5 11.5 H20"
    )
    val Flame by outline("Flame", "M12 3 C13 7 18 9 18 14.5 C18 18 15.3 21 12 21 C8.7 21 6 18 6 14.5 C6 12 7.5 10 8.5 9 C8.8 11 10 12 11 12 C12.5 10 11 6.5 12 3 Z")
    val Phone by outline("Phone", "M5 4 H9 L11 9 L8.5 10.5 C9.6 12.8 11.2 14.4 13.5 15.5 L15 13 L20 15 V19 C20 20 19.2 20.5 18.5 20.5 C10.5 20 4 13.5 3.5 5.5 C3.5 4.8 4 4 5 4 Z")
    val Translate by outline("Translate", "M3 6 H13", "M8 4 V6", "M11 6 C10 11 7 14 3.5 15.5", "M5.5 9 C6.5 12 9 14.5 12 15.5", "M12.5 20 L17 10 L21.5 20", "M14 17 H20")
    val Back by outline("Back", "M19 12 H5", "M11 6 L5 12 L11 18")
    val Next by outline("Next", "M9 5 L16 12 L9 19")
    val Stop by outline("Stop", "M7 7 H17 V17 H7 Z")
    val Speaker by outline("Speaker", "M4 9.5 H8 L13 5 V19 L8 14.5 H4 Z", "M16.5 9 C18.2 10.7 18.2 13.3 16.5 15", "M19 6.5 C22 9.5 22 14.5 19 17.5")
    val Plus by outline("Plus", "M12 5 V19", "M5 12 H19")
    val Ambulance by outline(
        "Ambulance",
        "M5 17 H3 V7 H14 V17 H9",
        "M14 10 H18 L21 13.5 V17 H19",
        "M15 17 H14",
        "M7 15.5 A1.8 1.8 0 1 0 7 19.1 A1.8 1.8 0 1 0 7 15.5 Z",
        "M17 15.5 A1.8 1.8 0 1 0 17 19.1 A1.8 1.8 0 1 0 17 15.5 Z",
        "M8.5 9.5 V13.5",
        "M6.5 11.5 H10.5"
    )
    val Bed by outline("Bed", "M3 18 V6", "M3 15 H21 V18", "M11 15 V10 H18 C19.7 10 21 11.3 21 13 V15", "M7 9.5 A2 2 0 1 0 7 13.5 A2 2 0 1 0 7 9.5 Z")
    val Trash by outline("Trash", "M4 7 H20", "M9 7 V4 H15 V7", "M6.5 7 L7.5 20 H16.5 L17.5 7")
}
