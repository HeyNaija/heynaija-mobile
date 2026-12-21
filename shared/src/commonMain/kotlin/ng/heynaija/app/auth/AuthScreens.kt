package ng.heynaija.app.auth

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import ng.heynaija.app.LocalApp
import ng.heynaija.app.api.AuthStep
import ng.heynaija.app.api.IdToken
import ng.heynaija.app.api.Servers
import ng.heynaija.app.api.SignupExtras
import ng.heynaija.app.nav.Route
import ng.heynaija.app.platform.SignInResult
import ng.heynaija.app.platform.rememberAgeSignals
import ng.heynaija.app.platform.rememberAppleSignIn
import ng.heynaija.app.platform.rememberGoogleSignIn
import ng.heynaija.app.reasonOf
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.Radii
import ng.heynaija.app.ui.Field
import ng.heynaija.app.ui.GoogleG
import ng.heynaija.app.ui.Icons
import ng.heynaija.app.ui.PrimaryButton
import ng.heynaija.app.ui.SecondaryButton
import ng.heynaija.app.ui.TopBar
import ng.heynaija.app.theme.Motion
import ng.heynaija.app.platform.rememberReducedMotion

private const val CONNECTION = "Something went wrong. Check your connection and try again."

/** A form screen: the close button, a heading, a line under it (none while it waits for the server), and the fields. */
@Composable
private fun FormPage(title: String, lead: String?, onClose: (() -> Unit)?, content: @Composable () -> Unit) {
    val colors = HeyNaija.colors
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(null, onBack = onClose, backIcon = Icons.Close)
        Column(
            Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineMedium, color = colors.ink)
            if (lead != null) Text(lead, style = MaterialTheme.typography.bodyLarge, color = colors.muted)
            content()
        }
    }
}

/**
 * A form's pages, one after another inside the sign-in sheet: a page further on
 * ([forward]) slides in from the end, and going back slides the other way. Reduce
 * Motion fades between them.
 */
@Composable
private fun <T> Steps(page: T, forward: (from: T, to: T) -> Boolean, content: @Composable (T) -> Unit) {
    val reduced = rememberReducedMotion()
    AnimatedContent(
        page,
        transitionSpec = {
            if (reduced) {
                fadeIn(tween(Motion.STEP_MS)) togetherWith fadeOut(tween(Motion.STEP_MS))
            } else {
                val way = if (forward(initialState, targetState)) 1 else -1
                (slideInHorizontally(tween(Motion.STEP_MS, easing = Motion.Move)) { way * it / 3 } + fadeIn(tween(Motion.STEP_MS))) togetherWith
                    (slideOutHorizontally(tween(Motion.STEP_MS, easing = Motion.Move)) { -way * it / 3 } + fadeOut(tween(Motion.STEP_MS / 2)))
            }
        },
        label = "form page",
    ) { content(it) }
}

@Composable
private fun FormError(message: String?) {
    if (message != null) Text(message, style = MaterialTheme.typography.bodyMedium, color = HeyNaija.colors.danger)
}

private fun AuthStep.Refused.first(): String = messages[""] ?: messages.values.firstOrNull() ?: CONNECTION

/**
 * A sign-in the phone has of its own, besides the emailed code: Google's on
 * Android, Apple's on iOS (ADR 0026 in the web repository). [name] is how the
 * screens speak of it; [note] says what it gives HeyNaija; [joinButton] is the
 * words on its button when joining.
 */
private class Provider(
    val name: String,
    val note: String,
    val joinButton: String,
    val signIn: suspend () -> SignInResult,
    val button: @Composable (onClick: () -> Unit, joining: Boolean, enabled: Boolean, busy: Boolean) -> Unit,
)

