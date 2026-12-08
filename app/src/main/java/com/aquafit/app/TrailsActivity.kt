package com.aquafit.app

import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import com.aquafit.app.data.Repository
import com.aquafit.app.data.Trail
import com.aquafit.app.data.TrailCatalog
import com.aquafit.app.ui.BtnStyle
import com.aquafit.app.ui.Fmt
import com.aquafit.app.ui.OceanActivity
import com.aquafit.app.ui.Palette
import com.aquafit.app.ui.badge
import com.aquafit.app.ui.button
import com.aquafit.app.ui.card
import com.aquafit.app.ui.confirm
import com.aquafit.app.ui.dp
import com.aquafit.app.ui.horizontal
import com.aquafit.app.ui.lp
import com.aquafit.app.ui.margins
import com.aquafit.app.ui.text

/** Tela inicial de Trilhas: jornadas guiadas, separadas dos treinos livres. */
class TrailsActivity : OceanActivity() {

    private val repo by lazy { Repository.get(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen("Trilhas 🧭", "Jornadas guiadas, um dia de cada vez")
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        content.removeAllViews()
        TrailCatalog.all.forEach { content.addView(trailCard(it)) }
    }

    private fun trailCard(t: Trail) = card().apply {
        val progress = repo.trailProgress(t.key)
        addView(text(t.title, 19f, Palette.DEEP, bold = true))
        addView(text(t.description, 14f, Palette.MUTED), lp().margins(t = dp(2)))
        addView(horizontal().apply {
            addView(badge("🗓 ${t.durationDays} dias"))
            addView(badge("🌱 ${t.difficulty}", Palette.SAND, 0xFFB35C00.toInt()), lp(ViewGroup.LayoutParams.WRAP_CONTENT).margins(l = dp(6)))
        }, lp().margins(t = dp(10)))

        val status = when {
            progress.completed -> "🏆 Concluída em ${Fmt.shortDate(progress.completedAt ?: 0L)}"
            progress.started -> "${progress.completedCount} de ${t.durationDays} dias concluídos"
            else -> null
        }
        if (status != null) addView(text(status, 14f, Palette.OCEAN, bold = true), lp().margins(t = dp(10)))

        val label = when {
            progress.completed -> "Ver trilha"
            progress.started -> "Continuar"
            else -> "Iniciar trilha"
        }
        val style = if (progress.completed) BtnStyle.SECONDARY else BtnStyle.PRIMARY
        addView(button(label, style) {
            if (progress.started) open(t) else confirmStart(t)
        }, lp().margins(t = dp(14)))
        setOnClickListener { if (progress.started) open(t) else confirmStart(t) }
    }

    private fun confirmStart(t: Trail) {
        confirm(
            "Iniciar ${t.title}?",
            "São ${t.durationDays} dias em sequência, com dias de recuperação no meio. " +
                "Cada dia é liberado quando você conclui o anterior, sem data marcada: " +
                "se perder um dia, é só continuar de onde parou.",
            "Iniciar"
        ) {
            repo.startTrail(t.key)
            open(t)
        }
    }

    private fun open(t: Trail) {
        startActivity(Intent(this, TrailActivity::class.java).putExtra(WorkoutRunActivity.EXTRA_TRAIL_KEY, t.key))
    }
}
