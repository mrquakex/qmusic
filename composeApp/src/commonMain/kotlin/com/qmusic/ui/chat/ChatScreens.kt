package com.qmusic.ui.chat

import com.qmusic.ui.motion.pressScale
import com.qmusic.ui.theme.Ink
import com.qmusic.ui.theme.InkInverse
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import kotlinx.datetime.toInstant
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.qmusic.ui.PlatformBackHandler
import com.qmusic.ui.theme.BgRoot
import com.qmusic.ui.theme.BorderSubtle
import com.qmusic.ui.theme.DarkSurface
import com.qmusic.ui.theme.DarkSurfaceVariant
import com.qmusic.ui.theme.QMusicIcons
import com.qmusic.ui.theme.TextMuted
import com.qmusic.ui.theme.TextPrimary
import com.qmusic.ui.theme.TextSecondary
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Loads a photo that the auto-download setting held back (it was tapped). */
internal val LocalForceImage = androidx.compose.runtime.staticCompositionLocalOf<(ChatImage) -> Unit> { {} }

/** A wide screen (a computer's browser): the list stays on the left and the open page shows on the right. */
val LocalWideLayout = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Enter sends the message (Shift+Enter starts a new line), as on a computer's keyboard. */
val LocalEnterSends = androidx.compose.runtime.staticCompositionLocalOf { false }

/** The conversation open on screen right now (no notification is shown for it). */
object ChatPresence {
    var openChatId: String? = null

    /**
     * The messages section is what the person has in front of them (not the videos or the music, and no call screen
     * over it): only then are they "online" for others.
     */
    val inChats = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** A conversation was opened: its notification goes (set by the app). */
    var onOpened: ((chatId: String) -> Unit)? = null

    /** A conversation was read somewhere else (the web, another phone): its notification here goes (set by the app). */
    var onReadElsewhere: ((chatId: String) -> Unit)? = null
}

/**
 * The messages section: full screen, in the app's own black and white. [shareables] are what can be sent with one tap
 * (the song playing, the video open); [onOpenShare] plays a song or opens a video someone sent.
 */
@Composable
fun ChatApp(
    controller: ChatController,
    s: ChatStrings,
    shareables: () -> List<SharedItem>,
    onOpenShare: (SharedItem) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    controller.shareables = shareables
    controller.openShare = onOpenShare
    androidx.compose.runtime.CompositionLocalProvider(LocalForceImage provides { image -> controller.forceImage(image) }) {
        ChatAppContent(controller, s, shareables, onOpenShare, onExit, modifier)
    }
}

@Composable
private fun ChatAppContent(
    controller: ChatController,
    s: ChatStrings,
    shareables: () -> List<SharedItem>,
    onOpenShare: (SharedItem) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier,
) {
    val account by controller.account.collectAsState()
    val routes by controller.routes.collectAsState()
    val error by controller.error.collectAsState()
    // Messages as home: Back on the list leaves the app (as any home screen), instead of going to the music.
    val home by AppHome.messagesFirst.collectAsState()
    // Back: the page on top goes (following the back gesture as it is drawn), else the section.
    val backProgress = com.qmusic.ui.motion.rememberPredictiveBack(enabled = routes.isNotEmpty() || !home || account !is ChatAccount.Ready) {
        if (!controller.pop()) onExit()
    }
    val askPermissions = rememberCallPermissions()
    val voicePlayer = rememberVoicePlayer()
    val lock = rememberAppLock()
    val lockOn by (lock?.enabled ?: remember { kotlinx.coroutines.flow.MutableStateFlow(false) }).collectAsState()
    val unlocked by ChatLock.unlocked.collectAsState()
    // The secret space: when it locks, its pages and conversations close.
    val secretOpen by SecretSpace.unlocked.collectAsState()
    val secretList by controller.secretThreads.collectAsState()
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(secretOpen) {
        if (wasOpen && !secretOpen) controller.closeSecret()
        wasOpen = secretOpen
    }
    val calls = controller.calls
    val onCall: ((ChatUser, Boolean) -> Unit)? = calls?.let { service ->
        { other, video ->
            if (!controller.admin.featureEnabled { it.calls }) {
                controller.reportInfo(if (s.english) "Calls are temporarily disabled" else "Aramalar geçici olarak kapalı")
            } else {
                askPermissions(video) { granted -> if (granted) service.call(other, video) else controller.reportError(s.callPermission) }
            }
        }
    }
    val onGroupCall: ((ChatUser, Boolean) -> Unit)? = controller.groupCalls?.let { service ->
        { group, video ->
            if (!controller.admin.featureEnabled { it.calls }) {
                controller.reportInfo(if (s.english) "Calls are temporarily disabled" else "Aramalar geçici olarak kapalı")
            } else {
                askPermissions(video) { granted -> if (granted) service.join(group, video) else controller.reportError(s.callPermission) }
            }
        }
    }

    Box(modifier.fillMaxSize().background(BgRoot)) {
        when (val a = account) {
            ChatAccount.Loading -> Centered { CircularProgressIndicator(color = Ink, strokeWidth = 2.dp) }
            is ChatAccount.Unavailable -> MessagePage(s, onExit, if (a.reason == "setup") s.setupNeeded else s.unavailable)
            ChatAccount.SignedOut -> SignInPage(controller, s, onExit)
            is ChatAccount.NeedsProfile -> ProfilePage(controller, s, a, onExit)
            // A ban, a version too old, an announcement: over everything else of the messages.
            is ChatAccount.Ready -> AdminGate(controller.admin, onExit) { if (lock != null && lockOn && !unlocked && lock.available) LockedPage(lock, s, onExit) else { WidePanes(
                wide = LocalWideLayout.current,
                list = { ChatHome(controller, s, a.me, onExit, onCall, onGroupCall) },
            ) { wide -> com.qmusic.ui.motion.PageHost(
                target = routes.lastOrNull(),
                depth = routes.size,
                contentKey = { it.motionKey() },
                backProgress = if (routes.isNotEmpty()) backProgress else 0f,
            ) { top -> WideCentered(wide && top != null && top !is ChatRoute.Conversation && top !is ChatRoute.BroadcastChat) { when (top) {
                // A secret conversation opened from elsewhere (a search, a link): the secret space's PIN first.
                is ChatRoute.Conversation -> if (!secretOpen && secretList.any { it.other.uid == top.other.uid }) {
                    SecretPage(controller, s, a.me)
                } else {
                    ConversationPage(controller, s, a.me, top.other, shareables, onOpenShare, onCall, voicePlayer)
                }
                ChatRoute.NewChat -> NewChatPage(controller, s)
                ChatRoute.NewGroup -> NewGroupPage(controller, s)
                is ChatRoute.GroupInfo -> GroupInfoPage(controller, s, a.me, top.group)
                is ChatRoute.AddMembers -> AddMembersPage(controller, s, top.group)
                ChatRoute.Archived -> ArchivedPage(controller, s, a.me)
                ChatRoute.Starred -> StarredPage(controller, s)
                ChatRoute.Calls -> CallsPage(controller, s, onCall)
                is ChatRoute.CallDetails -> CallDetailsPage(controller, s, top.peer, onCall, onGroupCall)
                is ChatRoute.NewCall -> NewCallPage(controller, s, top.group, onCall, onGroupCall)
                is ChatRoute.StatusViewer -> StatusViewerPage(controller, s, a.me, top.ownerUid, top.mine)
                ChatRoute.TextStatus -> TextStatusPage(controller, s)
                ChatRoute.StatusPrivacyPage -> StatusPrivacyPage(controller, s)
                ChatRoute.MyQr -> MyQrPage(controller, s, a.me)
                ChatRoute.LockedFolder -> LockedFolderPage(controller, s, a.me)
                is ChatRoute.JoinGroup -> JoinGroupPage(controller, s, top.code)
                ChatRoute.Broadcasts -> BroadcastsPage(controller, s)
                is ChatRoute.BroadcastEdit -> BroadcastEditPage(controller, s, top.id)
                is ChatRoute.BroadcastChat -> BroadcastChatPage(controller, s, top.id)
                ChatRoute.Settings -> SettingsPage(controller, s, a.me)
                ChatRoute.Secret -> SecretPage(controller, s, a.me)
                ChatRoute.SecretNewGroup -> SecretNewGroupPage(controller)
                ChatRoute.SecretStartChat -> SecretStartChatPage(controller)
                ChatRoute.SecretMove -> SecretMovePage(controller, s, a.me)
                ChatRoute.SecretSettings -> SecretSettingsPage(controller)
                is ChatRoute.SafetyCode -> SafetyCodePage(controller, top.user)
                ChatRoute.Encryption -> EncryptionPage(controller)
                ChatRoute.LivePeople -> LivePeoplePage(controller, a.me)
                ChatRoute.Admin -> AdminPage(controller, a.me)
                ChatRoute.BlockedPeople -> BlockedPeoplePage(controller, s)
                ChatRoute.Friends -> FriendsPage(controller, s)
                is ChatRoute.Profile -> ProfilePage(controller, s, a.me, top.user, onCall)
                null -> if (wide) WideWelcome(s) else ChatHome(controller, s, a.me, onExit, onCall, onGroupCall)
            } } } }
            IncomingShareDialog(controller, s)
            } }
        }
        val info by controller.info.collectAsState()
        if (info != null && error == null) {
            LaunchedEffect(info) {
                kotlinx.coroutines.delay(1_800)
                controller.clearInfo()
            }
            Text(
                text = info.orEmpty(),
                color = InkInverse,
                fontSize = 14.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 80.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Ink)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
        if (error != null) {
            LaunchedEffect(error) {
                kotlinx.coroutines.delay(3_000)
                controller.clearError()
            }
            Text(
                text = s.failed + (error?.takeIf { it.length < 120 }?.let { ": $it" } ?: ""),
                color = InkInverse,
                fontSize = 14.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(16.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Ink)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
}

// ------------------------------------------------------------------ pieces

/** On a wide screen the list on the left and [pages] beside it; else [pages] alone (the list is their first page). */
@Composable
private fun WidePanes(wide: Boolean, list: @Composable () -> Unit, pages: @Composable (Boolean) -> Unit) {
    if (!wide) {
        pages(false)
        return
    }
    Row(Modifier.fillMaxSize()) {
        Box(Modifier.width(400.dp).fillMaxSize()) { list() }
        Box(Modifier.width(1.dp).fillMaxSize().background(TextSecondary.copy(alpha = 0.15f)))
        Box(Modifier.weight(1f).fillMaxSize()) { pages(true) }
    }
}

/** A page that is not a conversation, on a wide screen: as wide as reads well, in the middle. */
@Composable
private fun WideCentered(on: Boolean, content: @Composable () -> Unit) {
    if (!on) {
        content()
        return
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = 720.dp).fillMaxSize()) { content() }
    }
}

/** The right side of a wide screen while no conversation is open. */
@Composable
private fun WideWelcome(s: ChatStrings) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        com.qmusic.ui.theme.NuveloWordmark(letterHeight = 34.dp)
        Spacer(Modifier.height(18.dp))
        Text(
            if (s.english) "Pick a conversation on the left" else "Soldan bir sohbet seç",
            color = TextSecondary,
            fontSize = 16.sp,
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(QMusicIcons.Lock, contentDescription = null, tint = TextMuted, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (s.english) "Messages also arrive on your phone" else "Mesajların telefonuna da gelir", color = TextMuted, fontSize = 13.sp)
        }
    }
}

/** What counts as another page for the page animation (a page whose person is updated is still the same page). */
private fun ChatRoute?.motionKey(): Any? = when (this) {
    null -> null
    is ChatRoute.Conversation -> "c:" + other.uid
    is ChatRoute.Profile -> "p:" + user.uid
    is ChatRoute.GroupInfo -> "g:" + group.uid
    is ChatRoute.AddMembers -> "a:" + group.uid
    is ChatRoute.CallDetails -> "d:" + peer.uid
    is ChatRoute.SafetyCode -> "s:" + user.uid
    else -> this
}

@Composable
internal fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
internal fun TopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}, leading: (@Composable () -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) { Icon(QMusicIcons.Back, contentDescription = com.qmusic.ui.A11y.back, tint = Ink) }
        if (leading != null) {
            leading()
        } else {
            Text(title, color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 4.dp))
        }
        actions()
    }
}

@Composable
fun ChatAvatar(user: ChatUser, size: androidx.compose.ui.unit.Dp) {
    when {
        user.uid == CLAUDE_BOT_UID -> ClaudeAvatar(size)
        user.uid == ANTIGRAVITY_BOT_UID -> AntigravityAvatar(size)
        // Nuvelo's own account: the app's mark, not a letter.
        user.uid == NUVELO_UID -> Box(Modifier.size(size).clip(CircleShape).background(Color(0xFF111114)), contentAlignment = Alignment.Center) {
            com.qmusic.ui.theme.QMusicLogo(size = size * 0.62f, tint = Color.White)
        }
        user.isGroup && user.photo == null -> Box(Modifier.size(size).clip(CircleShape).background(DarkSurfaceVariant), contentAlignment = Alignment.Center) {
            Icon(QMusicIcons.Group, contentDescription = null, tint = Ink, modifier = Modifier.size(size * 0.5f))
        }
        else -> ChatAvatar(user.name, user.photo, size)
    }
}

internal val ClaudeCoral = Color(0xFFD97757)

/** Claude's picture: its coral colour with a white spark. */
@Composable
fun ClaudeAvatar(size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).clip(CircleShape).background(ClaudeCoral), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.size(size * 0.56f)) {
            val c = center
            val r = this.size.minDimension / 2
            for (i in 0 until 8) {
                val angle = (i * 45.0 + 22.5) * kotlin.math.PI / 180.0
                val long = if (i % 2 == 0) r else r * 0.72f
                drawLine(
                    color = Color.White,
                    start = c,
                    end = androidx.compose.ui.geometry.Offset(
                        c.x + (kotlin.math.cos(angle) * long).toFloat(),
                        c.y + (kotlin.math.sin(angle) * long).toFloat(),
                    ),
                    strokeWidth = r * 0.24f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                )
            }
        }
    }
}

/** Antigravity's colour (its mark's blue), used where Claude's coral would be. */
internal val AntigravityBlue = Color(0xFF4F8CF7)

/** An assistant's own colour: Claude's coral or Antigravity's blue. */
internal fun aiBotColor(uid: String): Color = if (uid == ANTIGRAVITY_BOT_UID) AntigravityBlue else ClaudeCoral

/** An assistant's picture by its uid. */
@Composable
fun AiBotAvatar(uid: String, size: androidx.compose.ui.unit.Dp) {
    if (uid == ANTIGRAVITY_BOT_UID) AntigravityAvatar(size) else ClaudeAvatar(size)
}

/** Google's four colours, the way Antigravity's mark carries them. */
internal val AntigravityColors = listOf(Color(0xFF4285F4), Color(0xFFEA4335), Color(0xFFFBBC04), Color(0xFF34A853))

/** Claude's coral in three tones, for its flowing edges and shimmer. */
internal val ClaudeTones = listOf(Color(0xFFD97757), Color(0xFFF3C4AC), Color(0xFFB8593A))

/** An assistant's colours, for what flows while it works. */
internal fun aiBotTones(uid: String): List<Color> = if (uid == ANTIGRAVITY_BOT_UID) AntigravityColors else ClaudeTones

/**
 * Antigravity's picture: its arch mark in Google's colours on a dark circle. [flow] (0..1, animated) moves the colours
 * along the arch while it works; null keeps them still.
 */
@Composable
fun AntigravityAvatar(size: androidx.compose.ui.unit.Dp, flow: Float? = null) {
    Box(Modifier.size(size).clip(CircleShape).background(Color(0xFF15161A)), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.size(size * 0.62f)) {
            val w = this.size.width
            val h = this.size.height
            val stroke = w * 0.2f
            // An arch: up from the bottom left to a rounded top, down to the bottom right.
            val arch = androidx.compose.ui.graphics.Path().apply {
                moveTo(stroke / 2, h - stroke / 2)
                cubicTo(w * 0.18f, h * 0.35f, w * 0.34f, stroke / 2, w / 2, stroke / 2)
                cubicTo(w * 0.66f, stroke / 2, w * 0.82f, h * 0.35f, w - stroke / 2, h - stroke / 2)
            }
            val shift = (flow ?: 0f) * w * 2f
            drawPath(
                arch,
                brush = androidx.compose.ui.graphics.Brush.linearGradient(
                    AntigravityColors,
                    start = androidx.compose.ui.geometry.Offset(shift, h),
                    end = androidx.compose.ui.geometry.Offset(shift + w, h),
                    tileMode = if (flow != null) androidx.compose.ui.graphics.TileMode.Mirror else androidx.compose.ui.graphics.TileMode.Clamp,
                ),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round),
            )
        }
    }
}

/** "neon" → "Gemini 4 Neon", "flash" → "Gemini 3.8 Flash". */
internal fun antigravityModelName(model: String): String =
    if (model == "flash") "Gemini 3.8 Flash" else "Gemini 4 " + model.replaceFirstChar { it.uppercase() }

/** A model's name in the picker: "Claude Opus" or "Gemini 4 Neon". */
internal fun aiModelTitle(bot: String, model: String): String =
    if (bot == ANTIGRAVITY_BOT_UID) antigravityModelName(model) else "Claude " + model.replaceFirstChar { it.uppercase() }

/**
 * Google's account pictures come 96 px by default ("…=s96-c"), blurry anywhere bigger than a small dot: the size the
 * place needs is asked for instead. Other pictures are left as they are.
 */
internal fun sizedPhoto(url: String, px: Int): String =
    if (!url.contains("googleusercontent.com")) url
    else Regex("=s\\d+(-c)?$").replace(url, "=s$px-c").let { if (it == url && !url.contains("=s")) "$url=s$px-c" else it }

