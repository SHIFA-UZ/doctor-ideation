package shifa.doctor.ui.intelligence

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.allow
import shifa.doctor.generated.resources.notNow
import shifa.doctor.generated.resources.trainingConsentBody
import shifa.doctor.generated.resources.trainingConsentTitle
import shifa.doctor.ui.emailcode.codeBanner
import shifa.doctor.ui.profile.ProfileSheet
import shifa.doctor.ui.theme.ShifaColors
import shifa.doctor.ui.theme.ShifaSize
import shifa.doctor.ui.theme.ShifaSpacing
import shifa.doctor.ui.theme.ShifaTextStyles
import shifa.doctor.ui.widgets.ShifaSecondaryButton
import shifa.doctor.ui.widgets.ShifaTray
import shifa.doctor.utils.tr

/**
 * The one consent (INTEL-11, board 7 of the Sevara canvas; not on the `DaIntel` board): may Shifa train its AI on the
 * doctor's chats. Asked once, over Intelligence. The two answers are buttons of the same weight and nothing is chosen
 * beforehand; closing the sheet records nothing. The answer can be changed under Profile, Privacy & data.
 */
@Composable
internal fun TrainingConsentSheet(
    state: IntelligenceUiState,
    actions: IntelligenceActions,
) = ProfileSheet(actions.closeConsent, confirmHide = { !state.consentSaving }) {
    ShifaTray(tr(Res.string.trainingConsentTitle), actions.closeConsent) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = ShifaSpacing.Inset.Md).padding(bottom = ShifaSpacing.Inset.Md),
            verticalArrangement = Arrangement.spacedBy(ShifaSpacing.Stack.Md),
        ) {
            codeBanner(state.consentError)?.invoke()
            Text(
                tr(Res.string.trainingConsentBody),
                style = ShifaTextStyles.dialogBody(),
                color = ShifaColors.Text.Secondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(ShifaSize.S12)) {
                ShifaSecondaryButton(
                    tr(Res.string.notNow),
                    { actions.answerConsent(false) },
                    Modifier.weight(1f),
                    enabled = !state.consentSaving,
                )
                ShifaSecondaryButton(
                    tr(Res.string.allow),
                    { actions.answerConsent(true) },
                    Modifier.weight(1f),
                    enabled = !state.consentSaving,
                )
            }
        }
    }
}