/** The providers this phone and server offer, in the order their buttons show. */
@Composable
private fun rememberProviders(): List<Provider> {
    val apple = rememberAppleSignIn()
    val google = rememberGoogleSignIn()
    val server = Servers.current
    return remember(apple, google, server) {
        listOfNotNull(
            apple?.let {
                Provider(
                    "Apple",
                    "Apple gives HeyNaija your email address, or one that forwards to it if you hide yours, and nothing else.",
                    // Apple's own button, as ASAuthorizationAppleIDButtonTypeSignUp words it.
                    "Sign up with Apple",
                    it::signIn,
                ) { onClick, joining, enabled, busy -> it.Button(onClick, joining, enabled && !busy, Modifier.fillMaxWidth().height(44.dp)) }
            },
            if (google != null && google.offeredOn(server)) {
                Provider("Google", "Google gives HeyNaija your email address, and nothing else.", "Continue with Google", { google.signIn(server) }) { onClick, _, enabled, busy ->
                    GoogleButton(onClick, enabled, busy)
                }
            } else {
                null
            },
        )
    }
}

/**
 * Signing in with a code emailed to the member (no passwords: docs/adr/0003 in
 * the web repository), or with Google or Apple where the app offers them. Either
 * for an address that already has an account confirms an emailed code first, and
 * is then connected to it (infra/kratos/policy in the web repository).
 */
@Composable
fun SignInScreen() {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val providers = rememberProviders()
    val ageSignals = rememberAgeSignals()
    var email by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var flow by rememberSaveable { mutableStateOf<String?>(null) }
    var sent by rememberSaveable { mutableStateOf(false) }
    // The provider ("Google", "Apple") being connected to the account the code confirms.
    var linking by rememberSaveable { mutableStateOf<String?>(null) }
    // Its sign-in, whose Apple code goes to the server once the account is signed in.
    var linked by remember { mutableStateOf<IdToken?>(null) }
    var busy by remember { mutableStateOf(false) }
    // Which provider's button is waiting: its sheet can be up for a while.
    var providerBusy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var agreed by rememberSaveable { mutableStateOf(false) }

    fun run(block: suspend () -> Unit) {
        busy = true
        error = null
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = CONNECTION
            } finally {
                busy = false
            }
        }
    }

    fun send() = run {
        app.ageRefusal(ageSignals)?.let { error = it; return@run }
        val id = app.kratos.startLogin()
        flow = id
        linking = null
        linked = null
        when (val step = app.kratos.sendLoginCode(id, email.trim())) {
            AuthStep.Sent -> sent = true
            is AuthStep.Refused -> error = step.messages["identifier"] ?: step.first()
            AuthStep.Expired -> error = "That took too long. Try again."
            is AuthStep.Done -> app.signedIn(step.token)
            is AuthStep.ConfirmEmail, is AuthStep.NoAccount -> error = CONNECTION
        }
    }

    fun withProvider(provider: Provider) = run {
        app.ageRefusal(ageSignals)?.let { error = it; return@run }
        providerBusy = provider.name
        val result = try {
            provider.signIn()
        } finally {
            providerBusy = null
        }
        val token = when (result) {
            is SignInResult.Signed -> result.token
            is SignInResult.Failed -> { error = result.reason; return@run }
            SignInResult.Cancelled -> return@run
        }
        val id = app.kratos.startLogin()
        when (val step = app.kratos.loginWith(id, token)) {
            is AuthStep.Done -> app.signedIn(step.token, via = token)
            is AuthStep.ConfirmEmail -> {
                flow = step.flow
                email = step.email
                linking = provider.name
                linked = token
                when (val sending = app.kratos.sendLoginCode(step.flow, step.email)) {
                    AuthStep.Sent -> { sent = true; code = "" }
                    is AuthStep.Refused -> error = sending.first()
                    else -> error = CONNECTION
                }
            }
            is AuthStep.NoAccount -> error =
                // Hide My Email gives an address of Apple's, which no account that joined by email has.
                if (step.email?.endsWith("@privaterelay.appleid.com") == true) {
                    "Apple hid your email, so it matches no HeyNaija account. To connect Apple, stop using Apple with HeyNaija in your iPhone’s Settings, then continue with Apple and share your email. Or sign in with your email."
                } else {
                    "No one has joined HeyNaija with ${step.email ?: "that ${provider.name} account"} yet. To make an account, choose Join HeyNaija, then ${provider.joinButton}."
                }
            is AuthStep.Refused -> error = step.first()
            AuthStep.Expired -> error = "That took too long. Try again."
            AuthStep.Sent -> error = CONNECTION
        }
    }

    fun finish() {
        val id = flow ?: return
        run {
            when (val step = app.kratos.finishLogin(id, email.trim(), code.trim())) {
                is AuthStep.Done -> app.signedIn(step.token, via = linked)
                is AuthStep.Refused -> error = step.messages["code"] ?: step.first()
                AuthStep.Expired -> {
                    sent = false
                    code = ""
                    error = linking?.let { "That code has expired. Continue with $it again for a new one." } ?: "That code has expired. Send yourself a new one."
                }
                AuthStep.Sent -> error = "That code is not right. Check the email and try again."
                is AuthStep.ConfirmEmail, is AuthStep.NoAccount -> error = CONNECTION
            }
        }
    }

    // The code's page slides in after the email's, inside the sheet.
    Steps(sent, forward = { _, to -> to }) { codeSent ->
        if (!codeSent) {
            FormPage("Sign in", "We will email you a code. No password needed.", onClose = { app.navigator.pop() }) {
                Field(email, { email = it }, "Email", placeholder = "you@example.com", keyboardType = KeyboardType.Email, onDone = { if (email.contains('@') && agreed) send() })
                TermsAgreement(agreed) { agreed = it }
                FormError(error)
                PrimaryButton("Email me a code", ::send, Modifier.fillMaxWidth(), enabled = email.contains('@') && agreed && !busy, busy = busy && providerBusy == null)
                if (providers.isNotEmpty()) Or()
                for (provider in providers) provider.button({ withProvider(provider) }, false, agreed && !busy, providerBusy == provider.name)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("New here? ", style = MaterialTheme.typography.bodyMedium, color = HeyNaija.colors.muted)
                    Text(
                        "Join HeyNaija",
                        Modifier.clickable { app.navigator.replace(Route.SignUp()) },
                        style = MaterialTheme.typography.labelLarge,
                        color = HeyNaija.colors.accentStrong,
                    )
                }
                ServerNote()
            }
        } else {
            FormPage(
                "Check your email",
                linking?.let { "$it confirmed ${email.trim()}, which already has a HeyNaija account. Enter the code we emailed there to sign in; $it is connected to the account after that." }
                    ?: "We sent a code to ${email.trim()}. It works for 15 minutes.",
                onClose = { app.navigator.pop() },
            ) {
                Field(code, { code = it.filter(Char::isDigit).take(6) }, "Code", placeholder = "6 digits", keyboardType = KeyboardType.NumberPassword, onDone = { if (code.length == 6) finish() })
                FormError(error)
                PrimaryButton("Sign in", ::finish, Modifier.fillMaxWidth(), enabled = code.length == 6, busy = busy)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Send a new code", { code = ""; providers.firstOrNull { it.name == linking }?.let(::withProvider) ?: send() })
                    SecondaryButton(if (linking != null) "Start again" else "Use another email", { sent = false; linking = null; linked = null; code = ""; error = null })
                }
            }
        }
    }
}

