package com.tvshield.launcher.remote

import android.content.Context
import fi.iki.elonen.NanoHTTPD
import org.json.JSONObject
import java.io.IOException

class PhoneRemoteServer(
    context: Context,
    port: Int,
    private val commandHandler: (RemoteCommand) -> RemoteStatus
) : NanoHTTPD(port) {

    data class RemoteStatus(
        val ok: Boolean = true,
        val screen: String = "Home",
        val shields: Boolean = true
    )

    private val controllerHtml: String by lazy {
        runCatching {
            context.assets.open("phone_remote.html").bufferedReader().use { it.readText() }
        }.getOrElse {
            "<html><body style='background:#0b0e14;color:#fff;font-family:sans-serif;padding:24px;'><h2>TV Shield Remote</h2><p>Controller asset missing.</p></body></html>"
        }
    }

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri ?: "/"
        val method = session.method

        if (method == Method.OPTIONS) {
            return withCors(newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, ""))
        }

        if (uri == "/" || uri == "/index.html") {
            return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", controllerHtml)
        }

        if (uri == "/api/status" && method == Method.GET) {
            val status = commandHandler(RemoteCommand.Action("NOOP_STATUS"))
            return jsonResponse(status)
        }

        if (uri.startsWith("/api/") && method == Method.POST) {
            val json = parseJsonBody(session)
            val command = when (uri) {
                "/api/key" -> {
                    val code = json.optString("code").uppercase()
                    if (code.isNotBlank()) RemoteCommand.Key(code) else null
                }
                "/api/cursor" -> RemoteCommand.CursorMove(
                    dx = json.optDouble("dx", 0.0).toFloat(),
                    dy = json.optDouble("dy", 0.0).toFloat()
                )
                "/api/click" -> RemoteCommand.CursorClick
                "/api/scroll" -> RemoteCommand.Scroll(json.optInt("dy", 0))
                "/api/text" -> {
                    val text = json.optString("value")
                    if (text.isNotBlank()) RemoteCommand.TextInput(text) else null
                }
                "/api/action" -> {
                    val name = json.optString("name").uppercase()
                    if (name.isNotBlank()) RemoteCommand.Action(name) else null
                }
                else -> null
            }

            return if (command != null) {
                val status = commandHandler(command)
                jsonResponse(status)
            } else {
                withCors(
                    newFixedLengthResponse(
                        Response.Status.BAD_REQUEST,
                        "application/json",
                        JSONObject().put("ok", false).toString()
                    )
                )
            }
        }

        return withCors(newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found"))
    }

    private fun parseJsonBody(session: IHTTPSession): JSONObject {
        return runCatching {
            val files = HashMap<String, String>()
            session.parseBody(files)
            val postData = files["postData"]
            if (!postData.isNullOrBlank()) {
                JSONObject(postData)
            } else {
                JSONObject()
            }
        }.getOrElse { JSONObject() }
    }

    private fun jsonResponse(status: RemoteStatus): Response {
        val body = JSONObject()
            .put("ok", status.ok)
            .put("screen", status.screen)
            .put("shields", status.shields)
            .toString()
        return withCors(newFixedLengthResponse(Response.Status.OK, "application/json", body))
    }

    private fun withCors(response: Response): Response {
        response.addHeader("Cache-Control", "no-store")
        response.addHeader("Access-Control-Allow-Origin", "*")
        response.addHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        response.addHeader("Access-Control-Allow-Headers", "Content-Type")
        return response
    }

    @Throws(IOException::class)
    fun startServer() {
        start(SOCKET_READ_TIMEOUT, false)
    }
}
