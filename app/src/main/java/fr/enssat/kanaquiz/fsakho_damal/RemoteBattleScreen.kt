package fr.enssat.kanaquiz.fsakho_damal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private data class ConnectedBattle(val socket: BattleSocket, val battle: RemoteBattle)

@Composable
internal fun RemoteBattleScreen(
    service: BattleRoomService,
    playerGrade: Int,
    maximumGrade: Int,
    questionFactory: (Int) -> List<Pair<BattleQuestionKind, QuizQuestion>>,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var clientId by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var rooms by remember { mutableStateOf<BattleRooms?>(null) }
    var available by remember { mutableStateOf<List<BattleRoom>>(emptyList()) }
    var connected by remember { mutableStateOf<ConnectedBattle?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(rooms) {
        val current = rooms
        onDispose { current?.close() }
    }

    fun request(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                withTimeout(BattleProtocolRules.negotiationTimeoutMs) { action() }
            } catch (_: TimeoutCancellationException) {
                battleTrace("LOBBY outcome=failed reason=request_timeout")
                error = "Le serveur Battle ne répond pas."
            } catch (failure: BattleRoomException) {
                error = failure.error.description
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = BattleRoomError.CONNECTION.description
            } finally {
                busy = false
            }
        }
    }

    val session = connected
    if (session != null) {
        RemoteMatchScreen(session, onRefresh = {
            rooms?.let { availableBattleRooms(it.list()) } ?: emptyList()
        }, onExit = {
            connected = null
            available = emptyList()
        })
        return
    }

    val lobby = rooms
    RemoteBattleLayout(onBack) {
        if (lobby == null) {
            RemotePanel {
                Text("接続", fontSize = 42.sp, color = MaterialTheme.colorScheme.primary)
                Text("Connexion", style = MaterialTheme.typography.headlineSmall)
                Text("Connectez-vous pour affronter un autre joueur.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(clientId, { clientId = it }, label = { Text("Client ID") },
                    singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp))
                OutlinedTextField(secret, { secret = it }, label = { Text("Secret client") },
                    singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                Button(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    enabled = !busy && clientId.isNotBlank() && secret.isNotBlank(),
                    onClick = {
                        request {
                            try {
                                val authenticated = service.authenticate(clientId, secret)
                                rooms = authenticated
                                available = availableBattleRooms(authenticated.list())
                            } finally {
                                secret = ""
                            }
                        }
                    }
                ) { Text("Se connecter") }
            }
        } else {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                Text("●  Connecté au serveur", modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            RemotePanel {
                Text("Créer un duel", style = MaterialTheme.typography.titleLarge)
                Text("Ouvrez une salle pour accueillir un adversaire.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    enabled = !busy,
                    onClick = {
                        request {
                            connected = ConnectedBattle(
                                lobby.create(), RemoteBattle(BattlePlayer.HOST, playerGrade, maximumGrade, questionFactory)
                            )
                        }
                    }
                ) { Text("+ Créer une room") }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Salles disponibles", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(enabled = !busy, onClick = { request { available = availableBattleRooms(lobby.list()) } }) {
                    Text("Actualiser ↻")
                }
            }
            if (available.isEmpty() && !busy) RemotePanel {
                Text("Aucune room disponible.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            available.forEach { room ->
                RemotePanel {
                    Text("Salle ${room.id}", style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                        onClick = {
                            request {
                                connected = ConnectedBattle(lobby.join(room.id), RemoteBattle(BattlePlayer.CLIENT, playerGrade))
                            }
                        }
                    ) { Text("Rejoindre") }
                }
            }
        }
        if (busy) Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(12.dp))
            Text("Connexion en cours…")
        }
        error?.let { RemoteError(it) }
    }
}

