package cn.campora.app.school.bupt

import cn.campora.app.school.api.*

import cn.campora.app.*

import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import cn.campora.app.data.*
import cn.campora.app.feature.home.*
import cn.campora.app.school.*


internal fun recentRoomSnapshot(snapshot: org.json.JSONObject?, now: Long = System.currentTimeMillis()): Boolean {
    if (snapshot == null) return false
    val day = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.of("Asia/Shanghai")).toLocalDate()
    if (snapshot.optString("date") != day.toString()) return false
    val fetched = runCatching { java.time.OffsetDateTime.parse(snapshot.optString("fetchedAt")).toInstant().toEpochMilli() }.getOrNull() ?: return false
    return now - fetched in 0L until 600_000L && snapshot.optJSONArray("periods") != null
}

internal fun MobileAcademicState.dueQueries(now: Long = System.currentTimeMillis()): List<MobileQuery> =
    MobileQuery.entries.filter { kind ->
        val minutes = when (kind) {
            MobileQuery.TERMS -> 1440
            MobileQuery.SCHEDULE -> 360
            MobileQuery.EXAMS -> 120
            MobileQuery.GRADES -> 10
            MobileQuery.ROOMS -> return@filter listOf("shahe", "xitucheng").any { !recentRoomSnapshot(rooms[it], now) }
        }
        val last = refreshedAt[kind] ?: return@filter true
        now - last !in 0L until minutes * 60_000L
    }

