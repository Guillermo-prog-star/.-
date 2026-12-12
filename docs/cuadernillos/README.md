# Cuadernillos — instrumentos en papel

Material para usar con familias **fuera de la app**, antes de construir nada. Mismo criterio que
el cuadernillo de la Fase 4 ([ADR-009](../adr/ADR-009-cuadernillo-fase4-biologico.html)): primero
se prueba en papel. Solo se lleva al software lo que el uso real muestre que sirve, y se monta sobre
entidades que ya existen, no como un módulo nuevo (ADR-019; misma decisión que se tomó con IF-SIM
en 2026-12-12).

| Documento | Versión | Estado |
|---|---|---|
| [Aprender a convivir en lo cotidiano](sabiduria-practica-adaptacion-v0.1.md) | 0.1 (2026-12-02) | Borrador editorial. Listo para revisión y para probar si se entiende. Sin ilustrar. Sin eficacia demostrada. |

---

## Nota de integración — *Aprender a convivir en lo cotidiano* v0.1

**Fecha:** 2026-12-12. **Alcance:** compara el borrador con el código y los ADR vigentes. No cambia
el texto del cuadernillo: el archivo se versionó tal como llegó. Las correcciones de abajo son para
la v0.2.

### 1. Correspondencia con lo que ya existe

La ficha reutilizable y el "contrato de una práctica" ya tienen su equivalente en el dominio.
Si algún día se digitaliza, se usa esto en vez de crear entidades nuevas:

| Del cuadernillo | Equivalente actual |
|---|---|
| "Lo que observé, sin atribuir intenciones" / "Preguntar antes de interpretar" (ep. 5) | ADR-018 / V115 — `journal_entries` separa el hecho de `interpretation` y `alternative_explanation` |
| "No registrar la experiencia de otra persona como si fuera un hecho confirmado por ella" | `EpistemicSource` (`OBSERVED` / `TOLD_BY_OTHER`), V113 / V116 |
| "Lo que quiero expresar, opcional" — se puede omitir lo íntimo | `ExplicitResponse.DECLINED` (ADR-018); la ausencia de clave significa "no respondido" |
| "No usar el silencio como aceptación" | ADR-019 / V116 — `MissionAcceptance.PROPOSED` no es `ACCEPTED`. Si falta la aceptación de alguien, la misión no está activa |
| "Quién hará qué y cuándo se revisará" | Misiones de sprint con participantes (`sprint_mission_participants`) y su retrospectiva |
| "Qué decidimos conservar y con quién compartirlo" | `EntryVisibility` (privada por defecto, ADR-018) |
| Pausa con condiciones y retorno consultado (ep. 6) | ADR-007 — interrupción deliberativa |
| Más de una persona de apoyo, incluida una fuera del hogar (ep. 11) | Módulo `support` (`family_support_assignments`) |
| "No se crean puntajes ni se alimenta el ICaF" | ADR-004 — ninguna actividad operativa cuenta como evidencia ni modifica el ICaF |

### 2. Vocabulario de espacios — corregir en v0.2

El cuadernillo usa **Sala / Taller / Consejo / Mapa / Archivo**. Esos espacios no existen en el
proyecto. Hoy conviven otros dos vocabularios:

- **Implementado:** [ADR-002](../adr/ADR-002-hogar-digital-como-raiz.md) — Familia, Nuestro Camino,
  Aprender, Conversar, Recordar, Crecer, Ayuda (navegación del sidebar, sobre `currentMilestone`).
- **Propuesto, no implementado:** [método cotidiano](../metodo-cotidiano-familiar.md) — "oficina
  viva de la casa": puestos, y salas de reuniones, de creatividad y recreativa.

Un tercer mapa del mismo hogar confundiría a las familias del piloto. Equivalencia propuesta para
la v0.2, usando ADR-002 como referencia porque es el único implementado:

| Cuadernillo v0.1 | ADR-002 |
|---|---|
| Sala (leer y escuchar versiones) | Conversar |
| Taller (ensayar respuestas) | Crecer |
| Consejo (acuerdo, desacuerdo o pausa) | Conversar (Consejo Familiar ya vive ahí) |
| Mapa (situación, personas, momento, lugar) | No tiene equivalente directo; sirve como paso de la ficha, no como espacio |
| Archivo (conservar lo decidido) | Recordar |

### 3. Respuestas por persona que el sistema no modela

La ficha ofrece cuatro respuestas: *acepto / propongo un cambio / no acepto / necesito una pausa*.
`MissionAcceptance` (ADR-019) solo tiene `PROPOSED`, `ACCEPTED` y `DECLINED` por persona.
"Propongo un cambio" (`CHANGED_BY_AGREEMENT`) y "pausa" (`POSTPONED`) existen únicamente a nivel de
la misión completa.

**No se construye ahora.** Si la prueba en papel muestra que las familias usan con frecuencia esas
dos respuestas por persona, la extensión natural es ampliar `MissionAcceptance`. Disparador: que la
prueba de uso lo observe, no que la ficha lo traiga.

### 4. Episodios 8 y 9 — falta la ruta concreta

El ep. 8 (insistencia de contacto físico de un adulto ante el "no" de un niño) y el ep. 9 (burla y
acoso en el colegio) entran en trayectorias reales del banco: `ACOSO_ESCOLAR` (V75) y `CIBERACOSO`
(regla de criticidad contextual en V97). Lo único que trae el cuadernillo es la cláusula genérica:
"si hay intimidación o daño, se suspende el ensayo". Es el mismo hueco que
[ADR-014](../adr/ADR-014-ef-feynman-microexperimentos-diseno-diferido.md) registró para EF-Feynman.

Para la v0.2, la guía para adultos debe nombrar el camino:

1. Escuchar y no dar el asunto por cerrado por haberlo informado (el ep. 9 ya lo dice bien).
2. Avisar a la institución responsable (colegio) y acordar quién hará el seguimiento.
3. Activar la red de apoyo (`support`).
4. Si hay riesgo para la integridad, activar el protocolo de seguridad (V98). La activación es
   siempre humana y manual, con un responsable real y fecha de seguimiento.

Insistir en el contacto físico después de un "no" (ep. 8) se presenta como límite que el adulto
sostiene, no como un desacuerdo entre iguales que se negocia. El borrador ya lo hace así y debe
conservarse.

### 5. Permisos editoriales

Cada episodio remite a "Base: p. X" de *Sabiduría práctica y habilidades sociales — Edición cómic*
(Luna Méndez, MVKIDS INC.). Los diálogos y las situaciones son originales, y el propio documento
aclara que la atribución no implica permiso. **Para uso interno y pruebas de comprensión no hay
problema. Antes de distribuirlo** hay que conseguir el permiso o quitar la dependencia de la
secuencia y las páginas del libro.

### 6. Referencias externas no verificables

"D01" no aparece en el repo y no se pudo comprobar. "M12" sí: es el hito de
[ADR-001](../adr/ADR-001-divulgacion-progresiva.md) (Consejo Familiar, Rituales…). El cuadernillo
no lo modifica, y eso es coherente.

### 7. Qué sigue

- [ ] v0.2: aplicar los puntos 2 y 4 (vocabulario y ruta de protección).
- [ ] Prueba de comprensión con una escena ficticia, según los criterios de aceptación que trae el
      propio cuadernillo (comprensión, voluntariedad, reciprocidad, acuerdo claro, revisión útil,
      carga razonable).
- [ ] Revisar el punto 3 con lo que muestre la prueba.
- [ ] Punto 5 antes de cualquier distribución.
