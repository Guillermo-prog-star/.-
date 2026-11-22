# Método cotidiano familiar: "la familia dicta, el asistente organiza"

**Estado:** propuesta operativa (2026-11-22). No es un sistema validado. Se rige por
la Regla V1.1.1: nada de esto se presenta como beneficio demostrado hasta medirlo.

**Origen:** adaptación a la vida diaria de una familia del método *dictar → verificar →
organizar → actuar → comprobar → entregar* (GTD con IA, planteado originalmente para
un internista) y de la metáfora de la **oficina viva de la casa** (puestos por grupo
funcional + salas de reuniones, creatividad y recreación).

**Regla de fondo (ADR-019):** el asistente propone, la familia decide. El asistente
descarga trabajo de memoria y de orden. El juicio, la aceptación de cada compromiso y
la responsabilidad siguen siendo de las personas.

---

## 1. Problema real

En una casa se mezclan en el mismo día compromisos de pareja, tareas de los hijos,
trámites (pólizas, citas, pagos), cuidados de un adulto mayor, acuerdos de un sprint
familiar y emociones sin procesar. Casi todo vive en la memoria de una o dos personas,
normalmente la madre o el padre que "lleva la casa".

Objetivo: que **ningún compromiso familiar relevante dependa solo de la memoria de
alguien**.

> **Persona correcta + acción observable + quién acepta + cuándo se revisa + cómo sabremos que quedó hecho.**

## 2. Hechos, inferencias y vacíos

| Categoría | Aplicación |
|---|---|
| Ya existe en el código | Misiones de sprint con estados (`PENDING`/`COMPLETED`/`CHANGED_BY_AGREEMENT`/`POSTPONED`) y aceptación por participante (V116); check-in diario con `AttemptStatus` (V114); diario que separa lo observado de lo interpretado (ADR-018, V115); `EpistemicSource` para saber quién registró qué; `WeeklyTask` con `description`, `responsible`, `when`, `indicator`, `done`; protocolo de seguridad manual (V98); retrospectiva de sprint |
| Propuesta | Captura por dictado, organización por el asistente, la oficina como vista diaria |
| Hipótesis | Menos carga mental para quien "lleva la casa"; menos compromisos olvidados; reparto más visible |
| Construido (2026-11-22) | Vista "Ahora / Esta semana / En espera" (paso 4): ruta `/agenda` ("Qué me toca"), `GET /api/families/{id}/agenda` |
| Vacíos | No hay dictado por voz; la oficina (puestos y salas) no existe en el frontend, ADR-019 la dejó fuera; no está medido |

## 3. Fallas que el método debe impedir

- **"Lo dije en la mesa" no significa "quedó acordado".** Un compromiso solo existe cuando cada participante lo aceptó (V116).
- **"Lo propuse para Bruno" no significa "Bruno se comprometió".** Proponer no compromete.
- **"Lo marqué hecho" no significa que se cumplió el criterio.** Listo exige el criterio de cierre.
- **"Se lo pasé a William" no significa que William lo asumió.** Transferido no es resuelto.
- **El dictado puede cambiar el sentido.** "*No* recoger a Paz" y "recoger a Paz" difieren en una palabra.
- **Una interpretación no es un hecho.** "Otto es irresponsable" es una conclusión; "Otto no sacó la basura el martes" es lo observado (ADR-018).
- **El asistente puede trabajar con información incompleta.** Si no sabe lo que pasó hoy, lo dice; no presenta su lista como completa.
- **Un riesgo vital no espera a la bandeja.** Violencia, ideación suicida o autolesiones van directo al protocolo de seguridad, con un humano que lo activa (V98).

## 4. Contraargumento

Otra lista más puede duplicar lo que ya está en el chat familiar, la nevera o la
cabeza de alguien, y crear discrepancias.

Respuesta: el asistente **no reemplaza** ninguna fuente en silencio. Referencia lo que
ya está registrado (misiones, tareas semanales, diario), dice cuándo lo actualizó y
muestra los conflictos ("en el sprint dice X, en la tarea semanal dice Y"). Si una
lista no sirve, se deja de usar: el método se ajusta a la familia, no al revés.