/** Account-bound session. Password is stored only after explicit opt-in and successful login. */
internal class MobileAcademicRepository(context:Context,private val scope:CoroutineScope) : AcademicProvider {
    private val store=MobileAcademicStore(context)
    private val lock=Mutex()
    private var api=MobileAcademic()
    private var job:Job?=null
    private var foregroundJob:Job?=null
    private var generation=0
    private var desiredCampus="shahe"
    private var lastCampusAttempt=""
    private val pendingRoomCampuses=linkedSetOf<String>()
    private var savedSecret:String?=null
    private val _state=MutableStateFlow(MobileAcademicState())
    override val state=_state.asStateFlow()
    private suspend fun persist(account:String,token:String?,password:String?,auto:Boolean) {
        withContext(Dispatchers.IO) { lock.withLock { store.save(account,token,password,auto) } }
    }
    override fun bind(identity:SchoolIdentity?) {
        val account=identity?.takeIf { it.schoolId=="bupt" }?.studentId
        if(account==_state.value.account) return
        ++generation
        val previous=job
        previous?.cancel()
        synchronized(pendingRoomCampuses) { pendingRoomCampuses.clear() }
        api.clear();api=MobileAcademic();savedSecret=null;lastCampusAttempt=""
        _state.value=MobileAcademicState(account=account, restoring=account != null)
        if(account==null) return
        execute {
            previous?.join()
            val (saved, results) = withContext(Dispatchers.IO) {
                lock.withLock {
                    val saved = store.read(account)
                    saved to runCatching { store.readResults(account) }
                }
            }
            savedSecret = saved?.password
            saved?.token?.let(api::restore)
            // Publish local results and credentials together, before starting network work.
            _state.value = (results.getOrNull() ?: _state.value).copy(
                busy = true, restoring = false, restoreFailed = results.isFailure,
                connected = api.connected, savedPassword = savedSecret != null,
                autoRefresh = saved?.autoRefresh ?: _state.value.autoRefresh
            )
            if (saved?.autoRefresh == true && (api.connected || savedSecret != null)) syncAll()
        }
    }
    private fun execute(block:suspend ()->Unit) {
        if(_state.value.busy || _state.value.account==null) return
        val g=generation
        val previousResults = _state.value
        _state.value=_state.value.copy(busy=true,status="刷新中")
        job=scope.launch {
            try { block() }
            catch(e:CancellationException) { throw e }
            catch(_:MobileSessionRejected) {
                if(g==generation) {
                    api.clear()
                    val account=_state.value.account
                    val cleared=try {
                        if(account!=null) persist(account,null,savedSecret,_state.value.autoRefresh)
                        true
                    } catch(e:CancellationException) { throw e }
                    catch(_:Exception) { false }
                    _state.value=_state.value.copy(connected=false,status=if(cleared) "教务会话已失效，请重新连接" else "会话失效且本机清除失败，请断开连接重试")
                }
            }
            catch(e:Exception) { if(g==generation) _state.value=_state.value.copy(status=mobileErrorStatus(e)) }
            finally {
                if (g == generation) {
                    val current = _state.value
                    val changed = current.refreshedAt != previousResults.refreshedAt || current.terms !== previousResults.terms ||
                        current.schedule !== previousResults.schedule || current.exams !== previousResults.exams ||
                        current.grades !== previousResults.grades || current.rooms !== previousResults.rooms ||
                        current.examReports !== previousResults.examReports
                    if (changed && current.completedQueries.isNotEmpty()) {
                        try {
                            withContext(Dispatchers.IO) { lock.withLock { store.saveResults(current) } }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            if (g == generation) _state.value = current.copy(status = "本机缓存保存失败")
                        }
                    }
                    if (g == generation) _state.value = _state.value.copy(
                        busy = false, restoring = false, restoreFailed = current.restoring || current.restoreFailed,
                        connected = api.connected, pendingQueries = emptySet(), activeQueries = emptySet()
                    )
                    val nextRoomCampus = if (g == generation) synchronized(pendingRoomCampuses) {
                        val first = pendingRoomCampuses.firstOrNull()
                        if (first != null) pendingRoomCampuses.remove(first)
                        first
                    } else null
                    if (nextRoomCampus != null) {
                        query(MobileQuery.ROOMS, "", nextRoomCampus)
                    }
                }
            }
        }
    }
    private fun mobileErrorStatus(error:Throwable):String {
        when (error) {
            is java.io.InterruptedIOException -> return "学校接口响应超时，请稍后重试"
            is java.net.UnknownHostException -> return "无法解析学校服务器地址，请检查网络"
            is javax.net.ssl.SSLException -> return "无法建立安全连接，请检查网络"
            is java.io.IOException -> return "学校服务器连接中断，请稍后重试"
        }
        val msg=error.message?.trim().orEmpty()
        return if((error is IllegalStateException || error is IllegalArgumentException) && msg.isNotEmpty() && msg.length<=72) {
            "刷新失败：$msg"
        } else {
            "刷新失败，请检查网络或登录状态"
        }
    }
    private suspend fun loginSaved() {
        val account=_state.value.account ?: throw MobileSessionRejected()
        val secret=savedSecret ?: throw MobileSessionRejected()
        api.clear()
        try { api.connect(account,secret) }
        catch(e:MobileLoginRejected) {
            // Do not keep retrying a rejected password and risk locking the school account.
            savedSecret=null
            persist(account,null,null,_state.value.autoRefresh)
            _state.value=_state.value.copy(savedPassword=false)
            throw MobileSessionRejected()
        }
        try { persist(account,api.sessionToken(),secret,_state.value.autoRefresh) }
        catch(e:CancellationException) { throw e }
        catch(e:Exception) { api.clear();throw e }
        _state.value=_state.value.copy(connected=true)
    }
    private suspend fun <T> authorized(action:suspend ()->T):T {
        if(!api.connected) loginSaved()
        return try { action() }
        catch(e:MobileSessionRejected) {
            api.clear()
            if(savedSecret==null) throw e
            loginSaved()
            action() // at most one re-login and retry per failed request
        }
    }
    override fun connect(account:String,password:String,campus:String,savePassword:Boolean) {
        if(account!=_state.value.account || _state.value.connected || password.length !in 1..1024) return
        desiredCampus=campus.takeIf { it in setOf("shahe","xitucheng") } ?: "shahe"
        execute {
            api.connect(account,password)
            val secret=password.takeIf { savePassword }
            try { persist(account,api.sessionToken(),secret,_state.value.autoRefresh) }
            catch(e:CancellationException) { throw e }
            catch(e:Exception) { api.clear();throw e }
            savedSecret=secret
            _state.value=_state.value.copy(loginSucceeded=true,restoreFailed=false,savedPassword=savePassword)
            delay(650)
            _state.value=_state.value.copy(loginSucceeded=false,connected=true,savedPassword=savePassword)
            if(_state.value.autoRefresh) syncAll() else _state.value=_state.value.copy(status="连接成功")
        }
    }
    override fun savePassword(password:String) {
        val account=_state.value.account ?: return
        if(!_state.value.connected || password.length !in 1..1024) return
        execute {
            // Verify in a separate client; a wrong password must not destroy the working session.
            val candidate=MobileAcademic()
            try {
                candidate.connect(account,password)
                val token=candidate.sessionToken()
                persist(account,token,password,_state.value.autoRefresh)
                api.clear()
                api.restore(token)
                savedSecret=password
                _state.value=_state.value.copy(savedPassword=true,status="密码已加密保存")
            } finally { candidate.clear() }
        }
    }
    override fun forgetPassword() {
        val account=_state.value.account ?: return
        execute {
            persist(account,if(api.connected) api.sessionToken() else null,null,_state.value.autoRefresh)
            savedSecret=null
            _state.value=_state.value.copy(savedPassword=false,status="已删除保存的密码")
        }
    }
    override fun setAutoRefresh(enabled:Boolean) {
        val account=_state.value.account ?: return
        execute {
            persist(account,if(api.connected) api.sessionToken() else null,savedSecret,enabled)
            _state.value=_state.value.copy(autoRefresh=enabled,status="")
            if(enabled && (api.connected || savedSecret!=null)) syncAll()
        }
    }
    override fun foreground(active:Boolean) {
        foregroundJob?.cancel();foregroundJob=null
        if(active) foregroundJob=scope.launch {
            delay(650L)
            while(isActive) {
                if(_state.value.autoRefresh && !_state.value.busy && (api.connected || savedSecret!=null) &&
                    _state.value.dueQueries().isNotEmpty()) execute { syncAll() }
                delay(60_000L)
            }
        }
    }
    override suspend fun disconnect(clearIdentity:Boolean) {
        ++generation
        val previous=job;job=null;previous?.cancel();api.clear();api=MobileAcademic()
        synchronized(pendingRoomCampuses) { pendingRoomCampuses.clear() }
        savedSecret=null;lastCampusAttempt=""
        val account=if(clearIdentity) null else _state.value.account
        _state.value=MobileAcademicState(account=account,busy=true)
        try {
            previous?.join()
            withContext(Dispatchers.IO) { lock.withLock { store.clear() } }
        } finally { _state.value=_state.value.copy(busy=false) }
    }
    override fun requestDisconnect() {
        scope.launch {
            try { disconnect() }
            catch(e:CancellationException) { throw e }
            catch(_:Exception) { _state.value=_state.value.copy(status="清除本机会话失败，请重试") }
        }
    }
    override fun ensureCampus(campus:String) {
        if(campus !in setOf("shahe","xitucheng")) return
        desiredCampus=campus
        if(_state.value.autoRefresh && (_state.value.connected || savedSecret!=null) && lastCampusAttempt!=campus && !recentRoomSnapshot(_state.value.rooms[campus])) {
            query(MobileQuery.ROOMS,"",campus)
        }
    }
    override fun query(kind:MobileQuery,term:String,campus:String) {
        if(!_state.value.connected && savedSecret==null) return
        if(_state.value.busy) {
            if(kind==MobileQuery.ROOMS && campus !in _state.value.queryingCampuses && campus in setOf("shahe","xitucheng")) {
                synchronized(pendingRoomCampuses) { pendingRoomCampuses.add(campus) }
            }
            return
        }
        execute {
            if(kind==MobileQuery.GRADES) _state.value=_state.value.copy(gradeTerm=term)
            if(kind==MobileQuery.EXAMS) _state.value=_state.value.copy(examTerm=term)
            tracked(kind,term,campus)
            _state.value=_state.value.copy(status="刷新完成")
        }
    }
    override fun refresh(campus:String) {
        if(!_state.value.connected && savedSecret==null) return
        desiredCampus=campus.takeIf { it in setOf("shahe","xitucheng") } ?: "shahe"
        execute { syncAll(force = true) }
    }
    private suspend fun tracked(
        kind: MobileQuery, term: String, campus: String,
        resolveTerm: suspend () -> String = { api.currentTerm() },
        includeSelection: Boolean = false
    ) {
        val g = generation
        val before = _state.value
        _state.value = before.copy(
            activeQueries = setOf(kind), pendingQueries = before.pendingQueries - kind,
            completedQueries = before.completedQueries - kind, failedQueries = before.failedQueries - kind
        )
        try {
            val byTerm = kind == MobileQuery.GRADES || kind == MobileQuery.EXAMS
            val semester = if (byTerm && term.isBlank()) authorized { resolveTerm() } else term.trim()
            authorized { load(kind, term, campus, semester) }
            if (g != generation) return
            val selected = when (kind) {
                MobileQuery.GRADES -> before.gradeTerm
                MobileQuery.EXAMS -> before.examTerm
                else -> ""
            }
            if (includeSelection && selected.isNotBlank() && selected != semester) {
                authorized { load(kind, selected, campus, selected) }
            }
            if (g != generation) return
            val state = _state.value
            // Historical queries must not postpone the next current-term refresh.
            val times = if (term.isBlank() && kind != MobileQuery.ROOMS)
                state.refreshedAt + (kind to System.currentTimeMillis()) else state.refreshedAt
            _state.value = state.copy(completedQueries = state.completedQueries + kind, refreshedAt = times)
        } catch(e:CancellationException) { throw e }
        catch(e:Exception) {
            if(g==generation) _state.value=_state.value.copy(failedQueries=_state.value.failedQueries+kind)
            throw e
        } finally { if(g==generation) _state.value=_state.value.copy(activeQueries=emptySet()) }
    }