@Composable
private fun RemoteMatchScreen(
    session: ConnectedBattle,
    onRefresh: suspend () -> List<BattleRoom>,
    onExit: () -> Unit
) {
    val (socket, battle) = session
    var state by remember(session) { mutableStateOf(battle.state) }

    fun dispatch(frames: List<String>) {
        val sent = try {
            frames.all(socket::send)
        } catch (_: Exception) {
            false
        }
        if (!sent) battle.stop("Connexion perdue pendant la Battle.", sendFailed = true)
        state = battle.state
    }

    fun quit() {
        dispatch(battle.abandon("Vous avez quitté la Battle."))
        onExit()
    }

    BackHandler { quit() }
    DisposableEffect(session) {
        onDispose { socket.close() }
    }

    LaunchedEffect(session) {
        battleTrace("MATCH role=${battle.role} phase=${state.phase} collector=started")
        try {
            dispatch(battle.begin())
            socket.incoming.collect { dispatch(battle.receive(it)) }
            battleTrace("MATCH role=${battle.role} collector=closed")
            battle.stop("Connexion fermée par le serveur Battle.")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            battleTrace("MATCH role=${battle.role} phase=${battle.state.phase} outcome=failed reason=collector_exception")
            battle.stop("Connexion perdue pendant la Battle.")
        }
        state = battle.state
    }

    LaunchedEffect(state.phase, state.number) {
        if (battle.role == BattlePlayer.HOST &&
            state.phase == RemoteBattlePhase.WAITING) {
            return@LaunchedEffect
        }

        when (state.phase) {
            RemoteBattlePhase.FINISHED, RemoteBattlePhase.STOPPED -> Unit
            RemoteBattlePhase.CORRECTION -> {
                if (battle.role == BattlePlayer.HOST) {
                    delay(BattleProtocolRules.correctionMs)
                    dispatch(battle.advance())
                } else {
                    delay(BattleProtocolRules.negotiationTimeoutMs)
                    battleTrace("MATCH role=${battle.role} phase=${state.phase} reason=next_frame_timeout")
                    dispatch(battle.abandon("Le serveur ou l’autre joueur ne répond plus."))
                }
            }
            RemoteBattlePhase.QUESTION -> {
                delay(BattleProtocolRules.answerTimeoutMs)
                battleTrace("MATCH role=${battle.role} phase=${state.phase} question=${state.number} reason=answer_timeout")
                dispatch(battle.abandon("Battle interrompue. Le délai de réponse est écoulé."))
            }
            else -> {
                delay(BattleProtocolRules.negotiationTimeoutMs)
                battleTrace("MATCH role=${battle.role} phase=${state.phase} reason=negotiation_timeout")
                dispatch(battle.abandon("Le serveur ou l’autre joueur ne répond plus."))
            }
        }
    }

    if (battle.role == BattlePlayer.HOST &&
        state.phase == RemoteBattlePhase.WAITING) {

        val scope = rememberCoroutineScope()
        var otherRooms by remember(session) {
            mutableStateOf<List<BattleRoom>>(emptyList())
        }
        var refreshing by remember { mutableStateOf(false) }
        var refreshError by remember { mutableStateOf(false) }

        RemoteBattleLayout(::quit) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Text(
                    "●  Connecté au serveur",
                    modifier = Modifier.padding(12.dp),
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }

            RemotePanel {
                Text(
                    "Créer un duel",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    "Vous avez déjà une salle ouverte.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = {},
                    enabled = false,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("+ Créer une room")
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "Salles disponibles",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    enabled = !refreshing,
                    onClick = {
                        refreshing = true
                        refreshError = false
                        scope.launch {
                            try {
                                otherRooms = withTimeout(10000L) {
                                    onRefresh()
                                }.filter { it.id != socket.roomId }
                            } catch (_: TimeoutCancellationException) {
                                refreshError = true
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                refreshError = true
                            } finally {
                                refreshing = false
                            }
                        }
                    }
                ) {
                    Text("Actualiser ↻")
                }
            }

            RemotePanel {
                Text(
                    "Votre salle",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )

                Text(
                    socket.roomId,
                    style = MaterialTheme.typography.bodySmall
                )

                Text("1/2 joueurs")

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                    Text("En attente d'un adversaire…")
                }

                OutlinedButton(
                    onClick = { quit() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Fermer la salle")
                }
            }

            if (refreshError) {
                Text("Impossible d'actualiser les autres salles.")
            }

            otherRooms.forEach { room ->
                RemotePanel {
                    Text(
                        "Salle ${room.id}",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text("Fermez votre salle pour rejoindre ce duel.")
                    OutlinedButton(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Rejoindre")
                    }
                }
            }
        }
        return
    }

    RemoteBattleLayout(::quit, backLabel = "Quitter") {
        when (state.phase) {
            RemoteBattlePhase.FINISHED -> BattleResult(state.scores)
            RemoteBattlePhase.STOPPED -> RemoteError(state.error.orEmpty())
            RemoteBattlePhase.QUESTION, RemoteBattlePhase.CORRECTION -> {
                val question = checkNotNull(state.question)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RemoteScore("Joueur 1", state.scores.host, battle.role == BattlePlayer.HOST, Color(0xFFB63D40), Modifier.weight(1f))
                    RemoteScore("Joueur 2", state.scores.client, battle.role == BattlePlayer.CLIENT, Color(0xFF536D56), Modifier.weight(1f))
                }
                BattleRound(question.enonce, question.answers, state.number, state.amount, state.selected, state.correct) {
                    dispatch(battle.submit(it))
                }
            }
            else -> RemotePanel {
                Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator()
                    Text("En attente de l’autre joueur…", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun RemoteScore(title: String, score: Int, isMe: Boolean, accent: Color, modifier: Modifier) {
    Surface(modifier = modifier, color = accent, contentColor = Color.White, shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (isMe) "$title · Vous" else title, style = MaterialTheme.typography.labelMedium)
            Text("$score pts", style = MaterialTheme.typography.headlineMedium)
        }
    }
}

@Composable
private fun RemotePanel(content: @Composable ColumnScope.() -> Unit) {
    OutlinedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun RemoteError(message: String) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer) {
        Text(message, modifier = Modifier.padding(16.dp))
    }
}

@Composable
private fun RemoteBattleLayout(
    onBack: () -> Unit,
    backLabel: String = "Retour",
    content: @Composable () -> Unit
) {
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            TextButton(onClick = onBack) { Text("← $backLabel") }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("遠隔 · EN LIGNE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, letterSpacing = 2.sp)
                Text("Battle distante", style = MaterialTheme.typography.headlineLarge)
                Text("Un duel, deux joueurs.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            content()
        }
    }
}