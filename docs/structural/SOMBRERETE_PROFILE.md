# BP-010 — Jurisdicción inicial: Sombrerete, Zacatecas

## Decisión del propietario

El 4 de diciembre de 2026 Ricardo confirmó expresamente Sombrerete, Zacatecas, México, para comenzar BuildPilot. Identificador documental: `MX-ZAC-SOMBRERETE-INITIAL-1`. Estado: **JURISDICTION_SELECTED / NORMATIVE_PROFILE_UNAPPROVED**.

Esto cierra la elección de ubicación, no el perfil ni la habilitación de cálculo. Se conserva el alcance objetivo previo: vivienda nueva de uno/dos niveles, CM1, RC1 y MX1; exclusiones y límites en [BP-010](../BP-010.md). No se infieren coordenadas del sitio, terreno, suelo, cargas ni propiedades de una casa particular a partir del municipio.

Es una decisión documental de producto. No se cambia el campo de ubicación de proyectos existentes, no se reescriben instantáneas y no se activa una norma en la API. Un perfil aprobado requerirá un identificador/versionado distinto con sus cláusulas y revisión, vinculado a cada ejecución.

## Investigación oficial del 4 de diciembre

Fuentes completas y límites: [S08–S10, S17–S18](SOURCES.md).

- S17: publicación estatal del 23-08-2017, suplemento 2 al número 67, recuperada como PDF de 149 páginas. Su transitorio segundo abroga el ordenamiento de 1983. Por ello no se toma la remisión transitoria de la ley de 2016 como prueba de vigencia actual del texto de 1983.
- Los artículos 265–277, 278–286, 287–288 y 320 son puntos de lectura para seguridad, acciones, cimentación y sistemas. Remiten a disposiciones técnicas adicionales; no bastan para seleccionar ecuaciones o factores del producto.
- La gaceta y el índice municipal consultados no proporcionaron un corpus técnico completo confirmado. Esto no prueba que no exista. El enlace de requisitos de agosto de 2026 no pudo recuperarse por la ruta web utilizada; no se le atribuyen reglas no leídas.

Se conserva solo metadato y SHA-256 de S17 en [sources/s17-zacatecas-2017.json](sources/s17-zacatecas-2017.json), no una copia del documento. La huella identifica los bytes recuperados; no certifica autenticidad, aplicabilidad o ausencia de reformas posteriores. La fecha de publicación no se equipara automáticamente a fecha de vigencia consolidada.

## Trabajo para cerrar BP-010

| Pendiente | Entrega verificable | Responsable |
| --- | --- | --- |
| Corpus local | Publicaciones y reformas aplicables; resolución de remisiones y disposiciones municipales | Investigación y confirmación con especialista/autoridad competente |
| Métodos por capacidad | Formulación, hipótesis, parámetros, límites y exclusiones para CM1/RC1/MX1 | Especificación técnica con revisión especializada |
| Acciones y combinaciones | Fuente, edición, cláusula y condiciones de cada valor/factor; sitio y suelo cuando proceda | Implementación y revisión técnica |
| Evidencia | Casos independientes de edificio, separación entre calibración/verificación y tolerancias justificadas | Implementación y especialista |
| Aprobación | Revisor identificable, competencia, observaciones y acta vinculada a método/perfil | Especialista competente; aún sin asignar |

La elección de municipio no sustituye esas entregas. CDMX se conserva como referencia de investigación, sin adopción automática. La ruta de uso interno inicial y el tratamiento separado de licencia comercial permanecen como se documentaron en BP-010.

## Siguiente implementación de BP-012

El inventario de cargas ya existe, pero no es el análisis global. Después de concretar el método hay que construir el modelo espacial de ambas plantas, sus conexiones/apoyos/diafragmas/cimentación, ejecutar el motor aislado y guardar resultados y errores reproducibles. Las sumas del inventario no se reutilizan como reacciones o esfuerzos de diseño. El cierre exige el paquete GLOB-01 y los paquetes de sistema aplicables del [plan de validación](VALIDATION_PLAN.md).

No se agregan ahora coeficientes numéricos, cargas de vivienda, espectros, apoyos predeterminados o estados PASS/REVIEWED. No se ha contactado a la autoridad ni contratado/asignado un especialista. Queda pendiente confirmar el corpus y conseguir revisión; no hay otra elección de jurisdicción que solicitar al propietario.
