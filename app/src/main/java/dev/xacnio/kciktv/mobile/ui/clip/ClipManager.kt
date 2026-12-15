/**
 * File: ClipManager.kt
 *
 * Description: Handles the workflow for creating and editing clips.
 * It manages the bottom sheet interface for clip generation, including the WebView-based
 * authentication bypass for KPSDK validation and the subsequent clip trimming editor.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.clip

import android.content.Context
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.lifecycle.LifecycleCoroutineScope
import com.amazonaws.ivs.player.Player
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.shared.data.model.ChannelItem
import dev.xacnio.kciktv.shared.data.model.ClipResponse
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.data.repository.ChannelRepository
import dev.xacnio.kciktv.databinding.ActivityMobilePlayerBinding
import dev.xacnio.kciktv.shared.ui.widget.ShimmerLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import dev.xacnio.kciktv.mobile.LoginActivity
import dev.xacnio.kciktv.shared.data.model.ChannelClip
import dev.xacnio.kciktv.shared.util.DateParseUtils

class ClipManager(
    private val activity: MobilePlayerActivity,
    private val binding: ActivityMobilePlayerBinding,
    private val prefs: AppPreferences,
    private val repository: ChannelRepository,
    private val lifecycleScope: LifecycleCoroutineScope
) {
    private var clipEditorShown = false
    private var clipLoadingDialog: BottomSheetDialog? = null
    private var isClipLoadingCancelled = false

    fun handleClipRequest(channel: ChannelItem) {
        // Reset cancellation flag
        isClipLoadingCancelled = false
        
        // Immediately show bottom sheet with shimmer loading
        val dialog = BottomSheetDialog(activity, R.style.BottomSheetDialogTheme)
        val sheetView = activity.layoutInflater.inflate(R.layout.bottom_sheet_create_clip, null)
        dialog.setContentView(sheetView)
        
        // Force expanded state
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true
        dialog.behavior.isDraggable = false // Prevent accidental drag during loading
        
        val displayMetrics = activity.resources.displayMetrics
        dialog.behavior.peekHeight = displayMetrics.heightPixels
        
        // Store reference for cleanup
        clipLoadingDialog = dialog
        
        // Setup dismiss listener - cancels loading if user closes during shimmer
        dialog.setOnDismissListener {
            if (!clipEditorShown) {
                // User closed during loading - cancel everything
                isClipLoadingCancelled = true
                Log.d("ClipManager", "Clip loading cancelled by user")
                
                // Unmute live stream
                activity.ivsPlayer?.isMuted = false
                
                // Reset button state (if applicable - might need to expose a method in Activity)
                // Assuming we can access binding directly
                binding.clipButton.visibility = View.VISIBLE
                binding.clipButtonSpinner.visibility = View.GONE
            }
            clipLoadingDialog = null
        }
        
        dialog.show()
        
        // Start loading in background
        lifecycleScope.launch {
            var livestreamSlug = channel.livestreamSlug

            if (livestreamSlug.isNullOrEmpty()) {
                // Try to fetch latest details if slug is missing
                repository.getChannelDetails(channel.slug).onSuccess { details ->
                    livestreamSlug = details.livestream?.slug
                }
            }
            
            // Check if cancelled
            if (isClipLoadingCancelled) return@launch
            
            Log.d("ClipManager", "Resolved Livestream slug: $livestreamSlug")

            val isVodActiveCheck = activity.isVodPlaying && activity.currentVodUuid != null
            val isDvrActiveCheck = activity.dvrPlaybackUrl != null && activity.currentStreamUrl == activity.dvrPlaybackUrl && activity.dvrVideoUuid != null

            if (livestreamSlug.isNullOrEmpty() && !isVodActiveCheck && !isDvrActiveCheck) {
                withContext(Dispatchers.Main) {
                    dialog.dismiss()
                    Toast.makeText(activity, activity.getString(R.string.clip_only_live), Toast.LENGTH_SHORT).show()
                }
                return@launch
            }

            val token = prefs.authToken
            if (token.isNullOrEmpty()) {
                withContext(Dispatchers.Main) {
                    tryDirectDvrFallback(dialog, sheetView, channel.slug, "No session token")
                }
                return@launch
            }

            // Mute live stream
            activity.ivsPlayer?.isMuted = true

            // Use WebView Bypass for KPSDK (Cloudflare)
            withContext(Dispatchers.Main) {
                val isDvrActive = activity.dvrPlaybackUrl != null && activity.currentStreamUrl == activity.dvrPlaybackUrl && activity.dvrVideoUuid != null
                val isVodActive = activity.isVodPlaying && activity.currentVodUuid != null

                if (isDvrActive) {
                     val posMs = activity.ivsPlayer?.position ?: 0L
                     val startSeconds = (posMs / 1000).toInt()
                     Log.d("ClipManager", "Creating DVR Clip: uuid=${activity.dvrVideoUuid}, start=$startSeconds")
                     createClipViaWebView(activity.dvrVideoUuid!!, token, dialog, sheetView, true, startSeconds, activity.currentChannel?.slug ?: "")
                } else if (isVodActive) {
                     val posMs = activity.ivsPlayer?.position ?: 0L
                     val startSeconds = (posMs / 1000).toInt()
                     Log.d("ClipManager", "Creating VOD Clip: uuid=${activity.currentVodUuid}, start=$startSeconds")
                     createClipViaWebView(activity.currentVodUuid!!, token, dialog, sheetView, true, startSeconds, activity.currentChannel?.slug ?: "")
                } else {
                     createClipViaWebView(livestreamSlug!!, token, dialog, sheetView, false, null, activity.currentChannel?.slug ?: "")
                }
            }
        }
    }

    private fun createClipViaWebView(targetId: String, token: String, dialog: BottomSheetDialog, sheetView: View, isDvrVideo: Boolean, startTimeSeconds: Int? = null, @Suppress("UNUSED_PARAMETER") channelSlug: String) {
        val apiUrl = if (isDvrVideo) "https://kick.com/api/internal/v1/videos/$targetId/clips" else "https://kick.com/api/internal/v1/livestreams/$targetId/clips"
        val apiBody = if (isDvrVideo) "{\"start_time\": $startTimeSeconds, \"duration\": 180}" else "{\"duration\": 180}"

        Log.d("ClipManager", "Creating clip via WebViewManager: $apiUrl")

        activity.webViewManager.createClip(apiUrl, apiBody, token) { result ->
            activity.runOnUiThread {
                // Check cancellation
                if (isClipLoadingCancelled) return@runOnUiThread

                result.onSuccess { json ->
                    try {
                        val responseJson = org.json.JSONObject(json)
                        val success = responseJson.optBoolean("ok")
                        val code = responseJson.optInt("code")
                        val body = responseJson.optString("body")

                        if (success && body.isNotEmpty()) {
                             val clipResponse = com.google.gson.Gson().fromJson(body, dev.xacnio.kciktv.shared.data.model.ClipResponse::class.java)
                             
                             // Check class-level flag and cancellation
                             if (!clipEditorShown && !isClipLoadingCancelled) {
                                 Log.d("ClipManager", "Clip loaded successfully, transitioning to editor...")
                                 clipEditorShown = true
                                 
                                 // Transition from shimmer to content
                                 val vodTitle = activity.currentVodTitle
                                 val dvrTitle = activity.currentDvrTitle
                                 val channelTitle = activity.currentChannel?.title
                                 
                                 val title = if (!vodTitle.isNullOrEmpty()) vodTitle
                                             else if (!dvrTitle.isNullOrEmpty()) dvrTitle
                                             else if (!channelTitle.isNullOrEmpty()) channelTitle
                                             else "Clip"

                                 transitionToClipEditor(dialog, sheetView, clipResponse, token, targetId, title, activity.currentChannel?.slug ?: (if (isDvrVideo) "" else targetId), isDvrVideo)
                             }
                        } else {
                            if (!isClipLoadingCancelled) {
                                tryDirectDvrFallback(dialog, sheetView, channelSlug.ifEmpty { targetId }, "HTTP $code")
                            }
                        }
                    } catch (e: Exception) {
                        Log.e("ClipManager", "Error parsing clip creation response", e)
                        if (!isClipLoadingCancelled) {
                            dialog.dismiss()
                            Toast.makeText(activity, activity.getString(R.string.clip_error, e.message), Toast.LENGTH_SHORT).show()
                            activity.ivsPlayer?.isMuted = false
                        }
                    }
                }.onFailure { e ->
                    Log.e("ClipManager", "Clip creation failed", e)
                    if (!isClipLoadingCancelled) {
                        tryDirectDvrFallback(dialog, sheetView, channelSlug.ifEmpty { targetId }, e.message ?: "Error")
                    }
                }
            }
        }
    }

    private fun transitionToClipEditor(
        dialog: com.google.android.material.bottomsheet.BottomSheetDialog,
        sheetView: View,
        clipResponse: dev.xacnio.kciktv.shared.data.model.ClipResponse,
        token: String,
        livestreamSlug: String,
        streamTitle: String,
        channelSlug: String,
        isDvrVideo: Boolean,
        minTimeSec: Float = 0f
    ) {
        // ===== TRANSITION: Hide shimmer, show content =====
        val shimmerContainer = sheetView.findViewById<View>(R.id.clipLoadingShimmer)
        val editorContent = sheetView.findViewById<View>(R.id.clipEditorContent)
        
        // Stop shimmer animation if using ShimmerLayout
        (shimmerContainer as? dev.xacnio.kciktv.shared.ui.widget.ShimmerLayout)?.stopShimmer()
        
        // Animate transition
        shimmerContainer?.animate()
            ?.alpha(0f)
            ?.setDuration(200)
            ?.withEndAction {
                shimmerContainer.visibility = View.GONE
                editorContent?.visibility = View.VISIBLE
                editorContent?.alpha = 0f
                editorContent?.animate()
                    ?.alpha(1f)
                    ?.setDuration(200)
                    ?.start()
            }
            ?.start()
        
        // Allow dragging now that content is loaded
        dialog.behavior.isDraggable = true
        
        // Update dismiss listener for editor mode
        dialog.setOnDismissListener(null) // Clear loading dismiss listener
        
        var isTrimming = false
        var isSeeking = false

        // UI Elements
        val playerView = sheetView.findViewById<com.amazonaws.ivs.player.PlayerView>(R.id.clipPlayerView)
        
        // Disable IVS Player's native controls overlay to prevent duplicate controls
        playerView.setControlsEnabled(false)
        val rangeSlider = sheetView.findViewById<com.google.android.material.slider.RangeSlider>(R.id.clipRangeSlider)
        val titleInput = sheetView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.clipTitleInput)
        val btnPublish = sheetView.findViewById<android.widget.Button>(R.id.btnPublish)
        val btnCancel = sheetView.findViewById<android.widget.Button>(R.id.btnCancel)
        val durationText = sheetView.findViewById<android.widget.TextView>(R.id.clipDurationText)
        val timeRangeText = sheetView.findViewById<android.widget.TextView>(R.id.clipTimeRangeText)
        val channelName = sheetView.findViewById<android.widget.TextView>(R.id.channelName)
        val loading = sheetView.findViewById<android.widget.ProgressBar>(R.id.clipLoading)
        val closeButton = sheetView.findViewById<android.widget.ImageButton>(R.id.closeButton)
        
        // New custom controls
        val playPauseButton = sheetView.findViewById<android.widget.ImageButton>(R.id.clipPlayPauseButton)
        val clipSeekBar = sheetView.findViewById<android.widget.SeekBar>(R.id.clipSeekBar)
        val clipCurrentTime = sheetView.findViewById<android.widget.TextView>(R.id.clipCurrentTime)
        val clipEndTime = sheetView.findViewById<android.widget.TextView>(R.id.clipEndTime)
        val clipTrimStartTime = sheetView.findViewById<android.widget.TextView>(R.id.clipTrimStartTime)
        val clipTrimEndTime = sheetView.findViewById<android.widget.TextView>(R.id.clipTrimEndTime)
        val seekBarContainer = sheetView.findViewById<android.widget.FrameLayout>(R.id.seekBarContainer)
        val trimStartMarker = sheetView.findViewById<View>(R.id.trimStartMarker)
        val trimEndMarker = sheetView.findViewById<View>(R.id.trimEndMarker)
        val trimRangeHighlight = sheetView.findViewById<View>(R.id.trimRangeHighlight)
        
        channelName.text = activity.getString(R.string.create_clip, activity.currentChannel?.username ?: channelSlug)

        // Format time helper
        fun formatTime(seconds: Float): String {
            val mins = (seconds / 60).toInt()
            val secs = (seconds % 60).toInt()
            return String.format("%d:%02d", mins, secs)
        }

        // Initialize startTime/endTime with safe values
        val totalSourceDur = clipResponse.sourceDuration.toFloat().coerceAtLeast(minTimeSec + 5f)
        val windowSpan = (totalSourceDur - minTimeSec).coerceAtLeast(5f)
        // Default to last 60 seconds
        val defaultStart = (totalSourceDur - 60f).coerceAtLeast(minTimeSec)
        var startTime = defaultStart
        var endTime: Float

        // Setup ExoPlayer
        val clipPlayer = playerView.player
        var url: String? = clipResponse.url
        if (url == null) {
            url = clipResponse.clip_editor?.video_sources?.firstOrNull()?.source
        }
        
        if (url == null) {
            Toast.makeText(activity, activity.getString(R.string.clip_url_missing), Toast.LENGTH_SHORT).show()
            dialog.dismiss()
            return
        }
        clipPlayer.load(android.net.Uri.parse(url))
        
        // Play/Pause button logic
        fun updatePlayPauseIcon() {
            val iconRes = if (clipPlayer.state == com.amazonaws.ivs.player.Player.State.PLAYING) R.drawable.ic_pause else R.drawable.ic_play_arrow
            playPauseButton.setImageResource(iconRes)
        }
        
        // Seek to trim start position when ready (only once)
        var initialSeekDone = false
        clipPlayer.addListener(object : com.amazonaws.ivs.player.Player.Listener() {
            override fun onStateChanged(state: com.amazonaws.ivs.player.Player.State) {
                loading.visibility = if (state == com.amazonaws.ivs.player.Player.State.BUFFERING) View.VISIBLE else View.GONE
                
                if (state == com.amazonaws.ivs.player.Player.State.READY && !initialSeekDone) {
                    initialSeekDone = true
                    val playStartSec = startTime 
                    val initialSeekMs = (playStartSec * 1000L).toLong()
                    clipPlayer.seekTo(initialSeekMs)
                    clipPlayer.play()
                    
                    // Force update UI for initial state
                    val progress = (((playStartSec - minTimeSec) / windowSpan) * 1000).toInt().coerceIn(0, 1000)
                    clipSeekBar.progress = progress
                    clipCurrentTime.text = formatTime((playStartSec - minTimeSec).coerceAtLeast(0f))
                    clipEndTime.text = formatTime(windowSpan)
                }
                
                if (state == com.amazonaws.ivs.player.Player.State.PLAYING) {
                    updatePlayPauseIcon()
                } else {
                    updatePlayPauseIcon()
                }
            }
            override fun onCue(cue: com.amazonaws.ivs.player.Cue) {}
            override fun onDurationChanged(duration: Long) {}
            override fun onError(exception: com.amazonaws.ivs.player.PlayerException) { Log.e("ClipEditor", "Error: ${exception.message}") }
            override fun onMetadata(type: String, data: java.nio.ByteBuffer) {}
            override fun onQualityChanged(quality: com.amazonaws.ivs.player.Quality) {}
            override fun onRebuffering() {}
            override fun onSeekCompleted(position: Long) {
                // Delay unlocking UI to prevent jump-back
                mainHandlerForClips.postDelayed({ isSeeking = false }, 500)
            }
            override fun onVideoSizeChanged(width: Int, height: Int) {}
        })
        
        // Initial Slider Values (Defensive)
        val totalDur = totalSourceDur
        rangeSlider.valueFrom = minTimeSec
        rangeSlider.valueTo = totalDur
        rangeSlider.setMinSeparationValue(5f)
        
        val safeStart = defaultStart.coerceIn(minTimeSec, totalDur - 5f)
        val safeEnd = totalDur
        rangeSlider.setValues(safeStart, safeEnd)
        
        startTime = safeStart
        endTime = safeEnd
        
        // Update clip time display based on trim range
        fun updateClipTimeDisplay() {
            clipEndTime.text = formatTime(endTime - startTime)
            clipTrimStartTime.text = formatTime((startTime - minTimeSec).coerceAtLeast(0f))
            clipTrimEndTime.text = formatTime((endTime - minTimeSec).coerceAtLeast(0f))
        }
        
        // Update trim markers on seekbar
        fun updateTrimMarkers() {
            val doUpdate = {
                val containerWidth = seekBarContainer.width
                val padding = clipSeekBar.paddingStart + clipSeekBar.paddingEnd
                val usableWidth = containerWidth - padding
                
                if (windowSpan > 4f && usableWidth > 0) {
                    val startX = (((startTime - minTimeSec) / windowSpan) * usableWidth + clipSeekBar.paddingStart).toInt()
                    val endX = (((endTime - minTimeSec) / windowSpan) * usableWidth + clipSeekBar.paddingStart).toInt()
                    
                    // Position start marker
                    val startParams = trimStartMarker.layoutParams as android.widget.FrameLayout.LayoutParams
                    startParams.leftMargin = startX
                    trimStartMarker.layoutParams = startParams
                    
                    // Position end marker
                    val endParams = trimEndMarker.layoutParams as android.widget.FrameLayout.LayoutParams
                    endParams.leftMargin = endX
                    trimEndMarker.layoutParams = endParams
                    
                    // Position highlight range
                    val highlightParams = trimRangeHighlight.layoutParams as android.widget.FrameLayout.LayoutParams
                    highlightParams.leftMargin = startX
                    highlightParams.width = (endX - startX).coerceAtLeast(0)
                    trimRangeHighlight.layoutParams = highlightParams
                }
            }
            
            // Check if layout is complete
            if (seekBarContainer.width > 0) {
                seekBarContainer.post { doUpdate() }
            } else {
                // Layout not complete yet, wait for it
                seekBarContainer.viewTreeObserver.addOnGlobalLayoutListener(object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
                    override fun onGlobalLayout() {
                        seekBarContainer.viewTreeObserver.removeOnGlobalLayoutListener(this)
                        doUpdate()
                    }
                })
            }
        }
        
        // Update texts
        fun updateInfo() {
            val duration = (endTime - startTime).toInt()
            durationText.text = activity.getString(R.string.duration_format, duration)
            
            val relStart = (startTime - minTimeSec).coerceAtLeast(0f)
            val relEnd = (endTime - minTimeSec).coerceAtLeast(0f)
            val startMin = (relStart / 60).toInt()
            val startSec = (relStart % 60).toInt()
            val endMin = (relEnd / 60).toInt()
            val endSec = (relEnd % 60).toInt()
            timeRangeText.text = String.format("%d:%02d - %d:%02d", startMin, startSec, endMin, endSec)
            
            val isValid = duration in 5..180
            btnPublish.isEnabled = isValid
            btnPublish.alpha = if (isValid) 1.0f else 0.5f
            btnPublish.backgroundTintList = android.content.res.ColorStateList.valueOf(
                android.graphics.Color.parseColor(if (isValid) "#53FC18" else "#333333")
            )
            btnPublish.setTextColor(
                android.graphics.Color.parseColor(if (isValid) "#000000" else "#AAAAAA")
            )
            
            updateClipTimeDisplay()
            updateTrimMarkers()
        }
        
        updateInfo()
        updateInfo()
        // clipPlayer.play() // Handled in listener when READY
        
        playPauseButton.setOnClickListener {
            if (clipPlayer.state == com.amazonaws.ivs.player.Player.State.PLAYING) {
                clipPlayer.pause()
            } else {
                clipPlayer.play()
            }
            updatePlayPauseIcon()
        }
        
        // Player Loop Logic + SeekBar Update (Check every 100ms)
        val progressHandler = android.os.Handler(android.os.Looper.getMainLooper())
        val progressRunnable = object : Runnable {
            override fun run() {
                val currentPos = clipPlayer.position / 1000f
                
                // Loop within range
                if (clipPlayer.state == com.amazonaws.ivs.player.Player.State.PLAYING && (currentPos > endTime + 0.3f || currentPos < startTime - 0.5f)) { 
                    clipPlayer.seekTo((startTime * 1000).toLong())
                }
                
                // Update SeekBar and time display (only if not seeking and not trimming)
                if (!isSeeking && !isTrimming) {
                    val progress = (((currentPos - minTimeSec) / windowSpan) * 1000).toInt().coerceIn(0, 1000)
                    
                    // Avoid jitter by only updating if change is significant (>1%) or precise time changed
                    if (kotlin.math.abs(clipSeekBar.progress - progress) > 0) {
                        clipSeekBar.progress = progress
                    }
                    clipCurrentTime.text = formatTime((currentPos - minTimeSec).coerceAtLeast(0f))
                }
                
                progressHandler.postDelayed(this, 100)
            }
        }
        progressHandler.post(progressRunnable)
        
        // SeekBar user interaction
        clipSeekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    val relTime = (progress / 1000f) * windowSpan
                    clipCurrentTime.text = formatTime(relTime)
                }
            }
            
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {
                isSeeking = true
            }
            
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {
                seekBar?.let {
                    val seekTime = minTimeSec + (it.progress / 1000f) * windowSpan
                    Log.d("ClipEditor", "clipSeekBar seeking to absolute: $seekTime s")
                    clipPlayer.seekTo((seekTime * 1000).toLong())
                    
                    // Failsafe
                    it.postDelayed({ isSeeking = false }, 2000)
                }
                // isSeeking will be reset in onSeekCompleted
            }
        })
        
        // Slider Logic with Instant Seek
        var lastMovingThumb = 0 // 0: Start, 1: End
        var previousSliderStart = startTime
        var previousSliderEnd = endTime

        rangeSlider.addOnChangeListener { slider, _, fromUser ->
            val values = slider.values
            var start = values[0]
            var end = values[1]
            var correctionNeeded = false
            
            // Detect which thumb moved by comparing with previous values
            val startChanged = kotlin.math.abs(start - previousSliderStart) > 0.01f
            val endChanged = kotlin.math.abs(end - previousSliderEnd) > 0.01f
            
            if (startChanged && !endChanged) {
                lastMovingThumb = 0
            } else if (endChanged && !startChanged) {
                lastMovingThumb = 1
            }
            // If both changed (due to correction), keep previous lastMovingThumb

            // Constraints (10s - 180s)
            val duration = end - start
            if (duration < 5f) {
                if (lastMovingThumb == 1) start = (end - 5f).coerceAtLeast(minTimeSec)
                else end = (start + 5f).coerceAtMost(totalSourceDur)
                
                // Final boundary verification
                if (end - start < 5f) {
                    if (lastMovingThumb == 1) end = (start + 5f).coerceAtMost(totalSourceDur)
                    else start = (end - 5f).coerceAtLeast(minTimeSec)
                }
                correctionNeeded = true
            } else if (duration > 180f) {
                 if (lastMovingThumb == 1) start = end - 180f
                 else end = start + 180f
                 correctionNeeded = true
            }

            if (correctionNeeded) {
                 slider.setValues(start, end)
                 // Update previous values even on correction
                 previousSliderStart = start
                 previousSliderEnd = end
                 return@addOnChangeListener
            }

            // Update state
            startTime = start
            endTime = end
            updateInfo()
            
            // Seek to the thumb position being moved
            if (fromUser) {
                // Seek to the position of the thumb that was actually moved
                val seekPosition = if (lastMovingThumb == 0) start else end
                val seekMs = (seekPosition * 1000).toLong()
                
                // Force frame update
                clipPlayer.seekTo(seekMs)
                
                // Log position
                playerView.postDelayed({
                    Log.d("ClipEditor", "After seek delay: currentPosition=${clipPlayer.position}ms, target=$seekMs")
                }, 100)
                
                // Update video player controls to show position within clip window during trimming
                val relPosition = (seekPosition - minTimeSec).coerceAtLeast(0f)
                val absoluteProgress = ((relPosition / windowSpan) * 1000).toInt().coerceIn(0, 1000)
                clipSeekBar.progress = absoluteProgress
                clipCurrentTime.text = formatTime(relPosition)
                clipEndTime.text = formatTime(windowSpan)
            }
            
            previousSliderStart = start
            previousSliderEnd = end
        }

        rangeSlider.addOnSliderTouchListener(object : com.google.android.material.slider.RangeSlider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: com.google.android.material.slider.RangeSlider) {
                isTrimming = true
                clipPlayer.pause()
            }

            override fun onStopTrackingTouch(slider: com.google.android.material.slider.RangeSlider) {
                isTrimming = false
                val values = slider.values
                val seekPos = if (lastMovingThumb == 1) values[1] else values[0]
                val seekMs = (seekPos * 1000).toLong()
                clipPlayer.seekTo(seekMs)
            }
        })
        
        titleInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { updateInfo() }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        
        var downloadJob: kotlinx.coroutines.Job? = null

        btnCancel.setOnClickListener {
            downloadJob?.cancel()
            dialog.dismiss()
        }
        closeButton.setOnClickListener {
            downloadJob?.cancel()
            dialog.dismiss()
        }

        btnPublish.setOnClickListener {
            val sourceUrl = url
            if (sourceUrl.isNullOrEmpty()) {
                Toast.makeText(activity, activity.getString(R.string.clip_url_missing), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            btnPublish.isEnabled = false
            rangeSlider.isEnabled = false
            btnPublish.text = "Preparando..."

            val inputTitle = titleInput.text.toString().trim()
            val rawBaseName = if (inputTitle.isNotEmpty()) inputTitle else "${channelSlug}_clip"
            val safeBaseName = rawBaseName.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(40).ifEmpty { "kick_clip" }
            val trimStart = startTime
            val trimEnd = endTime

            downloadJob = lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val savedName = downloadAndSaveClipLocally(
                        sourceUrl = sourceUrl,
                        startTimeSec = trimStart,
                        endTimeSec = trimEnd,
                        fileNamePrefix = safeBaseName
                    ) { statusText ->
                        activity.runOnUiThread {
                            if (dialog.isShowing) {
                                btnPublish.text = statusText
                            }
                        }
                    }

                    withContext(Dispatchers.Main) {
                        Toast.makeText(activity, "Clip guardado en Movies/KCIKTV/$savedName", Toast.LENGTH_LONG).show()
                        dialog.dismiss()
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    Log.d("ClipEditor", "Local clip download cancelled")
                } catch (e: Exception) {
                    Log.e("ClipEditor", "Local clip download failed", e)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(activity, "Error al guardar clip: ${e.message}", Toast.LENGTH_LONG).show()
                        btnPublish.isEnabled = true
                        rangeSlider.isEnabled = true
                        btnPublish.text = "Guardar MP4"
                    }
                }
            }
        }

        dialog.setOnDismissListener {
            downloadJob?.cancel()
            progressHandler.removeCallbacks(progressRunnable)
            clipPlayer.release()
            activity.ivsPlayer?.isMuted = false
            clipEditorShown = false
            clipLoadingDialog = null
        }
    }

    private fun showClipCreatedSheet(clipId: String, channelSlug: String, thumbnailUrl: String, durationSecs: Int, title: String) {
        val dialog = BottomSheetDialog(activity, R.style.BottomSheetDialogTheme)
        val sheetView = activity.layoutInflater.inflate(R.layout.bottom_sheet_clip_created, null)
        dialog.setContentView(sheetView)

        val clipUrl = "https://kick.com/$channelSlug/clips/$clipId"
        val urlInput = sheetView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.clipUrlInput)
        val btnCopy = sheetView.findViewById<android.widget.ImageButton>(R.id.btnCopyUrl)
        val btnShare = sheetView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnShareClip)
        val btnOpenClip = sheetView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnOpenClip)
        val btnClose = sheetView.findViewById<android.widget.ImageButton>(R.id.btnCloseSuccess)
        val imgThumbnail = sheetView.findViewById<android.widget.ImageView>(R.id.clipThumbnail)
        val txtDuration = sheetView.findViewById<android.widget.TextView>(R.id.clipDuration)
        
        urlInput.setText(clipUrl)
        
        if (thumbnailUrl.isNotEmpty()) {
            Glide.with(activity)
                .load(thumbnailUrl)
                .placeholder(R.drawable.bg_bottom_sheet)
                .into(imgThumbnail)
        }
        
        val mins = durationSecs / 60
        val secs = durationSecs % 60
        txtDuration.text = String.format("%02d:%02d", mins, secs)
        
        btnCopy.setOnClickListener {
            val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val clip = android.content.ClipData.newPlainText("Clip URL", clipUrl)
            clipboard.setPrimaryClip(clip)
            Toast.makeText(activity, activity.getString(R.string.clip_url_copied), Toast.LENGTH_SHORT).show()
        }
        
        btnShare.setOnClickListener {
            val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND)
            shareIntent.type = "text/plain"
            shareIntent.putExtra(android.content.Intent.EXTRA_TEXT, "$clipUrl")
            activity.startActivity(android.content.Intent.createChooser(shareIntent, activity.getString(R.string.share_clip)))
        }

        btnOpenClip.setOnClickListener {
            // Internal Player Logic
            if (activity.currentChannel != null) {
                dialog.dismiss()
                
                // Use existing channel or dummy if needed
                val currentChan = activity.currentChannel!! 
                
                // Construct a temporary Clip object
                val tempClip = dev.xacnio.kciktv.shared.data.model.ChannelClip(
                    id = clipId,
                    title = title, // Title passed from creation
                    url = clipUrl,
                    thumbnailUrl = thumbnailUrl,
                    views = 0,
                    duration = durationSecs,
                    createdAt = dev.xacnio.kciktv.shared.util.DateParseUtils.toIsoString(System.currentTimeMillis()),
                    creator = null,
                    channel = dev.xacnio.kciktv.shared.data.model.ClipChannel(
                        id = currentChan.id.toLongOrNull() ?: 0L,
                        username = currentChan.username,
                        slug = currentChan.slug,
                        profilePicture = currentChan.profilePicUrl
                    )
                )
                
                // Play
                activity.vodManager.playClip(tempClip, currentChan)
            } else {
                Toast.makeText(activity, activity.getString(R.string.error_occurred), Toast.LENGTH_SHORT).show()
            }
        }

        btnClose.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }



    private fun resolveUrlSafe(baseUrl: String, relativeOrAbsolute: String): String? {
        val trimmed = relativeOrAbsolute.trim()
        if (trimmed.isEmpty()) return null
        return try {
            val baseHttp = okhttp3.HttpUrl.parse(baseUrl)
            if (baseHttp != null) {
                baseHttp.resolve(trimmed)?.toString()
            } else {
                java.net.URI(baseUrl).resolve(trimmed).toString()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun buildClipHttpClient(readTimeoutSec: Long = 30): okhttp3.OkHttpClient {
        return okhttp3.OkHttpClient.Builder()
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(readTimeoutSec, java.util.concurrent.TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36")
                    .build()
                chain.proceed(req)
            }
            .build()
    }

    private fun tryDirectDvrFallback(
        dialog: BottomSheetDialog,
        sheetView: View,
        channelSlug: String,
        originalError: String
    ) {
        val fallbackUrl = activity.dvrPlaybackUrl ?: activity.currentStreamUrl
        if (fallbackUrl.isNullOrEmpty()) {
            dialog.dismiss()
            Toast.makeText(activity, activity.getString(R.string.clip_error, originalError), Toast.LENGTH_SHORT).show()
            activity.ivsPlayer?.isMuted = false
            return
        }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val client = buildClipHttpClient(20)

                val req = okhttp3.Request.Builder().url(fallbackUrl).build()
                val playlistText = client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) throw IllegalStateException("HTTP ${r.code}")
                    r.body?.string() ?: throw IllegalStateException("Playlist vacía")
                }

                if (!playlistText.trimStart().startsWith("#EXTM3U")) {
                    throw IllegalStateException("Stream no es M3U8 válido")
                }

                val mediaPlaylistUrl = resolveMediaPlaylistUrl(fallbackUrl, playlistText)
                val mediaText = if (mediaPlaylistUrl == fallbackUrl) {
                    playlistText
                } else {
                    val mReq = okhttp3.Request.Builder().url(mediaPlaylistUrl).build()
                    client.newCall(mReq).execute().use { r ->
                        if (!r.isSuccessful) throw IllegalStateException("HTTP ${r.code}")
                        r.body?.string() ?: throw IllegalStateException("Playlist vacía")
                    }
                }

                if (!mediaText.trimStart().startsWith("#EXTM3U")) {
                    throw IllegalStateException("Sub-playlist no es M3U8 válido")
                }

                val parsed = parseHlsSegments(mediaPlaylistUrl, mediaText)
                val totalSec = parsed.segments.lastOrNull()?.endSec ?: 0f
                if (totalSec < 5f) {
                    throw IllegalStateException("Buffer insuficiente (${totalSec.toInt()}s)")
                }

                val windowMinSec = (totalSec - 180f).coerceAtLeast(0f)
                val syntheticClip = dev.xacnio.kciktv.shared.data.model.ClipResponse(
                    id = "local_dvr",
                    url = mediaPlaylistUrl,
                    thumbnails = emptyList(),
                    sourceDuration = totalSec.toInt(),
                    clip_editor = null
                )

                withContext(Dispatchers.Main) {
                    if (!clipEditorShown && !isClipLoadingCancelled) {
                        clipEditorShown = true
                        val title = activity.currentChannel?.title ?: channelSlug
                        transitionToClipEditor(
                            dialog = dialog,
                            sheetView = sheetView,
                            clipResponse = syntheticClip,
                            token = "",
                            livestreamSlug = channelSlug,
                            streamTitle = title,
                            channelSlug = channelSlug,
                            isDvrVideo = true,
                            minTimeSec = windowMinSec
                        )
                    }
                }
            } catch (e: Exception) {
                Log.e("ClipManager", "DVR fallback failed", e)
                withContext(Dispatchers.Main) {
                    if (!isClipLoadingCancelled) {
                        dialog.dismiss()
                        Toast.makeText(activity, activity.getString(R.string.clip_error, originalError), Toast.LENGTH_SHORT).show()
                        activity.ivsPlayer?.isMuted = false
                    }
                }
            }
        }
    }

    private suspend fun downloadAndSaveClipLocally(
        sourceUrl: String,
        startTimeSec: Float,
        endTimeSec: Float,
        fileNamePrefix: String,
        onProgress: (String) -> Unit
    ): String {
        val client = buildClipHttpClient(30)
        val tempDir = java.io.File(activity.cacheDir, "clip_dl_${System.currentTimeMillis()}").apply { mkdirs() }
        val outputTempFile = java.io.File(tempDir, "trimmed_output.mp4")

        try {
            val headReq = okhttp3.Request.Builder().url(sourceUrl).build()
            val headResp = client.newCall(headReq).execute()
            if (!headResp.isSuccessful) {
                headResp.close()
                throw IllegalStateException("HTTP ${headResp.code}")
            }

            // Inspect first bytes without consuming body to distinguish M3U8 text from binary MP4/TS
            val peekBytes = headResp.peekBody(512).bytes()
            val peekText = String(peekBytes, Charsets.UTF_8).trimStart()
            val isRealM3u8 = peekText.startsWith("#EXTM3U")

            val inputTempFile: java.io.File
            val localTrimStartUs: Long
            val localTrimEndUs: Long

            if (isRealM3u8) {
                val playlistText = headResp.body?.string() ?: throw IllegalStateException("Playlist vacía")
                headResp.close()

                val mediaPlaylistUrl = resolveMediaPlaylistUrl(sourceUrl, playlistText)
                val mediaPlaylistText = if (mediaPlaylistUrl == sourceUrl) {
                    playlistText
                } else {
                    val mReq = okhttp3.Request.Builder().url(mediaPlaylistUrl).build()
                    client.newCall(mReq).execute().use { r ->
                        if (!r.isSuccessful) throw IllegalStateException("HTTP ${r.code}")
                        r.body?.string() ?: throw IllegalStateException("Playlist vacía")
                    }
                }

                if (!mediaPlaylistText.trimStart().startsWith("#EXTM3U")) {
                    throw IllegalStateException("Playlist HLS inválida")
                }

                val parsed = parseHlsSegments(mediaPlaylistUrl, mediaPlaylistText)
                if (parsed.segments.isEmpty()) {
                    throw IllegalStateException("No se encontraron segmentos de video")
                }

                val totalPlaylistSec = parsed.segments.last().endSec
                val targetDurSec = (endTimeSec - startTimeSec).coerceAtLeast(5f)
                val clampedEnd = endTimeSec.coerceAtMost(totalPlaylistSec)
                val clampedStart = startTimeSec.coerceIn(0f, (clampedEnd - 1f).coerceAtLeast(0f))

                val windowStart = (clampedStart - 2.0f).coerceAtLeast(0f)
                val windowEnd = clampedEnd + 1.5f
                var selected = parsed.segments.filter { it.endSec >= windowStart && it.startSec <= windowEnd }
                if (selected.isEmpty()) {
                    // Fallback: take trailing segments covering targetDurSec
                    val fallbackStart = (totalPlaylistSec - targetDurSec - 2.0f).coerceAtLeast(0f)
                    selected = parsed.segments.filter { it.endSec >= fallbackStart }.ifEmpty { parsed.segments }
                }

                val firstSegStartSec = selected.first().startSec
                localTrimStartUs = ((clampedStart - firstSegStartSec).coerceAtLeast(0f) * 1_000_000f).toLong()
                localTrimEndUs = localTrimStartUs + (targetDurSec * 1_000_000f).toLong()

                val ext = if (parsed.initSegmentUrl != null) ".mp4" else ".ts"
                inputTempFile = java.io.File(tempDir, "raw_input$ext")

                java.io.FileOutputStream(inputTempFile).use { fos ->
                    if (parsed.initSegmentUrl != null) {
                        val initReq = okhttp3.Request.Builder().url(parsed.initSegmentUrl).build()
                        client.newCall(initReq).execute().use { r ->
                            if (r.isSuccessful) {
                                r.body?.byteStream()?.copyTo(fos)
                            }
                        }
                    }

                    val totalSegs = selected.size
                    selected.forEachIndexed { idx, seg ->
                        if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) {
                            throw kotlinx.coroutines.CancellationException()
                        }
                        val pct = ((idx + 1) * 100) / totalSegs
                        onProgress("Descargando $pct%")
                        val segReq = okhttp3.Request.Builder().url(seg.url).build()
                        client.newCall(segReq).execute().use { r ->
                            if (!r.isSuccessful) throw IllegalStateException("Segmento HTTP ${r.code}")
                            r.body?.byteStream()?.copyTo(fos)
                        }
                    }
                }
            } else {
                // Direct binary video stream (.mp4 or .ts)
                val isMpegTs = peekBytes.isNotEmpty() && peekBytes[0] == 0x47.toByte()
                val ext = if (isMpegTs) ".ts" else ".mp4"
                inputTempFile = java.io.File(tempDir, "raw_input$ext")
                headResp.use { resp ->
                    val body = resp.body ?: throw IllegalStateException("Respuesta vacía")
                    val totalBytes = body.contentLength()
                    var downloaded = 0L
                    var lastPct = -1
                    body.byteStream().use { input ->
                        java.io.FileOutputStream(inputTempFile).use { fos ->
                            val buf = ByteArray(16 * 1024)
                            var read: Int
                            while (input.read(buf).also { read = it } != -1) {
                                if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) {
                                    throw kotlinx.coroutines.CancellationException()
                                }
                                fos.write(buf, 0, read)
                                downloaded += read
                                if (totalBytes > 0) {
                                    val pct = ((downloaded * 100) / totalBytes).toInt()
                                    if (pct != lastPct) {
                                        lastPct = pct
                                        onProgress("Descargando $pct%")
                                    }
                                } else {
                                    onProgress("Descargando...")
                                }
                            }
                        }
                    }
                }
                localTrimStartUs = (startTimeSec * 1_000_000f).toLong()
                localTrimEndUs = (endTimeSec * 1_000_000f).toLong()
            }

            onProgress("Procesando MP4...")
            val finalFileToSave = try {
                trimMediaToMp4(inputTempFile, outputTempFile, localTrimStartUs, localTrimEndUs)
                if (outputTempFile.exists() && outputTempFile.length() > 0L) outputTempFile else throw IllegalStateException("MP4 vacío")
            } catch (e: Exception) {
                Log.w("ClipEditor", "Trim failed, checking raw mp4 fallback: ${e.message}")
                if (inputTempFile.name.endsWith(".mp4") && inputTempFile.length() > 0L) {
                    inputTempFile
                } else {
                    throw e
                }
            }

            val finalFileName = "${fileNamePrefix}_${System.currentTimeMillis()}.mp4"
            saveMp4ToMovies(finalFileToSave, finalFileName)
            return finalFileName
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private data class HlsSegment(val url: String, val startSec: Float, val endSec: Float)
    private data class HlsPlaylist(val initSegmentUrl: String?, val segments: List<HlsSegment>)

    private fun resolveMediaPlaylistUrl(baseUrl: String, playlistText: String): String {
        val lines = playlistText.lines().map { it.trim() }
        var bestBandwidth = -1L
        var bestUrl: String? = null
        var pendingBandwidth = -1L

        for (line in lines) {
            if (line.startsWith("#EXT-X-STREAM-INF:")) {
                val match = Regex("BANDWIDTH=(\d+)").find(line)
                pendingBandwidth = match?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            } else if (line.isNotEmpty() && !line.startsWith("#")) {
                if (pendingBandwidth >= 0L && pendingBandwidth >= bestBandwidth) {
                    val resolved = resolveUrlSafe(baseUrl, line)
                    if (resolved != null) {
                        bestBandwidth = pendingBandwidth
                        bestUrl = resolved
                    }
                }
                pendingBandwidth = -1L
            }
        }
        return bestUrl ?: baseUrl
    }

    private fun parseHlsSegments(baseUrl: String, playlistText: String): HlsPlaylist {
        var initUrl: String? = null
        val segments = mutableListOf<HlsSegment>()
        var currentStart = 0f
        var pendingDur = 0f

        for (rawLine in playlistText.lines()) {
            val line = rawLine.trim()
            when {
                line.startsWith("#EXT-X-MAP:") -> {
                    val uriMatch = Regex("URI="([^"]+)"").find(line)
                    if (uriMatch != null) {
                        initUrl = resolveUrlSafe(baseUrl, uriMatch.groupValues[1]) ?: initUrl
                    }
                }
                line.startsWith("#EXTINF:") -> {
                    val durStr = line.removePrefix("#EXTINF:").substringBefore(",").trim()
                    pendingDur = durStr.toFloatOrNull() ?: 2.0f
                }
                line.isNotEmpty() && !line.startsWith("#") -> {
                    val segUrl = resolveUrlSafe(baseUrl, line)
                    if (segUrl != null) {
                        val dur = if (pendingDur > 0f) pendingDur else 2.0f
                        segments.add(HlsSegment(segUrl, currentStart, currentStart + dur))
                        currentStart += dur
                    }
                    pendingDur = 0f
                }
            }
        }
        return HlsPlaylist(initUrl, segments)
    }

    private fun trimMediaToMp4(
        inputFile: java.io.File,
        outputFile: java.io.File,
        startUs: Long,
        endUs: Long
    ) {
        val extractor = android.media.MediaExtractor()
        var muxer: android.media.MediaMuxer? = null
        try {
            extractor.setDataSource(inputFile.absolutePath)
            val trackCount = extractor.trackCount
            if (trackCount <= 0) throw IllegalStateException("Sin pistas multimedia")

            muxer = android.media.MediaMuxer(
                outputFile.absolutePath,
                android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            )

            val trackIndexMap = HashMap<Int, Int>()
            var maxBufferSize = 2 * 1024 * 1024

            for (i in 0 until trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(android.media.MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                    val dstIndex = muxer.addTrack(format)
                    trackIndexMap[i] = dstIndex
                    extractor.selectTrack(i)
                    if (format.containsKey(android.media.MediaFormat.KEY_MAX_INPUT_SIZE)) {
                        val size = format.getInteger(android.media.MediaFormat.KEY_MAX_INPUT_SIZE)
                        if (size > maxBufferSize) maxBufferSize = size
                    }
                }
            }

            if (trackIndexMap.isEmpty()) throw IllegalStateException("Sin pistas de audio/video compatibles")

            muxer.start()
            if (startUs > 0L) {
                extractor.seekTo(startUs, android.media.MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            val buffer = java.nio.ByteBuffer.allocate(maxBufferSize)
            val bufferInfo = android.media.MediaCodec.BufferInfo()
            var basePtsUs = -1L
            val targetDurationUs = (endUs - startUs).coerceAtLeast(1_000_000L)
            val lastPtsByTrack = HashMap<Int, Long>()

            while (true) {
                val sampleTrack = extractor.sampleTrackIndex
                if (sampleTrack < 0) break

                val sampleTime = extractor.sampleTime
                if (sampleTime < 0L) break

                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break

                val dstTrack = trackIndexMap[sampleTrack]
                if (dstTrack != null) {
                    if (basePtsUs < 0L) {
                        basePtsUs = sampleTime
                    }
                    val relPts = sampleTime - basePtsUs
                    if (relPts < 0L) {
                        extractor.advance()
                        continue
                    }
                    if (relPts > targetDurationUs + (startUs - basePtsUs).coerceAtLeast(0L)) {
                        break
                    }
                    val prevPts = lastPtsByTrack[dstTrack] ?: -1L
                    val safePts = if (relPts <= prevPts) prevPts + 1L else relPts
                    lastPtsByTrack[dstTrack] = safePts

                    bufferInfo.offset = 0
                    bufferInfo.size = sampleSize
                    bufferInfo.presentationTimeUs = safePts
                    bufferInfo.flags = extractor.sampleFlags
                    muxer.writeSampleData(dstTrack, buffer, bufferInfo)
                }
                extractor.advance()
            }
        } finally {
            try {
                muxer?.stop()
            } catch (_: Exception) {}
            try {
                muxer?.release()
            } catch (_: Exception) {}
            try {
                extractor.release()
            } catch (_: Exception) {}
        }
    }

    private fun saveMp4ToMovies(sourceFile: java.io.File, fileName: String) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            val contentValues = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_MOVIES + "/KCIKTV")
                put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = activity.contentResolver
            val uri = resolver.insert(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, contentValues)
                ?: throw IllegalStateException("No se pudo crear archivo en MediaStore")

            resolver.openOutputStream(uri)?.use { out ->
                java.io.FileInputStream(sourceFile).use { input ->
                    input.copyTo(out)
                }
            } ?: throw IllegalStateException("No se pudo abrir stream de salida")

            contentValues.clear()
            contentValues.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, contentValues, null, null)
        } else {
            val targetDir = try {
                @Suppress("DEPRECATION")
                val publicDir = java.io.File(
                    android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MOVIES),
                    "KCIKTV"
                )
                if (!publicDir.exists()) publicDir.mkdirs()
                if (publicDir.canWrite()) publicDir else activity.getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES)!!
            } catch (_: Exception) {
                activity.getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES)!!
            }
            if (!targetDir.exists()) targetDir.mkdirs()
            val destFile = java.io.File(targetDir, fileName)
            sourceFile.copyTo(destFile, overwrite = true)
            android.media.MediaScannerConnection.scanFile(
                activity,
                arrayOf(destFile.absolutePath),
                arrayOf("video/mp4"),
                null
            )
        }
    }

    private val mainHandlerForClips = android.os.Handler(android.os.Looper.getMainLooper())
}
