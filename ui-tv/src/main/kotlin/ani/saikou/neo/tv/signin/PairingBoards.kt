package ani.saikou.neo.tv.signin

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.home.AmbientBackdrop
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButtonRow
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.popularArt
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

// From the design (Figma "TV · Setup and sign-in"): the steps on the left with the code under them, and the QR code on a
// paper square on the right. Everything after the code is in the middle of the screen.
private val BoardStart = 80.dp
private val BoardTop = 54.dp
private val StepsWidth = 490.dp
private val StepSize = 44.dp
private val PaperStart = 600.dp
private val PaperTop = 90.dp
private val PaperSize = 300.dp
private val PaperPadding = 27.dp
private val MarkSize = 59.dp
private val MarkRoom = 67.dp
private val StatusWidth = 640.dp
private val StatusTitleWidth = 760.dp
private val TileSize = 56.dp
private val TileShape = RoundedCornerShape(18.dp)
private val DigitWidth = 64.dp
private val DigitHeight = 80.dp
private val BarWidth = 220.dp
private val BarHeight = 4.dp
private const val BAR_PART = 0.4f
private const val BAR_MILLIS = 1_400
private const val SPIN_MILLIS = 900
private const val MINUTE = 60

/** The code a phone connects with: [qrText] to scan, [code] to type, and [secondsLeft] until they run out. */
internal class BoardCode(
    val qrText: String,
    val code: String,
    val secondsLeft: Int,
)

/**
 * The board that waits for a phone: what to do there in [steps], the [code] once there is one, and a [note] about the last
 * phone under it. The first of the [buttons] takes focus.
 */
@Composable
internal fun CodeBoard(
    title: String,
    steps: List<AnnotatedString>,
    code: BoardCode?,
    note: @Composable () -> Unit,
    buttons: @Composable RowScope.(first: Modifier) -> Unit,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    Box(Modifier.fillMaxSize()) {
        AmbientBackdrop(popularArt())
        Column(Modifier.padding(start = BoardStart, top = BoardTop).width(StepsWidth)) {
            Text(title, style = typography.display, color = colors.textPrimary)
            Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                steps.forEachIndexed { index, step ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(StepSize).background(colors.glassMid, CircleShape), contentAlignment = Alignment.Center) {
                            Text("${index + 1}", style = typography.title, color = colors.textPrimary)
                        }
                        Text(step, style = typography.title.copy(fontWeight = FontWeight.Medium), color = colors.textPrimary)
                    }
                }
            }
            // As tall while the code is on its way, so the buttons stay where they are.
            Column(Modifier.padding(top = 14.dp).height(CodeHeight)) {
                if (code != null) {
                    Text(stringResource(R.string.sign_in_no_camera), style = typography.bodyLarge, color = colors.textSecondary)
                    val spoken = stringResource(R.string.sign_in_code_label, code.code.toList().joinToString(" "))
                    Text(
                        code.code.chunked(3).joinToString(" "),
                        style = typography.code.copy(fontSize = 48.sp, lineHeight = 54.sp),
                        color = colors.textPrimary,
                        modifier = Modifier.padding(top = 6.dp).clearAndSetSemantics { contentDescription = spoken },
                    )
                }
            }
            FirstFocus(Modifier.padding(top = 10.dp), buttons)
        }
        if (code != null) {
            Column(
                Modifier.padding(start = PaperStart, top = PaperTop).width(PaperSize),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Qr(code.qrText, PaperSize, PaperPadding, NeoTheme.dimensions.radiusPanel, mark = true)
                Text(lastsText(code.secondsLeft), style = typography.bodyLarge, color = colors.textSecondary)
                note()
            }
        }
    }
}

/**
 * What happens once a phone has found the TV, in the middle of the screen: a picture from [above], a [title] read out as it
 * changes, the [middle], a [body], what goes [below] it and the [buttons], whose first takes focus.
 */
@Composable
internal fun StatusBoard(
    title: String,
    body: String,
    above: @Composable () -> Unit = {},
    middle: @Composable () -> Unit = {},
    below: @Composable () -> Unit = {},
    buttons: @Composable RowScope.(first: Modifier) -> Unit,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AmbientBackdrop(popularArt())
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            above()
            Text(
                title,
                style = typography.display,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(StatusTitleWidth).semantics { liveRegion = LiveRegionMode.Polite },
            )
            middle()
            Text(
                body,
                style = typography.bodyLarge,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(StatusWidth),
            )
            below()
            FirstFocus(Modifier.padding(top = 8.dp), buttons)
        }
    }
}

/**
 * The phone's numbers, to check against the ones it shows. [body] says where to choose It matches, and [status] what the
 * TV is waiting for.
 */
@Composable
internal fun CheckCodeBoard(
    code: String,
    body: String,
    status: String,
    buttons: @Composable RowScope.(first: Modifier) -> Unit,
) {
    val spoken = stringResource(R.string.sign_in_check_label, code.toList().joinToString(" "))
    StatusBoard(
        stringResource(R.string.sign_in_check_title),
        body,
        middle = {
            Row(Modifier.clearAndSetSemantics { contentDescription = spoken }, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                code.forEachIndexed { index, digit ->
                    Digit(digit, if (index == code.length / 2) Modifier.padding(start = 20.dp) else Modifier)
                }
            }
        },
        below = { Status(status) },
        buttons = buttons,
    )
}

