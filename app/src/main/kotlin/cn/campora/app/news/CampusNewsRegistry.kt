package cn.campora.app.news

import cn.campora.app.BuildConfig
import cn.campora.app.school.api.SchoolProviders
import okhttp3.OkHttpClient

/** Central registry resolving enabled news source adapters per school without hardcoding any school.
 *  Adapters can be independently registered, enabled, disabled, or replaced. */
internal class CampusNewsRegistry(
    private val http: OkHttpClient,
    private val backendSyncEnabled: Boolean = false,
    private val apiBaseUrl: String = BuildConfig.CAMPORA_API_BASE_URL,
    private val extraAdapterFactory: (String) -> List<CampusNewsSourceAdapter> = { emptyList() }
) {
    private val disabledSources = mutableSetOf<String>()

    fun setSourceEnabled(sourceId: String, enabled: Boolean) {
        if (enabled) disabledSources.remove(sourceId) else disabledSources.add(sourceId)
    }

    fun resolveDescriptors(schoolId: String): List<CampusNewsSourceDescriptor> =
        resolveAdapters(schoolId).map { it.descriptor }

    fun resolveAdapters(schoolId: String): List<CampusNewsSourceAdapter> {
        val schoolAdapters = SchoolProviders.resolve(schoolId).newsAdapters(http)
        val cloudAdapter = CamporaBackendNewsAdapter(
            http = http,
            apiBaseUrl = apiBaseUrl,
            schoolId = schoolId,
            enabled = backendSyncEnabled
        )
        val userImport = UserImportNewsAdapter(http = http, schoolId = schoolId)
        val combined = buildList {
            addAll(schoolAdapters)
            addAll(extraAdapterFactory(schoolId))
            if (backendSyncEnabled) add(cloudAdapter)
            add(userImport)
        }
        // Deduplicate by sourceId (later entries can replace earlier ones cleanly).
        val byId = linkedMapOf<String, CampusNewsSourceAdapter>()
        for (adapter in combined) {
            byId[adapter.descriptor.sourceId] = adapter
        }
        return byId.values.filter { it.descriptor.enabled && it.descriptor.sourceId !in disabledSources }
    }

    fun userImportAdapter(schoolId: String): UserImportNewsAdapter =
        UserImportNewsAdapter(http = http, schoolId = schoolId)
}