@Composable
fun ChatAvatar(name: String, photo: String?, size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).clip(CircleShape).background(DarkSurfaceVariant), contentAlignment = Alignment.Center) {
        Text(
            text = name.trim().firstOrNull()?.uppercase() ?: "?",
            color = TextPrimary,
            fontSize = (size.value * 0.42f).sp,
            fontWeight = FontWeight.SemiBold,
        )
        val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }.coerceIn(96, 1024)
        if (photo != null) AsyncImage(model = sizedPhoto(photo, px), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@Composable
internal fun WhiteButton(text: String, enabled: Boolean = true, busy: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(0.97f)
            .height(52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(if (enabled) Ink else Ink.copy(alpha = 0.3f))
            .clickable(enabled = enabled && !busy, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) {
            CircularProgressIndicator(color = InkInverse, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
        } else {
            Text(text, color = InkInverse, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun Field(value: String, onValue: (String) -> Unit, hint: String, prefix: String? = null, modifier: Modifier = Modifier, capitalize: Boolean = true) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(DarkSurfaceVariant)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (prefix != null) Text(prefix, color = TextMuted, fontSize = 16.sp)
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(hint, color = TextMuted, fontSize = 16.sp)
            BasicTextField(
                value = value,
                onValueChange = onValue,
                singleLine = true,
                textStyle = TextStyle(color = TextPrimary, fontSize = 16.sp),
                cursorBrush = SolidColor(Ink),
                keyboardOptions = KeyboardOptions(capitalization = if (capitalize) KeyboardCapitalization.Words else KeyboardCapitalization.None, autoCorrectEnabled = capitalize),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun MessagePage(s: ChatStrings, onExit: () -> Unit, text: String) {
    Column(Modifier.fillMaxSize()) {
        TopBar(s.title, onExit)
        Centered { Text(text, color = TextSecondary, fontSize = 15.sp, modifier = Modifier.padding(32.dp)) }
    }
}

// ------------------------------------------------------------------ signing in

@Composable
private fun SignInPage(controller: ChatController, s: ChatStrings, onExit: () -> Unit) {
    val busy by controller.busy.collectAsState()
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        TopBar("", onExit)
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(88.dp).clip(CircleShape).background(DarkSurfaceVariant), contentAlignment = Alignment.Center) {
                Icon(QMusicIcons.Chat, contentDescription = null, tint = Ink, modifier = Modifier.size(40.dp))
            }
            Spacer(Modifier.height(24.dp))
            Text(s.signInTitle, color = TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Text(s.signInBody, color = TextSecondary, fontSize = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        Column(Modifier.padding(24.dp)) {
            WhiteButton(s.signInButton, busy = busy) { controller.signIn() }
            Spacer(Modifier.height(14.dp))
            Text(s.privacy, color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun ProfilePage(controller: ChatController, s: ChatStrings, a: ChatAccount.NeedsProfile, onExit: () -> Unit) {
    val busy by controller.busy.collectAsState()
    val taken by controller.usernameTaken.collectAsState()
    var name by remember(a.uid) { mutableStateOf(a.suggestedName.take(40)) }
    var username by remember(a.uid) {
        mutableStateOf(a.suggestedName.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }.take(20))
    }
    val valid = name.isNotBlank() && isValidUsername(username)
    Column(Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
        TopBar(s.profileTitle, onExit)
        Column(Modifier.weight(1f).padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChatAvatar(name.ifBlank { "?" }, a.photo, 64.dp)
                Spacer(Modifier.width(16.dp))
                Text(s.profileBody, color = TextSecondary, fontSize = 15.sp)
            }
            Spacer(Modifier.height(24.dp))
            Text(s.nameLabel, color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
            Field(name, { name = it.take(40) }, s.nameLabel)
            Spacer(Modifier.height(18.dp))
            Text(s.usernameLabel, color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
            Field(
                value = username,
                onValue = { v -> username = v.lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '_' }.take(20) },
                hint = "kullanici_adi",
                prefix = "@",
                capitalize = false,
            )
            Spacer(Modifier.height(8.dp))
            Text(if (taken) s.usernameTaken else s.usernameRules, color = if (taken) Ink else TextMuted, fontSize = 12.sp)
        }
        Box(Modifier.padding(24.dp)) {
            WhiteButton(s.continueButton, enabled = valid, busy = busy) { controller.saveProfile(name, username) }
        }
    }
}

// ------------------------------------------------------------------ the list

internal fun readinessLabel(issue: ReadinessIssue, s: ChatStrings): String = when (issue) {
    ReadinessIssue.NOTIFICATIONS -> s.readinessNotifications
    ReadinessIssue.CHANNELS -> s.readinessChannels
    ReadinessIssue.FULL_SCREEN -> s.readinessFullScreen
    ReadinessIssue.BATTERY -> s.readinessBattery
    ReadinessIssue.AUTOSTART -> s.readinessAutostart
    ReadinessIssue.LOCK_SCREEN -> s.readinessLockScreen
}

private fun readinessHint(issue: ReadinessIssue, s: ChatStrings): String = when (issue) {
    ReadinessIssue.NOTIFICATIONS -> s.setupHintNotifications
    ReadinessIssue.CHANNELS -> s.setupHintChannels
    ReadinessIssue.FULL_SCREEN -> s.setupHintFullScreen
    ReadinessIssue.BATTERY -> s.setupHintBattery
    ReadinessIssue.AUTOSTART -> s.setupHintAutostart
    ReadinessIssue.LOCK_SCREEN -> s.setupHintLockScreen
}

/** Shown once per opening when this phone is not ready: dismissed for the rest of the time the app is open. */
internal object SetupWizardState {
    var dismissed = false
}

/**
 * The setup, start to end: one button walks through every missing setting. Each page opens by itself; coming back,
 * the app checks it, and opens the next. What could not be turned on is listed, with a way to try again.
 */
@Composable
internal fun SetupWizard(s: ChatStrings) {
    val readiness = rememberReadiness()
    var open by remember { mutableStateOf(!SetupWizardState.dismissed && readiness.issues.isNotEmpty()) }
    var running by remember { mutableStateOf(false) }
    var tried by remember { mutableStateOf(setOf<ReadinessIssue>()) }
    var current by remember { mutableStateOf<ReadinessIssue?>(null) }
    val issues = readiness.issues
    // Back from a page (the issues were checked again): the next one not tried yet opens by itself.
    LaunchedEffect(running, issues) {
        if (!running) return@LaunchedEffect
        val next = issues.firstOrNull { it !in tried }
        if (next == null) {
            running = false
            current = null
            return@LaunchedEffect
        }
        current = next
        kotlinx.coroutines.delay(900)
        tried = tried + next
        readiness.fix(next)
    }
    if (!open) return
    androidx.compose.ui.window.Dialog(onDismissRequest = { }) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(DarkSurfaceVariant).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(QMusicIcons.Phone, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(34.dp))
            Spacer(Modifier.height(12.dp))
            Text(s.setupTitle, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            when {
                issues.isEmpty() -> Text(s.setupDone, color = TextSecondary, fontSize = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                running && current != null -> {
                    Text(readinessLabel(current!!, s), color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(readinessHint(current!!, s), color = TextSecondary, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Spacer(Modifier.height(14.dp))
                    CircularProgressIndicator(color = Ink, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                }
                else -> {
                    Text(if (tried.isEmpty()) s.setupBody else s.setupStill, color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                    issues.forEach { issue ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFFF5A5F)))
                            Spacer(Modifier.width(10.dp))
                            Text(readinessLabel(issue, s), color = TextPrimary, fontSize = 15.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            if (issues.isEmpty()) {
                WhiteButton(s.closeLabel) { open = false; SetupWizardState.dismissed = true }
            } else if (!running) {
                WhiteButton(if (tried.isEmpty()) s.setupStart else s.setupAgain) {
                    tried = emptySet()
                    running = true
                }
                Text(
                    s.setupLater,
                    color = TextSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 10.dp).clip(RoundedCornerShape(10.dp)).clickable { open = false; SetupWizardState.dismissed = true }.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/** What on this phone keeps calls and messages from arriving, each a tap away from its settings page. */
@Composable
internal fun ReadinessCard(s: ChatStrings) {
    val readiness = rememberReadiness()
    if (readiness.issues.isEmpty()) return
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(DarkSurfaceVariant)
            .padding(14.dp),
    ) {
        Text(s.readinessTitle, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            readiness.issues.forEach { issue ->
                Text(
                    readinessLabel(issue, s),
                    color = InkInverse,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Ink)
                        .clickable { readiness.fix(issue) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun ThreadRow(
    t: ChatThread,
    me: ChatUser,
    s: ChatStrings,
    onAvatar: () -> Unit,
    actions: List<Pair<String, () -> Unit>> = emptyList(),
    now: Long = 0L,
    ring: Color? = null,
    listening: SharedItem? = null,
    onListening: () -> Unit = {},
    /** The state of our last message, when the last one is ours (sent, on their phone, read). */
    tick: TickState? = null,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val typingNow = now > 0 && now - t.typingAt < 8_000
    val drafts by ChatDrafts.all.collectAsState()
    val draftText = drafts[t.id].orEmpty()
    Box {
    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = DarkSurfaceVariant) {
        actions.forEach { (label, run) -> DropdownMenuItem(text = { Text(label, color = TextPrimary) }, onClick = { menu = false; run() }) }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (selected) Modifier.background(Ink.copy(alpha = 0.08f)) else Modifier)
            .rightClick { if (actions.isNotEmpty()) menu = true }
            .hoverLight()
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    if (onLongClick != null) onLongClick()
                    else if (actions.isNotEmpty()) menu = true
                },
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Box(Modifier.clip(CircleShape).clickable(onClick = if (selected) onClick else onAvatar)) {
                StatusRinged(ring) { ChatAvatar(t.other, if (ring != null) 46.dp else 52.dp) }
            }
            if (selected) {
                Box(
                    Modifier.align(Alignment.BottomEnd).size(20.dp).clip(CircleShape).background(BgRoot).padding(2.dp)
                        .clip(CircleShape).background(Ink),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(QMusicIcons.Check, contentDescription = null, tint = InkInverse, modifier = Modifier.size(12.dp))
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        t.other.name,
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!t.isGroup) UserBadge(t.other.uid, compact = true, modifier = Modifier.padding(start = 5.dp))
                }
                if (t.muted(if (now > 0) now else Clock.System.now().toEpochMilliseconds())) Icon(QMusicIcons.VolumeMute, contentDescription = null, tint = TextMuted, modifier = Modifier.padding(end = 6.dp).size(14.dp))
                if (t.pinned > 0) Icon(QMusicIcons.Pin, contentDescription = null, tint = TextMuted, modifier = Modifier.padding(end = 6.dp).size(14.dp))
                Text(listTime(t.lastAt, s), color = if (t.unread) (if (t.unreadCount <= 0) TextPrimary else TickRead) else TextMuted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val prefix = when {
                    // Ours: the ticks say it (as on WhatsApp), not "You:".
                    t.lastFrom == me.uid && tick != null -> ""
                    t.lastFrom == me.uid -> "${s.you}: "
                    t.isGroup && t.lastFromName.isNotEmpty() && !t.lastText.startsWith("Claude: ") -> "${t.lastFromName}: "
                    else -> ""
                }
                if (typingNow) {
                    Text(
                        (if (t.isGroup && t.typingName.isNotEmpty()) t.typingName + " " else "") + (if (t.typingRec) s.recordingVoice else s.typing),
                        color = TickRead,
                        fontSize = 14.sp,
                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                } else if (draftText.isNotBlank()) {
                    Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = Color(0xFF1DAA61), fontWeight = FontWeight.SemiBold)) ; append(s.draft + ": "); pop()
                            append(draftText.replace('\n', ' '))
                        },
                        color = TextSecondary,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    if (tick != null) Box(Modifier.padding(end = 4.dp)) { MessageTick(tick, TextSecondary) }
                    val parts = remember(t.lastText, s.english) { ChatPreview.split(t.lastText, s.english) }
                    // A call (made, missed, video) is a line about the chat, not a message: softer.
                    val callLine = parts.kind == PreviewKind.CALL || parts.kind == PreviewKind.MISSED_CALL || parts.kind == PreviewKind.VIDEO_CALL
                    val lineColour = when {
                        t.unread -> TextPrimary
                        callLine -> TextMuted
                        else -> TextSecondary
                    }
                    parts.kind?.let { kind ->
                        Text(prefix, color = lineColour, fontSize = 14.sp, maxLines = 1)
                        Icon(
                            ChatPreview.icon(kind),
                            contentDescription = null,
                            tint = when {
                                kind == PreviewKind.MISSED_CALL -> Color(0xFFE5484D)
                                callLine -> TextMuted
                                else -> TextSecondary
                            },
                            modifier = Modifier.padding(end = 5.dp).size(if (callLine) 15.dp else 16.dp),
                        )
                    }
                    Text(
                        if (parts.kind != null) parts.text else prefix + parts.text,
                        color = lineColour,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (t.unread && t.mentioned) {
                    // Named in it: a green @ before the count.
                    Box(
                        Modifier.padding(start = 8.dp).size(20.dp).clip(CircleShape).background(TickRead),
                        contentAlignment = Alignment.Center,
                    ) { Text("@", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }
                if (t.unread) {
                    if (t.unreadCount <= 0) {
                        Box(
                            Modifier.padding(start = 8.dp).size(10.dp).clip(CircleShape).background(Ink),
                        )
                    } else {
                        val n = t.unreadCount
                        Box(
                            Modifier.padding(start = 8.dp).height(20.dp).widthIn(min = 20.dp).clip(CircleShape)
                                .background(if (t.muted(if (now > 0) now else Clock.System.now().toEpochMilliseconds())) TextMuted else TickRead).padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text(if (n > 99) "99+" else n.toString(), color = Ink, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
            if (listening != null && !typingNow) ListeningLine(listening, Modifier.padding(top = 2.dp), onListening)
        }
    }
    }
}

// ------------------------------------------------------------------ finding people

@Composable
private fun NewChatPage(controller: ChatController, s: ChatStrings) {
    val w = ChatMusic.words()
    val query by controller.query.collectAsState()
    val found by controller.found.collectAsState()
    val friends by controller.friends.collectAsState()
    val incoming by controller.friendRequests.collectAsState()
    val focus = remember { FocusRequester() }
    val scan = rememberQrScanner { text -> controller.openQeyfCode(text, s) }
    val q = query.trim().removePrefix("@")
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    // Friends whose name or @username has the words, found here at once; people on Qeyf come from the search.
    val friendHits = remember(friends, q) {
        if (q.isEmpty()) friends else friends.filter { it.name.contains(q, ignoreCase = true) || it.username.contains(q, ignoreCase = true) }
    }
    val others = found.orEmpty().filter { f -> friendHits.none { it.uid == f.uid } }
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(s.newChat, { controller.pop() })
        // The search, always there at the top.
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().height(50.dp).clip(RoundedCornerShape(25.dp)).background(DarkSurfaceVariant).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(QMusicIcons.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text(w.findPeople, color = TextMuted, fontSize = 16.sp, maxLines = 1)
                androidx.compose.foundation.text.BasicTextField(
                    value = query,
                    onValueChange = controller::setQuery,
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = TextPrimary, fontSize = 16.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Ink),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.None, imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            if (query.isNotEmpty()) {
                Box(Modifier.size(40.dp).clip(CircleShape).clickable { controller.setQuery("") }, contentAlignment = Alignment.Center) {
                    Icon(QMusicIcons.Close, contentDescription = if (ChatMusic.english) "Clear" else "Temizle", tint = TextSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 6.dp, bottom = 32.dp)) {
            if (q.isEmpty()) {
                // What one starts a conversation with, besides a name.
                item(key = "group") { QuickRow(QMusicIcons.Group, s.newGroup, w.newGroupNote) { controller.openNewGroup() } }
                if (scan != null) item(key = "scan") { QuickRow(QMusicIcons.Camera, w.scanCode, w.scanCodeNote) { scan() } }
                item(key = "mine") { QuickRow(QMusicIcons.Share, w.myCode, w.myCodeNote) { controller.push(ChatRoute.MyQr) } }
                if (incoming.isNotEmpty()) {
                    item(key = "reqHead") { SectionTitle(s.requests + " · " + incoming.size) }
                    items(incoming, key = { "r" + it.uid }) { user ->
                        PeopleRow(user, onClick = { controller.openProfile(user) }) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Pill(s.decline, primary = false) { controller.unfriend(user) }
                                Pill(s.accept, primary = true) { controller.acceptFriend(user) }
                            }
                        }
                    }
                }
                item(key = "friendsHead") { SectionTitle(if (friends.isEmpty()) w.yourFriends else w.yourFriends + " · " + friends.size) }
                if (friends.isEmpty()) {
                    item(key = "noFriends") {
                        EmptyPeople(QMusicIcons.Account, w.noFriendsYet, w.noFriendsNote)
                    }
                }
                items(friendHits, key = { "f" + it.uid }) { user -> PeopleRow(user, onClick = { controller.openConversation(user) }) }
            } else {
                if (friendHits.isNotEmpty()) {
                    item(key = "fHead") { SectionTitle(w.yourFriends) }
                    items(friendHits, key = { "f" + it.uid }) { user -> PeopleRow(user, onClick = { controller.openConversation(user) }) }
                }
                item(key = "oHead") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { SectionTitle(w.onQeyf) }
                        if (found == null && q.length >= 2) {
                            CircularProgressIndicator(color = Ink, strokeWidth = 2.dp, modifier = Modifier.padding(end = 20.dp).size(16.dp))
                        }
                    }
                }
                when {
                    q.length < 2 -> item(key = "short") { Text(w.typeMore, color = TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
                    found != null && others.isEmpty() && friendHits.isEmpty() -> item(key = "none") {
                        EmptyPeople(QMusicIcons.Search, w.noOne(q), w.noOneNote)
                    }
                    else -> items(others, key = { "o" + it.uid }) { user ->
                        PeopleRow(user, onClick = { controller.openProfile(user) }) { FriendButton(controller, user, s) }
                    }
                }
            }
        }
    }
}

/** A way to start something (a group, scanning a code): a round icon, a title and a line about it. */
@Composable
private fun QuickRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, note: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(TickRead), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(note, color = TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A person in the lists of the new conversation: their picture, name, and their about line (or @username). */
@Composable
private fun PeopleRow(user: ChatUser, onClick: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        ChatAvatar(user, 48.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(user.name, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                user.about.takeIf { it.isNotBlank() } ?: ("@" + user.username),
                color = TextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
    }
}

/** Nothing to show yet: an icon in a soft circle, what is the matter, and what to do. */
@Composable
private fun EmptyPeople(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, note: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(DarkSurfaceVariant), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(title, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(note, color = TextSecondary, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

// ------------------------------------------------------------------ a conversation

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationPage(
    controller: ChatController,
    s: ChatStrings,
    me: ChatUser,
    other: ChatUser,
    shareables: () -> List<SharedItem>,
    onOpenShare: (SharedItem) -> Unit,
    onCall: ((ChatUser, Boolean) -> Unit)?,
    voicePlayer: VoicePlayer?,
) {
    val isGroup = other.isGroup
    // The last messages; scrolling up to the oldest shown asks for more.
    val limit = remember(other.uid) { kotlinx.coroutines.flow.MutableStateFlow(PAGE) }
    val messages by remember(other.uid) { controller.messages(other, limit) }.collectAsState(initial = null)
    val readAt by rememberLastKnown("readAt/" + other.uid, 0L) { controller.otherReadAt(other) }
    val deliveredAt by rememberLastKnown("deliveredAt/" + other.uid, 0L) { controller.otherDeliveredAt(other) }
    val readMarks by rememberLastKnown("readMarks/" + other.uid, emptyMap()) { controller.readMarks(other) }
    val deliveredMarks by rememberLastKnown("deliveredMarks/" + other.uid, emptyMap()) { controller.deliveredMarks(other) }
    val starredList by controller.starred.collectAsState()
    val ttl by remember(other.uid) { controller.ttl(other) }.collectAsState(initial = 0L)
    // Where the person had read up to when they opened it: the "unread" line goes there and stays.
    val openedReadAt = remember(other.uid) { controller.threadOf(other)?.takeIf { it.unreadCount > 0 }?.readAt ?: Long.MAX_VALUE }
    // The "unread" line marks what came before the chat was opened; it goes after a few seconds, or when the person writes.
    val openedAt = remember(other.uid) { Clock.System.now().toEpochMilliseconds() + 5_000 }
    var unreadLineOn by remember(other.uid) { mutableStateOf(openedReadAt != Long.MAX_VALUE) }
    LaunchedEffect(other.uid, unreadLineOn) {
        if (unreadLineOn) {
            kotlinx.coroutines.delay(8_000)
            unreadLineOn = false
        }
    }
    val threadsNow by controller.threads.collectAsState()
    val archivedNow by controller.archived.collectAsState()
    val secretNow by controller.secretThreads.collectAsState()
    val thread = remember(threadsNow, archivedNow, secretNow, other.uid) {
        val id = controller.chatIdWith(other)
        threadsNow?.firstOrNull { it.id == id } ?: archivedNow.firstOrNull { it.id == id } ?: secretNow.firstOrNull { it.id == id }
    }
    // End-to-end encryption: whether this conversation is encrypted (its key version known), and the secret space.
    val e2eWords = remember(ChatMusic.english) { E2eWords(ChatMusic.english) }
    val e2eTick by E2e.api.changes.collectAsState()
    val e2eReady by E2e.api.ready.collectAsState()
    val hasSecretPin by E2e.api.hasPin.collectAsState()
    val keyChangedFor by E2e.api.keyChanged.collectAsState()
    val convId = remember(other.uid) { controller.chatIdWith(other) }
    LaunchedEffect(convId) { convId?.let { E2e.api.watch(it) } }
    val encrypted = remember(e2eTick, convId) { convId?.let { E2e.api.version(it) } != null }
    val secretChat = thread?.secret == true
    if (secretChat) SecureScreen()
    LaunchedEffect(other.uid, e2eReady, messages?.isNotEmpty()) {
        if (e2eReady && !isAiBot(other.uid) && messages?.isNotEmpty() == true && (SecretSpace.encryptNewChats || secretChat)) {
            kotlinx.coroutines.delay(1_500)
            if (convId != null && E2e.api.version(convId) == null) controller.enableEncryption(other, quiet = true)
        }
    }
    val editingState = remember(other.uid) { mutableStateOf<ChatMessage?>(null) }
    var editing by editingState
    val selectedState = remember(other.uid) { mutableStateOf(setOf<String>()) }
    var selected by selectedState
    val emojiOpenState = remember { mutableStateOf(false) }
    var emojiOpen by emojiOpenState
    val infoForState = remember { mutableStateOf<ChatMessage?>(null) }
    var infoFor by infoForState
    val forwardingState = remember { mutableStateOf<List<ChatMessage>?>(null) }
    var forwarding by forwardingState
    val deletingState = remember { mutableStateOf<List<ChatMessage>?>(null) }
    var deleting by deletingState
    val muteDialogState = remember { mutableStateOf(false) }
    var muteDialog by muteDialogState
    val ttlDialogState = remember { mutableStateOf(false) }
    var ttlDialog by ttlDialogState
    val sharedListOpenState = remember { mutableStateOf(false) }
    var sharedListOpen by sharedListOpenState
    val pendingPhotosState = remember { mutableStateOf<List<PickedImage>?>(null) }
    var pendingPhotos by pendingPhotosState
    val sendViewOnceState = remember { mutableStateOf(false) }
    var sendViewOnce by sendViewOnceState
    val lockedState = remember(other.uid) { mutableStateOf(false) }
    var locked by lockedState
    val voicePreviewState = remember(other.uid) { mutableStateOf<PickedFile?>(null) }
    var voicePreview by voicePreviewState
    var lastVoiceMsgId by remember(other.uid) { mutableStateOf<String?>(null) }
    var sessionPlayed by remember { mutableStateOf<Set<String>>(emptySet()) }
    val activeVoiceUrl by (voicePlayer?.active ?: remember { kotlinx.coroutines.flow.MutableStateFlow<String?>(null) }).collectAsState()
    val playingVoiceUrl by (voicePlayer?.playing ?: remember { kotlinx.coroutines.flow.MutableStateFlow<String?>(null) }).collectAsState()
    val voiceProgress by (voicePlayer?.progress ?: remember { kotlinx.coroutines.flow.MutableStateFlow(0f) }).collectAsState()
    val voiceSpeed by (voicePlayer?.speed ?: remember { kotlinx.coroutines.flow.MutableStateFlow(1f) }).collectAsState()
    val voiceEarpiece by (voicePlayer?.earpiece ?: remember { kotlinx.coroutines.flow.MutableStateFlow(false) }).collectAsState()
    val playerPlayed by (voicePlayer?.played ?: remember { kotlinx.coroutines.flow.MutableStateFlow<Set<String>>(emptySet()) }).collectAsState()
    val playedVoices = remember(playerPlayed, sessionPlayed) { playerPlayed + sessionPlayed }
    LaunchedEffect(playingVoiceUrl) {
        val url = playingVoiceUrl ?: return@LaunchedEffect
        if (url !in sessionPlayed) sessionPlayed = sessionPlayed + url
    }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val sounds = rememberChatSounds()
    // The last message heard here: a new one after it plays the send or arrive sound (not the first load).
    var lastHeard by remember(other.uid) { mutableStateOf<String?>(null) }
    // Only what comes after the chat was opened makes a sound: messages that were already there (still loading in
    // when it opens) are quiet.
    val soundsFrom = remember(other.uid) { controller.serverNow() }
    val pollVotes by remember(other.uid) { controller.pollVotes(other) }.collectAsState(initial = emptyMap())
    val pollDialogState = remember { mutableStateOf(false) }
    var pollDialog by pollDialogState
    val eventDialogState = remember { mutableStateOf(false) }
    var eventDialog by eventDialogState
    val locationChoiceState = remember { mutableStateOf(false) }
    var locationChoice by locationChoiceState
    val liveDurationState = remember { mutableStateOf(0L) }
    var liveDuration by liveDurationState
    var liveMapFocus by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    val votersForState = remember { mutableStateOf<ChatMessage?>(null) }
    var votersFor by votersForState
    val reactionsForState = remember { mutableStateOf<ChatMessage?>(null) }
    var reactionsFor by reactionsForState
    val saveContact = rememberContactSaver()
    val shareTextFile = rememberTextFileShare()
    val exportScope = androidx.compose.runtime.rememberCoroutineScope()
    val pickContact = rememberContactPicker { contact -> controller.sendContact(other, contact) }
    val groupCalls = controller.groupCalls
    val callPeople by remember(other.uid) { if (other.isGroup) controller.groupCallParticipants(other) else kotlinx.coroutines.flow.flowOf(emptyList()) }.collectAsState(initial = emptyList())
    val group by remember(other.uid) { if (isGroup) controller.group(other) else kotlinx.coroutines.flow.flowOf(null) }.collectAsState(initial = null)
    val memberNames = remember(group) { group?.members?.associate { it.user.uid to it.user.name }.orEmpty() }
    val memberUsers = remember(group) { group?.members?.associate { it.user.uid to it.user }.orEmpty() }
    val title = group?.name ?: other.name
    val blocked by controller.blocked.collectAsState()
    val isBlocked = !isGroup && other.uid in blocked
    val rawPins by rememberLastKnown("pins/" + other.uid, emptyList()) { controller.pinned(other) }
    val pins = rawPins.filter { it.expireAt == 0L || it.expireAt > controller.serverNow() }
    val openedMap by remember(other.uid) { controller.opened(other) }.collectAsState(initial = emptyMap())
    val iAmAdmin = group?.members?.any { it.user.uid == me.uid && it.admin } == true
    // A group where only admins write: the box gives way to a note for everyone else.
    val writeLocked = isGroup && group?.settings?.sendAdmins == true && !iAmAdmin
    val canPin = !isGroup || group?.settings?.editAdmins != true || iAmAdmin
    val viewOnceOpenState = remember { mutableStateOf<ChatMessage?>(null) }
    var viewOnceOpen by viewOnceOpenState
    val reportingState = remember { mutableStateOf(false) }
    var reporting by reportingState
    val schedulingState = remember { mutableStateOf(false) }
    var scheduling by schedulingState
    val scheduledOpenState = remember { mutableStateOf(false) }
    var scheduledOpen by scheduledOpenState
    val allScheduled by ScheduledMessages.all.collectAsState()
    val scheduledHere = remember(allScheduled, other.uid) { allScheduled.filter { it.peer.uid == other.uid }.sortedBy { it.at } }
    val transcripts by controller.transcripts.collectAsState()
    val translations by controller.translations.collectAsState()
    // In an encrypted chat, once per visit: the message leaves the phone for this (it is said first).
    val aiAgreedState = remember(other.uid) { mutableStateOf(false) }
    var aiAgreed by aiAgreedState
    val aiPendingState = remember { mutableStateOf<(() -> Unit)?>(null) }
    var aiPending by aiPendingState
    val aiAsk: (Boolean, () -> Unit) -> Unit = { sealed, run -> if (!sealed || aiAgreed) run() else aiPending = run }
    // Who is named with @ in the box, by the name written for them.
    var mentionNames by remember(other.uid) { mutableStateOf(mapOf<String, String>()) }
    // What was left unsent here last time comes back into the box.
    val draftId = remember(other.uid) { controller.chatIdWith(other) ?: other.uid }
    val textState = remember(other.uid) { mutableStateOf(ChatDrafts.get(draftId)) }
    var text by textState
    // Kept as it is written (not on leaving only: the app may be closed from the recent apps).
    LaunchedEffect(draftId) {
        androidx.compose.runtime.snapshotFlow { text }.collect { typed: String -> if (editing == null) ChatDrafts.set(draftId, typed) }
    }
    var menu by remember { mutableStateOf(false) }
    var wallpaperDialog by remember { mutableStateOf(false) }
    var pinTarget by remember { mutableStateOf<ChatMessage?>(null) }
    val attachState = remember { mutableStateOf(false) }
    var attach by attachState
    val replyToState = remember(other.uid) { mutableStateOf<ChatMessage?>(null) }
    var replyTo by replyToState
    // Answering a message (pulled to the right, or from its menu) puts the cursor in the box and opens the keyboard.
    val inputFocus = remember { FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(replyTo?.id) {
        if (replyTo != null) {
            runCatching { inputFocus.requestFocus() }
            keyboard?.show()
        }
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val viewingState = remember(other.uid) { mutableStateOf<PhotoViewState?>(null) }
    var viewing by viewingState
    val videoOpenState = remember(other.uid) { mutableStateOf<VideoViewState?>(null) }
    var videoOpen by videoOpenState
    val pendingVideoState = remember(other.uid) { mutableStateOf<PickedFile?>(null) }
    var pendingVideo by pendingVideoState
    val claudeOnly by controller.claudeState.collectAsState()
    val antigravityState by controller.antigravityState.collectAsState()
    var modelMenu by remember { mutableStateOf(false) }
    // Either assistant's own conversation (Claude or Antigravity): no calls, polls, games or encryption there.
    val isClaude = isAiBot(other.uid)
    val botColor = aiBotColor(other.uid)
    val claudeState = if (other.uid == ANTIGRAVITY_BOT_UID) antigravityState else claudeOnly
    val quoted: () -> ChatReply? = { replyTo?.let { ChatReply(it.id, it.from, quoteText(it, s.english), replyThumbOf(it)) } }
    // Picked photos are shown first (caption, edits), then sent.
    val sendPhotos: (List<PickedImage>) -> Unit = { photos -> if (photos.isNotEmpty()) pendingPhotos = photos }
    val sendPicked: (PickedFile?) -> Unit = { file ->
        if (file != null) {
            controller.sendFile(other, file, text, quoted())
            text = ""
            replyTo = null
        }
    }
    val pickPhoto = rememberImagePicker { sendPhotos(it) }
    val takePhoto = rememberCamera { photo -> photo?.let { sendPhotos(listOf(it)) } }
    val pickVideo = rememberFilePicker(video = true) { file -> if (file != null) pendingVideo = file }
    val pickFile = rememberFilePicker(video = false, onPicked = sendPicked)
    val openFile = rememberAttachmentOpener()
    // Everyone's live location in this conversation (their cards follow it).
    val liveHere by remember(other.uid) {
        controller.chatIdWith(other)?.let { LiveShare.watch(it) } ?: kotlinx.coroutines.flow.flowOf(emptyMap())
    }.collectAsState(initial = emptyMap())
    // A live location: where the phone is now first (its card), then it keeps sharing.
    val pickLiveLocation = rememberLocationPicker(
        onPicked = { place -> controller.shareLiveLocation(other, place, liveDuration) },
        onError = { problem ->
            controller.reportError(
                when (problem) {
                    "permission" -> s.locationDenied
                    "off" -> s.locationOff
                    else -> s.locationNone
                },
            )
        },
    )
    val pickLocation = rememberLocationPicker(
        onPicked = { place -> controller.sendLocation(other, place) },
        onError = { why ->
            controller.reportError(
                when (why) {
                    "off" -> s.locationOff
                    "permission" -> s.locationDenied
                    else -> s.locationNone
                },
            )
        },
    )

    // Voice messages: hold the microphone to record, let go to send, slide left to throw it away, slide up to lock.
    val recorder = rememberVoiceRecorder()
    val askMic = rememberCallPermissions()
    val micReadyState = remember { mutableStateOf(false) }
    var micReady by micReadyState
    val recordingSinceState = remember(other.uid) { mutableStateOf<Long?>(null) }
    var recordingSince by recordingSinceState
    val cancellingState = remember(other.uid) { mutableStateOf(false) }
    var cancelling by cancellingState
    val elapsedState = remember(other.uid) { mutableStateOf(0L) }
    var elapsed by elapsedState
    val level by (recorder?.level ?: remember { kotlinx.coroutines.flow.MutableStateFlow(0f) }).collectAsState()
    val recPaused by (recorder?.paused ?: remember { kotlinx.coroutines.flow.MutableStateFlow(false) }).collectAsState()
    LaunchedEffect(recordingSince, recPaused) {
        if (recordingSince == null) {
            elapsed = 0L
            return@LaunchedEffect
        }
        if (recPaused) return@LaunchedEffect
        var last = Clock.System.now().toEpochMilliseconds()
        while (true) {
            kotlinx.coroutines.delay(150)
            val now = Clock.System.now().toEpochMilliseconds()
            elapsed += (now - last).coerceAtLeast(0L)
            last = now
        }
    }

    val togetherState by (controller.together?.active ?: remember { kotlinx.coroutines.flow.MutableStateFlow<TogetherState?>(null) }).collectAsState()
    val games by remember(other.uid) { controller.games(other) }.collectAsState(initial = emptyMap())
    var gamePickerOpen by remember(other.uid) { mutableStateOf(false) }
    var openGameId by remember(other.uid) { mutableStateOf<String?>(null) }
    var searching by remember(other.uid) { mutableStateOf(false) }
    var query by remember(other.uid) { mutableStateOf("") }
    var matchIndex by remember(other.uid) { mutableStateOf(0) }

    val presence by rememberLastKnown("presence/" + other.uid, null) { controller.presence(other) }
    val typing by remember(other.uid) { controller.typing(other) }.collectAsState(initial = false)
    val recordingThem by remember(other.uid) { controller.recording(other) }.collectAsState(initial = false)
    DisposableEffect(other.uid) { onDispose { controller.stopRecordingIfAny(other) } }
    val reactions by rememberLastKnown("reactions/" + other.uid, emptyMap()) { controller.reactions(other) }
    val assist by remember(other.uid) { controller.assist(other) }.collectAsState(initial = null)
    DisposableEffect(other.uid) {
        onDispose {
            controller.stopTyping(other)
            voicePlayer?.stop()
            recorder?.cancel()
            voicePreview?.let { recorder?.discardPreview(it) }
        }
    }
    // Auto-play the next consecutive voice message when one ends naturally.
    val latestMessages by androidx.compose.runtime.rememberUpdatedState(messages)
    val latestPreview by androidx.compose.runtime.rememberUpdatedState(voicePreview)
    LaunchedEffect(voicePlayer, other.uid) {
        val player = voicePlayer ?: return@LaunchedEffect
        player.completed.collect { finishedUrl ->
            if (latestPreview != null) return@collect
            val list = latestMessages ?: return@collect
            val idx = lastVoiceMsgId?.let { id -> list.indexOfFirst { it.id == id && it.attachment?.url == finishedUrl } }?.takeIf { it >= 0 }
                ?: list.indexOfLast { it.attachment?.kind == AttachmentKind.VOICE && it.attachment.url == finishedUrl }
            if (idx < 0) return@collect
            val next = list.drop(idx + 1).firstOrNull { !it.system && !it.deleted }
            if (next?.attachment?.kind == AttachmentKind.VOICE && next.progress == null) {
                lastVoiceMsgId = next.id
                player.toggle(next.attachment.url)
            }
        }
    }

    val chatId = controller.chatIdWith(other)
    DisposableEffect(chatId) {
        ChatPresence.openChatId = chatId
        chatId?.let { ChatPresence.onOpened?.invoke(it) }
        onDispose { if (ChatPresence.openChatId == chatId) ChatPresence.openChatId = null }
    }
    // What arrives while the conversation is open counts as read.
    LaunchedEffect(messages?.lastOrNull()?.id) {
        val last = messages?.lastOrNull()
        if (last != null && last.from != me.uid) controller.markRead(other)
    }

    // The rows newest first (the list is drawn from the bottom), and the messages the search finds, newest first.
    val rows = remember(messages, unreadLineOn) { messages?.let { withDays(it, if (unreadLineOn) openedReadAt else Long.MAX_VALUE, me.uid, openedAt).asReversed() } }
    val deletedIds = remember(messages) { messages.orEmpty().filter { it.deleted }.mapTo(HashSet()) { it.id } }
    val selectedMessages = remember(messages, selected) { messages.orEmpty().filter { it.id in selected } }
    val starredIds = remember(starredList, chatId) { starredList.filter { it.chatId == chatId }.map { it.messageId }.toSet() }
    // In a group a message is read when every other member read it (delivered likewise).
    val others = remember(group, me.uid) { group?.members?.map { it.user.uid }?.filter { it != me.uid && !isAiBot(it) }.orEmpty() }
    fun readByAll(at: Long) = others.isNotEmpty() && others.all { (readMarks[it] ?: 0L) >= at }
    fun deliveredToAll(at: Long) = others.isNotEmpty() && others.all { maxOf(readMarks[it] ?: 0L, deliveredMarks[it] ?: 0L) >= at }
    // A tapped quote: the list goes to the message answered (fetching older ones when needed).
    // Opened from a search: straight to the message found.
    var jumpTo by remember { mutableStateOf(controller.takeJump(other)) }
    var flash by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(flash) {
        if (flash != null) {
            kotlinx.coroutines.delay(1600)
            flash = null
        }
    }
    LaunchedEffect(jumpTo, rows) {
        val target = jumpTo ?: return@LaunchedEffect
        val index = rows?.indexOfFirst { it is ListRow.Message && it.m.id == target } ?: -1
        if (index >= 0) {
            listState.animateScrollToItem(index)
            jumpTo = null
            flash = target
        } else if ((messages?.size ?: 0) >= limit.value && limit.value < 5_000) {
            limit.value += PAGE
        } else {
            jumpTo = null
        }
    }
    // Near the oldest message shown: more come.
    LaunchedEffect(listState, messages?.size) {
        androidx.compose.runtime.snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
            val total = rows?.size ?: 0
            if (total > 0 && last >= total - 6 && (messages?.size ?: 0) >= limit.value) limit.value += PAGE
        }
    }
    val mineSelected = selectedMessages.isNotEmpty() && selectedMessages.all { it.from == me.uid }
    val matches = remember(messages, query) {
        val q = query.trim()
        if (q.length < 2) emptyList() else messages.orEmpty().filter { !it.system && it.text.contains(q, ignoreCase = true) }.asReversed()
    }
    val current = matches.getOrNull(matchIndex.coerceAtMost((matches.size - 1).coerceAtLeast(0)))
    LaunchedEffect(current?.id) {
        val target = current ?: return@LaunchedEffect
        val index = rows?.indexOfFirst { it is ListRow.Message && it.m.id == target.id } ?: -1
        if (index >= 0) listState.animateScrollToItem(index)
    }

    if (selected.isNotEmpty()) PlatformBackHandler(enabled = true) { selected = emptySet() }
    // Held: the message picked, with the reactions over it until something else is done.
    var reactFor by remember { mutableStateOf<String?>(null) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(selected) {
        if (reactFor != null && selected != setOf(reactFor)) reactFor = null
        if (menuFor != null && menuFor !in selected) menuFor = null
    }
    if (emojiOpen) PlatformBackHandler(enabled = true) { emojiOpen = false }
    if (attach) PlatformBackHandler(enabled = true) { attach = false }
    Column(Modifier.fillMaxSize().imePadding()) {
        if (selected.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { selected = emptySet() }) { Icon(QMusicIcons.Close, contentDescription = com.qmusic.ui.A11y.close, tint = Ink) }
                Text("${selected.size}", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp).weight(1f))
                val one = selectedMessages.singleOrNull()
                if (one != null && !one.deleted && !one.system) {
                    IconButton(onClick = { replyTo = one; selected = emptySet() }) { Icon(QMusicIcons.Reply, contentDescription = s.reply, tint = TextPrimary, modifier = Modifier.size(22.dp)) }
                }
                IconButton(onClick = {
                    val chatName = title
                    val allStarred = selectedMessages.all { it.id in starredIds }
                    selectedMessages.forEach { m -> controller.setStarred(other, m, if (m.from == me.uid) me.name else memberNames[m.from] ?: other.name, chatName, !allStarred) }
                    selected = emptySet()
                }) { Icon(QMusicIcons.Star, contentDescription = s.star, tint = TextPrimary, modifier = Modifier.size(22.dp)) }
                IconButton(onClick = { deleting = selectedMessages }) { Icon(QMusicIcons.Trash, contentDescription = s.deleteMessage, tint = TextPrimary, modifier = Modifier.size(22.dp)) }
                if (selectedMessages.any { it.text.isNotEmpty() }) {
                    IconButton(onClick = {
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(selectedMessages.sortedBy { it.at }.filter { it.text.isNotEmpty() }.joinToString("\n") { it.text }))
                        controller.reportInfo(s.copied)
                        selected = emptySet()
                    }) { Icon(QMusicIcons.Copy, contentDescription = s.copy, tint = TextPrimary, modifier = Modifier.size(22.dp)) }
                }
                if (!secretChat && selectedMessages.none { it.viewOnce || it.locked }) {
                    IconButton(onClick = { forwarding = selectedMessages.filter { !it.deleted } }) { Icon(QMusicIcons.Forward, contentDescription = s.forward, tint = TextPrimary, modifier = Modifier.size(22.dp)) }
                }
                // One picked: the rest of what can be done with it (info, edit, pin...).
                if (one != null) IconButton(onClick = { menuFor = one.id }) { Icon(QMusicIcons.More, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(22.dp)) }
            }
        } else
        TopBar(
            title = title,
            onBack = { controller.pop() },
            leading = {
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { if (isGroup) controller.openGroupInfo(other) else controller.openProfile(other) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChatAvatar(other.copy(name = title), 38.dp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(title, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            if (encrypted) Icon(QMusicIcons.Lock, contentDescription = e2eWords.encrypted, tint = TextSecondary, modifier = Modifier.padding(start = 5.dp).size(13.dp))
                            if (!isGroup) UserBadge(other.uid, compact = true, modifier = Modifier.padding(start = 5.dp))
                        }
                        val seen = presence
                        // A group: how many of the others are here now (as on WhatsApp), else who is in it.
                        val onlineInGroup by remember(group?.joined?.size, group?.id) {
                            val others = group?.joined?.map { it.user }?.filter { it.uid != me.uid && !isAiBot(it.uid) }.orEmpty()
                            if (!isGroup || others.isEmpty()) {
                                kotlinx.coroutines.flow.flowOf(0)
                            } else {
                                kotlinx.coroutines.flow.combine(others.map { controller.presence(it) }) { all -> all.count { it?.online == true } }
                            }
                        }.collectAsState(initial = 0)
                        val status = when {
                            recordingThem -> s.recordingVoice
                            typing -> s.typing
                            isGroup && onlineInGroup > 0 -> if (s.english) "$onlineInGroup online" else "$onlineInGroup kişi çevrimiçi"
                            isGroup -> group?.joined?.joinToString(", ") { if (it.user.uid == me.uid) s.you else it.user.name.substringBefore(' ') }.orEmpty()
                            seen?.online == true -> s.online
                            seen != null && seen.lastSeen > 0 -> s.lastSeen + " " + seenLabel(seen.lastSeen, s)
                            else -> "@" + other.username
                        }
                        if (isClaude && claudeState != null && !typing) {
                            // The model answering now; a tap picks another.
                            Box {
                                Row(
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { modelMenu = true }.padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(claudeState!!.label, color = botColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    Icon(QMusicIcons.ChevronDown, contentDescription = null, tint = botColor, modifier = Modifier.size(14.dp))
                                }
                                DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }, containerColor = DarkSurfaceVariant) {
                                    aiBotModels(other.uid).forEach { model ->
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(
                                                        aiModelTitle(other.uid, model),
                                                        color = if (claudeState?.model == model) botColor else TextPrimary,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                    Text(modelBlurb(model, s), color = TextSecondary, fontSize = 12.sp)
                                                }
                                            },
                                            onClick = {
                                                modelMenu = false
                                                controller.setClaudeModel(model, other.uid)
                                            },
                                        )
                                    }
                                }
                            }
                        } else if (status.isNotEmpty()) {
                            Text(status, color = if (typing || seen?.online == true) TextPrimary else TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        // What they play now; a tap plays it here.
                        val playingNow = rememberListening("conversation", if (isGroup || isClaude) emptySet() else setOf(other.uid))[other.uid]
                        if (playingNow != null && !typing && !recordingThem) ListeningLine(playingNow) { onOpenShare(playingNow) }
                    }
                }
            },
            actions = {
                if (onCall != null && !isBlocked && !isClaude && !isGroup) {
                    IconButton(onClick = { onCall(other, true) }) { Icon(QMusicIcons.Camera, contentDescription = s.callVideo, tint = Ink) }
                    IconButton(onClick = { onCall(other, false) }) { Icon(QMusicIcons.Phone, contentDescription = s.callVoice, tint = Ink) }
                }
                if (isGroup && groupCalls != null) {
                    val startGroupCall: (Boolean) -> Unit = { video ->
                        if (!controller.admin.featureEnabled { it.calls }) {
                            controller.reportInfo(if (s.english) "Calls are temporarily disabled" else "Aramalar geçici olarak kapalı")
                        } else if (callPeople.size >= MAX_GROUP_CALL) {
                            controller.reportError(s.groupCallFull)
                        } else {
                            askMic(video) { granted -> if (granted) groupCalls.join(other.copy(name = title), video) else controller.reportError(s.callPermission) }
                        }
                    }
                    IconButton(onClick = { startGroupCall(true) }) { Icon(QMusicIcons.Camera, contentDescription = s.callVideo, tint = Ink) }
                    IconButton(onClick = { startGroupCall(false) }) { Icon(QMusicIcons.Phone, contentDescription = s.callVoice, tint = Ink) }
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(QMusicIcons.More, contentDescription = null, tint = Ink) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = DarkSurfaceVariant) {
                        if (isGroup) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(QMusicIcons.Group, null, tint = Ink) },
                                text = { Text(s.groupInfo, color = TextPrimary) },
                                onClick = { menu = false; controller.openGroupInfo(other) },
                            )
                        }
                        DropdownMenuItem(
                            leadingIcon = { Icon(QMusicIcons.Search, null, tint = Ink) },
                            text = { Text(s.searchMessages, color = TextPrimary) },
                            onClick = { menu = false; searching = true },
                        )
                        val muted = thread?.muted(Clock.System.now().toEpochMilliseconds()) == true
                        DropdownMenuItem(
                            leadingIcon = { Icon(if (muted) QMusicIcons.Bell else QMusicIcons.VolumeMute, null, tint = Ink) },
                            text = { Text(if (muted) s.unmute else s.mute, color = TextPrimary) },
                            onClick = { menu = false; if (muted) controller.setMuted(other, 0L) else muteDialog = true },
                        )
                        if (!isClaude) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(QMusicIcons.Timer, null, tint = Ink) },
                                text = { Text(s.disappearing + if (ttl > 0) " · " + ttlLabel(ttl, s) else "", color = TextPrimary) },
                                onClick = { menu = false; ttlDialog = true },
                            )
                        }
                        if (chatId != null) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(QMusicIcons.Samples, null, tint = Ink) },
                                text = { Text(s.chatWallpaper, color = TextPrimary) },
                                onClick = { menu = false; wallpaperDialog = true },
                            )
                        }
                        if (!isClaude) {
                            val options = remember(menu) { if (menu) shareables() else emptyList() }
                            options.forEach { item ->
                                val song = item.kind == ShareKind.SONG
                                DropdownMenuItem(
                                    leadingIcon = { Icon(if (song) QMusicIcons.Headphones else QMusicIcons.VideoPlay, null, tint = ClaudeCoral) },
                                    text = {
                                        Column {
                                            Text(if (song) s.listenTogether else s.watchTogether, color = TextPrimary, fontSize = 14.sp)
                                            Text(item.title, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    },
                                    onClick = {
                                        menu = false
                                        controller.startTogether(other, item, if (song) s.togetherInviteSong else s.togetherInviteVideo)
                                    },
                                )
                            }
                            DropdownMenuItem(
                                leadingIcon = { Icon(QMusicIcons.Queue, null, tint = Ink) },
                                text = { Text(ChatMusic.words().sharedList, color = TextPrimary) },
                                onClick = { menu = false; sharedListOpen = true },
                            )
                        }
                        if (!isClaude && !encrypted) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(QMusicIcons.Lock, null, tint = Ink) },
                                text = { Text(e2eWords.encrypt, color = TextPrimary) },
                                onClick = { menu = false; controller.enableEncryption(other) },
                            )
                        }
                        if (encrypted && !isGroup) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(QMusicIcons.Lock, null, tint = Ink) },
                                text = { Text(e2eWords.safetyCode, color = TextPrimary) },
                                onClick = { menu = false; controller.push(ChatRoute.SafetyCode(other)) },
                            )
                        }
                        thread?.let { t ->
                            if (!t.secret) {
                                DropdownMenuItem(
                                    text = { Text(if (t.locked) s.unlockChat else s.lockChat, color = TextPrimary) },
                                    onClick = { menu = false; controller.setLocked(t, !t.locked) },
                                )
                            }
                            // Into the secret space (once it is set up), or back out (a secret group stays in it).
                            if (!isClaude && (t.secret || hasSecretPin) && !(t.secret && isGroup)) {
                                DropdownMenuItem(
                                    text = { Text(if (t.secret) e2eWords.takeOut else e2eWords.moveIn, color = TextPrimary) },
                                    onClick = {
                                        menu = false
                                        controller.setSecret(t, !t.secret)
                                        if (!t.secret) controller.pop()
                                    },
                                )
                            }
                        }
                        if (!secretChat) DropdownMenuItem(
                            text = { Text(s.exportChat, color = TextPrimary) },
                            onClick = {
                                menu = false
                                controller.reportInfo(s.exporting)
                                exportScope.launch {
                                    val body = controller.exportText(other, me, s)
                                    if (body.isNotEmpty()) shareTextFile("Nuvelo - " + title.take(40) + ".txt", body)
                                }
                            },
                        )
                        if (!isClaude) {
                            DropdownMenuItem(
                                text = { Text(s.report, color = Color(0xFFE57373)) },
                                onClick = { menu = false; reporting = true },
                            )
                        }
                        if (!isGroup) {
                            DropdownMenuItem(
                                text = { Text(if (isBlocked) s.unblock else s.block, color = TextPrimary) },
                                onClick = {
                                    menu = false
                                    controller.setBlocked(other, !isBlocked)
                                },
                            )
                        }
                    }
                }
            },
        )
        if (!isGroup && other.uid in keyChangedFor) {
            Row(
                Modifier.fillMaxWidth().background(DarkSurfaceVariant).clickable { controller.push(ChatRoute.SafetyCode(other)) }.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(QMusicIcons.Lock, contentDescription = null, tint = Color(0xFFFFB74D), modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(10.dp))
                Text(e2eWords.keyChanged(title.substringBefore(' ')), color = TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                IconButton(onClick = { E2e.api.dismissKeyChange(other.uid) }) { Icon(QMusicIcons.Close, contentDescription = com.qmusic.ui.A11y.close, tint = TextSecondary, modifier = Modifier.size(18.dp)) }
            }
        }
        if (pins.isNotEmpty() && !searching) PinnedBar(pins, s, other, controller, canPin) { jumpTo = it }
        if (searching) {
            val searchFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { searchFocus.requestFocus() } }
            PlatformBackHandler(enabled = true) { searching = false; query = "" }
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Field(query, { query = it; matchIndex = 0 }, s.searchMessages, modifier = Modifier.weight(1f).focusRequester(searchFocus))
                Text(
                    if (query.trim().length < 2) "" else if (matches.isEmpty()) s.noResults else "${matchIndex + 1}/${matches.size}",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                IconButton(enabled = matchIndex < matches.size - 1, onClick = { matchIndex++ }) { Icon(QMusicIcons.ChevronUp, contentDescription = com.qmusic.ui.A11y.previous, tint = Ink) }
                IconButton(enabled = matchIndex > 0, onClick = { matchIndex-- }) { Icon(QMusicIcons.ChevronDown, contentDescription = com.qmusic.ui.A11y.next, tint = Ink) }
                IconButton(onClick = { searching = false; query = "" }) { Icon(QMusicIcons.Close, contentDescription = com.qmusic.ui.A11y.close, tint = TextSecondary) }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(BorderSubtle))
        togetherState?.takeIf { it.chatId == chatId }?.let { state ->
            TogetherBanner(state, s, onOpen = { onOpenShare(state.item) }, onLeave = { controller.together?.leave() })
        }
        if (!isClaude) {
            com.qmusic.ui.chat.games.ActiveGameBanner(games, me.uid, controller.serverNow(), s) { openGameId = it }
        }
        val inThisCall = groupCalls?.state?.collectAsState()?.value?.group?.uid == other.uid
        if (isGroup && groupCalls != null && callPeople.isNotEmpty() && !inThisCall) {
            GroupCallBanner(callPeople, s) {
                if (callPeople.size >= MAX_GROUP_CALL) controller.reportError(s.groupCallFull)
                else askMic(true) { granted -> if (granted) groupCalls.join(other.copy(name = title), true) else controller.reportError(s.callPermission) }
            }
        }
        val activeVoiceMsg = remember(activeVoiceUrl, messages, lastVoiceMsgId) {
            val url = activeVoiceUrl ?: return@remember null
            val list = messages ?: return@remember null
            lastVoiceMsgId?.let { id -> list.firstOrNull { it.id == id && it.attachment?.url == url } }
                ?: list.lastOrNull { it.attachment?.kind == AttachmentKind.VOICE && it.attachment.url == url }
        }
        val activeVoiceOffscreen by remember(activeVoiceMsg?.id, listState) {
            androidx.compose.runtime.derivedStateOf {
                val msg = activeVoiceMsg ?: return@derivedStateOf false
                val layout = listState.layoutInfo
                if (layout.visibleItemsInfo.isEmpty()) return@derivedStateOf false
                layout.visibleItemsInfo.none { it.key == msg.id }
            }
        }
        if (activeVoiceMsg != null && activeVoiceOffscreen && voicePreview == null) {
            val att = activeVoiceMsg.attachment
            if (att != null) {
                val senderLabel = if (activeVoiceMsg.from == me.uid) s.you else memberNames[activeVoiceMsg.from] ?: title
                MiniVoiceBar(
                    sender = senderLabel,
                    durationMs = att.durationMs,
                    progress = voiceProgress,
                    playing = playingVoiceUrl == att.url,
                    speed = voiceSpeed,
                    earpiece = voiceEarpiece,
                    s = s,
                    onToggle = { voicePlayer?.toggle(att.url) },
                    onCycleSpeed = { voicePlayer?.cycleSpeed() },
                    onJump = { jumpTo = activeVoiceMsg.id },
                    onClose = { voicePlayer?.stop() },
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val wallpaperIndex by controller.wallpaper.collectAsState()
            ChatWallpaperBackdrop(chatId, wallpaperIndex)
            val list = messages
            val shown = rows
            if (list == null || shown == null) {
                Centered { CircularProgressIndicator(color = Ink, strokeWidth = 2.dp) }
            } else {
                // A new message: ours always comes into view; theirs only when we are at the bottom already (reading
                // further up, the place is kept).
                val newest = list.lastOrNull()
                var newBelow by remember { mutableStateOf(0) }
                LaunchedEffect(newest?.id) {
                    if (newest != null) {
                        val before = lastHeard
                        lastHeard = newest.id
                        if (before != null && before != newest.id && !newest.system && (newest.pending || newest.at > soundsFrom)) {
                            sounds?.play(if (newest.from == me.uid) SoundKind.SEND else SoundKind.RECEIVE)
                        }
                    }
                    if (newest != null && (newest.from == me.uid || listState.firstVisibleItemIndex <= 1)) {
                        listState.animateScrollToItem(0)
                        newBelow = 0
                    } else if (newest != null) {
                        newBelow++
                    }
                }
                // Opened with unread messages: the list starts at the unread line, not at the bottom.
                LaunchedEffect(shown.isNotEmpty()) {
                    val line = shown.indexOfFirst { it is ListRow.Unread }
                    if (line > 3) listState.scrollToItem(line, -200)
                }
                // They are writing (or recording): a bubble at the very bottom, as on WhatsApp; seen at once when the
                // person is at the bottom of the conversation.
                val typingBubble = (typing || recordingThem) && !isAiBot(other.uid)
                LaunchedEffect(typingBubble) {
                    if (typingBubble && listState.firstVisibleItemIndex <= 1) listState.animateScrollToItem(0)
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    reverseLayout = true,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    if (typingBubble) {
                        item(key = "typing") {
                            androidx.compose.foundation.layout.Box(
                                Modifier.animateItem(
                                    fadeInSpec = androidx.compose.animation.core.tween(180),
                                    fadeOutSpec = androidx.compose.animation.core.tween(150),
                                ),
                            ) { TypingBubble(recording = recordingThem) }
                        }
                    }
                    itemsIndexed(shown, key = { _, it -> it.key }) { index, row ->
                        // Comes in fading, and slides to its new place when the list changes.
                        androidx.compose.foundation.layout.Box(Modifier.animateItem(fadeInSpec = androidx.compose.animation.core.tween(220, easing = com.qmusic.ui.motion.Motion.EmphasizedDecelerate), placementSpec = androidx.compose.animation.core.spring(stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow), fadeOutSpec = androidx.compose.animation.core.tween(150))) {
                        when (row) {
                            is ListRow.Day -> Text(
                                dayLabel(row.at, s),
                                color = TextMuted,
                                fontSize = 12.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            )
                            is ListRow.Unread -> Text(
                                "${row.count} ${s.unreadMessages}",
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).background(DarkSurfaceVariant).padding(vertical = 6.dp),
                            )
                            is ListRow.Message -> Column {
                                val mine = row.m.from == me.uid
                                val m = row.m
                                Bubble(
                                    m = row.m,
                                    mine = mine,
                                    read = if (isGroup) readByAll(row.m.at) else row.m.at <= readAt,
                                    delivered = if (isGroup) deliveredToAll(row.m.at) else row.m.at <= maxOf(deliveredAt, readAt),
                                    starred = m.id in starredIds,
                                    selecting = selected.isNotEmpty(),
                                    selected = m.id in selected,
                                    onToggleSelect = { selected = if (m.id in selected) selected - m.id else selected + m.id },
                                    onStartSelect = { if (!m.failed) { selected = setOf(m.id); reactFor = m.id } },
                                    reactBar = reactFor == m.id && selected == setOf(m.id),
                                    showMenu = menuFor == m.id,
                                    onMenuClosed = { menuFor = null; selected = emptySet() },
                                    transcript = transcripts.containsKey(m.id) to transcripts[m.id],
                                    onTranscribe = { aiAsk(encrypted) { controller.transcribe(m, s) } },
                                    translation = translations.containsKey(m.id) to translations[m.id],
                                    onTranslate = if (fromClaudeId(m.from)) null else ({ aiAsk(encrypted) { controller.translate(m, s) } }),
                                    onSpeak = { aiAsk(encrypted) { controller.speak(m, s) } },
                                    onCopy = {
                                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(m.text))
                                        controller.reportInfo(s.copied)
                                    },
                                    onForward = if (m.viewOnce || secretChat || m.locked) null else ({ forwarding = listOf(m) }),
                                    pinned = pins.any { it.messageId == m.id },
                                    onPin = if (canPin && !m.deleted && !m.pending && !m.failed) ({
                                        if (pins.any { it.messageId == m.id }) controller.pin(other, m, quoteText(m, s.english), false)
                                        else pinTarget = m
                                    }) else null,
                                    openedOnce = if (mine) openedMap[m.id].orEmpty().any { it != me.uid } else me.uid in openedMap[m.id].orEmpty(),
                                    onOpenOnce = { viewOnceOpen = m },
                                    mentionsMe = me.uid in m.mentions,
                                    onEdit = if (mine && !m.deleted && m.attachment == null && m.images.isEmpty() && m.share == null && m.text.isNotEmpty() && !m.pending && !m.failed) {
                                        { editing = m; text = m.text; replyTo = null }
                                    } else null,
                                    onStar = { controller.setStarred(other, m, if (mine) me.name else memberNames[m.from] ?: other.name, title, m.id !in starredIds) },
                                    onInfo = if (mine && !m.deleted) ({ infoFor = m }) else null,
                                    onQuoteTap = { id ->
                                        if (id.startsWith("status:")) {
                                            val owner = id.removePrefix("status:")
                                            val mine = owner == me.uid
                                            val there = if (mine) controller.myStatuses.value.isNotEmpty() else controller.friendStatuses.value.any { it.owner.uid == owner }
                                            if (there) controller.push(ChatRoute.StatusViewer(owner, mine)) else controller.reportInfo(s.statusGone)
                                        } else {
                                            jumpTo = id
                                        }
                                    },
                                    loadPreview = { url -> controller.linkPreview(url) },
                                    pollVotes = pollVotes[m.id].orEmpty(),
                                    onVote = { picks -> controller.vote(other, m, picks) },
                                    onShowVoters = { votersFor = m },
                                    onClosePoll = if (mine && m.poll != null && !m.poll.closed) ({ controller.closePoll(other, m) }) else null,
                                    onSaveContact = { c -> saveContact(c) },
                                    onShowReactions = { reactionsFor = m },
                                    s = s,
                                    otherName = title,
                                    names = memberNames,
                                    senderName = if (isGroup && !mine) (memberNames[row.m.from] ?: if (isAiBot(row.m.from)) aiBotName(row.m.from) else "?") else null,
                                    // In a group, others' messages carry their picture, on the first of a run of theirs
                                    // (the list is newest first: the one above is the next item).
                                    liveNow = if (row.m.location?.live == true) liveHere[row.m.from] else null,
                                    liveSender = if (mine) me else memberUsers[row.m.from] ?: other.takeIf { it.uid == row.m.from },
                                    onOpenLive = { liveMapFocus = it },
                                    onStopLive = { controller.stopLiveLocation(other) },
                                    avatar = if (isGroup && !mine) (memberUsers[row.m.from] ?: ChatUser(row.m.from, memberNames[row.m.from] ?: if (isAiBot(row.m.from)) aiBotName(row.m.from) else "?", "")) else null,
                                    firstOfRun = (shown.getOrNull(index + 1) as? ListRow.Message)?.m?.let { above -> above.from != row.m.from || above.system } ?: true,
                                    reactions = reactions[row.m.id].orEmpty(),
                                    myUid = me.uid,
                                    onOpenShare = onOpenShare,
                                    onDelete = { deleting = listOf(row.m) },
                                    onReply = { if (!row.m.deleted && !row.m.system) replyTo = row.m },
                                    onReact = { emoji -> controller.react(other, row.m, emoji) },
                                    loadImage = { image -> controller.imageBytes(other, image) },
                                    onOpenImages = { images, index -> viewing = PhotoViewState(images, index, row.m.text) },
                                    assisting = assist?.takeIf { it.target == row.m.id }?.phase,
                                    assistWork = assist?.takeIf { it.target == row.m.id },
                                    inClaudeChat = isClaude,
                                    voicePlayer = voicePlayer,
                                    voicePlayed = row.m.attachment?.url?.let { it in playedVoices } == true,
                                    onVoicePlay = { lastVoiceMsgId = row.m.id },
                                    onOpenVideo = { _ -> row.m.attachment?.let { att -> videoOpen = VideoViewState(att, row.m.text) } },
                                    onOpenFile = openFile,
                                    onJoin = { controller.joinTogether(other) },
                                    highlight = current?.id == row.m.id || flash == row.m.id,
                                    quoteDeleted = row.m.replyTo?.id in deletedIds,
                                    gameSession = row.m.game?.let { games[it.id] },
                                    gameNowMs = controller.serverNow(),
                                    onGameJoin = { row.m.game?.let { ref -> controller.joinGame(other, ref.id) { openGameId = ref.id } } },
                                    onGameOpen = { row.m.game?.let { ref -> openGameId = ref.id } },
                                )
                                if (mine && m.failed) {
                                    Row(
                                        modifier = Modifier.align(Alignment.End).padding(top = 2.dp, end = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            if (s.english) "Not sent · Tap to retry" else "Gönderilemedi · Tekrar dene",
                                            color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { controller.retryFailed(other, m) }
                                                .padding(horizontal = 8.dp, vertical = 8.dp),
                                        )
                                        IconButton(onClick = { controller.discardFailed(other, m) }, modifier = Modifier.size(40.dp)) {
                                            Icon(QMusicIcons.Close, contentDescription = if (s.english) "Discard failed message" else "Gönderilemeyen mesajı kaldır", tint = TextSecondary, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                        }
                    }
                }
                // Reading further up: a button back to the newest, with how many came meanwhile.
                val away by androidx.compose.runtime.remember { androidx.compose.runtime.derivedStateOf { listState.firstVisibleItemIndex > 3 } }
                if (!away) newBelow = 0
                if (away) {
                    val downScope = androidx.compose.runtime.rememberCoroutineScope()
                    Box(
                        Modifier.align(Alignment.BottomEnd).padding(14.dp).size(44.dp).clip(CircleShape).background(DarkSurfaceVariant)
                            .clickable { downScope.launch { listState.animateScrollToItem(0) }; newBelow = 0 },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(QMusicIcons.ChevronDown, contentDescription = s.scrollDown, tint = Ink)
                        if (newBelow > 0) {
                            Box(
                                Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp).height(18.dp).widthIn(min = 18.dp).clip(CircleShape).background(TickRead).padding(horizontal = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) { Text(if (newBelow > 99) "99+" else newBelow.toString(), color = Ink, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }
        if (isBlocked) {
            Text(s.blockedNote, color = TextSecondary, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp))
        } else if (writeLocked) {
            Text(s.onlyAdminsCanSend, color = TextSecondary, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp))
        } else {
            // "@" at the end of the box in a group: @herkes / @everyone and individual members.
            val typedMention = if (isGroup) Regex("(^|\\s)@([^\\s@]*)$").find(text)?.groupValues?.get(2) else null
            if (typedMention != null) {
                val allTag = s.everyoneTag
                val showEveryone = others.isNotEmpty() && (
                    allTag.startsWith(typedMention, ignoreCase = true) ||
                        "herkes".startsWith(typedMention, ignoreCase = true) ||
                        "everyone".startsWith(typedMention, ignoreCase = true)
                    )
                val people = group?.joined.orEmpty().map { it.user }.filter { it.uid != me.uid && it.name.contains(typedMention, ignoreCase = true) }.take(6)
                if (showEveryone || people.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(14.dp)).background(DarkSurfaceVariant)) {
                        if (showEveryone) {
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    text = text.dropLast(typedMention.length) + allTag + " "
                                }.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.size(30.dp).clip(CircleShape).background(Ink.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                                    Icon(QMusicIcons.Group, contentDescription = null, tint = Ink, modifier = Modifier.size(16.dp))
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("@$allTag", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    Text(s.everyoneNote, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        people.forEach { person ->
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    val name = person.name.substringBefore(' ')
                                    text = text.dropLast(typedMention.length) + name + " "
                                    mentionNames = mentionNames + (person.uid to name)
                                }.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ChatAvatar(person, 30.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(person.name, color = TextPrimary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            // Waiting to go at their time: a strip over the box (a tap lists them, to send now or not at all).
            if (scheduledHere.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp))
                        .background(DarkSurfaceVariant).clickable { scheduledOpen = true }.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(QMusicIcons.Timer, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(s.scheduledCount(scheduledHere.size), color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(whenLabel(scheduledHere.first().at, s), color = TextSecondary, fontSize = 12.sp)
                }
            }
            editing?.let { e ->
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(3.dp).height(36.dp).background(ClaudeCoral))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.editing, color = ClaudeCoral, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(e.text, color = TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { editing = null; text = "" }) { Icon(QMusicIcons.Close, contentDescription = com.qmusic.ui.A11y.close, tint = TextSecondary) }
                }
            }
            if (isClaude && text.startsWith("/")) {
                SlashCommands(
                    query = text,
                    current = claudeState?.model,
                    bot = other.uid,
                    s = s,
                    onNew = {
                        text = ""
                        controller.resetClaude(other.uid)
                    },
                    onModel = { model ->
                        text = ""
                        controller.setClaudeModel(model, other.uid)
                    },
                )
            }
            if (!isClaude && controller.admin.featureEnabled { it.games } && text.startsWith("/")) {
                com.qmusic.ui.chat.games.GameSlashCommands(
                    query = text,
                    isGroup = isGroup,
                    isSelf = other.uid == me.uid,
                    s = s,
                    onOpenPicker = { text = ""; gamePickerOpen = true },
                    onQuickStart = { kind ->
                        text = ""
                        com.qmusic.ui.chat.games.handleGameSlashCommand(
                            com.qmusic.ui.chat.games.GameSlashResult.QuickStart(kind),
                            controller, other, me, s,
                            onOpenPicker = { gamePickerOpen = true },
                            onOpenGame = { openGameId = it },
                        )
                    },
                )
            }
            if (!isClaude && encrypted && AntigravityAccess.allowed(me.uid) && callsAntigravity(text)) {
                Text(if (s.english) "Antigravity can't read encrypted chats" else "Antigravity şifreli sohbetleri okuyamaz", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(start = 16.dp, top = 6.dp))
            }
            if (!isClaude && !encrypted && AntigravityAccess.allowed(me.uid) && callsAntigravity(text)) {
                Row(
                    modifier = Modifier
                        .padding(start = 16.dp, top = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AntigravityBlue.copy(alpha = 0.18f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AntigravityAvatar(16.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(if (s.english) "Antigravity will answer in this chat" else "Antigravity bu sohbette cevap verecek", color = TextPrimary, fontSize = 12.sp)
                }
            }
            if (!isClaude && encrypted && ClaudeAccess.allowed(me.uid) && callsClaude(text)) {
                Text(e2eWords.noClaude, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(start = 16.dp, top = 6.dp))
            }
            if (!isClaude && !encrypted && ClaudeAccess.allowed(me.uid) && callsClaude(text)) {
                Row(
                    modifier = Modifier
                        .padding(start = 16.dp, top = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ClaudeCoral.copy(alpha = 0.18f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ClaudeAvatar(16.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(s.claudeWillAnswer, color = TextPrimary, fontSize = 12.sp)
                }
            }
            replyTo?.let { q ->
                val replyDeleted = q.id in deletedIds
                val replyThumb = if (replyDeleted) "" else replyThumbOf(q)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(3.dp).height(36.dp).background(Ink))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (q.from == me.uid) s.you else memberNames[q.from] ?: nameOf(q.from, me.uid, title, s), color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (replyDeleted) s.deletedMessage else ChatPreview.plain(quoteText(q, s.english), s.english),
                            color = TextSecondary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (replyThumb.isNotEmpty()) QuoteThumb(replyThumb)
                    IconButton(onClick = { replyTo = null }) { Icon(QMusicIcons.Close, contentDescription = com.qmusic.ui.A11y.close, tint = TextSecondary) }
                }
            }
            val submit: () -> Unit = submit@{
                if (text.isBlank()) return@submit
                val e = editing
                val gameCmd = if (e == null && !isClaude && text.trim().startsWith("/")) com.qmusic.ui.chat.games.parseGameCommand(text) else null
                if (gameCmd != null) {
                    if (!controller.admin.featureEnabled { it.games }) {
                        controller.reportInfo(if (s.english) "Games are temporarily disabled" else "Oyunlar geçici olarak kapalı")
                        return@submit
                    }
                    text = ""
                    controller.stopTyping(other)
                    com.qmusic.ui.chat.games.handleGameSlashCommand(
                        gameCmd, controller, other, me, s,
                        onOpenPicker = { gamePickerOpen = true },
                        onOpenGame = { openGameId = it },
                    )
                    return@submit
                }
                if (e != null) {
                    if (text.trim() != e.text) controller.edit(other, e, text)
                    editing = null
                    text = ""
                } else {
                    val everyoneTagged = isGroup && Regex("(^|\\s)@(herkes|everyone)(\\s|$|[.,!?:;])", RegexOption.IGNORE_CASE).containsMatchIn(text)
                    val taggedUids = mentionNames.filter { (_, name) -> text.contains("@$name") }.keys +
                        if (everyoneTagged) others.toSet() else emptySet()
                    if (controller.send(other, text, replyTo = quoted(), mentions = taggedUids)) {
                        text = ""
                        unreadLineOn = false
                        mentionNames = emptyMap()
                        replyTo = null
                        controller.stopTyping(other)
                    }
                }
            }
            ConversationInputRow(
                controller, s, other, isClaude, recorder, voicePlayer, askMic, sounds, quoted, inputFocus, keyboard, submit, recPaused, level,
                voicePreviewState, recordingSinceState, lockedState, cancellingState, elapsedState, attachState, emojiOpenState,
                textState, editingState, replyToState, micReadyState, schedulingState, takePhoto,
            )
        }
        if (attach && !isBlocked && !writeLocked) {
            val tr = !s.english
            val actions = buildList {
                add(AttachAction(if (tr) "Galeri" else "Gallery", QMusicIcons.PhotoGallery, Color(0xFF1E88E5)) { attach = false; pickPhoto() })
                add(AttachAction(s.camera, QMusicIcons.PhotoCamera, Color(0xFFE91E63)) { attach = false; takePhoto() })
                add(AttachAction(s.location, QMusicIcons.Location, Color(0xFF00B86B)) {
                    attach = false
                    locationChoice = true
                })
                add(AttachAction(s.contact, QMusicIcons.Contact, Color(0xFF2196F3)) { attach = false; pickContact() })
                add(AttachAction(if (tr) "Belge" else "Document", QMusicIcons.File, Color(0xFF7E57C2)) { attach = false; pickFile() })
                if (!isClaude) add(AttachAction(s.poll, QMusicIcons.Poll, Color(0xFFFFB300)) { attach = false; pollDialog = true })
                if (!isClaude) add(AttachAction(if (tr) "Etkinlik" else "Event", QMusicIcons.Timer, Color(0xFFE53958)) { attach = false; eventDialog = true })
                add(AttachAction(s.videoAttach, QMusicIcons.VideoPlay, Color(0xFFF4511E)) { attach = false; pickVideo() })
                ChatMediaHooks.captureVideo?.let { startCapture ->
                    add(AttachAction(s.recordVideo, QMusicIcons.VideoCallFilled, Ink) {
                        attach = false
                        startCapture { file -> if (file != null) pendingVideo = file }
                    })
                }
                if (!isClaude && controller.admin.featureEnabled { it.games }) add(AttachAction(s.playGame, QMusicIcons.Dice, Color(0xFF8B5CF6)) { attach = false; gamePickerOpen = true })
                // What plays in Nuvelo now: sent as a card.
                shareables().forEach { item ->
                    val song = item.kind == ShareKind.SONG
                    add(AttachAction(if (song) s.shareSong else s.shareVideo, if (song) QMusicIcons.Headphones else QMusicIcons.VideoPlay, Color(0xFF1DB954)) {
                        attach = false
                        controller.send(other, "", item)
                    })
                }
            }
            AttachPanel(
                actions = actions,
                onPhoto = { photo ->
                    attach = false
                    sendPhotos(listOf(photo))
                },
                onDismiss = { attach = false },
                modifier = Modifier.navigationBarsPadding(),
            )
        }
        if (emojiOpen && !isBlocked && !writeLocked) {
            MediaKeyboard(
                controller, s,
                onEmoji = { e -> text = (text + e).take(ChatController.MAX_LENGTH) },
                onGif = { item, sticker ->
                    controller.sendGif(other, item, sticker, quoted())
                    replyTo = null
                    emojiOpen = false
                },
                onDismiss = { emojiOpen = false },
                modifier = Modifier.navigationBarsPadding(),
            )
        }
    }
    ConversationDialogs(
        controller,
        s,
        me,
        other,
        title,
        isGroup,
        messages,
        chatId,
        group,
        memberUsers,
        memberNames,
        scheduledHere,
        readAt,
        deliveredAt,
        readMarks,
        deliveredMarks,
        pollVotes,
        reactions,
        ttl,
        quoted,
        pickLocation,
        pickLiveLocation,
        viewingState,
        viewOnceOpenState,
        videoOpenState,
        pendingVideoState,
        textState,
        replyToState,
        aiPendingState,
        aiAgreedState,
        schedulingState,
        scheduledOpenState,
        reportingState,
        pendingPhotosState,
        sendViewOnceState,
        forwardingState,
        selectedState,
        deletingState,
        infoForState,
        pollDialogState,
        eventDialogState,
        locationChoiceState,
        liveDurationState,
        votersForState,
        reactionsForState,
        muteDialogState,
        ttlDialogState,
        sharedListOpenState,
    )
    if (!isClaude) {
        com.qmusic.ui.chat.games.ConversationGameHost(
            controller = controller,
            other = other,
            me = me,
            s = s,
            games = games,
            pickerOpen = gamePickerOpen,
            openGameId = openGameId,
            onClosePicker = { gamePickerOpen = false },
            onOpenGame = { openGameId = it },
        )
    }
    pinTarget?.let { m ->
        PinDurationDialog(m, other, s, controller) { pinTarget = null }
    }
    if (wallpaperDialog && chatId != null) {
        val wallIdx by controller.wallpaper.collectAsState()
        ChatWallpaperDialog(chatId, wallIdx, s) { wallpaperDialog = false }
    }
    liveMapFocus?.let { focus ->
        LiveMapScreen(
            chatId = controller.chatIdWith(other),
            focus = focus,
            people = liveHere.mapNotNull { (uid, l) -> (if (uid == me.uid) me else memberUsers[uid] ?: other.takeIf { it.uid == uid })?.let { it to l } },
            myUid = me.uid,
            onStop = { controller.stopLiveLocation(other) },
        ) { liveMapFocus = null }
    }
}


@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
@Composable
private fun HeldRecordingBar(elapsedMs: Long, hint: String, dragX: Float, modifier: Modifier) {
    val transition = rememberInfiniteTransition()
    val sweep by transition.animateFloat(1f, -1f, infiniteRepeatable(tween(2400, easing = androidx.compose.animation.core.LinearEasing)))
    val density = androidx.compose.ui.platform.LocalDensity.current
    val width = with(density) { 240.dp.toPx() }
    val center = width * sweep
    val brush = androidx.compose.ui.graphics.Brush.linearGradient(
        colors = listOf(TextMuted, TextMuted.copy(alpha = .3f), TextMuted),
        start = androidx.compose.ui.geometry.Offset(center - width * .2f, 0f),
        end = androidx.compose.ui.geometry.Offset(center + width * .2f, 0f),
    )
    Row(modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).background(DarkSurfaceVariant).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(QMusicIcons.Mic, contentDescription = null, tint = Color(0xFFE84362), modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(mmss(elapsedMs), color = TextPrimary, fontSize = 15.sp)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f).clip(RoundedCornerShape(1.dp)), contentAlignment = Alignment.CenterEnd) {
            Text(hint, style = TextStyle(brush = brush, fontSize = 12.sp), maxLines = 1, softWrap = false,
                modifier = Modifier.graphicsLayer { translationX = dragX })
        }
    }
}

@Composable
private fun VoiceDiscardAnimation() {
    val progress = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(700, easing = androidx.compose.animation.core.LinearEasing)) }
    androidx.compose.ui.window.Popup(alignment = Alignment.TopStart, properties = androidx.compose.ui.window.PopupProperties(focusable = false)) {
        Box(Modifier.size(width = 36.dp, height = 44.dp), contentAlignment = Alignment.BottomCenter) {
            Icon(QMusicIcons.Trash, contentDescription = null, tint = TextSecondary.copy(alpha = (1f - progress.value).coerceIn(0f, 1f)), modifier = Modifier.size(20.dp))
            Icon(QMusicIcons.Mic, contentDescription = null, tint = Color(0xFFE84362).copy(alpha = if (progress.value < .8f) 1f else (1f - progress.value) * 5f),
                modifier = Modifier.size(16.dp).graphicsLayer {
                    translationY = (-32f * kotlin.math.sin(progress.value * kotlin.math.PI.toFloat())).dp.toPx() - 12.dp.toPx()
                    rotationZ = -50f * (1f - progress.value)
                    scaleX = 1f - .5f * progress.value
                    scaleY = scaleX
                })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationInputRow(
    controller: ChatController,
    s: ChatStrings,
    other: ChatUser,
    isClaude: Boolean,
    recorder: VoiceRecorder?,
    voicePlayer: VoicePlayer?,
    askMic: (Boolean, (Boolean) -> Unit) -> Unit,
    sounds: ChatSounds?,
    quoted: () -> ChatReply?,
    inputFocus: FocusRequester,
    keyboard: androidx.compose.ui.platform.SoftwareKeyboardController?,
    submit: () -> Unit,
    recPaused: Boolean,
    level: Float,
    voicePreviewState: androidx.compose.runtime.MutableState<PickedFile?>,
    recordingSinceState: androidx.compose.runtime.MutableState<Long?>,
    lockedState: androidx.compose.runtime.MutableState<Boolean>,
    cancellingState: androidx.compose.runtime.MutableState<Boolean>,
    elapsedState: androidx.compose.runtime.MutableState<Long>,
    attachState: androidx.compose.runtime.MutableState<Boolean>,
    emojiOpenState: androidx.compose.runtime.MutableState<Boolean>,
    textState: androidx.compose.runtime.MutableState<String>,
    editingState: androidx.compose.runtime.MutableState<ChatMessage?>,
    replyToState: androidx.compose.runtime.MutableState<ChatMessage?>,
    micReadyState: androidx.compose.runtime.MutableState<Boolean>,
    schedulingState: androidx.compose.runtime.MutableState<Boolean>,
    takePhoto: () -> Unit,
) {
    var voicePreview by voicePreviewState
    var recordingSince by recordingSinceState
    var locked by lockedState
    var cancelling by cancellingState
    var elapsed by elapsedState
    var attach by attachState
    var emojiOpen by emojiOpenState
    var text by textState
    val editing by editingState
    var replyTo by replyToState
    var micReady by micReadyState
    var scheduling by schedulingState
    val enterSends = LocalEnterSends.current
    var dragX by remember { mutableStateOf(0f) }
    var dragY by remember { mutableStateOf(0f) }
    var discardAnimation by remember { mutableStateOf(false) }
    var lockConfirmation by remember { mutableStateOf(false) }
    LaunchedEffect(locked) {
        if (locked) { lockConfirmation = true; kotlinx.coroutines.delay(700); lockConfirmation = false }
        else lockConfirmation = false
    }
    val voiceLevels = remember { androidx.compose.runtime.mutableStateListOf<Float>() }
    LaunchedEffect(recordingSince, elapsed, recPaused) {
        if (recordingSince == null) voiceLevels.clear()
        else if (!recPaused) {
            voiceLevels.add(level.coerceIn(0f, 1f))
            if (voiceLevels.size > 80) voiceLevels.removeAt(0)
        }
    }
    LaunchedEffect(discardAnimation) {
        if (discardAnimation) { kotlinx.coroutines.delay(800); discardAnimation = false }
    }

    Row(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        val previewDraft = voicePreview
        if (previewDraft != null) {
            IconButton(onClick = {
                voicePlayer?.stop()
                recorder?.discardPreview(previewDraft)
                voicePreview = null
            }) { Icon(QMusicIcons.Trash, contentDescription = com.qmusic.ui.A11y.delete, tint = TextPrimary) }
            VoicePreviewBar(
                draft = previewDraft,
                player = voicePlayer,
                modifier = Modifier.weight(1f),
            )
        } else if (recordingSince != null) {
            if (locked) {
                Column(Modifier.weight(1f).animateContentSize(tween(200))) {
                    Row(Modifier.fillMaxWidth().height(38.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(mmss(elapsed), color = TextPrimary, fontSize = 14.sp)
                        Spacer(Modifier.width(12.dp))
                        androidx.compose.foundation.Canvas(Modifier.weight(1f).height(28.dp)) {
                            val barWidth = 2.dp.toPx()
                            val gap = 2.dp.toPx()
                            val shown = voiceLevels.takeLast((size.width / (barWidth + gap)).toInt().coerceAtLeast(1))
                            shown.forEachIndexed { i, value ->
                                val h = (4.dp.toPx() + value * (size.height - 4.dp.toPx())).coerceAtMost(size.height)
                                val x = size.width - (shown.size - i) * (barWidth + gap)
                                drawLine(Color(0xFF9EADAF), androidx.compose.ui.geometry.Offset(x, (size.height - h) / 2), androidx.compose.ui.geometry.Offset(x, (size.height + h) / 2), barWidth)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            recorder?.cancel()
                            controller.setRecording(other, false)
                            recordingSince = null
                            locked = false
                            discardAnimation = true
                        }) { Icon(QMusicIcons.Trash, contentDescription = com.qmusic.ui.A11y.delete, tint = Color(0xFFE84362)) }
                        if (recorder?.canPause == true) {
                            Row(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(22.dp)).background(DarkSurfaceVariant)
                                .clickable { if (recPaused) recorder.resume() else recorder.pause() },
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                                Icon(if (recPaused) QMusicIcons.Mic else QMusicIcons.Pause, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (recPaused) s.voiceResume else s.voicePause, color = TextPrimary, fontSize = 14.sp)
                            }
                            if (recPaused) IconButton(onClick = {
                                val draft = recorder.stop()
                                controller.setRecording(other, false)
                                recordingSince = null
                                locked = false
                                if (draft != null) { voicePreview = draft; voicePlayer?.toggle(draft.location) }
                                else if (recorder.lastSilent) controller.reportError(s.micSilent)
                            }) { Icon(QMusicIcons.Play, contentDescription = s.voicePreview, tint = Ink) }
                        }
                    }
                }
            } else {
                HeldRecordingBar(elapsed, s.voiceSlideCancel, dragX, Modifier.weight(1f))
            }
        } else {
            if (discardAnimation) VoiceDiscardAnimation()
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(DarkSurfaceVariant)
                    .padding(start = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).clickable {
                        emojiOpen = !emojiOpen
                        if (emojiOpen) attach = false
                        if (emojiOpen) keyboard?.hide() else { runCatching { inputFocus.requestFocus() }; keyboard?.show() }
                    },
                    contentAlignment = Alignment.Center,
                ) { Icon(if (emojiOpen) QMusicIcons.ChevronDown else QMusicIcons.Mood, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(24.dp)) }
            Box(Modifier.weight(1f).padding(vertical = 11.dp)) {
                if (text.isEmpty()) Text(s.messageHint, color = TextMuted, fontSize = 16.sp)
                BasicTextField(
                    value = text,
                    onValueChange = { v ->
                        text = v.take(ChatController.MAX_LENGTH)
                        if (v.isNotBlank()) controller.onTyping(other, Clock.System.now().toEpochMilliseconds()) else controller.stopTyping(other)
                    },
                    textStyle = TextStyle(color = TextPrimary, fontSize = 16.sp),
                    cursorBrush = SolidColor(Ink),
                    maxLines = 6,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().focusRequester(inputFocus).onFocusChanged { if (it.isFocused) { emojiOpen = false; attach = false } }
                        .onPreviewKeyEvent { k ->
                            if (enterSends && k.key == androidx.compose.ui.input.key.Key.Enter && k.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && !k.isShiftPressed) {
                                submit()
                                true
                            } else {
                                false
                            }
                        },
                )
            }
            Box(Modifier.size(40.dp).clip(CircleShape).clickable {
                attach = !attach
                if (attach) { emojiOpen = false; keyboard?.hide() }
            }, contentAlignment = Alignment.Center) {
                Icon(QMusicIcons.Attach, contentDescription = if (s.english) "Attach" else "Ekle", tint = TextSecondary, modifier = Modifier.size(23.dp))
            }
            if (text.isBlank()) {
                Box(Modifier.size(40.dp).clip(CircleShape).clickable { attach = false; emojiOpen = false; takePhoto() }, contentAlignment = Alignment.Center) {
                    Icon(QMusicIcons.PhotoCamera, contentDescription = s.camera, tint = TextSecondary, modifier = Modifier.size(23.dp))
                }
            }
            }
        }
        Spacer(Modifier.width(6.dp))
        val canSend = text.isNotBlank()
        if (previewDraft != null) {
            Box(
                modifier = Modifier.size(44.dp).clip(CircleShape).background(Ink).clickable {
                    voicePlayer?.stop()
                    voicePreview = null
                    sounds?.playSmall(SmallSound.REC_SENT)
                    controller.sendFile(other, previewDraft, "", quoted())
                    replyTo = null
                },
                contentAlignment = Alignment.Center,
            ) { Icon(QMusicIcons.Send, contentDescription = s.send, tint = InkInverse, modifier = Modifier.size(20.dp)) }
        } else if (locked && recordingSince != null) {
            // Locked: the button sends.
            if (lockConfirmation) {
                androidx.compose.ui.window.Popup(alignment = Alignment.TopEnd, offset = androidx.compose.ui.unit.IntOffset(0, with(androidx.compose.ui.platform.LocalDensity.current) { (-100).dp.roundToPx() }), properties = androidx.compose.ui.window.PopupProperties(focusable = false)) {
                    Icon(QMusicIcons.Lock, contentDescription = null, tint = Color(0xFF1DAA61), modifier = Modifier.size(20.dp))
                }
            }
            Box(
                modifier = Modifier.size(44.dp).clip(CircleShape).background(Ink).clickable {
                    recordingSince = null
                    locked = false
                    val voice = recorder?.stop()
                    controller.setRecording(other, false)
                    if (voice != null) {
                        sounds?.playSmall(SmallSound.REC_SENT)
                        controller.sendFile(other, voice, "", quoted())
                        replyTo = null
                    } else if (recorder?.lastSilent == true) {
                        controller.reportError(s.micSilent)
                    }
                },
                contentAlignment = Alignment.Center,
            ) { Icon(QMusicIcons.Send, contentDescription = s.send, tint = InkInverse, modifier = Modifier.size(20.dp)) }
        } else if (!canSend && recorder != null && !isClaude && editing == null) {
            val density = androidx.compose.ui.platform.LocalDensity.current
            val cancelAt = with(density) { 110.dp.toPx() }
            val lockAt = with(density) { 90.dp.toPx() }
            Box(contentAlignment = Alignment.Center) {
                if (recordingSince != null && !locked) {
                    androidx.compose.ui.window.Popup(
                        alignment = Alignment.TopCenter,
                        offset = androidx.compose.ui.unit.IntOffset(0, with(density) { (-62).dp.roundToPx() }),
                        properties = androidx.compose.ui.window.PopupProperties(focusable = false),
                    ) {
                        Column(
                            Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(DarkSurfaceVariant)
                                .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(QMusicIcons.Lock, contentDescription = null, tint = Ink, modifier = Modifier.size(16.dp))
                            Icon(QMusicIcons.ChevronUp, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(14.dp))
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .size(if (recordingSince != null) 56.dp else 44.dp)
                        .pointerInput(micReady) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                if (!micReady) {
                                    askMic(false) { granted -> micReady = granted }
                                    return@awaitEachGesture
                                }
                                sounds?.playSmall(SmallSound.REC_START)
                                if (!recorder.start()) return@awaitEachGesture
                                controller.setRecording(other, true)
                                voicePlayer?.stop()
                                elapsed = 0L
                                recordingSince = Clock.System.now().toEpochMilliseconds()
                                cancelling = false
                                dragX = 0f
                                dragY = 0f
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    dragX = (change.position.x - down.position.x).coerceIn(-cancelAt, 0f)
                                    dragY = (change.position.y - down.position.y).coerceIn(-lockAt, 0f)
                                    cancelling = change.position.x - down.position.x < -cancelAt
                                    // Slid up: it goes on without the finger, with its own pause, preview, send and bin buttons.
                                    if (change.position.y - down.position.y < -lockAt) {
                                        locked = true
                                        cancelling = false
                                        dragX = 0f
                                        dragY = 0f
                                        change.consume()
                                        return@awaitEachGesture
                                    }
                                    if (!change.pressed) break
                                    change.consume()
                                }
                                val thrownAway = cancelling
                                recordingSince = null
                                cancelling = false
                                dragX = 0f
                                dragY = 0f
                                if (thrownAway) {
                                    recorder.cancel()
                                    controller.setRecording(other, false)
                                    discardAnimation = true
                                } else {
                                    val voice = recorder.stop()
                                    controller.setRecording(other, false)
                                    if (voice != null) {
                                        sounds?.playSmall(SmallSound.REC_SENT)
                                        controller.sendFile(other, voice, "", quoted())
                                        replyTo = null
                                    } else if (recorder.lastSilent) {
                                        controller.reportError(s.micSilent)
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val scale = if (recordingSince != null) 1f - 0.72f * (-dragY / lockAt).coerceIn(0f, 1f) else 1f
                    Box(Modifier.fillMaxSize().graphicsLayer {
                        translationX = dragX
                        translationY = dragY
                        scaleX = scale
                        scaleY = scale
                    }.clip(CircleShape).background(Color(0xFF1DAA61)), contentAlignment = Alignment.Center) {
                        Icon(QMusicIcons.Mic, contentDescription = s.voiceHold, tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (canSend) Ink else DarkSurfaceVariant)
                    .combinedClickable(
                        enabled = canSend,
                        // Held: sent later, at a chosen time (not an edit, not to Claude).
                        onLongClick = if (editing == null && ScheduledMessages.supported && !isClaude) ({ scheduling = true }) else null,
                    ) { submit() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(QMusicIcons.Send, contentDescription = null, tint = if (canSend) InkInverse else TextMuted, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun ConversationDialogs(
    controller: ChatController,
    s: ChatStrings,
    me: ChatUser,
    other: ChatUser,
    title: String,
    isGroup: Boolean,
    messages: List<ChatMessage>?,
    chatId: String?,
    group: GroupInfo?,
    memberUsers: Map<String, ChatUser>,
    memberNames: Map<String, String>,
    scheduledHere: List<ScheduledMessage>,
    readAt: Long,
    deliveredAt: Long,
    readMarks: Map<String, Long>,
    deliveredMarks: Map<String, Long>,
    pollVotes: Map<String, Map<String, List<Int>>>,
    reactions: Map<String, Map<String, String>>,
    ttl: Long,
    quoted: () -> ChatReply?,
    pickLocation: () -> Unit,
    pickLiveLocation: () -> Unit,
    viewingState: androidx.compose.runtime.MutableState<PhotoViewState?>,
    viewOnceOpenState: androidx.compose.runtime.MutableState<ChatMessage?>,
    videoOpenState: androidx.compose.runtime.MutableState<VideoViewState?>,
    pendingVideoState: androidx.compose.runtime.MutableState<PickedFile?>,
    textState: androidx.compose.runtime.MutableState<String>,
    replyToState: androidx.compose.runtime.MutableState<ChatMessage?>,
    aiPendingState: androidx.compose.runtime.MutableState<(() -> Unit)?>,
    aiAgreedState: androidx.compose.runtime.MutableState<Boolean>,
    schedulingState: androidx.compose.runtime.MutableState<Boolean>,
    scheduledOpenState: androidx.compose.runtime.MutableState<Boolean>,
    reportingState: androidx.compose.runtime.MutableState<Boolean>,
    pendingPhotosState: androidx.compose.runtime.MutableState<List<PickedImage>?>,
    sendViewOnceState: androidx.compose.runtime.MutableState<Boolean>,
    forwardingState: androidx.compose.runtime.MutableState<List<ChatMessage>?>,
    selectedState: androidx.compose.runtime.MutableState<Set<String>>,
    deletingState: androidx.compose.runtime.MutableState<List<ChatMessage>?>,
    infoForState: androidx.compose.runtime.MutableState<ChatMessage?>,
    pollDialogState: androidx.compose.runtime.MutableState<Boolean>,
    eventDialogState: androidx.compose.runtime.MutableState<Boolean>,
    locationChoiceState: androidx.compose.runtime.MutableState<Boolean>,
    liveDurationState: androidx.compose.runtime.MutableState<Long>,
    votersForState: androidx.compose.runtime.MutableState<ChatMessage?>,
    reactionsForState: androidx.compose.runtime.MutableState<ChatMessage?>,
    muteDialogState: androidx.compose.runtime.MutableState<Boolean>,
    ttlDialogState: androidx.compose.runtime.MutableState<Boolean>,
    sharedListOpenState: androidx.compose.runtime.MutableState<Boolean>,
) {
    var viewing by viewingState
    var viewOnceOpen by viewOnceOpenState
    var videoOpen by videoOpenState
    var pendingVideo by pendingVideoState
    var text by textState
    var replyTo by replyToState
    var aiPending by aiPendingState
    var aiAgreed by aiAgreedState
    var scheduling by schedulingState
    var scheduledOpen by scheduledOpenState
    var reporting by reportingState
    var pendingPhotos by pendingPhotosState
    var sendViewOnce by sendViewOnceState
    var forwarding by forwardingState
    var selected by selectedState
    var deleting by deletingState
    var infoFor by infoForState
    var pollDialog by pollDialogState
    var eventDialog by eventDialogState
    var locationChoice by locationChoiceState
    var liveDuration by liveDurationState
    var votersFor by votersForState
    var reactionsFor by reactionsForState
    var muteDialog by muteDialogState
    var ttlDialog by ttlDialogState
    var sharedListOpen by sharedListOpenState
    viewing?.let { v ->
        PhotoViewer(v.images, v.index, load = { image -> controller.imageBytes(other, image) }, caption = v.caption, s = s) { viewing = null }
    }
    viewOnceOpen?.let { m ->
        // Shown once: closing it marks it opened, and it does not open again.
        PhotoViewer(m.images.take(1), 0, load = { image -> controller.imageBytes(other, image) }, caption = m.text, viewOnce = true, s = s) {
            if (m.from != me.uid) controller.markOpened(other, m)
            viewOnceOpen = null
        }
    }
    videoOpen?.let { v -> VideoViewer(v.attachment.url, caption = v.caption, name = v.attachment.name, mime = v.attachment.mime, s = s) { videoOpen = null } }
    pendingVideo?.let { file ->
        SendVideoPage(
            file = file,
            s = s,
            caption = text,
            onSend = { caption, hd ->
                controller.sendFile(other, file, caption, quoted(), hd = hd)
                text = ""
                replyTo = null
                pendingVideo = null
            },
            onCancel = { pendingVideo = null },
        )
    }
    aiPending?.let { run ->
        AlertDialog(
            onDismissRequest = { aiPending = null },
            containerColor = DarkSurfaceVariant,
            title = { Text(s.aiEncryptedTitle, color = TextPrimary) },
            text = { Text(s.aiEncryptedNote, color = TextSecondary) },
            confirmButton = { TextButton(onClick = { aiAgreed = true; aiPending = null; run() }) { Text(s.goOn, color = Ink) } },
            dismissButton = { TextButton(onClick = { aiPending = null }) { Text(s.cancel, color = TextSecondary) } },
        )
    }
    if (scheduling) {
        ScheduleDialog(s, onDismiss = { scheduling = false }) { at ->
            scheduling = false
            val body = text.trim()
            if (body.isNotEmpty()) {
                ScheduledMessages.schedule(
                    ScheduledMessage(
                        id = "s" + Clock.System.now().toEpochMilliseconds() + "_" + (0..9999).random(),
                        chatId = controller.chatIdWith(other) ?: other.uid,
                        peer = other,
                        text = body,
                        at = at,
                    ),
                )
                controller.reportInfo(s.scheduledFor(whenLabel(at, s)))
                text = ""
                replyTo = null
            }
        }
    }
    if (scheduledOpen) {
        AlertDialog(
            onDismissRequest = { scheduledOpen = false },
            containerColor = DarkSurfaceVariant,
            title = { Text(s.scheduledCount(scheduledHere.size), color = TextPrimary) },
            text = {
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    if (scheduledHere.isEmpty()) Text("-", color = TextSecondary)
                    scheduledHere.forEach { sm ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            Text(
                                when {
                                    sm.retryAt > 0L -> if (s.english) "Not sent · will retry" else "Gönderilemedi · tekrar denenecek"
                                    sm.at <= Clock.System.now().toEpochMilliseconds() -> if (s.english) "Waiting to send" else "Gönderilmeyi bekliyor"
                                    else -> whenLabel(sm.at, s)
                                },
                                color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            )
                            Text(sm.text, color = TextPrimary, fontSize = 15.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                            Row {
                                TextButton(onClick = { ScheduledMessages.sendNow(sm.id) }) { Text(s.sendNow, color = Ink) }
                                TextButton(onClick = { ScheduledMessages.cancel(sm.id) }) { Text(s.dontSend, color = Color(0xFFE57373)) }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { scheduledOpen = false }) { Text(s.cancel, color = TextSecondary) } },
        )
    }
    if (reporting) {
        ReportDialog(title, isGroup, s, onDismiss = { reporting = false }) { reason, alsoBlock ->
            reporting = false
            controller.report(other, reason, messages.orEmpty(), alsoBlock, s)
        }
    }
    pendingPhotos?.let { photos ->
        SendPhotosPage(
            photos = photos,
            s = s,
            caption = text,
            onSend = { list, caption ->
                controller.sendImages(other, list, caption, quoted(), viewOnce = sendViewOnce && list.size == 1)
                sendViewOnce = false
                text = ""
                replyTo = null
                pendingPhotos = null
            },
            onCancel = { pendingPhotos = null; sendViewOnce = false },
            viewOnce = sendViewOnce,
            onViewOnce = { on ->
                sendViewOnce = on
                if (on) controller.reportInfo(s.viewOnceNote)
            },
        )
    }
    forwarding?.let { list ->
        ForwardDialog(controller, s, onSend = { targets ->
            controller.forward(other, list, targets)
            controller.reportInfo(s.forwarded)
            selected = emptySet()
        }) { forwarding = null }
    }
    deleting?.let { list ->
        val allMine = list.all { it.from == me.uid && !it.deleted }
        ChoiceDialog(
            title = s.deleteWhich,
            choices = buildList {
                if (allMine) add(s.deleteForEveryone to { list.forEach { controller.deleteForEveryone(other, it) } })
                add(s.deleteForMe to { list.forEach { controller.deleteForMe(other, it) } })
            },
            s = s,
        ) {
            deleting = null
            selected = emptySet()
        }
    }
    infoFor?.let { m ->
        val people = if (isGroup) group?.members?.map { it.user }?.filter { it.uid != me.uid }.orEmpty() else listOf(other)
        val read = if (isGroup) readMarks else mapOf(other.uid to readAt)
        val delivered = if (isGroup) deliveredMarks else mapOf(other.uid to deliveredAt)
        MessageInfoDialog(m, people, read, delivered, s) { infoFor = null }
    }
    if (pollDialog) PollDialog(s, onSend = { poll -> controller.sendPoll(other, poll) }) { pollDialog = false }
    if (eventDialog) EventDialog(onSend = { event -> controller.sendEvent(other, event) }) { eventDialog = false }
    if (locationChoice) {
        LiveDurationDialog(
            onPick = { duration ->
                liveDuration = duration
                controller.reportInfo(s.locationFinding)
                pickLiveLocation()
            },
            onPlain = {
                controller.reportInfo(s.locationFinding)
                pickLocation()
            },
        ) { locationChoice = false }
    }
    // A person's name in this conversation (us, the other, or a group member).
    val nameOfUid: (String) -> String = { uid ->
        when (uid) {
            me.uid -> s.you
            CLAUDE_BOT_UID -> "Claude"
            ANTIGRAVITY_BOT_UID -> "Antigravity"
            else -> memberNames[uid] ?: if (uid == other.uid) other.name else "?"
        }
    }
    votersFor?.let { m ->
        m.poll?.let { poll -> VotersDialog(poll, pollVotes[m.id].orEmpty(), nameOfUid, s) { votersFor = null } }
    }
    reactionsFor?.let { m ->
        val users = group?.members?.associate { it.user.uid to it.user }.orEmpty()
        ReactionsDialog(
            reactions = reactions[m.id].orEmpty(),
            myUid = me.uid,
            nameOf = nameOfUid,
            userOf = { uid -> users[uid] ?: if (uid == me.uid) me else if (uid == other.uid) other else ChatUser(uid, nameOfUid(uid), "") },
            s = s,
            onRemoveMine = { controller.react(other, m, null) },
        ) { reactionsFor = null }
    }
    if (muteDialog) {
        val now = Clock.System.now().toEpochMilliseconds()
        ChoiceDialog(
            s.mute,
            listOf(
                s.mute8h to { controller.setMuted(other, now + 8 * 3600_000L) },
                s.mute1w to { controller.setMuted(other, now + 7 * 24 * 3600_000L) },
                s.muteAlways to { controller.setMuted(other, -1L) },
            ),
            s,
        ) { muteDialog = false }
    }
    if (ttlDialog) {
        ChoiceDialog(
            s.disappearing,
            listOf(
                (if (ttl == 0L) "✓ " else "") + s.ttlOff to { if (ttl != 0L) controller.setTtl(other, 0L) },
                (if (ttl == 24 * 3600_000L) "✓ " else "") + s.ttl24h to { controller.setTtl(other, 24 * 3600_000L) },
                (if (ttl == 7 * 24 * 3600_000L) "✓ " else "") + s.ttl7d to { controller.setTtl(other, 7 * 24 * 3600_000L) },
                (if (ttl == 90 * 24 * 3600_000L) "✓ " else "") + s.ttl90d to { controller.setTtl(other, 90 * 24 * 3600_000L) },
            ),
            s,
            note = s.ttlNote,
        ) { ttlDialog = false }
    }
    if (sharedListOpen && chatId != null) {
        SharedListPage(controller, s, me, chatId, title) { sharedListOpen = false }
    }
}

@Composable
private fun PinDurationDialog(
    message: ChatMessage,
    other: ChatUser,
    s: ChatStrings,
    controller: ChatController,
    onDismiss: () -> Unit,
) {
    val preview = quoteText(message, s.english)
    val now = controller.serverNow()
    ChoiceDialog(
        title = s.pinDurationTitle,
        choices = listOf(
            s.pin24h to { controller.pin(other, message, preview, true, now + 24L * 3600_000L) },
            s.pin7d to { controller.pin(other, message, preview, true, now + 7L * 24 * 3600_000L) },
            s.pin30d to { controller.pin(other, message, preview, true, now + 30L * 24 * 3600_000L) },
            s.pinForever to { controller.pin(other, message, preview, true, 0L) },
        ),
        s = s,
        onDismiss = onDismiss,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PinnedBar(
    pins: List<PinnedMessage>,
    s: ChatStrings,
    other: ChatUser,
    controller: ChatController,
    canPin: Boolean,
    onJump: (String) -> Unit,
) {
        var pinIndex by remember(other.uid) { mutableStateOf(0) }
        var pinMenuFor by remember(other.uid) { mutableStateOf<PinnedMessage?>(null) }
        val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
        val shownIndex = pinIndex.coerceIn(0, pins.lastIndex)
        val pin = pins[shownIndex]
        val menuTarget = pinMenuFor?.takeIf { target -> pins.any { it.messageId == target.messageId } }
        LaunchedEffect(menuTarget) {
            if (menuTarget == null && pinMenuFor != null) pinMenuFor = null
        }
        Box(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(DarkSurface)
                    .rightClick { pinMenuFor = pin }
                    .hoverLight()
                    .combinedClickable(
                        onClick = {
                            onJump(pin.messageId)
                            pinIndex = (shownIndex + 1) % pins.size
                        },
                        onLongClick = {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            pinMenuFor = pin
                        },
                    )
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // One bar per pin, the shown one bright.
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    pins.indices.forEach { i ->
                        Box(Modifier.width(3.dp).height((24 / pins.size).dp).background(if (i == shownIndex) Ink else TextMuted))
                    }
                }
                Spacer(Modifier.width(10.dp))
                Icon(QMusicIcons.Pin, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.pinnedMessages + if (pins.size > 1) " · ${shownIndex + 1}/${pins.size}" else "", color = TextSecondary, fontSize = 11.sp)
                    Text(ChatPreview.plain(pin.text, s.english), color = TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 12.dp)) {
                DropdownMenu(
                    expanded = menuTarget != null,
                    onDismissRequest = { pinMenuFor = null },
                    modifier = Modifier.widthIn(min = 196.dp),
                    offset = DpOffset(0.dp, 4.dp),
                    shape = RoundedCornerShape(12.dp),
                    containerColor = DarkSurfaceVariant,
                    border = BorderStroke(1.dp, BorderSubtle),
                ) {
                    if (canPin) {
                        DropdownMenuItem(
                            text = { Text(s.unpinMessage, color = TextPrimary, fontSize = 15.sp) },
                            onClick = {
                                val target = menuTarget ?: pin
                                pinMenuFor = null
                                controller.unpin(other, target.messageId)
                                pinIndex = shownIndex.coerceAtMost((pins.size - 2).coerceAtLeast(0))
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(s.goToMessage, color = TextPrimary, fontSize = 15.sp) },
                        onClick = {
                            val target = menuTarget ?: pin
                            pinMenuFor = null
                            onJump(target.messageId)
                        },
                    )
                }
            }
        }
}

private const val PAGE = 150

private fun ttlLabel(ttl: Long, s: ChatStrings): String = when (ttl) {
    24 * 3600_000L -> s.ttl24h
    7 * 24 * 3600_000L -> s.ttl7d
    90 * 24 * 3600_000L -> s.ttl90d
    else -> "${ttl / 3600_000L}h"
}

/** A photo in a message: its blurred preview at once, the photo itself when it has come; a tap opens it full. */
@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
@Composable
private fun ChatAlbum(images: List<ChatImage>, load: suspend (ChatImage) -> ByteArray?, onOpen: (Int) -> Unit, scanning: Boolean, scanColor: Color = ClaudeCoral) {
    if (images.size == 1) {
        val image = images[0]
        val ratio = if (image.width > 0 && image.height > 0) (image.width.toFloat() / image.height).coerceIn(0.56f, 1.9f) else 1f
        PhotoCell(image, load, { onOpen(0) }, scanning, Modifier.width(260.dp).aspectRatio(ratio).clip(RoundedCornerShape(14.dp)), scanColor)
        return
    }
    // An album: two columns of squares; past four, the last square says how many more.
    val shown = images.take(4)
    Column(Modifier.width(260.dp).clip(RoundedCornerShape(14.dp)), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        shown.chunked(2).forEachIndexed { row, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                pair.forEachIndexed { col, image ->
                    val index = row * 2 + col
                    val wide = pair.size == 1
                    Box(Modifier.weight(1f).aspectRatio(if (wide) 2f else 1f)) {
                        PhotoCell(image, load, { onOpen(index) }, scanning, Modifier.fillMaxSize(), scanColor)
                        if (index == 3 && images.size > 4) {
                            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable { onOpen(3) }, contentAlignment = Alignment.Center) {
                                Text("+" + (images.size - 4), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One photo: its blurred preview at once, the photo itself when it has come. */
@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
@Composable
internal fun PhotoCell(image: ChatImage, load: suspend (ChatImage) -> ByteArray?, onOpen: () -> Unit, scanning: Boolean, modifier: Modifier, scanColor: Color = ClaudeCoral) {
    var bytes by remember(image.id, image.url) { mutableStateOf<ByteArray?>(null) }
    // Not loaded by itself (the auto-download setting): a tap loads it.
    var waiting by remember(image.id, image.url) { mutableStateOf(true) }
    var tries by remember(image.id, image.url) { mutableStateOf(0) }
    val force = LocalForceImage.current
    LaunchedEffect(image.id, image.url, tries) {
        waiting = true
        bytes = load(image)
        waiting = false
    }
    val thumb = remember(image.thumb) { runCatching { kotlin.io.encoding.Base64.decode(image.thumb) }.getOrNull() }
    Box(
        modifier = modifier
            .background(DarkSurface)
            .clickable(enabled = bytes != null, onClick = onOpen),
    ) {
        if (thumb != null) {
            AsyncImage(model = thumb, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(16.dp))
        }
        bytes?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        if (bytes == null) {
            if (waiting) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(28.dp).align(Alignment.Center))
            } else {
                Box(
                    Modifier.align(Alignment.Center).size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).clickable {
                        force(image)
                        tries++
                    },
                    contentAlignment = Alignment.Center,
                ) { Icon(QMusicIcons.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp)) }
            }
        }
        if (scanning) PhotoScan(Modifier.matchParentSize(), scanColor)
    }
}

private val ClaudeBubble: Color get() = if (com.qmusic.ui.theme.lightTheme) Color(0xFFFBEDE7) else Color(0xFF2B201C)
private val AntigravityBubble: Color get() = if (com.qmusic.ui.theme.lightTheme) Color(0xFFE9F0FE) else Color(0xFF1B2130)

/** An assistant reading a photo: a band in its colour sweeps down and up over it, inside corner marks. */
@Composable
private fun PhotoScan(modifier: Modifier, color: Color = ClaudeCoral) {
    val t = rememberInfiniteTransition()
    val y by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1700, easing = androidx.compose.animation.core.FastOutSlowInEasing), RepeatMode.Reverse))
    androidx.compose.foundation.Canvas(modifier) {
        drawRect(color.copy(alpha = 0.10f))
        val lineY = size.height * y
        val band = size.height * 0.18f
        drawRect(
            brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                listOf(Color.Transparent, color.copy(alpha = 0.35f), Color.Transparent),
                startY = lineY - band,
                endY = lineY + band,
            ),
            topLeft = androidx.compose.ui.geometry.Offset(0f, lineY - band),
            size = androidx.compose.ui.geometry.Size(size.width, band * 2),
        )
        drawLine(color, androidx.compose.ui.geometry.Offset(0f, lineY), androidx.compose.ui.geometry.Offset(size.width, lineY), strokeWidth = 3f)
        val m = 14f
        val l = size.minDimension * 0.12f
        val w = 4f
        listOf(
            androidx.compose.ui.geometry.Offset(m, m) to (1f to 1f),
            androidx.compose.ui.geometry.Offset(size.width - m, m) to (-1f to 1f),
            androidx.compose.ui.geometry.Offset(m, size.height - m) to (1f to -1f),
            androidx.compose.ui.geometry.Offset(size.width - m, size.height - m) to (-1f to -1f),
        ).forEach { (p, d) ->
            drawLine(Ink, p, androidx.compose.ui.geometry.Offset(p.x + l * d.first, p.y), strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(Ink, p, androidx.compose.ui.geometry.Offset(p.x, p.y + l * d.second), strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}

/** Under the message an assistant answers: its own mark at work, and what it does in shimmering words. */
@Composable
private fun ClaudeWorking(label: String, by: String = CLAUDE_BOT_UID) {
    Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (by == ANTIGRAVITY_BOT_UID) AntigravityWorkingMark(18.dp) else ClaudeWorkingMark(18.dp)
        Spacer(Modifier.width(8.dp))
        ShimmerText(label, base = aiBotColor(by), highlight = if (by == ANTIGRAVITY_BOT_UID) Color(0xFFB9D3FF) else Color(0xFFFFE0D1), fontSize = 13.sp)
    }
}

/** Claude's spark at work: its rays breathe one after another as it turns slowly, as in Claude's own apps. */
@Composable
private fun ClaudeWorkingMark(size: androidx.compose.ui.unit.Dp) {
    val t = rememberInfiniteTransition()
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = androidx.compose.animation.core.LinearEasing)))
    val turn by t.animateFloat(0f, 360f, infiniteRepeatable(tween(12000, easing = androidx.compose.animation.core.LinearEasing)))
    Box(Modifier.size(size).clip(CircleShape).background(ClaudeCoral), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.size(size * 0.6f)) {
            val c = center
            val r = this.size.minDimension / 2
            for (i in 0 until 8) {
                val angle = (i * 45.0 + 22.5 + turn) * kotlin.math.PI / 180.0
                val wave = 0.5f + 0.5f * kotlin.math.sin(2.0 * kotlin.math.PI * (phase - i / 8.0)).toFloat()
                val long = (if (i % 2 == 0) r else r * 0.72f) * (0.55f + 0.45f * wave)
                drawLine(
                    color = Color.White,
                    start = c,
                    end = androidx.compose.ui.geometry.Offset(
                        c.x + (kotlin.math.cos(angle) * long).toFloat(),
                        c.y + (kotlin.math.sin(angle) * long).toFloat(),
                    ),
                    strokeWidth = r * 0.24f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                )
            }
        }
    }
}

/** Antigravity's arch at work: Google's colours flow along it while it floats a little, weightless. */
@Composable
private fun AntigravityWorkingMark(size: androidx.compose.ui.unit.Dp) {
    val t = rememberInfiniteTransition()
    val flow by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = androidx.compose.animation.core.LinearEasing)))
    val lift by t.animateFloat(-1f, 1f, infiniteRepeatable(tween(1800, easing = androidx.compose.animation.core.FastOutSlowInEasing), RepeatMode.Reverse))
    Box(Modifier.graphicsLayer { translationY = lift * size.toPx() * 0.08f }) { AntigravityAvatar(size, flow) }
}

/** Words with light passing over them, left to right (no blinking): what an assistant is doing now. */
@Composable
private fun ShimmerText(text: String, base: Color, highlight: Color, fontSize: androidx.compose.ui.unit.TextUnit, weight: FontWeight = FontWeight.Medium) {
    val t = rememberInfiniteTransition()
    val x by t.animateFloat(-0.6f, 1.6f, infiniteRepeatable(tween(1900, easing = androidx.compose.animation.core.LinearEasing)))
    var width by remember { mutableStateOf(200f) }
    Text(
        text,
        style = TextStyle(
            brush = androidx.compose.ui.graphics.Brush.linearGradient(
                listOf(base, highlight, base),
                start = androidx.compose.ui.geometry.Offset(width * (x - 0.35f), 0f),
                end = androidx.compose.ui.geometry.Offset(width * (x + 0.35f), 0f),
            ),
            fontSize = fontSize,
            fontWeight = weight,
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { width = it.size.width.toFloat().coerceAtLeast(1f) },
    )
}

/** A thin edge whose colours flow around the message an assistant is answering (in place of a blinking one). */
@Composable
private fun flowingEdge(colors: List<Color>): androidx.compose.ui.graphics.Brush {
    val t = rememberInfiniteTransition()
    val shift by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = androidx.compose.animation.core.LinearEasing)))
    return object : androidx.compose.ui.graphics.ShaderBrush() {
        override fun createShader(size: androidx.compose.ui.geometry.Size): androidx.compose.ui.graphics.Shader {
            val w = size.width.coerceAtLeast(1f)
            val start = w * 2f * shift
            return androidx.compose.ui.graphics.LinearGradientShader(
                from = androidx.compose.ui.geometry.Offset(start, 0f),
                to = androidx.compose.ui.geometry.Offset(start + w, size.height),
                colors = colors,
                tileMode = androidx.compose.ui.graphics.TileMode.Mirror,
            )
        }
    }
}

/** Who wrote a quoted message. */
internal fun nameOf(uid: String, myUid: String, otherName: String, s: ChatStrings): String = when (uid) {
    myUid -> s.you
    CLAUDE_BOT_UID -> "Claude"
    ANTIGRAVITY_BOT_UID -> "Antigravity"
    else -> otherName
}

private data class PhotoViewState(val images: List<ChatImage>, val index: Int, val caption: String = "")

private data class VideoViewState(val attachment: ChatAttachment, val caption: String = "")

/** Subtle monochrome voice bar shown at the top of a conversation when scrolling away from a playing voice message. */
@Composable
private fun MiniVoiceBar(
    sender: String,
    durationMs: Long,
    progress: Float,
    playing: Boolean,
    speed: Float,
    earpiece: Boolean,
    s: ChatStrings,
    onToggle: () -> Unit,
    onCycleSpeed: () -> Unit,
    onJump: () -> Unit,
    onClose: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(DarkSurface)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 6.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onToggle, modifier = Modifier.size(36.dp)) {
                Icon(
                    if (playing) QMusicIcons.Pause else QMusicIcons.Play,
                    contentDescription = if (playing) com.qmusic.ui.A11y.pause else com.qmusic.ui.A11y.play,
                    tint = Ink,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(onClick = onJump).padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    sender + if (earpiece) " · ${s.voiceEarpiece}" else "",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    mmss((durationMs * progress).toLong()) + if (durationMs > 0L) " / ${mmss(durationMs)}" else "",
                    color = TextSecondary,
                    fontSize = 11.sp,
                )
            }
            Text(
                (if (speed == 1f) "1" else if (speed == 1.5f) "1.5" else "2") + "×",
                color = InkInverse,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Ink).clickable(onClick = onCycleSpeed).padding(horizontal = 7.dp, vertical = 3.dp),
            )
            IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                Icon(QMusicIcons.Close, contentDescription = com.qmusic.ui.A11y.close, tint = TextSecondary, modifier = Modifier.size(18.dp))
            }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(BorderSubtle)) {
            Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(2.dp).background(Ink))
        }
    }
}

/** Previewing a locked/paused recording before sending: play/pause, scrubbable waveform, and elapsed duration. */
@Composable
private fun VoicePreviewBar(
    draft: PickedFile,
    player: VoicePlayer?,
    modifier: Modifier = Modifier,
) {
    val playingUrl by (player?.playing ?: remember { kotlinx.coroutines.flow.MutableStateFlow<String?>(null) }).collectAsState()
    val activeUrl by (player?.active ?: remember { kotlinx.coroutines.flow.MutableStateFlow<String?>(null) }).collectAsState()
    val played by (player?.progress ?: remember { kotlinx.coroutines.flow.MutableStateFlow(0f) }).collectAsState()
    val isPlayingThis = playingUrl == draft.location
    val isActiveThis = activeUrl == draft.location
    var scrubbing by remember(draft.location) { mutableStateOf<Float?>(null) }
    val base = if (isActiveThis) played else 0f
    val shown = scrubbing ?: base
    Row(
        modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(DarkSurfaceVariant).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(32.dp).clip(CircleShape).background(Ink).clickable(enabled = player != null) { player?.toggle(draft.location) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (isPlayingThis) QMusicIcons.Pause else QMusicIcons.Play, contentDescription = null, tint = InkInverse, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(8.dp))
        VoiceWaveform(
            wave = draft.wave,
            progress = base,
            active = isActiveThis,
            fg = Ink,
            dim = Ink.copy(alpha = 0.28f),
            modifier = Modifier.weight(1f),
            onTap = { fraction ->
                if (isActiveThis) player?.seek(draft.location, fraction) else player?.toggle(draft.location)
            },
            onScrubChange = { scrubbing = it },
            onScrubCommit = { fraction ->
                if (isActiveThis) player?.seek(draft.location, fraction) else player?.toggle(draft.location)
            },
        )
        Spacer(Modifier.width(8.dp))
        Text(
            mmss(if (isActiveThis || scrubbing != null) (draft.durationMs * shown).toLong() else draft.durationMs),
            color = TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

/** Previewing a picked or camera-captured video before sending, with optional HD toggle and caption. */
@Composable
private fun SendVideoPage(
    file: PickedFile,
    s: ChatStrings,
    caption: String,
    onSend: (String, Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    PlatformBackHandler(enabled = true) { onCancel() }
    var text by remember(file.location) { mutableStateOf(caption) }
    var hd by remember(file.location) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onCancel) { Icon(QMusicIcons.Close, contentDescription = com.qmusic.ui.A11y.close, tint = Color.White) }
                Spacer(Modifier.weight(1f))
                val meta = listOf(
                    if (file.durationMs > 0) mmss(file.durationMs) else "",
                    if (file.size > 0) sizeLabel(file.size) else "",
                ).filter { it.isNotBlank() }.joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Text(meta, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, modifier = Modifier.padding(end = 10.dp))
                }
                Text(
                    "HD",
                    color = if (hd) Color.Black else Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (hd) Color.White else Color.Transparent)
                        .border(1.5.dp, Color.White, RoundedCornerShape(8.dp))
                        .clickable { hd = !hd }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            VideoMessagePlayer(file.location, Modifier.weight(1f).fillMaxWidth())
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(8.dp), verticalAlignment = Alignment.Bottom) {
                Box(Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(DarkSurfaceVariant).padding(horizontal = 16.dp, vertical = 11.dp)) {
                    if (text.isEmpty()) Text(s.addCaption, color = TextMuted, fontSize = 16.sp)
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it.take(ChatController.MAX_LENGTH) },
                        textStyle = TextStyle(color = TextPrimary, fontSize = 16.sp),
                        cursorBrush = SolidColor(Color.White),
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(Color.White).clickable { onSend(text, hd) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(QMusicIcons.Send, contentDescription = s.send, tint = Color.Black, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

/**
 * The photos of a message, full screen: pinch-to-zoom, pan when zoomed, double-tap zoom, vertical pull-to-dismiss,
 * optional caption, share, save / save-all for albums, and view-once lockdown.
 */
@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
@Composable
internal fun PhotoViewer(
    images: List<ChatImage>,
    start: Int,
    load: suspend (ChatImage) -> ByteArray?,
    caption: String = "",
    viewOnce: Boolean = false,
    s: ChatStrings = if (ChatMusic.english) ChatStrings.English else ChatStrings.Turkish,
    onClose: () -> Unit,
) {
    if (images.isEmpty()) {
        onClose()
        return
    }
    PlatformBackHandler(enabled = true) { onClose() }
    if (viewOnce) SecureScreen()
    val force = LocalForceImage.current
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = start.coerceIn(0, images.lastIndex)) { images.size }
    val loaded = remember(images) { androidx.compose.runtime.mutableStateMapOf<String, ByteArray>() }
    val save = rememberImageSaver()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val shareHook = ChatMediaHooks.shareImage
    val saveAllHook = ChatMediaHooks.saveAllImages

    var showChrome by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var pullOffset by remember { mutableStateOf(0f) }
    var savingAll by remember { mutableStateOf(false) }
    val fade = (1f - kotlin.math.abs(pullOffset) / 900f).coerceIn(0.3f, 1f)

    // Ensure every photo paged to is forced when auto-download is off, not just the first tapped tile.
    LaunchedEffect(pager.currentPage, images) {
        zoomed = false
        pullOffset = 0f
        images.getOrNull(pager.currentPage)?.let { force(it) }
    }

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = fade))) {
        androidx.compose.foundation.pager.HorizontalPager(
            state = pager,
            userScrollEnabled = !zoomed,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val image = images[page]
            var bytes by remember(image.id, image.url) { mutableStateOf<ByteArray?>(loaded[image.id]) }
            var loading by remember(image.id, image.url) { mutableStateOf(bytes == null) }
            var retry by remember(image.id, image.url) { mutableStateOf(0) }
            LaunchedEffect(image.id, image.url, retry) {
                val cached = loaded[image.id]
                if (cached != null) {
                    bytes = cached
                    loading = false
                    return@LaunchedEffect
                }
                loading = true
                force(image)
                val got = load(image)
                if (got != null) loaded[image.id] = got
                bytes = got
                loading = false
            }
            ZoomableBox(
                key = "${image.id}_$page",
                onTap = { showChrome = !showChrome },
                onDismiss = onClose,
                onZoomChanged = { if (page == pager.currentPage) zoomed = it },
                onPullChanged = { if (page == pager.currentPage) pullOffset = it },
                modifier = Modifier.fillMaxSize(),
            ) {
                val b = bytes
                if (b != null) {
                    AsyncImage(model = b, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                } else {
                    val thumb = remember(image.thumb) { image.thumb.takeIf { it.isNotEmpty() }?.let { runCatching { kotlin.io.encoding.Base64.decode(it) }.getOrNull() } }
                    if (thumb != null) {
                        AsyncImage(model = thumb, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().blur(18.dp))
                    }
                    if (loading) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Column(
                            Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.Black.copy(alpha = 0.65f))
                                .clickable { retry++ }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(QMusicIcons.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                            Spacer(Modifier.height(6.dp))
                            Text(s.photoLoadFailed, color = Color.White, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
        val current = images.getOrNull(pager.currentPage)?.let { loaded[it.id] }
        if (showChrome) {
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)))
                    .statusBarsPadding()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(QMusicIcons.Back, contentDescription = com.qmusic.ui.A11y.back, tint = Color.White)
                }
                if (viewOnce) {
                    Text(
                        "1 · ${s.viewOnce}",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                } else if (images.size > 1) {
                    Text(
                        "${pager.currentPage + 1} / ${images.size}",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (!viewOnce) {
                    if (images.size > 1) {
                        Row(
                            Modifier
                                .padding(end = 6.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White.copy(alpha = 0.16f))
                                .clickable(enabled = !savingAll) {
                                    savingAll = true
                                    scope.launch {
                                        val stamp = Clock.System.now().toEpochMilliseconds()
                                        val items = images.mapIndexedNotNull { idx, img ->
                                            val b = loaded[img.id] ?: run {
                                                force(img)
                                                load(img)?.also { loaded[img.id] = it }
                                            }
                                            b?.let { it to "Nuvelo_${stamp}_${idx + 1}" }
                                        }
                                        if (items.isNotEmpty() && saveAllHook != null) {
                                            saveAllHook(items) { _, _ -> savingAll = false }
                                        } else {
                                            items.forEach { (b, n) -> save(b, n) }
                                            savingAll = false
                                        }
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (savingAll) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                            } else {
                                Text(s.saveAll, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    if (current != null && shareHook != null) {
                        IconButton(onClick = { shareHook(current, "Nuvelo_" + Clock.System.now().toEpochMilliseconds()) }) {
                            Icon(QMusicIcons.Share, contentDescription = s.sharePhoto, tint = Color.White, modifier = Modifier.size(21.dp))
                        }
                    }
                    if (current != null) {
                        IconButton(onClick = { save(current, "Nuvelo_" + Clock.System.now().toEpochMilliseconds()) }) {
                            Icon(QMusicIcons.Download, contentDescription = s.download, tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                    }
                }
            }
            if (caption.isNotBlank()) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                        .navigationBarsPadding()
                        .heightIn(max = 180.dp)
                        .verticalScroll(androidx.compose.foundation.rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Text(caption, color = Color.White, fontSize = 14.sp, lineHeight = 20.sp)
                }
            }
        }
    }
}

/** What "/" offers in Claude's conversation: a new conversation, and the models. */
@Composable
private fun SlashCommands(query: String, current: String?, bot: String, s: ChatStrings, onNew: () -> Unit, onModel: (String) -> Unit) {
    val q = query.lowercase().trim()
    val accent = aiBotColor(bot)
    val rows = buildList {
        add(Triple("/yeni", if (bot == ANTIGRAVITY_BOT_UID) (if (s.english) "Start a new chat (Antigravity forgets the last one)" else "Yeni sohbet başlat (Antigravity öncekini unutur)") else s.cmdNew) { onNew() })
        aiBotModels(bot).forEach { model -> add(Triple("/model $model", modelBlurb(model, s)) { onModel(model) }) }
    }.filter { (command, _, _) -> command.startsWith(q) || q == "/" || (q.startsWith("/m") && command.startsWith("/model")) }
    if (rows.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(DarkSurfaceVariant)
            .padding(vertical = 6.dp),
    ) {
        rows.forEach { (command, blurb, run) ->
            val chosen = current != null && command == "/model $current"
            Row(
                modifier = Modifier.fillMaxWidth().clickable(onClick = run).padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(command, color = if (chosen) accent else TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                Spacer(Modifier.width(12.dp))
                Text(blurb, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (chosen) Icon(QMusicIcons.Check, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            }
        }
    }
}

private fun modelBlurb(model: String, s: ChatStrings): String = when (model) {
    "opus" -> s.modelOpus
    "haiku" -> s.modelHaiku
    "neon" -> if (s.english) "Gemini's strongest: hard questions" else "Gemini'nin en güçlüsü: zor sorular"
    "carbon" -> if (s.english) "Balanced: fast and capable" else "Dengeli: hızlı ve yetenekli"
    "argon" -> if (s.english) "Light and quick" else "Hafif ve çabuk"
    "flash" -> if (s.english) "Fastest, for short questions" else "En hızlısı, kısa sorular için"
    else -> s.modelSonnet
}

/** Claude's answer as Markdown (bold, lists, code with colours), drawn as it streams in. */
@Composable
private fun ClaudeMarkdown(text: String, streaming: Boolean, modifier: Modifier) {
    val body = TextStyle(color = TextPrimary, fontSize = 16.sp, lineHeight = 22.sp)
    com.mikepenz.markdown.m3.Markdown(
        content = if (streaming) "$text ▍" else text,
        colors = com.mikepenz.markdown.m3.markdownColor(
            text = TextPrimary,
            codeText = TextPrimary,
            codeBackground = if (com.qmusic.ui.theme.lightTheme) Color(0xFFF6EEEA) else Color(0xFF15100E),
            inlineCodeBackground = if (com.qmusic.ui.theme.lightTheme) Color(0xFFF6EEEA) else Color(0xFF15100E),
            linkText = ClaudeCoral,
        ),
        typography = com.mikepenz.markdown.m3.markdownTypography(
            text = body,
            paragraph = body,
            code = body.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 13.sp, lineHeight = 18.sp),
            h1 = body.copy(fontSize = 19.sp, fontWeight = FontWeight.Bold),
            h2 = body.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
            h3 = body.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
            h4 = body.copy(fontWeight = FontWeight.Bold),
            h5 = body.copy(fontWeight = FontWeight.Bold),
            h6 = body.copy(fontWeight = FontWeight.Bold),
            bullet = body,
            list = body,
            ordered = body,
        ),
        components = com.mikepenz.markdown.compose.components.markdownComponents(
            codeBlock = { com.mikepenz.markdown.compose.elements.MarkdownHighlightedCodeBlock(it.content, it.node) },
            codeFence = { com.mikepenz.markdown.compose.elements.MarkdownHighlightedCodeFence(it.content, it.node) },
        ),
        modifier = modifier,
    )
}

/** A person in a list: picture, name, @username, and what can be done ([trailing]). */
@Composable
internal fun PersonRow(user: ChatUser, onClick: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChatAvatar(user, 48.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(user.name, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (user.username.isNotEmpty()) Text("@" + user.username, color = TextSecondary, fontSize = 14.sp, maxLines = 1)
        }
        trailing()
    }
}

/** A small pill button (white when it is the thing to do, grey otherwise). */
@Composable
internal fun Pill(text: String, primary: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .pressScale(0.94f)
            .clip(RoundedCornerShape(18.dp))
            .background(if (primary) Ink else DarkSurfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) { Text(text, color = if (primary) InkInverse else TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
}

/** Add / requested (tap to take back) / accept / friends, as fits. */
@Composable
private fun FriendButton(controller: ChatController, user: ChatUser, s: ChatStrings) {
    if (isAiBot(user.uid)) return
    val status by remember(user.uid) { controller.friendStatus(user.uid) }.collectAsState(initial = FriendStatus.NONE)
    when (status) {
        FriendStatus.NONE -> Pill(s.addFriend, primary = true) { controller.requestFriend(user) }
        FriendStatus.REQUESTED -> Pill(s.requested, primary = false) { controller.unfriend(user) }
        FriendStatus.INCOMING -> Pill(s.accept, primary = true) { controller.acceptFriend(user) }
        FriendStatus.FRIENDS -> Pill("✓ " + s.friendsBadge, primary = false) {}
    }
}

/** Friend requests to answer, then the friends; a tap opens a profile. */
@Composable
private fun FriendsPage(controller: ChatController, s: ChatStrings) {
    val friends by controller.friends.collectAsState()
    val incoming by controller.friendRequests.collectAsState()
    Column(Modifier.fillMaxSize()) {
        TopBar(s.friends, { controller.pop() }, actions = {
            IconButton(onClick = { controller.openNewChat() }) { Icon(QMusicIcons.Search, contentDescription = s.findFriends, tint = Ink) }
        })
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp)) {
            if (incoming.isNotEmpty()) {
                item { SectionTitle(s.requests + " · " + incoming.size) }
                items(incoming, key = { "r" + it.uid }) { user ->
                    PersonRow(user, onClick = { controller.openProfile(user) }) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill(s.decline, primary = false) { controller.unfriend(user) }
                            Pill(s.accept, primary = true) { controller.acceptFriend(user) }
                        }
                    }
                }
            }
            item { SectionTitle(s.friends + if (friends.isNotEmpty()) " · " + friends.size else "") }
            if (friends.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(s.noFriends, color = TextSecondary, fontSize = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Spacer(Modifier.height(16.dp))
                        Box(Modifier.width(220.dp)) { WhiteButton(s.findFriends) { controller.openNewChat() } }
                    }
                }
            }
            items(friends, key = { "f" + it.uid }) { user ->
                PersonRow(user, onClick = { controller.openProfile(user) }) {
                    IconButton(onClick = { controller.openConversation(user) }) { Icon(QMusicIcons.Chat, contentDescription = s.message, tint = Ink) }
                }
            }
        }
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(text, color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp))
}

/**
 * Someone's page: the big picture (a tap shows it full screen), name, @username, whether they are online, what can
 * be done with them, and the photos shared in the conversation.
 */
@Composable
private fun ProfilePage(controller: ChatController, s: ChatStrings, me: ChatUser, user: ChatUser, onCall: ((ChatUser, Boolean) -> Unit)?) {
    val presence by remember(user.uid) { controller.presence(user) }.collectAsState(initial = null)
    val blocked by controller.blocked.collectAsState()
    val messages by remember(user.uid) { controller.messages(user) }.collectAsState(initial = null)
    val gameStats by remember(user.uid) { controller.gameStats(user) }.collectAsState(initial = com.qmusic.ui.chat.games.ChatGameStats())
    var bigPhoto by remember { mutableStateOf(false) }
    var viewingPhotos by remember { mutableStateOf<Pair<List<ChatImage>, Int>?>(null) }
    var videoOpen by remember { mutableStateOf<String?>(null) }
    val openFile = rememberAttachmentOpener()
    // Their latest profile (the about line, a new picture).
    val fresh by androidx.compose.runtime.produceState(user, user.uid) { controller.userFresh(user.uid)?.let { value = it } }
    val isClaude = isAiBot(user.uid)
    val isBlocked = user.uid in blocked
    val friendStatus by remember(user.uid) { controller.friendStatus(user.uid) }.collectAsState(initial = FriendStatus.NONE)
    val profileList = androidx.compose.foundation.lazy.rememberLazyListState()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val fadeStart = with(density) { 90.dp.toPx() }
    val fadeDistance = with(density) { 70.dp.toPx() }
    val compactProgress = if (profileList.firstVisibleItemIndex > 0) 1f else
        ((profileList.firstVisibleItemScrollOffset - fadeStart) / fadeDistance).coerceIn(0f, 1f)

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
        TopBar("", { controller.pop() }, leading = {
            if (compactProgress > 0f) {
                Row(
                    Modifier.fillMaxWidth().graphicsLayer {
                        alpha = compactProgress
                        translationY = (1f - compactProgress) * 5.dp.toPx()
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChatAvatar(user, 34.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(user.name, color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else Spacer(Modifier.fillMaxWidth())
        })
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = profileList, contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 32.dp)) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.clip(CircleShape).clickable(enabled = user.photo != null) { bigPhoto = true }) { ChatAvatar(user, 132.dp) }
                    Spacer(Modifier.height(16.dp))
                    Text(user.name, color = TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
                    UserBadge(user.uid, modifier = Modifier.padding(top = 6.dp, bottom = 2.dp))
                    if (user.username.isNotEmpty() && !isClaude) Text("@" + user.username, color = TextSecondary, fontSize = 15.sp)
                    if (fresh.about.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(fresh.about, color = TextPrimary, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(horizontal = 32.dp))
                    }
                    val seen = presence
                    val status = when {
                        seen?.online == true -> s.online
                        seen != null && seen.lastSeen > 0 -> s.lastSeen + " " + seenLabel(seen.lastSeen, s)
                        else -> null
                    }
                    if (status != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(status, color = if (seen?.online == true) TextPrimary else TextMuted, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(22.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        ProfileAction(QMusicIcons.Chat, s.message) { controller.openConversation(user) }
                        if (onCall != null && !isClaude && !isBlocked) {
                            ProfileAction(QMusicIcons.Phone, s.callVoice) { onCall(user, false) }
                            ProfileAction(QMusicIcons.Camera, s.callVideo) { onCall(user, true) }
                        }
                    }
                    if (!isClaude && user.uid != me.uid) {
                        // What they play now, and their profile song.
                        val playingNow = rememberListening("profile", setOf(user.uid))[user.uid]
                        if (playingNow != null) {
                            Spacer(Modifier.height(10.dp))
                            ListeningLine(playingNow) { controller.openShare(playingNow) }
                        }
                        Spacer(Modifier.height(8.dp))
                        ProfileSongCard(user.uid) { controller.openShare(it) }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FriendButton(controller, user, s)
                            if (friendStatus == FriendStatus.FRIENDS) Pill(s.removeFriend, primary = false) { controller.unfriend(user) }
                            Pill(if (isBlocked) s.unblock else s.block, primary = false) { controller.setBlocked(user, !isBlocked) }
                        }
                    }
                }
            }
            // Their own ringtone for Qeyf calls (a song, or one of Qeyf's sounds).
            if (isFounder(me.uid) && !isClaude && user.uid != me.uid) item { DeveloperBadgeSwitch(controller, user) }
            if (isFounder(me.uid) && !isClaude && user.uid != me.uid) item { ClaudeAccessSwitch(controller, user) }
            if (isFounder(me.uid) && !isClaude && user.uid != me.uid) item { AntigravityAccessSwitch(controller, user) }
            if (!isClaude && user.uid != me.uid) item { PersonRingRow(s, user) }
            // An encrypted conversation: its safety code, to check side by side.
            if (!isClaude && user.uid != me.uid) item {
                val tick by E2e.api.changes.collectAsState()
                val id = remember(user.uid) { controller.chatIdWith(user) }
                LaunchedEffect(id) { id?.let { E2e.api.watch(it) } }
                if (remember(tick, id) { id?.let { E2e.api.version(it) } != null }) {
                    val w = remember(ChatMusic.english) { E2eWords(ChatMusic.english) }
                    Row(
                        Modifier.fillMaxWidth().clickable { controller.push(ChatRoute.SafetyCode(user)) }.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(QMusicIcons.Lock, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(w.encrypted, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(w.safetyCode, color = TextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }
            if (!isClaude && gameStats.totalPlayed > 0) {
                item {
                    com.qmusic.ui.chat.games.GameScoreboardCard(
                        stats = gameStats,
                        names = mapOf(me.uid to me.name, user.uid to user.name),
                        myUid = me.uid,
                        s = s,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
            if (!messages.isNullOrEmpty()) {
                item { SectionTitle(s.media) }
                item {
                    MediaTabs(
                        messages.orEmpty(),
                        s,
                        loadImage = { i -> controller.imageBytes(user, i) },
                        onOpenPhotos = { list, index -> viewingPhotos = list to index },
                        onOpenVideo = { videoOpen = it },
                        onOpenFile = openFile,
                    )
                }
            }
        }
        }
        if (bigPhoto && user.photo != null) {
            ZoomablePhoto(user.photo, user.name) { bigPhoto = false }
        }
        viewingPhotos?.let { (list, index) ->
            PhotoViewer(list, index, load = { i -> controller.imageBytes(user, i) }, s = s) { viewingPhotos = null }
        }
        videoOpen?.let { url ->
            val msg = messages?.firstOrNull { it.attachment?.url == url }
            VideoViewer(
                url = url,
                caption = msg?.text.orEmpty(),
                name = msg?.attachment?.name.orEmpty(),
                mime = msg?.attachment?.mime.orEmpty(),
                s = s,
            ) { videoOpen = null }
        }
    }
}

@Composable
private fun ProfileAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(76.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 8.dp)) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(DarkSurfaceVariant), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, tint = Ink, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(label, color = TextSecondary, fontSize = 12.sp, maxLines = 1)
    }
}

private sealed interface ListRow {
    val key: String

    data class Day(val at: Long) : ListRow {
        override val key get() = "day$at"
    }

    data class Message(val m: ChatMessage) : ListRow {
        override val key get() = m.id
    }

    /** "5 unread messages", over the first one not read when the conversation was opened. */
    data class Unread(val count: Int) : ListRow {
        override val key get() = "unread"
    }
}

/** The messages with a date line wherever the day changes. */
private fun withDays(list: List<ChatMessage>, unreadAfter: Long = Long.MAX_VALUE, myUid: String = "", openedAt: Long = Long.MAX_VALUE): List<ListRow> {
    val out = ArrayList<ListRow>(list.size + 5)
    var day: kotlinx.datetime.LocalDate? = null
    val firstUnread = list.indexOfFirst { it.at > unreadAfter && it.from != myUid && !it.system }
    for ((i, m) in list.withIndex()) {
        val d = local(m.at).date
        if (d != day) {
            out += ListRow.Day(m.at)
            day = d
        }
        // Only what others wrote before the chat was opened counts (not one's own, not what came while reading).
        if (i == firstUnread) out += ListRow.Unread(list.drop(i).count { it.from != myUid && !it.system && it.at <= openedAt })
        out += ListRow.Message(m)
    }
    return out
}

/** A message's text with inline formatting (*bold*, _italic_, ~strike~, `code`, ||spoiler||) and clickable links. */
@Composable
private fun LinkedText(text: String, color: Color, linkColor: Color, modifier: Modifier) {
    // Calls logged in the conversation ("📞 Missed call"): a drawn phone in front, not the emoji.
    val parts = ChatPreview.split(text, false)
    if (parts.kind == PreviewKind.CALL || parts.kind == PreviewKind.MISSED_CALL || parts.kind == PreviewKind.VIDEO_CALL) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Icon(
                ChatPreview.icon(parts.kind),
                contentDescription = null,
                tint = if (parts.kind == PreviewKind.MISSED_CALL) Color(0xFFFF5A5F) else color,
                modifier = Modifier.padding(end = 8.dp).size(18.dp),
            )
            Text(text = parts.text, color = color, fontSize = 16.sp, lineHeight = 21.sp)
        }
        return
    }
    if (!ChatTextFormat.hasFormatting(text)) {
        Text(text = emojiFitted(text), color = color, fontSize = 16.sp, lineHeight = 21.sp, style = androidx.compose.ui.text.TextStyle(lineHeightStyle = EvenLines), modifier = modifier)
        return
    }
    FormattedMessageText(text = text, color = color, linkColor = linkColor, modifier = modifier)
}

/**
 * "Writing…" as a bubble of theirs at the bottom of the conversation: three dots rising one after another, or a small
 * microphone that breathes while they record a voice message.
 */
@Composable
private fun TypingBubble(recording: Boolean) {
    val t = rememberInfiniteTransition()
    val phase by t.animateFloat(
        0f,
        1f,
        androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(1_200, easing = androidx.compose.animation.core.LinearEasing),
        ),
    )
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        Row(
            Modifier
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 18.dp))
                .background(DarkSurfaceVariant)
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (recording) {
                val breathe = 0.55f + 0.45f * kotlin.math.abs(kotlin.math.sin(phase * kotlin.math.PI.toFloat() * 2f))
                Icon(QMusicIcons.Mic, contentDescription = null, tint = Ink.copy(alpha = breathe), modifier = Modifier.size(16.dp))
            } else {
                for (i in 0 until 3) {
                    // Each dot rises in its turn, a third of the way after the one before.
                    val local = ((phase - i * 0.18f) % 1f + 1f) % 1f
                    val lift = if (local < 0.4f) kotlin.math.sin(local / 0.4f * kotlin.math.PI.toFloat()) else 0f
                    Box(
                        Modifier
                            .offset(y = (-4f * lift).dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Ink.copy(alpha = 0.45f + 0.5f * lift)),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(
    m: ChatMessage,
    mine: Boolean,
    read: Boolean,
    delivered: Boolean = false,
    s: ChatStrings,
    otherName: String,
    reactions: Map<String, String>,
    myUid: String,
    onOpenShare: (SharedItem) -> Unit,
    onDelete: () -> Unit,
    onReply: () -> Unit,
    onReact: (String?) -> Unit,
    loadImage: suspend (ChatImage) -> ByteArray?,
    onOpenImages: (List<ChatImage>, Int) -> Unit,
    /** Claude is answering this message: looking, thinking or writing. */
    assisting: String? = null,
    /** What Claude does and thinks while it answers this message. */
    assistWork: ClaudeAssist? = null,
    inClaudeChat: Boolean = false,
    /** The group members' names, for quotes. */
    names: Map<String, String> = emptyMap(),
    /** In a group: who wrote it (shown over it). */
    senderName: String? = null,
    voicePlayer: VoicePlayer? = null,
    voicePlayed: Boolean = false,
    onVoicePlay: () -> Unit = {},
    onOpenVideo: (String) -> Unit = {},
    onOpenFile: (ChatAttachment) -> Unit = {},
    onJoin: () -> Unit = {},
    /** The message the search is on. */
    highlight: Boolean = false,
    starred: Boolean = false,
    /** Picking several messages: a tap ticks this one. */
    selecting: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    /** Held: starts picking with this one (as on WhatsApp). */
    onStartSelect: () -> Unit = onToggleSelect,
    /** The reactions over it (just held). */
    reactBar: Boolean = false,
    /** The bar's "more": its menu. */
    showMenu: Boolean = false,
    onMenuClosed: () -> Unit = {},
    /** A voice message as text: absent (not asked), null (being done) or the text. */
    transcript: Pair<Boolean, String?> = false to null,
    onTranscribe: () -> Unit = {},
    /** The message in the app's language, the same way. */
    translation: Pair<Boolean, String?> = false to null,
    onTranslate: (() -> Unit)? = null,
    onSpeak: (() -> Unit)? = null,
    onCopy: (() -> Unit)? = null,
    onForward: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    onStar: () -> Unit = {},
    onInfo: (() -> Unit)? = null,
    onQuoteTap: (String) -> Unit = {},
    loadPreview: suspend (String) -> LinkPreview? = { null },
    pollVotes: Map<String, List<Int>> = emptyMap(),
    onVote: (List<Int>) -> Unit = {},
    onShowVoters: () -> Unit = {},
    onClosePoll: (() -> Unit)? = null,
    onSaveContact: (ChatContact) -> Unit = {},
    onShowReactions: () -> Unit = {},
    pinned: Boolean = false,
    onPin: (() -> Unit)? = null,
    /** A view-once photo: opened (by the other side, on the sender's phone; by this person, on theirs). */
    openedOnce: Boolean = false,
    onOpenOnce: () -> Unit = {},
    mentionsMe: Boolean = false,
    /** A live location in it: where its sender is now, who they are, and opening the map / stopping the sharing. */
    liveNow: LiveLocation? = null,
    liveSender: ChatUser? = null,
    onOpenLive: (Pair<Double, Double>) -> Unit = {},
    onStopLive: () -> Unit = {},
    /** In a group, the sender (their picture beside the bubble); null for one's own and in a chat of two. */
    avatar: ChatUser? = null,
    /** The first of a run of the same sender's messages: it has the picture, the name and the tail. */
    firstOfRun: Boolean = true,
    /** Whether the message this message replies to is loaded and deleted for everyone. */
    quoteDeleted: Boolean = false,
    gameSession: com.qmusic.ui.chat.games.GameSession? = null,
    gameNowMs: Long = 0L,
    onGameJoin: () -> Unit = {},
    onGameOpen: () -> Unit = {},
) {
    if (m.system) {
        SystemLine(systemLineText(m, mine, otherName, names, s))
        return
    }
    var menu by remember { mutableStateOf(false) }
    var reactPickerOpen by remember { mutableStateOf(false) }
    LaunchedEffect(showMenu) { if (showMenu) menu = true }
    if (reactPickerOpen) {
        ReactionEmojiPickerDialog(
            currentEmoji = reactions[myUid],
            s = s,
            onPick = { emoji -> onReact(if (reactions[myUid] == emoji) null else emoji) },
            onDismiss = { reactPickerOpen = false },
        )
    }
    // A tap on a sticker: shown big, and kept among the person's own with a tap (as on WhatsApp).
    var stickerOpen by remember { mutableStateOf(false) }
    if (stickerOpen) m.gif?.let { g -> StickerSheet(g, s) { stickerOpen = false } }
    // One to three emoji alone: big, without a bubble, as people expect.
    val bigEmoji = !m.deleted && m.images.isEmpty() && m.attachment == null && m.share == null && m.replyTo == null && m.poll == null && m.event == null && m.location == null && m.contact == null && m.game == null &&
        (isBigEmoji(m.text) || (m.gif?.sticker == true && m.text.isBlank()))
    val hasCard = m.share != null || m.images.isNotEmpty() || m.attachment != null || m.poll != null || m.event != null || m.location != null || m.contact != null || m.game != null
    val fromClaude = isAiBot(m.from)
    // Pull a message to the right to answer it.
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val swipe = remember { androidx.compose.animation.core.Animatable(0f) }
    val swipeScope = androidx.compose.runtime.rememberCoroutineScope()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val threshold = with(density) { 64.dp.toPx() }
    // An assistant at work on it: its colours flow around the edge.
    val workingEdge = if (assisting != null) flowingEdge(aiBotTones(assistWork?.by ?: CLAUDE_BOT_UID)) else null
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) Ink.copy(alpha = 0.12f) else Color.Transparent)
            // Picking: a tap anywhere on its row ticks it (or unticks it).
            .then(if (selecting) Modifier.clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { onToggleSelect() } else Modifier)
            .pointerInput(m.id, selecting, m.deleted, m.system, m.failed) {
                if (selecting || m.deleted || m.system || m.failed) return@pointerInput
                // Where the finger has pulled it, kept here: each move adds to this, not to the shown value (which
                // lags a frame behind on a slow phone, so the bubble jumped back and forth: the shaking).
                var pulled = 0f
                detectHorizontalDragGestures(
                    onDragStart = { pulled = swipe.value },
                    onDragEnd = {
                        if (pulled >= threshold && !m.deleted && !m.system) onReply()
                        pulled = 0f
                        swipeScope.launch { swipe.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 600f)) }
                    },
                    onDragCancel = {
                        pulled = 0f
                        swipeScope.launch { swipe.animateTo(0f) }
                    },
                    onHorizontalDrag = { change, amount ->
                        val before = pulled
                        pulled = (before + amount * 0.6f).coerceIn(0f, threshold * 1.4f)
                        if (before < threshold && pulled >= threshold) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        val to = pulled
                        swipeScope.launch { swipe.snapTo(to) }
                        change.consume()
                    },
                )
            },
        contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        // The answer arrow that appears while pulling (read while drawing only: the bubble is not rebuilt on every
        // move of the finger, which on a slow phone made it stutter).
        Icon(
            QMusicIcons.Back,
            contentDescription = null,
            tint = Ink,
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp).size(20.dp).graphicsLayer {
                rotationZ = 180f
                alpha = if (swipe.value > 4f) (swipe.value / threshold).coerceIn(0f, 1f) else 0f
            },
        )
        // In a group: the picture, then a tail from the bubble's top corner towards it (the first of a run).
        val tailed = avatar != null && firstOfRun && !bigEmoji
        val bubbleShape = if (avatar != null) {
            RoundedCornerShape(topStart = if (tailed) 0.dp else 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
        } else {
            RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = if (mine) 18.dp else 4.dp, bottomEnd = if (mine) 4.dp else 18.dp)
        }
        val bubbleColor = if (bigEmoji) Color.Transparent else if (m.deleted) DarkSurface else if (mine) Ink else if (fromClaude) (if (m.from == ANTIGRAVITY_BOT_UID) AntigravityBubble else ClaudeBubble) else DarkSurfaceVariant
        Row(Modifier.offset { androidx.compose.ui.unit.IntOffset(swipe.value.roundToInt(), 0) }, verticalAlignment = Alignment.Top) {
        if (avatar != null) {
            if (firstOfRun) ChatAvatar(avatar, 30.dp) else Spacer(Modifier.width(30.dp))
            Spacer(Modifier.width(2.dp))
            if (tailed) {
                androidx.compose.foundation.Canvas(Modifier.size(width = 7.dp, height = 12.dp)) {
                    drawPath(
                        androidx.compose.ui.graphics.Path().apply {
                            moveTo(size.width, 0f)
                            lineTo(0f, 0f)
                            quadraticBezierTo(size.width * 0.55f, size.height * 0.35f, size.width, size.height)
                            close()
                        },
                        bubbleColor,
                    )
                }
            } else {
                Spacer(Modifier.width(7.dp))
            }
        }
        Column(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .animateContentSize(tween(com.qmusic.ui.motion.Motion.SHORT))
                .clip(bubbleShape)
                .background(bubbleColor)
                .then(
                    if (highlight) {
                        Modifier.border(2.dp, ClaudeCoral, bubbleShape)
                    } else if (workingEdge != null) {
                        Modifier.border(1.5.dp, workingEdge, bubbleShape)
                    } else {
                        Modifier
                    },
                )
                .rightClick { if (selecting) onToggleSelect() else onStartSelect() }
                .combinedClickable(
                    onClick = {
                        when {
                            selecting -> onToggleSelect()
                            m.gif?.sticker == true && !m.deleted -> stickerOpen = true
                            else -> m.share?.let(onOpenShare)
                        }
                    },
                    onLongClick = {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        if (selecting) onToggleSelect() else onStartSelect()
                    },
                    // Two quick taps: a heart (again: taken back).
                    onDoubleClick = if (selecting || m.deleted || m.pending || m.failed) null else ({ onReact(if (reactions[myUid] == REACTIONS.first()) null else REACTIONS.first()) }),
                )
                .padding(if (hasCard) 4.dp else 0.dp),
        ) {
            val fg = if (mine && !m.deleted && !bigEmoji) InkInverse else TextPrimary
            val fgSoft = if (mine && !m.deleted && !bigEmoji) InkInverse.copy(alpha = 0.55f) else TextSecondary
            if (m.forwarded && !m.deleted) {
                Text(s.forwarded, color = fgSoft, fontSize = 11.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, modifier = Modifier.padding(start = 10.dp, end = 12.dp, top = 6.dp))
            }
            if (senderName != null && firstOfRun) {
                Text(
                    senderName,
                    color = if (isAiBot(m.from)) aiBotColor(m.from) else memberColor(m.from),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 10.dp, end = 12.dp, top = if (m.share != null || m.images.isNotEmpty() || m.attachment != null) 4.dp else 8.dp),
                )
            }
            if (m.deleted) {
                Text(
                    s.deletedMessage,
                    color = TextSecondary,
                    fontSize = 15.sp,
                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp),
                )
            }
            m.replyTo?.takeIf { !m.deleted }?.let { quoted ->
                val showThumb = !quoteDeleted && quoted.thumb.isNotEmpty()
                Row(
                    modifier = Modifier
                        .padding(start = 8.dp, end = 8.dp, top = 8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (mine) InkInverse.copy(alpha = 0.07f) else Ink.copy(alpha = 0.07f))
                        .clickable(enabled = !selecting) { onQuoteTap(if (quoted.id.startsWith("status_")) "status:" + quoted.from else quoted.id) }
                        .padding(end = if (showThumb) 4.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(3.dp).height(40.dp).background(if (mine) InkInverse else Ink))
                    Column(Modifier.weight(1f, fill = false).padding(start = 8.dp, top = 4.dp, bottom = 4.dp)) {
                        Text(
                            if (quoted.from == myUid) s.you else names[quoted.from] ?: nameOf(quoted.from, myUid, otherName, s),
                            color = if (mine) InkInverse else TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            if (quoteDeleted) androidx.compose.ui.text.AnnotatedString(s.deletedMessage) else emojiFitted(ChatPreview.plain(quoted.text, s.english)),
                            color = fgSoft,
                            fontSize = 13.sp,
                            lineHeight = 17.sp,
                            fontStyle = if (quoteDeleted) androidx.compose.ui.text.font.FontStyle.Italic else androidx.compose.ui.text.font.FontStyle.Normal,
                            style = androidx.compose.ui.text.TextStyle(lineHeightStyle = EvenLines),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (showThumb) QuoteThumb(quoted.thumb)
                }
            }
            // Claude's answers: who (in other conversations) and which model.
            if (fromClaude && !inClaudeChat) {
                Row(Modifier.padding(start = 10.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AiBotAvatar(m.from, 16.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(aiBotName(m.from), color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    if (m.model != null) Text("  ·  " + m.model, color = fgSoft, fontSize = 11.sp)
                }
            } else if (!mine && m.model != null) {
                Text(m.model, color = fgSoft, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp))
            }
            if (!m.deleted) m.gif?.let { g -> GifView(g) }
            if (m.images.isNotEmpty() && m.viewOnce && !m.deleted) {
                ViewOnceCard(mine, openedOnce, s, onOpenOnce)
            } else if (m.images.isNotEmpty()) {
                ChatAlbum(m.images, loadImage, { index -> onOpenImages(m.images, index) }, scanning = assisting != null, scanColor = aiBotColor(assistWork?.by ?: CLAUDE_BOT_UID))
                m.progress?.let { p ->
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { p },
                        color = if (mine) InkInverse else Ink,
                        trackColor = Color.Transparent,
                        modifier = Modifier.width(260.dp).padding(top = 4.dp),
                    )
                }
            }
            m.attachment?.let { a ->
                when (a.kind) {
                    AttachmentKind.VOICE -> Column {
                        VoiceBubble(a, mine, voicePlayer, m.progress, played = voicePlayed, onPlay = onVoicePlay)
                        if (!m.deleted && !m.pending) {
                            val (asked, said) = transcript
                            val soft = if (mine) InkInverse.copy(alpha = 0.7f) else TextSecondary
                            when {
                                !asked -> Text(
                                    s.transcribe,
                                    color = soft,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(start = 12.dp, top = 2.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onTranscribe).padding(4.dp),
                                )
                                said == null -> Text(s.transcribing, color = soft, fontSize = 12.sp, modifier = Modifier.padding(start = 16.dp, top = 2.dp))
                                else -> Text(said, color = if (mine) InkInverse else TextPrimary, fontSize = 14.sp, modifier = Modifier.widthIn(max = 260.dp).padding(start = 12.dp, end = 12.dp, top = 2.dp))
                            }
                        }
                    }
                    AttachmentKind.VIDEO -> VideoBubble(a, m.progress) { onOpenVideo(a.url) }
                    AttachmentKind.FILE -> FileBubble(a, mine, m.progress, s) { onOpenFile(a) }
                }
            }
            if (!m.deleted) {
                m.poll?.let { poll -> PollCard(poll, pollVotes, myUid, mine, s, onVote = onVote, onShowVoters = onShowVoters, onClosePoll = onClosePoll) }
                m.event?.let { event -> EventCard(event, pollVotes, myUid, mine, onVote = onVote) }
                m.location?.let { place ->
                    if (place.live) {
                        LiveLocationCard(
                            place = place,
                            sender = liveSender ?: ChatUser(m.from, "", ""),
                            live = liveNow,
                            mine = mine,
                            onOpen = { onOpenLive((liveNow?.lat ?: place.lat) to (liveNow?.lng ?: place.lng)) },
                            onStop = onStopLive,
                        )
                    } else {
                        LocationCard(place, mine, s)
                    }
                }
                m.contact?.let { c -> ContactCard(c, mine, s) { onSaveContact(c) } }
                m.game?.let { g ->
                    com.qmusic.ui.chat.games.GameMessageCard(
                        ref = g,
                        session = gameSession,
                        myUid = myUid,
                        mine = mine,
                        nowMs = gameNowMs,
                        s = s,
                        onJoin = onGameJoin,
                        onOpen = onGameOpen,
                    )
                }
            }
            m.share?.let { ShareCard(it, mine, s) }
            if (m.together && m.share != null && !mine) {
                Box(Modifier.padding(start = 8.dp, top = 8.dp)) { Pill(s.join, primary = true, onClick = onJoin) }
            }
            if (m.locked && !m.deleted) {
                Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(QMusicIcons.Lock, contentDescription = null, tint = fg.copy(alpha = 0.6f), modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(E2eWords(ChatMusic.english).unreadable, color = fg.copy(alpha = 0.7f), fontSize = 14.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
                }
            } else if (m.text.isNotEmpty() && !m.deleted) {
                val textModifier = Modifier.padding(start = 12.dp, end = 12.dp, top = if (!mine && m.model != null) 2.dp else 8.dp)
                when {
                    fromClaude -> ClaudeMarkdown(m.text, m.streaming, textModifier)
                    bigEmoji -> Text(text = m.text, fontSize = 46.sp, lineHeight = 54.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                    else -> LinkedText(m.text, fg, if (mine) Color(0xFF0B57D0) else Color(0xFF8AB4F8), textModifier)
                }
                if (!fromClaude) firstLink(m.text)?.let { link -> LinkPreviewCard(link, mine, loadPreview) }
                if (translation.first && !m.deleted) {
                    val soft = if (mine) InkInverse.copy(alpha = 0.6f) else TextSecondary
                    Column(Modifier.widthIn(max = 280.dp).padding(start = 12.dp, end = 12.dp, top = 4.dp)) {
                        Text(s.translation, color = soft, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Text(translation.second ?: s.translating, color = if (translation.second == null) soft else fg, fontSize = 15.sp)
                    }
                }
            }
            Row(
                modifier = Modifier.align(Alignment.End).padding(start = 12.dp, end = 10.dp, bottom = 6.dp, top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (m.expireAt > 0) Icon(QMusicIcons.Timer, contentDescription = null, tint = fgSoft, modifier = Modifier.padding(end = 3.dp).size(12.dp))
                if (starred) Icon(QMusicIcons.Star, contentDescription = null, tint = fgSoft, modifier = Modifier.padding(end = 3.dp).size(12.dp))
                if (pinned && !m.deleted) Icon(QMusicIcons.Pin, contentDescription = null, tint = fgSoft, modifier = Modifier.padding(end = 3.dp).size(12.dp))
                if (m.edited && !m.deleted) Text(s.edited + "  ", color = fgSoft, fontSize = 11.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
                Text(clock(m.at), color = fgSoft, fontSize = 11.sp)
                if (mine && !m.deleted) {
                    Spacer(Modifier.width(4.dp))
                    // Waiting (no connection): a clock; sent: one grey tick; on their phone: two grey; read: two green.
                    if (!m.failed) MessageTick(
                        when {
                            m.pending -> TickState.WAITING
                            read -> TickState.READ
                            delivered -> TickState.DELIVERED
                            else -> TickState.SENT
                        },
                        fgSoft,
                    )
                }
            }
        }
        }
        // Just held: the reactions over it; touches elsewhere still go through (to pick more).
        if (reactBar && !m.deleted && !m.pending && !m.failed) {
            androidx.compose.ui.window.Popup(
                alignment = if (mine) Alignment.TopEnd else Alignment.TopStart,
                offset = androidx.compose.ui.unit.IntOffset(0, with(androidx.compose.ui.platform.LocalDensity.current) { -52.dp.roundToPx() }),
                properties = androidx.compose.ui.window.PopupProperties(focusable = false),
            ) {
                Row(
                    Modifier.padding(horizontal = 8.dp).then(Modifier.shadow(6.dp, RoundedCornerShape(24.dp))).clip(RoundedCornerShape(24.dp))
                        .background(DarkSurfaceVariant).padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    REACTIONS.forEach { emoji ->
                        val chosen = reactions[myUid] == emoji
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(if (chosen) Ink.copy(alpha = 0.18f) else Color.Transparent)
                                .clickable {
                                    onReact(if (chosen) null else emoji)
                                    onToggleSelect()
                                },
                            contentAlignment = Alignment.Center,
                        ) { Text(emoji, fontSize = 22.sp) }
                    }
                    Box(
                        Modifier.size(34.dp).clip(CircleShape).background(Ink.copy(alpha = 0.10f))
                            .clickable {
                                onToggleSelect()
                                reactPickerOpen = true
                            },
                        contentAlignment = Alignment.Center,
                    ) { Icon(QMusicIcons.Add, contentDescription = s.moreReactions, tint = Ink, modifier = Modifier.size(18.dp)) }
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false; if (showMenu) onMenuClosed() }, containerColor = DarkSurfaceVariant) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                REACTIONS.forEach { emoji ->
                    val chosen = reactions[myUid] == emoji
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (chosen) Ink.copy(alpha = 0.18f) else Color.Transparent)
                            .clickable {
                                menu = false
                                if (showMenu) onMenuClosed()
                                onReact(if (chosen) null else emoji)
                            },
                        contentAlignment = Alignment.Center,
                    ) { Text(emoji, fontSize = 22.sp) }
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Ink.copy(alpha = 0.10f))
                        .clickable {
                            menu = false
                            if (showMenu) onMenuClosed()
                            reactPickerOpen = true
                        },
                    contentAlignment = Alignment.Center,
                ) { Icon(QMusicIcons.Add, contentDescription = s.moreReactions, tint = Ink, modifier = Modifier.size(18.dp)) }
            }
            if (!m.deleted) DropdownMenuItem(text = { Text(s.reply, color = TextPrimary) }, onClick = { menu = false; if (showMenu) onMenuClosed(); onReply() })
            if (onCopy != null && m.text.isNotEmpty() && !m.deleted) DropdownMenuItem(text = { Text(s.copy, color = TextPrimary) }, onClick = { menu = false; if (showMenu) onMenuClosed(); onCopy() })
            if (onForward != null && !m.deleted && m.poll == null && m.event == null && m.game == null) DropdownMenuItem(text = { Text(s.forward, color = TextPrimary) }, onClick = { menu = false; if (showMenu) onMenuClosed(); onForward() })
            if (onTranslate != null && m.text.isNotBlank() && !m.deleted) DropdownMenuItem(text = { Text(s.translate, color = TextPrimary) }, onClick = { menu = false; if (showMenu) onMenuClosed(); onTranslate() })
            if (onSpeak != null && m.text.isNotBlank() && !m.deleted) DropdownMenuItem(text = { Text(s.readAloud, color = TextPrimary) }, onClick = { menu = false; if (showMenu) onMenuClosed(); onSpeak() })
            if (onEdit != null) DropdownMenuItem(text = { Text(s.edit, color = TextPrimary) }, onClick = { menu = false; if (showMenu) onMenuClosed(); onEdit() })
            if (!m.deleted && !m.viewOnce) DropdownMenuItem(text = { Text(if (starred) s.unstar else s.star, color = TextPrimary) }, onClick = { menu = false; if (showMenu) onMenuClosed(); onStar() })
            if (onPin != null) DropdownMenuItem(text = { Text(if (pinned) s.unpinMessage else s.pinMessage, color = TextPrimary) }, onClick = { menu = false; if (showMenu) onMenuClosed(); onPin() })
            if (onInfo != null) DropdownMenuItem(text = { Text(s.info, color = TextPrimary) }, onClick = { menu = false; if (showMenu) onMenuClosed(); onInfo() })
            if (!showMenu) DropdownMenuItem(text = { Text(s.select, color = TextPrimary) }, onClick = { menu = false; onToggleSelect() })
            DropdownMenuItem(text = { Text(s.deleteMessage, color = TextPrimary) }, onClick = { menu = false; if (showMenu) onMenuClosed(); onDelete() })
        }
    }
    if (assisting != null) {
        Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
            Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                ClaudeWorking(
                    assistWork?.detail?.takeIf { it.isNotBlank() } ?: when (assisting) {
                        "looking" -> s.claudeLooking
                        "writing" -> s.claudeWriting
                        else -> s.claudeThinking
                    },
                    by = assistWork?.by ?: CLAUDE_BOT_UID,
                )
                // Its thoughts as they come (the last few lines; a tap shows them all).
                assistWork?.thought?.takeIf { it.isNotBlank() && assisting != "writing" }?.let { ClaudeThoughts(it, assistWork?.by ?: CLAUDE_BOT_UID) }
            }
        }
    }
    // Reactions under the message: each emoji once, with how many put it.
    if (reactions.isNotEmpty()) {
        Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DarkSurfaceVariant)
                    .clickable(onClick = onShowReactions)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val counts = reactions.values.groupingBy { it }.eachCount()
                counts.forEach { (emoji, count) ->
                    Text(emoji, fontSize = 14.sp)
                    if (count > 1) Text(count.toString(), color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(start = 2.dp, end = 4.dp))
                }
            }
        }
    }
}

private fun replyThumbOf(m: ChatMessage): String =
    if (m.deleted || m.viewOnce) ""
    else m.images.firstOrNull()?.thumb?.takeIf { it.isNotEmpty() } ?: m.attachment?.thumb.orEmpty()

private fun systemLineText(m: ChatMessage, mine: Boolean, otherName: String, names: Map<String, String>, s: ChatStrings): String {
    val t = m.text
    val who = when {
        t == "Bir mesajı sabitlediniz" || t == "You pinned a message" -> ""
        t.endsWith(" bir mesajı sabitledi") -> t.removeSuffix(" bir mesajı sabitledi")
        t.endsWith(" pinned a message") -> t.removeSuffix(" pinned a message")
        else -> return t
    }
    if (mine) return s.pinnedYou
    val name = who.ifBlank { names[m.from]?.substringBefore(' ') ?: if (names.isEmpty()) otherName.substringBefore(' ') else "?" }
    return s.pinnedBy(name)
}

/** A message as a quote: its text, or what it shared. */
internal fun quoteText(m: ChatMessage, english: Boolean = ChatMusic.english): String = if (m.deleted) {
    if (english) "This message was deleted" else "Bu mesaj silindi"
} else if (m.locked) {
    "🔒"
} else {
    m.text.ifBlank {
        when {
            m.attachment?.kind == AttachmentKind.VOICE -> "🎤 " + mmss(m.attachment.durationMs)
            m.attachment?.kind == AttachmentKind.VIDEO -> "🎬 Video"
            m.attachment?.kind == AttachmentKind.FILE -> if (m.attachment.name.isNotBlank()) "📄 " + m.attachment.name else "📄"
            m.gif != null -> if (m.gif.sticker) (if (english) "Sticker" else "Çıkartma") else "GIF"
            m.event != null -> "📅 " + m.event.title.ifBlank { if (english) "Event" else "Etkinlik" }
            m.poll != null -> "📊 " + m.poll.question
            m.game != null -> "🎮 " + m.game.title
            m.location != null -> "📍"
            m.contact != null -> "👤 " + m.contact.name.ifBlank { m.contact.phone }
            m.images.isNotEmpty() -> if (m.images.size == 1) "📷" else "📷 ×" + m.images.size
            m.share != null -> (if (m.share.kind == ShareKind.SONG) "🎵 " else "🎬 ") + m.share.title
            else -> ""
        }
    }
}

/** "today 14:32", "yesterday 09:10", "08.11 21:05". */
private fun seenLabel(ms: Long, s: ChatStrings): String = when (daysAgo(ms)) {
    0 -> s.today.lowercase() + " " + clock(ms)
    1 -> s.yesterday.lowercase() + " " + clock(ms)
    else -> local(ms).let { two(it.dayOfMonth) + "." + two(it.monthNumber) + " " + clock(ms) }
}

@Composable
internal fun ShareCard(item: SharedItem, mine: Boolean, s: ChatStrings) {
    val video = item.kind == ShareKind.VIDEO
    if (item.quote.isNotEmpty()) {
        // A line of the lyrics: the words big, the song under them.
        Column(
            Modifier.width(280.dp).clip(RoundedCornerShape(14.dp)).background(if (mine) Color(0xFFEDEDED) else DarkSurface).padding(12.dp),
        ) {
            val fg = if (mine) InkInverse else TextPrimary
            val soft = if (mine) InkInverse.copy(alpha = 0.55f) else TextSecondary
            Text(ChatMusic.words().lyricLine, color = soft, fontSize = 11.sp)
            Spacer(Modifier.height(4.dp))
            Text(
                "“" + item.quote + "”",
                color = fg,
                fontSize = 18.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(6.dp)).background(InkInverse), contentAlignment = Alignment.Center) {
                    if (item.thumbnail != null) AsyncImage(model = item.thumbnail, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    Icon(QMusicIcons.Play, contentDescription = null, tint = Ink, modifier = Modifier.size(12.dp))
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.title, color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOf(item.subtitle, if (item.startMs > 0) secondsLabel(item.startMs) else "").filter { it.isNotBlank() }.joinToString(" · "),
                        color = soft,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        return
    }
    Row(
        modifier = Modifier
            .width(280.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (mine) Color(0xFFEDEDED) else DarkSurface)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(width = if (video) 96.dp else 56.dp, height = 56.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(InkInverse),
            contentAlignment = Alignment.Center,
        ) {
            if (item.thumbnail != null) AsyncImage(model = item.thumbnail, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.size(26.dp).clip(CircleShape).background(InkInverse.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                Icon(QMusicIcons.Play, contentDescription = null, tint = Ink, modifier = Modifier.size(14.dp))
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            val fg = if (mine) InkInverse else TextPrimary
            val soft = if (mine) InkInverse.copy(alpha = 0.55f) else TextSecondary
            Text(if (video) s.video else s.song, color = soft, fontSize = 11.sp)
            Text(item.title, color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.subtitle.isNotBlank()) Text(item.subtitle, color = soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (item.startMs > 0) {
                Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(QMusicIcons.Timer, contentDescription = null, tint = soft, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(3.dp))
                    Text(ChatMusic.words().startsAt(secondsLabel(item.startMs)), color = soft, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ time

private fun local(ms: Long): LocalDateTime = Instant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.currentSystemDefault())

private fun two(n: Int) = n.toString().padStart(2, '0')

internal fun clock(ms: Long): String = local(ms).let { "${two(it.hour)}:${two(it.minute)}" }

private fun daysAgo(ms: Long): Int {
    val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    return (today.toEpochDays() - local(ms).date.toEpochDays()).toInt()
}

private fun dayLabel(ms: Long, s: ChatStrings): String = when (daysAgo(ms)) {
    0 -> s.today
    1 -> s.yesterday
    else -> local(ms).let { "${two(it.dayOfMonth)}.${two(it.monthNumber)}.${it.year}" }
}

/** A view-once photo in its bubble: nothing of it shows; a tap opens it once (for whoever got it). */
@Composable
private fun ViewOnceCard(mine: Boolean, opened: Boolean, s: ChatStrings, onOpen: () -> Unit) {
    val canOpen = !mine && !opened
    Row(
        Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp).widthIn(min = 200.dp).clip(RoundedCornerShape(12.dp))
            .background(if (mine) InkInverse.copy(alpha = 0.07f) else Ink.copy(alpha = 0.07f))
            .clickable(enabled = canOpen, onClick = onOpen).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = if (mine) InkInverse else TextPrimary
        Box(Modifier.size(30.dp).clip(CircleShape).background(if (opened) Color.Transparent else fg.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Text("1", color = fg, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(s.viewOncePhoto, color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                when {
                    opened -> s.viewOnceOpened
                    mine -> s.viewOnce
                    else -> s.viewOnceTap
                },
                color = fg.copy(alpha = 0.6f),
                fontSize = 12.sp,
            )
        }
    }
}

/** Where a message is: not sent yet (no connection), on the server, on their phone, read. */
internal enum class TickState { WAITING, SENT, DELIVERED, READ }

/**
 * A message's state, drawn: a small clock while it waits for a connection, one grey tick once the server has it, two
 * grey ticks once it is on their phone, two green ticks once they read it.
 */
@Composable
internal fun MessageTick(state: TickState, soft: Color) {
    val colour = when (state) {
        TickState.READ -> TickRead
        TickState.DELIVERED -> soft.copy(alpha = 0.85f)
        else -> soft
    }
    androidx.compose.foundation.Canvas(Modifier.size(width = 18.dp, height = 12.dp)) {
        val w = size.width
        val h = size.height
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = h * 0.09f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
        fun tick(dx: Float) {
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(dx + w * 0.04f, h * 0.55f)
                lineTo(dx + w * 0.22f, h * 0.82f)
                lineTo(dx + w * 0.58f, h * 0.18f)
            }
            drawPath(path, colour, style = stroke)
        }
        when (state) {
            TickState.WAITING -> {
                val r = h * 0.42f
                val c = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.5f)
                drawCircle(colour, r, c, style = stroke)
                drawLine(colour, c, androidx.compose.ui.geometry.Offset(c.x, c.y - r * 0.6f), strokeWidth = stroke.width, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(colour, c, androidx.compose.ui.geometry.Offset(c.x + r * 0.45f, c.y), strokeWidth = stroke.width, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
            TickState.SENT -> tick(w * 0.2f)
            else -> {
                tick(0f)
                tick(w * 0.36f)
            }
        }
    }
}

/** The tiny picture of a quoted status. */
@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
@Composable
private fun QuoteThumb(thumb: String) {
    val bytes = remember(thumb) { runCatching { kotlin.io.encoding.Base64.decode(thumb) }.getOrNull() } ?: return
    AsyncImage(
        model = bytes,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp).size(40.dp).clip(RoundedCornerShape(6.dp)),
    )
}

/** "15.11.2026 14:03": a line's time in an exported conversation. */
internal fun exportTime(ms: Long): String = local(ms).let { "${two(it.dayOfMonth)}.${two(it.monthNumber)}.${it.year} ${two(it.hour)}:${two(it.minute)}" }

internal fun listTime(ms: Long, s: ChatStrings): String = when (daysAgo(ms)) {
    0 -> clock(ms)
    1 -> s.yesterday
    else -> local(ms).let { "${two(it.dayOfMonth)}.${two(it.monthNumber)}" }
}

/** Claude's thoughts while it works: soft, in italics, the last lines; a tap opens them all. */
@Composable
private fun ClaudeThoughts(thought: String, by: String = CLAUDE_BOT_UID) {
    var open by remember { mutableStateOf(false) }
    val accent = aiBotColor(by)
    Row(
        Modifier.padding(horizontal = 12.dp, vertical = 2.dp).widthIn(max = 300.dp).clip(RoundedCornerShape(12.dp))
            .background(DarkSurfaceVariant).clickable { open = !open }
            .animateContentSize(),
    ) {
        // A quiet line in its colour on the left, like a quote.
        val tones = aiBotTones(by)
        Column(
            Modifier
                .drawBehind { drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(tones), size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height)) }
                .padding(start = 13.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShimmerText(if (ChatMusic.english) "Thinking" else "Düşünüyor", base = accent, highlight = TextPrimary, fontSize = 11.sp, weight = FontWeight.SemiBold)
                Spacer(Modifier.width(4.dp))
                Icon(QMusicIcons.ChevronDown, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(14.dp).graphicsLayer { rotationZ = if (open) 180f else 0f })
            }
            Spacer(Modifier.height(3.dp))
            Text(
                if (open) thought.trim() else thought.trim().takeLast(260),
                color = TextSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                maxLines = if (open) 40 else 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Reporting a person or a group: why, and whether to block them (or leave it) as well. */
@Composable
private fun ReportDialog(name: String, group: Boolean, s: ChatStrings, onDismiss: () -> Unit, onReport: (String, Boolean) -> Unit) {
    var reason by remember { mutableStateOf<String?>(null) }
    var alsoBlock by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurfaceVariant,
        title = { Text(s.reportTitle(name), color = TextPrimary) },
        text = {
            Column {
                Text(s.reportNote, color = TextSecondary, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                s.reportReasons.forEach { (code, label) ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { reason = code }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(selected = reason == code, onClick = { reason = code })
                        Text(label, color = TextPrimary, fontSize = 15.sp)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { alsoBlock = !alsoBlock }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.Checkbox(checked = alsoBlock, onCheckedChange = { alsoBlock = it })
                    Text(if (group) s.reportAlsoLeave else s.reportAlsoBlock, color = TextPrimary, fontSize = 15.sp)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = reason != null, onClick = { reason?.let { onReport(it, alsoBlock) } }) {
                Text(s.report, color = if (reason != null) Color(0xFFE57373) else TextMuted)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel, color = TextSecondary) } },
    )
}

private fun fromClaudeId(uid: String) = isAiBot(uid)

/** "today 20:00", "tomorrow 09:00", or the date and the time. */
private fun whenLabel(at: Long, s: ChatStrings): String {
    val day = (local(at).date.toEpochDays() - Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.toEpochDays()).toInt()
    val d = when (day) {
        0 -> if (s.english) "today" else "bugün"
        1 -> if (s.english) "tomorrow" else "yarın"
        else -> local(at).let { "${two(it.dayOfMonth)}.${two(it.monthNumber)}" }
    }
    return "$d ${clock(at)}"
}

/** When a scheduled message goes: an hour from now, tonight, tomorrow morning, or a day and time picked. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleDialog(s: ChatStrings, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val zone = TimeZone.currentSystemDefault()
    val now = remember { Clock.System.now() }
    val today = remember { now.toLocalDateTime(zone).date }
    fun at(dayOffset: Int, hour: Int, minute: Int): Long {
        val date = kotlinx.datetime.LocalDate.fromEpochDays(today.toEpochDays() + dayOffset)
        return kotlinx.datetime.LocalDateTime(date.year, date.monthNumber, date.dayOfMonth, hour, minute).toInstant(zone).toEpochMilliseconds()
    }
    var custom by remember { mutableStateOf(false) }
    var day by remember { mutableStateOf(0) }
    val time = androidx.compose.material3.rememberTimePickerState(initialHour = (now.toLocalDateTime(zone).hour + 1) % 24, initialMinute = 0, is24Hour = true)
    var problem by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurfaceVariant,
        title = { Text(s.schedule, color = TextPrimary) },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                Text(s.scheduleNote, color = TextSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                if (!custom) {
                    val nowMs = now.toEpochMilliseconds()
                    val choices = buildList {
                        add(s.inAnHour to nowMs + 3600_000L)
                        if (at(0, 20, 0) > nowMs + 15 * 60_000L) add(s.tonight to at(0, 20, 0))
                        add(s.tomorrowMorning to at(1, 9, 0))
                    }
                    choices.forEach { (label, whenMs) ->
                        Text(
                            label,
                            color = TextPrimary,
                            fontSize = 16.sp,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(whenMs) }.padding(vertical = 12.dp, horizontal = 4.dp),
                        )
                    }
                    Text(
                        s.pickTime,
                        color = Ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { custom = true }.padding(vertical = 12.dp, horizontal = 4.dp),
                    )
                } else {
                    Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (0..6).forEach { d ->
                            val date = kotlinx.datetime.LocalDate.fromEpochDays(today.toEpochDays() + d)
                            val label = when (d) {
                                0 -> if (s.english) "Today" else "Bugün"
                                1 -> if (s.english) "Tomorrow" else "Yarın"
                                else -> "${two(date.dayOfMonth)}.${two(date.monthNumber)}"
                            }
                            Text(
                                label,
                                color = if (day == d) InkInverse else TextPrimary,
                                fontSize = 14.sp,
                                modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(if (day == d) Ink else Ink.copy(alpha = 0.08f))
                                    .clickable { day = d; problem = false }.padding(horizontal = 12.dp, vertical = 7.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    androidx.compose.material3.TimeInput(state = time)
                    if (problem) Text(s.pastTime, color = Color(0xFFE57373), fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            if (custom) {
                TextButton(onClick = {
                    val whenMs = at(day, time.hour, time.minute)
                    if (whenMs <= Clock.System.now().toEpochMilliseconds() + 30_000L) problem = true else onPick(whenMs)
                }) { Text(s.scheduleSend, color = Ink) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel, color = TextSecondary) } },
    )
}

/** Content shared from another app into Nuvelo: preview, editable text/caption, and searchable target picker. */
@Composable
private fun IncomingShareDialog(controller: ChatController, s: ChatStrings) {
    val incoming by IncomingChatShare.pending.collectAsState()
    val share = incoming ?: return
    val threads by controller.threads.collectAsState()
    val forwardTargets by controller.forwardTargets.collectAsState()
    val friends by controller.friends.collectAsState()
    var resolving by remember(share) { mutableStateOf(share.uris.isNotEmpty()) }
    var resolvedImages by remember(share) { mutableStateOf<List<PickedImage>>(emptyList()) }
    var resolvedFiles by remember(share) { mutableStateOf<List<PickedFile>>(emptyList()) }
    var caption by remember(share) { mutableStateOf(share.text.orEmpty()) }
    var query by remember(share) { mutableStateOf("") }
    var picked by remember(share) { mutableStateOf<Set<String>>(emptySet()) }
    var preselected by remember(share) { mutableStateOf(false) }

    LaunchedEffect(share) {
        if (share.uris.isEmpty()) {
            resolving = false
            return@LaunchedEffect
        }
        val resolver = IncomingChatShare.resolveUris
        if (resolver == null) {
            resolving = false
            return@LaunchedEffect
        }
        resolving = true
        resolver(share.uris, share.mimeType) { imgs, files ->
            resolvedImages = imgs
            resolvedFiles = files
            resolving = false
        }
    }

    val directTarget = remember(share.targetChatId, threads, forwardTargets) {
        val chatId = share.targetChatId ?: return@remember null
        threads?.firstOrNull { it.id == chatId }?.other
            ?: controller.userForChatId(chatId)
            ?: forwardTargets.firstOrNull { controller.chatIdWith(it) == chatId }
    }

    LaunchedEffect(share, directTarget) {
        if (!preselected && directTarget != null) {
            picked = setOf(directTarget.uid)
            preselected = true
        }
    }

    val candidates = remember(directTarget, forwardTargets, friends) {
        (listOfNotNull(directTarget) + forwardTargets + friends.filter { !isAiBot(it.uid) })
            .distinctBy { it.uid }
    }
    val shown = remember(candidates, query) {
        val q = query.trim()
        if (q.isEmpty()) candidates
        else candidates.filter { it.name.contains(q, ignoreCase = true) || it.username.contains(q, ignoreCase = true) }
    }
    val hasPayload = resolvedImages.isNotEmpty() || resolvedFiles.isNotEmpty() || caption.isNotBlank()
    val canSend = !resolving && picked.isNotEmpty() && hasPayload

    AlertDialog(
        onDismissRequest = { IncomingChatShare.consume() },
        containerColor = DarkSurfaceVariant,
        title = { Text(s.shareTo, color = TextPrimary) },
        text = {
            Column {
                if (resolving) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(DarkSurface).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(color = Ink, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(s.preparingShare, color = TextSecondary, fontSize = 14.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                } else {
                    if (resolvedImages.isNotEmpty()) {
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(DarkSurface).padding(10.dp)) {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                resolvedImages.take(6).forEach { img ->
                                    AsyncImage(
                                        model = img.jpeg,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)),
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "${resolvedImages.size} ${if (resolvedImages.size == 1) s.photo else s.photos}",
                                color = TextSecondary,
                                fontSize = 12.sp,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    if (resolvedFiles.isNotEmpty()) {
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(DarkSurface).padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            resolvedFiles.take(4).forEach { f ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        if (f.kind == AttachmentKind.VIDEO) QMusicIcons.VideoPlay else QMusicIcons.File,
                                        contentDescription = null,
                                        tint = Ink,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        f.name.ifBlank { if (f.kind == AttachmentKind.VIDEO) s.video else s.fileAttach },
                                        color = TextPrimary,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            if (resolvedFiles.size > 4) {
                                Text("+${resolvedFiles.size - 4}", color = TextSecondary, fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    if (share.uris.isNotEmpty() && resolvedImages.isEmpty() && resolvedFiles.isEmpty() && caption.isBlank()) {
                        Text(s.shareEmpty, color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
                    }
                }

                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(DarkSurface).padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    val hint = if (resolvedImages.isNotEmpty() || resolvedFiles.isNotEmpty()) s.addCaption else s.messageHint
                    if (caption.isEmpty()) Text(hint, color = TextMuted, fontSize = 15.sp)
                    BasicTextField(
                        value = caption,
                        onValueChange = { caption = it.take(ChatController.MAX_LENGTH) },
                        maxLines = 4,
                        textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp),
                        cursorBrush = SolidColor(Ink),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Field(query, { query = it }, s.search, capitalize = false)
                Spacer(Modifier.height(8.dp))
                if (shown.isEmpty()) {
                    Text(s.noResults, color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp))
                } else {
                    LazyColumn(Modifier.heightIn(max = 260.dp)) {
                        items(shown, key = { it.uid }) { user ->
                            val on = user.uid in picked
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                    .clickable { picked = if (on) picked - user.uid else picked + user.uid }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ChatAvatar(user, 38.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(user.name, color = TextPrimary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (!user.isGroup && user.username.isNotEmpty()) {
                                        Text("@" + user.username, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                Box(
                                    Modifier.size(22.dp).clip(CircleShape).background(if (on) Ink else DarkSurface).border(1.dp, BorderSubtle, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (on) Icon(QMusicIcons.Check, contentDescription = null, tint = InkInverse, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSend,
                onClick = {
                    val chosen = candidates.filter { it.uid in picked }
                    val body = caption.trim()
                    chosen.forEach { target ->
                        var captionSent = false
                        if (resolvedImages.isNotEmpty()) {
                            resolvedImages.chunked(ChatController.MAX_PHOTOS).forEach { batch ->
                                controller.sendImages(target, batch, if (!captionSent) body else "")
                                captionSent = true
                            }
                        }
                        if (resolvedFiles.isNotEmpty()) {
                            resolvedFiles.forEach { file ->
                                controller.sendFile(target, file, if (!captionSent) body else "")
                                captionSent = true
                            }
                        }
                        if (!captionSent && body.isNotEmpty()) {
                            controller.send(target, body)
                        }
                    }
                    IncomingChatShare.consume()
                    if (chosen.size == 1) controller.openConversation(chosen.first())
                },
            ) {
                Text(s.send + if (picked.isNotEmpty()) " (${picked.size})" else "", color = if (canSend) Ink else TextMuted)
            }
        },
        dismissButton = {
            TextButton(onClick = { IncomingChatShare.consume() }) {
                Text(s.cancel, color = TextSecondary)
            }
        },
    )
}
