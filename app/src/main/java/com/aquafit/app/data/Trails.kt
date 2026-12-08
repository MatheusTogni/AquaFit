package com.aquafit.app.data

/** Variação mais fácil de um movimento: usá-la também conclui a missão. */
data class TrailEasier(val name: String, val howTo: String)

/** Movimento usado pelas trilhas, com as instruções para iniciantes. */
data class TrailMovement(
    val key: String,
    val name: String,
    val muscleGroup: String,
    val mode: ExerciseMode,
    val instructions: String,
    val cautions: String,
    val easier: TrailEasier? = null
)

/** Um exercício dentro de um dia: [amount] é repetições ou segundos, conforme o modo do movimento. */
data class TrailDayExercise(
    val movement: TrailMovement,
    val sets: Int,
    val amount: Int,
    /** Complemento da quantidade, como "por lado" ou "por perna". */
    val per: String? = null,
    /** Orientação específica deste dia. */
    val note: String = ""
)

data class TrailDay(
    val number: Int,
    val phase: Int,
    val title: String,
    val exercises: List<TrailDayExercise>,
    /** Descrição da missão do dia. */
    val description: String = "",
    /** Dia feito em rodadas (um de cada exercício, depois repete), como no desafio final. */
    val circuit: Boolean = false
) {
    val isRest: Boolean get() = exercises.isEmpty()
}

data class TrailPhase(val number: Int, val title: String, val goal: String)

data class Trail(
    val key: String,
    val title: String,
    val description: String,
    val durationDays: Int,
    val difficulty: String,
    val phases: List<TrailPhase>,
    val days: List<TrailDay>,
    /** Regras gerais mostradas na tela da trilha. */
    val guidance: List<String>,
    val completionMessage: String
) {
    fun day(number: Int): TrailDay? = days.firstOrNull { it.number == number }
    fun phase(number: Int): TrailPhase? = phases.firstOrNull { it.number == number }
}

/**
 * Progresso do usuário numa trilha (o que fica salvo no SQLite).
 * Os dias são liberados em sequência e não dependem da data: perder um dia não gera dívida.
 */
data class TrailProgress(
    val startedAt: Long?,
    val completedAt: Long?,
    /** Dia concluído → quando foi concluído. */
    val doneDays: Map<Int, Long>
) {
    val started: Boolean get() = startedAt != null
    val completed: Boolean get() = completedAt != null
    val completedCount: Int get() = doneDays.size

    fun isDone(day: Int): Boolean = day in doneDays

    /** Primeiro dia ainda não concluído (o único disponível), ou null se a trilha não começou ou acabou. */
    fun currentDay(trail: Trail): Int? =
        if (!started) null else trail.days.map { it.number }.sorted().firstOrNull { it !in doneDays }

    fun isAvailable(trail: Trail, day: Int): Boolean = currentDay(trail) == day
}

/** Trilhas disponíveis no app. A definição é fixa no código; só o progresso vai para o banco. */
object TrailCatalog {

    // ---------- Movimentos ----------

    private const val ANCHOR =
        "Use uma ancoragem própria para exercício, presa em porta firme e fechada no sentido que a impede de abrir " +
            "durante o movimento. Nunca prenda o elástico na maçaneta ou numa fresta improvisada."

    private const val BAND =
        "Confira se o elástico não tem rachaduras antes de usar. Ajuste a resistência escolhendo um elástico adequado " +
            "ou mudando a distância e a pegada; não é preciso unir vários elásticos."

    private val PUSH_UP = TrailMovement(
        key = "flexao",
        name = "Flexão tradicional",
        muscleGroup = "Peito e tríceps",
        mode = ExerciseMode.REPS,
        instructions = "Mãos no chão um pouco mais abertas que os ombros. Mantenha o corpo alinhado da cabeça aos pés, " +
            "desça o peito de forma controlada até perto do chão e empurre de volta.",
        cautions = "Não deixe o quadril cair nem subir demais. Cotovelos levemente voltados para trás, não abertos em 90°.",
        easier = TrailEasier(
            "Flexão inclinada",
            "Apoie as mãos numa superfície firme e estável (mesa, bancada ou degrau), mantendo o corpo alinhado."
        )
    )

