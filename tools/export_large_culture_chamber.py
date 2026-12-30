"""Export the Blockbench cultivation chamber into JSON block and item models."""

import argparse
import base64
import json
import math
from copy import deepcopy
from io import BytesIO
from itertools import product
from pathlib import Path

from PIL import Image


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "art/large_bio_culture_chamber_3x3x4_cubes.bbmodel"
ASSETS = ROOT / "src/main/resources/assets/create_biotech"
NAME = "large_culture_chamber"
CORE_NAME = "culture_chamber_core"
NAMESPACE = "create_biotech"
MODEL_DIR = ASSETS / "models/block" / NAME
TEXTURE_DIR = ASSETS / "textures/block" / NAME
ATLAS = "atlas.png"
ATLAS_SIZE = (128, 128)
CORE_SIDE_ORIGIN = (67, 64)
ATLAS_TEXTURE = f"{NAMESPACE}:block/{NAME}/atlas"
CASING_TEXTURE = f"{NAMESPACE}:block/biotech_casing"
EPSILON = 1e-7

# Counterclockwise corner order, starting at the top-left corner of each UV rectangle.
FACE_CORNERS = {
    "north": ((1, 1, 0), (1, 0, 0), (0, 0, 0), (0, 1, 0)),
    "east": ((1, 1, 1), (1, 0, 1), (1, 0, 0), (1, 1, 0)),
    "south": ((0, 1, 1), (0, 0, 1), (1, 0, 1), (1, 1, 1)),
    "west": ((0, 1, 0), (0, 0, 0), (0, 0, 1), (0, 1, 1)),
    "up": ((0, 1, 0), (0, 1, 1), (1, 1, 1), (1, 1, 0)),
    "down": ((0, 0, 1), (0, 0, 0), (1, 0, 0), (1, 0, 1)),
}
FACE_PLANES = {
    "north": (2, 0),
    "east": (0, 1),
    "south": (2, 1),
    "west": (0, 0),
    "up": (1, 1),
    "down": (1, 0),
}
Y_TURN_FACES = ("north", "west", "south", "east")
RECESS = ((-8, 6, -8), (8, 16, 8))
HATCH_PANELS = {
    ((-8, 14, -8), (0, 16, 8)): "left",
    ((0, 14, -8), (8, 16, 8)): "right",
}
PORT_YAW = {1: 0, 3: 270, 5: 90}
PORT_SAMPLES = {"closed": 1, "item": 3, "fluid": 5}
FACING_YAW = {"south": 0, "west": 90, "north": 180, "east": 270}
CORNER_YAW = {0: 0, 2: 90, 8: 180, 6: 270}


def face_vertices(bounds, direction):
    return [tuple(bounds[end][axis] for axis, end in enumerate(corner)) for corner in FACE_CORNERS[direction]]


def prepare_cube(cube):
    origin = cube["origin"]
    x, y, z = cube.get("rotation", (0, 0, 0))
    axis = "x" if x else "z" if z else "y"
    turns = round(y / 90)
    angle = x or z or y - turns * 90
    if sum(bool(a) for a in (x, y, z)) > 1 or angle not in (-45, -22.5, 0, 22.5, 45):
        raise ValueError(f"Unsupported JSON element rotation for {cube['name']}")

    # Apply full quarter turns to the box and its UVs so only the slant remains in JSON.
    def turn(vertex):
        if not turns:
            return tuple(vertex)
        x, y, z = vertex[0] - origin[0], vertex[1], vertex[2] - origin[2]
        for _ in range(turns % 4):
            x, z = z, -x
        return x + origin[0], y, z + origin[2]

    bounds = (cube["from"], cube["to"])
    axes = list(zip(*(turn(vertex) for vertex in bounds)))
    normalized = (tuple(map(min, axes)), tuple(map(max, axes)))
    faces = {}
    for direction, face in cube["faces"].items():
        if face["texture"] is None:
            continue
        if face["texture"] != 0:
            raise ValueError(f"Expected atlas UVs for {cube['name']} {direction}")
        u0, v0, u1, v1 = face["uv"]
        width, height = ATLAS_SIZE
        if not (0 <= min(u0, u1) < max(u0, u1) <= width and 0 <= min(v0, v1) < max(v0, v1) <= height):
            raise ValueError(f"UVs exceed atlas bounds for {cube['name']} {direction}")
        uv = [(u0, v0), (u0, v1), (u1, v1), (u1, v0)]
        shift = face.get("rotation", 0) // 90
        uv = uv[shift:] + uv[:shift]
        by_position = dict(zip(map(turn, face_vertices(bounds, direction)), uv))
        rotated = direction
        if direction in Y_TURN_FACES:
            rotated = Y_TURN_FACES[(Y_TURN_FACES.index(direction) + turns) % 4]
        faces[rotated] = [by_position[v] for v in face_vertices(normalized, rotated)]
    return normalized, axis, angle, faces


