# Pruebas automatizadas

## Qué se ejecuta

| Capa | Herramientas | Cobertura inicial |
| --- | --- | --- |
| Backend | JUnit, Mockito, Spring Boot y PostgreSQL | 103 pruebas: cálculos, API, persistencia, migraciones, concurrencia, niveles, muros físicos, contornos y superficies poligonales |
| Frontend | Vitest, React Testing Library, user-event y jsdom | 42 pruebas de validación de habitaciones, captura/reintento, errores de API, asignación por cara y controles de cotización/PDF |
| Recorridos completos | Playwright Test y Chromium | Seis escenarios contra frontend, API y PostgreSQL reales, sin interceptar respuestas de negocio |
| Investigación BP-010 | Python unittest, OpenSeesPy y PyNite en procesos aislados | 8 pruebas de referencias/verificador, 11 ejecuciones académicas y 28 comprobaciones numéricas; sin capacidad estructural de producción habilitada |

La suite de componentes simula las respuestas de API para probar estados de pantalla de forma aislada. Los recorridos completos verifican el contrato real:

1. Crear una planta superior y una habitación mediante formularios; comprobar que no se generan superficies implícitas; crear un muro con aberturas apiladas; asignar material solo a cara A; rechazar una abertura fuera del muro sin cambiar la geometría guardada; editarla conservando IDs; comprobar cantidad/costo actualizado, cotización y descarga de un PDF con firma `%PDF`. Comprobar que la habitación pertenece a la planta superior al cambiar de planta. La cotización debe guardarse antes de descargar cambios.
2. Preparar una habitación LEGACY con seis superficies mediante la API y comprobar desde la pantalla que una adopción física rechazada conserva sus elementos y su modo.

3. Vincular un muro entre dos habitaciones y comprobar desde el plano y cotización el reparto A 1,200 / B 300 / proyecto 1,500, con un único cuerpo.

4. Crear un entrepiso con hueco y acabados para una habitación inferior y dos superiores; comprobar cuerpo único, descuentos parciales del hueco, total 2,170, PDF y reasignación del cuerpo al desvincular su responsable.

5. Capturar una terraza abierta en L desde el formulario: seis vértices, área 12, perímetro 16 y ningún elemento implícito; muro en lado 6, piso/acabado poligonales con hueco (11 m²), materiales, rechazo de un contorno incompatible conservando datos, cotización 220 y PDF.

6. Rechazar desde el formulario una habitación solapada y corregirla compartiendo borde; permitir un anexo desconectado con advertencia; rechazar un límite edificable incompatible y conservar el anterior; guardar el límite corregido; rechazar un movimiento fuera de él sin cambiar la habitación; aceptar espacios superpuestos en plantas distintas y comprobar el diagnóstico real de API y pantalla.

Los proyectos y materiales de cada escenario se crean con identificadores propios, se aíslan entre trabajadores y se eliminan en `finally`. Los reintentos crean datos nuevos. No se usa un catálogo fijo ni se borra toda la base para limpiar. Las pruebas comprueban resultados funcionales; no pretenden cubrir todavía todas las pantallas o reglas del producto.

## Ejecutar backend

Con JDK 17 y una base PostgreSQL de pruebas accesible, configurar `DB_URL`, `DB_USERNAME` y `DB_PASSWORD` y ejecutar:

```bash
sh ./mvnw --batch-mode --no-transfer-progress verify
```

La base debe ser exclusivamente de pruebas. Flyway aplica las migraciones; varias pruebas de integración crean datos. Los informes quedan en `target/surefire-reports/`.

## Ejecutar frontend

Con Node 22, desde `frontend`:

```bash
npm ci
npm run test:typecheck
npm test
npm run build
```

`npm run test:watch` mantiene Vitest en modo interactivo. `test:typecheck` incluye las pruebas, su configuración y los archivos E2E. Los archivos de prueba no se importan desde la aplicación ni se agregan al bundle de producción.

## Ejecutar recorridos con navegador

Usar una API conectada a una **base exclusiva de pruebas**, nunca a datos de producción. El proceso de Playwright administra su propio Vite en `127.0.0.1:5173` y falla si ese puerto está ocupado; el backend debe iniciarse aparte. No reutiliza un servidor frontend desconocido.

Por ejemplo, después de empaquetar el backend, desde la raíz y en una terminal:

```bash
DB_URL=jdbc:postgresql://localhost:5432/buildpilot_e2e \
DB_USERNAME=buildpilot DB_PASSWORD=buildpilot \
java -jar target/buildpilot-0.0.1-SNAPSHOT.jar
```

La base `buildpilot_e2e` debe existir previamente. En otra terminal, desde `frontend`:

```bash
npx playwright install --with-deps chromium
E2E_API_URL=http://127.0.0.1:8080 \
VITE_DEV_BACKEND_URL=http://127.0.0.1:8080 npm run test:e2e
```

Ambas variables deben apuntar al mismo backend. Si no se configuran, se usa `127.0.0.1:8080`. No configurar `VITE_API_BASE_URL` hacia un servicio diferente; el frontend usa el proxy de Vite. `npm run test:e2e:ui` abre el modo interactivo. `npx playwright test --list` solo enumera escenarios; no los ejecuta.

