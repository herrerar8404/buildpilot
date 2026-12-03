# Contrato propuesto de datos y ejecución estructural

Contrato objetivo del estudio BP-010. La captura e instantáneas tienen implementación parcial en [BP-011](../BP-011.md), el inventario de cargas en [BP-012](../BP-012.md) y el expediente de mampostería en [BP-013](../BP-013.md). Sus documentos describen exactamente los campos persistidos; la tabla siguiente sigue siendo el contrato completo pendiente del método. No se habilitó el motor ni una capacidad normativa. Toda selección de método/norma está condicionada a los bloqueos de [BP-010](../BP-010.md).

## Entradas y procedencia

Cada valor de ingeniería usa `{value, unit, provenance, sourceId, sourceRevision, capturedBy, capturedAt, uncertainty, assumptionReason}`. `provenance` es MEASURED, SPECIFIED o PRELIMINARY_ASSUMPTION. `sourceId` enlaza un documento/registro accesible con huella; no se inventan autor, fecha, ensayo o revisión. Desconocido se representa por ausencia y un pendiente, nunca por cero, una resistencia usual o apoyo fijo. Un supuesto permite una ejecución académica/preliminar solo si el método admite ese uso y queda identificado; no habilita una comprobación final.

| Grupo | Campos requeridos para su capacidad | Fuente y unidades canónicas |
| --- | --- | --- |
| Identidad y alcance | projectId, snapshotId, architecturalRevision, uno/dos niveles, uso y ocupación, ubicación geográfica, jurisdicción propuesta, sistema CM1/RC1/MX1, restricciones | Arquitectura de BP-004 a BP-009 y captura explícita. La dirección postal sola no sustituye coordenadas del sitio ni perfil normativo. |
| Geometría analítica | nodeId y coordenadas X/Y/Z, elemento y nodos, ejes locales, excentricidades/offsets, aberturas, conectividad, apoyos y releases; mapping de cada idealización a IDs arquitectónicos | m, m², m³, m⁴ y rad. X/Y horizontales, Z vertical positivo hacia arriba. Alturas/cotas desconocidas bloquean la transformación. |
| Concreto | E, G/ν compatibles, peso volumétrico; para diseño f'c, deformaciones y modelo constitutivo, edad/ensayo, rigidez efectiva y origen | kN/m², kN/m³ y adimensionales. No se toma el precio de catálogo como resistencia o módulo. |
| Acero de refuerzo | fy, fu, Es, deformaciones/modelo; diámetros y áreas; recubrimiento, longitudes de anclaje/traslape y criterio de detalle | kN/m², m, m². Ensayo/especificación y cláusula aplicable; propiedades de costo separadas. |
| Mampostería | tipo de pieza/mortero/ensamblaje, espesor real, fm, resistencia a corte pertinente, Em, Gm, peso; geometría/armado del confinamiento; parámetros de modelo y dominio de calibración | Ensayos/especificación del sistema real, no solo del bloque aislado. kN/m², kN/m³, m; definiciones exactas y factores dependen del perfil adoptado. |
| Conexiones | vínculo muro-castillo/cadena, nudos de marco, losa-soportes, diafragma-colectores, interfaz mixta y cimentación; rigidez, capacidad o restricciones de movimiento | Datos de proyecto, modelo y detalle revisados. Falta de conexión no se corrige uniendo automáticamente nodos cercanos. |
| Losas/diafragma | contorno real, huecos, espesor, apoyo, tipo, rigidez efectiva, masa, método rígido/semirrígido y justificación | m, kN/m², kN/m³, kN·s²/m. BP-007 no define por sí solo el comportamiento estructural. |
| Cargas gravitacionales | material/peso propio, cargas permanentes, uso y carga variable por área/elemento, equipos y cargas concentradas; fuente y dirección | kN, kN/m, kN/m². El presupuesto y sus materiales no prueban que todas las cargas estén modeladas. |
| Acciones laterales/dinámicas | peligro y sitio, espectro/viento y fuente/edición, amortiguamiento y excentricidad cuando apliquen, masa y participación; categorías y combinaciones del perfil | s, kN·s²/m y aceleración m/s². No se fijan factores normativos genéricos. |
| Suelo/cimentación | informe, sondeos/estratos y alcance del sitio, capacidad/admisibilidad y criterio, módulo/deformabilidad, asentamientos, nivel freático, parámetros para resortes si proceden, profundidad/geometría y acciones | Informe geotécnico identificado. kN/m², kN/m³ para módulos de balasto si esa es su definición, m. No convertir capacidad portante a rigidez del suelo. |
| Ejecución | perfil y cláusulas, versión del constructor de modelo, motor/paquetes/binarios, solver/algoritmo, tolerancia e iteraciones, mallado y criterios de calidad | Configuración versionada aprobada para la capacidad; no la decide un modelo de lenguaje durante la ejecución. |