def split_cube(bounds, origin, axis, angle, cells, name):
    world_bounds = bounds
    if angle:
        # Clip along the rotation axis so the tilted card and beveled posts retain their UVs.
        i, j = {"x": (2, 1), "y": (0, 2), "z": (1, 0)}[axis]
        sine, cosine = math.sin(math.radians(angle)), math.cos(math.radians(angle))
        local_i = [point[i] - origin[i] for point in bounds]
        local_j = [point[j] - origin[j] for point in bounds]
        rotated = [(u * cosine + v * sine + origin[i], v * cosine - u * sine + origin[j])
                   for u, v in product(local_i, local_j)]
        world_bounds = [list(point) for point in bounds]
        for dim, values in zip((i, j), zip(*rotated)):
            world_bounds[0][dim], world_bounds[1][dim] = min(values), max(values)
    chamber_maximum = (24, 64, 24)
    if any(lo < start - EPSILON or hi > end + EPSILON
           for lo, hi, start, end in zip(*world_bounds, (-24, 0, -24), chamber_maximum)):
        raise ValueError(f"Cube crosses the 3×4×3 export bounds: {name}")

    flat_axes = {axis for axis, (lo, hi) in enumerate(zip(*world_bounds)) if lo == hi}
    for part, minimum in enumerate(cells):
        maximum = tuple(start + 16 for start in minimum)
        lower = tuple(max(lo, start) for lo, start in zip(world_bounds[0], minimum))
        upper = tuple(min(hi, end) for hi, end in zip(world_bounds[1], maximum))
        if any(hi - lo <= EPSILON for axis, (lo, hi) in enumerate(zip(lower, upper)) if axis not in flat_axes):
            continue
        # A plane on a shared cell boundary belongs to the cell on its positive side.
        if any(lower[axis] != upper[axis] or upper[axis] == maximum[axis] < chamber_maximum[axis]
               for axis in flat_axes):
            continue
        if angle:
            if any(abs(clipped[dim] - full[dim]) > EPSILON
                   for clipped, full in zip((lower, upper), world_bounds) for dim in (i, j)):
                raise ValueError(f"Cannot slice {name} across its rotation plane")
            # Only a cut along the rotation axis keeps the original rectangular faces.
            lower = tuple(bounds[0][k] if k in (i, j) else lower[k] for k in range(3))
            upper = tuple(bounds[1][k] if k in (i, j) else upper[k] for k in range(3))
        yield part, (lower, upper)


def clipped_uv(bounds, piece, direction, uv):
    """Interpolate the original UV rectangle over the remaining part of the face."""
    first, second, _, fourth = face_vertices(bounds, direction)
    u_axis = next(i for i in range(3) if fourth[i] != first[i])
    v_axis = next(i for i in range(3) if second[i] != first[i])
    result = []
    for vertex in face_vertices(piece, direction):
        u = (vertex[u_axis] - first[u_axis]) / (fourth[u_axis] - first[u_axis])
        v = (vertex[v_axis] - first[v_axis]) / (second[v_axis] - first[v_axis])
        result.append(tuple(a + u * (d - a) + v * (b - a) for a, b, d in zip(uv[0], uv[1], uv[3])))
    return result


