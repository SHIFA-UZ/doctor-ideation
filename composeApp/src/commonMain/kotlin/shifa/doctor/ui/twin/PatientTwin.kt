package shifa.doctor.ui.twin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.Instant
import shifa.doctor.data.ai.aiRepository
import shifa.doctor.data.api.requestId
import shifa.doctor.data.api.toUserMessage
import shifa.doctor.data.model.PatientTwin
import shifa.doctor.data.model.SpokenAudio
import shifa.doctor.data.model.TwinBriefingStep
import shifa.doctor.data.model.TwinEntry
import shifa.doctor.data.model.TwinQuestionTurn
import shifa.doctor.data.model.TwinRegion
import shifa.doctor.data.profile.profileRepository
import shifa.doctor.data.storage.AppLanguage
import shifa.doctor.data.storage.languageStorage
import shifa.doctor.data.subscription.DoctorFeature
import shifa.doctor.data.twin.TwinRepository
import shifa.doctor.data.twin.twinRepository
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.ic_sparkles_16
import shifa.doctor.generated.resources.twinAlwaysRelevant
import shifa.doctor.generated.resources.twinAlwaysRelevantEmpty
import shifa.doctor.generated.resources.twinAskFailed
import shifa.doctor.generated.resources.twinAskTitle
import shifa.doctor.generated.resources.twinBriefOn
import shifa.doctor.generated.resources.twinBriefPatient
import shifa.doctor.generated.resources.twinBriefingFailed
import shifa.doctor.generated.resources.twinCredit
import shifa.doctor.generated.resources.twinFactsCount
import shifa.doctor.generated.resources.twinFactsToConfirm
import shifa.doctor.generated.resources.twinHasInformation
import shifa.doctor.generated.resources.twinLastOn
import shifa.doctor.generated.resources.twinLoadFailed
import shifa.doctor.generated.resources.twinNeedsAttention
import shifa.doctor.generated.resources.twinNothingRecorded
import shifa.doctor.generated.resources.twinSubtitle
import shifa.doctor.generated.resources.twinTitle
import shifa.doctor.generated.resources.twinToothNumber
import shifa.doctor.generated.resources.twinVisitPlannedOn
import shifa.doctor.ui.briefingtrial.BriefingTrialSheet
import shifa.doctor.ui.calendar.longDate
import shifa.doctor.ui.emailcode.CodeBanner
import shifa.doctor.ui.speech.LocalDictation
import shifa.doctor.ui.speech.rememberAllowed
import shifa.doctor.ui.speech.rememberDictation
import shifa.doctor.ui.theme.ShifaColors
import shifa.doctor.ui.theme.ShifaDimens
import shifa.doctor.ui.theme.ShifaRadius
import shifa.doctor.ui.theme.ShifaSize
import shifa.doctor.ui.theme.ShifaSpacing
import shifa.doctor.ui.theme.ShifaTextStyles
import shifa.doctor.ui.visit.factTypeLabel
import shifa.doctor.ui.widgets.AlertChip
import shifa.doctor.ui.widgets.AlertTone
import shifa.doctor.ui.widgets.SegmentedTabs
import shifa.doctor.ui.widgets.ShifaButtonSize
import shifa.doctor.ui.widgets.ShifaLoadError
import shifa.doctor.ui.widgets.ShifaSecondaryButton
import shifa.doctor.ui.widgets.ShifaSheetHost
import shifa.doctor.ui.widgets.ShifaSkeleton
import shifa.doctor.ui.widgets.TabItem
import shifa.doctor.utils.PracticeClock
import shifa.doctor.utils.SpeechPlayer
import shifa.doctor.utils.createSpeechPlayer
import shifa.doctor.utils.isIdeationSite
import shifa.doctor.utils.tr

