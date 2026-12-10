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

## Verificación del 10 de diciembre de 2026

El [artículo 28 de la Ley estatal](https://www.congresozac.gob.mx/e/articulo%26art%3D38101%26ley%3D202%26tit%3D1%26cap%3D1%26sec%3D0) ubica los requisitos de licencia en el municipio y remite los requisitos del proyecto estructural al Reglamento General y demás disposiciones aplicables. El [reglamento orgánico de Sombrerete, artículo 80](https://www.sombrerete.gob.mx/contenidos/2025-05/1748637248.pdf#page=59) asigna al Departamento de Permisos y Licencias para la Construcción la expedición de licencias y la propuesta del reglamento municipal. Ese artículo permite identificar a quién pedir la confirmación documental.

| Tema | Publicación comprobada | Dato pendiente para BuildPilot |
| --- | --- | --- |
| Acciones y combinaciones | Arts. 268–271, 276 y 278–281 del [Reglamento General estatal de 2017, pp. 121–123](https://monumentos.zacatecas.gob.mx/wp-content/uploads/PDF/REGLAMENTO%20DE%20LA%20LEY%20DE%20CONSTRUCCION.pdf#page=121). | Ediciones y cláusulas que determinan valores y combinaciones para vivienda nueva. Identificar las condiciones de cada combinación antes de implementarla. |
| Sismo y viento | Arts. 282–286 del [Reglamento General estatal, pp. 123–124](https://monumentos.zacatecas.gob.mx/wp-content/uploads/PDF/REGLAMENTO%20DE%20LA%20LEY%20DE%20CONSTRUCCION.pdf#page=124). | Métodos y límites que reconoce Sombrerete, insumos del sitio, reglas de regularidad y referencia de cada acción. |
| Cimentación | Arts. 287–288 del [Reglamento General estatal, pp. 124–125](https://monumentos.zacatecas.gob.mx/wp-content/uploads/PDF/REGLAMENTO%20DE%20LA%20LEY%20DE%20CONSTRUCCION.pdf#page=125). | Normas aplicables al tipo de apoyo, hipótesis del terreno y datos exigidos para adoptar un modelo. |
| Mampostería y concreto | Art. 320 del [Reglamento General estatal, p. 133](https://monumentos.zacatecas.gob.mx/wp-content/uploads/PDF/REGLAMENTO%20DE%20LA%20LEY%20DE%20CONSTRUCCION.pdf#page=133). | Identificar los textos técnicos y ediciones que cubren mampostería confinada y marcos de concreto. Para sistema mixto, confirmar además las condiciones de análisis conjunto. |

La búsqueda distingue dos publicaciones que pueden aparecer en resultados para «Zacatecas». El [registro 452 del catálogo estatal](https://catalogoestatal.zacatecas.gob.mx/regulaciones/452) corresponde al **municipio de Zacatecas**. Las [normas de mampostería publicadas el 13 de marzo de 2024](https://gpe.gob.mx/trans2/Secretaria%20de%20Gobierno/2024Trim1er/Decretos/2%20AL%20%2021%202024%20NORMAS%20TECNICAS%20URBANO.pdf) se publicaron como anexo para **Guadalupe**. Ambas quedan como referencias de otra jurisdicción. La consulta no acreditó una adopción expresa en Sombrerete.

La [Gaceta municipal](https://www.sombrerete.gob.mx/index.php?action=gaceta_listar) sigue enlazando el [listado de trámites del 20 de agosto de 2026](https://zactransparente.com/sombrerete/archivos/2026/2026-08/1787248609.pdf). El PDF no estuvo disponible en esta consulta. La ley estatal consultada incluye una reforma publicada el 30 de septiembre de 2023 con un transitorio que ordena adecuar disposiciones reglamentarias. No se confirmó la publicación de esa adecuación ni un texto consolidado posterior del Reglamento General. Ver [fuentes S19–S23](SOURCES.md).

### Consulta documental pendiente con el municipio

Texto preparado para el Departamento de Permisos y Licencias para la Construcción. Se solicita confirmación documental general sobre vivienda nueva de uno y dos niveles, con un enlace o copia oficial por cada disposición.

> ¿Qué reglamento y normas técnicas se aplican actualmente en Sombrerete a vivienda nueva de uno o dos niveles para cargas y combinaciones, sismo, viento, cimentaciones, mampostería confinada y marcos de concreto armado?
>
> ¿Pueden indicar para cada documento su autoridad emisora, edición, fecha de publicación, vigencia, reformas y, si el municipio aplica una norma de otra entidad, el fundamento y las condiciones de esa aplicación?
>
> ¿Pueden compartir el listado municipal de requisitos de agosto de 2026 y señalar qué documentación estructural y revisión profesional se pide para ese alcance?

La evidencia se podrá cargar en BP-028 como borrador documental para revisión del perfil. El paso de aprobación requiere resolver las remisiones, asignar el revisor y fijar método, capacidades y evidencia de cada versión.

## Siguiente implementación de BP-012

El inventario de cargas ya existe, pero no es el análisis global. Después de concretar el método hay que construir el modelo espacial de ambas plantas, sus conexiones/apoyos/diafragmas/cimentación, ejecutar el motor aislado y guardar resultados y errores reproducibles. Las sumas del inventario no se reutilizan como reacciones o esfuerzos de diseño. El cierre exige el paquete GLOB-01 y los paquetes de sistema aplicables del [plan de validación](VALIDATION_PLAN.md).

No se agregan ahora coeficientes numéricos, cargas de vivienda, espectros, apoyos predeterminados o estados PASS/REVIEWED. No se ha contactado a la autoridad ni contratado/asignado un especialista. Queda pendiente confirmar el corpus y conseguir revisión; no hay otra elección de jurisdicción que solicitar al propietario.
