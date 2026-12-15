package com.vortex.view.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** The glyphs the built-in icon set lacks, on the usual 24-unit grid. */
object Icons {
    val Undo: ImageVector by lazy {
        icon("Undo") {
            stroked {
                moveTo(9f, 14f); lineTo(4f, 9f); lineTo(9f, 4f)
                moveTo(4f, 9f); lineTo(14.5f, 9f)
                curveTo(18f, 9f, 20.5f, 11.5f, 20.5f, 15f)
                curveTo(20.5f, 18.5f, 18f, 20f, 14.5f, 20f)
                lineTo(11f, 20f)
            }
        }
    }

    val Folder: ImageVector by lazy {
        icon("Folder") {
            filled {
                moveTo(2f, 6f); lineTo(9f, 6f); lineTo(11f, 8f); lineTo(22f, 8f)
                lineTo(22f, 19f); lineTo(2f, 19f); close()
            }
        }
    }

    val Photos: ImageVector by lazy {
        icon("Photos") {
            stroked {
                moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 19f); lineTo(4f, 19f); close()
                moveTo(4f, 16f); lineTo(9f, 11f); lineTo(13f, 15f); lineTo(15.5f, 12.5f); lineTo(20f, 17f)
            }
            filled {
                moveTo(15.5f, 7.5f)
                arcTo(1.5f, 1.5f, 0f, true, true, 15.5f, 10.5f)
                arcTo(1.5f, 1.5f, 0f, true, true, 15.5f, 7.5f)
                close()
            }
        }
    }

    /** "Move it there." */
    val MoveTo: ImageVector by lazy {
        icon("MoveTo") {
            stroked {
                moveTo(4f, 12f); lineTo(18f, 12f)
                moveTo(13f, 7f); lineTo(18f, 12f); lineTo(13f, 17f)
            }
        }
    }

    val Shuffle: ImageVector by lazy {
        icon("Shuffle") {
            stroked {
                moveTo(3f, 7f); lineTo(8f, 7f); lineTo(16f, 17f); lineTo(21f, 17f)
                moveTo(18f, 14f); lineTo(21f, 17f); lineTo(18f, 20f)
                moveTo(3f, 17f); lineTo(8f, 17f); lineTo(16f, 7f); lineTo(21f, 7f)
                moveTo(18f, 4f); lineTo(21f, 7f); lineTo(18f, 10f)
            }
        }
    }

    /** Two arrows trading places: convert to another format. */
    val Convert: ImageVector by lazy {
        icon("Convert") {
            stroked {
                moveTo(4f, 8f); lineTo(18f, 8f)
                moveTo(14f, 4f); lineTo(18f, 8f); lineTo(14f, 12f)
                moveTo(20f, 16f); lineTo(6f, 16f)
                moveTo(10f, 12f); lineTo(6f, 16f); lineTo(10f, 20f)
            }
        }
    }

    /** A painter's palette: the theme picker. */
    val Palette: ImageVector by lazy {
        icon("Palette") {
            stroked {
                moveTo(12f, 3f)
                curveTo(7f, 3f, 3f, 7f, 3f, 12f)
                curveTo(3f, 17f, 7f, 21f, 12f, 21f)
                curveTo(13.5f, 21f, 14f, 20f, 13.5f, 18.8f)
                curveTo(13f, 17.5f, 13.8f, 16f, 15.5f, 16f)
                lineTo(17f, 16f)
                curveTo(19.5f, 16f, 21f, 14.5f, 21f, 12f)
                curveTo(21f, 7f, 17f, 3f, 12f, 3f)
                close()
            }
            filled {
                dot(7.5f, 11f)
                dot(10f, 7f)
                dot(14.5f, 7f)
                dot(17f, 11f)
            }
        }
    }

    val Add: ImageVector by lazy {
        icon("Add") {
            stroked {
                moveTo(12f, 5f); lineTo(12f, 19f)
                moveTo(5f, 12f); lineTo(19f, 12f)
            }
        }
    }

    val More: ImageVector by lazy {
        icon("More") {
            filled {
                dot(12f, 5.5f)
                dot(12f, 12f)
                dot(12f, 18.5f)
            }
        }
    }

    val Play: ImageVector by lazy {
        icon("Play") {
            filled {
                moveTo(7f, 4.5f); lineTo(19.5f, 12f); lineTo(7f, 19.5f); close()
            }
        }
    }

    val Pause: ImageVector by lazy {
        icon("Pause") {
            filled {
                moveTo(6f, 4.5f); lineTo(10f, 4.5f); lineTo(10f, 19.5f); lineTo(6f, 19.5f); close()
                moveTo(14f, 4.5f); lineTo(18f, 4.5f); lineTo(18f, 19.5f); lineTo(14f, 19.5f); close()
            }
        }
    }

    /** A speaker with its sound coming out. */
    val Sound: ImageVector by lazy {
        icon("Sound") {
            filled {
                moveTo(3f, 9f); lineTo(7f, 9f); lineTo(12f, 4.5f); lineTo(12f, 19.5f); lineTo(7f, 15f); lineTo(3f, 15f); close()
            }
            stroked {
                moveTo(15.5f, 9f); curveTo(17f, 10.5f, 17f, 13.5f, 15.5f, 15f)
                moveTo(18.5f, 6f); curveTo(21.5f, 9f, 21.5f, 15f, 18.5f, 18f)
            }
        }
    }

    /** The speaker, crossed out: muted. */
    val Muted: ImageVector by lazy {
        icon("Muted") {
            filled {
                moveTo(3f, 9f); lineTo(7f, 9f); lineTo(12f, 4.5f); lineTo(12f, 19.5f); lineTo(7f, 15f); lineTo(3f, 15f); close()
            }
            stroked {
                moveTo(15.5f, 9.5f); lineTo(20.5f, 14.5f)
                moveTo(20.5f, 9.5f); lineTo(15.5f, 14.5f)
            }
        }
    }

    /** A play mark in a frame: a video. */
    val Video: ImageVector by lazy {
        icon("Video") {
            stroked {
                moveTo(3f, 5f); lineTo(21f, 5f); lineTo(21f, 19f); lineTo(3f, 19f); close()
            }
            filled {
                moveTo(10f, 9f); lineTo(15f, 12f); lineTo(10f, 15f); close()
            }
        }
    }

    private fun PathBuilder.dot(x: Float, y: Float) {
        moveTo(x, y - 1.75f)
        arcTo(1.75f, 1.75f, 0f, true, true, x, y + 1.75f)
        arcTo(1.75f, 1.75f, 0f, true, true, x, y - 1.75f)
        close()
    }

    private fun icon(name: String, build: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply(build).build()

    private fun ImageVector.Builder.stroked(block: PathBuilder.() -> Unit) {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block,
        )
    }

    private fun ImageVector.Builder.filled(block: PathBuilder.() -> Unit) {
        path(fill = SolidColor(Color.Black), pathBuilder = block)
    }
}