@Stable
data class PatientTwinUiState(
    val twin: PatientTwin? = null,
    val error: CodeBanner? = null,
    // The place chosen on the figure and in the list under it (a backend region name); null until the twin is read,
    // and when the view shown has nothing to open on.
    val region: String? = null,
    // TWIN-03: the view of the figure; its groups are the ones offered.
    val layer: TwinLayer = TwinLayer.Organs,
    // TWIN-02: the tooth chosen under Teeth (FDI number), and the briefing asked for.
    val tooth: Int? = null,
    val briefing: TwinBriefingUi? = null,
    // TWIN-05: the history shows the whole patient until the doctor chooses a place; then that place's entries.
    val whole: Boolean = true,
    // TWIN-05: the history's period (a year, or null for all of them), its filter and its search.
    val year: Int? = null,
    val filter: HistoryFilter = HistoryFilter.All,
    val search: String = "",
) {
    /** TWIN-05: whether the history shows less than everything, so "Clear filters" has something to clear. */
    val narrowed: Boolean get() = !whole || year != null || filter != HistoryFilter.All || search.isNotBlank()

    fun statusOf(region: String): String = twin?.region(region)?.status ?: TwinRegion.NONE

    /** TWIN-03: how many confirmed facts and documents [layer]'s groups hold, for its tab. */
    fun count(layer: TwinLayer): Int = BodyRegion.of(layer).sumOf { twin?.region(it.key)?.factCount ?: 0 }

    /** TWIN-03: what the list under the figure offers: General, then the groups of the view shown. */
    internal val groups: List<BodyRegion> get() = listOf(BodyRegion.General) + BodyRegion.of(layer)

    /** The teeth that have anything on file, in FDI order. */
    val teeth: List<Int> get() = twin?.entriesOf(TEETH)?.mapNotNull { it.tooth }?.distinct()?.sorted().orEmpty()

    /** Whether a briefing can be written there: it needs a confirmed fact. */
    fun briefable(
        region: String?,
        tooth: Int? = null,
    ): Boolean =
        twin?.entries.orEmpty().any {
            it.isFact && (region == null || it.region == region) && (tooth == null || it.tooth == tooth)
        }

    companion object {
        const val TEETH = "TEETH_MOUTH"
    }
}

/**
 * A briefing asked for (TWIN-02): what it is about, then its text or its failure; neither yet while it is written.
 * TWIN-10: Sevara tells it step by step, aloud when the voice works.
 */
data class TwinBriefingUi(
    val region: String? = null,
    val tooth: Int? = null,
    val text: String? = null,
    val factCount: Int = 0,
    val error: CodeBanner? = null,
    // TWIN-10: the steps of the story and the one being told.
    val steps: List<TwinBriefingStep> = emptyList(),
    val step: Int = 0,
    // The story runs on by itself (false: paused, or told to its end).
    val playing: Boolean = false,
    val finished: Boolean = false,
    // The doctor wants the voice; [voiceFailed] when it couldn't be had, and the story goes on as text.
    val sound: Boolean = true,
    val voiceFailed: Boolean = false,
    // The step's clip is playing now (false while it is fetched, and without the voice).
    val speaking: Boolean = false,
    // TWIN-12: the question being written, whether Sevara is answering one, her answer on show (until the story
    // goes on), a failed question, and this briefing's questions so far (they go along with a follow-up).
    val question: String = "",
    val asking: Boolean = false,
    val answer: TwinAnswerUi? = null,
    val askError: CodeBanner? = null,
    val asked: List<TwinAnswerUi> = emptyList(),
    // TWIN-14: Sevara asked outside a briefing: no story, only her, the question and her answers.
    val askOnly: Boolean = false,
) {
    val writing: Boolean get() = text == null && error == null

    /** Whether the steps are spoken: the doctor wants the voice and it has not failed. */
    val voiced: Boolean get() = sound && !voiceFailed

    /** The keys of the entries told so far, the step being told included. */
    val told: Set<String> get() = steps.take(step + 1).flatMap { it.entries }.toSet()

    /** The keys of the entries the step being told is about. */
    val telling: Set<String> get() = steps.getOrNull(step)?.entries.orEmpty().toSet()
}

/** TWIN-12: a question the doctor asked during the briefing, Sevara's answer and the entries it rests on. */
data class TwinAnswerUi(
    val question: String,
    val text: String,
    val entries: List<String> = emptyList(),
)