@Composable
private fun Digit(
    digit: Char,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    Box(
        modifier.size(DigitWidth, DigitHeight).background(colors.glassMid, RoundedCornerShape(NeoTheme.dimensions.radiusLg)),
        contentAlignment = Alignment.Center,
    ) { Text(digit.toString(), style = NeoTheme.typography.display, color = colors.textPrimary) }
}

/** An icon over a [StatusBoard]'s title, in the accent once a phone is on its way and in [tint] when something's wrong. */
@Composable
internal fun BoardTile(
    icon: ImageVector,
    tint: Color = NeoTheme.colors.accentText,
    fill: Color = NeoTheme.colors.accentSoft,
) = Box(Modifier.size(TileSize).background(fill, TileShape), contentAlignment = Alignment.Center) {
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(28.dp))
}

/** [BoardTile] for when something's wrong. */
@Composable
internal fun ProblemTile(icon: ImageVector) = BoardTile(icon, NeoTheme.colors.warning, NeoTheme.colors.glassMid)

/** A line with a part of it running along, while how long it takes isn't known. */
@Composable
internal fun WorkingBar() {
    val colors = NeoTheme.colors
    val at by rememberInfiniteTransition(label = "working").animateFloat(
        0f,
        1f,
        infiniteRepeatable(tween(BAR_MILLIS, easing = LinearEasing), RepeatMode.Restart),
        label = "at",
    )
    Canvas(Modifier.size(BarWidth, BarHeight).clip(CircleShape)) {
        drawRect(colors.glassHigh)
        val part = size.width * BAR_PART
        drawRect(colors.accentFill, Offset(-part + (size.width + part) * at, 0f), Size(part, size.height))
    }
}

/**
 * The buttons, with focus on the first. When the focused button of the board before goes, focus can land on the new one
 * before it watches for focus, and it then has focus without showing it (seen on the Fire TV going to Signed in). So focus
 * is let go, and taken again a frame later.
 */
@Composable
private fun FirstFocus(
    modifier: Modifier,
    buttons: @Composable RowScope.(first: Modifier) -> Unit,
) {
    val first = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    NeoButtonRow(modifier) { buttons(Modifier.focusRequester(first)) }
    LaunchedEffect(Unit) {
        focusManager.clearFocus()
        withFrameNanos {}
        val _ = runCatching { first.requestFocus() }
    }
}

@Composable
private fun lastsText(secondsLeft: Int): String {
    val minutes = (secondsLeft + MINUTE - 1) / MINUTE
    return pluralStringResource(R.plurals.sign_in_lasts, minutes, minutes)
}

/** A reason the last phone left and what to do next, under a code. Read out when it appears. [lost] shows the no-connection icon. */
@Composable
internal fun Note(
    reason: String,
    next: String,
    lost: Boolean,
) {
    val colors = NeoTheme.colors
    val style = NeoTheme.typography.body
    Row(
        Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            if (lost) NeoIcons.WifiOff else NeoIcons.Warning,
            contentDescription = null,
            tint = colors.warning,
            modifier = Modifier.padding(top = 2.dp).size(18.dp),
        )
        Column {
            Text(reason, style = style, color = colors.textPrimary)
            Text(next, style = style, color = colors.textSecondary)
        }
    }
}

/**
 * A QR code to scan: dark modules on a paper square, [size] across. With the [mark] in the middle, the code carries enough
 * to spare that what the mark covers can still be read.
 */
@Composable
internal fun Qr(
    text: String,
    size: Dp,
    padding: Dp = 12.dp,
    corner: Dp = 14.dp,
    mark: Boolean = false,
) {
    val paper = NeoTheme.colors.textPrimary
    val ink = NeoTheme.colors.bgBase
    val matrix =
        remember(text, mark) {
            val spare = if (mark) ErrorCorrectionLevel.H else ErrorCorrectionLevel.L
            val hints = mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to spare)
            QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
        }
    Box(
        Modifier.size(size).background(paper, RoundedCornerShape(corner)).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().padding(padding)) {
            val cell = this.size.width / matrix.width
            for (y in 0 until matrix.height) {
                for (x in 0 until matrix.width) {
                    if (matrix[x, y]) drawRect(ink, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
                }
            }
        }
        if (mark) {
            Box(Modifier.size(MarkRoom).background(paper, CircleShape), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.saikou_neo_mark), contentDescription = null, modifier = Modifier.size(MarkSize))
            }
        }
    }
}

/** A small spinner and [text], read out as it changes. */
@Composable
internal fun Status(text: String) {
    val colors = NeoTheme.colors
    Row(
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spinner(16.dp, colors.textSecondary)
        Text(text, style = NeoTheme.typography.body, color = colors.textSecondary)
    }
}

@Composable
private fun Spinner(
    size: Dp,
    tint: Color,
) {
    val angle by rememberInfiniteTransition(label = "spinner").animateFloat(
        0f,
        360f,
        infiniteRepeatable(tween(SPIN_MILLIS, easing = LinearEasing), RepeatMode.Restart),
        label = "angle",
    )
    Icon(NeoIcons.Busy, contentDescription = null, tint = tint, modifier = Modifier.size(size).rotate(angle))
}

private val CodeHeight = 98.dp
