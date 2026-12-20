package expo.modules.jarvisengine

import android.content.Context
import android.content.Intent
import com.jarvis.drive.Diag
import com.jarvis.drive.DrivingService
import com.jarvis.drive.JarvisSession
import expo.modules.kotlin.exception.Exceptions
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Lets the React Native screens drive the original Jarvis voice engine (DrivingService). */
class JarvisEngineModule : Module() {

  private val context: Context
    get() = appContext.reactContext?.applicationContext ?: throw Exceptions.ReactContextLost()

  /** AI questions waiting for an answer from JavaScript (which calls the backend). */
  private val pendingAi = ConcurrentHashMap<String, (String?) -> Unit>()

  override fun definition() = ModuleDefinition {
    Name("JarvisEngine")

    Events("onChange", "onLevel", "onAiQuestion")

    OnStartObserving("onChange") {
      JarvisSession.onChange = { sendEvent("onChange", snapshot()) }
    }
    OnStopObserving("onChange") {
      JarvisSession.onChange = null
    }
    OnStartObserving("onLevel") {
      JarvisSession.onLevel = { sendEvent("onLevel", mapOf("level" to it.toDouble())) }
    }
    OnStopObserving("onLevel") {
      JarvisSession.onLevel = null
    }

    OnActivityEntersForeground { JarvisSession.appVisible = true }
    OnActivityEntersBackground { JarvisSession.appVisible = false }

    OnDestroy {
      JarvisSession.onChange = null
      JarvisSession.onLevel = null
      JarvisSession.askAi = null
      pendingAi.values.forEach { it(null) }
      pendingAi.clear()
    }

    Function("snapshot") { snapshot() }

    Function("start") {
      if (!DrivingService.isRunning) context.startForegroundService(Intent(context, DrivingService::class.java))
    }

    Function("stop") {
      if (DrivingService.isRunning) {
        context.startService(Intent(context, DrivingService::class.java).setAction(DrivingService.ACTION_STOP))
      }
    }

    Function("sendText") { text: String ->
      if (text.isBlank()) return@Function
      if (!DrivingService.isRunning) context.startForegroundService(Intent(context, DrivingService::class.java))
      context.startService(
        Intent(context, DrivingService::class.java)
          .setAction(DrivingService.ACTION_TEXT)
          .putExtra(DrivingService.EXTRA_TEXT, text)
      )
    }

    Function("setWakeWord") { phrase: String -> JarvisSession.setWakeWord(context, phrase) }
    Function("setWakeWordOnly") { on: Boolean -> JarvisSession.setWakeWordOnly(context, on) }

    Function("setAiEnabled") { on: Boolean ->
      JarvisSession.askAi = if (!on) null else { question, answer ->
        val id = UUID.randomUUID().toString()
        pendingAi[id] = answer
        sendEvent("onAiQuestion", mapOf("id" to id, "question" to question))
      }
      if (!on) {
        pendingAi.values.forEach { it(null) }
        pendingAi.clear()
      }
    }

    Function("answerAi") { id: String, answer: String? ->
      pendingAi.remove(id)?.invoke(answer)
    }
  }

  private fun snapshot(): Map<String, Any?> = mapOf(
    "running" to DrivingService.isRunning,
    "state" to JarvisSession.state.name,
    "messages" to JarvisSession.messages.toList().map {
      mapOf("fromUser" to it.fromUser, "text" to it.text, "time" to it.time.toDouble())
    },
    "live" to JarvisSession.liveText,
    "hint" to JarvisSession.currentHint(),
    "wakeWord" to JarvisSession.wakeWord(context),
    "wakeWordOnly" to JarvisSession.wakeWordOnly(context),
    "diagnostics" to mapOf(
      "Listener" to Diag.listener,
      "Speech model" to Diag.model,
      "Voice" to Diag.voice,
      "Last heard" to Diag.lastHeard,
      "Last spoken" to Diag.lastSpoken,
      "Last action" to Diag.lastAction,
      "Mic level" to Diag.micLevel(),
    ),
  )
}