/** The patient twin (TWIN-01): read on open and on every return to the record; a failed re-read keeps what shows. */
class PatientTwinViewModel(
    private val patientId: Long,
    private val repo: TwinRepository = twinRepository,
    private val language: () -> AppLanguage = { languageStorage.language.value },
    // TWIN-10: Sevara's voice for one step (`POST ai/speak`) and what plays it.
    private val speak: suspend (String, AppLanguage) -> Result<SpokenAudio> = { text, lang ->
        aiRepository.speak(text, lang)
    },
    player: () -> SpeechPlayer = ::createSpeechPlayer,
) : ViewModel() {
    private val player by lazy(player)

    // What was read last in this session shows at once; load() reads it again.
    private val _state =
        MutableStateFlow(PatientTwinUiState().let { s -> repo.remembered(patientId)?.let { opened(s, it) } ?: s })
    val state: StateFlow<PatientTwinUiState> = _state.asStateFlow()

    private var reading: Job? = null

    fun load() {
        reading?.cancel()
        reading =
            viewModelScope.launch {
                repo.twin(patientId).fold(
                    { twin ->
                        _state.update { opened(it, twin) }
                    },
                    { e ->
                        val banner = CodeBanner(e.toUserMessage(Res.string.twinLoadFailed), requestId = e.requestId)
                        _state.update { it.copy(error = banner.takeIf { _ -> it.twin == null }) }
                    },
                )
            }
    }

    /**
     * A place is chosen; one the view shown doesn't offer brings its own view with it. The history follows it
     * (TWIN-05).
     */
    fun select(region: String) =
        _state.update {
            it.copy(
                region = region,
                tooth = null,
                layer = BodyRegion.of(region)?.viewFrom(it.layer) ?: it.layer,
                whole = false,
            )
        }

    /** TWIN-05: the history of the whole patient again; the place stays chosen on the figure. */
    fun wholePatient() = _state.update { it.copy(whole = true, tooth = null) }

    /** TWIN-05: the history's period, a year or null for all of them. */
    fun period(year: Int?) = _state.update { it.copy(year = year) }

    fun only(filter: HistoryFilter) = _state.update { it.copy(filter = filter) }

    fun search(text: String) = _state.update { it.copy(search = text) }

    /** TWIN-05: a month of one place on the timeline: that place, in that year. */
    fun month(
        region: String,
        year: Int,
    ) {
        select(region)
        period(year)
    }

    /** TWIN-05: everything again: the whole patient, all years, every kind, no search. */
    fun clearHistory() =
        _state.update {
            it.copy(whole = true, tooth = null, year = null, filter = HistoryFilter.All, search = "")
        }

    /** A tooth under Teeth, or null for all of them. */
    fun tooth(number: Int?) = _state.update { it.copy(tooth = number) }

    private var briefing: Job? = null
    private var telling: Job? = null

    // The clips of the briefing shown, by step: fetched once, the next one while the current one plays.
    private val clips = mutableMapOf<Int, Deferred<SpokenAudio?>>()
    private var playerUsed = false

    /**
     * TWIN-02: a briefing of the whole patient, of [region], or of [tooth]; a newer one replaces the one in work.
     * TWIN-10: once written, Sevara tells it from its first step.
     */
    fun brief(
        region: String?,
        tooth: Int? = null,
    ) {
        hush()
        briefing?.cancel()
        _state.update { it.copy(briefing = TwinBriefingUi(region, tooth, sound = it.briefing?.sound ?: true)) }
        briefing =
            viewModelScope.launch {
                repo.briefing(patientId, region, tooth, language()).fold(
                    { b ->
                        _state.update { s ->
                            s.copy(
                                briefing =
                                    s.briefing?.copy(text = b.briefing, factCount = b.factCount, steps = b.story),
                            )
                        }
                        tell(0)
                    },
                    { e ->
                        val banner =
                            CodeBanner(e.toUserMessage(Res.string.twinBriefingFailed), requestId = e.requestId)
                        _state.update { s -> s.copy(briefing = s.briefing?.copy(error = banner)) }
                    },
                )
            }
    }

    /**
     * TWIN-14: Sevara asked from anywhere in the record, without a briefing: the same dialog with only her, the
     * question and her answers. The twin is read if it isn't yet, for the answers' sources.
     */
    fun openAsk() {
        hush()
        briefing?.cancel()
        _state.update {
            it.copy(briefing = TwinBriefingUi(text = "", askOnly = true, sound = it.briefing?.sound ?: true))
        }
        if (_state.value.twin == null) load()
    }

    fun retryBriefing() {
        _state.value.briefing?.let { brief(it.region, it.tooth) }
    }

    fun closeBriefing() {
        hush()
        briefing?.cancel()
        _state.update { it.copy(briefing = null) }
    }

    /** TWIN-10: play or pause. Playing goes on with the step shown, from its start; after the end, from the first. */
    fun playPause() {
        val b = _state.value.briefing ?: return
        when {
            b.steps.isEmpty() -> Unit
            b.playing -> pauseStory()
            else -> tell(if (b.finished) 0 else b.step)
        }
    }

    /** TWIN-10: the story stops where it is (the pause button, the app or the tab left). */
    fun pauseStory() {
        val b = _state.value.briefing ?: return
        // TWIN-12: an answer being said stops too; a question still awaited goes on.
        if (!b.playing && !b.speaking) return
        stopTelling()
        story { it.copy(playing = false, speaking = false) }
    }

    /** TWIN-10: another step, by its row or by the arrows: told now while playing, only shown while paused. */
    fun step(index: Int) {
        val b = _state.value.briefing ?: return
        if (index !in b.steps.indices) return
        if (b.playing) {
            tell(index)
        } else {
            // TWIN-12: stepping on leaves an answer (and one still awaited) behind.
            stopTelling()
            story { it.copy(step = index, finished = false, answer = null, asking = false, speaking = false) }
        }
    }

    /** TWIN-12: the question as the doctor writes it, and words dictated into it. */
    fun question(text: String) = story { it.copy(question = text.take(MAX_QUESTION), askError = null) }

    fun dictated(text: String) =
        story {
            val whole = listOf(it.question.trim(), text.trim()).filter(String::isNotEmpty).joinToString(" ")
            it.copy(question = whole.take(MAX_QUESTION), askError = null)
        }

    /**
     * TWIN-12: asks Sevara the question written. The story pauses where it is; her answer comes from the confirmed
     * facts with its sources, is shown in her words' place and said aloud when the voice is on. Play goes on with the
     * story. A failed question stays in the field to be asked again.
     */
    fun ask() {
        val b = _state.value.briefing ?: return
        val question = b.question.trim()
        if (question.isEmpty() || b.asking || b.writing || b.error != null) return
        stopTelling()
        story { it.copy(playing = false, speaking = false, asking = true, askError = null, answer = null) }
        val earlier = b.asked.map { TwinQuestionTurn(it.question, it.text) }
        telling =
            viewModelScope.launch {
                repo.ask(patientId, question, earlier, language()).fold(
                    { a ->
                        val turn = TwinAnswerUi(question, a.answer, a.entries)
                        story {
                            it.copy(
                                asking = false,
                                question = "",
                                answer = turn,
                                asked = (it.asked + turn).takeLast(MAX_EARLIER),
                            )
                        }
                        if (_state.value.briefing?.voiced == true) {
                            speak(a.answer, language()).getOrNull()?.let { clip ->
                                story { it.copy(speaking = true) }
                                playerUsed = true
                                player.play(clip.bytes)
                                ensureActive()
                                story { it.copy(speaking = false) }
                            }
                        }
                    },
                    { e ->
                        val banner = CodeBanner(e.toUserMessage(Res.string.twinAskFailed), requestId = e.requestId)
                        story { it.copy(asking = false, askError = banner) }
                    },
                )
            }
    }

    /** TWIN-10: the voice on or off; turning it on tries it again after a failure. */
    fun sound(on: Boolean) {
        val b = _state.value.briefing ?: return
        story { it.copy(sound = on, voiceFailed = false) }
        if (b.playing) tell(b.step)
    }

    /**
     * Tells the story from step [from] to its end: each step's clip when the voice is on and to be had, else a pause
     * as long as its text takes to read. A voice that fails once is not asked again for this run.
     */
    private fun tell(from: Int) {
        stopTelling()
        val steps = _state.value.briefing?.steps.orEmpty()
        if (from !in steps.indices) return
        telling =
            viewModelScope.launch {
                for (index in from..steps.lastIndex) {
                    story {
                        // TWIN-12: the story going on takes an answer off the stage.
                        it.copy(
                            step = index,
                            playing = true,
                            finished = false,
                            speaking = false,
                            answer = null,
                            asking = false,
                        )
                    }
                    val voiced = _state.value.briefing?.voiced == true
                    val clip = if (voiced) clip(index, steps[index].text).await() else null
                    // The next step's voice is fetched while this one plays.
                    if (clip != null) steps.getOrNull(index + 1)?.let { clip(index + 1, it.text) }
                    val said =
                        clip != null &&
                            run {
                                story { it.copy(speaking = true) }
                                playerUsed = true
                                player.play(clip.bytes)
                            }
                    // A clip stopped by a pause or a jump is not a voice that failed.
                    ensureActive()
                    story { it.copy(speaking = false) }
                    if (!said) {
                        if (voiced) story { it.copy(voiceFailed = true) }
                        delay(readingMs(steps[index].text))
                    } else {
                        delay(STEP_GAP_MS)
                    }
                }
                story { it.copy(playing = false, finished = true) }
            }
    }

    private fun clip(
        index: Int,
        text: String,
    ): Deferred<SpokenAudio?> = clips.getOrPut(index) { viewModelScope.async { speak(text, language()).getOrNull() } }

    private fun stopTelling() {
        telling?.cancel()
        telling = null
        if (playerUsed) player.stop()
    }

    /** The story's voice and its clips end with the briefing they belong to. */
    private fun hush() {
        stopTelling()
        clips.values.forEach { it.cancel() }
        clips.clear()
    }

    private fun story(change: (TwinBriefingUi) -> TwinBriefingUi) =
        _state.update { s -> s.copy(briefing = s.briefing?.let(change)) }

    override fun onCleared() {
        hush()
    }

    /**
     * TWIN-03: another view of the figure. The chosen place stays when it belongs there (General does to every view);
     * otherwise the view opens on its own group that needs attention, else on one that holds information.
     */
    fun show(layer: TwinLayer) =
        _state.update {
            val current = it.region?.let { key -> BodyRegion.of(key) }
            val stays = current != null && (current.view == null || current.isIn(layer))
            if (stays) {
                it.copy(layer = layer)
            } else {
                val own = BodyRegion.of(layer).mapNotNull { r -> it.twin?.region(r.key) }
                val opens = own.firstOrNull { r -> r.needsAttention } ?: own.firstOrNull { r -> r.hasInformation }
                it.copy(layer = layer, region = opens?.region, tooth = null)
            }
        }

    internal companion object {
        // Without the voice a step stays as long as it takes to read: 55 ms a character, 2.5 to 12 seconds.
        fun readingMs(text: String): Long = (text.length * READ_MS_PER_CHAR).coerceIn(READ_MIN_MS, READ_MAX_MS)

        private const val READ_MS_PER_CHAR = 55L
        private const val READ_MIN_MS = 2_500L
        private const val READ_MAX_MS = 12_000L

        // TWIN-12: as the backend takes them.
        const val MAX_QUESTION = 500
        private const val MAX_EARLIER = 4

        // The breath between two spoken steps.
        private const val STEP_GAP_MS = 350L
    }

    // The first read opens on what matters most, in a view that shows it (TWIN-03): the organs' view when it offers
    // the place (the teeth, TWIN-04), else the place's own.
    private fun opened(
        s: PatientTwinUiState,
        twin: PatientTwin,
    ): PatientTwinUiState {
        val first = if (s.twin == null && s.region == null) firstRegion(twin) else null
        return s.copy(
            twin = twin,
            error = null,
            region = s.region ?: first,
            layer = first?.let { key -> BodyRegion.of(key)?.viewFrom(s.layer) } ?: s.layer,
        )
    }

    /** What opens first: a region that needs attention, else one that holds information (a body region first). */
    private fun firstRegion(twin: PatientTwin): String? =
        (
            twin.regions.firstOrNull { it.needsAttention }
                ?: twin.regions.firstOrNull { it.hasInformation && it.region != TwinRegion.GENERAL }
                ?: twin.regions.firstOrNull { it.hasInformation }
        )?.region
}

