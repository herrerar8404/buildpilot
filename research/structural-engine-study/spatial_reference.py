"""Independent exact-arithmetic reference for a restricted planar-floor model.

No OpenSees/PyNite calls, FEM assembly or production design rules. See SPATIAL_REFERENCE.md.
"""
from fractions import Fraction as Q


def rational(value):
    return Q(str(value))


def solve_three(matrix, load):
    """Gauss-Jordan with rational coefficients, independent of the FEM solver."""
    rows = [list(row) + [value] for row, value in zip(matrix, load, strict=True)]
    for col in range(3):
        pivot = next((row for row in range(col, 3) if rows[row][col]), None)
        if pivot is None:
            raise ValueError("Singular reference stiffness")
        rows[col], rows[pivot] = rows[pivot], rows[col]
        divisor = rows[col][col]
        rows[col] = [value / divisor for value in rows[col]]
        for row in range(3):
            if row != col:
                multiplier = rows[row][col]
                rows[row] = [a - multiplier * b for a, b in zip(rows[row], rows[col], strict=True)]
    return [rows[row][-1] for row in range(3)]


def reference(inputs):
    p = inputs
    cx, cy = map(rational, p["diaphragm_origin"])
    forces = [[rational(v) for v in values] for values in p["floor_loads"]]
    dofs = []
    previous = [Q(0)] * 3
    base_forces = []
    for level, storey in enumerate(p["storeys"]):
        height, scale = rational(storey["height"]), rational(storey["stiffness_scale"])
        stiffness = [[Q(0) for _ in range(3)] for _ in range(3)]
        columns = []
        for column in p["columns"]:
            x, y = rational(column["x"]) - cx, rational(column["y"]) - cy
            factor = scale * rational(column["stiffness_scale"])
            kx = 12 * rational(p["E"]) * rational(p["Iz"]) * factor / height**3
            ky = 12 * rational(p["E"]) * rational(p["Iy"]) * factor / height**3
            kt = rational(p["G"]) * rational(p["J"]) * factor / height
            # Energy: 1/2*kx*(du-y*dtheta)^2 + 1/2*ky*(dv+x*dtheta)^2
            #         + 1/2*kt*dtheta^2. RX/RY and vertical floor DOFs are fixed.
            for k, direction in ((kx, (1, 0, -y)), (ky, (0, 1, x)), (kt, (0, 0, 1))):
                for i in range(3):
                    for j in range(3):
                        stiffness[i][j] += k * direction[i] * direction[j]
            columns.append((x, y, kx, ky, kt))
        storey_load = [sum(force[i] for force in forces[level:]) for i in range(3)]
        relative = solve_three(stiffness, storey_load)
        current = [a + b for a, b in zip(previous, relative, strict=True)]
        dofs.append(current)
        if level == 0:
            for x, y, kx, ky, kt in columns:
                base_forces.append((-kx * (relative[0] - y * relative[2]),
                                    -ky * (relative[1] + x * relative[2]), -kt * relative[2]))
        previous = current
    result = {}
    for floor, (ux, uy, theta) in enumerate(dofs, 1):
        result.update({f"floor{floor}_ux_m": ux, f"floor{floor}_uy_m": uy,
                       f"floor{floor}_rz_rad": theta})
        for i, column in enumerate(p["columns"], 1):
            x, y = rational(column["x"]) - cx, rational(column["y"]) - cy
            result[f"floor{floor}_column{i}_ux_m"] = ux - y * theta
            result[f"floor{floor}_column{i}_uy_m"] = uy + x * theta
    for i, (fx, fy, mz) in enumerate(base_forces, 1):
        result.update({f"base_column{i}_fx_kN": fx, f"base_column{i}_fy_kN": fy,
                       f"base_column{i}_mz_kNm": mz})
    result["base_fx_kN"] = sum(force[0] for force in base_forces)
    result["base_fy_kN"] = sum(force[1] for force in base_forces)
    result["base_torque_kNm"] = sum(
        force[2] + (rational(column["x"]) - cx) * force[1]
        - (rational(column["y"]) - cy) * force[0]
        for column, force in zip(p["columns"], base_forces, strict=True))
    return {name: float(value) for name, value in result.items()}
