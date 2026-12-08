package com.aquafit.app

import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.aquafit.app.MainActivity.Companion.EXTRA_WORKOUT_ID
import com.aquafit.app.data.Exercise
import com.aquafit.app.data.ExerciseMode
import com.aquafit.app.data.Repository
import com.aquafit.app.data.RunDraft
import com.aquafit.app.data.Session
import com.aquafit.app.data.SessionSet
import com.aquafit.app.data.Trail
import com.aquafit.app.data.TrailCatalog
import com.aquafit.app.data.TrailDay
import com.aquafit.app.data.TrailDayExercise
import com.aquafit.app.ui.BtnStyle
import com.aquafit.app.ui.Fmt
import com.aquafit.app.ui.INPUT_DECIMAL_SIGNED
import com.aquafit.app.ui.INPUT_INT
import com.aquafit.app.ui.OceanActivity
import com.aquafit.app.ui.Palette
import com.aquafit.app.ui.button
import com.aquafit.app.ui.card
import com.aquafit.app.ui.confirm
import com.aquafit.app.ui.dp
import com.aquafit.app.ui.dpf
import com.aquafit.app.ui.horizontal
import com.aquafit.app.ui.input
import com.aquafit.app.ui.lp
import com.aquafit.app.ui.margins
import com.aquafit.app.ui.rounded
import com.aquafit.app.ui.text

/**
 * Execução de um treino livre ou, com [EXTRA_TRAIL_KEY] e [EXTRA_TRAIL_DAY], de uma missão de trilha.
 * Os dois modos usam as mesmas linhas de série, o mesmo cronômetro e o mesmo rascunho ([RunDraft]).
 */
class WorkoutRunActivity : OceanActivity() {

    /** Uma linha de série na tela, com os campos que o usuário pode ajustar. */
    private class SetRow(
        val exercise: Exercise,
        val number: Int,
        val row: LinearLayout,
        val amount: EditText,
        /** Nulo na trilha, que usa peso corporal e elásticos. */
        val weight: EditText?,
        val check: CheckBox
    )

    private val repo by lazy { Repository.get(this) }
    private var ready = false
    private var workoutId = 0L
    private var runTitle = ""
    private val rows = mutableListOf<SetRow>()
    private var startedAt = 0L

    // Modo trilha
    private var trail: Trail? = null
    private var trailDay: TrailDay? = null
    /** Exercício sintético (id) → exercício do dia na trilha. */
    private val trailSpecs = HashMap<Long, TrailDayExercise>()
    private val easier = mutableSetOf<Long>()

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            updateHeader()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val trailKey = intent.getStringExtra(EXTRA_TRAIL_KEY)
        val exercises: List<Exercise>
        val draft: RunDraft?
        if (trailKey != null) {
            val dayNumber = intent.getIntExtra(EXTRA_TRAIL_DAY, 0)
            val t = TrailCatalog.find(trailKey)
            val day = t?.day(dayNumber)
            val saved = RunDraft.load(this)
            if (t == null || day == null || day.isRest || !repo.trailProgress(t.key).isAvailable(t, day.number)) {
                if (saved?.trailKey == trailKey && saved?.trailDay == dayNumber) RunDraft.clear(this)
                finish()
                return
            }
            trail = t
            trailDay = day
            runTitle = trailSessionName(day)
            exercises = day.exercises.mapIndexed { i, spec ->
                // Ids sintéticos (posição no dia), usados só na tela e no rascunho.
                val id = i + 1L
                trailSpecs[id] = spec
                Exercise(
                    id = id,
                    workoutId = 0,
                    position = i,
                    name = spec.movement.name,
                    sets = spec.sets,
                    mode = spec.movement.mode,
                    reps = spec.amount,
                    seconds = spec.amount,
                    notes = spec.note
                )
            }
            draft = saved?.takeIf { it.trailKey == t.key && it.trailDay == day.number }
            draft?.easier?.let { easier += it }
        } else {
            workoutId = intent.getLongExtra(EXTRA_WORKOUT_ID, 0L)
            val w = repo.workout(workoutId)
            exercises = w?.let { repo.exercises(it.id) }.orEmpty()
            if (w == null || exercises.isEmpty()) {
                val saved = RunDraft.load(this)
                if (saved != null && !saved.isTrail && saved.workoutId == workoutId) RunDraft.clear(this)
                finish()
                return
            }
            runTitle = w.name
            // Retoma o treino em andamento se o app foi fechado no meio dele.
            draft = RunDraft.load(this)?.takeIf { !it.isTrail && it.workoutId == w.id }
        }
        ready = true
        startedAt = draft?.startedAt ?: System.currentTimeMillis()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setupScreen(headerTitle(), "")
        trailDay?.let { day ->
            if (day.circuit && day.description.isNotBlank()) {
                content.addView(card().apply {
                    addView(text("🔁 Desafio em rodadas", 16f, Palette.DEEP, bold = true))
                    addView(text(day.description, 13f, Palette.MUTED), lp().margins(t = dp(4)))
                })
            }
        }
        exercises.forEach { content.addView(exerciseCard(it, draft)) }
        saveDraft()