/**
 * Read with the patient's record, before the Twin tab is opened: the twin itself (the tab then shows it at once) and,
 * where the live body will draw, its files.
 */
@Composable
internal fun TwinWarmup(
    patientId: Long,
    repo: TwinRepository = twinRepository,
) {
    val window = LocalWindowInfo.current.containerSize.width
    val wide = with(LocalDensity.current) { window.toDp() } >= ShifaDimens.TwinStageMinWidth
    LaunchedEffect(patientId) {
        repo.twin(patientId).onSuccess { if (wide || twinLiveWhenNarrow) warmTwinBody(TwinScene.opening(it.female)) }
    }
}

@Composable
internal fun PatientTwinTab(
    patientId: Long,
    // VISIT-REC-01: a finished visit's record, by its id.
    onOpenVisit: ((Long) -> Unit)? = null,
    viewModel: PatientTwinViewModel = viewModel(key = "patient-twin-$patientId") { PatientTwinViewModel(patientId) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val me by profileRepository.me.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.load()
        onPauseOrDispose {}
    }
    val pictures = rememberTwinPictures(neededPictures(state::statusOf, state.region, state.layer))
    // TWIN-02: the briefing comes with the patient briefing's plan.
    val briefingAllowed = rememberAllowed(DoctorFeature.PatientBriefing)
    // TRIAL-01: on the ideation site "Brief me" on the whole patient first asks the briefing trial; a patient who is
    // not one of its made-up patients is briefed as usual.
    var comparing by rememberSaveable(patientId) { mutableStateOf(false) }
    val brief = { region: String?, tooth: Int? ->
        if (isIdeationSite && region == null && tooth == null) comparing = true else viewModel.brief(region, tooth)
    }
    val briefing = TwinBriefingActions(brief, viewModel::tooth, viewModel::openAsk).takeIf { briefingAllowed }
    if (comparing) {
        BriefingTrialSheet(
            patientId,
            onClose = { comparing = false },
            onNotInTrial = {
                comparing = false
                viewModel.brief(null, null)
            },
        )
    }
    PatientTwinContent(
        state,
        pictures,
        PracticeClock(me?.profile?.timeZone),
        viewModel::select,
        viewModel::show,
        viewModel::load,
        open = { entry -> onOpenVisit?.let { visitOpener(entry, me?.profile?.id, it) } },
        briefing = briefing,
        history =
            TwinHistoryActions(
                whole = viewModel::wholePatient,
                year = viewModel::period,
                filter = viewModel::only,
                search = viewModel::search,
                clear = viewModel::clearHistory,
                bubble = viewModel::month,
            ),
    )
}

