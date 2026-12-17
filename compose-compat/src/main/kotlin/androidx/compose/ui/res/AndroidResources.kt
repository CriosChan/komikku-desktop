package androidx.compose.ui.res

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.xml.sax.InputSource
import xyz.nulldev.androidcompat.res.ResourceTable
import java.io.StringReader

// androidx.compose.ui.res for Android resource ids (R.drawable.x…), read from the resources the build copied.

@Composable
fun painterResource(id: Int): Painter {
    val path = remember(id) { ResourceTable.filePath(id) }
    return if (path != null && path.endsWith(".xml")) {
        rememberVectorPainter(ImageVector.vectorResource(id))
    } else {
        val bitmap = remember(id) { ImageBitmap.loadResource(id) }
        remember(bitmap) { BitmapPainter(bitmap) }
    }
}

@Composable
fun ImageVector.Companion.vectorResource(id: Int): ImageVector {
    val density = LocalDensity.current
    return remember(id, density) { AndroidVectors.load(id, density) }
}

@Composable
fun ImageBitmap.Companion.imageResource(id: Int): ImageBitmap = remember(id) { ImageBitmap.loadResource(id) }

fun ImageBitmap.Companion.loadResource(id: Int): ImageBitmap = ResourceTable.open(id).use { loadImageBitmap(it) }

@Composable
fun colorResource(id: Int): Color = Color(ResourceTable.getColor(id))

@Composable
fun dimensionResource(id: Int): Dp = ResourceTable.getDimension(id).dp

@Composable
fun stringResource(id: Int): String = ResourceTable.getString(id)

@Composable
fun stringResource(id: Int, vararg formatArgs: Any): String = ResourceTable.getString(id, *formatArgs)

@Composable
fun stringArrayResource(id: Int): Array<String> = ResourceTable.getStringArray(id)

@Composable
fun pluralStringResource(id: Int, count: Int): String = ResourceTable.getQuantityString(id, count)

@Composable
fun pluralStringResource(id: Int, count: Int, vararg formatArgs: Any): String =
    ResourceTable.getQuantityString(id, count, *formatArgs)

/** Android vector drawable XML → ImageVector (theme attributes have no meaning here: icons are tinted anyway). */
object AndroidVectors {
    fun load(id: Int, density: Density): ImageVector {
        val xml = ResourceTable.open(id).use { it.readBytes().decodeToString() }
        return parse(resolve(xml), density)
    }

    // the desktop parser only knows "dp"/"px": "24.0dip" is Android's alias of dp
    fun parse(xml: String, density: Density): ImageVector =
        loadXmlImageVector(InputSource(StringReader(xml.replace(DIP, "$1dp\""))), density)

    private val DIP = Regex("([0-9.])dip\"")

    /** `?attr/…` → black, `@color/…` → its value, so the desktop parser gets plain colors. */
    fun resolve(xml: String): String = xml
        .replace(Regex("\"\\?(android:)?attr/[A-Za-z0-9_]+\"")) { "\"#FF000000\"" }
        .replace(Regex("\"@(android:)?color/([A-Za-z0-9_]+)\"")) { match ->
            val id = ResourceTable.identifier("color", match.groupValues[2])
            val color = runCatching { ResourceTable.getColor(id) }.getOrDefault(0xFF000000.toInt())
            "\"#%08X\"".format(color)
        }
}
