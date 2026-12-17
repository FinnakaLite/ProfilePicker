package com.profilepicker.app

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.URLUtil
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import java.util.UUID
import kotlin.math.roundToInt

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

object Ui {
    val BG = 0xFFF2F4F7.toInt()
    val CARD = 0xFFFFFFFF.toInt()
    val TEXT = 0xFF1F2937.toInt()
    val SUBTLE = 0xFF6B7280.toInt()
    val BORDER = 0xFFE5E7EB.toInt()
    val ACCENT = 0xFF1F6FEB.toInt()
    val ACCENT_SOFT = 0xFFE3EDFD.toInt()
    val WARN_BG = 0xFFFFF4E5.toInt()
    val WARN_TEXT = 0xFF8A4B00.toInt()
    val ERROR = 0xFFCF222E.toInt()

    fun darken(color: Int, factor: Float = 0.78f): Int = Color.rgb(
        (Color.red(color) * factor).toInt(),
        (Color.green(color) * factor).toInt(),
        (Color.blue(color) * factor).toInt(),
    )

    fun initials(name: String): String =
        name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2)
            .joinToString("") { it.first().uppercase() }.ifEmpty { "?" }

    fun siteColor(s: Site): Int = Store.COLORS[Math.floorMod(s.id.hashCode(), Store.COLORS.size)]

    /** Round coloured badge with initials, used for profiles, sites and shortcut icons. */
    fun avatar(text: String, color: Int, sizePx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = color
        canvas.drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 2f, paint)
        paint.color = Color.WHITE
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = sizePx * (if (text.length > 1) 0.38f else 0.46f)
        val y = sizePx / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(text, sizePx / 2f, y, paint)
        return bmp
    }

    /** Same size as [avatar], but with a drawn (not typed) plus, so it sits exactly in the middle. */
    fun plusBadge(color: Int, background: Int, sizePx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = background
        val c = sizePx / 2f
        canvas.drawCircle(c, c, c, paint)
        paint.color = color
        paint.strokeWidth = sizePx * 0.08f
        paint.strokeCap = Paint.Cap.ROUND
        val arm = sizePx * 0.22f
        canvas.drawLine(c - arm, c, c + arm, c, paint)
        canvas.drawLine(c, c - arm, c, c + arm, paint)
        return bmp
    }

    fun rounded(color: Int, radiusPx: Int, strokeColor: Int? = null, strokePx: Int = 0) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusPx.toFloat()
            if (strokeColor != null) setStroke(strokePx, strokeColor)
        }

    fun ripple(c: Context, borderless: Boolean = false): Drawable? {
        val tv = TypedValue()
        val attr = if (borderless) android.R.attr.selectableItemBackgroundBorderless
        else android.R.attr.selectableItemBackground
        c.theme.resolveAttribute(attr, tv, true)
        return ContextCompat.getDrawable(c, tv.resourceId)
    }

    fun text(c: Context, s: CharSequence, sp: Float, color: Int = TEXT, bold: Boolean = false) =
        TextView(c).apply {
            text = s
            textSize = sp
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    /** Full-width, single-line, truly centred label (no font padding pushing it off-centre). */
    fun centeredText(c: Context, s: CharSequence, sp: Float, color: Int = TEXT, bold: Boolean = false) =
        text(c, s, sp, color, bold).apply {
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            includeFontPadding = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP)
        }

    /** Small lock + "PIN" line used on profile tiles. */
    fun pinLabel(c: Context): TextView = text(c, c.getString(R.string.pin_badge), 12f, SUBTLE).apply {
        // Wrap width (not full width) so the lock icon sits right next to the centred text.
        gravity = Gravity.CENTER_VERTICAL
        includeFontPadding = false
        layoutParams = LinearLayout.LayoutParams(WRAP, WRAP)
        val lock = ContextCompat.getDrawable(c, R.drawable.ic_lock)?.mutate()
        if (lock != null) {
            val s = c.dp(13)
            lock.setBounds(0, 0, s, s)
            lock.setTint(SUBTLE)
            setCompoundDrawablesRelative(lock, null, null, null)
            compoundDrawablePadding = c.dp(4)
        }
    }

    fun iconButton(c: Context, icon: Int, description: String, tint: Int = Color.WHITE, onClick: () -> Unit) =
        ImageView(c).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(tint)
            contentDescription = description
            scaleType = ImageView.ScaleType.CENTER
            background = ripple(c, borderless = true)
            layoutParams = LinearLayout.LayoutParams(c.dp(48), c.dp(48))
            setOnClickListener { onClick() }
        }

    /** Coloured top bar used on the settings and picker screens. */
    fun header(c: Context, title: String, subtitle: String?, color: Int = ACCENT): View {
        val box = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color)
            setPadding(c.dp(20), c.dp(16), c.dp(20), c.dp(16))
        }
        box.addView(text(c, title, 22f, Color.WHITE, bold = true))
        if (subtitle != null) box.addView(text(c, subtitle, 15f, 0xDDFFFFFF.toInt()))
        return box
    }

    fun normalizeUrl(raw: String): String {
        val t = raw.trim()
        return if (t.startsWith("http://", true) || t.startsWith("https://", true)) t else "https://$t"
    }

    fun hostOf(url: String): String = Uri.parse(url).host ?: url
}