/**
 * TWIN-14: Sevara for one patient, wherever in the record the doctor is: the dialog of a briefing asked for on the
 * Twin tab, or of a question asked from the record's header. One per record; it shares the twin's ViewModel.
 */
@Composable
internal fun SevaraDialog(
    patientId: Long,
    onOpenVisit: ((Long) -> Unit)? = null,
    viewModel: PatientTwinViewModel = viewModel(key = "patient-twin-$patientId") { PatientTwinViewModel(patientId) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val me by profileRepository.me.collectAsStateWithLifecycle()
    // TWIN-10: Sevara stops talking when the record or the app is left; the briefing waits where it was.
    LifecycleResumeEffect(viewModel) { onPauseOrDispose { viewModel.pauseStory() } }
    state.briefing?.let { asked ->
        // TWIN-10: the told briefing's time row needs more room than a form's dialog.
        // TWIN-12: the question can be dictated (the field shows the mic when the plan has speech to text).
        val dictation = rememberDictation()
        ShifaSheetHost(viewModel::closeBriefing, maxWidth = ShifaDimens.TwinStoryDialog) {
            CompositionLocalProvider(LocalDictation provides dictation) {
                TwinBriefingSheet(
                    asked,
                    state.twin,
                    PracticeClock(me?.profile?.timeZone),
                    viewModel::retryBriefing,
                    viewModel::closeBriefing,
                    TwinStoryActions(
                        viewModel::playPause,
                        viewModel::step,
                        viewModel::sound,
                        viewModel::pauseStory,
                        question = viewModel::question,
                        dictated = viewModel::dictated,
                        ask = viewModel::ask,
                        // TWIN-11: a source's own visit record opens in place of the briefing.
                        visit = { entry ->
                            onOpenVisit?.let { open ->
                                visitOpener(entry, me?.profile?.id) { id ->
                                    viewModel.closeBriefing()
                                    open(id)
                                }
                            }
                        },
                    ),
                )
            }
        }
    }
}

/** TWIN-02: asking for a briefing (the region or null, the tooth or null) and choosing a tooth under Teeth. */
class TwinBriefingActions(
    val brief: (String?, Int?) -> Unit = { _, _ -> },
    val tooth: (Int?) -> Unit = {},
    // TWIN-14: a question to Sevara without a briefing; null leaves the button out.
    val ask: (() -> Unit)? = null,
)

/**
 * Opening [entry]'s visit record, when it has one for this doctor: a fact, confirmed or still to confirm, of his own
 * visit. Another doctor's visit shows as the fact and its quote only; its notes and transcript are theirs.
 */
internal fun visitOpener(
    entry: TwinEntry,
    doctorId: Long?,
    open: (Long) -> Unit,
): (() -> Unit)? {
    // TWIN-04: a fact several visits confirmed opens the viewer's own of them.
    val visit = entry.visitOf(doctorId)
    return if (visit != null && (entry.isFact || entry.isDraft)) ({ open(visit) }) else null
}

/**
 * The Twin tab (TWIN-01, Sevara design canvas boards 5 and 6; TWIN-05, proposal 5 of the twin redesign; not in
 * docs/design): what is always relevant, the figure in five views, each with its own groups (TWIN-03), the chosen
 * place in words, and the patient's history. From [ShifaDimens.TwinSplitMinWidth] wide the history stands beside the
 * figure, so the body and the time axis are read together; narrower, it follows under it.
 */
@Composable
internal fun PatientTwinContent(
    state: PatientTwinUiState,
    pictures: Map<String, ImageBitmap>,
    clock: PracticeClock,
    onSelect: (String) -> Unit,
    onLayer: (TwinLayer) -> Unit,
    retry: () -> Unit,
    // VISIT-REC-01: what opening an entry does, or null when it opens nothing (another doctor's visit, a document).
    open: (TwinEntry) -> (() -> Unit)? = { null },
    // TWIN-02: "Brief me" and the tooth chips; null leaves both out (no plan for it, previews).
    briefing: TwinBriefingActions? = null,
    // TWIN-05: the history's scope, period, filter and search.
    history: TwinHistoryActions = TwinHistoryActions(),
) = Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ShifaSpacing.Stack.Md)) {
    val twin = state.twin
    when {
        twin == null && state.error != null ->
            Card { ShifaLoadError(tr(state.error.text), retry, requestId = state.error.requestId, compact = true) }
        twin == null -> Card { repeat(4) { ShifaSkeleton(Modifier.fillMaxWidth().height(ShifaSize.S40)) } }
        else ->
            Card {
                Heading(tr(Res.string.twinTitle), tr(Res.string.twinSubtitle))
                AlwaysRelevant(twin.alwaysRelevant)
                if (briefing != null && state.briefable(null)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(ShifaSize.S8)) {
                        BriefButton(tr(Res.string.twinBriefPatient)) { briefing.brief(null, null) }
                        briefing.ask?.let {
                            ShifaSecondaryButton(tr(Res.string.twinAskTitle), it, size = ShifaButtonSize.Compact)
                        }
                    }
                }
                SegmentedTabs(
                    TwinLayer.entries.map { TabItem(tr(it.label), state.count(it).takeIf { n -> n > 0 }) },
                    state.layer.ordinal,
                    { onLayer(TwinLayer.entries[it]) },
                    onSurface = true,
                )
                Text(tr(state.layer.note), style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Secondary)
                val figure: @Composable ColumnScope.() -> Unit = {
                    TwinFigure(state::statusOf, state.region, state.layer, pictures, onSelect, female = twin.female)
                    state.region?.let { key ->
                        RegionSummary(key, twin, clock) {
                            if (briefing != null && state.briefable(key)) {
                                BriefButton(tr(Res.string.twinBriefOn, regionName(key))) { briefing.brief(key, null) }
                            }
                            // TWIN-02: a tooth chosen in the history under Teeth can be briefed on.
                            val tooth = state.tooth.takeIf { key == PatientTwinUiState.TEETH && !state.whole }
                            if (briefing != null && tooth != null && state.briefable(key, tooth)) {
                                BriefButton(tr(Res.string.twinBriefOn, tr(Res.string.twinToothNumber, tooth))) {
                                    briefing.brief(key, tooth)
                                }
                            }
                        }
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth >= ShifaDimens.TwinSplitMinWidth) {
                        Row(horizontalArrangement = Arrangement.spacedBy(ShifaSize.S16)) {
                            Column(
                                Modifier.weight(FIGURE_SHARE),
                                verticalArrangement = Arrangement.spacedBy(ShifaSize.S10),
                                content = figure,
                            )
                            TwinHistoryPanel(
                                state,
                                twin,
                                clock,
                                history,
                                onSelect,
                                Modifier.weight(1f).heightIn(max = ShifaDimens.TwinHistoryMaxHeight),
                                scrolls = true,
                                open = open,
                                onTooth = briefing?.tooth,
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(ShifaSize.S10)) {
                            figure()
                            TwinHistoryPanel(
                                state,
                                twin,
                                clock,
                                history,
                                onSelect,
                                Modifier.fillMaxWidth(),
                                open = open,
                                onTooth = briefing?.tooth,
                            )
                        }
                    }
                }
                Text(tr(Res.string.twinCredit), style = ShifaTextStyles.caption(), color = ShifaColors.Text.Tertiary)
            }
    }
}

