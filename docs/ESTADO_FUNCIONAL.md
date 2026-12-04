# BuildPilot estado funcional

Revisión histórica para Ricardo Herrera · 30 de noviembre de 2026

Actualización del 3 de diciembre: BP-004 a BP-009 están integrados en main. El detalle vigente por niveles, muros físicos, muros compartidos y superficies está en [BP-004](BP-004.md), [BP-005](BP-005.md), [BP-006](BP-006.md) y [BP-007](BP-007.md). [BP-008](BP-008.md) agrega contornos poligonales integrados. [BP-009](BP-009.md) añade validación geométrica integrada. [BP-010](BP-010.md) entrega investigación y pruebas numéricas en una rama de revisión; el cálculo estructural sigue pendiente y condicionado. El contenido restante conserva el diagnóstico inicial de BP-003; no debe usarse como inventario actual de esas capacidades.

BuildPilot permite registrar proyectos y habitaciones, estimar superficies rectangulares, asignar materiales y obtener una cotización con PDF. Este documento describe el comportamiento disponible y las limitaciones que conviene revisar antes de definir el siguiente trabajo.

La base es el merge de BP-002 en main y los cambios de BP-003 preparados en una rama de revisión. Las funciones de BP-003 descritas aquí estarán disponibles en main después de integrar su pull request. Esta revisión no incluye un despliegue.

### Cobertura por módulo

| Módulo | Pantalla | API |
| --- | --- | --- |
| Proyectos y clientes | Crear, consultar, editar, eliminar | Disponible |
| Habitaciones y plano 2D | Crear, seleccionar, editar, eliminar | Disponible |
| Estimación rectangular | Aberturas y seis superficies | Disponible |
| Catálogo de materiales | CRUD, búsqueda, filtros, activar | Disponible |
| Materiales por superficie | Agregar y quitar, consumo y merma | CRUD disponible |
| Plantillas y recetas | Aplicar recetas existentes | Administración disponible |
| Elementos manuales | Sin editor específico | CRUD disponible |
| Cotizaciones | Crear, editar, recalcular, desglose | CRUD disponible |
| Exportación PDF | Descargar cotización guardada | Disponible |
| Usuarios, roles y acceso | Pendiente | Sin autenticación de negocio |

Disponible significa que existe una implementación. La matriz no implica una certificación exhaustiva de todos los módulos históricos. Las pruebas de esta entrega se concentran en estimación, cotización, desglose y exportación.

### Flujo principal

Proyecto → habitaciones medidas → superficies y aberturas → materiales → cotización → PDF. El presupuesto solo suma los materiales asignados y los importes financieros capturados; no verifica que la obra esté completamente presupuestada.

## Proyectos habitaciones y plano

### Proyectos

El dashboard muestra nombre del proyecto, cliente, estado, dimensiones del terreno y número de habitaciones. Permite crear, editar y eliminar, abrir el plano y entrar directamente a la cotización. La eliminación de un proyecto requiere confirmación en pantalla y elimina sus datos dependientes.

El nombre, cliente y estado son obligatorios. Se registran también tipo de construcción, ancho y largo del terreno, dirección, descripción y fecha. Los estados disponibles son pendiente, en progreso, completado y cancelado. Son valores de clasificación; no hay un flujo de aprobación o restricciones por transición.

### Habitaciones

Cada habitación pertenece a un proyecto. Se captura nombre, tipo, forma, número de paredes, ancho, largo, altura, posición X e Y, conteos de puertas y ventanas y observaciones. Las dimensiones nuevas o editadas deben ser positivas, en metros, con hasta dos decimales. Las posiciones son no negativas.

Tipos disponibles: dormitorio, cocina, sala, baño, comedor, cochera, oficina, patio y otro. Las formas son RECTANGLE, OPEN_AREA e IRREGULAR. El registro de una forma no garantiza que se pueda estimar automáticamente.