object Dialogs {

    fun confirm(a: Activity, title: String, message: String, ok: String, onOk: () -> Unit) {
        AlertDialog.Builder(a)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(ok) { _, _ -> onOk() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    fun menu(a: Activity, title: String, items: List<Pair<String, () -> Unit>>) {
        AlertDialog.Builder(a)
            .setTitle(title)
            .setItems(items.map { it.first }.toTypedArray()) { _, which -> items[which].second() }
            .show()
    }

    /** Runs [onOk] straight away when the profile has no PIN, otherwise asks for it first. */
    fun withPin(a: Activity, p: UserProfile, onOk: () -> Unit) {
        if (p.hasPin) askPin(a, p, onOk) else onOk()
    }

    /** Big on-screen keypad (works with gloves) that also accepts the scanner's hardware number keys. */
    fun askPin(a: Activity, p: UserProfile, onOk: () -> Unit) {
        val entered = StringBuilder()
        lateinit var dialog: AlertDialog

        val root = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(a.dp(20), a.dp(20), a.dp(20), a.dp(4))
        }
        val avatar = ImageView(a).apply { setImageBitmap(Ui.avatar(Ui.initials(p.name), p.color, a.dp(56))) }
        root.addView(avatar, LinearLayout.LayoutParams(a.dp(56), a.dp(56)))
        root.addView(Ui.centeredText(a, p.name, 20f, bold = true).apply { setPadding(0, a.dp(10), 0, 0) })
        val dots = Ui.centeredText(a, "", 30f, Ui.TEXT).apply { setPadding(0, a.dp(8), 0, a.dp(4)) }
        root.addView(dots)
        val error = Ui.centeredText(a, a.getString(R.string.pin_wrong), 14f, Ui.ERROR).apply {
            visibility = View.INVISIBLE
            setPadding(0, 0, 0, a.dp(8))
        }
        root.addView(error)

        fun refresh() {
            dots.text = (0 until 4).joinToString(" ") { if (it < entered.length) "●" else "○" }
        }

        fun backspace() {
            if (entered.isNotEmpty()) entered.deleteCharAt(entered.length - 1)
            refresh()
        }

        fun press(d: Char) {
            if (entered.length >= 4) return
            error.visibility = View.INVISIBLE
            entered.append(d)
            refresh()
            if (entered.length == 4) {
                if (Store.hashPin(entered.toString()) == p.pinHash) {
                    dialog.dismiss()
                    onOk()
                } else {
                    entered.clear()
                    refresh()
                    error.visibility = View.VISIBLE
                    dots.animate().translationX(a.dp(12).toFloat()).setDuration(50).withEndAction {
                        dots.animate().translationX(0f).setDuration(120).start()
                    }.start()
                }
            }
        }

        val keys = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("C", "0", "⌫"))
        keys.forEach { row ->
            val line = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
            row.forEach { k ->
                val b = Button(a).apply {
                    text = k
                    textSize = 22f
                    setOnClickListener {
                        when (k) {
                            "C" -> { entered.clear(); refresh() }
                            "⌫" -> backspace()
                            else -> press(k[0])
                        }
                    }
                }
                line.addView(b, LinearLayout.LayoutParams(0, a.dp(60), 1f))
            }
            root.addView(line, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        refresh()

        dialog = AlertDialog.Builder(a)
            .setView(root)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.setOnKeyListener { _, keyCode, event ->
            when {
                keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> {
                    if (event.action == KeyEvent.ACTION_DOWN) press('0' + (keyCode - KeyEvent.KEYCODE_0))
                    true
                }
                keyCode in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> {
                    if (event.action == KeyEvent.ACTION_DOWN) press('0' + (keyCode - KeyEvent.KEYCODE_NUMPAD_0))
                    true
                }
                keyCode == KeyEvent.KEYCODE_DEL -> {
                    if (event.action == KeyEvent.ACTION_DOWN) backspace()
                    true
                }
                else -> false
            }
        }
        dialog.show()
    }

    /** Create ([existing] == null) or edit a profile. PIN is optional. */
    fun editProfile(a: Activity, existing: UserProfile?, onSaved: (UserProfile) -> Unit) {
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(a.dp(24), a.dp(8), a.dp(24), 0)
        }
        val name = EditText(a).apply {
            hint = a.getString(R.string.profile_name_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            setSingleLine()
            setText(existing?.name ?: "")
        }
        box.addView(name)

        box.addView(Ui.text(a, a.getString(R.string.pin_optional), 13f, Ui.SUBTLE).apply { setPadding(0, a.dp(12), 0, 0) })
        val pin = EditText(a).apply {
            hint = a.getString(if (existing?.hasPin == true) R.string.pin_hint_keep else R.string.pin_hint_new)
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(4))
            setSingleLine()
        }
        box.addView(pin)
        val removePin = CheckBox(a).apply { text = a.getString(R.string.pin_remove) }
        if (existing?.hasPin == true) box.addView(removePin)

        val dialog = AlertDialog.Builder(a)
            .setTitle(if (existing == null) R.string.new_profile else R.string.edit_profile)
            .setView(box)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val n = name.text.toString().trim()
                if (n.isEmpty()) {
                    name.error = a.getString(R.string.error_name)
                    return@setOnClickListener
                }
                val pv = pin.text.toString()
                // ASCII digits only: isDigit() also accepts e.g. Arabic-Indic digits from some
                // keyboards, and a PIN made of those can never be typed on the PIN keypad.
                if (pv.isNotEmpty() && (pv.length != 4 || !pv.all { it in '0'..'9' })) {
                    pin.error = a.getString(R.string.error_pin)
                    return@setOnClickListener
                }
                val hash = when {
                    pv.isNotEmpty() -> Store.hashPin(pv)
                    removePin.isChecked -> null
                    else -> existing?.pinHash
                }
                val p = existing?.copy(name = n, pinHash = hash)
                    ?: UserProfile(UUID.randomUUID().toString(), n, hash, Store.nextColor(a))
                Store.upsertProfile(a, p)
                dialog.dismiss()
                onSaved(p)
            }
        }
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dialog.show()
    }

    /** Create ([existing] == null) or edit a web app. */
    fun editSite(a: Activity, existing: Site?, onSaved: (Site) -> Unit) {
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(a.dp(24), a.dp(8), a.dp(24), 0)
        }
        val name = EditText(a).apply {
            hint = a.getString(R.string.site_name_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setSingleLine()
            setText(existing?.name ?: "")
        }
        val url = EditText(a).apply {
            hint = "https://…"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
            setText(existing?.url ?: "")
        }
        box.addView(name)
        box.addView(url)

        val dialog = AlertDialog.Builder(a)
            .setTitle(if (existing == null) R.string.site_add else R.string.site_edit)
            .setView(box)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val u = Ui.normalizeUrl(url.text.toString())
                if (url.text.isBlank() || !URLUtil.isNetworkUrl(u) || Uri.parse(u).host.isNullOrEmpty()) {
                    url.error = a.getString(R.string.error_url)
                    return@setOnClickListener
                }
                val n = name.text.toString().trim().ifEmpty { Ui.hostOf(u) }
                val s = existing?.copy(name = n, url = u) ?: Site(UUID.randomUUID().toString(), n, u)
                Store.upsertSite(a, s)
                dialog.dismiss()
                onSaved(s)
            }
        }
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dialog.show()
    }
}
