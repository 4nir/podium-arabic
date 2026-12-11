package app.podium

import android.app.Application
import app.podium.player.service.PlaybackDependencies

class PodiumApplication : Application(), PlaybackDependencies.Provider {

    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        // Arabic-only build: framework text (dates, numbers, the sign-in page's own words) reads Arabic,
        // with Western digits so durations and clock times stay legible in Podium's own type.
        java.util.Locale.setDefault(java.util.Locale.forLanguageTag("ar-EG-u-nu-latn"))
        graph = AppGraph(this)
    }

    override val playbackDependencies: PlaybackDependencies
        get() = graph.playbackDependencies
}