| Operación | Comportamiento actual |
| --- | --- |
| Crear o editar | Guarda dimensiones y datos de la habitación. Si ya fue estimada, actualiza sus superficies y materiales. |
| Eliminar | Elimina la habitación y sus elementos dependientes. |
| Datos históricos | Puede haber habitaciones sin altura o medidas completas. Deben completarse para estimar. |
| Regla de paredes | El CRUD conserva rangos históricos; la estimación exige RECTANGLE y cuatro paredes. |

### Plano 2D

Representa el terreno y las habitaciones según dimensiones y coordenadas; permite seleccionar una habitación y abrir su edición y estimación. Las posiciones se capturan mediante campos. No incluye arrastrar y soltar, validación de solapamientos ni un modelo de paredes compartidas.

Las figuras abiertas e irregulares son vistas esquemáticas. El dibujo no constituye geometría suficiente para calcular sus áreas o volúmenes. El sistema tampoco determina automáticamente si una distribución es constructivamente válida.

## Estimación superficies y aberturas

### Condiciones para generar

La generación automática acepta una habitación rectangular de cuatro paredes con ancho, largo y altura explícitos. Produce cuatro paredes, un piso y un techo. Repetir la operación actualiza las mismas seis superficies, con identificadores estables, sin agregar copias.

| Superficie | Cálculo del área en m² |
| --- | --- |
| Paredes 1 y 3 | Ancho × altura − aberturas de cada pared |
| Paredes 2 y 4 | Largo × altura − aberturas de cada pared |
| Piso y techo | Ancho × largo para cada superficie |

### Puertas y ventanas

Cada abertura tiene tipo puerta o ventana, pared del 1 al 4, ancho y altura. Guardar aberturas y generar/recalcular reemplaza la lista anterior. Una lista vacía elimina las deducciones. Los conteos se derivan de las aberturas medidas una vez estimada la habitación.

Las dimensiones deben ser positivas y caber en la pared seleccionada. La suma de anchos de sus aberturas debe caber en el tramo y cada pared debe conservar área neta positiva. Sin coordenadas de las aberturas, el cálculo las considera lado a lado; no modela ventanas apiladas ni posiciones exactas.

### Cambios y protección de datos

Editar dimensiones o volver a generar recalcula desde las medidas brutas y las aberturas guardadas; no vuelve a descontar sobre un área que ya estaba reducida. Se conservan consumos y mermas de los materiales. Un cambio inválido revierte la operación completa.

Una habitación con elementos manuales no admite generación automática. El sistema rechaza la operación para evitar duplicar o borrar lo existente. Los elementos generados tampoco se pueden sobrescribir o eliminar usando el CRUD manual; se administran mediante la habitación.

Los conteos históricos de puertas o ventanas sin medidas no se convierten en deducciones supuestas. Es necesario capturar sus medidas. No se descuentan paredes compartidas entre habitaciones, ni se calculan techos inclinados o geometría irregular.

## Catálogo materiales y plantillas

### Catálogo de materiales

Se administra nombre, categoría, unidad, precio, descripción y estado activo. La pantalla permite buscar por nombre, tipo o unidad, filtrar y activar o desactivar. Las categorías cubren cemento, ladrillo, acero, pintura, pisos, arena, grava, madera, vidrio y otros.

Las unidades disponibles son pieza, saco, kilogramo, tonelada, m², m³, litro y unidad. El precio debe ser positivo. Al iniciar con catálogo vacío se cargan doce materiales de ejemplo; sus precios son datos iniciales y deben revisarse antes de usarlos en un presupuesto real.

### Asignación a superficies

En cada superficie generada se elige un material activo, consumo por m² y porcentaje de merma. El consumo significa unidades de material necesarias por m², no los m² que cubre una unidad. Se pueden asignar varios materiales por superficie; una asignación repetida del mismo material se rechaza.

| Resultado | Regla |
| --- | --- |
| Cantidad base | Área neta × consumo por m² |
| Cantidad final | Cantidad base × (1 + merma / 100) |
| Costo de material | Cantidad final × precio unitario del catálogo |
| Precisión | Cantidades con cuatro decimales; costos con dos, redondeo HALF_UP |

