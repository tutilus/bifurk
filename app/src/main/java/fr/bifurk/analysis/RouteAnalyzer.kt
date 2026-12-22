package fr.bifurk.analysis

import fr.bifurk.model.RouteStats
import fr.bifurk.model.RoutedTrack
import javax.inject.Inject

/** Réunit les analyses d'un tracé : classification, dénivelé et durée. */
class RouteAnalyzer @Inject constructor(private val classifier: SegmentClassifier) {
    private val elevationAnalyzer = ElevationAnalyzer()

    fun analyze(track: RoutedTrack, speeds: BikeSpeeds): RouteStats {
        val elevation = elevationAnalyzer.analyze(track.points)
        return RouteStats(
            distanceM = track.lengthM,
            durationS = DurationModel.estimate(track.lengthM, elevation, speeds),
            elevation = elevation,
            classes = classifier.classify(track.ways),
        )
    }
}
