package com.instalock

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper
import android.util.Log

// Mutes blocked surfaces by taking exclusive audio focus and muting STREAM_MUSIC,
// then restoring the previous mute state as soon as the block lifts.
class AudioGuard(private val context: Context) {

    private val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val main = Handler(Looper.getMainLooper())

    private var request: AudioFocusRequest? = null
    private var lost = false
    private var blocked = false
    private var mutedStream = false

    val isHeld: Boolean get() = request != null && !lost

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
            -> {
                lost = true
                if (blocked) main.post { enforce() }
            }

            AudioManager.AUDIOFOCUS_GAIN -> lost = false
        }
    }

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            if (!blocked) return
            if (!isHeld || !isStreamMuted()) {
                enforce()
            }
        }
    }

    init {
        am.registerAudioPlaybackCallback(playbackCallback, main)
    }

    fun destroy() {
        blocked = false
        release()
        runCatching { am.unregisterAudioPlaybackCallback(playbackCallback) }
    }

    fun setBlocked(nowBlocked: Boolean) {
        if (nowBlocked) {
            if (!blocked) {
                blocked = true
                Log.i(TAG, "audio kill engaged")
                enforce()
            } else if (!isHeld || !mutedStream) {
                enforce()
            }
        } else {
            if (blocked || request != null || mutedStream) {
                blocked = false
                release()
            }
        }
    }

    private fun enforce() {
        if (!blocked) return
        muteStream()
        grabFocus()
    }

    private fun isStreamMuted(): Boolean =
        runCatching { am.isStreamMute(AudioManager.STREAM_MUSIC) }.getOrDefault(false)

    private fun muteStream() {
        if (!isStreamMuted()) {
            runCatching {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
                mutedStream = true
            }
        }
    }

    private fun unmuteStream() {
        if (!mutedStream) return
        mutedStream = false
        runCatching {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
        }
    }

    private fun grabFocus() {
        if (request != null && !lost) return

        request?.let { runCatching { am.abandonAudioFocusRequest(it) } }
        request = null

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
            .build()
        val req = AudioFocusRequest
            .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(attrs)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(focusListener, main)
            .build()
        if (am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            request = req
            lost = false
        }
    }

    fun release() {
        unmuteStream()
        val r = request ?: return
        request = null
        lost = false
        runCatching { am.abandonAudioFocusRequest(r) }
        Log.i(TAG, "audio kill released")
    }

    private companion object {
        const val TAG = "Instalock"
    }
}