    private suspend fun syncAll(force: Boolean = false) {
        val queue = if (force) MobileQuery.entries else _state.value.dueQueries()
        if (queue.isEmpty()) {
            _state.value = _state.value.copy(status = "已是最新")
            return
        }
        val failed = mutableListOf<String>()
        val state = _state.value
        _state.value = state.copy(
            pendingQueries = queue.toSet(), completedQueries = state.completedQueries - queue.toSet(),
            failedQueries = state.failedQueries - queue.toSet(), status = "刷新中"
        )
        var current: String? = null
        for (kind in queue) {
            try {
                val term = if (kind != MobileQuery.ROOMS) "" else if (force) "__sync_all__" else "__prefetch__"
                tracked(kind, term, desiredCampus,
                    resolveTerm = { current ?: api.currentTerm().also { current = it } },
                    includeSelection = true)
            } catch (e: CancellationException) { throw e }
            catch (e: MobileSessionRejected) { throw e }
            catch (_: Exception) { failed.add(kind.label) }
        }
        _state.value = _state.value.copy(status = if (failed.isEmpty()) "刷新完成" else "部分刷新失败：" + failed.joinToString("、"))
    }
    private suspend fun load(kind:MobileQuery,term:String,campus:String,semester:String) {
        when(kind) {
            MobileQuery.SCHEDULE -> {
                val current=api.currentCurriculum()
                val result=MobileAcademicModels.schedule(current,api.query(kind,"",campus))
                _state.value=_state.value.copy(schedule=result)
            }
            MobileQuery.GRADES,MobileQuery.EXAMS -> {
                val result=api.query(kind,semester,campus)
                if(kind==MobileQuery.GRADES) {
                    val report=MobileAcademicModels.grades(result,semester,_state.value.grades)
                    val current=if(term.isBlank()) semester else _state.value.currentGradeTerm
                    if(current.isNotBlank()) report.put("currentTerm",current)
                    _state.value=_state.value.copy(grades=report,currentGradeTerm=current)
                }
                else {
                    val report=MobileAcademicModels.exams(result,semester)
                    _state.value=_state.value.copy(exams=if(term.isBlank()) report else _state.value.exams,
                        examReports=_state.value.examReports+(semester to report))
                }
            }
            MobileQuery.ROOMS -> {
                lastCampusAttempt=campus
                val both = listOf(campus, if (campus=="shahe") "xitucheng" else "shahe")
                val targets = when (term) {
                    "__sync_all__" -> both
                    "__prefetch__" -> both.filterNot { recentRoomSnapshot(_state.value.rooms[it]) }
                    else -> listOf(campus)
                }
                if (targets.isEmpty()) return
                val client = api
                val owner = generation
                synchronized(pendingRoomCampuses) { pendingRoomCampuses.removeAll(targets.toSet()) }
                _state.value = _state.value.copy(queryingCampuses=targets.toSet(), roomErrors=_state.value.roomErrors - targets.toSet())
                // Publish each campus as it finishes. Only the parent retries authentication.
                val failures = coroutineScope {
                    targets.map { id -> async {
                        try {
                            val data = client.query(kind, "", id)
                            val result = withContext(Dispatchers.Default) { MobileAcademicModels.rooms(data, id) }
                            ensureActive()
                            if (generation == owner) {
                                _state.value = _state.value.copy(rooms=_state.value.rooms+(id to result))
                                // Checkpoint before grades, exams and the other campus finish.
                                try {
                                    lock.withLock {
                                        val snapshot = _state.value
                                        if (owner == generation) withContext(Dispatchers.IO) { store.saveResults(snapshot) }
                                    }
                                } catch (e: CancellationException) { throw e }
                                catch (_: Exception) { /* execute retries the full cache write at completion. */ }
                            }
                            null
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) {
                            if (generation == owner) _state.value = _state.value.copy(roomErrors=_state.value.roomErrors+(id to mobileErrorStatus(e)))
                            e
                        } finally {
                            if (generation == owner) _state.value = _state.value.copy(queryingCampuses=_state.value.queryingCampuses-id)
                        }
                    } }.awaitAll().filterNotNull()
                }
                failures.filterIsInstance<MobileSessionRejected>().firstOrNull()?.let { throw it }
                if (failures.size == targets.size) throw failures.first()
            }
            MobileQuery.TERMS -> _state.value=_state.value.copy(terms=MobileAcademicModels.terms(api.query(kind,"",campus)))
        }
    }
}