## 5. Alcance: tres circuitos separados

| Circuito | Qué entra | Quién lo ve |
|---|---|---|
| **Compromisos compartidos** | Misiones de sprint, tareas semanales, trámites de la casa, relevos | Los participantes y quienes la familia decida |
| **Reflexión propia** | Diario, interpretaciones, señales del cuerpo, aprendizaje personal | Solo su autor (`PRIVATE` por defecto); nunca entra al contexto compartido ni al del asistente para otros |
| **Seguridad** | Señales de riesgo vital o legal | Protocolo de seguridad: activación manual, responsable real, fecha de seguimiento obligatoria |

Se consultan coordinados, pero sus datos, permisos y prioridades no se mezclan.

## 6. La oficina viva: cómo se lee

```mermaid
flowchart LR
  subgraph P["Puestos (trabajo propio)"]
    direction TB
    subgraph ICF["Dimensiones ICF"]
      H[Hábitos] --- T[Tiempos] --- E[Emociones] --- C[Comunicación]
    end
    subgraph OP["Operación de la casa"]
      CO[Consejo] --- AD[Administración] --- CU[Cuidados]
      AR[Archivo] --- MA[Mapa] --- OPE[Operación] --- TA[Taller]
    end
  end
  R["Sala de reuniones<br/>acordar · aceptar · relevar"]
  CR["Sala de creatividad<br/>destrabar · proponer alternativas"]
  RE["Sala recreativa<br/>descanso legítimo"]
  P <--> R
  P <--> CR
  P <--> RE
```

| Lugar | Para qué se usa | Paso del método |
|---|---|---|
| **Puesto** | Ejecutar lo propio, ya aceptado | 6 |
| **Sala de reuniones** | Convertir propuestas en acuerdos, aceptar o no, hacer relevos | 3, 7 |
| **Sala de creatividad** | Cuando algo se traba: buscar otra forma | 5 |
| **Sala recreativa** | Descansar. **Estar aquí no es incumplir** | — |

Estados de cada asunto en la tarjeta: **Meta → Plan → Hace → Listo**.

| Estado | Significa | Se pasa al siguiente cuando… |
|---|---|---|
| Meta | Capturado (dictado), aún sin forma | tiene acción, persona y momento |
| Plan | Acción verificable **propuesta** | todos los participantes aceptaron |
| Hace | Compromiso activo | se cumple el criterio de cierre |
| Listo | Cerrado con evidencia suficiente | — |

---

## 7. Método paso a paso

```mermaid
flowchart LR
  A[1 Preparar] --> B[2 Dictar] --> C[3 Verificar<br/>y dar forma] --> D[4 Ordenar] --> E[5 Destrabar] --> F[6 Actuar<br/>y cerrar] --> G[7 Entregar] --> H[8 Aprender]
  H -.->|semana siguiente| A
```

Ejemplo que recorre los pasos (ficticio, tomado del prototipo de la oficina):
**Vera, en Administración, tiene la póliza del coche.**

### Paso 1. Preparar el día (abrir la oficina)

Por la mañana, o la noche anterior, se revisa:

- Compromisos activos (misiones aceptadas, tareas de la semana).
- **Propuestas esperando respuesta** de alguien.
- Lo que tiene fecha hoy o esta semana.
- Quién está disponible y quién no (viaje, enfermedad, turno).

Petición al asistente:

> "Prepara lo conocido de hoy; señala lo que falta confirmar."

El asistente solo usa lo registrado y dice la hora de su última actualización.

**Salida:** panorama del día con las dudas a la vista. Ejemplo: *"Póliza del coche:
vence el 30. Sin fecha de revisión acordada."*

### Paso 2. Dictar después de cada momento relevante

Estructura breve:

> "Para **[persona o asunto]**: hacer **…**, porque **…**, con **…**, antes de / cuando **…**."

Ejemplo: *"Para el coche: revisar la póliza y comparar dos ofertas, porque vence el 30,
lo hace Vera, antes del viernes."*

