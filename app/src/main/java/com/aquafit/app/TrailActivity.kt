package com.aquafit.app

import android.app.Activity
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Toast
import com.aquafit.app.WorkoutRunActivity.Companion.EXTRA_TRAIL_DAY
import com.aquafit.app.WorkoutRunActivity.Companion.EXTRA_TRAIL_KEY
import com.aquafit.app.data.Repository
import com.aquafit.app.data.Trail
import com.aquafit.app.data.TrailCatalog
import com.aquafit.app.data.TrailDay
import com.aquafit.app.data.TrailProgress
import com.aquafit.app.ui.BtnStyle
import com.aquafit.app.ui.Fmt
import com.aquafit.app.ui.OceanActivity
import com.aquafit.app.ui.Palette
import com.aquafit.app.ui.badge
import com.aquafit.app.ui.button
import com.aquafit.app.ui.card
import com.aquafit.app.ui.dialogBuilder
import com.aquafit.app.ui.dp
import com.aquafit.app.ui.dpf
import com.aquafit.app.ui.horizontal
import com.aquafit.app.ui.lp
import com.aquafit.app.ui.margins
import com.aquafit.app.ui.pressScale
import com.aquafit.app.ui.ripple
import com.aquafit.app.ui.rounded
import com.aquafit.app.ui.text
import com.aquafit.app.ui.vertical

/** Progresso de uma trilha: contagem de dias e calendário dos 30 dias, agrupado por fase. */
class TrailActivity : OceanActivity() {