    private val SQUAT = TrailMovement(
        key = "agachamento",
        name = "Agachamento livre",
        muscleGroup = "Pernas e glúteos",
        mode = ExerciseMode.REPS,
        instructions = "Pés na largura dos ombros. Leve o quadril para trás e para baixo como se fosse sentar, " +
            "com o peito aberto, e suba empurrando o chão.",
        cautions = "Mantenha os pés firmes no chão e não deixe os joelhos colapsarem para dentro.",
        easier = TrailEasier(
            "Agachamento com apoio",
            "Segure num apoio estável (batente, encosto firme) para ajudar no equilíbrio e na subida."
        )
    )

    private val ROW = TrailMovement(
        key = "remada",
        name = "Remada com elástico",
        muscleGroup = "Costas",
        mode = ExerciseMode.REPS,
        instructions = "Com o elástico ancorado na altura do tronco, segure as pontas com os braços estendidos. " +
            "Puxe em direção ao corpo, aproximando as escápulas, e controle a volta.",
        cautions = "$ANCHOR $BAND",
        easier = TrailEasier(
            "Remada com menos resistência",
            "Use um elástico mais leve ou dê um passo à frente para diminuir a tensão."
        )
    )

    private val PLANK = TrailMovement(
        key = "prancha",
        name = "Prancha frontal",
        muscleGroup = "Abdômen e core",
        mode = ExerciseMode.TIME,
        instructions = "Apoie os antebraços e as pontas dos pés, com o corpo em linha reta. " +
            "Mantenha o abdômen contraído e respire normalmente.",
        cautions = "Evite deixar o quadril cair ou subir demais. Pare se sentir dor na lombar.",
        easier = TrailEasier(
            "Prancha com joelhos apoiados",
            "Apoie os joelhos no chão, mantendo o tronco alinhado dos joelhos à cabeça."
        )
    )

    private val BRIDGE = TrailMovement(
        key = "elevacao_quadril",
        name = "Elevação de quadril",
        muscleGroup = "Glúteos e posteriores",
        mode = ExerciseMode.REPS,
        instructions = "Deitado de costas, joelhos dobrados e pés apoiados. Eleve o quadril contraindo os glúteos " +
            "até alinhar joelhos, quadril e ombros, e desça devagar.",
        cautions = "Não exagere na extensão da lombar no topo: a força vem dos glúteos."
    )

    private val CURL = TrailMovement(
        key = "rosca",
        name = "Rosca de bíceps com elástico",
        muscleGroup = "Bíceps",
        mode = ExerciseMode.REPS,
        instructions = "Pise no meio do elástico e segure as pontas com as palmas para frente. " +
            "Dobre os cotovelos levando as mãos em direção aos ombros e desça devagar.",
        cautions = "Mantenha os cotovelos junto ao corpo e não balance o tronco. $BAND",
        easier = TrailEasier(
            "Rosca com menos resistência",
            "Use um elástico mais leve ou afaste menos os pés para reduzir a tensão."
        )
    )

    private val DEAD_BUG = TrailMovement(
        key = "dead_bug",
        name = "Dead bug",
        muscleGroup = "Abdômen e core",
        mode = ExerciseMode.REPS,
        instructions = "Deitado de costas, braços para o teto e joelhos dobrados a 90°. Estenda um braço e a perna " +
            "oposta em direção ao chão, volte e troque de lado.",
        cautions = "Mantenha a lombar estável, encostada no chão, durante todo o movimento. Vá devagar."
    )

