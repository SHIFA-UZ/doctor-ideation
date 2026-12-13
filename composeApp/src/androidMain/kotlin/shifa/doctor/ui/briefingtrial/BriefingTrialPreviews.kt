package shifa.doctor.ui.briefingtrial

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.tooling.preview.Preview
import shifa.doctor.data.model.TrialBriefing
import shifa.doctor.data.model.TrialCase
import shifa.doctor.data.model.TrialFact
import shifa.doctor.data.model.TrialOpenCase
import shifa.doctor.ui.theme.PreviewTheme
import shifa.doctor.ui.widgets.LocalWideLayout

private val open =
    TrialOpenCase(
        TrialCase(2, 51, "Rustam Aliyev", "UZ", scored = 0, written = 2),
        listOf(
            TrialFact(
                "2019-04-11",
                "DIAGNOSIS",
                "HEART_CIRCULATION",
                "Gipertoniya, losartan 50 mg kuniga bir marta.",
                doctor = "Dr. A",
            ),
            TrialFact(
                "2026-11-20",
                "SYMPTOM",
                "LUNGS",
                "Ikki haftadan beri quruq yo‘tal, isitma yo‘q.",
                doctor = "Dr. B",
            ),
        ),
        listOf(
            TrialBriefing(
                21,
                "A",
                "2019-yildan beri gipertoniya, losartan 50 mg qabul qiladi. So‘nggi yillik ko‘rikda bosim 138/86. " +
                    "2026-yil noyabrda ikki haftalik quruq yo‘tal, isitmasiz, o‘pka toza.",
                score = 8,
            ),
            TrialBriefing(22, "B", "Bemorda gipertoniya bor. Yaqinda yo‘tal qayd etilgan."),
        ),
        expected = 2,
    )

private val opened =
    BriefingTrialUiState(
        open = open,
        drafts = mapOf(21L to TrialDraft(8, ""), 22L to TrialDraft()),
        factsShown = true,
    )

@Preview
@Composable
internal fun BriefingTrialPreview() = PreviewTheme { BriefingTrialContent(opened, BriefingTrialActions()) }

@Preview(widthDp = 760, heightDp = 800)
@Composable
internal fun BriefingTrialWidePreview() =
    PreviewTheme {
        CompositionLocalProvider(LocalWideLayout provides true) { BriefingTrialContent(opened, BriefingTrialActions()) }
    }

@Preview
@Composable
internal fun BriefingTrialOneMissingPreview() =
    PreviewTheme {
        BriefingTrialContent(
            BriefingTrialUiState(
                open = open.copy(briefings = open.briefings?.take(1)),
                drafts = mapOf(21L to TrialDraft()),
            ),
            BriefingTrialActions(),
        )
    }
