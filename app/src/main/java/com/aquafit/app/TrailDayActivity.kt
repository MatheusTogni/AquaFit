package com.aquafit.app

import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Toast
import com.aquafit.app.WorkoutRunActivity.Companion.EXTRA_TRAIL_DAY
import com.aquafit.app.WorkoutRunActivity.Companion.EXTRA_TRAIL_KEY
import com.aquafit.app.data.Repository
import com.aquafit.app.data.RunDraft
import com.aquafit.app.data.Trail
import com.aquafit.app.data.TrailCatalog
import com.aquafit.app.data.TrailDay
import com.aquafit.app.data.TrailDayExercise
import com.aquafit.app.ui.BtnStyle
import com.aquafit.app.ui.Fmt
import com.aquafit.app.ui.OceanActivity
import com.aquafit.app.ui.Palette
import com.aquafit.app.ui.badge
import com.aquafit.app.ui.card
import com.aquafit.app.ui.confirm
import com.aquafit.app.ui.dp
import com.aquafit.app.ui.horizontal
import com.aquafit.app.ui.lp
import com.aquafit.app.ui.margins
import com.aquafit.app.ui.text

/** Missão de um dia da trilha: exercícios com instruções, ou o dia de recuperação. */
class TrailDayActivity : OceanActivity() {

    private val repo by lazy { Repository.get(this) }
    private lateinit var trail: Trail
    private lateinit var day: TrailDay
    private var bottomAdded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val t = TrailCatalog.find(intent.getStringExtra(EXTRA_TRAIL_KEY))
        val d = t?.day(intent.getIntExtra(EXTRA_TRAIL_DAY, 0))
        if (t == null || d == null) {
            finish()
            return
        }
        trail = t
        day = d
        setupScreen("Dia %02d".format(d.number), d.title)
    }

    override fun onResume() {
        super.onResume()
        if (::day.isInitialized) render()
    }

    private fun render() {
        content.removeAllViews()
        val progress = repo.trailProgress(trail.key)
        val doneAt = progress.doneDays[day.number]
        val available = progress.isAvailable(trail, day.number)
        val phase = trail.phase(day.phase)

        content.addView(card().apply {
            if (phase != null) {
                addView(text("FASE ${phase.number} · ${phase.title.uppercase()}", 12f, Palette.OCEAN, bold = true).apply { letterSpacing = 0.08f })
            }
            addView(text("Dia ${day.number} — ${day.title}", 20f, Palette.DEEP, bold = true), lp().margins(t = dp(4)))
            val description = day.description.ifBlank { phase?.goal.orEmpty() }
            if (description.isNotBlank()) addView(text(description, 14f, Palette.MUTED), lp().margins(t = dp(4)))
            val status = when {
                doneAt != null -> badge("✓ Concluído em ${Fmt.shortDate(doneAt)}", Palette.DONE_BG, Palette.OCEAN)
                available -> badge("▶ Missão disponível", Palette.SAND, 0xFFB35C00.toInt())
                else -> badge("🔒 Bloqueado: conclua os dias anteriores", 0xFFE6EDF2.toInt(), Palette.MUTED)
            }
            addView(status, lp(ViewGroup.LayoutParams.WRAP_CONTENT).margins(t = dp(10)))
        })

        if (day.isRest) {
            content.addView(card().apply {
                addView(text("🌴 Dia de recuperação", 18f, Palette.DEEP, bold = true))
                addView(
                    text(
                        "A recuperação também faz parte da evolução: é no descanso que os músculos se adaptam e ficam mais fortes. " +
                            "Hoje não há treino de força. Caminhada leve ou mobilidade são opcionais.",
                        14f, Palette.MUTED
                    ),
                    lp().margins(t = dp(6))
                )
            })
        } else {
            sectionTitle(if (day.exercises.size == 1) "EXERCÍCIO" else "EXERCÍCIOS")
            day.exercises.forEachIndexed { i, e -> content.addView(exerciseCard(i, e)) }
            content.addView(
                text(
                    "Termine as séries sentindo que conseguiria fazer mais 2 ou 3 repetições. Se sentir dor aguda, interrompa.",
                    12f, Palette.MUTED
                ),
                lp().margins(t = dp(8), l = dp(4), r = dp(4))
            )
        }

        // A barra inferior é montada uma vez; se o dia foi concluído (voltando da execução), a tela se fecha.
        if (available && !bottomAdded) {
            if (day.isRest) {
                addBottomButton("🌴 Concluir dia de recuperação", BtnStyle.PRIMARY) { completeRest() }
            } else {
                addBottomButton("🏄 Iniciar missão", BtnStyle.PRIMARY) { startMission() }
            }
            bottomAdded = true
        } else if (!available && bottomAdded) {
            finish()
        }
    }

    private fun exerciseCard(index: Int, e: TrailDayExercise) = card().apply {
        val m = e.movement
        if (day.exercises.size > 1) {
            addView(text("EXERCÍCIO ${index + 1}", 11f, Palette.MUTED, bold = true).apply { letterSpacing = 0.08f })
        }
        addView(text(m.name, 18f, Palette.DEEP, bold = true))
        addView(horizontal().apply {
            addView(badge("💪 ${m.muscleGroup}"))
            addView(badge("🎯 ${Fmt.trailTarget(e, day.circuit)}", Palette.SAND, 0xFFB35C00.toInt()), lp(ViewGroup.LayoutParams.WRAP_CONTENT).margins(l = dp(6)))
        }, lp().margins(t = dp(8)))
        if (e.note.isNotBlank()) addView(text("📝 ${e.note}", 14f, Palette.OCEAN), lp().margins(t = dp(10)))
        addView(label("Como fazer"), lp().margins(t = dp(10)))
        addView(text(m.instructions, 14f, Palette.TEXT))
        addView(label("⚠️ Cuidados"), lp().margins(t = dp(10)))
        addView(text(m.cautions, 14f, Palette.MUTED))
        m.easier?.let { alt ->
            addView(label("🌱 Alternativa mais fácil"), lp().margins(t = dp(10)))
            addView(text("${alt.name}: ${alt.howTo}", 14f, Palette.MUTED))
        }
    }

    private fun label(value: String) = text(value, 12f, Palette.MUTED, bold = true).apply { letterSpacing = 0.03f }

    private fun startMission() {
        val draft = RunDraft.load(this)
        val other = draft != null && !(draft.trailKey == trail.key && draft.trailDay == day.number)
        if (other) {
            confirm(
                "Outro treino em andamento",
                "Você tem \"${draft?.workoutName}\" em andamento. Descartar e iniciar esta missão?",
                "Descartar e iniciar"
            ) {
                RunDraft.clear(this)
                openRun()
            }
        } else {
            openRun()
        }
    }

    private fun openRun() {
        startActivity(
            Intent(this, WorkoutRunActivity::class.java)
                .putExtra(EXTRA_TRAIL_KEY, trail.key)
                .putExtra(EXTRA_TRAIL_DAY, day.number)
        )
    }

    private fun completeRest() {
        if (!repo.completeTrailDay(trail, day.number)) {
            Toast.makeText(this, "Este dia não está mais disponível.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        if (repo.trailProgress(trail.key).completed) {
            showTrailCompleted(trail) { finish() }
        } else {
            Toast.makeText(this, "Recuperação concluída 🌴 Dia ${day.number + 1} liberado", Toast.LENGTH_LONG).show()
            finish()
        }
    }
}