/** "or", between two ways to do the same thing. */
@Composable
private fun Or() {
    val colors = HeyNaija.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f), color = colors.line)
        Text("or", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.labelMedium, color = colors.muted)
        HorizontalDivider(Modifier.weight(1f), color = colors.line)
    }
}

/** Google's button, as its sign-in branding asks: the "G" in its colours and "Continue with Google". */
@Composable
private fun GoogleButton(onClick: () -> Unit, enabled: Boolean = true, busy: Boolean = false) {
    val colors = HeyNaija.colors
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
        enabled = enabled,
        shape = Radii.control,
        border = BorderStroke(1.dp, colors.lineStrong),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = colors.surface, contentColor = colors.ink),
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = colors.muted)
        } else {
            Image(GoogleG, null, Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text("Continue with Google", style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * The terms, agreed to before signing in or joining: every button that signs in
 * or joins waits for the tick. App Store guideline 1.2 asks for an agreement (EULA)
 * shown before registering or logging in. The terms are that agreement, and they and
 * the rules say abuse is not tolerated.
 *
 * A tap on a page's name opens it, and a tap anywhere else ticks the box. The taps
 * are found here, not with link annotations: Compose stretches a link's tap area to
 * 48 dp, so "Privacy policy" on the second line took taps meant for the first.
 */
@Composable
private fun TermsAgreement(agreed: Boolean, onChange: (Boolean) -> Unit) {
    val app = LocalApp.current
    val colors = HeyNaija.colors
    val toggle by rememberUpdatedState { onChange(!agreed) }
    val text = remember(colors) {
        buildAnnotatedString {
            fun page(name: String, path: String) {
                pushStringAnnotation(PAGE, path)
                withStyle(SpanStyle(color = colors.accentStrong, fontWeight = FontWeight.SemiBold)) { append(name) }
                pop()
            }
            append("I agree to the ")
            page("Terms of use", "/terms")
            append(", the ")
            page("Rules", "/rules")
            append(" and the ")
            page("Privacy policy", "/privacy")
            append(".")
        }
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(agreed, role = Role.Checkbox, onValueChange = onChange)
            .semantics {
                customActions = listOf("Terms of use" to "/terms", "Rules" to "/rules", "Privacy policy" to "/privacy").map { (name, path) ->
                    CustomAccessibilityAction("Open the ${name.lowercase()}") { app.openLink(path); true }
                }
            },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Checkbox(agreed, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = colors.accent, checkmarkColor = colors.accentInk))
        Text(
            text,
            Modifier.padding(top = 2.dp).pointerInput(text) {
                detectTapGestures { at -> layout?.let { pageAt(it, text, at) }?.let(app::openLink) ?: toggle() }
            },
            style = MaterialTheme.typography.bodyLarge,
            color = colors.ink,
            onTextLayout = { layout = it },
        )
    }
}

private const val PAGE = "page"

/** The page whose name is under [at], if any: the character there has to be part of the name. */
private fun pageAt(layout: TextLayoutResult, text: AnnotatedString, at: Offset): String? {
    val near = layout.getOffsetForPosition(at)
    val char = listOf(near, near - 1).firstOrNull { it in text.indices && layout.getBoundingBox(it).contains(at) } ?: return null
    return text.getStringAnnotations(PAGE, char, char + 1).firstOrNull()?.item
}

/** Which server a debug build is pointed at, so a tester is never confused about where they are signing in. */
@Composable
private fun ServerNote() {
    val app = LocalApp.current
    if (!app.platform.debug) return
    Text(
        "Server: ${Servers.current.label}. Tap here to change in Settings.",
        Modifier.clickable { app.navigator.push(Route.Settings) },
        style = MaterialTheme.typography.labelSmall,
        color = HeyNaija.colors.accentStrong,
    )
}

/**
 * The Join screen's pages. [Start] has the invite code, while joining needs one,
 * and the "I am 18 or older" box, unless the server asks for a date of birth
 * instead ([Age]). [Code] and [Link] come after [Account].
 */
internal enum class JoinStep { Start, Age, Account, Code, Link }

/**
 * The pages before the emailed code, in order, as the server's `GET /v1/signup/age`
 * decides them. With no invite to ask for and a date of birth asked instead of the
 * box, [JoinStep.Start] would have nothing on it, so joining opens on [JoinStep.Age].
 */
internal fun joinSteps(needsInvite: Boolean, asksBirthDate: Boolean): List<JoinStep> = buildList {
    if (needsInvite || !asksBirthDate) add(JoinStep.Start)
    if (asksBirthDate) add(JoinStep.Age)
    add(JoinStep.Account)
}

/**
 * Joining, in the web's order (/join, then /signup): the invite while joining
 * needs one, the age, then the handle and either an email (and the code sent to
 * it) or Google or Apple, which give the email. The invite and age go with the
 * signup as its transient payload, and the API decides again when the account is
 * made (ADR 0022 in the web repository). Either for an address that already has
 * an account signs in to it instead, after an emailed code, and spends no invite.
 */
@Composable
fun SignUpScreen(initialInvite: String = "") {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val providers = rememberProviders()
    val ageSignals = rememberAgeSignals()
    // The page, once the person has moved on from the first; null is the first, whichever the server makes it.
    var step by rememberSaveable { mutableStateOf<JoinStep?>(null) }
    // An invite link (/join?code=…) fills in its code. While joining needs no invite, it goes along unseen.
    var invite by rememberSaveable { mutableStateOf(initialInvite) }
    var birth by rememberSaveable(stateSaver = BirthDate.Saver) { mutableStateOf(BirthDate()) }
    var confirmed by rememberSaveable { mutableStateOf(false) }
    // Whether this server asks for a date of birth or the "I am 18 or older" box, and for an
    // invite code; null until it says. Nothing that depends on them shows before then, so the
    // code field never appears only to go.
    var asksBirthDate by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var needsInvite by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var adult by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var handle by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var flow by rememberSaveable { mutableStateOf<String?>(null) }
    // The provider being connected to an account that already has its address, and its sign-in.
    var linking by rememberSaveable { mutableStateOf("") }
    var linked by remember { mutableStateOf<IdToken?>(null) }
    var busy by remember { mutableStateOf(false) }
    var providerBusy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var fieldErrors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var agreed by rememberSaveable { mutableStateOf(false) }
    val extras = {
        if (asksBirthDate == true) SignupExtras(invite.trim(), birthDate = birth.iso()) else SignupExtras(invite.trim(), adultDeclared = true)
    }
    LaunchedEffect(Unit) {
        if (asksBirthDate == null || needsInvite == null) {
            val answer = try {
                app.api.signupAge()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            // Unreachable: a date and an invite, as servers asked before either was a choice.
            asksBirthDate = answer?.asksBirthDate ?: true
            needsInvite = answer?.needsInvite ?: true
        }
    }
    val steps = needsInvite?.let { invites -> asksBirthDate?.let { dates -> joinSteps(invites, dates) } }
    val first = steps?.first() ?: JoinStep.Start
    val page = step ?: first

    fun run(block: suspend () -> Unit) {
        busy = true
        error = null
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = reasonOf(e) ?: CONNECTION
            } finally {
                busy = false
            }
        }
    }

    fun sendCode() = run {
        fieldErrors = emptyMap()
        val id = app.kratos.startSignup()
        flow = id
        when (val answer = app.kratos.sendSignupCode(id, email.trim(), handle.trim().lowercase(), extras())) {
            AuthStep.Sent -> { step = JoinStep.Code; code = "" }
            is AuthStep.Refused -> {
                fieldErrors = answer.messages
                error = answer.messages[""] ?: answer.messages.filterKeys { it !in setOf("traits.email", "traits.handle") }.values.firstOrNull()
            }
            AuthStep.Expired -> error = "That took too long. Try again."
            is AuthStep.Done -> app.signedIn(answer.token)
            is AuthStep.ConfirmEmail, is AuthStep.NoAccount -> error = CONNECTION
        }
    }

    fun joinWith(provider: Provider) = run {
        fieldErrors = emptyMap()
        providerBusy = provider.name
        val result = try {
            provider.signIn()
        } finally {
            providerBusy = null
        }
        val token = when (result) {
            is SignInResult.Signed -> result.token
            is SignInResult.Failed -> { error = result.reason; return@run }
            SignInResult.Cancelled -> return@run
        }
        val id = app.kratos.startSignup()
        when (val answer = app.kratos.signupWith(id, token, handle.trim().lowercase(), extras())) {
            is AuthStep.Done -> app.signedIn(answer.token, via = token)
            is AuthStep.ConfirmEmail -> {
                flow = answer.flow
                email = answer.email
                linking = provider.name
                linked = token
                when (val sending = app.kratos.sendLoginCode(answer.flow, answer.email)) {
                    AuthStep.Sent -> { step = JoinStep.Link; code = "" }
                    is AuthStep.Refused -> error = sending.first()
                    else -> error = CONNECTION
                }
            }
            is AuthStep.Refused -> {
                fieldErrors = answer.messages
                error = answer.messages[""] ?: answer.messages.filterKeys { it != "traits.handle" }.values.firstOrNull()
            }
            AuthStep.Expired -> error = "That took too long. Try again."
            AuthStep.Sent, is AuthStep.NoAccount -> error = CONNECTION
        }
    }

    val close = { app.navigator.pop(); Unit }
    fun next(from: JoinStep) {
        val list = steps ?: return
        step = list[list.indexOf(from) + 1]
        error = null
    }
    fun back(from: JoinStep) {
        val before = steps?.let { it.getOrNull(it.indexOf(from) - 1) }
        if (before == null) close() else { step = before; error = null }
    }
    // Each page slides in after the last, inside the sheet, and back the other way.
    Steps(page, forward = { from, to -> to.ordinal > from.ordinal }) { shown ->
        when (shown) {
            JoinStep.Start -> FormPage(
                "Join HeyNaija",
                when (needsInvite) {
                    true -> "HeyNaija is open by invite while it grows. Enter the code someone sent you."
                    false -> "Confirm your age, then make your account."
                    null -> null
                },
                close,
            ) {
                if (needsInvite == true) Field(invite, { invite = it.uppercase() }, "Invite code", placeholder = "HN-XXXX-XXXX-XXXX", onDone = { })
                // As /join on the web: the box, unless the server asks for a date of birth (the next step then).
                if (asksBirthDate == false) AdultBox(adult) { adult = it }
                FormError(error)
                PrimaryButton("Continue", {
                    run {
                        // Where the law asks, the app store confirms the age before anything else.
                        app.ageRefusal(ageSignals)?.let { error = it; return@run }
                        if (needsInvite == true && !app.api.inviteUsable(invite.trim())) {
                            error = "That invite code is not valid. Check it, or ask whoever invited you for a new one."
                        } else {
                            next(JoinStep.Start)
                        }
                    }
                }, Modifier.fillMaxWidth(), enabled = (needsInvite == false || invite.isNotBlank()) && (asksBirthDate == true || adult), busy = busy || steps == null)
                AlreadyAMember()
            }
            JoinStep.Age -> FormPage("Your date of birth", "HeyNaija is for people aged 18 or older.", { back(JoinStep.Age) }) {
                BirthDateFields(birth, { birth = it }, confirmed, { confirmed = it })
                FormError(error)
                PrimaryButton("Continue", {
                    val date = birth.iso() ?: return@PrimaryButton
                    run {
                        // When this is the first page, the app store's check comes here. After the first
                        // page it has passed already, and this answers at once.
                        app.ageRefusal(ageSignals)?.let { error = it; return@run }
                        val (outcome, joinAge) = app.api.checkAge(date)
                        when (outcome) {
                            "allowed" -> next(JoinStep.Age)
                            "too_young" -> error = "Sorry, you cannot join HeyNaija yet: it is open to people aged $joinAge and over."
                            else -> error = "That is not a real date. Check the day, month and year."
                        }
                    }
                }, Modifier.fillMaxWidth(), enabled = birth.iso() != null && confirmed, busy = busy)
                if (first == JoinStep.Age) AlreadyAMember()
            }
            JoinStep.Account -> FormPage(
                "Make your account",
                if (providers.isNotEmpty()) "Choose your handle, then join with your email or with ${providers.joinToString(" or ") { it.name }}. No password needed."
                else "We will email you a code to finish. No password needed.",
                { back(JoinStep.Account) },
            ) {
                Field(
                    handle,
                    { handle = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '_' }.take(20) },
                    "Handle",
                    placeholder = "3 to 20 letters, numbers or _",
                    error = fieldErrors["traits.handle"],
                )
                Text("People find you by @${handle.ifEmpty { "handle" }}. You can change it later on the web.", style = MaterialTheme.typography.labelSmall, color = HeyNaija.colors.muted)
                Field(email, { email = it }, "Email", placeholder = "you@example.com", keyboardType = KeyboardType.Email, error = fieldErrors["traits.email"])
                TermsAgreement(agreed) { agreed = it }
                FormError(error)
                PrimaryButton("Email me a code", ::sendCode, Modifier.fillMaxWidth(), enabled = email.contains('@') && handle.length >= 3 && agreed && !busy, busy = busy && providerBusy == null)
                if (providers.isNotEmpty()) Or()
                for (provider in providers) {
                    provider.button({ joinWith(provider) }, true, handle.length >= 3 && agreed && !busy, providerBusy == provider.name)
                    Text(provider.note, style = MaterialTheme.typography.labelSmall, color = HeyNaija.colors.muted)
                }
            }
            JoinStep.Code -> FormPage("Check your email", "We sent a code to ${email.trim()}. It works for 15 minutes.", { step = JoinStep.Account }) {
                Field(code, { code = it.filter(Char::isDigit).take(6) }, "Code", placeholder = "6 digits", keyboardType = KeyboardType.NumberPassword)
                FormError(error)
                PrimaryButton("Join HeyNaija", {
                    val id = flow ?: return@PrimaryButton
                    run {
                        when (val answer = app.kratos.finishSignup(id, email.trim(), handle.trim().lowercase(), extras(), code.trim())) {
                            is AuthStep.Done -> app.signedIn(answer.token)
                            is AuthStep.Refused -> error = answer.messages["code"] ?: answer.first()
                            AuthStep.Expired -> { step = JoinStep.Account; error = "That code has expired. Send yourself a new one." }
                            AuthStep.Sent -> error = "That code is not right. Check the email and try again."
                            is AuthStep.ConfirmEmail, is AuthStep.NoAccount -> error = CONNECTION
                        }
                    }
                }, Modifier.fillMaxWidth(), enabled = code.length == 6, busy = busy)
                SecondaryButton("Send a new code", ::sendCode)
            }
            JoinStep.Link -> FormPage(
                "You already have an account",
                "$linking confirmed ${email.trim()}, which already has a HeyNaija account. Enter the code we emailed there to sign in; $linking is connected to the account after that" +
                    if (invite.isNotBlank()) ", and your invite is not used." else ".",
                { step = JoinStep.Account },
            ) {
                Field(code, { code = it.filter(Char::isDigit).take(6) }, "Code", placeholder = "6 digits", keyboardType = KeyboardType.NumberPassword)
                FormError(error)
                PrimaryButton("Sign in", {
                    val id = flow ?: return@PrimaryButton
                    run {
                        when (val answer = app.kratos.finishLogin(id, email.trim(), code.trim())) {
                            is AuthStep.Done -> app.signedIn(answer.token, via = linked)
                            is AuthStep.Refused -> error = answer.messages["code"] ?: answer.first()
                            AuthStep.Expired -> { step = JoinStep.Account; error = "That code has expired. Continue with $linking again for a new one." }
                            AuthStep.Sent -> error = "That code is not right. Check the email and try again."
                            is AuthStep.ConfirmEmail, is AuthStep.NoAccount -> error = CONNECTION
                        }
                    }
                }, Modifier.fillMaxWidth(), enabled = code.length == 6, busy = busy)
            }
        }
    }
}

