package fr.enssat.kanaquiz.fsakho_damal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private data class ConnectedBattle(val socket: BattleSocket, val battle: RemoteBattle)

@Composable
internal fun RemoteBattleScreen(
    service: BattleRoomService?,
    playerGrade: Int,
    maximumGrade: Int,
    questionFactory: (Int) -> List<Pair<BattleQuestionKind, QuizQuestion>>,
    onBack: () -> Unit
) {
    if (service == null) {
        RemoteBattleLayout(onBack) {
            Text("Accès au serveur indisponible.")
            Text("Le format de connexion, d’authentification et de gestion des rooms reste à confirmer.")
        }
        return
    }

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
        RemoteMatchScreen(session, onExit = {
            connected = null
            available = emptyList()
        })
        return
    }

    val lobby = rooms
    RemoteBattleLayout(onBack) {
        if (lobby == null) {
            OutlinedTextField(clientId, { clientId = it }, label = { Text("Client ID") },
                singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(secret, { secret = it }, label = { Text("Secret client") },
                singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            Button(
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
        } else {
            Button(
                enabled = !busy,
                onClick = {
                    request {
                        connected = ConnectedBattle(
                            lobby.create(), RemoteBattle(BattlePlayer.HOST, playerGrade, maximumGrade, questionFactory)
                        )
                    }
                }
            ) { Text("Créer une room") }
            TextButton(enabled = !busy, onClick = { request { available = availableBattleRooms(lobby.list()) } }) {
                Text("Actualiser les rooms")
            }
            if (available.isEmpty() && !busy) Text("Aucune room disponible.")
            available.forEach { room ->
                Button(
                    enabled = !busy,
                    onClick = {
                        request {
                            connected = ConnectedBattle(lobby.join(room.id), RemoteBattle(BattlePlayer.CLIENT, playerGrade))
                        }
                    }
                ) { Text("Rejoindre ${room.id}") }
            }
        }
        if (busy) CircularProgressIndicator()
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun RemoteMatchScreen(session: ConnectedBattle, onExit: () -> Unit) {
    val (socket, battle) = session
    var state by remember(session) { mutableStateOf(battle.state) }

    fun dispatch(frames: List<String>) {
        val sent = try {
            frames.all(socket::send)
        } catch (_: Exception) {
            false
        }
        if (!sent) battle.stop("Connexion perdue pendant la Battle.")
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
        try {
            dispatch(battle.begin())
            socket.incoming.collect { dispatch(battle.receive(it)) }
            battle.stop("Connexion fermée par le serveur Battle.")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            battle.stop("Connexion perdue pendant la Battle.")
        }
        state = battle.state
    }

    LaunchedEffect(state.phase, state.number) {
        when (state.phase) {
            RemoteBattlePhase.FINISHED, RemoteBattlePhase.STOPPED -> Unit
            RemoteBattlePhase.CORRECTION -> {
                if (battle.role == BattlePlayer.HOST) {
                    delay(BattleProtocolRules.correctionMs)
                    dispatch(battle.advance())
                } else {
                    delay(BattleProtocolRules.negotiationTimeoutMs)
                    dispatch(battle.abandon("Le serveur ou l’autre joueur ne répond plus."))
                }
            }
            RemoteBattlePhase.QUESTION -> {
                delay(BattleProtocolRules.answerTimeoutMs)
                dispatch(battle.abandon("Battle interrompue. Le délai de réponse est écoulé."))
            }
            else -> {
                delay(BattleProtocolRules.negotiationTimeoutMs)
                dispatch(battle.abandon("Le serveur ou l’autre joueur ne répond plus."))
            }
        }
    }

    RemoteBattleLayout(::quit, backLabel = "Quitter") {
        when (state.phase) {
            RemoteBattlePhase.FINISHED -> BattleResult(state.scores)
            RemoteBattlePhase.STOPPED -> Text(state.error.orEmpty(), color = MaterialTheme.colorScheme.error)
            RemoteBattlePhase.QUESTION, RemoteBattlePhase.CORRECTION -> {
                val question = checkNotNull(state.question)
                Text("Joueur 1 · ${state.scores.host}    Joueur 2 · ${state.scores.client}")
                BattleRound(question.enonce, question.answers, state.number, state.amount, state.selected, state.correct) {
                    dispatch(battle.submit(it))
                }
            }
            else -> Text("En attente de l’autre joueur…")
        }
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TextButton(onClick = onBack) { Text(backLabel) }
            Text("Battle distante", style = MaterialTheme.typography.headlineMedium)
            content()
        }
    }
}