    private val CALF_RAISE = TrailMovement(
        key = "panturrilha",
        name = "Elevação de panturrilha",
        muscleGroup = "Panturrilhas",
        mode = ExerciseMode.REPS,
        instructions = "Em pé, suba na ponta dos pés o mais alto que conseguir, segure um instante e desça devagar.",
        cautions = "Faça o movimento completo e controlado, sem quicar.",
        easier = TrailEasier(
            "Elevação de panturrilha com apoio",
            "Segure numa parede ou apoio estável para manter o equilíbrio."
        )
    )

    private val TRICEPS = TrailMovement(
        key = "triceps",
        name = "Extensão de tríceps com elástico",
        muscleGroup = "Tríceps",
        mode = ExerciseMode.REPS,
        instructions = "Com o elástico ancorado em posição alta, fique de frente para a porta, cotovelos junto ao corpo " +
            "e dobrados. Estenda os braços para baixo e volte devagar.",
        cautions = "Mantenha os cotovelos parados e controlados. $ANCHOR",
        easier = TrailEasier(
            "Extensão de tríceps com menos resistência",
            "Use um elástico mais leve ou dê um passo em direção à porta."
        )
    )

    private val SHOULDER_PRESS = TrailMovement(
        key = "desenvolvimento",
        name = "Desenvolvimento de ombros com elástico",
        muscleGroup = "Ombros",
        mode = ExerciseMode.REPS,
        instructions = "Pise no elástico e segure as pontas na altura dos ombros. Empurre as mãos para cima " +
            "até estender os braços e desça devagar.",
        cautions = "Não arqueie excessivamente a lombar: mantenha o abdômen firme. $BAND",
        easier = TrailEasier(
            "Desenvolvimento com resistência menor",
            "Use um elástico mais leve ou pise mais perto da ponta para reduzir a tensão."
        )
    )

    private val PULL_APART = TrailMovement(
        key = "abertura_elastico",
        name = "Abertura de elástico",
        muscleGroup = "Costas e ombros",
        mode = ExerciseMode.REPS,
        instructions = "Segure o elástico à frente do corpo, braços estendidos na altura dos ombros. " +
            "Afaste as mãos abrindo os braços e volte devagar.",
        cautions = "Mantenha os ombros baixos e controlados, sem encolher. $BAND",
        easier = TrailEasier(
            "Abertura com menos resistência",
            "Segure o elástico com as mãos mais afastadas ou use um elástico mais leve."
        )
    )

    private val SIDE_PLANK = TrailMovement(
        key = "prancha_lateral",
        name = "Prancha lateral",
        muscleGroup = "Oblíquos e core",
        mode = ExerciseMode.TIME,
        instructions = "De lado, apoie o antebraço sob o ombro e as laterais dos pés. Eleve o quadril e mantenha o " +
            "corpo em linha reta. Depois troque de lado.",
        cautions = "Não deixe o quadril cair. Cotovelo alinhado logo abaixo do ombro.",
        easier = TrailEasier(
            "Prancha lateral com joelhos apoiados",
            "Dobre os joelhos e apoie-os no chão, mantendo o tronco alinhado."
        )
    )

    private val REVERSE_LUNGE = TrailMovement(
        key = "avanco_tras",
        name = "Avanço para trás",
        muscleGroup = "Pernas e glúteos",
        mode = ExerciseMode.REPS,
        instructions = "Em pé, dê um passo para trás e desça até os dois joelhos ficarem perto de 90°. " +
            "Empurre com a perna da frente para voltar. Complete as repetições de uma perna e troque.",
        cautions = "Mantenha o tronco firme e o joelho da frente alinhado com o pé.",
        easier = TrailEasier(
            "Avanço para trás com apoio",
            "Segure num apoio estável para manter o equilíbrio."
        )
    )

    /** Todos os movimentos, sem cópias: cada dia referencia um destes. */
    val movements: List<TrailMovement> = listOf(
        PUSH_UP, SQUAT, ROW, PLANK, BRIDGE, CURL, DEAD_BUG,
        CALF_RAISE, TRICEPS, SHOULDER_PRESS, PULL_APART, SIDE_PLANK, REVERSE_LUNGE
    )