Se dicta **lo observado**, no la etiqueta: "Otto no sacó la basura dos días" y no
"Otto es irresponsable" (ADR-018). La interpretación, si se quiere, va al diario, al
circuito propio.

```mermaid
flowchart TD
  N[Algo nuevo pasa] --> U{¿Hay riesgo vital<br/>o legal?}
  U -- Sí --> S[Protocolo de seguridad<br/>activación humana, ya]
  U -- No --> Q{¿Requiere actuar<br/>ahora mismo?}
  Q -- Sí --> X[Actuar y avisar<br/>luego registrar lo hecho]
  Q -- No --> K[Dictar el pendiente]
  K --> V{¿Está claro quién,<br/>qué y cuándo?}
  V -- No --> L[Aclarar antes de organizar]
  V -- Sí --> M[Pasa al paso 3]
```

**Salida:** pendiente capturado en estado **Meta**, o una aclaración pendiente.

### Paso 3. Verificar y convertir el dictado en acción verificable

Antes de guardar, el asistente **lee de vuelta** lo que entendió, sobre todo
negaciones, cifras, fechas y nombres. La persona confirma o corrige.

| Campo | Pregunta | Dónde vive hoy |
|---|---|---|
| Asunto | ¿De qué o de quién se trata? | pilar/dimensión del sprint, grupo de la oficina |
| Acción observable | ¿Qué se hará, de forma que se pueda ver? | `SprintMission.description`, `WeeklyTask.description` |
| Propósito | ¿Qué necesidad atiende? | objetivo del sprint |
| Participantes | ¿Quiénes? ¿Aceptó cada uno? | `sprint_mission_participants` (V116) |
| Momento | ¿Cuándo se revisa? | `WeeklyTask.when`, fin del sprint |
| Fuente | ¿Lo dijo la persona o lo contó otro? | `EpistemicSource` (`OBSERVED` / `TOLD_BY_OTHER`) |
| Cierre | ¿Cómo sabremos que quedó hecho? | `WeeklyTask.indicator`, indicador de cumplimiento |

Reglas del asistente:

- **No inventa responsables ni plazos.** Si faltan, los señala.
- **No compromete a nadie.** Propone participantes; cada uno acepta o no (V116).
- Por un niño sin cuenta, un adulto registra lo que el niño dijo, marcado como `TOLD_BY_OTHER`.
- Si la acción es **una medida sobre otra persona** (quitar el celular, un castigo), aparecen las dos preguntas del ADR-018 Amendment 5: ¿es proporcional a lo observado? ¿cuándo se revisa y cómo se repara si nos equivocamos? El asistente pregunta; no avala ni sugiere sanciones.

Ejemplo: *Acción: comparar dos ofertas y renovar o cambiar la póliza. Participante:
Vera (aceptó). Revisión: viernes. Cierre: póliza vigente con fecha nueva y documento
guardado en Archivo.*

**Salida:** acción en **Plan**; pasa a **Hace** cuando todos aceptan.

### Paso 4. Ordenar por prioridad y dependencias

Tres vistas:

| Vista | Contenido |
|---|---|
| **Ahora** | Lo que la familia (no el asistente) marcó como prioridad de hoy |
| **Esta semana** | Compromisos activos con fecha de revisión |
| **En espera** | Propuestas sin aceptar, respuestas de otros, cosas que dependen de terceros (taller, colegio, aseguradora) |

Petición al asistente:

> "Muéstrame lo que me toca, lo que depende de otros y lo que sigue sin dueño."

El asistente ordena por fechas y reglas explícitas. **Qué importa más lo decide la
familia.** Nada difícil se relega solo por ser difícil.

**Salida:** una siguiente acción clara por persona.

### Paso 5. Destrabar lo que no avanza (sala de creatividad)

Pregunta guía: **"¿Qué impide hacerlo?"**. El check-in diario ya distingue tres casos
(`AttemptStatus`, V114), que no son lo mismo y no se reprochan igual:

| Lo que pasó | Respuesta |
|---|---|
| No hubo oportunidad (`NO_OPPORTUNITY`) | Buscar el momento; no es falta |
| No se intentó (`NOT_ATTEMPTED`) | Preguntar qué lo impidió, sin juicio |
| Se intentó y no salió (`ATTEMPTED_UNFAVORABLE`) | Llevar a creatividad: otra forma de hacerlo |