        if (isTrail) {
            addBottomButton("Cancelar", BtnStyle.OUTLINE) { onBackPressed() }
            addBottomButton("🏁 Concluir dia", BtnStyle.PRIMARY) { finishTrailMission() }
        } else {
            addBottomButton("Cancelar", BtnStyle.OUTLINE) { onBackPressed() }
            addBottomButton("🏁 Finalizar", BtnStyle.PRIMARY) { finishWorkout() }
        }
    }

    private val isTrail: Boolean get() = trail != null

    private fun headerTitle() = if (isTrail) "🧭 $runTitle" else "🏄 $runTitle"

    override fun onResume() {
        super.onResume()
        if (ready) handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    private fun updateHeader() {
        val done = rows.count { it.check.isChecked }
        setHeader(headerTitle(), "⏱ ${Fmt.elapsed(System.currentTimeMillis() - startedAt)}  ·  $done/${rows.size} séries")
    }

    private fun saveDraft() {
        RunDraft.save(
            this,
            RunDraft(
                workoutId = workoutId,
                workoutName = runTitle,
                startedAt = startedAt,
                sets = rows.map {
                    RunDraft.SetState(it.exercise.id, it.number, it.amount.text.toString(), it.weight?.text?.toString().orEmpty(), it.check.isChecked)
                },
                trailKey = trail?.key,
                trailDay = trailDay?.number ?: 0,
                easier = easier.toSet()
            )
        )
    }

    /** Nome do exercício como vai para o histórico (a variação mais fácil, se escolhida). */
    private fun exerciseName(e: Exercise): String {
        val spec = trailSpecs[e.id] ?: return e.name
        val alt = spec.movement.easier
        return if (alt != null && e.id in easier) alt.name else spec.movement.name
    }

    private fun exerciseCard(e: Exercise, draft: RunDraft?) = card().apply {
        val spec = trailSpecs[e.id]
        val name = text(exerciseName(e), 18f, Palette.DEEP, bold = true)
        addView(name)
        val meta = if (spec != null) Fmt.trailTarget(spec, trailDay?.circuit == true) else Fmt.target(e)
        addView(text("Meta: $meta", 13f, Palette.OCEAN), lp().margins(t = dp(2)))
        if (e.notes.isNotBlank()) addView(text("📝 ${e.notes}", 13f, Palette.MUTED), lp().margins(t = dp(2)))
        val alt = spec?.movement?.easier
        if (spec != null && alt != null) addView(easierToggle(e, spec, alt.howTo, name))

        val unit = if (e.mode == ExerciseMode.REPS) "reps" else "seg"
        val setLabel = if (trailDay?.circuit == true) "Rodada" else "Série"
        addView(horizontal().apply {
            addView(text(setLabel, 12f, Palette.MUTED, bold = true), lp(dp(56)))
            addView(text(unit, 12f, Palette.MUTED, bold = true), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).margins(l = dp(4)))
            if (!isTrail) {
                addView(text("kg", 12f, Palette.MUTED, bold = true), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).margins(l = dp(8)))
            }
            addView(text("Feito", 12f, Palette.MUTED, bold = true).apply { gravity = Gravity.CENTER }, lp(dp(52)))
        }, lp().margins(t = dp(12), l = dp(8), r = dp(4)))

        for (n in 1..e.sets) addView(setRow(e, n, draft?.find(e.id, n)))
    }

    /** Alterna entre o movimento original e a variação mais fácil, sem tratar isso como fracasso. */
    private fun easierToggle(e: Exercise, spec: TrailDayExercise, howTo: String, name: TextView): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val how = text("🌱 $howTo", 13f, Palette.MUTED)
        lateinit var toggle: TextView
        fun refresh() {
            val on = e.id in easier
            name.text = exerciseName(e)
            how.visibility = if (on) View.VISIBLE else View.GONE
            toggle.text = if (on) "↩ Voltar para ${spec.movement.name}" else "🌱 Usar variação mais fácil"
        }
        toggle = button("", BtnStyle.GHOST) {
            if (!easier.remove(e.id)) easier += e.id
            refresh()
            saveDraft()
        }.apply {
            textSize = 14f
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        box.addView(how, lp().margins(t = dp(4)))
        box.addView(toggle, lp(ViewGroup.LayoutParams.WRAP_CONTENT).margins(t = dp(4)))
        refresh()
        return box
    }

    private fun setRow(e: Exercise, n: Int, saved: RunDraft.SetState?): LinearLayout {
        val done = saved?.done == true
        val row = horizontal().apply {
            setPadding(dp(8), dp(4), dp(4), dp(4))
            background = rounded(if (done) Palette.DONE_BG else 0x00000000, dpf(14f))
            layoutParams = lp().margins(t = dp(6))
        }
        val amountValue = if (e.mode == ExerciseMode.REPS) e.reps else e.seconds
        val amount = input("", saved?.amount ?: amountValue.toString(), INPUT_INT).apply { gravity = Gravity.CENTER }
        amount.addTextChangedListener(onEdit)
        val weight: EditText? = if (isTrail) null else {
            input("0", saved?.weight ?: if (e.weightKg != 0.0) Fmt.num(e.weightKg) else "", INPUT_DECIMAL_SIGNED).apply {
                gravity = Gravity.CENTER
                addTextChangedListener(onEdit)
            }
        }
        val check = CheckBox(this).apply {
            buttonTintList = ColorStateList.valueOf(Palette.TURQUOISE)
            scaleX = 1.3f
            scaleY = 1.3f
            isChecked = done
            setOnCheckedChangeListener { _, checked ->
                row.background = rounded(if (checked) Palette.DONE_BG else 0x00000000, dpf(14f))
                updateHeader()
                saveDraft()
            }
        }
        row.addView(text("$n", 16f, Palette.DEEP, bold = true), lp(dp(56)))
        row.addView(amount, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).margins(l = dp(4)))
        if (weight != null) row.addView(weight, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).margins(l = dp(8)))
        row.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER
            addView(check)
        }, lp(dp(52)))
        rows += SetRow(e, n, row, amount, weight, check)
        return row
    }

    private val onEdit = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable?) = saveDraft()
    }

    private fun finishWorkout() {
        val done = rows.count { it.check.isChecked }
        if (done == 0) {
            confirm("Nenhuma série marcada", "Salvar a sessão mesmo assim?", "Salvar") { save() }
        } else {
            save()
        }
    }

    private fun collectSets(): List<SessionSet> = rows.map { r ->
        val value = Fmt.parseInt(r.amount.text.toString()) ?: 0
        val isReps = r.exercise.mode == ExerciseMode.REPS
        SessionSet(
            exerciseName = exerciseName(r.exercise),
            setNumber = r.number,
            mode = r.exercise.mode,
            reps = if (isReps) value else 0,
            seconds = if (isReps) 0 else value,
            weightKg = r.weight?.let { Fmt.parseDouble(it.text.toString()) } ?: 0.0,
            done = r.check.isChecked
        )
    }

    private fun save() {
        repo.saveSession(
            Session(
                workoutId = workoutId,
                workoutName = runTitle,
                startedAt = startedAt,
                finishedAt = System.currentTimeMillis()
            ),
            collectSets()
        )
        RunDraft.clear(this)
        Toast.makeText(this, "Treino salvo no histórico 🌊", Toast.LENGTH_LONG).show()
        finish()
    }

    private fun finishTrailMission() {
        val done = rows.count { it.check.isChecked }
        if (done < rows.size) {
            confirm(
                "Concluir o dia?",
                "Ainda há séries sem marcar. Tudo bem reduzir as repetições ou usar a variação mais fácil: " +
                    "o importante é a execução correta. Concluir mesmo assim?",
                "Concluir dia"
            ) { saveTrailMission() }
        } else {
            saveTrailMission()
        }
    }

    private fun saveTrailMission() {
        val t = trail ?: return
        val day = trailDay ?: return
        val ok = repo.saveTrailMission(
            t,
            day.number,
            Session(
                workoutId = null,
                workoutName = runTitle,
                startedAt = startedAt,
                finishedAt = System.currentTimeMillis()
            ),
            collectSets()
        )
        RunDraft.clear(this)
        if (!ok) {
            Toast.makeText(this, "Este dia não está mais disponível.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        if (repo.trailProgress(t.key).completed) {
            showTrailCompleted(t) { finish() }
        } else {
            val next = t.day(day.number + 1)
            val msg = if (next != null) "Dia ${day.number} concluído! Dia ${next.number} liberado 🌊" else "Dia ${day.number} concluído 🌊"
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            finish()
        }
    }

    @Deprecated("Usado para confirmar antes de sair do treino")
    override fun onBackPressed() {
        if (!ready) {
            @Suppress("DEPRECATION")
            super.onBackPressed()
            return
        }
        val (dlgTitle, message) = if (isTrail) {
            "Sair da missão?" to "As séries marcadas não serão salvas e o dia continua disponível."
        } else {
            "Sair do treino?" to "As séries marcadas não serão salvas."
        }
        confirm(dlgTitle, message, "Sair") {
            RunDraft.clear(this)
            finish()
        }
    }

    companion object {
        const val EXTRA_TRAIL_KEY = "trail_key"
        const val EXTRA_TRAIL_DAY = "trail_day"

        /** Nome da missão no histórico, ex.: "Trilha · Dia 05 — Estabilidade". */
        fun trailSessionName(day: TrailDay) = "Trilha · Dia %02d — %s".format(day.number, day.title)
    }
}
