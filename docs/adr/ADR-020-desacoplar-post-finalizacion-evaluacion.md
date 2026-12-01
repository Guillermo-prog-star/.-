# ADR-020: Desacoplar los efectos posteriores a `EvaluationService.finalize()` (evento después del commit y pipeline de pasos)

## Estado

Aprobado y aplicado: cortes **A** y **B** el 2026-11-16, corte **C** el 2026-11-22 (después de resolver V1). Un primer intento de corte C con savepoint por paso se descartó (ver "Alternativa descartada").

## Contexto

`EvaluationService` es el motor del ICF. Una medición del 2026-11-16 sobre
`backend/src/main/java` lo ubica como el servicio de dominio con más
dependencias inyectadas: **27** (el siguiente, `ContextSynthesizer`, tiene 20)
y 637 líneas.

`finalize()` ejecuta, dentro de **una sola transacción**, tres trabajos: persistir
el diagnóstico, ejecutar el motor de reglas (IF-CIS/IF-REE/IF-ALT) y disparar
más de una docena de efectos secundarios (`processPostFinalization`): snapshot de
riesgo, sincronización longitudinal, hito, misiones, memoria cognitiva,
habilidades, grafo de identidad, narrativa, reflexión, analítica, notificación y
evento `evaluation.completed`.

### Lo que ya existe (verificado en el código antes de diseñar)

| Hecho | Evidencia |
|---|---|
| 27 dependencias inyectadas | `EvaluationService.java:54-80` |
| `aiService` y `planGenerationService` no se invocan (0 usos) | grep sobre el archivo |
| No existe `channelTransacted` en el backend: `rabbitTemplate.convertAndSend` sale en el acto, antes del commit de `finalize()` | grep en `backend/src/main/java` |
| El consumidor del evento resuelve la evaluación con `findById(evaluationId).orElseThrow(EVALUATION_NOT_FOUND)` | `PlanGenerationService.java:108` |
| El patrón correcto ya existe en el proyecto: `TransactionSynchronization.afterCommit` | `TaskEvidenceService.java:108` |
| Los 13 colaboradores tienen métodos `@Transactional` (REQUIRED): se unen a la transacción de `finalize()` | grep; método exacto confirmado en `FamilySkillEngine.analyze` (l. 54) |
| No hay dependencia circular: solo 3 controladores y `SentinelSimulationService` inyectan `EvaluationService` | grep |
| `FamilyIcfRecalculatedEvent` solo lo publica `CrisisServiceImpl`; la evaluación llama directo a `syncFromSnapshot` | grep |
| Hay 3 clases de test sobre el servicio; una sola assertion depende de un colaborador a mover (`EvaluationServiceConsciousTest:127`) | lectura de los tests |

### Lo que falla

1. **Evento antes del commit.** El consumidor puede ejecutarse antes de que la
   evaluación exista para otra transacción (carrera). Además el evento sale
   aunque la transacción termine en rollback: queda un evento de una evaluación
   que no existe.
2. **Aislamiento aparente.** Los `catch (Exception)` prometen "no bloqueante",
   pero un colaborador `@Transactional` que lanza marca la transacción compartida
   como `rollback-only`; el commit de `finalize()` lanzaría
   `UnexpectedRollbackException`. **Observada contra MySQL real el 2026-11-22**
   con un test de reproducción: el commit lanzaba y se perdía todo, incluidos
   los pasos sanos y el propio diagnóstico. **Resuelta en el corte C**; el mismo
   test, con las aserciones invertidas, es hoy `PostFinalizationIsolationIntegrationTest`.
3. **Clase de Dios.** Agregar un efecto obliga a editar `EvaluationService`; 27
   mocks encarecen su test.
4. **Higiene.** 2 dependencias muertas; `"RISK_ALGO_V1"` repetido; un comentario
   (l. 257–260) afirma "sin @Transactional" sobre un método que sí lo tiene.

## Decisión

### Corte A — Evento después del commit

- Nueva utilidad `common.event.AfterCommit.run(Runnable)`: registra la acción como
  `afterCommit` cuando hay sincronización transaccional activa; si no la hay, la
  ejecuta de inmediato (compatible con tests unitarios y con llamadas sin
  transacción).
- `EvaluationService` publica `evaluation.completed` mediante `AfterCommit`.
  Sigue siendo no bloqueante: un fallo de publicación se registra y no se
  propaga.
- Se eliminan `AiService` y `PlanGenerationService` (inyectados, nunca usados).

### Corte B — Pipeline de pasos post-finalización

- `PostFinalizationStep` (nombre + `execute(ctx)`), `PostFinalizationContext`
  (evaluación, resultado del algoritmo —`null` en simulación— y `riskLevel`
  propagable) y `PostFinalizationPipeline`, que ejecuta los pasos en orden
  (`@Order`) y aísla cada fallo con el mismo `try/catch` no bloqueante de hoy.