    private val repo by lazy { Repository.get(this) }
    private lateinit var trail: Trail

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val t = TrailCatalog.find(intent.getStringExtra(EXTRA_TRAIL_KEY))
        if (t == null) {
            finish()
            return
        }
        trail = t
        setupScreen(t.title, "")
    }

    override fun onResume() {
        super.onResume()
        if (::trail.isInitialized) render()
    }

    private fun render() {
        content.removeAllViews()
        val progress = repo.trailProgress(trail.key)
        if (!progress.started) repo.startTrail(trail.key)
        val p = if (progress.started) progress else repo.trailProgress(trail.key)
        val total = trail.days.size
        setHeader(trail.title, "${p.completedCount} de $total dias concluídos")

        content.addView(summaryCard(p, total))
        content.addView(legend(), lp().margins(t = dp(4), b = dp(2)))

        trail.phases.forEach { phase ->
            val days = trail.days.filter { it.phase == phase.number }
            if (days.isEmpty()) return@forEach
            sectionTitle("FASE ${phase.number} · ${phase.title.uppercase()}")
            hint(phase.goal)
            content.addView(calendar(days, p))
        }

        sectionTitle("ORIENTAÇÕES")
        content.addView(card().apply {
            trail.guidance.forEachIndexed { i, line ->
                addView(text("• $line", 14f, Palette.MUTED), lp().margins(t = if (i == 0) 0 else dp(6)))
            }
        })
    }

    private fun summaryCard(p: TrailProgress, total: Int) = card().apply {
        addView(text("${p.completedCount} de $total dias concluídos", 18f, Palette.DEEP, bold = true))
        addView(progressBar(p.completedCount, total), lp(height = dp(12)).margins(t = dp(10)))
        val current = p.currentDay(trail)?.let { trail.day(it) }
        when {
            p.completed -> {
                addView(text("🏆 Trilha concluída em ${Fmt.shortDate(p.completedAt ?: 0L)}", 15f, Palette.OCEAN, bold = true), lp().margins(t = dp(12)))
                addView(text("Continue treinando com os movimentos que você aprendeu.", 13f, Palette.MUTED), lp().margins(t = dp(2)))
            }
            current != null -> {
                val label = if (current.isRest) "🌴 Dia ${current.number}: recuperação" else "▶ Dia ${current.number}: ${current.title}"
                addView(text("Próxima missão", 12f, Palette.MUTED, bold = true), lp().margins(t = dp(12)))
                addView(button(label, BtnStyle.PRIMARY) { openDay(current) }, lp().margins(t = dp(6)))
            }
        }
    }

    private fun progressBar(done: Int, total: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        background = rounded(Palette.SKY, dpf(6f))
        addView(View(context).apply { background = rounded(Palette.TURQUOISE, dpf(6f)) }, lp(0, ViewGroup.LayoutParams.MATCH_PARENT, done.toFloat()))
        addView(View(context), lp(0, ViewGroup.LayoutParams.MATCH_PARENT, (total - done).toFloat()))
    }

    private fun legend() = horizontal().apply {
        val items = listOf(
            Triple("✓ Concluído", Palette.TURQUOISE, Palette.WHITE),
            Triple("▶ Atual", Palette.CORAL, Palette.WHITE),
            Triple("🔒 Bloqueado", LOCKED_BG, Palette.MUTED),
            Triple("🌴 Recuperação", Palette.SAND_DARK, 0xFFB35C00.toInt())
        )
        items.forEachIndexed { i, (label, bg, fg) ->
            addView(badge(label, bg, fg).apply { textSize = 11f }, lp(ViewGroup.LayoutParams.WRAP_CONTENT).margins(l = if (i == 0) 0 else dp(4)))
        }
    }

    /** Grade de dias de uma fase, 7 por linha como uma semana. */
    private fun calendar(days: List<TrailDay>, p: TrailProgress) = card().apply {
        setPadding(dp(10), dp(12), dp(10), dp(12))
        days.chunked(COLUMNS).forEachIndexed { r, week ->
            val row = horizontal()
            for (i in 0 until COLUMNS) {
                val day = week.getOrNull(i)
                val cell = if (day != null) dayCell(day, p) else View(context)
                row.addView(cell, lp(0, dp(58), 1f).margins(l = dp(3), r = dp(3)))
            }
            addView(row, lp().margins(t = if (r == 0) 0 else dp(6)))
        }
    }

    private fun dayCell(day: TrailDay, p: TrailProgress) = vertical().apply {
        gravity = Gravity.CENTER
        val done = p.isDone(day.number)
        val current = p.isAvailable(trail, day.number)
        val (bg, fg, icon) = when {
            done -> Triple(Palette.TURQUOISE, Palette.WHITE, if (day.isRest) "🌴✓" else "✓")
            current -> Triple(Palette.CORAL, Palette.WHITE, if (day.isRest) "🌴" else "▶")
            day.isRest -> Triple(Palette.SAND_DARK, 0xFFB35C00.toInt(), "🌴")
            else -> Triple(LOCKED_BG, Palette.MUTED, "🔒")
        }
        background = if (current) {
            ripple(GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Palette.CORAL, Palette.CORAL_DEEP)).apply {
                cornerRadius = dpf(14f)
            })
        } else {
            ripple(rounded(bg, dpf(14f)), 0x3300B4D8)
        }
        addView(text("${day.number}", 17f, fg, bold = true).apply { gravity = Gravity.CENTER }, lp())
        addView(text(icon, 11f, fg, bold = true).apply { gravity = Gravity.CENTER }, lp())
        contentDescription = "Dia ${day.number}"
        stateListAnimator = pressScale()
        setOnClickListener {
            if (done || current) {
                openDay(day)
            } else {
                val next = p.currentDay(trail)
                Toast.makeText(this@TrailActivity, "Conclua o dia $next para avançar 🔒", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun openDay(day: TrailDay) {
        startActivity(
            Intent(this, TrailDayActivity::class.java)
                .putExtra(EXTRA_TRAIL_KEY, trail.key)
                .putExtra(EXTRA_TRAIL_DAY, day.number)
        )
    }

    companion object {
        private const val COLUMNS = 7
        private val LOCKED_BG = 0xFFE6EDF2.toInt()
    }
}

/** Mensagem de conclusão da trilha, com incentivo para continuar treinando. */
fun Activity.showTrailCompleted(trail: Trail, onClose: () -> Unit) {
    dialogBuilder()
        .setTitle("Trilha concluída 🏆")
        .setMessage(trail.completionMessage)
        .setCancelable(false)
        .setPositiveButton("Continuar treinando") { _, _ -> }
        .setOnDismissListener { onClose() }
        .show()
}