// How much wider the figure's column is than the history's when they stand side by side.
private const val FIGURE_SHARE = 1.15f

/**
 * What every doctor should see before anything else: the allergies in the error tone, the regular medicines as
 * information. Each of them is an entry of the history too, with its source and its quote.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlwaysRelevant(entries: List<TwinEntry>) {
    Text(tr(Res.string.twinAlwaysRelevant), style = ShifaTextStyles.legend(), color = ShifaColors.Text.Secondary)
    if (entries.isEmpty()) {
        Empty(tr(Res.string.twinAlwaysRelevantEmpty))
        return
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(ShifaSize.S8),
        verticalArrangement = Arrangement.spacedBy(ShifaSize.S8),
    ) {
        entries.forEach { e ->
            val allergy = e.type == "ALLERGY"
            val kind = e.type?.takeIf { it.isNotBlank() }?.let { factTypeLabel(it) }
            AlertChip(
                listOfNotNull(kind, e.title.takeIf { it.isNotBlank() }).joinToString(": "),
                tone = if (allergy) AlertTone.Err else AlertTone.Info,
            )
        }
    }
}

/** The chosen region in words: its name, its status, why it needs attention, how much is known and since when. */
@Composable
private fun RegionSummary(
    key: String,
    twin: PatientTwin,
    clock: PracticeClock,
    // What follows the summary's lines (TWIN-02: "Brief me").
    after: @Composable () -> Unit = {},
) {
    val region = twin.region(key)
    val status = region?.status ?: TwinRegion.NONE
    Column(
        Modifier
            .fillMaxWidth()
            .background(ShifaColors.Bg.Canvas, ShifaRadius.ControlMd)
            .padding(ShifaSize.S12),
        verticalArrangement = Arrangement.spacedBy(ShifaSize.S6),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ShifaSize.S8),
        ) {
            StatusMark(status)
            Text(
                regionName(key),
                style = ShifaTextStyles.contextName(),
                color = ShifaColors.Text.Primary,
            )
        }
        val word =
            when (status) {
                TwinRegion.ATTENTION -> tr(Res.string.twinNeedsAttention)
                TwinRegion.INFO -> tr(Res.string.twinHasInformation)
                else -> tr(Res.string.twinNothingRecorded)
            }
        Text(word, style = ShifaTextStyles.chipSlot(), color = ShifaColors.Text.Secondary)
        val reason =
            when (region?.attentionReason) {
                TwinRegion.TO_CONFIRM -> tr(Res.string.twinFactsToConfirm, region?.attentionCount ?: 0)
                TwinRegion.VISIT_PLANNED ->
                    dayOf(region?.attentionAt, clock)?.let { tr(Res.string.twinVisitPlannedOn, it) }
                else -> null
            }
        reason?.let { Text(it, style = ShifaTextStyles.chipSlot(), color = ShifaColors.Text.Error) }
        if (region != null && region.factCount > 0) {
            val last = dayOf(region.lastAt, clock)?.let { " · ${tr(Res.string.twinLastOn, it)}" }.orEmpty()
            Text(
                tr(Res.string.twinFactsCount, region.factCount) + last,
                style = ShifaTextStyles.metaSmall(),
                color = ShifaColors.Text.Secondary,
            )
        }
        after()
    }
}

