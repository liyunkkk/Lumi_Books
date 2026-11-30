package com.huangder.lumibooks.widget

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.huangder.lumibooks.R
import com.huangder.lumibooks.util.LocaleHelper
import kotlinx.coroutines.*
import kotlin.math.roundToInt

/** Host configuration and the in-app fallback use the same editor and the same per-ID store. */
class ReadingWidgetConfigActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var previewJob: Job? = null
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var options = CardOptions()
    private lateinit var preview: FrameLayout
    private lateinit var hint: TextView

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(LocaleHelper.applyLanguage(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        if ((resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES) setTheme(android.R.style.Theme_Material_NoActionBar)
        super.onCreate(savedInstanceState)
        widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setResult(RESULT_CANCELED, resultIntent())
        if (!owns(this, widgetId)) { finish(); return }
        val prefs = ReadingWidgetPrefs(this)
        options = savedInstanceState?.let { CardOptions(ReadingStyle.decode(it.getString("draftStyle")), it.getBoolean("draftReadable")) } ?: prefs.options(widgetId)
        val scroll = ScrollView(this).apply { isFillViewport = true }
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(safe.left, safe.top, safe.right, safe.bottom); insets
        }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(14), dp(20), dp(18)) }
        scroll.addView(body)
        body.addView(TextView(this).apply { textSize = 22f; setText(R.string.rw_manage) })
        body.addView(TextView(this).apply { textSize = 13f; setText(R.string.rw_sample_label); setPadding(0, dp(4), 0, dp(6)) })
        preview = FrameLayout(this).apply { setBackgroundColor(Color.rgb(108, 133, 126)); setPadding(dp(7), dp(7), dp(7), dp(7)) }
        body.addView(preview, LinearLayout.LayoutParams(-1, dp(166)))
        val choices = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL; setPadding(0, dp(8), 0, 0) }
        val buttons = ReadingStyle.entries.associate { style ->
            val button = RadioButton(this).apply { id = View.generateViewId(); minHeight = dp(46); setText(nameRes(style)) }
            choices.addView(button); button.id to style
        }
        choices.check(buttons.entries.first { it.value == options.style }.key)
        body.addView(choices)
        hint = TextView(this).apply { textSize = 13f; setText(description(options.style)) }; body.addView(hint)
        val readable = CheckBox(this).apply { setText(R.string.rw_readable); isChecked = options.readable; minHeight = dp(48) }
        body.addView(readable)
        choices.setOnCheckedChangeListener { _, id ->
            val selected = buttons[id] ?: return@setOnCheckedChangeListener
            options = options.copy(style = selected); hint.setText(description(selected)); showPreview()
        }
        readable.setOnCheckedChangeListener { _, checked -> options = options.copy(readable = checked); showPreview() }
        body.addView(Button(this).apply {
            setText(R.string.rw_apply); setOnClickListener {
                if (owns(this@ReadingWidgetConfigActivity, widgetId)) {
                    prefs.save(widgetId, options)
                    CoverFlowWidgetProvider.requestUpdate(this@ReadingWidgetConfigActivity, widgetId)
                    setResult(RESULT_OK, resultIntent())
                }
                finish()
            }
        })
        body.addView(Button(this).apply { setText(android.R.string.cancel); setOnClickListener { finish() } })
        setContentView(scroll); ViewCompat.requestApplyInsets(scroll); preview.post { showPreview() }
    }

    private fun showPreview() {
        previewJob?.cancel(); val choice = options
        val width = ((preview.width - preview.paddingLeft - preview.paddingRight) / resources.displayMetrics.density).roundToInt().takeIf { it > 0 } ?: 324
        previewJob = scope.launch {
            val card = try {
                val rv = withContext(Dispatchers.Default) {
                    val t = ReadingCardTheme.read(this@ReadingWidgetConfigActivity, applicationContext.widgetDataEntryPoint().dataStoreManager())
                    ReadingCardViews.preview(this@ReadingWidgetConfigActivity, ReadingCardSize(width, 152), choice, t)
                }
                rv.apply(this@ReadingWidgetConfigActivity, preview)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                TextView(this@ReadingWidgetConfigActivity).apply { gravity = android.view.Gravity.CENTER; setText(R.string.rw_preview_unavailable) }
            }
            preview.removeAllViews(); preview.addView(card, FrameLayout.LayoutParams(-1, -1))
        }
    }
    private fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()
    private fun resultIntent() = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); outState.putString("draftStyle", options.style.key); outState.putBoolean("draftReadable", options.readable) }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    companion object {
        private fun owns(ctx: Context, id: Int) = id > 0 && AppWidgetManager.getInstance(ctx).getAppWidgetInfo(id)?.provider == ComponentName(ctx, CoverFlowWidgetProvider::class.java)
        private fun nameRes(style: ReadingStyle) = when (style) { ReadingStyle.PAGE -> R.string.rw_a; ReadingStyle.POSTER -> R.string.rw_b; ReadingStyle.LENS -> R.string.rw_c }
        private fun description(style: ReadingStyle) = when (style) { ReadingStyle.PAGE -> R.string.rw_a_desc; ReadingStyle.POSTER -> R.string.rw_b_desc; ReadingStyle.LENS -> R.string.rw_c_desc }
        fun openFromSettings(ctx: Context) {
            val ids = widgetIds(ctx, CoverFlowWidgetProvider::class.java).sorted()
            fun edit(id: Int) = ctx.startActivity(Intent(ctx, ReadingWidgetConfigActivity::class.java)
                .setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
            when (ids.size) {
                0 -> Toast.makeText(ctx, R.string.rw_choose_first, Toast.LENGTH_SHORT).show()
                1 -> edit(ids.first())
                else -> {
                    val prefs = ReadingWidgetPrefs(ctx)
                    val labels = ids.map { id -> ctx.getString(R.string.rw_instance, id, ctx.getString(nameRes(prefs.options(id).style))) }.toTypedArray()
                    AlertDialog.Builder(ctx).setTitle(R.string.rw_manage).setItems(labels) { _, i -> edit(ids[i]) }.setNegativeButton(android.R.string.cancel, null).show()
                }
            }
        }
    }
}