def make_face(uv):
    # Reversed bounds encode mirrors. Only quarter turns need a rotation field.
    turned = uv[0][0] != uv[1][0]
    if turned:
        uv = uv[-1:] + uv[:-1]
    width, height = ATLAS_SIZE
    u0, v0 = uv[0]
    u1, v1 = uv[2]
    coordinates = (u0 * 16 / width, v0 * 16 / height, u1 * 16 / width, v1 * 16 / height)
    face = {"texture": "#atlas", "uv": [round(value, 8) for value in coordinates]}
    if turned:
        face["rotation"] = 90
    return face


def add_piece(elements, faces, bounds, piece, origin, rotation_axis, angle, offset, scale=1):
    def to_model(point):
        return [value * scale + shift for value, shift in zip(point, offset)]

    box_faces = {}
    for direction, uv in faces.items():
        axis, side = FACE_PLANES[direction]
        if piece[side][axis] == bounds[side][axis]:
            box_faces[direction] = make_face(clipped_uv(bounds, piece, direction, uv))
    if box_faces:
        element = {"from": to_model(piece[0]), "to": to_model(piece[1]), "faces": box_faces}
        if angle:
            element["rotation"] = {"angle": angle, "axis": rotation_axis, "origin": to_model(origin)}
        elements.append(element)


def part_particle(part):
    # Match ChamberDimensions.casing: the floor and roof infill use casings, the rim uses panes.
    if part < 9 or 36 <= part < 45 or part == 31 or part >= 54:
        return CASING_TEXTURE
    return "minecraft:block/glass"


def make_model(elements, particle=CASING_TEXTURE):
    textures = {"particle": particle}
    model = {"parent": "minecraft:block/block", "ambientocclusion": False, "textures": textures}
    if elements:
        textures["atlas"] = ATLAS_TEXTURE
        model["render_type"] = "minecraft:cutout"
        model["elements"] = elements
    return model


def write_json(path, model):
    path.write_text(json.dumps(model, indent=2) + "\n", encoding="utf-8", newline="\n")


def take_lining(bounds, faces, lining):
    """Move the five inward faces from the surrounding beams to the controller only."""
    for direction in (*Y_TURN_FACES, "up"):
        if direction not in faces:
            continue
        axis, side = FACE_PLANES[direction]
        if bounds[side][axis] != RECESS[1 - side][axis]:
            continue
        if all(bounds[end][k] == RECESS[end][k] for end in (0, 1) for k in range(3) if k != axis):
            lining[direction] = make_face(faces.pop(direction))


def split_hatch(anchor, lining, panels):
    """Part 40 also supplies the closed controller deck when the hatch is at rest."""
    if set(lining) != {*Y_TURN_FACES, "up"} or set(panels) != {"left", "right"}:
        raise ValueError("Expected a lined 16x16x10 recess and two 8x16x2 sliding panels")
    base, = anchor
    left = panels["left"]["faces"]["up"]["uv"]
    right = panels["right"]["faces"]["up"]["uv"]
    if left[2] != right[0] or left[1::2] != right[1::2]:
        raise ValueError("The closed hatch panels must form one continuous deck texture")
    top = {"texture": "#atlas", "uv": left[:2] + right[2:]}
    filler = [deepcopy(base), {"from": [0, 6, 0], "to": [16, 16, 16], "faces": {"up": top}}]

    base["faces"]["up"] = lining["up"]
    for direction in Y_TURN_FACES:
        axis, side = FACE_PLANES[direction]
        low, high = [0, 6, 0], [16, 16, 16]
        low[axis] = high[axis] = 0 if side else 16
        anchor.append({"from": low, "to": high, "faces": {direction: lining[direction]}})
    return filler


def port_rim(part, piece):
    """Only the outer four pixels change with a connection."""
    lo, hi = piece
    if part == 1 and lo[1] == 0:
        # The rear beam supplies the uncut wooden lip on all three closed sides.
        return lo, (hi[0], hi[1], lo[2] + 4)
    if part in (3, 5) and (hi[0] <= -20 or lo[0] >= 20):
        # The two side beams supply the notched lips, seats and sockets.
        return piece
    return None


