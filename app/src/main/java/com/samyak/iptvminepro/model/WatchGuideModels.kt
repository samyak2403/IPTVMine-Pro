package com.samyak.iptvminepro.model

data class WatchGuideMovie(
    val title: String,
    val year: String = "",
    val imdbId: String = "",
    val posterUrl: String = "",
    val postLink: String = "",
    val providerUrl: String = "",
    val scraperValue: String = "",
    val isSeries: Boolean = false,
    val guideId: String = ""
)

data class PhaseWatchProgress(
    val watchedSteps: Set<Int>,
    val nextUpStep: Int?
)

data class WatchGuidePhase(
    val phaseNumber: Int,
    val title: String,
    val subtitle: String = "",
    val nextPhaseLabel: String? = null,
    val movies: List<WatchGuideMovie>
)

enum class WatchGuideFilter {
    ALL,
    MOVIES,
    WEB_SERIES
}

data class WatchGuideCollection(
    val id: String,
    val title: String,
    val subtitle: String,
    val keywords: List<String> = emptyList(),
    val phases: List<WatchGuidePhase>
) {
    val hasSeries: Boolean
        get() = phases.any { phase -> phase.movies.any { it.isSeries } }

    val hasMovies: Boolean
        get() = phases.any { phase -> phase.movies.any { !it.isSeries } }

    val totalItems: Int
        get() = phases.sumOf { it.movies.size }
}

sealed class FlowchartRow {
    data class Centered(val step: Int, val movie: WatchGuideMovie) : FlowchartRow()
    data class PairRow(
        val leftStep: Int,
        val left: WatchGuideMovie,
        val rightStep: Int,
        val right: WatchGuideMovie,
        val rightToLeft: Boolean
    ) : FlowchartRow()
    data class TripleRow(
        val startStep: Int,
        val first: WatchGuideMovie,
        val second: WatchGuideMovie,
        val third: WatchGuideMovie
    ) : FlowchartRow()
}