Conversión de frontera: 1 MPa = 1,000 kN/m²; 1 mm = 0.001 m; no confundir masa con peso ni kg con kN. La gravedad, si se utiliza, debe formar parte del perfil/entrada explícitos. El experimento BP-010 usa datos sintéticos en unidades ya consistentes y no realiza una selección automática de materiales.

## Instantánea y estados

`StructuralSnapshot` conserva arquitectura y referencias físicas, valores/procedencia, perfil normativo, capacidades solicitadas, modelo analítico completo, mappings, hipótesis/exclusiones y hashes. Las referencias de catálogo se acompañan de su valor fijado; cambios posteriores no alteran una ejecución anterior. Una corrección crea una instantánea nueva.

Separar tres ejes de estado:

| Eje | Estados propuestos y significado |
| --- | --- |
| Captura | DRAFT, READY_FOR_METHOD: faltan datos o hay entradas suficientes para un método específico; no significa que cumpla. |
| Ejecución | NOT_RUN, RUNNING, COMPLETED, INSUFFICIENT_INPUT, OUT_OF_SCOPE, UNSTABLE_MODEL, NONCONVERGENCE, EXECUTION_ERROR. COMPLETED puede contener incumplimientos. |
| Verificación/revisión | NOT_CHECKED, FAIL, PASS_WITHIN_IMPLEMENTED_SCOPE; además UNREVIEWED, REVIEWED y STALE. La revisión pertenece a snapshot+method+capability concretos. |

BP-011 integra identidad explícita del propietario en uso local y la identidad/competencia/permiso de revisión cuando se habilite; BP-024 define colaboración. Una firma anónima, un editor del proyecto o una respuesta de IA no sustituyen revisión profesional. Sin revisor identificable no se genera REVIEWED.

Cambiar geometría, conexión, carga, propiedad, dato geotécnico, método o norma invalida sus resultados dependientes: STALE sobre la nueva vista, historial anterior intacto. El precio de un material puede actualizar un presupuesto corriente según su contrato comercial, sin reescribir esfuerzos, armado ni cotizaciones históricas. La revisión de una versión antigua nunca se hereda por ID de proyecto.

## Ejecución aislada y resultados

Ruta propuesta: backend Java valida y fija snapshot → constructor determinista produce paquete JSON/modelo → trabajador Python sin estado procesa un solo job → guarda entradas, logs, código de salida y salidas → backend verifica unidades, integridad y elegibilidad normativa antes de publicar el resultado. Las colas, tablas y endpoints se implementan en sus tickets; esta investigación no crea una interfaz vacía en la aplicación.

El trabajo no acepta código Python/Tcl del usuario ni instrucciones de IA para ejecutar `eval`/`exec`. Se usan traductores controlados, números finitos, límites de tamaño y recursos, timeout/cancelación, acceso mínimo al almacenamiento y un proceso nuevo por ejecución. No comparte el estado global de OpenSees entre usuarios. El permiso publicado se limita aquí al uso interno inicial; una distribución comercial o servicio vendido exige resolver su autorización antes de ofrecerlo.

El resultado incluye motor/runtime reales y huellas de artefactos; estado de ejecución; casos/combinaciones con fuente; desplazamientos/rotaciones, reacciones, fuerzas internas y tensiones pertinentes; residuos/equilibrio y convergencia; diseño y cada verificación con cláusula, entradas, demanda/capacidad y resultado; exclusiones. No basta un booleano `safe=true`. Un caso fallido no se reemplaza con esfuerzos cero ni una respuesta anterior.

Las capacidades se habilitan por registro aprobado: `{capabilityId, methodRevision, jurisdictionProfileRevision, benchmarkBundleHash, reviewerId, reviewRecord, enabled}`. En BP-010 la lista habilitada de producción es vacía y no existe un registro de revisión; el éxito de los benchmarks académicos no lo modifica.

## Trazabilidad de cantidades

La identidad física prevalece sobre la relación con habitación o nivel. Un muro compartido sigue teniendo un único cuerpo y dos acabados; una losa entre niveles no se duplica. Nodos, barras equivalentes y mallas son entidades de análisis y no se facturan como nuevos cuerpos físicos.

Castillos, cadenas, columnas, trabes, cimentaciones y refuerzos reciben IDs físicos estables, geometría y responsable de costo. Si no hay habitación apropiada, se usa una partida de proyecto visible. Antes de materializar una alternativa se concilian los cuerpos arquitectónicos existentes y sus recetas: reemplazo, conservación y diferencias explícitos; no se suma nuevamente el muro completo más todos sus componentes sin descontar intersecciones.

Las cantidades de concreto/mampostería se obtienen de geometría neta con regla de juntas/intersecciones versionada. El acero requiere despiece con barras, longitudes, ganchos, traslapes y unidades aplicables; no se deduce de un porcentaje universal. La definición de recursos/materiales/mano de obra/equipo pertenece a BP-019, y la integración estructural con el presupuesto a BP-017. Datos insuficientes dan un pendiente, no cantidad o costo cero.