def model(name, yaw):
    result = {"model": f"{NAMESPACE}:block/{NAME}/{name}"}
    if yaw % 360:
        result["y"] = yaw % 360
    return result


def write_states(name, variants, multipart=None):
    text = '{\n  "variants": {\n' + ",\n".join(variants) + "\n  }"
    if multipart:
        text += ',\n  "multipart": [\n' + ",\n".join("    " + json.dumps(entry) for entry in multipart) + "\n  ]"
    (ASSETS / "blockstates" / f"{name}.json").write_text(text + "\n}\n", encoding="utf-8", newline="\n")


def add_corner_cap(caps, faces, bounds, origin, angle, offset):
    # The posts normally continue into the glass layer. Close the two bevels
    # on the loose floor, just below the zinc to avoid coplanar pixels.
    lo, hi = bounds
    half = math.sqrt(8)  # Half of the diagonal across a 4 x 4 corner.
    x0, x1 = (hi[0] - half, hi[0]) if origin[0] == hi[0] else (lo[0], lo[0] + half)
    surface = ((x0, hi[1], lo[2]), (x1, hi[1], lo[2] + half))
    shift = (offset[0], 16 - 1 / 64 - hi[1], offset[2])
    add_piece(caps, {"up": faces["up"]}, bounds, surface, origin, "y", angle, shift)


