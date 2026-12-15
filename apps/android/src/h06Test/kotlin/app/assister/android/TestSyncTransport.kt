package app.assister.android

import android.content.Context
import android.util.Log
import app.assister.core.auth.AccountStatus
import app.assister.data.board.OperationTransport
import app.assister.data.board.SyncConnectionFailure
import app.assister.data.board.SyncRpcResponse
import app.assister.root.api.RootLayout
import app.assister.sync.api.SyncIntent
import app.assister.sync.api.SyncTone
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.lifecycle.stop
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger

/** Одна серверная ревизия. Квитанция переживает остановку процесса отдельно от Room. */
class TestSyncTransport(private val context: Context) : OperationTransport {
    private val workspace = "11111111-aaaa-4aaa-8aaa-111111111111"
    private val project = "33333333-aaaa-4aaa-8aaa-111111111111"
    private val receipt get() = context.getFileStreamPath("a23-receipt")
    val calls = AtomicInteger()
    val uploads = AtomicInteger()
    @Volatile var online = false
    @Volatile var errorStatus: Int? = null

    override suspend fun postRpc(rpc: String, body: String, accessToken: String): SyncRpcResponse {
        calls.incrementAndGet()
        check(accessToken == "fake-access-a")
        if (!online) throw SyncConnectionFailure()
        errorStatus?.let { return SyncRpcResponse(it, "{}") }
        val params = JSONObject(body)
        val accepted = if (receipt.exists()) receipt.readText() else null
        val operation = accepted?.let { JSONObject(it).getString("p_operation") }
        val revision = if (accepted == null) 0 else 1
        if (rpc != "y02_read_changes") check(params.getString("p_workspace") == workspace)
        val response = when (rpc) {
            "y04_read_snapshot" -> {
                val rows = when (params.getString("p_entity_type")) {
                    "workspace" -> """[{"id":"$workspace","data":{"id":"$workspace","time_zone":"Europe/Minsk","pending_time_zone":null,"pending_time_zone_from":null},"delete_operation_id":null}]"""
                    else -> "[]"
                }
                """{"version":1,"workspace_id":"$workspace","revision":$revision,"rows":$rows}"""
            }
            "y02_read_changes" -> if (operation == null || params.getLong("p_after") == 1L) "[]" else """
                [{"revision":1,"workspace_id":"$workspace","operation_id":"$operation","event_index":0,"event_count":1,
                "entity_type":"project","entity_id":"$project","action":"upsert","data":{"id":"$project","name":"A21",
                "sort_key":"a","is_pinned":false,"created_at":1,"updated_at":1,"deleted_at":null}}]
            """
            "h07_import_profile" -> {
                uploads.incrementAndGet()
                check(params.getJSONObject("p_snapshot").toString().contains(project))
                if (accepted == null) {
                    receipt.writeText(body)
                    throw SyncConnectionFailure()
                }
                check(body == accepted)
                "\"accepted\""
            }
            else -> error("Unexpected RPC: $rpc")
        }
        return SyncRpcResponse(200, response)
    }
}

internal suspend fun ProfileTestApplication.checkSync(retry: Boolean) {
    accountCoordinator.status.first { it is AccountStatus.SignedIn }
    profileReady.first { it }
    val lifecycle = LifecycleRegistry()
    try {
        val root = graph.rootComponentFactory(DefaultComponentContext(lifecycle), RootLayout.Mobile)
        lifecycle.resume()
        val sync = checkNotNull(root.sync)
        val id = checkNotNull(graph.boardDao.meta("sync.h07.operation"))
        val initial = sync.uiState.first { it.changes.singleOrNull()?.id == id && it.sendLabel != null }
        check(transport.calls.get() == 0)
        suspend fun send() {
            val previous = sync.uiState.value.sessions.firstOrNull()?.id
            sync.onIntent(SyncIntent.Send())
            sync.onIntent(SyncIntent.Send())
            val result = sync.uiState.first { !it.busy && it.sessions.isNotEmpty() && it.sessions.first().id != previous }
            Log.i("H06Test", "A23 ${result.label} ${result.detail}")
        }
        if (!retry) {
            check(initial.sessions.isEmpty())
            send()
            check(transport.calls.get() == 1 && transport.uploads.get() == 0)
        }
        val before = transport.calls.get()
        transport.online = true
        kotlinx.coroutines.yield()
        check(sync.uiState.value.changes.single().id == id && transport.calls.get() == before)
        if (!retry) {
            transport.errorStatus = 503
            send()
            check(sync.uiState.value.detail.startsWith("Сервер временно недоступен"))
            check(graph.boardDao.meta("sync.h07.operation") == id && transport.uploads.get() == 0)
            transport.errorStatus = null
        }
        send()
        check(transport.uploads.get() == 1)
        if (retry) {
            sync.uiState.first { it.tone == SyncTone.Ok && it.changes.isEmpty() && it.revision == 1L && it.lastSuccess != null }
            check(graph.boardDao.observeProjects().first().single().name == "A21")
            check(graph.boardDao.meta("sync.h07.operation") == "accepted")
            send()
            check(transport.uploads.get() == 1 && graph.boardDao.projectCount() == 1)
            transport.errorStatus = 401
            send()
            check(sync.uiState.value.needsLogin && sync.uiState.value.tone == SyncTone.Error)
            check(graph.boardDao.projectCount() == 1)
            Log.i("H06Test", "A23_RETRY_OK")
        } else {
            check(sync.uiState.value.label.startsWith("Нет связи"))
            check(graph.boardDao.meta("sync.h07.operation") == id)
            Log.i("H06Test", "A23_LOSS_OK")
        }
    } finally {
        transport.errorStatus = null
        transport.online = false
        lifecycle.destroy()
    }
}

internal suspend fun ProfileTestApplication.checkAutomaticSync() {
    accountCoordinator.status.first { it is AccountStatus.SignedIn }
    profileReady.first { it }
    val lifecycle = LifecycleRegistry()
    try {
        val root = graph.rootComponentFactory(DefaultComponentContext(lifecycle), RootLayout.Mobile)
        lifecycle.resume()
        val sync = checkNotNull(root.sync)
        sync.uiState.first { it.changes.size == 1 && it.sendLabel != null }
        check(transport.calls.get() == 0)
        lifecycle.stop()
        transport.online = true
        sync.onIntent(SyncIntent.SetAutomatic(true))
        sync.uiState.first { it.automatic }
        kotlinx.coroutines.delay(1_200)
        check(transport.calls.get() == 0)
        lifecycle.resume()
        sync.uiState.first { it.sessions.isNotEmpty() && it.label.startsWith("Нет связи") }
        check(transport.uploads.get() == 1)
        lifecycle.stop()
        kotlinx.coroutines.delay(200)
        lifecycle.resume()
        sync.uiState.first { it.tone == SyncTone.Ok && it.changes.isEmpty() && it.revision == 1L }
        check(transport.uploads.get() == 2 && graph.boardDao.projectCount() == 1)
        sync.onIntent(SyncIntent.SetAutomatic(false))
        sync.uiState.first { !it.automatic }
        Log.i("H06Test", "Y06_AUTO_OK")
    } finally {
        transport.online = false
        lifecycle.destroy()
    }
}
