package cn.campora.app.data

import cn.campora.app.school.api.*

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.json.JSONObject
import cn.campora.app.design.*
import cn.campora.app.feature.academic.*
import cn.campora.app.feature.home.*
import cn.campora.app.motion.*
import cn.campora.app.reminder.*
import cn.campora.app.school.*
import cn.campora.app.widget.CourseWidgetEngine

class CampusViewModel(app: Application): AndroidViewModel(app) {
    private val repo = CampusRepository(app)
    internal val reminders=ReminderCoordinator(app,viewModelScope)
    internal val cloud=CamporaCloudRepository(viewModelScope, context = app)
    internal val qqAccount=QqAccountRepository(app,viewModelScope)
    internal val downloads=CampusDownloadsRepository(app,viewModelScope)
    internal val pageScrollMemory=PageScrollMemory()
    internal val schools = SchoolSessionManager(app, viewModelScope, repo, qqAccount) {
        downloads.endSchoolSession()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            ReminderEngine.endSession(app)
            CourseWidgetEngine.endSession(app)
        }
    }
    internal val businessContext get() = schools.businessContext
    private val selectedSchool get() = schools.selectedSchool
    val theme: StateFlow<String?> = repo.theme.stateIn(viewModelScope,SharingStarted.Eagerly,null)
    internal val designTheme:StateFlow<CampusDesignTheme?> = repo.designTheme.stateIn(viewModelScope,SharingStarted.Eagerly,null)
    internal fun setDesignTheme(value:CampusDesignTheme,onSaved:()->Unit,onFailure:()->Unit) {
        viewModelScope.launch {
            try { repo.setDesignTheme(value); onSaved() }
            catch(e:kotlinx.coroutines.CancellationException) { throw e }
            catch(e:Exception) { _message.value="切换标签栏失败，请重试"; onFailure() }
        }
    }
    val haptics = repo.haptics.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),true)
    fun haptics(value:Boolean) = run { repo.setHaptics(value) }
    val appIcon = repo.appIcon.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),AppIconOption.DARK)
    internal val dailyChannels = repo.dailyChannels.stateIn(viewModelScope,SharingStarted.Eagerly,emptyList())
    internal fun setDailyChannels(channels:List<DailyDestination>) = run { repo.setDailyChannels(selectedSchool.value.id, channels) }
    internal val accountOnboardingSeen:StateFlow<Boolean?> = repo.accountOnboardingSeen.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        if(repo.isOnboardingSeenSync()) true else null
    )
    internal fun markAccountOnboardingSeen() {
        repo.markAccountOnboardingSeenSync()
        run { repo.markAccountOnboardingSeen() }
    }
    private val _reference = MutableStateFlow(JSONObject()); val reference = _reference.asStateFlow()
    private val _message = MutableStateFlow(""); val message = _message.asStateFlow()
    init {
        cloud.refreshStartup()
        viewModelScope.launch {
            selectedSchool.collectLatest { school ->
                _reference.value = JSONObject()
                val asset = SchoolProviders.resolve(school.id).referenceAsset ?: return@collectLatest
                try { _reference.value = repo.reference(asset) }
                catch (_: java.io.IOException) { _message.value = "校园资料暂不可用" }
                catch (_: org.json.JSONException) { _message.value = "校园资料格式异常" }
            }
        }
    }
    private fun run(action:suspend () -> Unit) { viewModelScope.launch { try { action() } catch(e:kotlinx.coroutines.CancellationException) { throw e } catch(e:Exception) { _message.value = "操作失败：${e.message ?: "数据无效"}" } } }
    fun theme(value:String) = run { repo.setTheme(value) }
    fun campus(value:String) = run {
        val school=selectedSchool.value
        require(CampusSchools.availableCampuses(school.id)
            .any { it.first==value }) { "请先选择学校及对应校区" }
        repo.setCampus(school.id, value)
    }
    fun appIcon(value:AppIconOption,onSaved:()->Unit={},onFailure:()->Unit={}) {
        viewModelScope.launch {
            try {
                // Persist before staging the alias or closing the task.
                repo.setAppIcon(value)
                AppIconSwitcher.stage(value)
                onSaved()
            } catch(e:kotlinx.coroutines.CancellationException) { throw e }
            catch(e:Exception) {
                _message.value="更换应用图标失败：${e.message ?: "无法保存设置"}"
                onFailure()
            }
        }
    }
    fun clearMessage() { _message.value = "" }
}
