package fr.bifurk.analysis

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AnalysisModule {
    @Provides
    @Singleton
    fun provideSegmentClassifier(@ApplicationContext context: Context, json: Json): SegmentClassifier =
        SegmentClassifier.parse(json, context.assets.open("segment-classification.json").bufferedReader().use { it.readText() })
}
