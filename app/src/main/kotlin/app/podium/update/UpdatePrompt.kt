package app.podium.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.podium.core.designsystem.component.GlassNotice
import app.podium.core.designsystem.component.MenuAction
import app.podium.core.designsystem.component.NoticeSpec

/**
 * The update notice (D-99): what [UpdateCenter] has to say, inside Podium's screen, driven by the
 * Wheel. Nothing shows while it's idle or put away.
 */
@Composable
internal fun UpdatePrompt(updates: UpdateCenter, panelPadding: PaddingValues) {
    val state by updates.state.collectAsStateWithLifecycle()
    val shown by updates.shown.collectAsStateWithLifecycle()
    if (!shown || state == UpdateState.Idle) return
    val context = LocalContext.current
    BackHandler { updates.dismiss() }
    GlassNotice(
        spec = noticeFor(state, updates, onOpenPage = { url -> open(context, url) }, onPermission = { openSettings(context, updates) }),
        onDismiss = updates::dismiss,
        panelPadding = panelPadding,
    )
}

/** Sizes as people read them: "39 MB", "850 KB". */
internal fun megabytes(bytes: Long): String =
    if (bytes >= 1024 * 1024) "${(bytes + 512 * 1024) / (1024 * 1024)} MB" else "${(bytes + 512) / 1024} KB"

internal fun noticeFor(
    state: UpdateState,
    updates: UpdateCenter,
    onOpenPage: (String) -> Unit,
    onPermission: () -> Unit,
): NoticeSpec {
    fun github(release: Release?) = MenuAction("افتح على GitHub") {
        onOpenPage(release?.pageUrl ?: UpdateCenter.RELEASES_PAGE)
        updates.dismiss()
    }
    return when (state) {
        UpdateState.Idle, UpdateState.Checking -> NoticeSpec("جارٍ التحقق من التحديثات", listOf("سؤال GitHub عن أحدث Podium."))
        is UpdateState.UpToDate -> NoticeSpec(
            "Podium محدّث",
            listOf("لديك أحدث نسخة، ${state.current}."),
            listOf(MenuAction("تم") { updates.dismiss() }),
        )
        is UpdateState.Offer -> NoticeSpec(
            title = "Podium ${state.release.version} متاح",
            lines = state.highlights.mapIndexed { i, line -> if (i == 0 && line.startsWith("Podium")) line else "• $line" },
            actions = listOfNotNull(
                if (state.canInstall) {
                    val size = state.release.apk?.size?.takeIf { it > 0 }?.let { " (${megabytes(it)})" }.orEmpty()
                    MenuAction("تنزيل وتثبيت$size") { updates.install() }
                } else {
                    null
                },
                github(state.release),
                MenuAction("تجاهل هذه النسخة") { updates.ignore() },
            ),
        )
        is UpdateState.Downloading -> NoticeSpec(
            title = "جارٍ تنزيل Podium ${state.release.version}",
            lines = listOf(
                state.total?.let { "${megabytes(state.done)} من ${megabytes(it)}" } ?: megabytes(state.done),
                "واصل الاستماع: القائمة تخفي هذا، وسيسأل Podium مرة أخرى عند الجاهزية.",
            ),
            actions = listOf(MenuAction("إلغاء") { updates.cancel() }),
            progress = state.total?.let { (state.done.toFloat() / it).coerceIn(0f, 1f) } ?: 0f,
        )
        is UpdateState.Verifying -> NoticeSpec(
            "جارٍ فحص التنزيل",
            listOf("التأكد من أنه الإصدار، وموقّع مثل Podium عندك."),
            progress = 1f,
            dismissible = true,
        )
        is UpdateState.NeedsPermission -> NoticeSpec(
            title = "اسمح لـ Podium بتثبيت التحديثات",
            lines = listOf("يسأل أندرويد مرة واحدة. شغّل السماح من هذا المصدر، ثم عد إلى Podium."),
            actions = listOf(MenuAction("افتح إعدادات أندرويد") { onPermission() }, github(state.release)),
        )
        is UpdateState.Installing -> NoticeSpec(
            title = "جارٍ تثبيت Podium ${state.release.version}",
            lines = listOf("سيطلب أندرويد التأكيد. يُغلق Podium أثناء التحديث؛ افتحه مرة أخرى بعدها."),
        )
        is UpdateState.Failed -> {
            val (title, line) = when (state.problem) {
                UpdateProblem.NO_CONNECTION -> "تعذّر التحقق من التحديثات" to "لم يستطع Podium الوصول إلى GitHub. تحقق من اتصالك وحاول مجددًا."
                UpdateProblem.RATE_LIMITED -> "تعذّر التحقق من التحديثات" to "طلب GitHub تقليل الفحوص من هذه الشبكة. حاول بعد ساعة."
                UpdateProblem.NOTHING_TO_DOWNLOAD -> "لا شيء للتنزيل هنا" to "هذا الإصدار بلا تطبيق مرفق. احصل عليه من صفحته على GitHub."
                UpdateProblem.DOWNLOAD -> "توقف التنزيل" to "لم يكتمل. تحقق من اتصالك وحاول مجددًا، أو احصل عليه من GitHub."
                UpdateProblem.CORRUPT -> "التنزيل غير مطابق" to "ليس الملف المذكور في الإصدار، لذلك لم يُثبّت. حاول مجددًا، أو احصل عليه من GitHub."
                UpdateProblem.OTHER_APP -> "هذا التحديث لا يستبدل Podium عندك" to "ليس موقّعًا مثل Podium على هاتفك، لذلك لن يثبّته أندرويد فوقه. احصل عليه من GitHub بدلًا من ذلك."
                UpdateProblem.NOT_NEWER -> "لا جديد للتثبيت" to "التنزيل ليس أحدث من Podium عندك."
                UpdateProblem.INSTALL -> "لم يُثبّت التحديث" to (state.detail?.let { "قال أندرويد: ${it.take(120)}. " }.orEmpty() + "حاول مجددًا، أو احصل عليه من GitHub.")
            }
            val retry = when (state.problem) {
                UpdateProblem.NO_CONNECTION, UpdateProblem.RATE_LIMITED -> MenuAction("حاول مجددًا") { updates.checkNow() }
                UpdateProblem.DOWNLOAD, UpdateProblem.CORRUPT, UpdateProblem.INSTALL -> MenuAction("حاول مجددًا") { updates.install() }
                else -> null
            }
            NoticeSpec(title, listOf(line), listOfNotNull(retry, github(state.release), MenuAction("إغلاق") { updates.dismiss() }))
        }
    }
}

private fun open(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // No browser: nothing to open it in.
    }
}

private fun openSettings(context: Context, updates: UpdateCenter) {
    try {
        context.startActivity(updates.permissionPage().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // A phone without the page: the listener can still get the update from GitHub.
    }
}
