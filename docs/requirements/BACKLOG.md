# BuildPilot requerimientos funcionales

Versión 8 · 3 de diciembre de 2026

## Objetivo y forma de trabajo

El usuario diseña los espacios, muros, pisos, techos y acabados de una vivienda, inicialmente de hasta dos niveles. BuildPilot debe proponer y calcular una estructura compatible, explicar alternativas y obtener cantidades para cotizar. El objetivo incluye mampostería confinada, marcos de concreto armado y soluciones mixtas desde la primera versión que ofrezca propuesta estructural completa.

Este backlog convierte la conversación en unidades que pueden solicitarse por código: «implementa BP-004». La secuencia permite construir y revisar partes del producto sin anunciar capacidad estructural completa antes de que existan los tres sistemas. Las dependencias son prerrequisitos; no se consideran implementadas por aparecer en este documento.

Cada implementación debe entregar pantalla y API cuando corresponda, persistencia, migraciones aditivas, pruebas de sus criterios y una actualización de su estado. Debe preservar proyectos anteriores y dejar claros los casos todavía no soportados. No se modifican silenciosamente geometría, materiales ni costos históricos. Las decisiones rutinarias de implementación se documentan; las decisiones de negocio nuevas se consultan.

BP-001 a BP-003 conservan sus identificadores y alcance. Este documento no afirma el estado actual de merge de BP-003. No autoriza un merge o despliegue.

## Acuerdos que deben conservarse

- La forma del espacio es independiente de cuántos muros físicos lo cierran. Un espacio rectangular puede tener lados abiertos, piso y cubierta opcionales.
- Los espacios se organizan por niveles. El usuario define primero planta baja y luego planta alta sobre un mismo sistema de coordenadas.
- Un muro compartido es único. Bloques, mortero y demás componentes comunes se cargan completos a una sola habitación; no se reparten por porcentajes. Los acabados de cada cara se cargan a su habitación.
- Los elementos compartidos entre niveles tampoco se construyen ni cotizan dos veces. La losa de entrepiso es única; los acabados de piso y plafón son independientes.
- El usuario no necesita diseñar manualmente todas las trabes o columnas para obtener una propuesta. Puede definir restricciones y preferencias; BuildPilot propone soluciones y explica cambios necesarios.
- La geometría válida no equivale a capacidad estructural comprobada. Las propuestas preliminares, los resultados calculados y las versiones revisadas se distinguen.
- La IA puede asistir en captura y explicación; los resultados estructurales deben proceder de cálculos trazables y verificados.
- Cada concepto de mano de obra puede cobrarse por destajo o tiempo y tener una unidad distinta. El área del muro no determina todas las cantidades de su solución constructiva.
- Las versiones comerciales guardadas son inmutables; sus recursos y tarifas no cambian al editar catálogos.
- Los materiales suministrados por el cliente se mantienen en la planificación, pero no entran en el cobro ni en las bases porcentuales de indirectos/utilidad del contratista.
- Inicialmente no hay portal del cliente. Se incluyen colaboradores con cuenta y permisos por proyecto, y entrega de documentos mediante PDF imprimible.

## Índice y secuencia

Estado al 4 de diciembre de 2026: BP-004 a BP-011 están integrados en main; BP-010 conserva pendientes de perfil normativo y validación especializada. Los avances parciales de BP-012 (inventario de cargas) y BP-013 (expediente de mampostería) también están integrados, sin análisis global ni diseño habilitados. Sombrerete, Zacatecas, es la jurisdicción inicial confirmada por el propietario; ver [decisión y perfil pendiente](../structural/SOMBRERETE_PROFILE.md). BP-012/BP-013 siguen abiertos y BP-014 a BP-027 pendientes. Una eventual distribución comercial requiere resolver las licencias correspondientes. «Implementable» indica alcance funcional suficiente sujeto a dependencias; «Investigación» produce especificación verificable; «Condicionado» requiere investigación y validación del método.

| Código | Entrega | Depende de | Preparación |
| --- | --- | --- | --- |
| BP-004 | Proyecto por niveles y plano por planta | BP-003 | Implementable |
| BP-005 | Espacios, muros físicos, caras y aberturas ubicadas | BP-004 | Implementable |
| BP-006 | Muros compartidos y asignación de costos | BP-005 | Implementable |
| BP-007 | Pisos, cubiertas y entrepisos únicos | BP-005, BP-006 | Implementable |
| BP-008 | Contornos irregulares y espacios abiertos | BP-005 | Implementable |
| BP-009 | Validación geométrica integral del plano | BP-006, BP-007, BP-008 | Implementable |
| BP-010 | Especificación y selección del motor estructural | Ninguna; puede adelantarse | Investigación |
| BP-011 | Datos estructurales y versiones de cálculo | BP-009, BP-010 | Captura/versiones integrada; método condicionado |
| BP-012 | Análisis global y cargas del edificio | BP-011 | Condicionado |
| BP-013 | Diseño de mampostería confinada | BP-012 | Condicionado |
| BP-014 | Diseño de marcos de concreto armado | BP-012 | Condicionado |
| BP-015 | Diseño de estructuras mixtas | BP-013, BP-014 | Condicionado |
| BP-016 | Generación y comparación de propuestas | Anteproyecto: BP-009, BP-011; diseño validado: BP-015 | Anteproyecto adelantable; diseño condicionado |
| BP-017 | Cuantificación y cotización de la propuesta estructural | BP-007, BP-016 en la modalidad correspondiente | Cotización preliminar adelantable; entrega validada condicionada |
| BP-018 | Cobertura y completitud del presupuesto | BP-003 | Implementación en revisión |
| BP-019 | Recetas con materiales, mano de obra y equipo | BP-003 | Implementable |
| BP-020 | Operaciones manuales y ajustes a propuestas | BP-005, BP-019 | Implementable |
| BP-021 | Historial y versiones de cotizaciones | BP-018, BP-019 | Implementable |
| BP-022 | Cálculos financieros, suministro y cobros | BP-018, BP-019, BP-021 | Implementable |
| BP-023 | Editor interactivo del plano 2D | BP-009, BP-020 | Implementable |
| BP-024 | Usuarios, colaboración y permisos | BP-003 | Implementable |
| BP-025 | Cornisas de fachada y molduras decorativas | BP-005, BP-007, BP-019; integración gráfica con BP-023 | Implementable |
| BP-026 | Banquetas y guarniciones | BP-007, BP-019; validación con BP-009 | Implementable |
| BP-027 | Escaleras entre niveles | BP-004, BP-007, BP-019; validación con BP-009 | Implementable |
| BP-028 | Ubicación configurable, documentos y perfiles normativos versionados | Captura/versiones BP-011; criterios de BP-010; consumo en BP-012 a BP-015; permisos con BP-024 | Gestión en revisión; cálculo/aprobación profesional condicionados |
| BP-029 | Revisión de cotizaciones con Spring AI | BP-018, BP-019 | En revisión |
| BP-030 | Diseño visual y usabilidad de la aplicación | BP-003, BP-018, BP-020 | Implementable |

BP-013 y BP-014 pueden desarrollarse en cualquier orden después de BP-012. La propuesta estructural validada requiere ambos y BP-015. El anteproyecto para presupuesto puede adelantarse con BP-016 y BP-017. No se ofrecen sistemas mixtos mediante una simple combinación de resultados independientes.

## BP-004 Proyecto por niveles y plano por planta

**Resultado:** crear una vivienda de uno o dos niveles y diseñar cada planta sin confundir habitaciones superpuestas verticalmente.

Alcance: niveles con identificador estable, nombre, orden, elevación y altura; relación de cada habitación con un nivel; selector de planta; coordenadas comunes; referencia visual opcional de la planta contigua. La cubierta se representa explícitamente mediante BP-007, sin crear una tercera planta habitable por defecto.

Criterios de aceptación:

- Un proyecto nuevo puede tener planta baja y planta alta; cambiar de planta muestra sus habitaciones y conserva las de la otra.
- Las mismas coordenadas en plantas distintas no se consideran, por sí solas, solapamiento.
- Las referencias entre niveles permiten comparar la posición vertical de los elementos posteriores.
- Eliminar un nivel con contenido requiere una operación explícita; no elimina datos dependientes sin informar al usuario.
- Los proyectos anteriores se conservan en un nivel inicial. La elevación de referencia se identifica como convención y no como levantamiento real; las alturas desconocidas no se inventan.

## BP-005 Espacios y muros físicos