def write_core(front):
    """Open the rear of the stand without changing the assembled part or its greenprint rack."""
    elements = deepcopy(front)
    base, = (el for el in elements if el["to"] == [16, 6, 16] and "up" in el["faces"])
    deck, = (el for el in elements if el["to"] == [16, 16, 12] and "up" in el["faces"])
    joined_top = deck["faces"].pop("up")
    underside = base["faces"].pop("down")
    # The old ledge ran through the entire body at y=6. Keep just its exposed front four pixels.
    base["from"][2] = 12
    ledge = base["faces"]["up"]["uv"]
    ledge[1] = ledge[3] + (ledge[1] - ledge[3]) / 4
    deck["from"][2] = 10
    elements.append({"from": [0, 0, 0], "to": [16, 0, 16], "faces": {"down": underside}})

    def surface(side, first, last, face, *, interior=False):
        corners = list(zip(first, last))
        element = {"from": list(map(min, corners)), "to": list(map(max, corners)), "faces": {side: face}}
        if interior:
            # Match the upward-facing lid's brightness while retaining the world's light level.
            element["shade"] = False
        else:
            face["cullface"] = side
        elements.append(element)

    def casing_panel(side, low, high, *, interior=True):
        # Use the same two strips as the lid, including both blue edges, on each visible inner face.
        tl, bl, br, tr = face_vertices((low, high), side)
        left = [(a + b) // 2 for a, b in zip(tl, bl)]
        right = [(a + b) // 2 for a, b in zip(tr, br)]
        surface(side, tl, right, {"texture": "#casing", "uv": [0, 0, 16, 6]}, interior=interior)
        surface(side, left, br, {"texture": "#casing", "uv": [0, 10, 16, 16]}, interior=interior)

    casing_panel("down", (2, 14, 0), (14, 14, 10))
    casing_panel("up", (2, 2, 0), (14, 2, 10))
    casing_panel("east", (2, 2, 0), (2, 14, 10))
    casing_panel("west", (14, 2, 0), (14, 14, 10))
    casing_panel("north", (2, 2, 10), (14, 14, 10))

    def panel(side, rect, inset=None, *, texture="#casing", uv=None, mirror=False):
        # Coordinates run across and down a 16px face.
        start, bottom, _, right = face_vertices(((0, 0, 0), (16, 16, 16)), side)

        def point(u, v):
            return [a + (r - a) * u // 16 + (b - a) * v // 16 for a, b, r in zip(start, bottom, right)]

        x, y, x1, y1 = rect
        face = {"texture": texture, "uv": list(uv or rect)}
        if inset is not None:
            u = CORE_SIDE_ORIGIN[0] + inset[0]
            v = CORE_SIDE_ORIGIN[1] + inset[1]
            r, b = u + x1 - x, v + y1 - y
            if mirror:
                u, r = r, u
            face = make_face([(u, v), (u, b), (r, b), (r, v)])
        surface(side, point(x, y), point(x1, y1), face)

    # The glass shares the z=0 plane with the frame. Leave the four blue corner pixels uncovered.
    for rect in ((0, 0, 16, 2), (0, 14, 16, 16), (0, 2, 2, 14), (14, 2, 16, 14)):
        panel("north", rect)
    for x, y in product((2, 13), repeat=2):
        panel("north", (x, y, x + 1, y + 1))
    panel("north", (3, 2, 13, 3), texture="#glass", uv=(1, 0, 15, 1))
    panel("north", (2, 3, 14, 13), texture="#glass", uv=(0, 1, 16, 15))
    panel("north", (3, 13, 13, 14), texture="#glass", uv=(1, 15, 15, 16))

    def core_model(parts):
        core = make_model(parts)
        core["textures"].update(casing=CASING_TEXTURE, glass="minecraft:block/glass")
        return core

    # A completed floor covers both sides and needs its continuous deck even before the shell forms.
    top = {"from": [0, 16, 0], "to": [16, 16, 12], "faces": {"up": joined_top}}
    write_json(MODEL_DIR / "core_joined.json", core_model([*elements, top]))

    casing_panel("up", (0, 16, 0), (16, 16, 12), interior=False)
    for side in ("west", "east"):
        east = side == "east"
        for rect, inset in (
                ((0, 0, 12, 3), None), ((0, 3, 3, 13), None), ((3, 3, 12, 10), (0, 0)),
                ((3, 10, 13, 13), (0, 7)), ((13, 10, 16, 13), None), ((0, 13, 16, 16), None)):
            x, y, x1, y1 = rect
            panel(side, (16 - x1, y, 16 - x, y1) if east else rect, inset, mirror=east)

    write_json(ASSETS / "models/block" / f"{CORE_NAME}.json", core_model(elements))


def write_preview(caps):
    if len(caps) != 2:
        raise ValueError("Expected two beveled halves of the rear left corner")
    write_json(MODEL_DIR / "corner_cap.json", make_model(caps))
    casing = []
    core = []
    for facing, yaw in FACING_YAW.items():
        for tile in range(9):
            when = {"base": str(tile), "facing": facing}
            # Use the closed center and the plain front extension without a stand.
            part = {4: 40, 7: 43}.get(tile, tile)
            casing.append({"when": when, "apply": model(f"part_{part}", yaw)})
            if tile in PORT_YAW:
                casing.append({"when": when, "apply": model("port_closed", yaw + PORT_YAW[tile])})
            if tile in CORNER_YAW:
                casing.append({"when": when, "apply": model("corner_cap", yaw + CORNER_YAW[tile])})
        standalone = {"model": f"{NAMESPACE}:block/{CORE_NAME}"}
        if yaw:
            standalone["y"] = yaw
        core.append(f'    "facing={facing},formed=false,joined=false": {json.dumps(standalone)}')
        core.append(f'    "facing={facing},formed=false,joined=true": {json.dumps(model("core_joined", yaw))}')
        core.append(f'    "facing={facing},formed=true": {json.dumps(model("part_7", yaw))}')
    plain = [f'    "base=9": {{"model": "{NAMESPACE}:block/biotech_casing"}}']
    write_states("biotech_casing", plain, casing)
    write_states(CORE_NAME, core)


def write_blockstates(parts, full):
    # Explicit variants override the multipart fallback for cells without a socket.
    # Each port cell has one fixed deck and one independently rotated outer lip.
    variants = []
    multipart = []

    for part, elements in enumerate(parts):
        if 36 <= part < 45 and not elements:
            if part - 36 in PORT_YAW:
                continue  # The corresponding side below also covers its plain extension.
            name = f"part_{part - 36}"
        else:
            name = f"part_{part}" if elements else "empty"
            if full or part >= 36 and elements:
                write_json(MODEL_DIR / f"{name}.json", make_model(elements, part_particle(part)))
        for facing, rotation in FACING_YAW.items():
            if part not in PORT_YAW:
                variants.append(f'    "facing={facing},part={part}": {json.dumps(model(name, rotation))}')
                continue
            extension = part + 36
            multipart.append({"when": {"facing": facing, "part": f"{part}|{extension}"},
                              "apply": model(name, rotation)})
            for port, sample in PORT_SAMPLES.items():
                yaw = rotation + PORT_YAW[part] - PORT_YAW[sample]
                when = {"facing": facing, "part": str(part), "port": port}
                multipart.append({"when": when, "apply": model(f"port_{port}", yaw)})
            multipart.append({"when": {"facing": facing, "part": str(extension)},
                              "apply": model("port_closed", rotation + PORT_YAW[part])})
    write_states(NAME, variants, multipart)


def extend_walls(parts, full):
    """Reuse the existing 16-high straight wall layer, preserving hand-edited UV mirrors."""
    for part in range(18, 27):
        if full or not parts[part]:
            elements = deepcopy(parts[part])
        else:
            elements = json.loads((MODEL_DIR / f"part_{part}.json").read_text(encoding="utf-8"))["elements"]
        # The glass spans Y=16..54, the posts Y=19..52. Sample Y=27..43
        # instead of Y=32..48 on both, keeping texel boundaries integral.
        for element in elements:
            for face in element["faces"].values():
                u0, v0, u1, v1 = face["uv"]
                if face.get("rotation") or v1 - v0 != 16 * 16 / ATLAS_SIZE[1]:
                    raise ValueError(f"Unexpected vertical UVs in wall part {part}")
                shift = 5 * 16 / ATLAS_SIZE[1]
                face["uv"] = [u0, v0 + shift, u1, v1 + shift]
        yield elements


def extend_lid(cube, roof):
    """Keep the inspection cover's rim only on the outside of the enlarged roof."""
    bounds, axis, angle, faces = prepare_cube(cube)
    if bounds != ((-8, 62, -8), (8, 63, 8)) or angle:
        raise ValueError("Unexpected inspection cover geometry")
    _, deck = roof

    def halves(edges):
        # Retain exposed edges and repeat the middle eight pixels on internal halves.
        yield (-8, 0, 8) if edges & 1 else (-4, 4, 4)
        yield (0, 8, 8) if edges & 2 else (-4, 4, 12)

    # The cover hides the whole deck top, including in part 31. Reuse its zinc on interior tiles.
    zinc = deck["faces"].pop("up")
    yield [deck, {"from": [0, 14, 0], "to": [16, 15, 16], "faces": {"up": zinc}}]
    # Parts 54..68: west/east/north/south edge bits. All four edges use part 31.
    for mask in range(1, 15):
        elements = [deck]
        for (x0, x1, dx), (z0, z1, dz) in product(halves(mask), halves(mask >> 2)):
            piece = ((x0, 62, z0), (x1, 63, z1))
            add_piece(elements, faces, bounds, piece, cube["origin"], axis, angle, (dx, -48, dz))
        yield elements


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--extensions-only", action="store_true",
                        help="Regenerate only the extra chamber sizes, preserving the hand-edited atlas and original parts")
    full = not parser.parse_args().extensions_only
    source = json.loads(SOURCE.read_text(encoding="utf-8"))
    atlas, = source["textures"]
    resolution = source["resolution"]
    if (atlas["name"] != ATLAS or (atlas["uv_width"], atlas["uv_height"]) != ATLAS_SIZE
            or (resolution["width"], resolution["height"]) != ATLAS_SIZE):
        raise ValueError(f"Expected {ATLAS} with UV size {ATLAS_SIZE}")
    for group in source["groups"]:
        if any(group.get("rotation", (0, 0, 0))) or not group.get("export", True):
            raise ValueError(f"Unsupported group settings for {group['name']}")

    # Match LargeCultureChamberBlock's part numbering. The Blockbench front points south.
    cells = [(x, y, z) for y, z, x in product(range(0, 64, 16), range(-24, 24, 16), range(-24, 24, 16))]
    block_elements = [[] for _ in cells]
    item_elements = []
    paper = []
    lining = {}
    panels = {}
    rims = {part: [] for part in PORT_YAW}
    caps = []

    for cube in source["elements"]:
        if not cube.get("export", True):
            continue
        if cube["type"] != "cube" or cube.get("inflate", 0) or cube.get("stretch", [1, 1, 1]) != [1, 1, 1]:
            raise ValueError(f"Expected an uninflated cube for {cube['name']}")
        bounds, axis, angle, faces = prepare_cube(cube)
        origin = cube["origin"]
        if cube["name"] == "绿图 · 拟态图样":
            # The sheet and its projected entity are drawn together by the controller renderer.
            add_piece(paper, faces, bounds, bounds, origin, axis, angle, (8, 0, -8))
            continue
        if not angle and bounds in HATCH_PANELS:
            # Moving leaves retain their leading edges, hidden on the closed inventory model.
            panel = []
            add_piece(panel, faces, bounds, bounds, origin, axis, angle, (8, 0, 8))
            panels[HATCH_PANELS[bounds]] = panel[0]
            add_piece(item_elements, {"up": faces["up"]}, bounds, bounds, origin, axis, angle, (8, 0, 8), scale=0.25)
            continue
        if not angle:
            take_lining(bounds, faces, lining)
        add_piece(item_elements, faces, bounds, bounds, origin, axis, angle, (8, 0, 8), scale=0.25)
        for part, piece in split_cube(bounds, origin, axis, angle, cells, cube["name"]):
            offset = tuple(-start for start in cells[part])
            if part == 0 and angle and piece[1][1] == 16:
                add_corner_cap(caps, faces, bounds, origin, angle, offset)
            fixed = faces
            rim = port_rim(part, piece)
            if rim:
                # Keep the original underside with its cell, even when the lip is rotated.
                fixed = {"down": faces["down"]} if piece[0][1] == 0 else {}
                rim_faces = {d: uv for d, uv in faces.items() if d not in fixed}
                add_piece(rims[part], rim_faces, bounds, rim, origin, axis, angle, offset)
            add_piece(block_elements[part], fixed, bounds, piece, origin, axis, angle, offset)

    if len(paper) != 1:
        raise ValueError("Expected one removable greenprint on the front stand")
    MODEL_DIR.mkdir(parents=True, exist_ok=True)
    # Parts 36..44 reuse the closed edge and keep an uncut deck in the middle.
    floor = [[] for _ in range(9)]
    floor[4] = split_hatch(block_elements[4], lining, panels)
    # Front extensions have the same grain and zinc as the front, without the stand.
    floor[7] = [el for el in block_elements[7] if el["from"][0] == 0 and el["to"][0] == 16]
    block_elements.extend(floor)
    block_elements.extend(extend_walls(block_elements, full))  # Parts 45..53.
    cover, = (cube for cube in source["elements"] if cube["name"] == "检修舱盖")
    block_elements.extend(extend_lid(cover, block_elements[31]))
    if full:
        write_preview(caps)
        write_core(block_elements[7])
        TEXTURE_DIR.mkdir(parents=True, exist_ok=True)
        for name, sample in PORT_SAMPLES.items():
            write_json(MODEL_DIR / f"port_{name}.json", make_model(rims[sample]))
        for name, panel in panels.items():
            write_json(MODEL_DIR / f"hatch_{name}.json", make_model([panel]))
        write_json(MODEL_DIR / "greenprint.json", make_model(paper, ATLAS_TEXTURE))
        # Discard the obsolete sprout panel embedded in older Blockbench exports.
        image = Image.open(BytesIO(base64.b64decode(atlas["source"].split(",", 1)[1]))).convert("RGBA")
        image.paste((0, 0, 0, 0), (56, 64, 66, 74))
        image.save(TEXTURE_DIR / ATLAS)

    write_blockstates(block_elements, full)
    if not full:
        return
    item = make_model(item_elements)
    item["display"] = {
        "gui": {"rotation": [25, 35, 0], "scale": [0.8, 0.8, 0.8]},
        "fixed": {"scale": [0.75, 0.75, 0.75]},
    }
    write_json(ASSETS / "models/item" / f"{NAME}.json", item)


if __name__ == "__main__":
    main()
