package ani.saikou.neo.phone

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ani.saikou.neo.phone.theme.PhoneColors
import ani.saikou.neo.phone.theme.PhoneDimensions

/**
 * A page that scrolls behind the bottom bar, with groups 20 dp apart. With [onBack] its [title] is in an app bar beside
 * Back; a tab's first page has no Back, and starts with a large title.
 */
@Composable
internal fun PhonePage(
    title: String,
    onBack: (() -> Unit)?,
    snackbars: SnackbarHostState? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    PhoneColumn {
        PhoneScaffold(
            topBar = { onBack?.let { PhoneAppBar(title, R.drawable.icon_arrow_back, stringResource(R.string.account_back), it) } },
            snackbars = snackbars,
        ) {
            if (onBack == null) {
                Text(
                    title,
                    style = MaterialTheme.typography.displaySmall,
                    modifier = Modifier.padding(top = PhoneDimensions.space3).semantics { heading() },
                )
            }
            content()
        }
    }
}

/** An app bar: [icon] on the way out, then the [title]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PhoneAppBar(
    title: String,
    @DrawableRes icon: Int,
    iconLabel: String,
    onIcon: () -> Unit,
    enabled: Boolean = true,
) {
    TopAppBar(
        title = { Text(title, modifier = if (title.isEmpty()) Modifier else Modifier.semantics { heading() }) },
        navigationIcon = {
            IconButton(onClick = onIcon, enabled = enabled) { Icon(painterResource(icon), contentDescription = iconLabel) }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = PhoneColors.bgBase),
    )
}

/** What a page on a tab sits in. The last of its [content] scrolls clear of the bottom bar, and snackbars show above it. */
@Composable
internal fun PhoneScaffold(
    topBar: @Composable () -> Unit,
    snackbars: SnackbarHostState? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val bar = LocalBarSpace.current
    Scaffold(
        topBar = topBar,
        bottomBar = { if (bar > 0.dp) Spacer(Modifier.height(bar)) },
        snackbarHost = { snackbars?.let { SnackbarHost(it) } },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PhoneDimensions.gutter)
                .padding(top = PhoneDimensions.space2, bottom = padding.calculateBottomPadding() + PhoneDimensions.space4),
            verticalArrangement = Arrangement.spacedBy(PhoneDimensions.space5),
            content = content,
        )
    }
}
