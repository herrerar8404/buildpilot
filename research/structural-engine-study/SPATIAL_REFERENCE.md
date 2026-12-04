# Referencia espacial restringida de dos niveles

Avance de investigación BP-010/BP-012. **No es GLOB-01 completo, una vivienda, una capacidad normativa ni un método CM1/RC1/MX1 aprobado.** No hay conexión con proyectos ni endpoints del producto.

## Modelo y dominio exactos

Se usan cuatro líneas de columnas, cada una dividida en dos barras elásticas verticales: ocho elementos en total, con alturas de entrepiso distintas. Cada planta tiene un diafragma ideal rígido en XY y tres coordenadas retenidas `(u, v, θz)`. Las coordenadas verticales y rotaciones RX/RY de todos los nodos de planta se restringen explícitamente. Son hipótesis sintéticas del ensayo numérico: no se deducen de una losa del usuario ni se justifican para una casa.

El material y las propiedades A, E, G, Iy, Iz y J son entradas sintéticas, no resistencias de catálogo ni dimensiones propuestas. La respuesta es de primer orden, elástica, con pequeños desplazamientos/rotaciones. No hay peso propio, carga vertical, masa, segundo orden, flexibilidad de diafragma, suelo, cimentación, aberturas, fisuración, daño o diseño de armado. Las restricciones RX/RY/UZ son parte del fixture, no apoyos que se puedan asumir en producción. En particular este modelo no comprueba equilibrio tridimensional completo ni deformaciones verticales/volteo del edificio.

El motor construye nodos y elementos 3D y usa restricciones multipunto. Su API se consultó en documentación primaria:

- [rigidDiaphragm](https://openseespydoc.readthedocs.io/en/latest/src/rigidDiaphragm.html): plano XY con dirección perpendicular 3 y manejador Transformation.
- [elasticBeamColumn](https://openseespydoc.readthedocs.io/en/latest/src/elasticBeamColumn.html): propiedades seccionales y de material de un elemento 3D.
- [Linear transformation](https://openseespydoc.readthedocs.io/en/latest/src/LinearTransf.html): orientación de ejes locales mediante vector del plano x-z.

La documentación web tiene encabezado de otra versión; las firmas y resultados se contrastan ejecutando el paquete fijado 3.8.0.0. No se adopta una formulación de panel de mampostería por analogía con estas barras.

## Referencia independiente del FEM

`spatial_reference.py` no importa OpenSees, PyNite o NumPy. Resuelve matrices 3×3 mediante aritmética racional exacta y equilibrio entre pisos. `spatial_worker.py` no importa ni calcula la referencia; obtiene todos los desplazamientos y reacciones del motor. `cases.json` conserva las respuestas numéricas fijadas antes de ejecutar OpenSees.

Para una columna a `(x,y)` respecto al nodo retenido y diferencia de coordenadas entre pisos `Δq = (Δu, Δv, Δθ)`, las restricciones de planta dan:

- Desplazamiento relativo X: `Δu − y Δθ`.
- Desplazamiento relativo Y: `Δv + x Δθ`.
- Giro relativo alrededor de la barra vertical: `Δθ`.

Por las rotaciones RX/RY impedidas, las rigideces laterales de Euler–Bernoulli son `kx = 12 E Iz / h³`, `ky = 12 E Iy / h³`; la torsional es `kt = G J / h`. La energía de cada columna es `1/2 kx (Δu − y Δθ)² + 1/2 ky (Δv + x Δθ)² + 1/2 kt Δθ²`. Los fundamentos elásticos de barra/viga están en [S12–S13](../../docs/structural/SOURCES.md); la reducción y el ensayo son propios, sin atribuirles carácter normativo.

Su Hessiano sumado sobre las cuatro columnas forma la matriz de entrepiso:

$$
S = \begin{pmatrix}
\sum k_x & 0 & -\sum k_x y \\
0 & \sum k_y & \sum k_y x \\
-\sum k_x y & \sum k_y x & \sum (k_x y^2 + k_y x^2 + k_t)
\end{pmatrix}
$$

Para cargas de piso `F1 = (Fx1,Fy1,Mz1)` y `F2 = (Fx2,Fy2,Mz2)`:

`Δq1 = S1⁻¹(F1 + F2)`, `Δq2 = S2⁻¹F2`, `q1 = Δq1`, `q2 = Δq1 + Δq2`.

Las reacciones de base por columna son `Rx = −kx(Δu1 − yΔθ1)`, `Ry = −ky(Δv1 + xΔθ1)` y `Rz_momento = −kt Δθ1`. El torque resultante respecto al origen de los diafragmas es `Σ(Rz_momento + x*Ry − y*Rx)`. El signo de la fuerza cortante y del torque se conserva; no se comparan valores absolutos para ocultar orientación incorrecta.

## Tres casos complementarios

1. **Asimétrico:** rigideces distintas por columna, alturas/rigideces distintas entre pisos y cargas en X/Y/torque; produce acoplamiento y giros no nulos.
2. **Reflejado en X:** posiciones reflejadas y signos FX/MZ invertidos; debe invertir UX/θ y mantener UY. Verifica ejes/signos además de magnitudes.
3. **Simétrico:** rigideces iguales y cargas centrales solo en X; UY y giro deben ser cero. UX tiene una expresión cerrada por suma de rigideces.

Por caso se comparan 37 magnitudes: seis coordenadas de planta, dieciséis traslaciones de nodos de columna, doce reacciones individuales de base y tres resultantes planas. Esto comprueba las restricciones rígidas y el reparto entre columnas; un balance total correcto por sí solo no basta.

La tolerancia del experimento permanece relativa 1e-7 y absoluta 1e-10 por magnitud/unidad, sin ampliar para obtener aprobación. Las pruebas verifican también referencia simétrica cerrada, reflexión, equilibrio con signo y rechazo de torsión ausente, nula o invertida. Son verificaciones numéricas, no tolerancias de diseño aprobadas por especialista.

## Lo que todavía falta

No se reemplaza GLOB-01: siguen pendientes un modelo completo independiente, contraste con otro motor compatible, gravedad/acciones/combinaciones del perfil, conexiones y diafragmas físicamente justificados, respuesta modal/segundo orden cuando corresponda, referencias de sistemas y revisión especializada. Los indicadores de evidencia permanecen `professionally_reviewed=false` y `production_capabilities_enabled=[]`. El perfil de Sombrerete sigue pendiente de aprobación.