/** "Already a member? Sign in", on the Join screen's first page. */
@Composable
private fun AlreadyAMember() {
    val app = LocalApp.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Already a member? ", style = MaterialTheme.typography.bodyMedium, color = HeyNaija.colors.muted)
        Text("Sign in", Modifier.clickable { app.navigator.replace(Route.SignIn) }, style = MaterialTheme.typography.labelLarge, color = HeyNaija.colors.accentStrong)
    }
}

/** The web's "I am 18 or older" box on /join, while joining is 18+ and asks for no date. */
@Composable
private fun AdultBox(adult: Boolean, onChange: (Boolean) -> Unit) {
    val colors = HeyNaija.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth().toggleable(adult, role = Role.Checkbox, onValueChange = onChange),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(adult, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = colors.accent, checkmarkColor = colors.accentInk))
            Text("I am 18 or older", style = MaterialTheme.typography.bodyLarge, color = colors.ink)
        }
        Text(
            "HeyNaija is for people aged 18 or older. We don’t ask for your date of birth or any ID.",
            style = MaterialTheme.typography.labelSmall,
            color = colors.muted,
        )
    }
}

/** A date of birth as three choices; 0 is not chosen yet. */
data class BirthDate(val day: Int = 0, val month: Int = 0, val year: Int = 0) {
    companion object {
        /** Kept as "day-month-year", so a half-chosen date survives leaving the screen. */
        val Saver = androidx.compose.runtime.saveable.Saver<BirthDate, String>(
            save = { "${it.day}-${it.month}-${it.year}" },
            restore = { saved -> saved.split('-').map { it.toInt() }.let { (d, m, y) -> BirthDate(d, m, y) } },
        )
    }

