package io.xixi.go447.host

import android.content.Context
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.embedding.engine.FlutterEngineCache
import io.flutter.embedding.engine.dart.DartExecutor
import io.flutter.plugin.common.MethodChannel
import io.xixi.go447.host.files.FilesPlugin
import io.xixi.go447.host.links.LinksPlugin
import io.xixi.go447.host.notify.NotifyPlugin
import io.xixi.go447.host.phone.PhonePlugin
import io.xixi.go447.host.remote.RemoteBackgroundService
import io.xixi.go447.host.runtime.RuntimePlugin
import io.xixi.go447.host.share.SharePlugin
import io.xixi.go447.host.shortcuts.ShortcutsPlugin
import io.xixi.go447.host.update.UpdatePlugin
import io.xixi.go447.host.voice.VoicePlugin

/** Activity and the companion service own leases on this same process engine. */
object DshFlutterEngine {
    const val ENGINE_ID = "dsh-main"

    @Synchronized
    fun getOrCreate(context: Context): FlutterEngine {
        val cache = FlutterEngineCache.getInstance()
        cache.get(ENGINE_ID)?.let { return it }
        val appContext = context.applicationContext
        return FlutterEngine(appContext).also { engine ->
            val runtime = RuntimePlugin()
            engine.plugins.add(runtime)
            engine.plugins.add(PhonePlugin())
            engine.plugins.add(NotifyPlugin())
            engine.plugins.add(FilesPlugin())
            engine.plugins.add(LinksPlugin())
            engine.plugins.add(UpdatePlugin())
            engine.plugins.add(VoicePlugin())
            engine.plugins.add(SharePlugin())
            engine.plugins.add(ShortcutsPlugin())
            engine.plugins.add(io.xixi.go447.host.diagnostics.DiagnosticsPlugin())
            engine.plugins.add(io.xixi.go447.host.media.MediaPlugin())
            engine.plugins.add(io.xixi.go447.host.media.MediaVideoPlugin())
            engine.plugins.add(io.xixi.go447.host.icons.LauncherIconPlugin())
            engine.plugins.add(io.xixi.go447.host.theme.DynamicColorPlugin())
            engine.plugins.add(io.xixi.go447.host.feel.FeelPlugin())
            engine.plugins.add(io.xixi.go447.host.performance.PerformancePlugin())
            engine.plugins.add(io.xixi.go447.host.pet.PetOverlayPlugin())
            engine.plugins.add(io.xixi.go447.host.islands.IslandsPlugin())
            engine.plugins.add(io.xixi.go447.host.nativemedia.NativeMediaPlugin())
            engine.plugins.add(io.xixi.go447.host.nativefiles.NativeFilesPlugin())
            engine.plugins.add(io.xixi.go447.host.web.WebFilesPlugin())
            engine.plugins.add(io.xixi.go447.host.launch.LaunchPlugin())
            engine.plugins.add(io.xixi.go447.host.launch.LaunchClipPlugin())
            engine.plugins.add(io.xixi.go447.host.icons.PictureShortcutPlugin())
            engine.plugins.add(io.xixi.go447.host.usage.UsagePlugin())
            engine.plugins.add(io.xixi.go447.host.companion.CompanionVoicePlugin())
            engine.plugins.add(io.xixi.go447.host.speech.SpeechPlugin())
            engine.plugins.add(io.xixi.go447.host.companion.CompanionWidgetPlugin())
            engine.plugins.add(io.xixi.go447.host.companion.CompanionReminderPlugin())
            engine.plugins.add(io.xixi.go447.host.companion.CompanionMapPlugin())
            engine.plugins.add(io.xixi.go447.host.companion.CompanionEmbeddingPlugin())
            engine.plugins.add(io.xixi.go447.host.companion.CompanionNoticesPlugin())
            engine.plugins.add(io.xixi.go447.host.companion.CompanionAlwaysOnPlugin())
            // A disconnect can arrive after MainActivity has detached from this cached engine.
            MethodChannel(
                engine.dartExecutor.binaryMessenger, "io.xixi.go447.host/remote_background",
            ).setMethodCallHandler { call, result ->
                when (call.method) {
                    "requestRemoteLocation" -> runtime.requestRemoteLocation(result)
                    "setRemoteActive", "setRemoteWorkActive", "setRemoteAudio", "setRemoteLocation" -> {
                        val enabled = call.arguments as? Boolean
                        if (enabled == null) {
                            result.error("bad_args", "Expected a boolean", null)
                        } else {
                            when (call.method) {
                                "setRemoteActive" -> RemoteBackgroundService.setRemoteActive(appContext, enabled)
                                "setRemoteWorkActive" -> RemoteBackgroundService.setRemoteWorkActive(enabled)
                                "setRemoteAudio" -> RemoteBackgroundService.setRemoteAudio(enabled)
                                "setRemoteLocation" -> RemoteBackgroundService.setRemoteLocation(enabled)
                            }
                            result.success(null)
                        }
                    }
                    else -> result.notImplemented()
                }
            }
            engine.dartExecutor.executeDartEntrypoint(DartExecutor.DartEntrypoint.createDefault())
            cache.put(ENGINE_ID, engine)
        }
    }

}
