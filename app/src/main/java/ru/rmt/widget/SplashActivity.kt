package ru.rmt.widget

import android.content.Intent
import android.graphics.Color
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.VideoView
import androidx.appcompat.app.AppCompatActivity

class SplashActivity : AppCompatActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private var navigated = false
    private lateinit var rootLayout: FrameLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#191919")
        window.navigationBarColor = Color.parseColor("#191919")

        rootLayout = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#191919"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setOnClickListener { navigateToMain(immediate = true) }
        }

        val videoView = VideoView(this).apply {
            isClickable = false
            isFocusable = false
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            )
            setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_DOWN) {
                    navigateToMain(immediate = true)
                }
                true
            }
        }

        val skipHint = TextView(this).apply {
            text = "Нажми, чтобы пропустить"
            setTextColor(Color.parseColor("#6694A3B8"))
            textSize = 11f
            setPadding(0, 0, 0, (24 * resources.displayMetrics.density).toInt())
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            )
        }

        rootLayout.addView(videoView)
        rootLayout.addView(skipHint)
        setContentView(rootLayout)

        WidgetUpdateWorker.enqueueRefresh(this)

        val resId = resources.getIdentifier("splash_intro", "raw", packageName)
        if (resId == 0) {
            navigateToMain(immediate = true)
            return
        }

        try {
            val videoUri = Uri.parse("android.resource://$packageName/$resId")
            videoView.setVideoURI(videoUri)
            videoView.setOnPreparedListener { mp ->
                mp.setVolume(0f, 0f)
                mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT)
                videoView.start()
                handler.postDelayed({ navigateToMain(immediate = false) }, 3900L)
            }
            videoView.setOnErrorListener { _, _, _ ->
                navigateToMain(immediate = true)
                true
            }
            videoView.setOnCompletionListener {
                navigateToMain(immediate = false)
            }
        } catch (_: Exception) {
            navigateToMain(immediate = true)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (ev?.action == MotionEvent.ACTION_DOWN) {
            navigateToMain(immediate = true)
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun navigateToMain(immediate: Boolean = false) {
        if (navigated) return
        navigated = true
        handler.removeCallbacksAndMessages(null)

        if (immediate) {
            startActivity(Intent(this, MainActivity::class.java))
            overridePendingTransition(0, 0)
            finish()
            return
        }

        rootLayout.animate()
            .alpha(0f)
            .setDuration(240L)
            .withEndAction {
                startActivity(Intent(this, MainActivity::class.java))
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
                finish()
            }
            .start()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