    /** YYYY-MM-DD once all three are chosen and the day fits the month. */
    fun iso(): String? {
        if (day == 0 || month == 0 || year == 0 || day > daysIn(month, year)) return null
        return "$year-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"
    }
}

private val MONTHS = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")

private fun daysIn(month: Int, year: Int): Int = when (month) {
    2 -> if (year == 0 || (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0))) 29 else 28
    4, 6, 9, 11 -> 30
    0 -> 31
    else -> 31
}

/**
 * Day, month and year from lists, as on the web (apps/web/app/ui/birth-date-fields.tsx):
 * a calendar opens on today, a long way from a birthday decades back, and the month by
 * name means 3/4 cannot be read as 4/3. Then the tick saying the date is real.
 */
@Composable
fun BirthDateFields(birth: BirthDate, onChange: (BirthDate) -> Unit, confirmed: Boolean, onConfirm: (Boolean) -> Unit) {
    val colors = HeyNaija.colors
    // Lagos's year, as on the web.
    val latest = remember { Clock.System.now().toLocalDateTime(TimeZone.of("Africa/Lagos")).year }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Date of birth", style = MaterialTheme.typography.labelLarge, color = colors.ink)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Picker("Day", birth.day.takeIf { it > 0 }?.toString(), (1..daysIn(birth.month, birth.year)).map { it.toString() }, Modifier.weight(0.85f)) {
                onChange(birth.copy(day = it.toInt()))
            }
            Picker("Month", birth.month.takeIf { it > 0 }?.let { MONTHS[it - 1] }, MONTHS, Modifier.weight(1.4f)) {
                onChange(birth.copy(month = MONTHS.indexOf(it) + 1))
            }
            Picker("Year", birth.year.takeIf { it > 0 }?.toString(), (0..110).map { (latest - it).toString() }, Modifier.weight(1.05f)) {
                onChange(birth.copy(year = it.toInt()))
            }
        }
        Text("Only you can see it, in Settings. It is never shown on your profile.", style = MaterialTheme.typography.labelSmall, color = colors.muted)
        Row(Modifier.clickable { onConfirm(!confirmed) }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(confirmed, onConfirm, colors = CheckboxDefaults.colors(checkedColor = colors.accent, checkmarkColor = colors.accentInk))
            Text("This is my real date of birth", style = MaterialTheme.typography.bodyLarge, color = colors.ink)
        }
    }
}

