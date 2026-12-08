package com.aquafit.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Treino em andamento salvo no aparelho, para retomar se o app for fechado no meio.
 * Numa missão de trilha, [trailKey] e [trailDay] dizem qual dia está em execução e [workoutId] fica 0.
 */
data class RunDraft(
    val workoutId: Long,
    val workoutName: String,
    val startedAt: Long,
    val sets: List<SetState>,
    val trailKey: String? = null,
    val trailDay: Int = 0,
    /** Exercícios (id) em que o usuário escolheu a variação mais fácil. */
    val easier: Set<Long> = emptySet()
) {
    /** Estado de uma série como estava na tela (textos crus, para voltar exatamente igual). */
    data class SetState(val exerciseId: Long, val number: Int, val amount: String, val weight: String, val done: Boolean)

    val isTrail: Boolean get() = trailKey != null

    fun find(exerciseId: Long, number: Int): SetState? = sets.firstOrNull { it.exerciseId == exerciseId && it.number == number }

    companion object {
        private const val PREFS = "run_draft"
        private const val KEY = "draft"

        private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        fun load(context: Context): RunDraft? {
            val raw = prefs(context).getString(KEY, null) ?: return null
            return try {
                val o = JSONObject(raw)
                val arr = o.getJSONArray("sets")
                // Campos da trilha são opcionais: rascunhos salvos por versões antigas continuam válidos.
                val easierArr = o.optJSONArray("easier")
                RunDraft(
                    workoutId = o.getLong("workoutId"),
                    workoutName = o.getString("workoutName"),
                    startedAt = o.getLong("startedAt"),
                    sets = List(arr.length()) { i ->
                        val s = arr.getJSONObject(i)
                        SetState(s.getLong("exerciseId"), s.getInt("number"), s.getString("amount"), s.getString("weight"), s.getBoolean("done"))
                    },
                    trailKey = if (o.has("trailKey")) o.getString("trailKey") else null,
                    trailDay = o.optInt("trailDay", 0),
                    easier = if (easierArr == null) emptySet() else List(easierArr.length()) { easierArr.getLong(it) }.toSet()
                )
            } catch (e: Exception) {
                null
            }
        }

        fun save(context: Context, draft: RunDraft) {
            val arr = JSONArray()
            draft.sets.forEach { s ->
                arr.put(
                    JSONObject()
                        .put("exerciseId", s.exerciseId)
                        .put("number", s.number)
                        .put("amount", s.amount)
                        .put("weight", s.weight)
                        .put("done", s.done)
                )
            }
            val o = JSONObject()
                .put("workoutId", draft.workoutId)
                .put("workoutName", draft.workoutName)
                .put("startedAt", draft.startedAt)
                .put("sets", arr)
            if (draft.trailKey != null) {
                o.put("trailKey", draft.trailKey)
                o.put("trailDay", draft.trailDay)
                o.put("easier", JSONArray().apply { draft.easier.forEach { put(it) } })
            }
            prefs(context).edit().putString(KEY, o.toString()).apply()
        }

        fun clear(context: Context) {
            prefs(context).edit().remove(KEY).apply()
        }
    }
}