La pantalla permite quitar y volver a agregar un material para cambiar el consumo. La API también permite actualizar asignaciones. Una superficie sin materiales aparece explícitamente en el desglose y aporta costo cero; esto no significa que esté terminada o que no requiera materiales.

### Plantillas reutilizables

Una plantilla contiene materiales, consumos y merma para un tipo de trabajo. Hay plantillas iniciales como muro de block, losa de concreto, piso cerámico y pintura interior, pero no incluyen recetas con consumos supuestos. Su administración está disponible mediante API; todavía no tiene pantalla propia.

La pantalla de una superficie permite aplicar plantillas activas de m² con recetas configuradas. La aplicación calcula sus materiales a partir del área neta. Se bloquea si la superficie ya tiene materiales. Cambiar una receta posteriormente no se propaga de manera automática a las asignaciones existentes.

## Cotización desglose y PDF

### Creación y actualización

Existe una cotización principal por proyecto. Se accede desde el dashboard, desde la estimación o capturando el ID en Cotizaciones. El acceso desde un proyecto carga sus datos automáticamente. Si no existe cotización, se pueden capturar mano de obra, indirectos, utilidad porcentual y notas para crearla.

Guardar y recalcular obtiene los costos de materiales en el backend y actualiza los totales. Las lecturas por proyecto, por ID y la generación del PDF también refrescan esos totales. La mano de obra e indirectos son importes globales; no se desglosan por tarea, cuadrilla o habitación.

| Campo | Regla de cálculo |
| --- | --- |
| Materiales | Suma de los costos guardados en las asignaciones |
| Subtotal | Materiales + mano de obra + indirectos |
| Utilidad | Subtotal × porcentaje / 100 |
| Total | Subtotal + importe de utilidad |

El porcentaje es un recargo sobre el subtotal. No es un margen calculado sobre el precio de venta. No se calculan IVA, retenciones, descuentos, anticipos o pagos. La pantalla presenta moneda MXN; no hay configuración multimoneda ni conversión.

### Detalle disponible

La cotización muestra habitaciones, elementos y materiales, con cantidad base, merma, cantidad final y costo. Incluye subtotales de materiales por elemento y habitación, incluso cuando están vacíos. El detalle y los totales usan la estimación guardada. El PDF incorpora datos del proyecto, resumen financiero, notas y ese desglose; sus encabezados actuales están en inglés.

Si se editan importes o notas sin guardar, la pantalla avisa y oculta la descarga hasta guardar. Los errores de descarga se muestran en la página. El PDF puede ocupar varias páginas y repite encabezados de las tablas.

### Precios y vigencia

Cambiar un precio del catálogo no revaloriza por sí solo las cantidades y costos guardados. Para actualizar una habitación se debe reestimar. La cotización es una vista actual del proyecto: no hay versiones congeladas, fechas de vigencia, historial de aprobaciones ni precio unitario histórico independiente en cada línea. Los nombres y unidades se consultan desde el catálogo actual.

## Ejemplo para revisión funcional

Este caso usa valores ilustrativos para comprobar el cálculo. El consumo no representa una recomendación constructiva.

### Datos de entrada

| Dato | Valor |
| --- | --- |
| Habitación | 4 m de ancho × 5 m de largo × 3 m de altura |
| Abertura | Una puerta de 1 m × 2 m en pared 1 |
| Material de prueba | Solo en pared 1; consumo 2 unidades/m² |
| Merma y precio | 5 % y $10 por unidad |
| Mano de obra e indirectos | $100 y $20 |
| Utilidad | 10 % |

### Resultados esperados

| Resultado | Valor |
| --- | --- |
| Áreas de paredes 1 a 4 | 10, 15, 12 y 15 m² |
| Piso y techo | 20 m² cada uno |
| Cantidad base y final | 20.0000 y 21.0000 unidades |
| Materiales de todo el proyecto | $210.00 |
| Subtotal y utilidad | $330.00 y $33.00 |
| Total cotizado | $363.00 |

### Recorrido de aceptación

