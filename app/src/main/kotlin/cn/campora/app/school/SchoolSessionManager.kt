package cn.campora.app.school

import android.app.Application
import android.net.Uri
import cn.campora.app.data.CampusRepository
import cn.campora.app.data.QqAccountRepository
import cn.campora.app.feature.home.*
import cn.campora.app.school.api.*
import cn.campora.app.school.registry.SchoolRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class SchoolSessionManager(
    app: Application,
    private val viewModelScope: CoroutineScope,
    private val repo: CampusRepository,
    qqAccount: QqAccountRepository,
    private val invalidateSession: suspend () -> Unit
) {
    internal val selectedSchool=repo.school.stateIn(viewModelScope,SharingStarted.Eagerly,CampusSchools.none)
    private val schoolStore=SchoolIdentityStore(app)
    private val _schoolIdentity=MutableStateFlow<SchoolIdentity?>(null)
    internal val schoolIdentity=_schoolIdentity.asStateFlow()
    private val _schoolBusy=MutableStateFlow(false)
    internal val schoolBusy=_schoolBusy.asStateFlow()
    private val _schoolLoginSucceeded=MutableStateFlow(false)
    internal val schoolLoginSucceeded=_schoolLoginSucceeded.asStateFlow()
    private val _schoolStatus=MutableStateFlow("")
    internal val schoolStatus=_schoolStatus.asStateFlow()
    @Volatile private var schoolGeneration=0
    private val _schoolSsoCookies=MutableStateFlow<List<PersistedSsoCookie>>(emptyList())
    internal val schoolSsoCookies=_schoolSsoCookies.asStateFlow()
    private val _schoolSavedPassword=MutableStateFlow(false)
    internal val schoolSavedPassword=_schoolSavedPassword.asStateFlow()
    private var schoolForegroundJob:kotlinx.coroutines.Job?=null
    private val schoolContextReady=MutableStateFlow(false)
    private val _schoolSessionState=MutableStateFlow("未认证")
    internal val schoolSessionState=_schoolSessionState.asStateFlow()
    private val services = SchoolRegistry.teaching(
        app, viewModelScope, schoolStore, _schoolIdentity, _schoolSsoCookies, _schoolSessionState
    ) { schoolGeneration }
    private val challenges = SchoolRegistry.challenges(app)
    private val challenge get() = challenges[selectedSchool.value.id]
    private val currentServices get() = services[selectedSchool.value.id]
    internal fun academicFor(schoolId: String): AcademicProvider? =
        services[schoolId]?.academic?.takeIf { selectedSchool.value.id == schoolId }
    internal suspend fun renewPortal(): Boolean =
        !_schoolBusy.value && _schoolSavedPassword.value && currentServices?.renewPortal() == true

    internal fun currentTeachingSession(): TeachingSession? = currentServices?.currentSession
    internal suspend fun refreshTeachingSessionForWeb(forceRefresh:Boolean=false):TeachingSession?=
        ensureFreshTeachingSession(forceRefresh, if (forceRefresh) currentServices?.currentSession?.access else null)
    private val _challengePending=MutableStateFlow(false)
    internal val challengePending=_challengePending.asStateFlow()
    private val _verificationMethod=MutableStateFlow<VerificationMethod?>(null)
    internal val verificationMethod=_verificationMethod.asStateFlow()
    internal fun cancelChallenge() {
        if(_schoolBusy.value) return
        challenges.values.forEach { it.clear() };_challengePending.value=false;_verificationMethod.value=null;_schoolStatus.value=""
    }
    private val inForeground = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            combine(selectedSchool, inForeground) { school, active -> school.id to active }.collect { (id, active) ->
                services.forEach { (key, service) -> service.academic.foreground(active && key == id) }
            }
        }
        viewModelScope.launch {
            val generation=schoolGeneration
            val restored=withContext(Dispatchers.IO) { runCatching {
                val stored=schoolStore.read()
                if(stored!=null && generation==schoolGeneration) repo.migrateVerifiedSchool(stored.schoolId)
                val school=repo.school.first()
                if(stored?.schoolId==school.id) {
                    val session = if (school.id in services) schoolStore.readSession(school.id) else null
                    val cookies=schoolStore.readSsoCookies(school.id)
                    val hasPwd=schoolStore.hasSavedAuthPassword(school.id,stored.studentId)
                    Triple(stored to session,cookies,hasPwd)
                } else null
            }.getOrNull() }
            if(generation==schoolGeneration) {
                val id=restored?.first?.first
                val session=restored?.first?.second
                val cookies=restored?.second.orEmpty()
                val hasPwd=restored?.third==true
                _schoolIdentity.value=id
                _schoolSsoCookies.value=cookies
                _schoolSavedPassword.value=hasPwd
                val teaching = id?.let { services[it.schoolId] }
                teaching?.academic?.bind(id)
                teaching?.setSession(session)
                if (cookies.isNotEmpty()) teaching?.syncCookies(cookies)
                _schoolSessionState.value=when {
                    id==null -> "未认证"
                    session!=null -> "教学云会话已恢复"
                    cookies.isNotEmpty() -> "CAS 单点会话已保存"
                    else -> "身份已记录"
                }
                if (id != null && teaching != null) {
                    teaching.bind(id,session,autoSync=(session!=null || cookies.isNotEmpty() || hasPwd),onRefreshSession=::ensureFreshTeachingSession)
                }
                // Assignment binding performs lazy renewal, without a second forced login.
            }
            schoolContextReady.value=true
        }
    }
    internal fun submitSchoolLogin(username:String,password:String,rememberPassword:Boolean=false) {
        if(_schoolBusy.value || !CampusSchools.isSelected(selectedSchool.value.id) || username.isBlank() || password.isEmpty()) return
        when (SchoolProviders.resolve(selectedSchool.value.id).auth) {
            SchoolAuthMode.UNAVAILABLE -> {
                _schoolStatus.value = "当前学校暂不支持统一身份认证"
                return
            }
            SchoolAuthMode.CHALLENGE -> {
                val login = challenge ?: return
                launchChallenge { login.start(username,password) }
                return
            }
            SchoolAuthMode.SINGLE_SIGN_ON -> Unit
        }
        val teaching = currentServices ?: return
        _schoolBusy.value=true
        _schoolStatus.value=""
        val gen=++schoolGeneration
        viewModelScope.launch {
            try {
                val outcome=teaching.login(username,password)
                val identity=outcome.identity
                check(identity.schoolId == selectedSchool.value.id)
                val session=outcome.session
                if (_schoolIdentity.value?.studentId?.let { it != identity.studentId } == true) invalidateSession()
                val ssoCookies=outcome.ssoCookies
                if(gen!=schoolGeneration) return@launch
                try {
                    withContext(Dispatchers.IO) {
                        schoolStore.save(identity,session,ssoCookies)
                        if(rememberPassword) schoolStore.saveAuthPassword(teaching.schoolId,identity.studentId,password)
                        else schoolStore.clearAuthPassword()
                    }
                }
                catch(e:kotlinx.coroutines.CancellationException) { throw e }
                catch(_:Exception) { throw SchoolLoginException("APP-STORE-01：身份已返回，但本机加密存储失败。") }
                if(gen!=schoolGeneration) return@launch
                teaching.setSession(session)
                _schoolSsoCookies.value=ssoCookies
                _schoolSavedPassword.value=rememberPassword
                if(ssoCookies.isNotEmpty()) teaching.syncCookies(ssoCookies)
                // Only acknowledge success after the school response and encrypted save.
                _schoolLoginSucceeded.value=true
                kotlinx.coroutines.delay(650)
                if(gen!=schoolGeneration) return@launch
                _schoolIdentity.value=identity
                teaching.academic.bind(identity)
                teaching.bind(identity,session,autoSync=(session!=null || ssoCookies.isNotEmpty()),onRefreshSession=::ensureFreshTeachingSession)
                _schoolSessionState.value=when {
                    session!=null -> "教学云会话已获取"
                    ssoCookies.isNotEmpty() -> "CAS 单点会话已保存"
                    else -> "学校身份已校验"
                }
                _schoolStatus.value=""
            } catch(e:kotlinx.coroutines.CancellationException) { throw e }
            catch(e:SchoolLoginException) { _schoolStatus.value=canonicalSchoolMessage(e.friendly) }
            catch(e:Exception) { _schoolStatus.value=schoolNetworkMessage(teaching.schoolId.uppercase()+"-NET",e) }
            finally { _schoolLoginSucceeded.value=false;teaching.clearLogin();_schoolBusy.value=false }
        }
    }
    internal fun saveSchoolAuthPassword(password:String) {
        val current=_schoolIdentity.value ?: return
        val teaching = currentServices ?: return
        if(_schoolBusy.value || current.schoolId!=teaching.schoolId || password.isEmpty()) return
        _schoolBusy.value=true
        _schoolStatus.value=""
        viewModelScope.launch {
            try {
                val outcome=teaching.login(current.studentId,password)
                check(outcome.identity.schoolId == current.schoolId && outcome.identity.studentId == current.studentId)
                withContext(Dispatchers.IO) {
                    schoolStore.save(outcome.identity,outcome.session,outcome.ssoCookies)
                    schoolStore.saveAuthPassword(teaching.schoolId,outcome.identity.studentId,password)
                }
                teaching.setSession(outcome.session)
                _schoolSsoCookies.value=outcome.ssoCookies
                _schoolSavedPassword.value=true
                if(outcome.ssoCookies.isNotEmpty()) teaching.syncCookies(outcome.ssoCookies)
                teaching.updateSession(outcome.session)
                teaching.sync(::ensureFreshTeachingSession)
                _schoolSessionState.value=if(outcome.session!=null) "教学云会话已获取" else if(outcome.ssoCookies.isNotEmpty()) "CAS 单点会话已保存" else "学校身份已校验"
                _schoolStatus.value="已加密保存统一认证密码。"
            } catch(e:kotlinx.coroutines.CancellationException) { throw e }
            catch(e:SchoolLoginException) { _schoolStatus.value=canonicalSchoolMessage(e.friendly) }
            catch(e:Exception) { _schoolStatus.value=schoolNetworkMessage(teaching.schoolId.uppercase()+"-NET",e) }
            finally { teaching.clearLogin();_schoolBusy.value=false }
        }
    }
    internal fun forgetSchoolAuthPassword() {
        if (_schoolBusy.value) return
        _schoolBusy.value = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { schoolStore.clearAuthPassword() }
                _schoolSavedPassword.value = false
                _schoolStatus.value = "已删除保存的密码。"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _schoolStatus.value = "删除密码失败，请重试。"
            } finally {
                _schoolBusy.value = false
            }
        }
    }
    internal fun teachingDiagnostics(): (() -> String)? = currentServices?.takeIf { it.supportsDiagnostics }?.let { it::diagnostics }
    internal fun syncAssignments() {
        val teaching = currentServices ?: return
        if(_schoolIdentity.value?.schoolId!=teaching.schoolId) return
        teaching.allowNetworkRetry()
        teaching.sync(::ensureFreshTeachingSession)
    }
    internal fun loadAssignmentDetail(assignmentId:String) {
        val teaching = currentServices ?: return
        if(_schoolIdentity.value?.schoolId!=teaching.schoolId) return
        teaching.loadDetail(assignmentId,::ensureFreshTeachingSession)
    }
    internal fun assignmentCookieReceiver(): (String, String) -> Unit {
        val source = schoolGeneration
        return { token, userId ->
            if (source == schoolGeneration && !_schoolBusy.value) captureAssignmentsCookies(token, userId)
        }
    }

    private fun captureAssignmentsCookies(token:String,userId:String) {
        val teaching = currentServices ?: return
        val id=_schoolIdentity.value?.takeIf { it.schoolId==teaching.schoolId } ?: return
        val session=teaching.sessionFromAssignmentCookies(id,token,userId) ?: return
        val existing=teaching.currentSession
        if(existing?.access==session.access && existing.userId==session.userId) return
        val gen=schoolGeneration
        viewModelScope.launch {
            if (teaching.acceptWeb(session, existing) && gen == schoolGeneration &&
                _schoolIdentity.value?.studentId == id.studentId) {
                teaching.sync(::ensureFreshTeachingSession)
            }
        }
    }
    private suspend fun ensureFreshTeachingSession(
        forceRefresh:Boolean=false,
        rejectedAccessToken:String?=null
    ):TeachingSession? {
        val teaching = currentServices ?: return null

        return teaching.ensureFreshSession(forceRefresh,rejectedAccessToken)
    }
    internal fun submitChallengeSms(code:String) {
        if(challenge == null || !_challengePending.value || _verificationMethod.value?.validCode(code)!=true) return
        val login = challenge ?: return
        launchChallenge { login.complete(code) }
    }
    internal fun sendChallengeSms() {
        if(_schoolBusy.value || !_challengePending.value || challenge == null) return
        _schoolBusy.value=true
        viewModelScope.launch {
            try { val login = challenge ?: return@launch; login.sendSms();_schoolStatus.value="验证码已发送，请查看对应验证渠道。" }
            catch(e:kotlinx.coroutines.CancellationException) { throw e }
            catch(e:SchoolLoginException) { _schoolStatus.value=canonicalSchoolMessage(e.friendly) }
            catch(e:Exception) { _schoolStatus.value=schoolNetworkMessage(selectedSchool.value.id.uppercase()+"-SMS",e) }
            finally { _schoolBusy.value=false }
        }
    }
    private fun launchChallenge(action:suspend ()->SchoolIdentity?) {
        if(_schoolBusy.value) return
        _schoolBusy.value=true;_schoolStatus.value=""
        val generation=++schoolGeneration
        viewModelScope.launch {
            try {
                val identity=action()
                if(generation!=schoolGeneration || challenge == null) return@launch
                if (identity != null && identity.schoolId != selectedSchool.value.id) return@launch
                if(identity==null) {
                    _verificationMethod.value=challenge?.method
                    _challengePending.value=true;_schoolStatus.value=""
                } else {
                    try { withContext(Dispatchers.IO) { schoolStore.save(identity) } }
                    catch(e:kotlinx.coroutines.CancellationException) { throw e }
                    catch(_:Exception) { throw SchoolLoginException("APP-STORE-01：身份已返回，但本机加密存储失败。") }
                    _challengePending.value=false;_verificationMethod.value=null
                    _schoolLoginSucceeded.value=true
                    kotlinx.coroutines.delay(650)
                    _schoolIdentity.value=identity
                    currentServices?.academic?.bind(identity)
                    _schoolSessionState.value="学校身份已校验";_schoolStatus.value=""
                    challenges.values.forEach { it.clear() }
                }
            } catch(e:kotlinx.coroutines.CancellationException) { throw e }
            catch(e:SchoolLoginException) {
                _schoolStatus.value=canonicalSchoolMessage(e.friendly)
                if(challenge?.method==null) { _challengePending.value=false;_verificationMethod.value=null }
            }
            catch(e:Exception) { _schoolStatus.value=schoolNetworkMessage(selectedSchool.value.id.uppercase()+"-NET",e) }
            finally { _schoolLoginSucceeded.value=false;_schoolBusy.value=false }
        }
    }
    private val network = app.getSystemService(android.net.ConnectivityManager::class.java)
    private fun online(): Boolean = runCatching {
        network?.let { it.getNetworkCapabilities(it.activeNetwork) }
            ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }.getOrDefault(false)

    internal fun schoolForeground(active:Boolean) {
        inForeground.value = active
        schoolForegroundJob?.cancel()
        schoolForegroundJob=null
        if(active) schoolForegroundJob=viewModelScope.launch {
            var wasOnline = online()
            var nextCheck = 0L
            while(true) {
                val teaching = currentServices
                val session = teaching?.currentSession
                val hasMatchingId = _schoolIdentity.value?.schoolId == teaching?.schoolId
                val canRecoverWithoutSession = session == null && (_schoolSavedPassword.value || _schoolSsoCookies.value.isNotEmpty())
                val shouldRefreshExisting = session != null && teaching.shouldRefresh(session.expiresAt, System.currentTimeMillis())
                val now = android.os.SystemClock.elapsedRealtime()
                val connected = online()
                if (teaching != null && hasMatchingId && !_schoolBusy.value && !teaching.state.value.busy && !teaching.requiresInteraction()) {
                    if (!wasOnline && connected) teaching.allowNetworkRetry()
                    if (teaching.retryDue() || (!teaching.awaitingNetwork() && now >= nextCheck &&
                            (shouldRefreshExisting || canRecoverWithoutSession))) {
                        nextCheck = now + 60_000L
                        teaching.sync(::ensureFreshTeachingSession)
                    }
                }
                wasOnline = connected
                kotlinx.coroutines.delay(if (teaching?.awaitingNetwork() == true) 5_000L else 15_000L)
            }
        }
    }
    internal fun refreshSchoolSession() {
        val teaching = currentServices ?: return
        val identity = _schoolIdentity.value?.takeIf { it.schoolId == teaching.schoolId } ?: return
        val session = teaching.currentSession
        if (session == null && !_schoolSavedPassword.value && _schoolSsoCookies.value.isEmpty()) return
        if(_schoolBusy.value) return
        val gen=schoolGeneration
        val studentId=session?.identity?.studentId ?: identity.studentId
        _schoolBusy.value=true
        viewModelScope.launch {
            try {
                if (session == null) {
                    val recovered = teaching.ensureFreshSession(forceRefresh = true, rejectedAccessToken = null)
                    if (gen == schoolGeneration && _schoolIdentity.value?.studentId == studentId) {
                        if (recovered != null) {
                            _schoolStatus.value = "学校会话刷新成功。"
                        } else if (!_schoolSavedPassword.value) {
                            _schoolStatus.value = "请重新登录。"
                        }
                    }
                    return@launch
                }
                when(teaching.refreshExplicitly()) {
                    is RefreshSchoolSessionOutcome.Refreshed,
                    is RefreshSchoolSessionOutcome.Recovered -> {
                        if(gen==schoolGeneration && _schoolIdentity.value?.studentId==studentId) {
                            _schoolStatus.value="学校会话刷新成功。"
                        }
                    }
                    RefreshSchoolSessionOutcome.Expired -> {
                        if(gen==schoolGeneration && _schoolIdentity.value?.studentId==studentId) {
                            _schoolStatus.value="请重新登录。"
                        }
                    }
                    RefreshSchoolSessionOutcome.NetworkError -> {
                        if(gen==schoolGeneration && _schoolIdentity.value?.studentId==studentId) {
                            _schoolSessionState.value="在线状态待确认"
                            _schoolStatus.value="无法确认在线会话，本机身份记录仍保留。"
                        }
                    }
                    RefreshSchoolSessionOutcome.Ignored -> Unit
                }
            } finally { _schoolBusy.value=false }
        }
    }
    internal fun beginSchoolAuth(renew:Boolean=false,launchBrowser:(String)->Unit) {
        val teaching = currentServices ?: return
        if(selectedSchool.value.id!=teaching.schoolId) return
        if(!teaching.configured) {
            _schoolStatus.value="尚未配置学校批准的 Campora 回调地址。"
            return
        }
        if(_schoolBusy.value) return
        viewModelScope.launch {
            try {
                val state=withContext(Dispatchers.IO) { schoolStore.begin() }
                _schoolStatus.value="请在学校官方页面完成认证，返回应用后校验身份。"
                launchBrowser(teaching.loginUrl(state,renew))
            } catch(_:Exception) { _schoolStatus.value="无法发起认证，请重试。" }
        }
    }
    internal fun acceptSchoolCallback(uri:Uri) {
        val teaching = currentServices ?: return
        if(selectedSchool.value.id!=teaching.schoolId || !teaching.matchesCallback(uri) || _schoolBusy.value) return
        val state=uri.getQueryParameters("state").singleOrNull()?:return
        val ticket=uri.getQueryParameters("ticket").singleOrNull()?:return
        _schoolBusy.value=true
        val generation=++schoolGeneration
        viewModelScope.launch {
            try {
                val accepted=withContext(Dispatchers.IO) { schoolStore.consume(state) }
                if(!accepted) { _schoolStatus.value="认证请求已过期或不匹配，请重新认证。";return@launch }
                val identity=teaching.validate(ticket,state)
                check(identity.schoolId == selectedSchool.value.id)
                if(generation!=schoolGeneration) return@launch
                withContext(Dispatchers.IO) { schoolStore.save(identity) }
                if(generation==schoolGeneration) {
                    invalidateSession()
                    _schoolSsoCookies.value = emptyList()
                    _schoolSavedPassword.value = false
                    _schoolIdentity.value=identity
                    teaching.academic.bind(identity)
                    teaching.setSession(null)
                    teaching.bind(identity, null, false, ::ensureFreshTeachingSession)
                    _schoolSessionState.value="学校身份已校验"
                    _schoolStatus.value="学校身份校验成功。"
                }
            } catch(e:kotlinx.coroutines.CancellationException) { throw e }
            catch(e:SchoolLoginException) { _schoolStatus.value=canonicalSchoolMessage(e.friendly) }
            catch(e:Exception) { _schoolStatus.value=schoolNetworkMessage(teaching.schoolId.uppercase()+"-CAS-NET",e) }
            finally { _schoolBusy.value=false }
        }
    }
    internal fun forgetSchoolIdentity() = endSession(null) {}

    internal fun selectSchool(id: String, confirmed: Boolean = false, onDone: () -> Unit = {}) {
        if (_schoolBusy.value || CampusSchools.find(id) == null) return
        val current = selectedSchool.value.id
        if (current == id) {
            onDone()
            return
        }
        if (canSwitchSchool(current, id, _schoolIdentity.value != null, confirmed)) {
            endSession(id, onDone)
        }
    }

    private fun endSession(nextSchool: String?, onDone: () -> Unit) {
        if (_schoolBusy.value) return
        _schoolBusy.value = true
        ++schoolGeneration
        schoolContextReady.value = false
        viewModelScope.launch {
            try {
                invalidateSession()
                val teaching = currentServices
                teaching?.academic?.disconnect(clearIdentity = true)
                teaching?.clear()
                teaching?.clearAll()
                withContext(Dispatchers.IO) { schoolStore.clear() }
                _schoolIdentity.value = null
                _schoolSsoCookies.value = emptyList()
                _schoolSavedPassword.value = false
                teaching?.setSession(null)
                teaching?.clearLogin()
                challenges.values.forEach { it.clear() }
                _challengePending.value = false
                _verificationMethod.value = null
                _schoolSessionState.value = "未认证"
                _schoolStatus.value = ""
                if (nextSchool != null) repo.setSchool(nextSchool)
                onDone()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _schoolStatus.value = if (nextSchool == null) "清除失败，请重试。" else "切换学校失败，请重试。"
            } finally {
                schoolContextReady.value = true
                _schoolBusy.value = false
            }
        }
    }
    internal val schoolCampus = repo.campus.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val serviceState = repo.school.distinctUntilChangedBy { it.id }.flatMapLatest { school ->
        val teaching = services[school.id]
        if (teaching == null) flowOf(Triple(school, MobileAcademicState(), AssignmentState()))
        else combine(teaching.academic.state, teaching.state) { mobile, assignments ->
            Triple(school, mobile, assignments)
        }
    }

    internal val businessContext = combine(serviceState, schoolCampus, schoolIdentity, qqAccount.state) {
        (school, mobile, assignments), campus, identity, qq ->
        CampusBusinessContext.resolve(school, campus, identity, qq.profile != null, "身份已记录", mobile, assignments)
    }.combine(schoolSessionState) { context,label ->
        context.copy(schoolSessionLabel=if(context.identity==null) "未认证" else label)
    }.combine(schoolContextReady) { context,ready ->
        // A ready flag can arrive before the combined flows publish the restored account.
        val expected = _schoolIdentity.value
        val sameScope = context.identity == expected
        val waitingForAccount = context.provider.supportsMobileAcademic && context.identity != null &&
            context.mobile.account != context.identity.studentId
        context.copy(ready = ready && sameScope && !waitingForAccount && !context.mobile.restoring)
    }.stateIn(viewModelScope,SharingStarted.Eagerly,
        CampusBusinessContext.resolve(CampusSchools.none,"",null,false,"未认证",MobileAcademicState()).copy(ready=false))
}
