package dev.finall.hyperkeepass.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object PassIcons {

    private fun lucide(
        name: String,
        strokeWidth: Float = 1.9f,
        block: ImageVector.Builder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply(block).build()

    private fun ImageVector.Builder.strokePath(
        strokeWidth: Float = 1.9f,
        pathBuilder: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ) {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = pathBuilder,
        )
    }

    val ShieldKey: ImageVector by lazy {
        lucide("ShieldKey") {
            strokePath {
                moveTo(12f, 2f)
                lineTo(4f, 5f)
                verticalLineTo(11f)
                curveTo(4f, 16.5f, 7.4f, 20.7f, 12f, 22f)
                curveTo(16.6f, 20.7f, 20f, 16.5f, 20f, 11f)
                verticalLineTo(5f)
                close()
            }
            strokePath {
                moveTo(12f, 9f)
                arcTo(2f, 2f, 0f, true, false, 12f, 13f)
                arcTo(2f, 2f, 0f, true, false, 12f, 9f)
                moveTo(12f, 13f)
                verticalLineTo(16f)
            }
        }
    }

    val ClockOtp: ImageVector by lazy {
        lucide("ClockOtp") {
            strokePath {
                moveTo(12f, 3f)
                arcTo(9f, 9f, 0f, true, false, 12f, 21f)
                arcTo(9f, 9f, 0f, true, false, 12f, 3f)
            }
            strokePath {
                moveTo(12f, 7f)
                verticalLineTo(12f)
                lineTo(15.5f, 14f)
            }
        }
    }

    val SparklesGen: ImageVector by lazy {
        lucide("SparklesGen") {
            strokePath {
                moveTo(12f, 3f)
                lineTo(13.8f, 8.2f)
                lineTo(19f, 10f)
                lineTo(13.8f, 11.8f)
                lineTo(12f, 17f)
                lineTo(10.2f, 11.8f)
                lineTo(5f, 10f)
                lineTo(10.2f, 8.2f)
                close()
            }
            strokePath {
                moveTo(19f, 15f)
                verticalLineTo(19f)
                moveTo(17f, 17f)
                horizontalLineTo(21f)
            }
        }
    }

    val Search: ImageVector by lazy {
        lucide("Search") {
            strokePath {
                moveTo(11f, 4f)
                arcTo(7f, 7f, 0f, true, false, 11f, 18f)
                arcTo(7f, 7f, 0f, true, false, 11f, 4f)
            }
            strokePath {
                moveTo(20f, 20f)
                lineTo(16.2f, 16.2f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        lucide("Plus") {
            strokePath {
                moveTo(12f, 5f)
                verticalLineTo(19f)
                moveTo(5f, 12f)
                horizontalLineTo(19f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        lucide("Settings") {
            strokePath {
                moveTo(12f, 9f)
                arcTo(3f, 3f, 0f, true, false, 12f, 15f)
                arcTo(3f, 3f, 0f, true, false, 12f, 9f)
            }
            strokePath {
                moveTo(19.4f, 15f)
                arcTo(1.65f, 1.65f, 0f, false, false, 19.73f, 16.82f)
                lineTo(19.79f, 16.88f)
                arcTo(2f, 2f, 0f, true, true, 16.96f, 19.71f)
                lineTo(16.9f, 19.65f)
                arcTo(1.65f, 1.65f, 0f, false, false, 15.08f, 19.32f)
                arcTo(1.65f, 1.65f, 0f, false, false, 14.08f, 20.83f)
                verticalLineTo(21f)
                arcTo(2f, 2f, 0f, true, true, 10.08f, 21f)
                verticalLineTo(20.91f)
                arcTo(1.65f, 1.65f, 0f, false, false, 9f, 19.4f)
                arcTo(1.65f, 1.65f, 0f, false, false, 7.18f, 19.73f)
                lineTo(7.12f, 19.79f)
                arcTo(2f, 2f, 0f, true, true, 4.29f, 16.96f)
                lineTo(4.35f, 16.9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 4.68f, 15.08f)
                arcTo(1.65f, 1.65f, 0f, false, false, 3.17f, 14.08f)
                horizontalLineTo(3f)
                arcTo(2f, 2f, 0f, true, true, 3f, 10.08f)
                horizontalLineTo(3.09f)
                arcTo(1.65f, 1.65f, 0f, false, false, 4.6f, 9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 4.27f, 7.18f)
                lineTo(4.21f, 7.12f)
                arcTo(2f, 2f, 0f, true, true, 7.04f, 4.29f)
                lineTo(7.1f, 4.35f)
                arcTo(1.65f, 1.65f, 0f, false, false, 8.92f, 4.68f)
                horizontalLineTo(9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 10f, 3.17f)
                verticalLineTo(3f)
                arcTo(2f, 2f, 0f, true, true, 14f, 3f)
                verticalLineTo(3.09f)
                arcTo(1.65f, 1.65f, 0f, false, false, 15f, 4.6f)
                arcTo(1.65f, 1.65f, 0f, false, false, 16.82f, 4.27f)
                lineTo(16.88f, 4.21f)
                arcTo(2f, 2f, 0f, true, true, 19.71f, 7.04f)
                lineTo(19.65f, 7.1f)
                arcTo(1.65f, 1.65f, 0f, false, false, 19.32f, 8.92f)
                verticalLineTo(9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 20.83f, 10f)
                horizontalLineTo(21f)
                arcTo(2f, 2f, 0f, true, true, 21f, 14f)
                horizontalLineTo(20.91f)
                arcTo(1.65f, 1.65f, 0f, false, false, 19.4f, 15f)
                close()
            }
        }
    }

    val Lock: ImageVector by lazy {
        lucide("Lock") {
            strokePath {
                moveTo(7f, 11f)
                verticalLineTo(7f)
                arcTo(5f, 5f, 0f, false, true, 17f, 7f)
                verticalLineTo(11f)
            }
            strokePath {
                moveTo(5f, 11f)
                horizontalLineTo(19f)
                arcTo(2f, 2f, 0f, false, true, 21f, 13f)
                verticalLineTo(19f)
                arcTo(2f, 2f, 0f, false, true, 19f, 21f)
                horizontalLineTo(5f)
                arcTo(2f, 2f, 0f, false, true, 3f, 19f)
                verticalLineTo(13f)
                arcTo(2f, 2f, 0f, false, true, 5f, 11f)
                close()
            }
        }
    }

    val Fingerprint: ImageVector by lazy {
        lucide("Fingerprint") {
            strokePath {
                moveTo(12f, 10f)
                arcTo(2f, 2f, 0f, false, false, 10f, 12f)
                curveTo(10f, 14.5f, 9.5f, 16.5f, 8.5f, 18.5f)
            }
            strokePath {
                moveTo(14f, 12f)
                curveTo(14f, 15f, 13.5f, 17.5f, 12f, 20f)
            }
            strokePath {
                moveTo(7f, 12f)
                arcTo(5f, 5f, 0f, false, true, 17f, 12f)
                curveTo(17f, 15f, 16.5f, 17.5f, 15.5f, 19.5f)
            }
            strokePath {
                moveTo(4.5f, 11f)
                arcTo(7.5f, 7.5f, 0f, false, true, 19.5f, 11f)
                curveTo(19.5f, 14f, 19.2f, 16.5f, 18.5f, 18.5f)
            }
        }
    }

    val Copy: ImageVector by lazy {
        lucide("Copy") {
            strokePath {
                moveTo(9f, 9f)
                horizontalLineTo(19f)
                arcTo(2f, 2f, 0f, false, true, 21f, 11f)
                verticalLineTo(19f)
                arcTo(2f, 2f, 0f, false, true, 19f, 21f)
                horizontalLineTo(9f)
                arcTo(2f, 2f, 0f, false, true, 7f, 19f)
                verticalLineTo(11f)
                arcTo(2f, 2f, 0f, false, true, 9f, 9f)
                close()
            }
            strokePath {
                moveTo(5f, 15f)
                horizontalLineTo(4f)
                arcTo(2f, 2f, 0f, false, true, 2f, 13f)
                verticalLineTo(5f)
                arcTo(2f, 2f, 0f, false, true, 4f, 3f)
                horizontalLineTo(14f)
                arcTo(2f, 2f, 0f, false, true, 16f, 5f)
                verticalLineTo(6f)
            }
        }
    }

    val Eye: ImageVector by lazy {
        lucide("Eye") {
            strokePath {
                moveTo(2f, 12f)
                curveTo(4.5f, 7f, 8f, 5f, 12f, 5f)
                curveTo(16f, 5f, 19.5f, 7f, 22f, 12f)
                curveTo(19.5f, 17f, 16f, 19f, 12f, 19f)
                curveTo(8f, 19f, 4.5f, 17f, 2f, 12f)
                close()
            }
            strokePath {
                moveTo(12f, 9f)
                arcTo(3f, 3f, 0f, true, false, 12f, 15f)
                arcTo(3f, 3f, 0f, true, false, 12f, 9f)
            }
        }
    }

    val EyeOff: ImageVector by lazy {
        lucide("EyeOff") {
            strokePath {
                moveTo(3f, 3f)
                lineTo(21f, 21f)
            }
            strokePath {
                moveTo(10.6f, 10.6f)
                arcTo(2f, 2f, 0f, false, false, 13.4f, 13.4f)
            }
            strokePath {
                moveTo(6.5f, 6.5f)
                curveTo(4.5f, 8f, 3f, 9.8f, 2f, 12f)
                curveTo(4.5f, 17f, 8f, 19f, 12f, 19f)
                curveTo(14f, 19f, 15.8f, 18.4f, 17.5f, 17.4f)
            }
            strokePath {
                moveTo(9.9f, 5.2f)
                curveTo(10.6f, 5.1f, 11.3f, 5f, 12f, 5f)
                curveTo(16f, 5f, 19.5f, 7f, 22f, 12f)
                curveTo(21.4f, 13.2f, 20.6f, 14.3f, 19.7f, 15.2f)
            }
        }
    }

    val Refresh: ImageVector by lazy {
        lucide("Refresh") {
            strokePath {
                moveTo(21f, 12f)
                arcTo(9f, 9f, 0f, true, true, 18.4f, 5.6f)
                lineTo(21f, 8f)
            }
            strokePath {
                moveTo(21f, 3f)
                verticalLineTo(8f)
                horizontalLineTo(16f)
            }
        }
    }

    val KeyPasskey: ImageVector by lazy {
        lucide("KeyPasskey") {
            strokePath {
                moveTo(7.5f, 15.5f)
                arcTo(4.5f, 4.5f, 0f, true, true, 12f, 11f)
                lineTo(20f, 3f)
                moveTo(17f, 6f)
                lineTo(19.5f, 8.5f)
                moveTo(14.5f, 8.5f)
                lineTo(17f, 11f)
            }
        }
    }

    val Back: ImageVector by lazy {
        lucide("Back") {
            strokePath {
                moveTo(15f, 18f)
                lineTo(9f, 12f)
                lineTo(15f, 6f)
            }
        }
    }

    val Edit: ImageVector by lazy {
        lucide("Edit") {
            strokePath {
                moveTo(12f, 20f)
                horizontalLineTo(21f)
            }
            strokePath {
                moveTo(16.5f, 3.5f)
                arcTo(2.12f, 2.12f, 0f, false, true, 19.5f, 6.5f)
                lineTo(7f, 19f)
                lineTo(3f, 20f)
                lineTo(4f, 16f)
                close()
            }
        }
    }

    val Trash: ImageVector by lazy {
        lucide("Trash") {
            strokePath {
                moveTo(3f, 6f)
                horizontalLineTo(21f)
                moveTo(8f, 6f)
                verticalLineTo(4f)
                horizontalLineTo(16f)
                verticalLineTo(6f)
            }
            strokePath {
                moveTo(6f, 6f)
                lineTo(7f, 20f)
                arcTo(2f, 2f, 0f, false, false, 9f, 21f)
                horizontalLineTo(15f)
                arcTo(2f, 2f, 0f, false, false, 17f, 20f)
                lineTo(18f, 6f)
            }
        }
    }

    val Folder: ImageVector by lazy {
        lucide("Folder") {
            strokePath {
                moveTo(3f, 7f)
                arcTo(2f, 2f, 0f, false, true, 5f, 5f)
                horizontalLineTo(9.5f)
                lineTo(11.5f, 7.5f)
                horizontalLineTo(19f)
                arcTo(2f, 2f, 0f, false, true, 21f, 9.5f)
                verticalLineTo(17.5f)
                arcTo(2f, 2f, 0f, false, true, 19f, 19.5f)
                horizontalLineTo(5f)
                arcTo(2f, 2f, 0f, false, true, 3f, 17.5f)
                close()
            }
        }
    }

    val QrScan: ImageVector by lazy {
        lucide("QrScan") {
            strokePath {
                moveTo(3f, 7f); verticalLineTo(5f); arcTo(2f, 2f, 0f, false, true, 5f, 3f); horizontalLineTo(7f)
                moveTo(17f, 3f); horizontalLineTo(19f); arcTo(2f, 2f, 0f, false, true, 21f, 5f); verticalLineTo(7f)
                moveTo(21f, 17f); verticalLineTo(19f); arcTo(2f, 2f, 0f, false, true, 19f, 21f); horizontalLineTo(17f)
                moveTo(7f, 21f); horizontalLineTo(5f); arcTo(2f, 2f, 0f, false, true, 3f, 19f); verticalLineTo(17f)
            }
            strokePath {
                moveTo(7f, 12f); horizontalLineTo(17f)
            }
        }
    }

    val Close: ImageVector by lazy {
        lucide("Close") {
            strokePath {
                moveTo(18f, 6f)
                lineTo(6f, 18f)
                moveTo(6f, 6f)
                lineTo(18f, 18f)
            }
        }
    }
}