    // ---------- Fundamentos da Calistenia ----------

    const val CALISTHENICS = "calistenia_fundamentos"

    private fun ex(m: TrailMovement, sets: Int, amount: Int, per: String? = null, note: String = "") =
        TrailDayExercise(m, sets, amount, per, note)

    private fun rest(number: Int, phase: Int) = TrailDay(
        number, phase, "Recuperação", emptyList(),
        "Não realizar treino de força. Caminhada leve ou mobilidade são opcionais."
    )

    private val calisthenics = Trail(
        key = CALISTHENICS,
        title = "Fundamentos da Calistenia",
        description = "Desenvolva força e resistência em 30 dias.",
        durationDays = 30,
        difficulty = "Iniciante",
        phases = listOf(
            TrailPhase(1, "Conhecendo os movimentos", "Apresentar os movimentos básicos sem sobrecarregar o iniciante."),
            TrailPhase(2, "Construindo resistência", "Aumentar gradualmente o volume e introduzir exercícios complementares."),
            TrailPhase(3, "Combinando movimentos", "Começar a trabalhar mais de um grupo muscular na mesma missão."),
            TrailPhase(4, "Consolidando a evolução", "Combinar os movimentos aprendidos e concluir a trilha com uma avaliação prática.")
        ),
        days = listOf(
            // Fase 1 — Conhecendo os movimentos
            TrailDay(1, 1, "Primeiro movimento", listOf(
                ex(PUSH_UP, 3, 5, note = "Mantenha o corpo alinhado e realize o movimento de forma controlada.")
            )),
            TrailDay(2, 1, "Pernas em movimento", listOf(
                ex(SQUAT, 3, 10, note = "Mantenha os pés firmes no chão e evite que os joelhos colapsem para dentro.")
            )),
            TrailDay(3, 1, "Conhecendo as costas", listOf(
                ex(ROW, 3, 10, note = "Ancore o elástico num ponto apropriado na altura do tronco, puxe em direção ao corpo e controle a volta.")
            )),
            rest(4, 1),
            TrailDay(5, 1, "Estabilidade", listOf(
                ex(PLANK, 3, 15, note = "Mantenha o abdômen contraído e evite deixar o quadril cair.")
            )),
            TrailDay(6, 1, "Fortalecendo o quadril", listOf(
                ex(BRIDGE, 3, 10, note = "Eleve o quadril contraindo os glúteos, sem exagerar na extensão da lombar.")
            )),
            TrailDay(7, 1, "Repetindo para evoluir", listOf(
                ex(PUSH_UP, 3, 5, note = "Repita o movimento do primeiro dia e observe se a execução está mais confortável.")
            )),

            // Fase 2 — Construindo resistência
            TrailDay(8, 2, "Braços", listOf(
                ex(CURL, 2, 10, note = "Apoie o elástico sob os pés e flexione os cotovelos, sem balançar o tronco.")
            )),
            rest(9, 2),
            TrailDay(10, 2, "Pernas mais fortes", listOf(ex(SQUAT, 3, 12))),
            TrailDay(11, 2, "Costas", listOf(ex(ROW, 3, 12))),
            TrailDay(12, 2, "Evoluindo nas flexões", listOf(
                ex(PUSH_UP, 3, 6, note = "Se necessário, utilize a versão inclinada.")
            )),
            TrailDay(13, 2, "Controle abdominal", listOf(
                ex(DEAD_BUG, 2, 8, "por lado", note = "Mantenha a lombar estável enquanto movimenta braço e perna opostos.")
            )),
            rest(14, 2),

            // Fase 3 — Combinando movimentos
            TrailDay(15, 3, "Pernas completas", listOf(ex(SQUAT, 3, 12), ex(CALF_RAISE, 2, 12))),
            TrailDay(16, 3, "Costas e braços", listOf(ex(ROW, 3, 12), ex(CURL, 2, 10))),
            TrailDay(17, 3, "Peito e tríceps", listOf(
                ex(PUSH_UP, 3, 6),
                ex(TRICEPS, 2, 10, note = "Use ancoragem apropriada em posição alta e mantenha os cotovelos controlados.")
            )),
            TrailDay(18, 3, "Quadril e panturrilhas", listOf(ex(BRIDGE, 3, 12), ex(CALF_RAISE, 2, 12))),
            rest(19, 3),
            TrailDay(20, 3, "Ombros e abdômen", listOf(
                ex(SHOULDER_PRESS, 2, 8, note = "Apoie o elástico sob os pés e empurre as mãos para cima, sem arquear excessivamente a lombar."),
                ex(DEAD_BUG, 2, 8, "por lado")
            )),
            TrailDay(21, 3, "Pernas e glúteos", listOf(ex(SQUAT, 3, 15), ex(BRIDGE, 3, 12))),
            TrailDay(22, 3, "Fortalecendo as costas", listOf(
                ex(ROW, 3, 12),
                ex(PULL_APART, 2, 12, note = "Segure o elástico à frente do corpo e afaste as mãos, mantendo os ombros controlados.")
            )),
            TrailDay(23, 3, "Peito e estabilidade", listOf(ex(PUSH_UP, 3, 7), ex(SIDE_PLANK, 2, 15, "por lado"))),

            // Fase 4 — Consolidando a evolução
            rest(24, 4),
            TrailDay(25, 4, "Pernas e equilíbrio", listOf(
                ex(REVERSE_LUNGE, 2, 8, "por perna", note = "Use apoio estável se necessário para manter o equilíbrio."),
                ex(CALF_RAISE, 2, 15)
            )),
            TrailDay(26, 4, "Costas, braços e abdômen", listOf(
                ex(ROW, 3, 12), ex(CURL, 2, 12), ex(DEAD_BUG, 2, 8, "por lado")
            )),
            TrailDay(27, 4, "Peito, ombros e tríceps", listOf(
                ex(PUSH_UP, 3, 8), ex(SHOULDER_PRESS, 2, 8), ex(TRICEPS, 2, 10)
            )),
            TrailDay(28, 4, "Corpo inteiro", listOf(
                ex(SQUAT, 3, 15), ex(BRIDGE, 3, 15), ex(PLANK, 3, 20)
            )),
            rest(29, 4),
            TrailDay(
                30, 4, "Conclusão da jornada",
                listOf(ex(PUSH_UP, 2, 5), ex(SQUAT, 2, 10), ex(ROW, 2, 10), ex(BRIDGE, 2, 10), ex(PLANK, 2, 20)),
                description = "Desafio de corpo inteiro: realize duas rodadas da sequência, fazendo um exercício de cada " +
                    "vez na ordem e depois repetindo. Descanse entre os exercícios sempre que necessário. " +
                    "Não é um teste de velocidade ou de força máxima: a intenção é executar a sequência com boa técnica.",
                circuit = true
            )
        ),
        guidance = listOf(
            "Termine cada série sentindo que conseguiria fazer mais 2 ou 3 repetições. Não vá até a falha.",
            "Priorize a execução correta e descanse entre as séries o suficiente para manter a técnica.",
            "Não conseguiu completar? Reduza as repetições ou use a variação mais fácil. Adaptar não é fracasso.",
            "Se sentir dor aguda, interrompa o exercício.",
            "Os dias de recuperação fazem parte da trilha e contam como concluídos.",
            "Perdeu um dia? Continue de onde parou, sem compensar o treino perdido."
        ),
        completionMessage = "Você concluiu os 30 dias de Fundamentos da Calistenia! 🏆\n\n" +
            "Força, resistência e, principalmente, constância: você construiu uma rotina de treinos. " +
            "Continue treinando: monte seus treinos livres com os movimentos que aprendeu e aumente as " +
            "repetições aos poucos, sempre com boa técnica."
    )

    val all: List<Trail> = listOf(calisthenics)

    fun find(key: String?): Trail? = all.firstOrNull { it.key == key }
}
