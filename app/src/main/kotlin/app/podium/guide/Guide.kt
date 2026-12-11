package app.podium.guide

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether the tour was finished or skipped (D-57); kept on the phone. */
class GuideStore(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("podium_guide", Context.MODE_PRIVATE))

    private val _seen = MutableStateFlow(prefs.getBoolean(KEY_SEEN, false))
    val seen: StateFlow<Boolean> = _seen.asStateFlow()

    fun markSeen() {
        _seen.value = true
        prefs.edit().putBoolean(KEY_SEEN, true).apply()
    }

    /** Debug builds: as on a first launch. */
    fun forget() {
        _seen.value = false
        prefs.edit().remove(KEY_SEEN).apply()
    }

    private companion object {
        const val KEY_SEEN = "seen"
    }
}

/**
 * The tour's checkpoints (D-57): a welcome, then each thing shown on the model — the camera closes
 * in on it, a finger shows how, and the listener can try it on the model. [demo] says what the
 * animation shows, for accessibility services.
 */
enum class GuideStep(val title: String, val line: String, val demo: String) {
    WELCOME(
        "مرحبًا بك في Podium",
        "مشغّل موسيقى تحمله كأنه جهاز حقيقي. هكذا يعمل، في ست خطوات قصيرة.",
        "نموذج من Podium الخاص بك.",
    ),
    TURN(
        "أدر العجلة",
        "حرّك إصبعك حول العجلة للتنقل في القائمة. جرّبها على النموذج.",
        "إصبع يتحرك حول العجلة والسطر المضيء ينزل في القائمة.",
    ),
    CENTER(
        "اضغط الوسط",
        "زر الوسط يختار ما هو مضيء. اضغطه مرة.",
        "إصبع يضغط زر الوسط والقائمة التالية تنزلق.",
    ),
    MENU(
        "اضغط القائمة للرجوع",
        "القائمة ترجعك خطوة. اضغطها مطوّلًا للوصول إلى الرئيسية.",
        "إصبع يضغط القائمة أعلى العجلة والقائمة ترجع.",
    ),
    PLAY(
        "التشغيل والإيقاف",
        "أسفل العجلة يشغّل أو يوقف. الأسهم للتخطي، واضغطها مطوّلًا للمرور السريع.",
        "إصبع يضغط التشغيل أسفل العجلة والموسيقى تبدأ.",
    ),
    PINCH(
        "اخرج إلى الخارج",
        "اضغط بإصبعين على Podium لتراه جسمًا، في مساحته.",
        "إصبعان يضغطان معًا وPodium يتراجع إلى فضاء النجوم.",
    ),
    STICKERS(
        "اجعله لك",
        "في الخارج، حوّل صورك إلى ملصقات وألصقها في أي مكان. المس واحدًا للتجربة. المساعدة والإطفاء هناك أيضًا.",
        "بجانب Podium صفحة ملصقات؛ يُلمس أحدها فيطير إلى Podium.",
    ),
    ;

    val isCheckpoint: Boolean get() = this != WELCOME

    /** "Step 2 of 6" for the checkpoints; nothing for the welcome. */
    val counter: String? get() = if (isCheckpoint) "الخطوة ${ordinal.filter { it.isDigit() }} من $CHECKPOINTS" else null

    companion object {
        val CHECKPOINTS = entries.size - 1
    }
}

/**
 * The tour (D-57): which checkpoint is showing and which the listener has done on the model. A
 * done checkpoint moves on by itself (the UI waits a moment first); Next, Back and Skip are always
 * there. Finishing or skipping is remembered; Help replays it.
 */
@Stable
class GuideState(private val store: GuideStore) {
    var step: GuideStep? by mutableStateOf(null)
        private set

    var passed: Set<GuideStep> by mutableStateOf(emptySet())
        private set

    /** First launch: the welcome, unless the tour was finished or skipped before. */
    fun offer() {
        if (!store.seen.value && step == null) step = GuideStep.WELCOME
    }

    /** From the welcome, or Help's "Replay the hands-on guide". */
    fun begin() {
        passed = emptySet()
        step = GuideStep.TURN
    }

    fun next() {
        val s = step ?: return
        val following = GuideStep.entries.getOrNull(s.ordinal + 1)
        if (following == null) finish() else step = following
    }

    fun back() {
        val s = step ?: return
        if (s.ordinal > 1) step = GuideStep.entries[s.ordinal - 1]
    }

    /** The listener did [s] on the model. */
    fun pass(s: GuideStep) {
        if (step == s && s.isCheckpoint) passed = passed + s
    }

    fun skip() = finish()

    fun finish() {
        step = null
        store.markSeen()
    }
}
