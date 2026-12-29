package app.automotion.ui.home

import androidx.compose.material3.Text
import app.automotion.ui.AppDialog
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.automotion.R
import app.automotion.platform.MobileData
import app.automotion.ui.theme.Am

@Composable
fun MobileDataDialog() {
    if (MobileData.question == null) return
    AppDialog(
        onDismissRequest = { MobileData.answer(false) },
        title = { Text(stringResource(R.string.mobile_data_title), color = Am.Navy) },
        text = { Text(stringResource(R.string.mobile_data_body), color = Am.Navy) },
        confirmButton = { DialogPill(stringResource(R.string.mobile_data_use)) { MobileData.answer(true) } },
        dismissButton = { DialogPill(stringResource(R.string.update_not_now), primary = false) { MobileData.answer(false) } },
        containerColor = Am.Card,
    )
}
