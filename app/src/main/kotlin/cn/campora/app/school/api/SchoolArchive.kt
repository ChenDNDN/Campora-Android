package cn.campora.app.school.api

/** Wire names are part of the file format. They must not be inferred from UI labels. */
internal data class SchoolArchive(
    val schoolId: String,
    val campuses: Set<String>,
    val schedule: String,
    val classrooms: String,
    val snapshots: Map<String, String>
)