- Cada bloque actual de `processPostFinalization` pasa a un paso con el mismo
  cuerpo, **en el mismo orden y en la misma transacción**. `riskLevel` se
  propaga por el contexto, como hoy.
- Orden: 10 riesgo + sincronización longitudinal · 20 hito · 30 misiones de
  diagnóstico · 40 memoria · 50 habilidades · 60 grafo de identidad · 70
  narrativa · 80 reflexión · 90 analítica de progreso · 100 notificación · 110
  evento `evaluation.completed`.
- `EvaluationService` queda con 14 dependencias (27 − 2 muertas − 12 que se
  mudan + el pipeline).

### Corte C — Pasos después del commit, una transacción por paso (2026-11-22)

- `PostFinalizationPipeline.run(ctx)` ya no ejecuta nada: registra **un único**
  `afterCommit` (vía `AfterCommit`). Si `finalize()` hace rollback, ningún paso
  corre.
- Tras el commit, cada paso corre en su propia transacción
  `PROPAGATION_REQUIRES_NEW`. Si un paso falla, se revierte solo su
  transacción. El diagnóstico ya está confirmado y los pasos siguientes
  corren igual. El pipeline nunca propaga una excepción, porque desde
  `afterCommit` llegaría al cliente como error de una operación que sí ocurrió.
- Cada paso recibe la evaluación **recargada por id** dentro de su transacción
  (`PostFinalizationContext.bindEvaluation`, package-private). Ya no hay
  problema de FK, porque la evaluación ya está confirmada. Tampoco
  `LazyInitializationException` sobre la entidad desasociada.
- La garantía "después del commit" sube de `CompletedEventStep` al pipeline y
  vale para los 11 pasos. `CompletedEventStep` publica directamente, sin
  `AfterCommit` propio.
- El `afterCommit` corre en el hilo de la petición, antes de responder: el
  cliente ve lo mismo que antes (V1). No hay `@Async`.

## Criterios de aceptación

- **AC1.** Si `finalize()` hace rollback, no se publica `evaluation.completed`.
- **AC2.** Con commit exitoso, el evento se publica exactamente una vez y
  después del commit; antes del commit no se publica.
- **AC3.** El orden de los pasos y el `riskLevel` propagado a notificación y
  evento son idénticos a los de hoy (test con `InOrder`).
- **AC4.** `EvaluationService` queda con 14 dependencias o menos y sin
  `AiService` ni `PlanGenerationService`.
- **AC5.** Cada paso nuevo tiene su test; el umbral de líneas de JaCoCo (65 %)
  se mantiene.
- **AC6.** Agregar un efecto es agregar una clase, sin tocar `EvaluationService`.
- **AC7 (corte C).** Si un paso falla entre dos sanos, el commit de `finalize()`
  no lanza. El diagnóstico y los pasos sanos quedan confirmados, y el paso
  fallido no deja rastro: ni sus filas nuevas ni sus cambios sobre la evaluación.

## Alcance explícitamente excluido

- **Aislamiento transaccional real (Corte C)** — *texto original de los cortes
  A/B; resuelto el 2026-11-22, ver "Corte C" en Decisión y V1.* Los pasos siguen en la
  transacción de `finalize()`. Un `REQUIRES_NEW` dentro de `finalize()` no sirve:
  la evaluación aún no está confirmada y otra transacción no la vería (FK).
  La solución —evento de dominio con `@TransactionalEventListener(AFTER_COMMIT)`
  y una transacción por paso— cambia qué efectos son síncronos para el cliente.
  Queda diferida a V1.
- El bloque IF-CIS / IF-REE / IF-ALT (`finalize()`, tras el `save`). Comparte
  datos (`algo`, `activations`) entre sus tres llamadas; se rediseña aparte.
- `processSimulatedResult`: solo se adapta a la nueva firma de
  `processPostFinalization`; su comportamiento no cambia (ver V3).
- Cualquier cambio en el cálculo del ICF, en `RISK_ALGO_V1` o en el contrato de
  la API.

## Consecuencias

- `evaluation.completed` ya no puede adelantarse al commit ni sobrevivir a un
  rollback. Los consumidores (`PlanGenerationService`, `AnalyticsEventConsumer`,
  `DashboardWebSocketConsumer`, inferencia IA) son asíncronos, así que solo
  cambia el instante de la publicación.
- El comportamiento de los efectos (orden, transacción, aislamiento por
  `try/catch`) no cambia en B. **El riesgo `rollback-only` (falla 2) permanece**
  hasta el corte C.