El reporte HTML queda en `frontend/playwright-report/`; trazas, capturas y videos de fallos en `frontend/test-results/`. `npx playwright show-report` abre el reporte. Estas salidas no se versionan. El PDF descargado durante el escenario queda como evidencia en la carpeta de resultados de esa prueba.

## GitHub Actions

Cada PR y cada push a main ejecuta:

- Backend: pruebas y empaquetado, conservando informes y JAR como artefactos.
- Frontend: instalación desde lockfile, comprobación de tipos de pruebas, suite de componentes y build; conserva el informe JUnit.
- E2E: tras backend/frontend, un servicio PostgreSQL independiente con base `buildpilot_e2e`, el mismo JAR empaquetado, Vite y Chromium. Espera la disponibilidad real de la API y ejecuta los diez recorridos. Un fallo de preparación también hace fallar el job.
- Investigación estructural: Ubuntu 24.04/Python 3.12; dependencias aisladas desde lock con hashes, referencias y estudio académico BP-010. Publica JSON de evidencia con versiones, hashes, licencias y logs.
- Contenedores: configuración y construcción tras aprobar backend, frontend, E2E e investigación estructural.

El job E2E tiene límite de 15 minutos y un reintento por escenario en CI. Publica reporte HTML, trazas, capturas/videos de fallos, PDF cuando exista y log del backend, incluso si falla; retención de 14 días. Tener el workflow configurado no equivale a que una ejecución haya aprobado.

## Evidencia inicial y límites

El merge de BP-009 en main aprobó backend, frontend, seis recorridos Playwright y construcción de contenedores (run 47155832484).

Validación local de BP-009: **103 pruebas de backend y 42 de frontend aprobadas**, comprobación TypeScript y build correctos. Incluye la migración V20→V21 con instantáneas de geometría y costos, validación estricta de interiores/límites, tolerancia de coincidencia, rollback, concurrencia y diagnóstico sin modificaciones. Las pruebas anteriores que creaban espacios duplicados ahora usan posiciones separadas para mantener sus verificaciones de identidad, propiedad y costos bajo la nueva regla.

Playwright define seis escenarios; la ejecución real del sexto se verifica en el CI del PR. Enumerarlo o compilarlo no equivale a ejecutarlo. La evidencia con Chromium procede de GitHub Actions. El job usa Ubuntu 24.04, compatible con la versión instalada de Playwright.

Para cada requerimiento nuevo, agregar pruebas de sus reglas en backend, estados relevantes en componentes y recorridos completos cuando afecte un flujo crítico. No se necesitan recorridos duplicados para cada detalle ya cubierto en otra capa. Estas suites no sustituyen revisión visual, validación profesional de ingeniería ni garantizan ausencia de defectos.

## Investigación BP-010

El [experimento](../research/structural-engine-study/README.md) se ejecuta aparte y no se instala en la aplicación. Ocho pruebas de referencias/verificador y once ejecuciones reales de solucionadores con 28 comprobaciones aprobaron localmente. También se comprobó una instalación nueva desde el lock con hashes. Su ejecución en CI se verifica en el PR de BP-010.

Los resultados son de barras/vigas elásticas, un modelo concentrado de dos grados de libertad y un mecanismo inestable. No se suman a las 103 pruebas backend ni acreditan mampostería confinada, marcos RC, sistema mixto, normas o diseño de cimentación. Los bloqueos y revisión pendiente están en [BP-010](BP-010.md).

## Captura BP-011

116 pruebas backend y 47 frontend aprobadas localmente, TypeScript y build correctos. Se agrega un séptimo recorrido: captura, cambio de geometría e historial inmutable desactualizado. Su ejecución con Chromium se verifica en el PR. No acredita análisis o diseño estructural.

## Preparación BP-012

122 pruebas backend y 50 frontend aprobadas localmente, TypeScript y build correctos. Octavo recorrido Playwright: guardar y recargar cargas firmadas y una combinación sintética con fuente. No ejecuta análisis global ni verifica cumplimiento.

## Preparación BP-013

130 pruebas backend y 53 frontend aprobadas localmente, TypeScript y build correctos. Noveno recorrido: expediente de un muro y castillo con dimensiones desconocidas, recarga y persistencia sin estados de cumplimiento. Los resultados verifican captura y trazabilidad; las referencias CM1 y el análisis global aún están pendientes.

## Gestión normativa BP-028

152 pruebas backend y 62 frontend aprobadas localmente; TypeScript y build correctos. Las 22 pruebas nuevas backend cubren historial de ubicación, compatibilidad, bytes/huellas, fallos de descarga, condiciones de uso, versiones documentales fijadas, retiro/inmutabilidad, concurrencia y permisos, junto con política de hosts. Nueve pruebas nuevas de componentes cubren captura, adjuntos, conflictos, estados y permisos. El décimo recorrido Playwright verifica documento/perfil/ubicación/instantánea y retiro sin reescritura histórica; su ejecución real corresponde al CI del PR. El token de administración del job E2E es un fixture de esa base aislada y no se configura en producción. No se habilita cálculo profesional.