**Resultado:** definir el contorno de un espacio y elegir cuáles de sus lados tienen muro, sin usar el número de paredes para representar su forma.

Alcance: empezar con contorno rectangular; lados abiertos o cerrados; muros con ubicación, longitud, altura y espesor; dos caras identificables; materiales comunes y acabados por cara; función estructural sin determinar, divisoria o de carga propuesta/revisada. La función no se deduce solo del nombre del material. Aberturas con posición horizontal y vertical, tipo y dimensiones respecto al muro.

Criterios de aceptación:

- Una terraza rectangular puede tener cero, dos, tres o cuatro lados cerrados; su forma permanece rectangular.
- El número de muros se deriva de los tramos existentes. Un lado puede tener más de un tramo; no se fuerza una correspondencia uno a uno.
- No se generan piso o techo solamente por crear un espacio; BP-007 administra su presencia.
- Los acabados y el área de cada cara se distinguen de los materiales del cuerpo del muro.
- Puertas y ventanas conservan una identidad y posición en el muro; no se duplican por tener dos caras.
- Las habitaciones y estimaciones anteriores se conservan. Si no puede reconstruirse con certeza su geometría, se solicita completar datos sin convertir automáticamente elementos manuales.
- No se cambian las fórmulas de consumo y merma sin una decisión explícita; las unidades de cada componente deben quedar definidas.

## BP-006 Muros compartidos y costos por habitación

**Resultado:** relacionar un muro con dos espacios y presupuestar una sola construcción, con acabados separados.

Alcance: vinculación manual explícita entre tramos coincidentes; soporte de compartición parcial; responsable de costos comunes; edición y eliminación de relaciones. No requiere detección automática de adyacencias.

Criterios de aceptación:

- Compartir un muro entre A y B crea una relación con un único elemento físico; no conserva dos recetas comunes sumando ambas.
- El sistema asigna un responsable estable, inicialmente la habitación de origen del muro. Los costos comunes completos aparecen solo en ella.
- Los acabados hacia A aparecen en A y los acabados hacia B en B, aunque los materiales sean diferentes.
- La suma de subtotales de habitaciones coincide con el total del proyecto. La asignación no cambia al recargar, reestimar o repetir la vinculación.
- Si solo coinciden tres metros de un lado de cinco, se distingue el tramo compartido del resto. Diferencias de altura o elevación se representan por tramos/superficies explícitos o se rechazan con explicación; no se unifican suponiendo coincidencia total.
- Las aberturas comunes se descuentan una vez del cuerpo del muro y se reflejan en las caras que correspondan.
- Editar la geometría compartida actualiza ambas representaciones; un cambio incompatible no rompe silenciosamente el vínculo.
- Al eliminar la habitación responsable, si el muro sigue perteneciendo a otra, se reasignan sus costos comunes a la restante y se eliminan únicamente los acabados que dejan de corresponder.
- Caso de prueba: costo común 1,000, acabado A 200 y acabado B 300 → A 1,200, B 300, proyecto 1,500; nunca 2,500.

## BP-007 Pisos cubiertas y entrepisos

**Resultado:** definir piso y cubierta de manera independiente y representar una losa entre plantas una sola vez.

Alcance: superficies físicas con contorno y elevación, caras superior/inferior, relación con uno o varios espacios y componentes comunes/acabados; huecos para escaleras u otros vacíos. No incluye aún el diseño de la escalera ni dimensionamiento estructural.

Criterios de aceptación:

- Un patio puede tener piso sin cubierta y una terraza puede tener cubierta con lados abiertos.
- Una losa puede servir como techo de un espacio inferior y piso de uno o varios superiores; no se exige que sus particiones coincidan.
- Concreto, refuerzo y otros componentes comunes de la misma losa se contabilizan una sola vez y se asignan a una habitación responsable estable.
- Acabados superiores e inferiores se asignan a los espacios correspondientes, con áreas y límites explícitos para evitar duplicaciones.
- Los huecos reducen las superficies aplicables y se conservan al recalcular. No se genera material sobre un vacío.
- Eliminar una relación con una habitación no elimina una losa todavía utilizada por otras; se reasignan los costos comunes cuando corresponda.

## BP-008 Contornos irregulares y espacios abiertos

**Resultado:** dibujar y estimar espacios no rectangulares a partir de geometría explícita.

Alcance: captura numérica editable de vértices ordenados de un polígono simple, vista previa y lados vinculados a tramos de muro. Arrastrar y soltar no es necesario para cumplir el ticket. La condición de abierto/cerrado se conserva separada del contorno.

Criterios de aceptación:

- Una habitación en L registra su contorno real, área y longitudes de lados; no usa ancho × largo como área real.
- Se rechazan contornos degenerados o que se crucen a sí mismos, con ubicación o identificación del error.
- Cambiar un contorno con materiales o vínculos existentes exige conservarlos de forma válida o explicar qué debe corregirse; no se borran automáticamente.
- Los lados abiertos no producen muros ficticios. La presencia de piso/cubierta sigue lo definido en BP-007.
- Pruebas con rectángulo y L de dimensiones conocidas verifican áreas, perímetros y superficies; rotar o invertir el orden válido de los vértices no altera las cantidades.

## BP-009 Validación geométrica del plano

**Resultado:** impedir geometría inconsistente y explicar al usuario qué debe corregir.

Criterios de aceptación:

- Se rechaza la intersección de interiores de habitaciones de una misma planta; compartir bordes es válido. Las plantas distintas se evalúan separadamente.
- Se impide que el contorno de un espacio exceda el terreno definido. Los retiros legales no se inventan: se evalúan solo cuando exista un límite edificable explícito.
- Se validan contornos, dimensiones positivas, coincidencia de tramos compartidos y posiciones/elevaciones de superficies relacionadas.
- Las aberturas deben caber en su muro y no intersectarse entre sí; se usan ambas coordenadas para permitir ubicaciones diferentes en altura.
- Mover o redimensionar no puede dejar vínculos compartidos inconsistentes. El error indica elementos afectados y conserva el último estado válido.
- Los espacios desconectados generan una advertencia, no una prohibición general.
- La misma validación se ejecuta en API y pantalla. La tolerancia geométrica y las unidades se documentan y prueban antes de aplicar comparaciones de coincidencia.
- No se presenta «plano válido» como certificación estructural ni como verificación completa de habitabilidad o reglamentos arquitectónicos.

## BP-010 Especificación del motor estructural