- Crear un proyecto y la habitación indicada; agregar la puerta y generar. Confirmar seis superficies y las áreas anteriores.

- Asignar el material a pared 1. Abrir la cotización, guardar importes y comprobar detalle, cantidades y total.

- Descargar el PDF y verificar que coincidan habitación, material, notas y resumen. Las otras cinco superficies deben aparecer sin materiales.

- Volver a generar sin cambios y comprobar que no se duplique nada. Editar el ancho a 6 m y comprobar recálculo conservando consumo y merma.

- Probar una abertura mayor que la pared: debe rechazarse sin cambiar la estimación previa. Cambiar precio del catálogo y comparar antes y después de reestimar.

## Pendientes y guía para feedback

Los puntos siguientes son decisiones y posibles trabajos a discutir. No son requerimientos nuevos aprobados.

| Tema | Decisión o función pendiente |
| --- | --- |
| Formas y paredes | Definir reglas finales para rectángulos, áreas abiertas e irregulares y qué medidas necesita cada una. |
| Cobertura del presupuesto | Decidir si deben existir partidas obligatorias o avisos de presupuesto incompleto antes de exportar. |
| Recetas de obra | Definir consumos validados y una pantalla para administrar plantillas y materiales de cada receta. |
| Operaciones manuales | Decidir si hace falta editar elementos y sus materiales desde la interfaz, además de la API existente. |
| Cotizaciones históricas | Decidir vigencia, versiones, congelación de precios, cambios de catálogo y aprobaciones. |
| Cálculos financieros | Definir impuestos, descuentos, reglas de utilidad, redondeo comercial y manejo de moneda. |
| Experiencia de plano | Priorizar arrastrar, límites del terreno, colisiones, aberturas ubicadas y paredes compartidas. |
| Acceso e integración | Definir usuarios, roles y publicación; IA y geometría avanzada siguen pendientes. |

### Cómo enviar observaciones

Para cada cambio conviene indicar: pantalla o paso, resultado actual, resultado deseado, un ejemplo con medidas o importes y prioridad. En particular, revisar primero la suficiencia del desglose, el significado de utilidad y el trato de superficies todavía sin materiales.

### Evidencia y alcance de la revisión

Se revisaron las pantallas de proyectos, plano, materiales y cotizaciones, los controladores y servicios de negocio y las migraciones. La base main contiene el merge bac82af de BP-002; BP-003 añade desglose, utilidad monetaria, lectura por ID actualizada y descarga con control de cambios sin guardar.

La verificación local de backend completó 23 pruebas sin fallos, errores ni omisiones y empaquetó el JAR. Incluye persistencia con PostgreSQL, reintentos concurrentes de estimación, recálculo, rollback, conservación de legado y extracción del texto del PDF. El frontend compila con TypeScript y Vite. La revisión de los demás módulos históricos es de implementación; no equivale a una prueba exhaustiva de todas sus combinaciones.

## Avances estructurales BP-011 a BP-013 (ramas de revisión)

[BP-011](BP-011.md) agrega captura e historial inmutable con fuentes, supuestos, contexto candidato e invalidación por cambios arquitectónicos. [BP-012](BP-012.md) prepara inventarios de cargas y combinaciones explícitas; no ejecuta análisis global. [BP-013](BP-013.md) prepara expedientes de mampostería, castillos/cadenas y conexiones; no dimensiona ni comprueba. BP-012/BP-013 permanecen abiertos y sus PR son borradores dependientes. Ninguna entrega habilita un estado de revisión profesional o cumplimiento estructural; perfil normativo, métodos y validación especializada siguen pendientes.

## Gestión BP-028 (rama de revisión)

Ubicación estructurada por proyecto con historial y sugerencia explícita de Sombrerete; biblioteca de referencias/archivos con derechos declarados y huellas; borradores de perfiles, versiones exactas de documentos, auditoría y retiro con invalidación. La gestión del catálogo requiere permiso o credencial local configurada. La revisión profesional y el cálculo siguen bloqueados; [contrato y configuración](BP-028.md).