/** "Brief me …" (TWIN-02): Sevara's sentences from the confirmed facts, in a sheet. */
@Composable
private fun BriefButton(
    text: String,
    onClick: () -> Unit,
) = ShifaSecondaryButton(text, onClick, icon = Res.drawable.ic_sparkles_16, size = ShifaButtonSize.Compact)

/** "7 December 2026" in practice time; nothing for a time the app can't read. */
@Composable
private fun dayOf(
    iso: String?,
    clock: PracticeClock,
): String? =
    iso?.let { runCatching { Instant.parse(it) }.getOrNull() }?.let {
        longDate(clock.local(it).date)
    }

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) =
    Column(
        Modifier.fillMaxWidth().background(ShifaColors.Bg.Surface, ShifaRadius.ControlLg).padding(ShifaSize.S14),
        verticalArrangement = Arrangement.spacedBy(ShifaSize.S10),
        content = content,
    )

@Composable
private fun Heading(
    title: String,
    hint: String,
) = Column(verticalArrangement = Arrangement.spacedBy(ShifaSize.S4)) {
    Text(title, style = ShifaTextStyles.contextName(), color = ShifaColors.Text.Primary)
    Text(hint, style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Secondary)
}

@Composable
private fun Empty(text: String) = Text(text, style = ShifaTextStyles.bodyText(), color = ShifaColors.Text.Secondary)
