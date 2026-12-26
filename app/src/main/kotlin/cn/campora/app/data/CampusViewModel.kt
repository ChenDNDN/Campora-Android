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
    internal val aiConfig=cn.campora.app.feature.ai.AiConfigRepository(app,viewModelScope)
    private val aiHttpClient by lazy { okhttp3.OkHttpClient() }
    internal val campusNews by lazy {
        val registry = cn.campora.app.news.CampusNewsRegistry(
            http = aiHttpClient,
            backendSyncEnabled = false
        )
        cn.campora.app.news.CampusNewsRepository(
            storageDir = java.io.File(app.filesDir, "campus_news"),
            registry = registry
        )
    }
    internal val aiAssistant by lazy {
        cn.campora.app.feature.ai.AiAssistantController(
            scope = viewModelScope,
            configRepo = aiConfig,
            newsRepo = campusNews,
            chatStore = cn.campora.app.feature.ai.AiChatStore(java.io.File(app.filesDir, "ai_chats")),
            client = cn.campora.app.feature.ai.OpenAiCompatibleClient(aiHttpClient)
        )
    }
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
        val origin = messagePage
        viewModelScope.launch {
            try { repo.setDesignTheme(value); onSaved() }
            catch(e:kotlinx.coroutines.CancellationException) { throw e }
            catch(e:Exception) { _message.value = origin to "切换标签栏失败，请重试"; onFailure() }
        }
    }
    val haptics = repo.haptics.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),true)
    fun haptics(value:Boolean) = run { repo.setHaptics(value) }
    val appIcon = repo.appIcon.stateIn(viewModelScope,SharingStarted.Eagerly,AppIconOption.LIGHT)
    val aiButtonSide = repo.aiButtonSide.stateIn(viewModelScope,SharingStarted.Eagerly,"right")
    fun setAiButtonSide(side:String) = run { repo.setAiButtonSide(side) }
    internal val launchRevealPreset: StateFlow<LaunchRevealPreset?> = repo.launchRevealPreset.stateIn(
        viewModelScope, SharingStarted.Eagerly, repo.launchRevealPresetSync()
    )
    internal fun setLaunchRevealPreset(
        preset: LaunchRevealPreset,
        onSaved: () -> Unit = {},
        onFailure: () -> Unit = {}
    ) {
        val origin = messagePage
        viewModelScope.launch {
            try {
                repo.setLaunchRevealPreset(preset)
                AppIconSwitcher.stage(appIcon.value, preset)
                onSaved()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _message.value = origin to "切换启动动画失败：${e.message ?: "无法保存设置"}"
                onFailure()
            }
        }
    }
    val homeShortcuts = repo.homeShortcuts.stateIn(viewModelScope,SharingStarted.Eagerly,repo.defaultHomeShortcuts)
    fun setHomeShortcuts(routes:List<String>) = run { repo.setHomeShortcuts(selectedSchool.value.id, routes) }
    internal val dailyChannels = repo.dailyChannels.stateIn(viewModelScope,SharingStarted.Eagerly,emptyList())
    internal fun setDailyChannels(channels:List<DailyDestination>) = run { repo.setDailyChannels(selectedSchool.value.id, channels) }
    internal val accountOnboardingSeen:StateFlow<Boolean?> = repo.accountOnboardingSeen.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        if(repo.isOnboardingSeenSync()) true else null
    )
    internal val startupReady: StateFlow<Boolean> = combine<Any?, Boolean>(
        theme,
        designTheme,
        businessContext.map { it.ready }.distinctUntilChanged(),
        qqAccount.state.map { it.ready }.distinctUntilChanged(),
        accountOnboardingSeen,
        launchRevealPreset
    ) { values ->
        val savedTheme = values[0]
        val savedDesign = values[1]
        val bizReady = values[2] as Boolean
        val qqReady = values[3] as Boolean
        val seen = values[4]
        val revealPreset = values[5]
        savedTheme != null && savedDesign != null && bizReady && qqReady && seen != null && revealPreset != null
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    internal fun markAccountOnboardingSeen() {
        repo.markAccountOnboardingSeenSync()
        run { repo.markAccountOnboardingSeen() }
    }
    private val _reference = MutableStateFlow(JSONObject()); val reference = _reference.asStateFlow()
    internal var messagePage = ""
    private val _message = MutableStateFlow<Pair<String, String>?>(null)
    val message = _message.asStateFlow()
    internal val pendingShareImport = MutableStateFlow<String?>(null)
    internal fun consumePendingShareImport() { pendingShareImport.value = null }
    init {
        cloud.refreshStartup()
        viewModelScope.launch {
            selectedSchool.collectLatest { school ->
                campusNews.loadSchool(school.id)
                _reference.value = JSONObject()
                val origin = messagePage
                val asset = SchoolProviders.resolve(school.id).referenceAsset ?: return@collectLatest
                try { _reference.value = repo.reference(asset) }
                catch (_: java.io.IOException) { _message.value = origin to "校园资料暂不可用" }
                catch (_: org.json.JSONException) { _message.value = origin to "校园资料格式异常" }
            }
        }
    }
    private fun run(action:suspend () -> Unit) { val origin = messagePage; viewModelScope.launch { try { action() } catch(e:kotlinx.coroutines.CancellationException) { throw e } catch(e:Exception) { _message.value = origin to "操作失败：${e.message ?: "数据无效"}" } } }
    fun theme(value:String) = run { repo.setTheme(value) }
    fun campus(value:String) = run {
        val school=selectedSchool.value
        require(CampusSchools.availableCampuses(school.id)
            .any { it.first==value }) { "请先选择学校及对应校区" }
        repo.setCampus(school.id, value)
    }
    fun appIcon(value:AppIconOption,onSaved:()->Unit={},onFailure:()->Unit={}) {
        val origin = messagePage
        viewModelScope.launch {
            try {
                // Persist before staging the alias or closing the task.
                repo.setAppIcon(value)
                AppIconSwitcher.stage(value, launchRevealPreset.value ?: LaunchRevealPreset.LIGHT)
                onSaved()
            } catch(e:kotlinx.coroutines.CancellationException) { throw e }
            catch(e:Exception) {
                _message.value = origin to "更换应用图标失败：${e.message ?: "无法保存设置"}"
                onFailure()
            }
        }
    }
    fun showMessage(text: String) { _message.value = messagePage to text }
    fun clearMessage() { _message.value = null }
}
