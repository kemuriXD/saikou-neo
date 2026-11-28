package ani.saikou.neo.tv.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ani.saikou.neo.shared.report.PhoneHandOff
import ani.saikou.neo.tv.R

/** As it shows: the code being kept looks the same as the offer, so focus stays on Add details on my phone. */
internal fun PhoneHandOff.shown(): PhoneHandOff = if (this == PhoneHandOff.Handing) PhoneHandOff.Ready else this

/** Where the report went: the phone's name when there's one, or "your paired phones". */
@Composable
internal fun onPhoneText(onPhone: PhoneHandOff.OnPhone): String =
    onPhone.phones.singleOrNull()?.let { stringResource(R.string.report_on_phone_body, it) }
        ?: stringResource(R.string.report_on_phones_body)
