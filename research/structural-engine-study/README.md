# BP-010: experimento numérico de evaluación interna

Este directorio ejecuta modelos académicos fijos en OpenSeesPy y PyNite. No es un motor de BuildPilot ni recibe proyectos, código o cargas del usuario. Los resultados no están revisados profesionalmente ni habilitan análisis, diseño o cumplimiento normativo de una vivienda. Ver [decisión y bloqueos](../../docs/BP-010.md).

## Reproducir

Entorno fijado: Linux x86_64, CPython 3.12; OpenSeesPy/openseespylinux 3.8.0.0 y PyNiteFEA 3.2.1. `requirements.lock` incluye hashes de 17 ruedas y dependencias del experimento para esa plataforma. No es un lock multiplataforma. El inventario de licencias tiene huellas del texto de cada distribución; no sustituye autorización comercial ni revisión de bibliotecas nativas.

```bash
python3.12 -m venv /tmp/bp010-evaluation
/tmp/bp010-evaluation/bin/python -m pip install --require-hashes -r research/structural-engine-study/requirements.lock
/tmp/bp010-evaluation/bin/python -m unittest discover -s research/structural-engine-study -p 'test_*.py' -v
/tmp/bp010-evaluation/bin/python research/structural-engine-study/run_study.py --output /tmp/bp010-study.json
```

Ejecutar desde la raíz. Los binarios se descargan del índice de paquetes en el entorno de evaluación, no se copian al repositorio ni a los contenedores de la aplicación. OpenSees/OpenSeesPy requieren resolver las condiciones comerciales antes de incorporarlos a un producto/servicio vendido; este experimento está destinado a investigación/evaluación interna [fuentes S01–S02](../../docs/structural/SOURCES.md).

El runner inicia un proceso por combinación motor/caso y da 30 s por proceso. Usa loopback para la inicialización MPI del paquete Linux y desactiva la exploración de topología Linux de hwloc en entornos restringidos: `MPIR_CVAR_CH3_INTERFACE_HOSTNAME=127.0.0.1`, `HWLOC_COMPONENTS=-linux`. No ejecuta un clúster MPI. Fija un hilo BLAS/OMP para este experimento. No son parámetros de análisis estructural.

## Qué se verifica

`cases.json` fija datos, unidades y respuestas de referencia. `worker.py` construye los modelos con APIs de cada motor; nunca calcula la respuesta analítica para devolverla como resultado del motor. `test_study.py` contrasta la referencia con relaciones mecánicas independientes y verifica que resultados ausentes, no finitos, incorrectos o falsas marcas de inestabilidad no sean aprobados.

Las cuatro comprobaciones estáticas usan ambos motores. La modal usa OpenSees y el polinomio independiente de un sistema de dos grados de libertad. Ambos motores deben detectar el mecanismo inestable. La prueba de pisos es un modelo abstracto concentrado: las posiciones de los resortes no son un edificio ni se asignan a habitaciones.

### Torsión con una fuerza excéntrica

El caso `eccentric_diaphragms` agrega dos diafragmas horizontales a elevaciones distintas en OpenSees. El diafragma tiene traslación en X y rotación alrededor de Z. Dos resortes elásticos iguales por entrepiso, colocados a ±b, resisten la carga en X. La fuerza del segundo nivel se aplica en un nodo a distancia del centro. El solucionador obtiene los giros, desplazamientos y reacciones individuales en apoyos.

La referencia se obtiene por equilibrio. Para cada entrepiso, el incremento de desplazamiento es la suma de fuerzas por encima dividida por la rigidez total `2k`. El incremento de giro es el momento torsional acumulado dividido por `2kb²`. Se comparan siete magnitudes con signo, incluidas las dos reacciones y el par que forman. La hipótesis de diafragma rígido y la rigidez de los resortes pertenecen a este caso académico. La validación GLOB-01 de un edificio completo sigue pendiente.

Un proceso fallido, timeout, JSON inválido, caso equivocado, medición fuera de tolerancia o ausencia de librería hace fallar el estudio. No se admite `skip` para fingir aprobación. El caso inestable solo aprueba si el motor registra el fallo esperado; no se cuenta como un análisis estructural válido.

La comparación es `math.isclose` con tolerancia relativa 1e-7 y absoluta 1e-10 en la unidad de cada magnitud; no es un límite normativo ni el EPS geométrico de BP-009. Solo la magnitud del momento de centro de viga se compara sin signo, y su nombre lo hace explícito; desplazamientos y reacciones conservan signo.

## Evidencia y CI

`evidence/local-baseline.json` registra **11 corridas, 28 comprobaciones y resultado aprobado**, versiones, sistema/Python, hashes de casos/código/lock y licencias, stdout/stderr por corrida. Ocho pruebas de referencias/verificador aprobaron en ese baseline. Con el caso de torsión, CI ejecuta 12 corridas, 35 comparaciones y nueve pruebas unitarias. Los campos `professionally_reviewed=false` y `production_capabilities_enabled=[]` son explícitos; un resultado aprobado del estudio no cambia esos estados.

El job `structural-research` de GitHub Actions instala desde el lock con hashes en Ubuntu 24.04/Python 3.12, ejecuta pruebas y estudio y conserva el JSON de esa ejecución como artefacto. La construcción de contenedores depende también de ese job. Los resultados CI se generan en `results/`, que no se versiona; el baseline local no se sobrescribe por cada CI. No se necesitan credenciales, base de datos ni endpoint del producto para ejecutar el experimento.

No se verificaron en estas corridas losas/placas, nudos RC, suelo, materiales no lineales, daño, mampostería confinada, interacción mixta real ni dimensionamiento. Los paquetes y revisión que faltan están en el [plan de validación](../../docs/structural/VALIDATION_PLAN.md).
