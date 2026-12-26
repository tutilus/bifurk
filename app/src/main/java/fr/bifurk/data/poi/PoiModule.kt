package fr.bifurk.data.poi

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import fr.bifurk.BuildConfig
import fr.bifurk.model.PoiCategory
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.io.File
import javax.inject.Singleton

/** Entrée de `categories.json` ; les autres champs ne servent qu'à l'extraction. */
@Serializable
private data class CategoryEntry(
    val id: String,
    val label: String,
    val name: String,
    @SerialName("gpx_type") val gpxType: String? = null,
    @SerialName("gpx_symbol") val gpxSymbol: String? = null,
)

internal fun parsePoiCategories(json: Json, text: String): List<PoiCategory> =
    json.decodeFromString<List<CategoryEntry>>(text).map { PoiCategory(it.id, it.label, it.name, it.gpxType, it.gpxSymbol) }

@Module
@InstallIn(SingletonComponent::class)
object PoiModule {
    @Provides
    @Singleton
    fun providePoiStore(@ApplicationContext context: Context, client: OkHttpClient, json: Json): PoiStore = FilePoiStore(
        client = client,
        url = BuildConfig.POI_URL,
        file = File(context.filesDir, "poi/france.tsv.gz"),
        categories = parsePoiCategories(json, context.assets.open("poi/categories.json").bufferedReader().use { it.readText() }),
    )
}