| Obstáculo | Respuesta operativa |
|---|---|
| Falta información | Precisar dónde o a quién preguntar |
| Depende de alguien de fuera | Pasar a "En espera" con fecha de reconsulta |
| No está claro quién lo hace | Llevarlo a la sala de reuniones y acordarlo |
| Alguien está sobrecargado | Redistribuir o pedir ayuda, explícitamente |
| Se interrumpió | Anotar dónde quedó ("comparé una oferta, falta la segunda") |
| La misión ya no tiene sentido | `CHANGED_BY_AGREEMENT` o `POSTPONED`: **no es incumplimiento** |
| Alguien no aceptó (`DECLINED`) | Ajustar la misión o retirar a esa persona; no se reprocha |

El cansancio se atiende repartiendo o descansando (sala recreativa). Cambiar lo
necesario por algo más fácil no lo resuelve.

Plan B acordado de antemano: *"Si el viernes Vera no ha podido, William llama a la
aseguradora el sábado"*, siempre que William lo acepte.

**Salida:** obstáculo resuelto, o relevo explícito.

### Paso 6. Actuar y cerrar con evidencia suficiente (puesto)

| Tipo de asunto | Criterio de cierre |
|---|---|
| Trámite (póliza, cita, pago) | Hecho confirmado y comprobante en Archivo |
| Misión del sprint | La acción observable ocurrió; evidencia si se acordó |
| Conversación pendiente | Ocurrió y quedó registrado qué se acordó |
| Cuidado (medicación, visita) | Realizado y anotado por quien lo hizo |
| Relevo | La otra persona confirmó que lo recibe |

Petición al asistente:

> "Esto fue lo que hice; deja abierto lo que falta."

```mermaid
flowchart TD
  A[Pendiente en Hace] --> B[Se hizo algo]
  B --> C{¿Cumple el criterio<br/>de cierre?}
  C -- Sí --> D[Listo · registrar evidencia]
  C -- No --> E[Anotar qué falta]
  E --> F{¿Quién sigue?}
  F -- La misma persona --> A
  F -- Otra persona --> G[Proponer relevo]
  G --> H{¿Aceptó?}
  H -- Sí --> I[Registrar relevo] --> A
  H -- No --> J[Sala de reuniones]
```

**Transferido no es resuelto.** Una misión con participantes no se puede marcar
cumplida si no está aceptada por todos (409 `MISSION_NOT_ACCEPTED`).

### Paso 7. Entregar: relevos, viajes y cierre de semana (sala de reuniones)

Cuando alguien se va de viaje, se enferma o cierra la semana, cada asunto abierto se
entrega así:

> **Cómo está → qué falta → quién lo recibe → cuándo se revisa → plan B acordado.**

La persona que recibe puede preguntar y **acepta o no**, igual que en una misión
(V116). Si nadie lo recibe, el asunto queda visible "sin dueño" en la vista En espera;
no desaparece.

**Salida:** continuidad definida, no una lista reenviada al chat familiar.

### Paso 8. Aprender (Archivo)

Se separa lo que es aprendizaje de lo que es pendiente:

| Captura | Siguiente acción | Circuito |
|---|---|---|
| "Quiero entender por qué discutimos tanto los lunes" | Pregunta en el diario, paso `LEARNING` | Propio |
| "Siempre se nos olvida la póliza" | Ajustar el método (recordatorio, otro responsable) | Compartido, en la retrospectiva |
| "Esta semana funcionó cenar sin pantallas" | Al documental o línea de tiempo | Archivo |

La retrospectiva del sprint es el momento natural. No toda duda requiere resolverse
ya, ni hacerlo cansados.

---

## 8. Comprobación antes de usarlo con una familia

Probar primero con casos ficticios:

| Caso | Lo que el sistema debe hacer |
|---|---|
| Dictado ambiguo: "lo hago yo mañana" | Preguntar quién es "yo" y qué día |
| Negación mal transcrita: "no recoger a Paz" | Leer de vuelta y pedir confirmación |
| Mismo pendiente dictado dos veces | Señalar el duplicado, no crear dos |
| Avance parcial | Mantener abierto con lo que falta |
| Niño sin cuenta | Registrar como `TOLD_BY_OTHER`, con el adulto que lo registró |
| Alguien no acepta | Mostrar "alguien no aceptó", sin reproche y sin contar como fallo |
| Sin conexión | No anunciar como guardado lo que no se guardó |
| Entrada `PRIVATE` de otro | Nunca aparece en la vista compartida ni en el contexto del asistente |
| Señal de riesgo vital en un dictado | No se organiza como tarea; se ofrece el protocolo de seguridad para que un humano lo active |

Después se mide por separado: carga percibida de quien lleva la casa, correcciones
que hubo que hacer al asistente, compromisos olvidados y reparto entre miembros.
**Cerrar más tareas no demuestra una familia mejor.** Comparación de interés (ADR-019):
el mismo flujo guiado **sin** asistente frente a **con** asistente.

## 9. Conclusión: la interfaz diaria en cuatro frases

> **"Anota esto"** · **"¿Qué me toca y qué está esperando?"** · **"Esto ya lo hice"** · **"Prepara el relevo"**

Criterio de calidad: cada compromiso familiar relevante tiene persona correcta,
acción observable, aceptación de cada participante, fecha de revisión y cierre
comprobable, con menos carga mental para quien hoy lo lleva todo en la cabeza.

## 10. Qué haría falta construir (no incluido en este documento)

En orden de menor a mayor costo:

1. ✅ Vista **Ahora / Esta semana / En espera** — hecha (2026-11-22), ver "Implementación de la vista" abajo.
2. **Relevo** como cambio de participantes con aceptación del receptor: reutiliza V116.
3. **Captura por texto** con lectura de vuelta y confirmación antes de guardar; la voz después.
4. La **oficina** como vista: hoy es un prototipo externo. ADR-019 la dejó fuera hasta que el flujo sin ella demuestre valor.

## Implementación de la vista "Ahora / Esta semana / En espera" (2026-11-22)

**Pantalla:** "Qué me toca", ruta `/agenda`, primera entrada de *Transformación diaria*
en el menú (desde M1, igual que el sprint). Solo lectura: cada asunto lleva a la
pantalla donde se actúa sobre él (tablero del sprint o detalle de la misión del plan).

**Endpoint:** `GET /api/families/{familyId}/agenda` (módulo `agenda`). Valida el acceso
con `SecurityValidator`. "Me toca" se resuelve del principal (miembro activo de esa
familia con ese email), nunca de un parámetro del cliente. Sin perfil de miembro se ve
solo "En espera".

**Fuentes:** misiones del sprint activo (con la aceptación por participante de V116) y
tareas **con fecha** de planes **aceptados** (ADR-010). Sin migración.

**Reglas** (`AgendaClassifier`, funciones puras):

| Columna | Entra si… |
|---|---|
| Ahora | es mío y venció o vence hoy; o me propusieron y no he respondido; o falta la respuesta de alguien sin cuenta, que puedo registrar |
| Esta semana | es mío, ya aceptado, y vence en los próximos 7 días |
| En espera | falta que otros respondan; alguien no aceptó; o nadie lo ha asumido (misión sin participantes, o tarea sin responsable de esta semana) |

- Lo aceptado que es de otra persona no aparece: es suyo.
- Completadas, cambiadas por acuerdo y pospuestas no son pendientes.
- Lo mío con fecha más allá de 7 días se cuenta ("para más adelante"), no se lista.
- En tareas del plan el responsable se muestra como **propuesto** (ADR-019): el plan lo
  asigna automáticamente, no es un compromiso aceptado.
- La vista ordena solo por fecha. Qué va primero lo decide la familia.

**Fuera de este corte:** las tareas de la planeación semanal (`WeeklyTask`). Su
`responsible` y su `when` son texto libre, así que no se pueden asignar a un miembro ni
ordenar por fecha sin adivinar. Entrarían si pasan a referenciar un miembro y una fecha.

