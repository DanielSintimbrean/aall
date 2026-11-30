package dev.danields.aall.checklists

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.danields.aall.checklists.core.Due
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The full-screen checklist. Colors follow the app's tokens in src/theme.ts. */
class ChecklistScreen(
  private val context: Context,
  private val due: Due,
  private val onToggle: (String) -> Unit,
  private val onFinish: () -> Unit
) {
  private companion object {
    val CANVAS = Color.parseColor("#0a0e0e")
    val SURFACE = Color.parseColor("#151b1b")
    val INK = Color.parseColor("#f1f5f4")
    val MUTED = Color.parseColor("#a0aeac")
    val ACCENT = Color.parseColor("#5eead4")
    val ON_ACCENT = Color.parseColor("#04211c")
  }

  private fun dp(v: Int) = TypedValue.applyDimension(
    TypedValue.COMPLEX_UNIT_DIP,
    v.toFloat(),
    context.resources.displayMetrics
  ).toInt()

  private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
  }

  private fun text(value: String, size: Float, color: Int, bold: Boolean = false) =
    TextView(context).apply {
      text = value
      textSize = size
      setTextColor(color)
      if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

  private fun LinearLayout.add(view: View, top: Int = 0) = addView(
    view,
    LinearLayout.LayoutParams(
      LinearLayout.LayoutParams.MATCH_PARENT,
      LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(top) }
  )

  fun build(): View {
    val checked = due.run.checked.filter { it in due.checklist.items }.toMutableSet()
    val until = Instant.ofEpochMilli(due.run.until).atZone(ZoneId.systemDefault())
      .format(DateTimeFormatter.ofPattern("HH:mm"))
    val finish = Button(context).apply {
      text = "Terminar"
      textSize = 16f
      typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
      isAllCaps = false
      stateListAnimator = null
      setPadding(dp(24), dp(16), dp(24), dp(16))
      setOnClickListener { onFinish() }
    }

    fun refreshFinish() {
      val ready = checked.size == due.checklist.items.size
      finish.isEnabled = ready
      finish.setTextColor(if (ready) ON_ACCENT else MUTED)
      finish.background = RippleDrawable(
        ColorStateList.valueOf(0x33000000),
        rounded(if (ready) ACCENT else SURFACE, 999),
        null
      )
    }
    refreshFinish()
    val column = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      add(text(due.checklist.title, 28f, INK, bold = true))
      add(text("Complétala para usar el móvil. Hasta las $until.", 16f, MUTED), top = 8)
      for (item in due.checklist.items) {
        add(
          CheckBox(context).apply {
            text = item
            textSize = 18f
            setTextColor(INK)
            buttonTintList = ColorStateList.valueOf(ACCENT)
            background = rounded(SURFACE, 16)
            setPadding(dp(8), dp(14), dp(16), dp(14))
            isChecked = item in checked
            setOnCheckedChangeListener { _, on ->
              if (on) checked.add(item) else checked.remove(item)
              onToggle(item)
              refreshFinish()
            }
          },
          top = 10
        )
      }
      add(finish, top = 28)
    }
    return ScrollView(context).apply {
      setBackgroundColor(CANVAS)
      val side = dp(24)
      addView(column)
      setOnApplyWindowInsetsListener { v, insets ->
        val bars = insets.getInsets(
          WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
        )
        v.setPadding(side, dp(48) + bars.top, side, dp(32) + bars.bottom)
        insets
      }
    }
  }
}
