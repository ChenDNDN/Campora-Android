package cn.campora.app.school

import cn.campora.app.school.registry.SchoolRegistry

internal enum class SchoolAuthMode { UNAVAILABLE, SINGLE_SIGN_ON, CHALLENGE }

internal data class CampusSchool(val id:String,val name:String,val teachingCloudUrl:String,
    val campuses:List<Pair<String,String>> = emptyList(),
    val firstPinyin:String="",val firstStrokes:Int=0) {
    val initial:Char get()=firstPinyin.firstOrNull()?.uppercaseChar() ?: '#'
}
internal object CampusSchools {
    val none=CampusSchool("none","未选择","")
    val bupt get() = SchoolRegistry.byId.getValue("bupt").school
    val tust get() = SchoolRegistry.byId.getValue("tust").school
    fun sorted(schools:List<CampusSchool>)=schools.sortedWith(compareBy<CampusSchool>(
        {it.initial},{it.firstPinyin},{it.firstStrokes},{it.name}))
    val supported=sorted(SchoolRegistry.providers.map { it.school })
    val groups=supported.groupBy { it.initial }.toSortedMap()
    fun find(id:String):CampusSchool?=if(id==none.id) none else supported.firstOrNull { it.id==id }
    fun resolve(id:String):CampusSchool=find(id)?:none
    fun isSelected(id:String):Boolean=supported.any { it.id==id }
    fun selectedCampus(school:CampusSchool,saved:String):String =
        saved.takeIf { id -> school.campuses.any { it.first==id } }.orEmpty()
    fun availableCampuses(id:String):List<Pair<String,String>> =
        find(id)?.campuses.orEmpty()
}
internal fun canSwitchSchool(current:String,target:String,authenticated:Boolean,confirmed:Boolean):Boolean =
    CampusSchools.find(target)!=null && (current==target || !authenticated || confirmed)