Avance de investigación: [evidencia de Sombrerete y referencias de análisis](../BP-010.md#avance-del-10-de-diciembre-de-2026). Perfil y revisión especializada pendientes.

**Resultado:** resolver la investigación técnica necesaria para implementar cálculos reales sin inventar fórmulas, requisitos normativos o propiedades del terreno.

Entregables y criterios de aceptación:

- Especificación de capacidades para viviendas de hasta dos niveles, los tres sistemas acordados y sus límites: geometrías, materiales, conexiones, cargas, cimentaciones y casos no soportados.
- Identificar jurisdicción inicial, normas/ediciones aplicables y alcance de su implementación. Esta selección de producto requiere resolución explícita antes de habilitar comprobaciones normativas; no se asume que una norma sirve para cualquier ubicación.
- Evaluar alternativas de motor, dependencias y licencias; seleccionar una ruta de implementación con evidencia y registrar sus limitaciones.
- Definir los datos obligatorios por tipo de análisis, su fuente y unidades, incluidos los geotécnicos que requiera el diseño de cimentación. Distinguir valores medidos, especificados y supuestos preliminares.
- Definir casos de referencia independientes y tolerancias de comparación para análisis, dimensionamiento y cuantificación de cada sistema, con revisión de un especialista competente.
- Entregar una decisión técnica y especificaciones suficientemente concretas para BP-011 a BP-015. Una interfaz vacía, reglas empíricas sin justificación o texto generado por IA no satisfacen el ticket.
- Si faltan decisiones o acceso a referencias/licencias, entregar el estudio y señalar el bloqueo exacto; no declarar implementado el cálculo.

## BP-011 Datos estructurales y versiones

Implementación de captura e historial: [BP-011](../BP-011.md). No habilita cálculo ni aprobación; los datos específicos del método dependen de cerrar BP-010.

**Resultado:** reunir la información de cálculo manteniendo el flujo arquitectónico sencillo.

Criterios de aceptación:

- El usuario declara proyecto de uno/dos niveles, uso, ubicación y preferencias; el sistema solicita datos adicionales según la capacidad seleccionada en BP-010.
- Se registra procedencia de dimensiones, materiales y datos del suelo. Ningún dato desconocido se reemplaza por un valor de diseño oculto.
- Se distinguen borrador arquitectónico, propuesta preliminar, cálculo ejecutado y versión revisada. Una ejecución puede contener incumplimientos; «calculado» no significa «cumple».
- Cada ejecución conserva una instantánea de geometría, datos, supuestos, motor y normativa/versiones utilizadas.
- Cambiar entradas marca como desactualizados los resultados dependientes, conserva los anteriores y exige una nueva ejecución para actualizar su revisión.
- Los permisos de revisión y el registro del responsable deben definirse con el mecanismo de identidad correspondiente; un botón de aprobación anónimo no constituye revisión profesional.

## BP-012 Análisis global y cargas

Avance parcial: [inventario de cargas y revisión previa por captura](../BP-012.md). El análisis global sigue pendiente.

**Resultado:** analizar el edificio completo mediante el motor especificado en BP-010.

Criterios de aceptación:

- Construir el modelo de elementos, apoyos y conexiones de ambas plantas, incluidas losas y cimentación según el alcance validado.
- Ejecutar los casos y combinaciones de carga requeridos por el perfil implementado, incluyendo las acciones gravitacionales y laterales que correspondan. Su origen queda trazado.
- Informar inestabilidad del modelo, conexiones incompletas, datos insuficientes, errores del solucionador y casos fuera de alcance; no sustituir fallos por resultados supuestos.
- Las discontinuidades se evalúan según el sistema y apoyos modelados; no se condena automáticamente cualquier elemento desalineado entre pisos.
- Resultados y unidades son reproducibles; superan los casos independientes de referencia y las tolerancias aprobadas para esta capacidad.

## BP-013 Diseño de mampostería confinada

Avance parcial: [expediente de mampostería](../BP-013.md). Captura, ubicación declarada de castillos y cadenas, e historial. El dimensionamiento y las comprobaciones siguen pendientes.

**Resultado:** dimensionar y comprobar la solución de mampostería confinada dentro del alcance verificado.

Criterios de aceptación:

- Considerar el sistema de muros y sus elementos de confinamiento, aberturas, conexiones con losas y cimentación según las especificaciones de BP-010.
- Proponer dimensiones y refuerzos únicamente dentro de las capacidades validadas y comprobar su respuesta con el análisis global.
- Los castillos y cadenas conservan su función en este sistema; no se sustituyen por reglas de columnas y trabes de un marco sin justificación del modelo.
- Entregar comprobaciones, cantidades y memoria trazable; identificar requisitos incumplidos y casos no soportados.
- Superar los casos independientes de referencia del sistema y registrar la revisión especializada del método implementado antes de ofrecer resultados como capacidad validada.

## BP-014 Diseño de marcos de concreto armado

Avance parcial: [expediente de marcos](../BP-014.md) con nodos, columnas, trabes e historial. El análisis y el dimensionamiento siguen pendientes.

**Resultado:** dimensionar y comprobar marcos de concreto armado dentro del alcance verificado.

Criterios de aceptación:

- Modelar columnas, trabes, conexiones, losas, apoyos y cimentación según la especificación validada.
- Distinguir la función de los muros y su participación prevista en el modelo; no asumir que todos soportan carga ni ignorar sus efectos sin documentarlo.
- Proponer secciones y refuerzos y comprobarlos con el análisis global; no dimensionar cada elemento de forma aislada.
- Entregar comprobaciones, cantidades, limitaciones y memoria trazable.
- Superar los casos independientes de referencia del sistema y la revisión especializada del método implementado antes de habilitar esta capacidad como validada.

## BP-015 Estructuras mixtas

**Resultado:** permitir soluciones con mampostería y marcos de concreto combinados, verificando su interacción.

Criterios de aceptación:

- Declarar exactamente qué combinaciones están soportadas por el motor y cuáles requieren un alcance posterior; no aceptar cualquier mezcla por defecto.
- Representar las funciones de cada componente, transferencia de cargas, conexiones y continuidad entre sistemas y niveles.
- Realizar análisis y comprobaciones compatibles del conjunto; no dar por válida la mezcla porque sus partes cumplen por separado.
- Explicar por qué se acepta o rechaza una configuración y qué información falta.
- Superar referencias independientes para las combinaciones habilitadas, incluida revisión especializada. La versión estructural completa no se entrega sin al menos las combinaciones mixtas expresamente definidas y validadas en BP-010.

## BP-016 Propuesta estructural desde el plano

**Resultado:** comparar opciones de ubicación para la estructura de una vivienda de una o dos plantas desde el plano arquitectónico.

### Anteproyecto para presupuesto

Avance parcial: [alternativas geométricas y selección guardada por captura](../BP-016.md). El predimensionamiento y la integración con la cotización siguen pendientes.

- Generar alternativas de ubicación y función para elementos como columnas y trabes a partir de una captura versionada. Considerar muros, aberturas, pisos, cubiertas y restricciones declaradas, como mantener libre una cochera.
- Mostrar por alternativa las comprobaciones geométricas y de consistencia ejecutadas, por ejemplo, conexiones entre extremos e interferencias con aberturas. Identificar datos faltantes y restricciones que impiden proponer una ubicación.
- Mostrar secciones tentativas únicamente cuando haya una base técnica documentada. Registrar el origen de los datos, los supuestos y la regla versionada. Si faltan datos o fundamento, dejar la sección pendiente.
- Mostrar el estado preliminar y las comprobaciones estructurales pendientes en cada alternativa. Consultar, comparar o seleccionar una opción para presupuesto puede hacerse con el perfil normativo pendiente en BuildPilot. La selección para presupuesto conserva intacto el plano arquitectónico.

### Diseño estructural validado

- Evaluar las alternativas dentro de las capacidades aprobadas en BP-010 a BP-015. Las dimensiones y los refuerzos de una propuesta ejecutiva requieren análisis, comprobaciones y revisión especializada.
- Explicar restricciones satisfechas, incumplimientos y diferencias entre alternativas. Si se agotan las opciones, informar los límites de la búsqueda.
- Pedir aceptación explícita antes de materializar una alternativa que cambie la distribución o ubique un apoyo dentro de un espacio. La aceptación crea una sola versión con identidades estables. Repetirla no duplica elementos ni cantidades.

## BP-017 Cuantificación, cotización y entrega estructural

**Resultado:** cotizar la alternativa seleccionada con trazabilidad al plano, la propuesta y las tarifas de esa versión.

Avance parcial: [presupuesto preliminar por alternativa](../BP-017.md) con cantidades geométricas, tarifas declaradas, historial y PDF. Permite vincular un presupuesto a la cotización y sumar sus partidas revisadas para planeación. Incluye longitud de trabes por espacio responsable; siguen pendientes la conciliación automática, el reparto de importes y la asignación de otros componentes.

- En el anteproyecto, calcular las cantidades y los costos que permita la información declarada. Identificar partidas pendientes, supuestos, exclusiones, materiales sin precio y resultados desactualizados. El acero que requiera despiece queda pendiente mientras falte el detalle.
- En pantalla y en el PDF, mostrar **Estimación preliminar para presupuesto. Requiere revisión estructural antes de construir.** Vincular la cotización a la versión del anteproyecto. Seleccionarla o cotizarla mantiene su estado preliminar.
- Contar una sola vez cada cimentación, columna, trabe, muro y losa. Asignar los componentes comunes a una habitación responsable estable y los acabados a su cara o espacio. Si no aplica ninguna habitación, usar una partida explícita de proyecto.
- Conciliar los totales por habitación y por proyecto. Al sustituir elementos ya presupuestados, identificar los reemplazos para evitar cargos duplicados.
- Para la entrega validada, exportar presupuesto y memoria de cálculo de la misma versión, con unidades, reglas, cantidades de material y refuerzo sustentadas en sus especificaciones, y su procedencia.

## Orden de implementación de los módulos comerciales

La numeración identifica alcance, no obliga a terminar todo el motor estructural antes de mejorar la cotización. Después de BP-003 se pueden desarrollar BP-018 y BP-019, y adelantar BP-024. BP-020 integra el modelo geométrico de BP-005; las propuestas estructurales se integran cuando exista BP-016. BP-021 y BP-022 no necesitan esperar al motor estructural. BP-023 requiere el modelo y las validaciones del plano.

Las funciones que requieran autor identificado, acceso compartido o revisión profesional deben integrar BP-024 antes de habilitarse para varios usuarios. En ejecución local con un solo usuario se conserva la identidad explícita del propietario; no se simulan colaboradores ni revisores.

## BP-018 Cobertura y completitud del presupuesto

Implementado en PR #22; conserva su independencia de revisión estructural.

Implementación y límites: [BP-018](../BP-018.md).

**Resultado:** distinguir una cotización preliminar de una completa dentro del alcance elegido, sin confundir información faltante con costo cero.

Criterios de aceptación:

- Cada elemento o trabajo registra uno de estos estados: pendiente de definir, pendiente de presupuestar, presupuestado, excluido o no aplica.
- La ausencia de materiales, cantidades, mano de obra, equipo o precios requeridos produce un pendiente específico; no se interpreta automáticamente como «no aplica». La evaluación usa los recursos que corresponden al trabajo, sin exigir equipo o materiales que expresamente no necesita.
- El alcance define lo que se está cotizando. «Solo muros, sin acabados» puede estar completo si los trabajos incluidos están resueltos y las exclusiones quedan explícitas.
- La pantalla y el PDF muestran alcance, pendientes y exclusiones, localizando habitación, elemento, trabajo y dato faltante.
- Se permite guardar y descargar una cotización preliminar. Solo se marca completa dentro de su alcance cuando no quedan pendientes; no se presenta como obra integral por esa sola condición.
- Un cambio que invalide cantidades, costos o resultados requeridos vuelve a evaluar la completitud del borrador. Las versiones históricas permanecen intactas.
- El estado de completitud presupuestaria es independiente del estado de cálculo/revisión estructural y de la versión comercial.
- En BP-022, un material del cliente conserva sus requisitos de especificación y cantidad; no tener precio de venta al contratista no lo convierte en faltante de cobro. Su valor referencial desconocido se señala separadamente, sin inventarlo.

## BP-019 Recetas de obra y recursos

Implementación: [guía funcional BP-019](../BP-019.md).

**Resultado:** administrar recetas reutilizables con materiales, conceptos de mano de obra y uso de equipo, cada uno con su unidad y regla de cuantificación.

Alcance: pantalla y API para crear, consultar, editar, duplicar y desactivar recetas; catálogos de materiales, mano de obra y equipo; composición, versiones y aplicación a elementos. Las recetas estructurales consumen las dimensiones y refuerzos calculados, sin sustituir el motor estructural.

Criterios de aceptación:

- Una receta define nombre, descripción, unidad de trabajo y recursos. Cada recurso registra tipo, unidad, consumo o cantidad vinculada, tarifa/precio y procedencia de su cantidad.
- Se distinguen construcción común y acabados por cara. Una receta compuesta puede contener trabajos de diferentes unidades mediante subpartidas o vínculos explícitos a la geometría correspondiente.
- Cada concepto de mano de obra configura su propia modalidad: destajo o tiempo. No se configura una única unidad de cobro para toda la solución del muro.
- Destajo admite tarifa por m², metro lineal, pieza u otra unidad explícita del trabajo. La cantidad se obtiene del área, longitud o número de piezas aplicable.
- Por tiempo admite tarifa por hora o jornada y rendimiento del trabajador/cuadrilla. Las conversiones entre horas y jornadas son explícitas y configurables; no se inventa la duración de una jornada.
- Una solución de muro puede incluir colocación de block por m², castillos/cadenas por metro lineal, acabado y pintura por m² de cada cara e instalación de puertas/ventanas por pieza. Cada cantidad se obtiene de su elemento real, no de los m² del muro para todos los trabajos.
- El equipo registra unidad de uso, consumo y tarifa. La merma aplica a materiales; los tiempos de mano de obra y equipo se calculan con sus consumos/rendimientos definidos.
- Se muestran cantidades y costos por recurso, subtotales de materiales, mano de obra y equipo y total del trabajo. La geometría, cálculo estructural o captura manual que origina cada cantidad es identificable.
- Aplicar la receta conserva la versión, consumos y precios/tarifas utilizados. Cambiar el catálogo o la receta no reescribe sus aplicaciones ni versiones comerciales existentes.
- Se permite ajustar una aplicación concreta sin modificar la receta original. Actualizar aplicaciones muestra diferencias de cantidades/costos y exige seleccionar cuáles se actualizan.
- Desactivar impide nuevas aplicaciones y conserva las anteriores. Duplicar crea una receta independiente.
- Si una tarifa incluye varios trabajos, estos se identifican para evitar cobrarlos nuevamente. No se suma destajo y tiempo para el mismo trabajo por defecto.
- La mano de obra ya calculada por receta no vuelve a sumarse como mano de obra global. Los importes adicionales se registran como conceptos separados; los importes globales anteriores no se descartan ni se reinterpretan silenciosamente.
- No se suministran consumos constructivos universales supuestos; las recetas de ejemplo identifican su carácter y las especificaciones que requieren validación.

## BP-020 Operaciones manuales y ajustes

Implementación: [guía funcional BP-020](../BP-020.md).

**Resultado:** editar elementos y partidas desde la interfaz, incluidas las aplicaciones de recetas y las propuestas automáticas existentes.

Criterios de aceptación:

- Agregar, editar y quitar elementos, materiales, conceptos de mano de obra y equipo mediante pantalla y API, con unidades y procedencia de cantidades explícitas.
- Ajustar una receta aplicada sin alterar la original; identificar qué campos o recursos fueron modificados manualmente.
- Recalcular cantidades/costos afectados y evaluar nuevamente BP-018. Una cantidad manual no se convierte silenciosamente en automática al recalcular.
- Cambiar geometría, apoyos, función o especificaciones estructurales invalida los resultados de cálculo/revisión dependientes. Cambiar solo un acabado actualiza las cantidades y costos pertinentes; si altera entradas de carga del modelo, también invalida su cálculo.
- Mantener los vínculos de muros/losas compartidos y la asignación única de componentes comunes. La eliminación explica sus efectos sobre otras habitaciones.
- Antes de regenerar una propuesta, mostrar ajustes manuales afectados y permitir conservarlos o reemplazarlos. Conservar una restricción incompatible con la nueva propuesta requiere resolverla; no se anuncia cálculo válido sin comprobarla.
- No se modifican versiones comerciales inmutables. Las nuevas propuestas y ediciones trabajan sobre un borrador y conservan la trazabilidad disponible.

## BP-021 Historial y versiones comerciales

Implementación: [guía funcional BP-021](../BP-021.md).

**Resultado:** conservar lo cotizado aunque cambien después el proyecto, las recetas o el catálogo.

Criterios de aceptación:

- Mantener un presupuesto de trabajo editable por proyecto y permitir guardar versiones numeradas explícitamente, incluyendo versiones preliminares.
- Cada versión conserva alcance, exclusiones, pendientes, cantidades, recetas, precios, tarifas, responsables de suministro y configuración/resultados financieros disponibles.
- Registrar fecha, autor identificado y nota del cambio. La versión comercial es independiente de la versión de cálculo estructural, pero conserva su referencia y estado cuando existe.
- Las versiones guardadas son inmutables. Una corrección crea una nueva versión; cambiar un material o receta no altera versiones anteriores.
- Descargar una versión anterior conserva su contenido económico original. La exportación no depende de consultar valores actuales del catálogo; se conserva el documento emitido cuando exista.
- Comparar versiones mostrando partidas agregadas/eliminadas y cambios de cantidades, precios, tarifas, suministro, alcance y total.
- Usar una versión anterior como base de un nuevo borrador sin modificarla ni reemplazar silenciosamente la geometría o estructura actual.
- Guardar una versión no implica aprobación del cliente, completitud presupuestaria ni revisión estructural.
- Al incorporar BP-022, sus datos financieros y de suministro forman parte de la instantánea; los pagos posteriores se mantienen en un registro separado.

## BP-022 Finanzas suministro y seguimiento de cobros

**Resultado:** calcular el precio al cliente, distinguir sus materiales de los suministrados por el contratista y registrar los cobros sin modificar versiones cotizadas.

### Composición y orden financiero

- Costo directo a cobrar = materiales a cargo del contratista + mano de obra + uso de equipo y conceptos adicionales explícitos a su cargo, sin duplicar partidas ya incluidas.
- Indirectos: una modalidad por cotización, importe fijo o porcentaje del costo directo a cobrar.
- Subtotal de costo = costo directo a cobrar + indirectos.
- Utilidad: una modalidad por cotización, importe fijo o porcentaje del subtotal de costo. El porcentaje es recargo sobre costo, no margen sobre precio de venta.
- Precio antes de descuento = subtotal de costo + utilidad.
- Descuento: una modalidad, importe fijo o porcentaje del precio antes de descuento. Se aplica después de utilidad y antes de impuestos.
- Base después de descuento = precio antes de descuento − descuento.
- Impuestos: conceptos con nombre y tasa configurables por cotización, sin activar ninguno por defecto; se aplican sobre la base después del descuento acordada. Se muestran sus importes y no se presupone cumplimiento fiscal por configurarlos.
- Total a pagar al contratista = base después de descuento + impuestos configurados.
- Cada base, modalidad e importe es visible. No se suman simultáneamente porcentaje e importe fijo de un mismo concepto. Los resultados conservan las reglas de redondeo monetario actuales, documentadas y probadas; se usa cálculo decimal en el backend.
- Se validan importes no negativos, cantidades/unidades y descuentos que no excedan su base. Tasas especiales, retenciones o impuestos compuestos no se inventan dentro del alcance inicial.

### Materiales suministrados por el cliente

- Asignar quién suministra cada material: cliente o contratista. Ofrecer aplicar la selección a toda una partida sin perder la posibilidad de elegir por material.
- Por ejemplo: block del cliente y cemento/arena del contratista dentro de la misma solución de muro.
- Mantener todos los materiales necesarios para ejecutar la obra, incluidos los del cliente, con sus cantidades, unidades y especificaciones.
- Generar listas separadas de materiales del cliente y del contratista. Los valores estimados del material del cliente se identifican como referencia, no como importe de cobro.
- Excluir los materiales del cliente del costo directo a cobrar, las bases porcentuales de indirectos/utilidad y, por tanto, del precio cobrado por esos suministros. Los importes fijos configurados no se reinterpretan como porcentajes.
- Registrar gestión de compras o coordinación del suministro mediante una partida explícita cuando se cobre ese servicio.
- Distinguir responsable de compra de disponibilidad en obra. Asignar «cliente» no equivale a «comprado» o «entregado»; registrar disponibilidad sin afirmar gestión completa de almacenes o compras.
- Si el cliente no consigue un material, permitir pasarlo al contratista mostrando la variación de cobro y sus efectos financieros antes de confirmar. Si ya hay versión guardada, conservarla y generar una nueva para el cambio económico.
- Pantalla y PDF separan materiales del cliente, suministros/trabajos del contratista y total a pagar al contratista. Si se muestra costo referencial de toda la obra, no se confunde con el precio de venta ni se suma dos veces.
- Caso de prueba: cliente aporta block; contratista aporta mortero, mano de obra y equipo. El block aparece en su lista de compra y su costo no entra en las bases porcentuales ni en el cobro del contratista.

### Anticipos y pagos

- Registrar anticipos/pagos con fecha, importe, método y referencia, vinculados a una versión específica de cotización.
- Mostrar total cotizado al contratista, total cobrado y saldo pendiente. El costo referencial de materiales comprados por el cliente no forma parte de la deuda con el contratista.
- Los cobros reducen saldo, no modifican el precio ni la instantánea comercial. Crear una nueva versión no traslada sus pagos automáticamente.
- Anular o corregir un registro conserva el historial. No se eliminan silenciosamente movimientos ya registrados ni se sobrescriben cotizaciones para cuadrar saldos.
- Caso de prueba: total a cobrar 100,000; anticipo 30,000 y pago 20,000 → cobrado 50,000 y saldo 50,000.
- No se incluyen facturación fiscal, conciliación bancaria, pasarelas de pago ni contabilidad completa. Si surgen sobrepagos, devoluciones o traslados entre versiones, se debe acordar su política antes de ejecutarlos; no se resuelven ocultando diferencias.

## BP-023 Editor interactivo del plano 2D

**Resultado:** combinar dibujo con mouse y captura numérica precisa para diseñar y editar las plantas.

Criterios de aceptación:

- Crear espacios mediante medidas o dibujo y ajustar después dimensiones exactas; representar ambos métodos sobre el mismo modelo persistido.
- Mover y redimensionar con el mouse, con ajuste a cuadrícula, esquinas y bordes; las referencias y medidas se muestran en unidades explícitas.
- Dibujar polígonos irregulares mediante puntos y editar sus vértices, respetando BP-008/BP-009.
- Seleccionar un muro y colocar puertas/ventanas con posición horizontal/vertical y dimensiones verificables.
- Cambiar de planta y mostrar opcionalmente la planta contigua como referencia tenue, sin editarla accidentalmente.
- Mostrar/ocultar capas de cotas, áreas y elementos estructurales disponibles. Los elementos propuestos/calculados no se presentan como revisados por aparecer en una capa.
- Deshacer y rehacer operaciones geométricas y sus cambios dependientes como unidades coherentes, sin revivir vínculos inválidos ni alterar versiones comerciales guardadas. El historial de deshacer no sustituye las versiones ni la auditoría.
- Mostrar visualmente elementos involucrados en un error y conservar el último estado válido cuando se rechaza una operación, aplicando las mismas reglas que la API.
- Detectar tramos coincidentes y ofrecer vincularlos como muro compartido mediante confirmación; no fusionar automáticamente materiales o costos.
- La edición gráfica respeta los ajustes manuales y advierte los efectos sobre estructura, cantidades y costos según BP-020.

## BP-024 Usuarios colaboración y permisos

**Resultado:** permitir al propietario trabajar inicialmente solo y agregar colaboradores con acceso controlado por proyecto.

| Rol | Permisos funcionales |
| --- | --- |
| Propietario | Administrar proyectos, colaboradores y permisos; editar y emitir cotizaciones. |
| Editor | Diseñar y presupuestar los proyectos que tiene asignados. |
| Consulta | Ver los proyectos asignados y descargar sus documentos sin modificarlos. |

Criterios de aceptación:

- Cada persona utiliza una cuenta propia con autenticación y gestión de sesión. El método concreto se selecciona durante implementación sin exigir un portal de cliente ni un proveedor comercial nuevo por defecto.
- El propietario puede invitar o habilitar colaboradores, asignar proyectos y revocar acceso. El permiso se comprueba en backend además de ocultar acciones en pantalla.
- Los usuarios no pueden consultar o modificar proyectos/documentos no asignados cambiando identificadores o usando directamente la API.
- Registrar quién realizó cambios y cuándo; conservar trazabilidad de modificaciones relevantes, emisión de versiones y movimientos de cobro sin exponer secretos.
- Evitar sobrescrituras silenciosas cuando dos usuarios editan la misma versión de un dato: detectar conflicto y permitir revisar la versión vigente antes de reintentar. No se exige edición simultánea en tiempo real para cumplir este ticket.
- La revisión estructural requiere permiso específico, responsable identificable y vínculo con una versión concreta. Ser propietario/editor no prueba por sí solo competencia profesional ni habilita automáticamente la revisión.
- Los cambios invalidantes marcan la revisión estructural afectada como desactualizada, conservando su historial.
- Los clientes no necesitan cuenta en la versión inicial. El propietario/editor captura sus decisiones, incluidos los materiales que pueden suministrar; entrega cotizaciones en PDF legible e imprimible.
- Las exportaciones acordadas incluyen cotizaciones, listas de materiales y planos disponibles. Deben respetar permisos y mostrar versión/alcance; no se presupone un formato CAD, BIM u otra integración no definida.
- No incluye todavía portal del cliente, conexión con proveedores, sistemas contables ni pasarelas de pago. La colaboración no cambia automáticamente quién puede cobrar, aprobar descuentos o emitir versiones: cualquier permiso fino adicional se define antes de habilitarlo.

## BP-025 Cornisas de fachada y molduras decorativas

**Resultado:** definir, representar y cotizar cornisas que sobresalen de la fachada y molduras decorativas interiores o exteriores como elementos identificables del proyecto.

Alcance: captura numérica de recorrido por tramos, ubicación en un nivel y asociación con la cara de un muro o borde de cubierta correspondiente; altura de colocación, perfil o sección, dimensiones, saliente y material o solución constructiva. La captura numérica y vista previa deben funcionar sin exigir arrastrar y soltar; la edición con mouse se integra con BP-023 cuando esté disponible.

Criterios de aceptación:

- Se pueden registrar tanto una cornisa exterior superior de fachada como una moldura decorativa interior o exterior, sin confundirlas con el cuerpo del muro ni con el acabado completo de su cara.
- Cada elemento tiene ID estable, nombre, tipo, recorrido medido, nivel, soporte/cara o borde asociado, altura y dimensiones explícitas. Se indica desde qué referencia se mide la altura y cuánto sobresale; los datos desconocidos quedan pendientes, sin dimensiones ni consumos inventados.
- Se permiten varios tramos y colocación parcial: una moldura no debe recorrer todo el perímetro por defecto. Su longitud se deriva de los tramos configurados. El perfil/sección y sus medidas permiten representar su forma sin exigir un catálogo comercial externo ni un modelo 3D completo.
- El plano 2D muestra su recorrido mediante una representación distinguible y una leyenda. Una elevación o detalle de sección con medidas permite entender altura, perfil y saliente. Los documentos de plano disponibles permiten identificar estos elementos; no se exige exportación CAD/BIM.
- Los materiales, mano de obra, equipo y acabados se definen mediante recetas de BP-019. Cada recurso o trabajo conserva su unidad y regla de cantidad: metros lineales, piezas, área o volumen según corresponda, y cobro por destajo o tiempo para mano de obra. No se aplica el área del muro como cantidad universal.
- Ejemplo de cuantificación: una moldura de dos tramos de 3 y 2 m produce 5 m lineales antes de merma; si cada pieza cubre 2 m, se requieren 3 piezas completas cuando esa regla de compra esté configurada. Una cornisa de concreto puede incluir concreto, acero, cimbra, acabados, mano de obra y equipo, cada uno con su propia medición. No se deduce el refuerzo de una regla genérica de longitud o volumen.
- El costo se identifica en el desglose y PDF de cotización, asignado a una habitación responsable estable o a una partida de fachada explícita. Un mismo recorrido físico no se duplica por estar relacionado con varios espacios; sus acabados independientes conservan su asignación. Se mantiene la reconciliación entre subtotales y total.
- Editar medidas o recorrido recalcula cantidades derivadas y costos usando las reglas de la receta aplicada, conservando identidad y ajustes manuales según BP-020. Si falta información para cuantificar, se muestra un pendiente conforme a BP-018; no se interpreta como costo cero ni se modifican versiones comerciales guardadas.
- Mover o eliminar el soporte no deja referencias huérfanas ni elimina silenciosamente elementos presupuestados: se conserva una relación válida o se explica el conflicto y se solicita resolverlo. Las validaciones geométricas aplicables se integran con BP-009.
- Capturar o presupuestar una cornisa no implica comprobar su estabilidad. Si necesita revisión de soporte, anclaje, voladizo o carga, se registra su estado pendiente y se integra con los datos y resultados estructurales cuando estén disponibles en BP-011 a BP-017 y con la revisión identificada de BP-024. No se presenta como revisada por tener materiales asignados.
- Se preservan proyectos anteriores sin generar cornisas ni molduras automáticamente.

Este ticket no implementa un motor estructural adicional ni obliga a terminarlo para capturar geometría y presupuesto. Las integraciones con cobertura, ajustes, historial, finanzas y permisos respetan BP-018 a BP-024 cuando esas capacidades estén disponibles.

## BP-026 Banquetas y guarniciones

**Resultado:** modelar y presupuestar banquetas como elementos exteriores medidos, con sus capas, acabados y guarniciones opcionales.

Alcance: contorno explícito o recorrido por tramos con ancho, espesor y elevación; pendiente cuando exista; vinculación con el proyecto y su nivel de referencia. Reutiliza superficies de BP-007 sin crear una habitación ficticia. Captura numérica con vista previa; edición gráfica integrada con BP-023 cuando esté disponible.

Criterios de aceptación:

- Cada banqueta tiene ID estable, nombre, ubicación, contorno o recorrido, ancho y medidas verificables. El recorrido y ancho deben producir una superficie sin cruces ni áreas duplicadas; las uniones/esquinas tienen geometría explícita y no se suman como rectángulos solapados.
- Se distinguen espesor constructivo, elevación y pendiente. La pendiente registra dirección y magnitud o cotas que permitan derivarla; el sistema comprueba su coherencia sin inventar cotas desconocidas. La superficie se representa en planta y un detalle o sección explica espesores y desniveles.
- Se pueden definir capas independientes, como preparación, base, concreto y acabado, y guarniciones opcionales por tramos. No se agregan materiales ni capas por defecto suponiendo una solución universal.
- Cada capa conserva su regla de medición y unidades: área para acabados/preparación, volumen para capas con espesor definido y longitud para guarniciones. Se identifica si el área usada es proyectada o desarrollada y se calcula de forma consistente con la pendiente y geometría capturadas.
- Las recetas de BP-019 incluyen materiales, mano de obra y equipo, con merma y tarifas configuradas por concepto. Una guarnición con sección definida puede derivar volumen; su longitud no sustituye automáticamente todas las cantidades de sus recursos.
- Caso de referencia: banqueta horizontal rectangular de 5 × 1.2 m y capa de concreto de 0.1 m → 6 m² y 0.6 m³ antes de merma. Una guarnición configurada solo en el borde de 5 m produce 5 m lineales, no todo el perímetro.
- Se detectan solapamientos incompatibles con otras superficies o construcciones mediante BP-009. Si un borde o componente físico ya existe, se vincula o se exige conciliarlo; no se duplica su material ni su costo.
- Una banqueta fuera del límite del predio puede registrarse como obra exterior mediante alcance y ubicación explícitos, con advertencia de que no implica propiedad ni autorización sobre vía pública. No se amplía silenciosamente el terreno ni se eluden las reglas del edificio para acomodarla.
- El desglose y PDF identifican la banqueta, sus capas, guarniciones y costos. Se asigna una partida exterior o responsable estable, sin duplicar importes al relacionarla con varios espacios; sus subtotales reconcilian con el proyecto.
- Editar geometría recalcula cantidades derivadas conservando ajustes manuales, versiones históricas y responsables de suministro conforme a BP-020 a BP-022. Datos faltantes producen pendientes de BP-018. Eliminar elementos presupuestados explica sus efectos y no deja referencias huérfanas.
- Las pendientes y dimensiones capturadas no certifican accesibilidad, drenaje ni cumplimiento municipal. Las comprobaciones reglamentarias requieren un perfil explícito y validado; no se asignan valores normativos supuestos.
- Los proyectos anteriores permanecen intactos; no se crean banquetas automáticamente.

No incluye diseño de vialidades, redes pluviales ni rampas de accesibilidad como elemento especializado. Esos alcances pueden definirse en tickets posteriores.

## BP-027 Escaleras entre niveles

**Resultado:** definir y representar una escalera conectada con las elevaciones del proyecto, obtener sus cantidades y presupuestarla sin duplicar entrepisos ni descansos.

Alcance inicial: escaleras de tramos rectos, incluyendo disposiciones recta, en L y en U mediante descansos; interiores o exteriores. Captura numérica con planta y vista lateral o sección. No incluye inicialmente caracol, peldaños compensados ni una generación automática de diseño estructural.

Criterios de aceptación:

- Cada escalera tiene ID estable, nombre, origen y destino con elevaciones explícitas, nivel o niveles relacionados, posición/orientación, ancho, tramos y descansos. Puede conectar planta baja con planta alta o cotas exteriores/intermedias sin crear una planta habitable ficticia.
- La altura total se deriva de las cotas de origen/destino conocidas. Se capturan número entero de contrahuellas, altura de contrahuella, huella y distribución por tramos; el sistema deriva los valores correspondientes y rechaza combinaciones incompatibles dentro de una tolerancia documentada. No inventa elevaciones para completar la escalera.
- Se documenta la convención de conteo: una llegada o descanso puede sustituir la última huella de un tramo; número de huellas y contrahuellas no se igualan automáticamente. Caso de referencia: desnivel de 2.8 m y 16 contrahuellas iguales → 0.175 m por contrahuella; las huellas se cuantifican según los descansos/llegadas modelados.
- Se representan dimensiones y elevaciones de los descansos y la continuidad entre tramos. Los encuentros y cambios de dirección no generan superficies o volúmenes duplicados. La tolerancia y precisión admiten medidas de escalones que no caben en el redondeo de dos decimales de los espacios actuales.
- La vista en planta distingue los tramos, peldaños, descansos y sentido de ascenso; una vista lateral o sección muestra cotas y altura total. Ambas representaciones corresponden al mismo modelo persistido y pueden identificarse en los documentos de plano disponibles.
- La escalera se vincula con los huecos de entrepiso de BP-007. Cuando su recorrido atraviesa una losa, se exige un hueco compatible o se informa el conflicto; nunca se elimina losa ni se crea un hueco silenciosamente. El hueco descuenta sus materiales una sola vez y un descanso compartido con una losa conserva un único componente físico.
- Las validaciones de BP-009 comprueban espacio ocupado, continuidad, intersecciones y altura libre con los obstáculos modelados. Si faltan obstáculos/cotas, la comprobación se identifica como incompleta. Los mínimos de huella, ancho, contrahuella y altura libre solo se verifican contra un perfil reglamentario explícito; no se presenta la consistencia geométrica como certificación de seguridad o accesibilidad.
- La solución constructiva y las recetas de BP-019 distinguen estructura, peldaños, descansos, acabados de huellas/contrahuellas/cara inferior y barandales o pasamanos opcionales. Materiales, mano de obra y equipo se cuantifican por volumen, área, longitud, pieza o tiempo según cada trabajo. La longitud inclinada de un pasamanos no se sustituye por su proyección horizontal.
- El volumen depende de la solución definida, por ejemplo losa inclinada con peldaños o piezas prefabricadas; no se calcula siempre como un bloque macizo. El acero y los anclajes requieren especificaciones o resultados estructurales explícitos, sin deducirlos de una tasa universal por peldaño.
- La escalera se presupuesta una sola vez aunque aparezca en ambas plantas. Se asigna responsable de costos estable y se distingue de los acabados o componentes relacionados. El desglose y PDF permiten revisar sus partidas y reconciliar el total del proyecto.
- Cambiar una elevación de nivel o geometría relacionada exige conservar una conexión válida o explicar el conflicto. Se recalculan cantidades derivadas y se invalidan los resultados estructurales afectados; se conservan ajustes manuales, historial y versiones comerciales según BP-011 y BP-020 a BP-022. No se eliminan vínculos presupuestados sin informar sus efectos.
- Geometría y presupuesto pueden capturarse antes del cálculo estructural. El dimensionamiento de la escalera y sus apoyos solo se ofrece si BP-010 a BP-017 incorporan y validan esa capacidad expresamente; los casos no soportados permanecen pendientes de revisión, sin anunciar una estructura comprobada. La revisión identificada se integra con BP-024.
- Se preservan proyectos anteriores y los huecos de BP-007; no se generan escaleras automáticamente a partir de un hueco existente.

## BP-028 Ubicación configurable y gestión de perfiles normativos

Implementación de gestión y límites de activación: [BP-028](../BP-028.md). Permisos locales de catálogo; revisión profesional y métodos productivos siguen bloqueados por sus dependencias.

**Resultado:** permitir proyectos en ubicaciones distintas y administrar sus documentos y perfiles de cálculo sin confundir disponibilidad de una norma con una capacidad implementada y validada.

Configuración inicial acordada: **Sombrerete, Zacatecas, México**. Es la ubicación sugerida para comenzar, no una restricción global ni la asignación automática de normativa a todos los proyectos. Este ticket registra un requerimiento; no habilita el motor de cálculo.

Alcance: ubicación por proyecto; catálogo de documentos descargables o adjuntos con procedencia; perfiles normativos versionados y selección de un perfil compatible por capacidad. Se conservan tres entidades distintas: ubicación, documento de referencia y reglas de cálculo implementadas.

Criterios de aceptación:

1. **Ubicación por proyecto.** Capturar país, estado/provincia, municipio/localidad y dirección o referencia del sitio; coordenadas geográficas opcionales mientras no las exija el método. Se permiten ubicaciones sin perfil soportado. Los campos desconocidos permanecen pendientes; no se infieren coordenadas, suelo, sismicidad o viento a partir del nombre municipal. Validar coherencia de campos y rangos de coordenadas; no exigir un servicio de geocodificación para la captura manual.
2. **Configuración inicial y proyectos existentes.** Sombrerete se ofrece como sugerencia visible para proyectos nuevos y puede cambiarse. Los proyectos existentes no se reubican automáticamente. La dirección libre actual se preserva y puede completarse con datos estructurados sin inventar valores ni perder historial.
3. **Documentos de referencia.** Permitir descarga desde una fuente autorizada y carga manual de archivos, con título, organismo emisor, jurisdicción declarada, identificador, edición, publicación, reformas y vigencia cuando estén comprobadas. Registrar URL/origen, fecha de obtención, responsable y SHA-256 de los bytes almacenados. Distinguir metadatos declarados de verificados; publicación, fecha de descarga y vigencia no se tratan como equivalentes.
4. **Disponibilidad y condiciones de uso.** Conservar referencia o enlace cuando no esté permitido almacenar o redistribuir el documento. Descargar/adjuntar un archivo no concede derechos adicionales. Si falla la descarga, cambia el contenido o no se puede verificar la fuente, registrar el motivo y conservar la referencia; no sustituir el archivo ni su huella silenciosamente. No se incluye compra automática de normas o acceso a servicios de pago.
5. **Biblioteca e historial documental.** Consultar, filtrar y descargar los documentos disponibles con su edición, fuente y estado. Una revisión nueva conserva la anterior y su huella; dos documentos con el mismo nombre no se consideran automáticamente equivalentes. Archivos referenciados por un cálculo deben conservarse conforme a sus derechos de uso; si solo se permite enlace, mantener metadatos y huella cuando haya sido posible obtenerla y señalar los límites de reproducción, sin prometer disponibilidad externa permanente.
6. **Perfil de cálculo explícito.** Cada versión identifica jurisdicción y ámbito territorial, documentos/ediciones exactos, cláusulas implementadas y excluidas, capacidades CM1/RC1/MX1 u otras expresamente habilitadas, límites de niveles/geometría/uso, entradas y unidades, método y versiones de motor/código, referencias de validación y responsable de revisión. No basta un nombre como «norma mexicana» o «última versión».
7. **Estados y aprobación.** Distinguir BORRADOR, EN_REVISION, APROBADO y RETIRADO por versión y capacidad. La aprobación exige evidencia y revisión identificada según BP-010/BP-024; descargar un PDF, capturar un nombre de responsable o aprobar CI no la produce. Conservar el contenido de cada versión y una bitácora de transiciones, responsables y motivos. No ofrecer aprobación profesional anónima antes de disponer de identidad y permisos adecuados.
8. **Compatibilidad territorial y técnica.** Al elegir ubicación, mostrar perfiles candidatos y por qué son o no compatibles. La selección requiere confirmar el perfil y edición; no aplicar automáticamente CDMX a Sombrerete ni otro municipio por cercanía o similitud. Si una localidad requiere varias disposiciones, el perfil registra el conjunto y resuelve expresamente superposiciones, remisiones y excepciones; las ambigüedades quedan pendientes, sin elegir la regla menos exigente por defecto.
9. **Bloqueo por capacidad.** Autorizar una ejecución estructural solo si el perfil, su capacidad y método están aprobados y disponibles para la ubicación y datos del proyecto. Perfil inexistente, retirado, incompleto o fuera de dominio produce un pendiente o motivo de bloqueo; nunca resultados de cumplimiento simulados. Aprobar marcos no habilita mampostería o un sistema mixto automáticamente. Una capacidad aprobada pero aún no implementada en el producto tampoco permite ejecutar.
10. **Plano y presupuesto independientes.** La falta de perfil estructural no impide dibujar, capturar materiales ni cotizar las capacidades comerciales disponibles. El producto explica qué funciones están disponibles y qué comprobaciones faltan. La estimación y un documento descargado no se presentan como revisión normativa o autorización para construir.
11. **Trazabilidad de cada cálculo.** Conservar en la instantánea BP-011 ubicación y coordenadas utilizadas, perfil y revisión exactos, documentos/huellas disponibles, método/motor, parámetros, supuestos, resultados y revisión. Exportaciones y memoria identifican ese alcance. Una cotización que incluya resultados estructurales señala su versión/estado; no se reescribe un PDF o cotización histórica al actualizar la biblioteca.
12. **Cambios e invalidación.** Cambiar ubicación, coordenadas utilizadas, perfil, edición, reglas o parámetros crea una nueva versión e invalida resultados y revisiones dependientes para el proyecto actual, sin alterar la instantánea anterior. Actualizar el catálogo no reasigna proyectos silenciosamente: se informa la versión nueva y se permite revisar sus efectos. Una retirada o pérdida de elegibilidad bloquea ejecuciones nuevas afectadas y muestra el aviso de vigencia correspondiente al consultar el historial, conservando íntegros los resultados originales. Cambios comerciales de precios no cambian el perfil estructural.
13. **Importación controlada.** Un archivo descargado o adjunto se conserva como referencia. No se ejecuta código contenido en él ni se convierten su texto, un OCR o una interpretación de IA en reglas activas automáticamente. Incorporar reglas calculables exige una versión de implementación, pruebas de referencia, revisión y activación por capacidad.
14. **Permisos y auditoría.** Separar editar ubicación/elegir un perfil permitido de administrar fuentes, publicar reglas y aprobar/retirar perfiles. Integrar permisos por proyecto y administración con BP-024 cuando estén disponibles. Registrar cambios y acciones; el permiso de editar o cotizar no concede competencia para revisión estructural.
15. **Casos verificables.** Antes de cerrar la implementación, demostrar: proyecto de Sombrerete con perfil candidato sin aprobación; localidad sin perfil que conserva plano/presupuesto; descarga fallida y archivo con huella distinta; documento obtenido sin método implementado; perfil aprobado incompatible o retirado que bloquea ejecución; cambio de ubicación/edición que vuelve obsoleta una revisión sin modificar su historial; catálogo actualizado sin reasignación automática; y rechazo de aprobación por un usuario sin permiso. Los fixtures de perfiles para pruebas no se publican como capacidades profesionales aprobadas.

Relación con el trabajo existente:

| Requerimiento | Responsabilidad conservada |
| --- | --- |
| BP-010 | Investigar/seleccionar y validar normativa, métodos, alcance, motor y evidencia de la primera capacidad. BP-028 administra esas decisiones; no las reemplaza. |
| BP-011 | Captura e instantáneas inmutables; integra ubicación estructurada y referencias exactas de perfil/documentos. |
| BP-012 a BP-015 | Implementar análisis y diseño; consumir únicamente perfiles/métodos elegibles para la capacidad solicitada. |
| BP-021/BP-022 | Preservar versiones comerciales e importes; una actualización normativa no modifica cobros o cotizaciones históricas. |
| BP-024 | Identidad, permisos y auditoría para edición, administración y revisión. |

La gestión de ubicaciones y documentos puede implementarse antes de terminar el motor. La activación de cálculo depende de BP-010 y de la implementación/validación de cada capacidad BP-012 a BP-015; no se establece una dependencia circular que exija tener todas las jurisdicciones implementadas para comenzar con Sombrerete.

No incluye soportar automáticamente todos los municipios/países, traducir cualquier norma a código, verificar requisitos de licencias/trámites completos ni certificar una obra para construcción. Nuevas jurisdicciones se incorporan mediante perfiles explícitos, verificables y revisados.

## BP-029 Revisión de cotizaciones con Spring AI

**Resultado:** consultar en lenguaje natural qué partidas del proyecto coinciden con un alcance propuesto y qué datos faltan para cotizarlas. Primera integración de Spring AI en BuildPilot, disponible desde Cotizaciones.

Criterios de aceptación:

- El usuario puede escribir «Quiero cotizar los muros de planta baja sin acabados. ¿Qué me falta?» y ver las partidas que coinciden, las exclusiones sugeridas y los pendientes con el dato faltante.
- La revisión usa el inventario del proyecto abierto, las recetas aplicadas y los pendientes de BP-018. Cada partida remite a un elemento existente y muestra su nivel y espacio. Si el alcance es ambiguo, el asistente pide aclararlo.
- Spring AI usa `ChatClient` para devolver un resultado estructurado. El backend valida las referencias contra el proyecto seleccionado y muestra cantidades, costos y estados a partir de sus propios datos. Si falta información, la presenta como pendiente.
- La revisión es de solo lectura. Las exclusiones son sugerencias y las reglas de cobertura, importes y completitud siguen a cargo del backend.
- La función se activa de forma opcional con un modelo configurado en el backend. Si el modelo no está disponible o devuelve una respuesta inválida, se muestra un mensaje claro y el usuario puede seguir cotizando.
- La primera prueba verifica una consulta por nivel con exclusiones, un alcance ambiguo y una respuesta del modelo con referencias inválidas. Las pruebas automatizadas usan un modelo simulado.

Depende de BP-018 y BP-019. Puede avanzar en paralelo a BP-022. Convertir sugerencias en un borrador editable de alcance queda para una iteración posterior.

[Guía de uso y activación](../BP-029.md).

## BP-030 Diseño visual y usabilidad de la aplicación

**Resultado:** dar a BuildPilot una interfaz coherente y facilitar el trabajo desde la apertura de un proyecto hasta la descarga de una cotización.

Alcance inicial: Proyectos, Plano, Presupuesto y Cotizaciones. Los componentes visuales y patrones de interacción deben poder reutilizarse en las demás pantallas.

Criterios de aceptación:

- Desde Proyectos se puede buscar y abrir una obra. La interfaz muestra el proyecto activo y permite pasar entre Plano, Presupuesto y Cotizaciones sin volver a seleccionarlo ni capturar su ID. Los enlaces directos identifican el proyecto al que pertenecen.
- Cada pantalla tiene una acción principal visible y agrupa las tareas relacionadas. Un sistema visual común define tipografía, color, espaciado, botones, formularios y tablas. Los estados de la obra se distinguen con etiquetas legibles, además del color.
- En Plano, el dibujo conserva protagonismo. Seleccionar un elemento permite ver sus datos y las acciones disponibles junto al dibujo. El nivel y la selección actual son visibles. La edición geométrica interactiva se coordina con BP-023.
- En Presupuesto y Cotizaciones, los importes, el alcance, los pendientes y las acciones de revisión y descarga se encuentran sin recorrer formularios largos. Cada pendiente accionable lleva a la partida o dato que hay que revisar.
- Los formularios muestran unidades, campos requeridos y errores junto al control correspondiente. Ante un error de validación se conserva la captura. La interfaz distingue carga, guardado, fallo y cambios sin guardar, y permite reintentar cuando corresponda.
- Las tareas principales se pueden realizar con teclado, con foco visible, etiquetas claras y contraste suficiente. En pantallas estrechas se pueden revisar pendientes, importes y documentos. Las tablas y el plano tienen controles adecuados a su espacio.
- Antes de cerrar el requerimiento, comparar con la interfaz previa tres tareas en un proyecto de prueba: abrir una obra y ubicar una partida, corregir un pendiente y descargar una cotización. Registrar los pasos y los bloqueos observados, y verificar los flujos con Playwright en escritorio y en pantalla estrecha.

Referencia visual aprobada para Plano: el dibujo ocupa la mayor parte de la pantalla. Los muros se representan con trazos oscuros y las ventanas se distinguen dentro de sus vanos. El azul petróleo resalta el muro seleccionado y la planta activa. El selector de planta, las cotas y el zoom están junto al dibujo. Un panel lateral muestra las medidas y materiales del muro seleccionado y permite abrir su edición mientras se mantiene el plano a la vista. La maqueta de Casa Sombrerete ilustra la interfaz con geometría y medidas de ejemplo.

Puede avanzar por pantallas sobre las funciones existentes. BP-023 mantiene el alcance de edición geométrica del plano.

[Flujos y comparación de usabilidad](../BP-030.md).

## Qué información falta y cuándo

Podemos iniciar BP-004 sin pedir más decisiones estructurales. BP-005 a BP-009 tienen reglas funcionales suficientes y dependen del modelo previo.

Antes de implementar el motor de cálculo deben resolverse en BP-010 la jurisdicción/edición normativa inicial, capacidades exactas, motor y licencias, datos necesarios y validación independiente. No son preguntas que el usuario deba responder para dibujar cada muro: son requisitos del producto y del proceso de ingeniería.

Para cada casa concreta se capturan después sus datos reales, restricciones y condiciones del terreno. No se supone que declarar «dos pisos» aporta toda la información necesaria para dimensionar.

BP-018 a BP-024 tienen alcance funcional suficiente para iniciar sus implementaciones cuando sus dependencias estén disponibles. Las reglas aquí documentadas sustituyen las preguntas ya respondidas en la conversación; no es necesario volver a preguntar modalidad de cobro, versiones inmutables, suministro del cliente ni inclusión de colaboradores.

Los métodos de autenticación, formatos exactos de intercambio de plano y decisiones técnicas de implementación se concretan al implementar, manteniendo el alcance acordado. Políticas no definidas de sobrepagos/devoluciones o transferencias de cobros se resuelven antes de ejecutar esos casos, sin bloquear el registro ordinario de pagos.

Quedan fuera de este conjunto: portal del cliente, integración con proveedores/contabilidad/bancos, facturación fiscal, instalaciones, más de dos niveles, formatos CAD/BIM no acordados y certificación automática para construir. Pueden convertirse en requerimientos posteriores sin modificar los acuerdos anteriores.
