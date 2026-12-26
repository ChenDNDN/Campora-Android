package cn.campora.app

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import cn.campora.app.motion.PageMotion
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.Job
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import cn.campora.app.data.*
import cn.campora.app.design.*
import cn.campora.app.feature.ai.CampusAiPage
import cn.campora.app.widget.CourseWidgetEngine
import cn.campora.app.feature.academic.*
import cn.campora.app.feature.account.*
import cn.campora.app.feature.downloads.*
import cn.campora.app.feature.home.*
import cn.campora.app.feature.scanner.*
import cn.campora.app.feature.settings.*
import cn.campora.app.motion.*
import cn.campora.app.navigation.*
import cn.campora.app.reminder.*
import cn.campora.app.school.*

@OptIn(ExperimentalMaterial3Api::class,ExperimentalLayoutApi::class)
@Composable internal fun CampusApp(vm:CampusViewModel,mode:String,design:CampusDesignTheme) {
    val business by vm.businessContext.collectAsStateWithLifecycle()
    val school=business.school
    val rawReference by vm.reference.collectAsStateWithLifecycle()
    val schoolSsoCookies by vm.schools.schoolSsoCookies.collectAsStateWithLifecycle()
    val campus = business.campus
    val data = remember(business.ready, business.scopeKey, business.mobile, business.assignmentState, campus) {
        CampusBusinessPolicy.data(business)
    }
    val opt by vm.reminders.options.collectAsStateWithLifecycle()
    val revision by vm.reminders.revision.collectAsStateWithLifecycle()
    LaunchedEffect(opt,revision,business.ready,business.scopeKey,business.mobile.connected,business.mobile.busy,campus,data) {
        val options=opt ?: return@LaunchedEffect
        if(!business.ready) return@LaunchedEffect
        vm.reminders.sync(options,business,data)
    }
    val widgetContext = LocalContext.current.applicationContext
    LaunchedEffect(business.ready,business.scopeKey,business.mobile.connected,business.mobile.busy,business.mobile.schedule,data) {
        if(!business.ready) return@LaunchedEffect
        val hasAcademic = business.provider.supportsMobileAcademic
        val hasIdentity = hasAcademic && business.identity?.schoolId == business.school.id
        val connected = hasIdentity && (business.mobile.connected || business.mobile.schedule != null) && data.has("academicSchedule")
        val keepWhileBusy = hasIdentity && business.mobile.busy && !connected
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                CourseWidgetEngine.sync(
                    context = widgetContext,
                    schoolId = business.school.id,
                    scopeKey = business.scopeKey,
                    connected = connected,
                    keepWhileBusy = keepWhileBusy,
                    data = data
                )
            }
        }
    }
    val reference=remember(business.ready,business.school.id,rawReference) { CampusBusinessPolicy.reference(business,rawReference) }
        // Rooms refresh only when entering the rooms page, not on cold start.
    val aiButtonSide by vm.aiButtonSide.collectAsStateWithLifecycle()
    val homeShortcuts by vm.homeShortcuts.collectAsStateWithLifecycle()
    val hapticsEnabled by vm.haptics.collectAsStateWithLifecycle()
    val dailyChannels by vm.dailyChannels.collectAsStateWithLifecycle()
    var dailyChannelSheetOpen by rememberSaveable { mutableStateOf(false) }
    val glassMode=design==CampusDesignTheme.LIQUID_GLASS
    val qqState by vm.qqAccount.state.collectAsStateWithLifecycle()
    val cosmetics by vm.qqAccount.cosmetics.collectAsStateWithLifecycle()
    LaunchedEffect(qqState.ready, qqState.profile?.accountUid) {
        if (qqState.ready && qqState.profile != null) {
            vm.qqAccount.refreshCosmetics()
        }
    }
    val avatarCacheContext = LocalContext.current.applicationContext
    LaunchedEffect(qqState.ready, qqState.profile == null) {
        if (qqState.ready && qqState.profile == null) {
            AvatarLocalCache.clear(avatarCacheContext)
        }
    }
    val onboardingSeen by vm.accountOnboardingSeen.collectAsStateWithLifecycle()
    val cloudMeta by vm.cloud.state.collectAsStateWithLifecycle()
    var onboardingDismissed by rememberSaveable { mutableStateOf(false) }
    var onboardingQqSuccessHold by remember { mutableStateOf(false) }
    val hasReturningIdentity = qqState.profile != null || business.identity != null || CampusSchools.isSelected(business.school.id)
    LaunchedEffect(business.ready, onboardingSeen, hasReturningIdentity, onboardingQqSuccessHold) {
        if (business.ready && !onboardingQqSuccessHold && !onboardingDismissed && onboardingSeen == false && hasReturningIdentity) {
            vm.markAccountOnboardingSeen()
        }
    }
    val showOnboarding = !onboardingDismissed && business.ready && qqState.ready &&
        ((onboardingSeen == false && !hasReturningIdentity) || onboardingQqSuccessHold)
    var authOverlayOpen by rememberSaveable { mutableStateOf(false) }
    var authOverlayAuthenticatedExit by remember { mutableStateOf(false) }
    val message by vm.message.collectAsStateWithLifecycle()
    var activeTab by rememberSaveable { mutableStateOf("home") }
    val homeNav=rememberCampusRouteStack("home")
    val scheduleNav=rememberCampusRouteStack("schedule")
    val moreNav=rememberCampusRouteStack("services")
    val myNav=rememberCampusRouteStack("my")
    val nav=when(activeTab) { "schedule"->scheduleNav; "services"->moreNav; "my"->myNav; else->homeNav }
    val route=nav.page.route
    val mainChrome=CampusNavigationPolicy.showsMainChrome(activeTab,route)
    var dailyVisit by rememberSaveable { mutableIntStateOf(0) }
    val dailyNavigation = key(dailyVisit, business.school.id) { rememberDailyNavigation(dailyChannels) }
    val dailyPager = dailyNavigation.pager
    val activity=LocalActivity.current
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var drawerOpen by rememberSaveable { mutableStateOf(false) }
    var returnToDrawerOnExit by rememberSaveable { mutableStateOf(false) }
    var drawerProgress by remember { mutableFloatStateOf(if(drawerOpen) 1f else 0f) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var settingsTarget by rememberSaveable { mutableStateOf("") }
    var settingsStack by rememberSaveable { mutableStateOf(PersonalManagementNavigation.initialStack(settingsTarget).toList()) }
    var scannerOpen by rememberSaveable { mutableStateOf(false) }
    var downloadsOpen by rememberSaveable { mutableStateOf(false) }
    var aiOpen by rememberSaveable { mutableStateOf(false) }
    var settingsHeader by remember { mutableStateOf<SettingsHeaderBinding?>(null) }
    var scannerCameraVisible by remember { mutableStateOf(false) }
    val scene=CampusMotionScene(activeTab,nav.page,settingsStack.toList().takeIf { settingsOpen },scannerOpen)
    val motion=remember { CampusMotionController(scene) }
    LaunchedEffect(scene) { motion.moveTo(scene) }
    val settingsShowing=motion.from.settings!=null || motion.to.settings!=null
    val scannerShowing=motion.from.scanner || motion.to.scanner
    var drawerAnimation by remember { mutableStateOf<Job?>(null) }
    var drawerHapticFired by remember { mutableStateOf(false) }
    val drawerToast = remember { CampusToastController() }
    fun settleDrawer(open:Boolean, onSettled: (() -> Unit)? = null) {
        if(!open && !drawerOpen && drawerProgress==0f) { onSettled?.invoke(); return }
        drawerAnimation?.cancel()
        val wasFullyOpen = drawerProgress >= 0.99f
        drawerOpen=open
        if(open) {
            focusManager.clearFocus()
            keyboard?.hide()
            drawerToast.dismissPage()
        } else {
            drawerHapticFired = false
        }
        val duration = if(open) PushDrawerMotion.expandDurationMs else PushDrawerMotion.collapseDurationMs
        drawerAnimation=scope.launch {
            animate(
                initialValue=drawerProgress,
                targetValue=if(open) 1f else 0f,
                animationSpec=tween(duration,easing=FastOutSlowInEasing)
            ) { value,_ ->
                drawerProgress=value.coerceIn(0f,1f)
            }
            drawerProgress=if(open) 1f else 0f
            if(open && !wasFullyOpen && !drawerHapticFired) {
                drawerHapticFired = true
                if(hapticsEnabled) {
                    runCatching {
                        activity?.window?.decorView?.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                    }
                }
            }
            onSettled?.invoke()
        }
    }
    val toast = drawerToast
    val currentToast by toast.current.collectAsStateWithLifecycle()
    val pageName = when {
        showOnboarding -> "onboarding"
        authOverlayOpen -> "auth"
        drawerOpen -> "drawer"
        aiOpen -> "ai"
        downloadsOpen -> "downloads"
        scannerOpen -> "scanner"
        settingsOpen -> "settings:${settingsStack.lastOrNull().orEmpty()}"
        activeTab == "schedule" && route == "schedule" ->
            "daily:${dailyChannels.getOrNull(dailyPager.currentPage)}"
        else -> "tab:$activeTab:$route"
    }
    var backgroundVisit by remember { mutableIntStateOf(0) }
    val activePageKey = remember(pageName, business.scopeKey, backgroundVisit) { java.util.UUID.randomUUID().toString() }
    SideEffect {
        toast.currentPageKey = activePageKey
        vm.messagePage = activePageKey
    }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                backgroundVisit++
                toast.dismissPage()
                vm.messagePage = ""
            } else if (event == androidx.lifecycle.Lifecycle.Event.ON_START) {
                vm.messagePage = toast.currentPageKey
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(business.ready,business.scopeKey,business.mobile.connected,business.mobile.busy,campus,activePageKey) {
        if(business.ready && business.provider.supportsMobileAcademic && business.identity!=null &&
            !settingsOpen && !scannerOpen && !downloadsOpen && !aiOpen && route == "rooms") {
            vm.schools.academicFor(business.school.id)?.ensureCampus(campus)
        }
    }
    var confirmClearDownloads by remember { mutableStateOf(false) }
    fun open(url:String) { runCatching { CustomTabsIntent.Builder().build().launchUrl(context,Uri.parse(url)) }.recoverCatching { context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url))) }.onFailure { toast.show("无法打开外部链接", isError = true) } }
    // Keep the underlying stack and all pager/scroll positions while viewing a lesson.
    val canViewCourse=CampusBusinessPolicy.gate(business,"schedule")==AccessGate.OPEN
    var sheetCourseId by remember(business.scopeKey,canViewCourse) { mutableStateOf<String?>(null) }
    val focused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    val modal = dailyChannelSheetOpen || sheetCourseId != null || confirmClearDownloads
    LaunchedEffect(focused, modal, currentToast?.id) {
        if ((!focused && owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) || modal) toast.dismissPage()
    }
    fun go(key:String) {
        if(key.startsWith("course/")) {
            val id=Uri.decode(key.removePrefix("course/"))
            if(canViewCourse && id.isNotBlank()) {
                focusManager.clearFocus(force=true)
                keyboard?.hide()
                settleDrawer(false)
                sheetCourseId=id
            } else go("schedule")
            return
        }
        if(!business.ready && key.startsWith("my/")) {
            toast.show("正在恢复学校状态，请稍后")
            return
        }
        if(key=="scanner") {
            settleDrawer(false)
            focusManager.clearFocus(force=true)
            keyboard?.hide()
            scannerOpen=true
            return
        }
        if(key=="downloads") {
            settleDrawer(false)
            focusManager.clearFocus(force=true)
            keyboard?.hide()
            downloadsOpen=true
            return
        }
        val managementSection=PersonalManagementNavigation.section(key,school.id)
        if(managementSection!=null) {
            if((managementSection=="账户与安全" || managementSection=="账户") && qqState.profile==null) {
                settleDrawer(false)
                focusManager.clearFocus()
                keyboard?.hide()
                authOverlayOpen=true
                return
            }
            settleDrawer(false)
            settingsTarget=managementSection
            settingsStack=PersonalManagementNavigation.initialStack(managementSection).toList()
            focusManager.clearFocus()
            keyboard?.hide()
            settingsOpen=true
            return
        }
        val external=BusinessNavigation.external(key, business.provider)
        if(external!=null) {
            if(CampusBusinessPolicy.gate(business,key)==AccessGate.OPEN) {
                if (key == "official_cloud") {
                    if (!openInBrowser(context, external)) toast.show("无法打开手机浏览器", isError = true)
                } else open(external)
            }
            else toast.show("当前学校不支持该服务", isError = true)
        } else {
            val dailyIdx = dailyChannels.indexOfFirst { it.route == key }
            if (dailyIdx >= 0 && !key.startsWith("school_web/")) {
                focusManager.clearFocus(force = true)
                keyboard?.hide()
                scheduleNav.reset("schedule")
                activeTab = "schedule"
                dailyNavigation.select(dailyIdx)
                settleDrawer(false)
                return
            }
            val target=when {
                key == "notices" && business.identity!=null && "school_web/notices" in business.provider.webRoutes -> "school_web/notices"
                key.startsWith("school_web/ucloud") && "school_web/ucloud" in business.provider.webRoutes -> key
                else -> CampusNavigationPolicy.detailRoute(key)
            }
            if(CampusNavigationPolicy.shouldPush(route,target)) {
                focusManager.clearFocus(force=true)
                keyboard?.hide()
                nav.navigate(target)
            }
        }
        settleDrawer(false)
    }
    val goLatest by rememberUpdatedState<(String)->Unit>({ go(it) })
    fun switchTab(key:String) {
        if(key==activeTab) return
        focusManager.clearFocus(force=true)
        keyboard?.hide()
        if(key=="schedule") {
            scheduleNav.reset("schedule")
            dailyNavigation.returnToFirst()
        }
        activeTab=key
    }
    fun exitSettings() {
        focusManager.clearFocus()
        keyboard?.hide()
        settingsOpen=false
        if(returnToDrawerOnExit) {
            returnToDrawerOnExit=false
            settleDrawer(true)
        }
    }
    var scopeGeneration by remember { mutableIntStateOf(0) }
    fun resetBusinessStacks() {
        homeNav.reset("home")
        scheduleNav.reset("schedule")
        moreNav.reset("services")
        myNav.reset("my")
        vm.pageScrollMemory.clear()
        scopeGeneration++
        dailyVisit++
    }
    fun returnHomeAfterSchoolRemoval() {
        returnToDrawerOnExit=false
        resetBusinessStacks()
        activeTab="home"
        settleDrawer(false)
        exitSettings()
    }
    var savedScopeSchool by rememberSaveable { mutableStateOf<String?>(null) }
    var savedScopeStudent by rememberSaveable { mutableStateOf<String?>(null) }
    var scopeInitialized by remember { mutableStateOf(false) }
    val previousScope: Pair<String,String?>? = savedScopeSchool?.let { it to savedScopeStudent }
    LaunchedEffect(business.ready,business.scopeKey) {
        if(!business.ready) return@LaunchedEffect
        val next=business.scopeKey
        val previous=savedScopeSchool?.let { it to savedScopeStudent }
        savedScopeSchool=next.first
        savedScopeStudent=next.second
        if(!scopeInitialized) {
            scopeInitialized=true
            // Only reset on a genuine scope mismatch or non-root restored stack; clean cold starts keep initial trees intact.
            val hasNonRoot = homeNav.previous!=null || scheduleNav.previous!=null || moreNav.previous!=null || myNav.previous!=null
            if(previous!=null && CampusNavigationPolicy.requiresReset(previous,next)) {
                resetBusinessStacks()
            } else if(previous==null && hasNonRoot) {
                resetBusinessStacks()
            }
            if(business.school.id=="none") activeTab="home"
        } else if(previous!=next) {
            if(previous!=null && CampusNavigationPolicy.requiresReset(previous,next)) resetBusinessStacks()
            else { vm.pageScrollMemory.clear();scopeGeneration++ }
            if(previous!=null && previous.first!="none" && business.school.id=="none") {
                activeTab="home"
                exitSettings()
            }
        }
    }
    val target by vm.reminders.target.collectAsStateWithLifecycle()
    LaunchedEffect(target,business.ready,previousScope) {
        val request=target ?: return@LaunchedEffect
        if(!business.ready || previousScope==null) return@LaunchedEffect
        sheetCourseId=null
        vm.reminders.target.value=null
        settingsOpen=false
        scannerOpen=false
        val destination=if(request.route.startsWith("course/")) {
            val id=Uri.decode(request.route.removePrefix("course/"))
            if(data.optJSONObject("academicSchedule")?.optJSONArray("courses").objects().any { it.text("id")==id })
                "course/"+Uri.encode(id) else "schedule"
        } else request.route
        goLatest(destination)
    }
    val downloadNotice by vm.downloads.notice.collectAsStateWithLifecycle()
    LaunchedEffect(business.ready, activePageKey) {
        if (business.ready && KeyStoreAesGcmVault.consumeVaultClearedNotice()) {
            toast.show("本地登录凭据已失效，请重新登录", isError = true)
        }
    }
    LaunchedEffect(message) {
        if (message != null) {
            val (origin, text) = message ?: return@LaunchedEffect
            val isErr = listOf("失败","错误","无效","无法","不能","异常").any { text.contains(it) }
            if (origin == activePageKey) toast.show(text, isError = isErr, pageKey = origin)
            vm.clearMessage()
        }
    }
    LaunchedEffect(downloadNotice?.id, downloadsOpen) {
        val notice = downloadNotice ?: return@LaunchedEffect
        vm.downloads.clearNotice(notice.id)
        val canView = notice.showViewAction && !downloadsOpen
        toast.show(
            pageKey = "",
            message = notice.message,
            isError = notice.isError,
            actionLabel = if (canView) "查看" else null,
            onAction = if (canView) ({
                focusManager.clearFocus(force=true)
                keyboard?.hide()
                downloadsOpen=true
            }) else null
        )
    }
    val downloadHandler = remember(vm, business.scopeKey, vm.downloads.sessionGeneration) { CampusDownloadHandler(vm.downloads) }
    CompositionLocalProvider(
        LocalCampusHaptics provides hapticsEnabled,
        LocalScrollMemory provides vm.pageScrollMemory,
        LocalCampusToast provides toast
    ) { CampusTheme(mode,design) {
        val menuProgress=drawerProgress
        val drawerVisible=drawerOpen || menuProgress>0f
        val settleLatest by rememberUpdatedState<(Boolean)->Unit>({ settleDrawer(it) })
        val tapFeedback=rememberCampusTapFeedback()
        val authOverlayShowing = !showOnboarding && authOverlayOpen
        val authOverlayAnim = remember { Animatable(if (authOverlayShowing) 1f else 0f) }
        var authOverlayBackAction by remember { mutableStateOf<(() -> Unit)?>(null) }
        LaunchedEffect(authOverlayShowing) {
            authOverlayAnim.animateTo(
                targetValue = if (authOverlayShowing) 1f else 0f,
                animationSpec = PageMotion.scalar()
            )
        }
        val authOverlayVisible by remember { derivedStateOf { authOverlayAnim.value > 0.001f } }
        val authOverlayActive = authOverlayShowing || authOverlayVisible
        val downloadsAnim = remember { Animatable(if (downloadsOpen) 1f else 0f) }
        LaunchedEffect(downloadsOpen) {
            downloadsAnim.animateTo(
                targetValue = if (downloadsOpen) 1f else 0f,
                animationSpec = PageMotion.scalar()
            )
        }
        val downloadsVisible by remember { derivedStateOf { downloadsAnim.value > 0.001f } }
        val downloadsActive = downloadsOpen || downloadsVisible
        val aiSheetFraction = remember { Animatable(if (aiOpen) cn.campora.app.feature.ai.AiDrawerMath.HALF_FRACTION else 0f) }
        val aiConversation by vm.aiAssistant.conversation.collectAsStateWithLifecycle()
        val aiImeVisible = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
        LaunchedEffect(aiOpen) {
            if (aiOpen) {
                val target = if (aiConversation.messages.isNotEmpty()) {
                    cn.campora.app.feature.ai.AiDrawerMath.EXPANDED_FRACTION
                } else {
                    cn.campora.app.feature.ai.AiDrawerMath.HALF_FRACTION
                }
                aiSheetFraction.animateTo(targetValue = target, animationSpec = PageMotion.scalar())
            } else {
                aiSheetFraction.animateTo(targetValue = 0f, animationSpec = PageMotion.scalar())
            }
        }
        LaunchedEffect(aiOpen, aiImeVisible, aiConversation.messages.isNotEmpty()) {
            if (aiOpen && (aiImeVisible || aiConversation.messages.isNotEmpty()) &&
                aiSheetFraction.value < cn.campora.app.feature.ai.AiDrawerMath.EXPANDED_FRACTION - 0.01f
            ) {
                aiSheetFraction.animateTo(
                    targetValue = cn.campora.app.feature.ai.AiDrawerMath.EXPANDED_FRACTION,
                    animationSpec = PageMotion.scalar()
                )
            }
        }
        val aiMorph by remember {
            derivedStateOf {
                (aiSheetFraction.value / cn.campora.app.feature.ai.AiDrawerMath.HALF_FRACTION).coerceIn(0f, 1f)
            }
        }
        val aiVisible by remember { derivedStateOf { aiSheetFraction.value > 0.005f } }
        val aiActive = aiOpen || aiVisible
        var onboardingStepName by rememberSaveable { mutableStateOf(AuthFlowStep.WELCOME.name) }
        val onboardingStep = runCatching { AuthFlowStep.valueOf(onboardingStepName) }.getOrDefault(AuthFlowStep.WELCOME)
        fun setOnboardingStep(next: AuthFlowStep) { onboardingStepName = next.name }
        var onboardingBackAction by remember { mutableStateOf<(() -> Unit)?>(null) }
        var onboardingFormProgress by remember { mutableFloatStateOf(0f) }
        var onboardingExitFromWelcome by remember { mutableStateOf(true) }
        SideEffect {
            if (showOnboarding) onboardingExitFromWelcome = (onboardingStep == AuthFlowStep.WELCOME)
        }
        val onboardingAnim = remember { Animatable(if (showOnboarding) 1f else 0f) }
        LaunchedEffect(showOnboarding) {
            if (showOnboarding) {
                onboardingAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(220, easing = FastOutSlowInEasing)
                )
            } else if (onboardingAnim.value > 0.001f) {
                val fromWelcome = (onboardingStep == AuthFlowStep.WELCOME)
                onboardingExitFromWelcome = fromWelcome
                onboardingAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = if (fromWelcome) {
                        tween(PageMotion.scannerDurationMs, easing = FastOutSlowInEasing)
                    } else {
                        PageMotion.scalar()
                    }
                )
                setOnboardingStep(AuthFlowStep.WELCOME)
                onboardingFormProgress = 0f
            } else {
                setOnboardingStep(AuthFlowStep.WELCOME)
                onboardingFormProgress = 0f
            }
        }
        val onboardingVisible by remember { derivedStateOf { onboardingAnim.value > 0.001f } }
        val onboardingActive = showOnboarding || onboardingVisible
        val onboardingFormExitProgress = if (!showOnboarding && !onboardingExitFromWelcome && onboardingActive) {
            onboardingAnim.value.coerceIn(0f, 1f)
        } else 0f
        val headerAlpha = when {
            showOnboarding -> PageMotion.incomingAlpha(onboardingFormProgress.coerceIn(0f, 1f))
            onboardingActive && onboardingExitFromWelcome -> (1f - onboardingAnim.value).coerceIn(0f, 1f)
            else -> 1f
        }
        val headerMorphBack = when {
            showOnboarding -> 1f
            onboardingActive && !onboardingExitFromWelcome -> onboardingAnim.value.coerceIn(0f, 1f)
            else -> 0f
        }
        val onboardingHeaderVisible = headerAlpha > 0.001f
        val overlayExiting = (downloadsActive && !downloadsOpen) || (aiActive && !aiOpen) ||
            (authOverlayActive && !authOverlayShowing) || (onboardingActive && !showOnboarding)
        var mainCommitBack by remember { mutableStateOf<(() -> Unit)?>(null) }
        val rawInboxState by vm.qqAccount.inbox.collectAsStateWithLifecycle()
        val activeAccountKey = qqState.profile?.accountUid?.takeIf { it.isNotBlank() }
            ?: qqState.cloudUserId?.takeIf { it > 0L }?.toString()
        val scopedCosmetics = cosmetics.forAccount(activeAccountKey)
        val inboxState = rawInboxState.forAccount(activeAccountKey)
        LaunchedEffect(activeAccountKey, qqState.cloudSynced) {
            if (qqState.profile != null) vm.qqAccount.refreshInbox()
        }
        val noticeSeenPrefs = remember(context) {
            context.getSharedPreferences("campora_notices_seen", android.content.Context.MODE_PRIVATE)
        }
        val hasUnreadNotices = remember(cloudMeta.visibleNotices, drawerVisible, settingsOpen) {
            val seen = noticeSeenPrefs.getStringSet("seen_ids", emptySet()).orEmpty()
            cloudMeta.visibleNotices.any { it.id !in seen }
        }
        val hasUnreadInbox = qqState.profile != null && inboxState.hasReminder
        val outerBackdropColor = CampusPalette.background(LocalCampusDark.current)
        val aiPetGaze = remember { AiPetGazeState() }
        val mainTabGazeActive = mainChrome && !aiOpen && !drawerOpen && !settingsOpen && !scannerOpen && !downloadsOpen && !authOverlayShowing && !showOnboarding
        LaunchedEffect(mainTabGazeActive) {
            if (!mainTabGazeActive) aiPetGaze.reset()
        }
        var rootCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
        CompositionLocalProvider(LocalAiPetGaze provides aiPetGaze) {
        Box(
            Modifier
                .fillMaxSize()
                .clipToBounds()
                .background(outerBackdropColor)
                .onGloballyPositioned { rootCoords = it }
                .pointerInput(mainTabGazeActive) {
                    if (!mainTabGazeActive) return@pointerInput
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            val active = event.changes.firstOrNull { it.pressed }
                            if (active != null) {
                                val coords = rootCoords
                                val rootPos = if (coords != null && coords.isAttached) {
                                    coords.localToRoot(active.position)
                                } else {
                                    active.position
                                }
                                aiPetGaze.onPointerPosition(rootPos)
                            } else if (aiPetGaze.isPointerActive) {
                                aiPetGaze.onPointerReleased()
                            }
                        }
                    }
                }
        ) {
            Box(Modifier.fillMaxSize().graphicsLayer {
                translationX=size.width*motion.planeOffset(CampusPagePlane.Main)
            }.then(
                // While visible, allow dragging horizontally anywhere (drawer or exposed main page)
                // to adjust or close the drawer without swallowing taps on drawer controls.
                if(drawerVisible) Modifier.pointerInput(Unit) {
                    val velocityTracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                    detectHorizontalDragGestures(
                        onDragStart = {
                            drawerAnimation?.cancel()
                            velocityTracker.resetTracking()
                        },
                        onDragCancel = {
                            val vx = velocityTracker.calculateVelocity().x
                            settleLatest(PushDrawerMotion.shouldOpen(drawerProgress, vx))
                        },
                        onDragEnd = {
                            val vx = velocityTracker.calculateVelocity().x
                            settleLatest(PushDrawerMotion.shouldOpen(drawerProgress, vx))
                        },
                        onHorizontalDrag = { change, delta ->
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            drawerProgress = PushDrawerMotion.drag(drawerProgress, delta, size.width.toFloat())
                        }
                    )
                } else Modifier
            )) {
            // Parallax push drawer panel: moves -20% -> 0 while staying razor-sharp (no blur/scrim).
            if(drawerVisible) {
                val drawerDark = LocalCampusDark.current
                val drawerCorner = PushDrawerMotion.mainCornerDpFor(menuProgress)
                PushDrawerPanel(
                    profile = qqState.profile,
                    business = business,
                    dark = drawerDark,
                    themeMode = mode,
                    hasUnreadNotices = hasUnreadNotices,
                    hasUnreadInbox = hasUnreadInbox,
                    onOpenProfile = {
                        settleDrawer(false) {
                            if (qqState.profile != null) {
                                returnToDrawerOnExit = true
                                goLatest("my/profile")
                            } else {
                                authOverlayOpen = true
                            }
                        }
                    },
                    onOpenNotices = { settleDrawer(false) { returnToDrawerOnExit = true; goLatest("drawer/notices") } },
                    onOpenInbox = { settleDrawer(false) { returnToDrawerOnExit = true; goLatest("drawer/inbox") } },
                    onOpenPersonalization = { settleDrawer(false) { returnToDrawerOnExit = true; goLatest("settings/personalization") } },
                    onOpenHelpFeedback = { settleDrawer(false) { returnToDrawerOnExit = true; goLatest("settings/about") } },
                    onOpenSettings = { settleDrawer(false) { returnToDrawerOnExit = true; goLatest("settings") } },
                    onToggleTheme = { vm.theme(if (drawerDark) "light" else "dark") },
                    onResetThemeSystem = {
                        vm.theme("system")
                        toast.show("已恢复跟随系统主题")
                    },
                    activeRing = scopedCosmetics.activeRing,
                    nameplateSlot = scopedCosmetics.activeNameplate?.let { plate ->
                        { cn.campora.app.feature.account.NameplateChip(plate, dark = drawerDark) }
                    },
                    modifier = Modifier
                        .fillMaxWidth(PushDrawerMotion.fraction)
                        .graphicsLayer {
                            translationX = size.width * PushDrawerMotion.drawerOffsetFraction(menuProgress)
                        }
                )
            }
            val mainCornerDp = PushDrawerMotion.mainCornerDpFor(menuProgress)
            val mainBlurDp = PushDrawerMotion.blurRadiusDpFor(menuProgress)
            Box(Modifier.fillMaxSize().graphicsLayer {
                translationX = size.width * PushDrawerMotion.mainOffsetFraction(menuProgress)
                val s = PushDrawerMotion.mainScaleFor(menuProgress)
                scaleX = s
                scaleY = s
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                if (mainCornerDp > 0.1f) {
                    val r = mainCornerDp.dp
                    shape = RoundedCornerShape(topStart = r, bottomStart = r)
                    clip = true
                } else {
                    clip = false
                }
                if (mainBlurDp > 0.25f && android.os.Build.VERSION.SDK_INT >= 31) {
                    val px = mainBlurDp.dp.toPx()
                    renderEffect = android.graphics.RenderEffect.createBlurEffect(px, px, android.graphics.Shader.TileMode.CLAMP)
                        .asComposeRenderEffect()
                } else {
                    renderEffect = null
                }
            }.then(if(drawerVisible) Modifier.clearAndSetSemantics { } else Modifier)) {
            Scaffold(
                modifier=Modifier.fillMaxSize(),
                containerColor=MaterialTheme.colorScheme.background,
                contentWindowInsets=WindowInsets(0,0,0,0),
                content={ innerPadding ->
                    val statusTop=WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
                    val topGuard=statusTop+MainChromeMetrics.topSolidExtraDp.dp
                    val navBottom=WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
                    val bottomShowing=motion.from.bottom || motion.to.bottom
                    val classicRoot=bottomShowing && !glassMode
                    val bottomBlur=navBottom+MainChromeMetrics.classicBottomBlurDp.dp
                    val bottomGuard=navBottom+MainChromeMetrics.classicBottomSolidDp.dp
                    CampusPageLayers(Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding),glassNavigation=glassMode,sampled={
                // Lazy-mount main tabs on first visit; newly mounted non-home tabs play a light 200ms fade + 10dp slide-up.
                val mountedTabs = remember { mutableStateListOf(activeTab) }
                LaunchedEffect(activeTab) {
                    if (activeTab !in mountedTabs) mountedTabs.add(activeTab)
                }
                val tabs=listOf("home" to homeNav,"schedule" to scheduleNav,"services" to moreNav,"my" to myNav)
                val visibleTabs=tabs.filter { (tab,_) -> tab in mountedTabs || tab==activeTab }
                Layout(
                    modifier=Modifier.fillMaxSize().imePadding()
                        .graphicsLayer {
                        val fadeDriver=maxOf(authOverlayAnim.value,downloadsAnim.value,onboardingFormExitProgress)
                        val overlayFade=if(authOverlayActive || downloadsActive || onboardingFormExitProgress>0.001f) PageMotion.outgoingAlpha(fadeDriver) else 1f
                        alpha=motion.planeAlpha(CampusPagePlane.Main)*overlayFade
                    }.background(MaterialTheme.colorScheme.background),
                    content={
                        visibleTabs.forEach { (tab,controller) ->
                            key(tab,scopeGeneration) {
                                val firstMountAnim = remember(tab) {
                                    Animatable(if (tab == "home") 1f else 0f)
                                }
                                LaunchedEffect(tab) {
                                    if (firstMountAnim.value < 1f) {
                                        firstMountAnim.animateTo(1f, tween(200, easing = FastOutSlowInEasing))
                                    }
                                }
                                val frame:PageFrame={ destination,body ->
                                    if(destination.startsWith("school_web/")) {
                                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { body() }
                                    } else {
                                    val root=CampusNavigationPolicy.showsMainChrome(tab,destination)
                                    val daily=root && tab=="schedule"
                                    val headerHeight=if(daily) dailyFloatingHeaderHeight() else 78.dp
                                    val topSpace=maxOf(statusTop+headerHeight,MainChromeMetrics.topBlurDp.dp)
                                    Box(Modifier.fillMaxSize()) {
                                        Box(Modifier.fillMaxSize()
                                            .spatialBlur(1f,top=true,bottomEnabled=root && !glassMode,
                                            bottomHeight=bottomBlur,bottomSolid=bottomGuard,topHeight=topSpace)
                                            .background(MaterialTheme.colorScheme.background)) {
                                            CompositionLocalProvider(LocalPageTop provides topSpace,
                                                LocalPageBottom provides (navBottom+if(root) 98.dp else 16.dp)) { body() }
                                        }
                                        Box(Modifier.fillMaxWidth().height(topGuard).blockChromeTouches())
                                        CampusPageHeaderBackdrop(headerHeight) {
                                            if(root && tab=="home" && tab==activeTab) {
                                                HomeFloatingHeaderTitle(data,business)
                                            }
                                            if(daily && tab==activeTab && dailyChannels.isNotEmpty()) {
                                                DailyTabStrip(
                                                    channels=dailyChannels,
                                                    selected=dailyPager.currentPage,
                                                    settled=dailyPager.settledPage,
                                                    onSelect=dailyNavigation::select,
                                                    position={ dailyNavigation.position },
                                                    onLongPressManage={ dailyChannelSheetOpen=true }
                                                )
                                            }
                                            if(!root && tab==activeTab) {
                                                val detailTitle = when {
                                                    destination == "schedule/detail" -> "课程表"
                                                    destination == "services/detail" -> "校园服务"
                                                    else -> BusinessNavigation.titles[destination].orEmpty()
                                                }
                                                if(detailTitle.isNotBlank()) {
                                                    Box(Modifier.fillMaxWidth().height(CampusHeaderButtonSize)) {
                                                        Text(
                                                            text = detailTitle,
                                                            style = CampusTypography.topBarTitle,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 1,
                                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                                            modifier = Modifier
                                                                .align(Alignment.Center)
                                                                .padding(horizontal = 72.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    }
                                }
                                CompositionLocalProvider(LocalScrollScope provides "$tab/$scopeGeneration",LocalPageFrame provides frame) {
                                    Box(Modifier.fillMaxSize().graphicsLayer {
                                        val m = firstMountAnim.value.coerceIn(0f, 1f)
                                        alpha = m
                                        translationY = (1f - m) * 10.dp.toPx()
                                    }) {
                                    CampusRouteHost(tab,controller,motion) {
                    campusPage("home") {
                        CampusHome(
                            data = data,
                            reference = reference,
                            context = business,
                            go = { goLatest(it) },
                            cloudNotices = cloudMeta.visibleNotices,
                            homeShortcuts = homeShortcuts,
                            onDismissNotice = vm.cloud::dismissNotice,
                            onRefreshNotices = vm.cloud::refreshNoticesIfStale
                        )
                    }
                    campusPage("schedule") {
                        key(dailyVisit) {
                            Box(Modifier.fillMaxSize().graphicsLayer { alpha = dailyNavigation.alpha }) {
                                if (dailyChannels.isEmpty()) {
                                    EmptyDailyPage(business, goLatest)
                                } else DailyPager(dailyPager, dailyChannels) { dailyRoute ->
                                    AcademicDestination(dailyRoute, business, data, reference,
                                        vm.schools, ::open, goLatest, downloadHandler.attachmentDownloadHandler)
                                }
                            }
                        }
                    }
                    listOf("schedule/detail", "grades", "exams", "assignments", "rooms", "map", "bus").forEach { dailyRoute ->
                        campusPage(dailyRoute) {
                            AcademicDestination(dailyRoute, business, data, reference,
                                vm.schools, ::open, goLatest, downloadHandler.attachmentDownloadHandler)
                        }
                    }
                    val registeredWebRoutes = buildSet {
                        addAll(business.provider.webRoutes.keys)
                        if ("school_web/ucloud" in business.provider.webRoutes) {
                            controller.routes.filter { it.startsWith("school_web/ucloud/") }.forEach(::add)
                            motion.from.page.route.takeIf { it.startsWith("school_web/ucloud/") }?.let(::add)
                            motion.to.page.route.takeIf { it.startsWith("school_web/ucloud/") }?.let(::add)
                        }
                    }
                    registeredWebRoutes.forEach { webRoute ->
                        campusPage(webRoute) {
                            val gateRoute = if (webRoute.startsWith("school_web/ucloud/")) "school_web/ucloud" else webRoute
                            GatedBusiness(business,gateRoute,{goLatest(it)}) {
                                business.provider.pages?.WebPage(
                                    webRoute, schoolSsoCookies, vm.schools, ::open,
                                    downloadHandler::webDownloadHandler
                                ) { nav.popBackStack() }
                            }
                        }
                    }

                    campusPage("services") { FunctionsHubPage(business) { goLatest(it) } }
                    campusPage("services/detail") { MorePage(business, homeShortcuts, vm::setHomeShortcuts) { goLatest(it) } }
                    campusPage("news") {
                        val pendingImport by vm.pendingShareImport.collectAsStateWithLifecycle()
                        cn.campora.app.feature.ai.CampusNewsPage(
                            schoolId = business.school.id,
                            newsRepo = vm.campusNews,
                            assistant = vm.aiAssistant,
                            onOpenExternal = ::open,
                            pendingImportText = pendingImport,
                            onConsumePendingImport = vm::consumePendingShareImport
                        )
                    }
                    campusPage("my") { MyPage(qqState.profile,business,{ goLatest(it) },scopedCosmetics) }
                    campusPage("notices") { GatedBusiness(business,"notices",{goLatest(it)}) { Notices(reference,::open,{goLatest(it)},"school_web/notices" in business.provider.webRoutes && business.identity!=null) } }
                    BusinessNavigation.groups.forEach { group ->
                        campusPage(group.route) {
                            GatedBusiness(business,group.route,{goLatest(it)}) {
                                val available=CampusBusinessPolicy.visibleGroups(business).firstOrNull { it.route==group.route }
                                if(available!=null) BusinessCategory(available,{goLatest(it)})
                            }
                        }
                    }
                                    }
                                    }
                                }
                            }
                        }
                    }
                ) { measurables,constraints ->
                    val pages=measurables.map { it.measure(constraints) }
                    val selected=visibleTabs.indexOfFirst { it.first==activeTab }.coerceAtLeast(0)
                    layout(constraints.maxWidth,constraints.maxHeight) {
                        pages[selected].placeRelative(0,0)
                    }
                }
                    },overlay={
                    if(classicRoot && !motion.busy) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .imePadding().height(bottomGuard).blockChromeTouches())
                    if(bottomShowing) {
                        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().graphicsLayer {
                            val fadeDriver=maxOf(authOverlayAnim.value,downloadsAnim.value,onboardingFormExitProgress)
                            val overlayFade=if(authOverlayActive || downloadsActive || onboardingFormExitProgress>0.001f) PageMotion.outgoingAlpha(fadeDriver) else 1f
                            val aiNavFade = if (aiActive) (1f - (aiMorph / 0.48f).coerceIn(0f, 1f)) else 1f
                            alpha=motion.contentVisibility { it.bottom }*overlayFade*aiNavFade
                            val aiScale = 1f - 0.06f * aiMorph
                            scaleX = aiScale
                            scaleY = aiScale
                            translationY = aiMorph * 10.dp.toPx()
                            translationX=-size.width*motion.planeOffset(CampusPagePlane.Main)
                        }.then(if(motion.busy || aiActive) Modifier.clearAndSetSemantics { } else Modifier)) {
                            CampusBottomNav(
                                route = activeTab,
                                style = design,
                                aiButtonSide = aiButtonSide,
                                compact = false,
                                onExpand = {},
                                onOpenAi = {
                                    focusManager.clearFocus(force=true)
                                    keyboard?.hide()
                                    aiOpen = true
                                }
                            ) { key ->
                                if(key!=activeTab) switchTab(key)
                                else if(key=="schedule") {
                                    scheduleNav.reset("schedule")
                                    dailyNavigation.returnToFirst()
                                } else {
                                    nav.reset(key)
                                }
                            }
                        }
                    }
                    })
                })
                // Scrim lives inside the translated/scaled main page box so it blocks all touches
                // and semantics on the exposed main page without covering PushDrawerPanel.
                if(drawerVisible) Box(
                    Modifier.fillMaxSize()
                        .background(Color.Black.copy(alpha=PushDrawerMotion.scrimAlpha(menuProgress)))
                        .pointerInput(drawerOpen) {
                            detectTapGestures {
                                tapFeedback()
                                settleLatest(false)
                            }
                        }
                        .clearAndSetSemantics {
                            contentDescription="侧栏已打开"
                            onClick(label="关闭侧栏") { settleLatest(false);true }
                        }
                )
            }
            }
            fun commitBack() {
                when {
                    aiOpen -> aiOpen=false
                    downloadsOpen -> downloadsOpen=false
                    scannerOpen -> scannerOpen=false
                    settingsOpen -> settingsHeader?.back?.invoke() ?: exitSettings()
                    nav.previous!=null -> nav.popBackStack()
                    else -> CampusNavigationPolicy.backTab(activeTab)?.let { switchTab(it) } ?: activity?.moveTaskToBack(true)
                }
            }
            // Single ordered BackHandler: eliminates drawerVisible && scannerOpen dead zone and double-Back during transitions.
            BackHandler(enabled=true) {
                when {
                    motion.busy || motion.settled != scene -> Unit
                    drawerVisible && !scannerOpen && !settingsOpen && !aiOpen && !downloadsOpen -> settleDrawer(false)
                    else -> commitBack()
                }
            }
            if(settingsShowing) {
                Box(Modifier.fillMaxSize().graphicsLayer {
                    val fadeDriver=maxOf(authOverlayAnim.value,downloadsAnim.value)
                    val overlayFade=if(authOverlayActive || downloadsActive) PageMotion.outgoingAlpha(fadeDriver) else 1f
                    alpha=motion.planeAlpha(CampusPagePlane.Settings)*overlayFade
                    translationX=size.width*motion.planeOffset(CampusPagePlane.Settings)
                }.background(MaterialTheme.colorScheme.background).pointerInput(Unit) {
                    awaitPointerEventScope { while(true) { awaitPointerEvent() } }
                }) {
                    NativeSettings(mode,campus,hapticsEnabled,vm,
                        ::open,::exitSettings,
                        active=settingsOpen && !scannerOpen,initialSection=settingsTarget,
                        sectionStack=settingsStack,onSectionStackChange={settingsStack=it.toList()},motion=motion,
                        onSchoolRemoved=::returnHomeAfterSchoolRemoval,onHeaderBinding={settingsHeader=it},
                        onOpenAuthFlow={authOverlayOpen=true},
                        onAccountLoggedOut={activeTab="my";exitSettings()})
                }
            }
            if(scannerShowing) {
                Box(Modifier.fillMaxSize().graphicsLayer {
                    alpha=motion.planeAlpha(CampusPagePlane.Scanner)
                    translationX=size.width*motion.planeOffset(CampusPagePlane.Scanner)
                }) {
                    CampusScanner(active=scannerOpen,onBack={scannerOpen=false},onOpen=::open,
                        onHeaderCameraVisible={scannerCameraVisible=it})
                }
            }
            if(authOverlayActive) {
                LaunchedEffect(authOverlayOpen, authOverlayActive) {
                    if (authOverlayOpen) authOverlayAuthenticatedExit = false
                }
                Box(
                    Modifier.fillMaxSize()
                        .graphicsLayer {
                            val p = authOverlayAnim.value.coerceIn(0f, 1f)
                            val dir = if (authOverlayAuthenticatedExit && !authOverlayOpen) -1f else 1f
                            translationX = dir * size.width * PageMotion.distance * (1f - p)
                            alpha = PageMotion.incomingAlpha(p)
                        }
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    Box(Modifier.fillMaxSize().blockChromeTouches())
                    CampusAccountOnboardingScreen(
                        repo=vm.qqAccount,
                        open=::open,
                        startAtWelcome=false,
                        showTopBackButton=false,
                        active=authOverlayShowing,
                        onRegisterBackHandler={ authOverlayBackAction = it },
                        onSkip={ authOverlayAuthenticatedExit = false; authOverlayOpen=false },
                        onAuthenticated={ authOverlayAuthenticatedExit = true; authOverlayOpen=false }
                    )
                }
            }
            // Block touches while the page transition is in flight.
            SideEffect { mainCommitBack = ::commitBack }
            if(motion.busy || motion.settled!=scene) Box(Modifier.fillMaxSize().blockChromeTouches().clearAndSetSemantics { })
        }
        sheetCourseId?.let { id ->
            key(id) { CourseSheet(data,id,onDismiss={ sheetCourseId=null }) }
        }
        if(dailyChannelSheetOpen && dailyChannels.isNotEmpty()) {
            DailyChannelSheet(business.provider.channels,dailyChannels,vm::setDailyChannels) { dailyChannelSheetOpen=false }
        }
        if(onboardingActive) {
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer {
                        val p = onboardingAnim.value.coerceIn(0f, 1f)
                        if (!showOnboarding && !onboardingExitFromWelcome) {
                            translationX = -size.width * PageMotion.distance * (1f - p)
                            alpha = PageMotion.incomingAlpha(p)
                        } else {
                            translationX = 0f
                            alpha = p
                        }
                    }
            ) {
                Box(Modifier.fillMaxSize().blockChromeTouches())
                CampusAccountOnboardingScreen(
                    repo=vm.qqAccount,
                    open=::open,
                    startAtWelcome=true,
                    showTopBackButton=false,
                    active=showOnboarding,
                    onRegisterBackHandler={ onboardingBackAction = it },
                    onStepChange={ setOnboardingStep(it) },
                    onWelcomeFormProgress={ onboardingFormProgress = it },
                    onHoldForSuccess={ onboardingQqSuccessHold = it },
                    onSkip={ onboardingDismissed = true; vm.markAccountOnboardingSeen() },
                    onAuthenticated={ onboardingDismissed = true; onboardingQqSuccessHold = false; vm.markAccountOnboardingSeen() }
                )
            }
        }
        if(downloadsActive) {
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer {
                        val p = downloadsAnim.value.coerceIn(0f, 1f)
                        translationX = size.width * PageMotion.distance * (1f - p)
                        alpha = PageMotion.incomingAlpha(p)
                    }
                    .background(MaterialTheme.colorScheme.background)
            ) {
                CampusDownloadsPage(
                    repo = vm.downloads,
                    active = downloadsOpen,
                    showHeaderButtons = false,
                    onBack = { downloadsOpen = false }
                )
            }
        }
        if(aiActive) {
            BackHandler(enabled = aiOpen) {
                focusManager.clearFocus(force = true)
                keyboard?.hide()
                aiOpen = false
            }
            val aiDraft by vm.aiAssistant.draft.collectAsStateWithLifecycle()
            val aiGenerating by vm.aiAssistant.generating.collectAsStateWithLifecycle()
            val aiAttachment by vm.aiAssistant.pendingAttachment.collectAsStateWithLifecycle()
            var showContextPreview by remember { mutableStateOf(false) }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val containerHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                val fraction = aiSheetFraction.value.coerceIn(0f, cn.campora.app.feature.ai.AiDrawerMath.MAX_FRACTION)
                val sheetHeightDp = maxHeight * fraction

                // Dimmed scrim behind the 50% -> 80% AI drawer so exposed tabs remain visible & dismiss on tap.
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.34f * (fraction / cn.campora.app.feature.ai.AiDrawerMath.EXPANDED_FRACTION).coerceIn(0f, 1f)))
                        .pointerInput(Unit) {
                            detectTapGestures {
                                focusManager.clearFocus(force = true)
                                keyboard?.hide()
                                aiOpen = false
                            }
                        }
                )
                // Draggable 50% -> 80% rounded bottom drawer AI screen.
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(sheetHeightDp)
                ) {
                    Box(Modifier.fillMaxSize().blockChromeTouches())
                    CampusAiPage(
                        assistant = vm.aiAssistant,
                        configRepo = vm.aiConfig,
                        academicData = data,
                        isExpanded = fraction >= cn.campora.app.feature.ai.AiDrawerMath.EXPAND_MIDPOINT,
                        onHeaderDragDelta = { deltaPx ->
                            val next = (aiSheetFraction.value - deltaPx / containerHeightPx)
                                .coerceIn(0f, cn.campora.app.feature.ai.AiDrawerMath.MAX_FRACTION)
                            scope.launch { aiSheetFraction.snapTo(next) }
                        },
                        onHeaderDragEnd = { velocityY ->
                            val target = cn.campora.app.feature.ai.AiDrawerMath.resolveAiDrawerTarget(
                                currentFraction = aiSheetFraction.value,
                                velocityY = velocityY
                            )
                            if (target <= 0.01f) {
                                focusManager.clearFocus(force = true)
                                keyboard?.hide()
                                aiOpen = false
                            } else {
                                scope.launch {
                                    aiSheetFraction.animateTo(target, PageMotion.scalar())
                                }
                            }
                        },
                        onOpenSettings = {
                            focusManager.clearFocus(force = true)
                            keyboard?.hide()
                            aiOpen = false
                            settingsTarget = "AI 服务"
                            settingsStack = PersonalManagementNavigation.initialStack("AI 服务").toList()
                            settingsOpen = true
                        },
                        onOpenNews = {
                            focusManager.clearFocus(force = true)
                            keyboard?.hide()
                            aiOpen = false
                            goLatest("news")
                        },
                        onCloseDrawer = {
                            focusManager.clearFocus(force = true)
                            keyboard?.hide()
                            aiOpen = false
                        }
                    )
                }
                // Seamless morphing bottom composer occupying the same capsule anchor as the bottom tab bar.
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .graphicsLayer {
                            val p = aiMorph
                            alpha = ((p - 0.18f) / 0.82f).coerceIn(0f, 1f)
                            scaleX = 0.92f + 0.08f * p
                            scaleY = 0.94f + 0.06f * p
                            translationY = (1f - p) * 18.dp.toPx()
                        }
                ) {
                    cn.campora.app.feature.ai.AiComposerBar(
                        draft = aiDraft,
                        generating = aiGenerating,
                        style = design,
                        attachment = aiAttachment,
                        onDraftChange = vm.aiAssistant::updateDraft,
                        onSend = vm.aiAssistant::sendDraft,
                        onStop = vm.aiAssistant::stopGeneration,
                        onInputFocused = {
                            scope.launch {
                                if (aiSheetFraction.value < cn.campora.app.feature.ai.AiDrawerMath.EXPANDED_FRACTION - 0.01f) {
                                    aiSheetFraction.animateTo(
                                        cn.campora.app.feature.ai.AiDrawerMath.EXPANDED_FRACTION,
                                        PageMotion.scalar()
                                    )
                                }
                            }
                        },
                        onAttachClick = {
                            focusManager.clearFocus(force = true)
                            keyboard?.hide()
                            aiOpen = false
                            goLatest("news")
                        },
                        onPreviewAttachment = { showContextPreview = true },
                        onClearAttachment = vm.aiAssistant::clearPendingAttachment
                    )
                }
            }
            if (showContextPreview && aiAttachment != null) {
                AlertDialog(
                    onDismissRequest = { showContextPreview = false },
                    title = { Text("本次附带的脱敏上下文") },
                    text = { Text(aiAttachment!!.previewText) },
                    confirmButton = {
                        TextButton(onClick = { showContextPreview = false }) { Text("知道了") }
                    }
                )
            }
        }
        // Keep one unified 48dp top-left header above onboarding form steps AND downloads/AI so exiting to Home morphs <- to = without sliding or double-disc ghosting.
        if(onboardingHeaderVisible) {
            val downloadItems by vm.downloads.items.collectAsStateWithLifecycle()
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    alpha = headerAlpha
                }
            ) {
                CampusFixedHeader(
                    scene=scene.header,
                    motion=motion,
                    settings=settingsHeader,
                    cameraVisible=scannerCameraVisible,
                    drawerProgress={ drawerProgress },
                    drawerVisible=drawerVisible && !settingsOpen && !scannerOpen && !downloadsActive && !aiActive && !authOverlayShowing && !showOnboarding,
                    authOverlayProgress={ maxOf(authOverlayAnim.value, headerMorphBack, downloadsAnim.value) },
                    downloadsProgress={ downloadsAnim.value },
                    downloadsHasItems=downloadItems.isNotEmpty(),
                    downloadsOnRequestClearAll={ confirmClearDownloads = true },
                    showLeftBadge = hasUnreadNotices || hasUnreadInbox,
                    onLeft={
                        if(aiOpen) {
                            aiOpen = false
                        } else if(downloadsOpen) {
                            downloadsOpen = false
                        } else if(showOnboarding && onboardingStep != AuthFlowStep.WELCOME) {
                            onboardingBackAction?.invoke()
                        } else if(authOverlayShowing) {
                            authOverlayBackAction?.invoke()
                        } else if(route.startsWith("school_web/") && nav.previous!=null) {
                            nav.popBackStack()
                        } else {
                            if(!settingsOpen && !scannerOpen && mainChrome) { if(!motion.busy) settleDrawer(true) }
                            else mainCommitBack?.invoke()
                        }
                    },
                    onGo=goLatest
                )
            }
        }
        // Cover the shared header and translated page throughout exit.
        BackHandler(enabled = overlayExiting) { }
        if (overlayExiting) {
            Box(Modifier.fillMaxSize().blockChromeTouches().clearAndSetSemantics { })
        }
        val toastSafeBottom = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
        val toastRestPadding = toastSafeBottom + if(mainChrome && !settingsOpen && !scannerOpen && !downloadsActive && !aiActive && !authOverlayActive && !showOnboarding) 96.dp else 16.dp
        CampusFloatingToastBar(
            event = currentToast,
            bottomRestingPadding = if (showOnboarding || authOverlayShowing) toastSafeBottom + 56.dp else toastRestPadding,
            onDismiss = toast::dismiss,
            activePageKey = activePageKey
        )
        if(confirmClearDownloads) {
            val dark = LocalCampusDark.current
            SchoolConfirmationCard(
                title = "清空全部下载记录？",
                message = "将同时移除列表记录与「下载 / Campora」中的对应文件，此操作无法撤销。",
                confirmLabel = "确认清空",
                panel = CampusPalette.panel(dark),
                ink = CampusPalette.ink(dark),
                muted = CampusPalette.muted(dark),
                confirmInk = CampusPalette.danger(dark),
                onDismiss = { confirmClearDownloads = false },
                onConfirm = {
                    confirmClearDownloads = false
                    vm.downloads.clearAll()
                }
            )
        }
        val aiQuickSheet by vm.aiAssistant.quickSheet.collectAsStateWithLifecycle()
        val pendingShare by vm.pendingShareImport.collectAsStateWithLifecycle()
        LaunchedEffect(pendingShare) {
            if (!pendingShare.isNullOrBlank()) {
                goLatest("news")
            }
        }
        LaunchedEffect(route, activeTab) {
            vm.aiAssistant.closeQuickSheet()
        }
        aiQuickSheet?.let { sheetState ->
            cn.campora.app.feature.ai.AiQuickActionSheet(
                state = sheetState,
                onDismiss = vm.aiAssistant::closeQuickSheet,
                onContinueInAssistant = {
                    if (vm.aiAssistant.continueQuickSheetInAssistant()) {
                        focusManager.clearFocus(force = true)
                        keyboard?.hide()
                        aiOpen = true
                    }
                }
            )
        }
        val forceUpdateInfo=cloudMeta.versionInfo?.takeIf { it.requiresForceUpdate(BuildConfig.VERSION_CODE) }
        if(forceUpdateInfo!=null) SchoolConfirmationCard(
            title="需要更新至 Campora ${forceUpdateInfo.latestVersionName}",
            message=forceUpdateInfo.releaseNotes.ifBlank { "当前版本已过低，请更新至最新正式版以继续使用。" },
            confirmLabel="前往下载",panel=MaterialTheme.colorScheme.surfaceVariant,ink=MaterialTheme.colorScheme.onSurface,
            muted=MaterialTheme.colorScheme.onSurfaceVariant,confirmInk=MaterialTheme.colorScheme.onSurface,
            onDismiss={},onConfirm={ open(forceUpdateInfo.downloadUrl) })
    } }
        }
}