- Los tests que hoy dependían de colaboradores nulos tragados por los `catch`
  (p. ej. `EvaluationServiceConsciousTest`) deben ajustarse: la assertion sobre
  `planTaskService` pasa al test de su paso.
- Aumenta el número de clases (11 pasos) a cambio de que cada una sea testeable
  sin los otros 26 colaboradores.
- **Cambio de logs (único delta observable de B además del momento del evento).**
  Los fallos por paso se registran ahora con un formato único,
  `[EVALUATION][NOMBRE_PASO] Paso omitido (no bloqueante…)`, siempre en nivel
  ERROR. Antes cada bloque tenía su propio texto y dos de ellos (hito y
  notificación) usaban WARN. Cualquier alerta o búsqueda de logs basada en esos
  textos antiguos debe actualizarse.
- `EvaluationService` quedó con 14 dependencias (AC4) y los pasos usan el mismo
  cuerpo que los bloques originales.

## Resultado de la implementación

| Criterio | Cómo se verifica |
|---|---|
| AC1, AC2 | `EvaluationServiceEventTimingTest` (finalize() completo con pipeline real y transacción simulada). Se comprobó por mutación que **falla** si `AfterCommit` ejecuta de inmediato. |
| AC3 | `PostFinalizationPipelineTest`: orden por `@Order`, orden de inyección en un contexto Spring real y propagación de `riskLevel` de snapshot a notificación y evento. |
| AC4 | 14 campos `private final` en `EvaluationService`; sin `AiService` ni `PlanGenerationService`. |
| AC5 | `PostFinalizationStepsTest`: un `@Nested` por paso. |
| AC6 | `PostFinalizationPipelineTest.aNewStepIsPickedUpWithoutChangingAnythingElse`. |
| AC7 | `PostFinalizationIsolationIntegrationTest` (MySQL real, `JpaTransactionManager` real; un paso con colaborador `@Transactional` que deja una fila nueva y un cambio sucio y lanza). Antes del corte C ese mismo escenario lanzaba `UnexpectedRollbackException`. Unitarios en `PostFinalizationPipelineTest.AfterCommitIsolation`: nada antes del commit, nada si hay rollback, `REQUIRES_NEW` por paso, recarga por id, rollback solo del paso fallido, evaluación inexistente sin propagar. AC1/AC2 siguen verdes con la garantía ya en el pipeline. |

Archivos: `common/event/AfterCommit.java` y el paquete
`evaluation/service/post/` (14 clases) en `backend/src/main/java/com/integrityfamily/`.

**Sigue abierto:** el bloque IF-CIS/IF-REE/IF-ALT dentro de `finalize()`, V2 y V3.

**Consecuencias del corte C:**
- La falla de un paso ya no hace perder el diagnóstico ni devuelve error al
  cliente.
- La llamada a Claude de `DiagnosisTasksStep` ya no corre dentro de la
  transacción de `finalize()`. Sigue en el camino de la respuesta: sacarla de ahí
  (`@Async`) es otra decisión, ver V1.
- **No medido:** cuántas conexiones del pool ocupa una petición mientras corren
  los pasos. La del paso es segura; la de `finalize()` depende de cuándo
  Hibernate y Spring la liberan tras el commit (en prod `open-in-view: false`).
  Revisar si aparece agotamiento del pool bajo carga.
- Los pasos ya no ven cambios sin confirmar de `finalize()`. Leen la evaluación
  confirmada, que es la que ve el resto del sistema.
- `processSimulatedResult` usa el mismo pipeline, así que en simulación los
  pasos también corren después del commit.
- Cambio de logs: el fallo de un paso se registra como `Paso omitido y revertido
  (no bloqueante…)`.

## Alternativa descartada: savepoint por paso (2026-11-22)

**Idea.** Ejecutar cada paso en `PROPAGATION_NESTED` (un savepoint dentro de la
transacción de `finalize()`), con `flush()` tras cada paso sano y `clear()` de la
sesión tras uno fallido. Atractiva porque mantiene todos los efectos síncronos y
no depende de V1.

**Evidencia (MySQL real, un paso fallido entre dos sanos):**

| Gestor transaccional | Resultado |
|---|---|
| `JpaTransactionManager` (el que crea Spring Boot hoy) | `NestedTransactionNotSupportedException: JpaDialect does not support savepoints`. `HibernateJpaDialect` no soporta savepoints: en producción **toda** finalización fallaría. |
| `HibernateTransactionManager` + `nestedTransactionAllowed=true` (experimento solo en test) | El savepoint sí revierte la BD, pero el commit externo sigue lanzando `UnexpectedRollbackException`: el colaborador `@Transactional` (REQUIRED) que falla marca `rollback-only` el `SessionHolder` compartido y el rollback al savepoint no lo limpia. |

