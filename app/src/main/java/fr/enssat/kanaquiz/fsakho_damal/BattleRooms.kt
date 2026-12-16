package fr.enssat.kanaquiz.fsakho_damal

import kotlinx.coroutines.flow.Flow
import java.io.Closeable

// The provider owns the server-specific handshake, routes and room commands.
// A room socket is an ordered stream of application text frames only.
internal interface BattleSocket : Closeable {
    val roomId: String
        get() = ""

    val incoming: Flow<String>
    fun send(frame: String): Boolean
}

internal data class BattleRoom(val id: String, val participants: Int)

internal interface BattleRooms : Closeable {
    suspend fun list(): List<BattleRoom>
    suspend fun create(): BattleSocket
    suspend fun join(roomId: String): BattleSocket
}

internal fun interface BattleRoomService {
    suspend fun authenticate(clientId: String, clientSecret: String): BattleRooms
}

internal enum class BattleRoomError(val description: String) {
    CONNECTION("Impossible de se connecter au serveur Battle."),
    AUTHENTICATION("Authentification refusée."),
    MISSING_ROOM("Cette room n’existe plus."),
    FULL_ROOM("Cette room est déjà complète.")
}

internal class BattleRoomException(val error: BattleRoomError) : Exception()

internal fun availableBattleRooms(rooms: List<BattleRoom>): List<BattleRoom> =
    rooms.filter { it.participants in 0..1 }