/** A box that opens a list; it shows its own name ("Day") until something is chosen. */
@Composable
private fun Picker(label: String, value: String?, options: List<String>, modifier: Modifier, onPick: (String) -> Unit) {
    val colors = HeyNaija.colors
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(Radii.control)
                .border(1.dp, if (value == null) colors.lineStrong else colors.accent, Radii.control)
                .clickable(onClickLabel = label) { open = true }
                .padding(start = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(value ?: label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = if (value == null) colors.muted else colors.ink, maxLines = 1)
            Icon(Icons.Chevron, null, Modifier.size(16.dp), tint = colors.muted)
        }
        DropdownMenu(open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 320.dp)) {
            for (option in options) {
                DropdownMenuItem(text = { Text(option) }, onClick = { open = false; onPick(option) })
            }
        }
    }
}

/**
 * For a member who joined before signup asked: the date of birth, before
 * anything else (ADR 0020). Under the minimum age the account waits for a
 * moderator, as on the web.
 */
@Composable
fun BirthDateScreen() {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var birth by rememberSaveable(stateSaver = BirthDate.Saver) { mutableStateOf(BirthDate()) }
    var confirmed by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    FormPage(
        "One thing before you go on",
        "HeyNaija now asks everyone for their date of birth, so the rules for younger members can apply. Members who joined before we asked give it once, here.",
        onClose = null,
    ) {
        BirthDateFields(birth, { birth = it }, confirmed, { confirmed = it })
        FormError(error)
        PrimaryButton("Save", {
            val date = birth.iso() ?: return@PrimaryButton
            busy = true
            error = null
            scope.launch {
                try {
                    when (app.api.giveBirthDate(date)) {
                        "not_a_date" -> error = "That is not a real date. Check the day, month and year."
                        "suspended" -> app.say("Thank you. Your account is paused until a moderator looks at it.")
                    }
                    app.refreshMe()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = reasonOf(e) ?: CONNECTION
                } finally {
                    busy = false
                }
            }
        }, Modifier.fillMaxWidth(), enabled = birth.iso() != null && confirmed, busy = busy)
        SecondaryButton("Sign out", { scope.launch { app.signOut() } })
    }
}