**Por qué no se sigue.** Lo único que lo haría funcionar es cambiar el gestor
transaccional de toda la aplicación y apagar `globalRollbackOnParticipationFailure`.
Eso cambia la semántica de los 44 módulos: cualquier fallo interno capturado por
quien llama confirmaría trabajo parcial en silencio. Se cambiaría un riesgo acotado
(la falla 2, en un flujo) por uno difuso en todo el sistema.

**Lo que quedó.** El test que reproducía la falla 2 se convirtió en el criterio
de aceptación AC7 (`PostFinalizationIsolationIntegrationTest`), con sus
aserciones invertidas. El corte C se implementó como estaba planteado: pasos
tras el commit, una transacción por paso.

## Validación pendiente (Regla V1.1.1)

- **V1. Resuelto (2026-11-22), leyendo el frontend.** ¿Qué efectos necesita el
  cliente de forma síncrona justo después de finalizar?
  - **Endpoint real.** El frontend llama a `POST /api/assessments/{id}/finalize`
    (`AssessmentController:342`), no a `/evaluations/{id}/finalize`
    (`assessment.service.ts:91` lo prohíbe explícitamente; no se le encontró
    ningún consumidor). Los dos delegan en `EvaluationService.finalize()`.
  - **Respuesta.** Devuelve solo `algoResult` (RISK_ALGO_V1), que se calcula
    **antes** de los 11 pasos. Ningún paso aporta al cuerpo de la respuesta.
  - **Pantalla de resultado** (`evaluation-result-page.component.ts`). Pinta el
    `algoResult` recibido por el estado de navegación. Si se recarga la página
    (F5), lee `/assessments/family/{id}/history`, es decir la tabla
    `evaluations`, que también se escribe antes de los pasos. No depende de
    ningún paso.
  - **Dependencia débil: `/plans`**, al que se llega con un clic ("Ver plan").
    Muestra las tareas (`DiagnosisTasksStep`), los hitos (`MilestoneStep`) y el
    dashboard (riesgo y analítica). Ya tolera la consistencia eventual: hace
    polling cada 1,5 s hasta unos 30 s **mientras la familia no tiene plan**
    (`plan-list-page.component.ts:403-421`), porque el plan lo crea de forma
    asíncrona `PlanGenerationService` a partir del evento. Si la familia ya
    tiene un plan, el polling se corta en el primer intento, y los hitos y el
    dashboard se leen una sola vez.
  - **Hallazgo colateral.** `DiagnosisTasksStep` →
    `PlanTaskService.generateTasksFromDiagnosis` →
    `aiService.generateDiagnosticMissions` es una **llamada a Claude con la
    transacción de BD (y su conexión) abierta**, y suma su latencia a la
    respuesta de `finalize`.

  **Conclusión.** El cliente no necesita ningún paso dentro de la transacción.
  Además, la premisa de "Alcance excluido" (que el corte C "cambia qué efectos son
  síncronos") solo se cumple si los pasos pasan a `@Async`. Un callback
  `afterCommit` corre en el mismo hilo de la petición, antes de devolver la
  respuesta. Por eso el corte C se puede hacer **sin cambiar lo que ve el
  cliente**: tras el commit, cada paso en su propia transacción
  `REQUIRES_NEW`, en el mismo hilo. Cuando un paso corre ahí, la evaluación ya
  está confirmada y la FK ya no es problema.
  Puntos de diseño para el corte C: (a) cada paso debe recargar la evaluación
  por id en su propia transacción, porque la entidad del contexto queda
  desasociada y `generateDiagnosticMissions` recorre `evaluation.getAnswers()`
  (perezosa), con riesgo de `LazyInitializationException`; (b) pasar a
  `@Async` (al menos `DiagnosisTasksStep`, para sacar la IA del camino de la
  respuesta) es una decisión aparte. Solo es seguro para familias **sin** plan;
  para las que ya lo tienen, antes `/plans` tendría que refrescar tareas e hitos.
  Aplicado el 2026-11-22 (ver "Corte C" en Decisión); (a) quedó resuelto con la
  recarga por id y (b) sigue abierto.
- **V2.** ¿Hay `EVALUATION_NOT_FOUND` o mensajes en DLQ en los logs reales? Si
  los hay, confirma la carrera del hecho 3 de "Lo que falla". Prod corre desde
  una imagen de Docker Hub desconectada de este repo.
- **V3.** `processSimulatedResult` guarda una `Evaluation` FINALIZED sobre el
  `familyId` recibido y corre toda la cadena cognitiva. ¿Solo se usa con
  familias sandbox?
- **V4.** Resuelto al redactar: de los 3 tests de `EvaluationService`, solo
  `EvaluationServiceConsciousTest:127` verifica una interacción que se muda a
  un paso.
