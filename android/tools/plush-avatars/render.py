# Renders the plush characters: body (with a smooth face), one arm with its hand, and one leg, each on a transparent ground.
# blender --background --factory-startup --python render.py -- nox|puf body|arm|leg out.webp size samples hairs
# Or with the bpy package from PyPI: python render.py -- ... (it renders on the processor where there is no Metal).
# The app uses, from the same model: body 1280, arm 768, leg 560 (drawable-nodpi/plush_*.webp) at 40 samples.
import bpy, sys, math, random
from mathutils import Vector
args = sys.argv[sys.argv.index('--') + 1:]
who, part, out, size, samples = args[0], args[1], args[2], int(args[3]), int(args[4])
bpy.ops.wm.read_factory_settings(use_empty=True)
sc = bpy.context.scene
LOOK = {
  'nox': dict(root=(0.002,0.002,0.002), tip=(0.020,0.020,0.022), face=(0.050,0.053,0.060), len=0.042, frizz=0.016, rough=0.5),
  'puf': dict(root=(0.66,0.27,0.12), tip=(1.0,0.70,0.44), face=(0.72,0.38,0.25), len=0.075, frizz=0.03, rough=0.5),
}[who]

def body_radius(z):
    # A capsule a little fuller low down: z from -1.25 to 1.05.
    top, low = 1.05, -1.25
    t = (z - low) / (top - low)
    if t <= 0 or t >= 1: return 0.0
    r = 0.76 + 0.06 * math.cos((t - 0.28) * math.pi)
    cap = 0.86
    if z > top - cap: r *= math.sqrt(max(0, 1 - ((z - (top - cap)) / cap) ** 2))
    foot = 0.42
    if z < low + foot: r *= max(0, 1 - ((low + foot - z) / foot) ** 2.6) ** (1/2.6)
    return r

def in_face(x, z):
    # The smooth plate: a rounded, wide shape.
    return (abs(x) / 0.555) ** 2.7 + (abs(z - 0.34) / 0.405) ** 2.7

def mesh_from(verts, faces, name):
    me = bpy.data.meshes.new(name); me.from_pydata(verts, [], faces); me.update()
    ob = bpy.data.objects.new(name, me); sc.collection.objects.link(ob)
    for p in me.polygons: p.use_smooth = True
    return ob

def lathe(n=128, m=150):
    verts, faces = [], []
    zs = [-1.25 + 2.30 * (0.5 - 0.5 * math.cos(math.pi * j / m)) for j in range(m + 1)]
    for z in zs:
        r = max(body_radius(z), 0.0005)
        for i in range(n):
            a = 2 * math.pi * i / n
            x, y = r * math.sin(a), -r * math.cos(a) * 0.93
            # The plate sits a little inside the fur.
            if y < 0:
                f = in_face(x, z)
                if f < 1.25:
                    k = min(1, max(0, (1.25 - f) / 0.35)); y += 0.035 * k * k * (3 - 2 * k)
            verts.append((x, y, z))
    for j in range(m):
        for i in range(n):
            faces.append((j*n+i, j*n+(i+1)%n, (j+1)*n+(i+1)%n, (j+1)*n+i))
    return verts, faces

def principled(name, color, rough, **kw):
    ma = bpy.data.materials.new(name); ma.use_nodes = True
    b = next(n for n in ma.node_tree.nodes if n.type == 'BSDF_PRINCIPLED')
    b.inputs['Base Color'].default_value = (*color, 1); b.inputs['Roughness'].default_value = rough
    for k, v in kw.items(): b.inputs[k.replace('_', ' ')].default_value = v
    return ma

def fur_material():
    ma = bpy.data.materials.new('fur'); ma.use_nodes = True
    nt = ma.node_tree; nt.nodes.clear()
    o = nt.nodes.new('ShaderNodeOutputMaterial'); h = nt.nodes.new('ShaderNodeBsdfHairPrincipled')
    info = nt.nodes.new('ShaderNodeHairInfo'); ramp = nt.nodes.new('ShaderNodeValToRGB')
    ramp.color_ramp.elements[0].color = (*LOOK['root'], 1); ramp.color_ramp.elements[1].color = (*LOOK['tip'], 1)
    h.parametrization = 'COLOR'
    h.inputs['Roughness'].default_value = LOOK['rough']; h.inputs['Radial Roughness'].default_value = 0.55
    if 'Random Color' in h.inputs: h.inputs['Random Color'].default_value = 0.5
    if 'Random Roughness' in h.inputs: h.inputs['Random Roughness'].default_value = 0.4
    nt.links.new(info.outputs['Intercept'], ramp.inputs[0]); nt.links.new(ramp.outputs[0], h.inputs['Color'])
    nt.links.new(h.outputs[0], o.inputs[0])
    return ma

def furry(ob, keep, count, length=None):
    """Hair as real curves: rooted on the surface, combed down, curling a little and clumped as plush is."""
    rnd = random.Random(7); me = ob.data
    tris = []; me.calc_loop_triangles(); acc = 0
    for t in me.loop_triangles:
        acc += t.area; tris.append((acc, t))
    import bisect
    keys = [a for a, _ in tris]
    # Clumps: hairs lean together towards the nearest of many random centres.
    pts, ks = [], 5
    L = length or LOOK['len']
    made = 0
    from mathutils import noise
    data = []
    while made < count:
        t = tris[min(bisect.bisect(keys, rnd.random() * acc), len(tris) - 1)][1]
        a, b, c = [me.vertices[i].co for i in t.vertices]
        u, v = rnd.random(), rnd.random()
        if u + v > 1: u, v = 1 - u, 1 - v
        p = a + (b - a) * u + (c - a) * v
        made += 1
        amount = keep(p)
        if amount <= 0 or rnd.random() > amount: continue
        n = t.normal
        q = p * 13
        clump = Vector((noise.noise(q), noise.noise(q + Vector((31, 7, 3))), noise.noise(q + Vector((5, 19, 41)))))
        q2 = p * 34
        clump2 = Vector((noise.noise(q2), noise.noise(q2 + Vector((31, 7, 3))), noise.noise(q2 + Vector((5, 19, 41)))))
        down = Vector((0, 0, -0.55))
        d = (n + down * 0.55 + clump * 0.75 + clump2 * 0.6 + Vector((rnd.gauss(0, .16), rnd.gauss(0, .16), rnd.gauss(0, .16)))).normalized()
        if d.dot(n) < 0.15: d = (d + n * 0.5).normalized()
        l = L * (0.55 + 0.6 * rnd.random()) * (0.75 + 0.25 * amount) * (1 + 0.35 * noise.noise(p * 6))
        w1, w2 = rnd.random() * 6.28, 2.0 + rnd.random() * 3
        side = d.orthogonal().normalized(); up = d.cross(side)
        for k in range(ks):
            s = k / (ks - 1)
            wob = LOOK['frizz'] * s * 0.6
            pos = p + d * (l * s) + down * (l * s * s * 0.55) + side * (math.cos(w1 + w2 * s) - math.cos(w1)) * wob + up * (math.sin(w1 + w2 * s) - math.sin(w1)) * wob
            pts.extend(pos)
        data.append(1)
    cu = bpy.data.hair_curves.new('hair'); cu.add_curves([ks] * len(data))
    cu.attributes['position'].data.foreach_set('vector', pts)
    rad = cu.attributes.get('radius') or cu.attributes.new('radius', 'FLOAT', 'POINT')
    r0 = 0.0024
    rad.data.foreach_set('value', [r0 * (1 - 0.75 * k / (ks - 1)) for _ in data for k in range(ks)])
    hob = bpy.data.objects.new('hair', cu); sc.collection.objects.link(hob); cu.materials.append(fur_material())
    hob.matrix_world = ob.matrix_world.copy()
    print('hairs', len(data))
    return hob

skin = principled('skin', tuple(c * 0.6 for c in LOOK['root']), 0.9)
face = principled('face', LOOK['face'], 0.52 if who == 'nox' else 0.5, Subsurface_Weight=0.0 if who == 'nox' else 0.35, Coat_Weight=0.12, Coat_Roughness=0.35)
if who == 'puf': next(n for n in face.node_tree.nodes if n.type == 'BSDF_PRINCIPLED').inputs['Subsurface Scale'].default_value = 0.12

DENS = int(args[5]) if len(args) > 5 else 420000
if part == 'body':
    v, f = lathe(); ob = mesh_from(v, f, 'body')
    ob.data.materials.append(skin); ob.data.materials.append(face)
    for p in ob.data.polygons:
        c = p.center
        if c.y < 0 and in_face(c.x, c.z) < 1.12: p.material_index = 1
    def keep(p):
        if p.y >= 0.45: return 0
        if p.y > 0: return 1
        k = in_face(p.x, p.z)
        return 0 if k < 1.0 else min(1, (k - 1.0) / 0.16 + 0.25)
    furry(ob, keep, DENS)
    if who == 'puf':
        for s in (-1, 1):
            bpy.ops.mesh.primitive_uv_sphere_add(segments=48, ring_count=32, radius=1, location=(s * 0.50, 0.02, 0.90))
            ear = bpy.context.object; ear.scale = (0.235, 0.15, 0.235); ear.rotation_euler = (0.1, s * 0.35, 0)
            bpy.ops.object.transform_apply(location=False, rotation=True, scale=True)
            bpy.ops.object.shade_smooth(); ear.data.materials.append(skin); ear.data.materials.append(face)
            def inner(p): return (p.x / 0.135) ** 2 + ((p.z + 0.01) / 0.135) ** 2
            for q in ear.data.polygons:
                if q.center.y < 0 and inner(q.center) < 1: q.material_index = 1
            bpy.context.view_layer.update()
            furry(ear, lambda p: 0 if p.y < 0 and inner(p) < 0.92 else 1, DENS // 9)
else:
    def tube(profile, n=72, m=90):
        # A soft shape around the z axis: profile(t) gives its half width and depth from the top (0) to the bottom (1).
        verts, faces = [], []
        for j in range(m + 1):
            t = 0.5 - 0.5 * math.cos(math.pi * j / m); x0, z, rx, ry = profile(t)
            for i in range(n):
                q = 2 * math.pi * i / n; verts.append((x0 + rx * math.sin(q), -ry * math.cos(q), z))
        for j in range(m):
            for i in range(n): faces.append((j*n+i, (j+1)*n+i, (j+1)*n+(i+1)%n, j*n+(i+1)%n))
        return verts, faces
    def smooth(t): t = min(1, max(0, t)); return t * t * (3 - 2 * t)
    def ends(t, top, low):
        k = 1.0
        if t < top: k *= math.sqrt(max(0, 1 - ((top - t) / top) ** 2))
        if t > 1 - low: k *= math.sqrt(max(0, 1 - ((t - (1 - low)) / low) ** 2))
        return max(k, 0.002)
    if part == 'arm':
        # One arm, hanging from its shoulder at the origin: fuller towards the wrist, then a mitten and its thumb.
        def arm(t):
            r = 0.165 + 0.045 * smooth(t / 0.55) - 0.028 * math.exp(-((t - 0.70) / 0.07) ** 2) + 0.012 * smooth((t - 0.74) / 0.1)
            r *= ends(t, 0.17, 0.19); return (0.0, 0.14 - 1.13 * t, r, r * 0.92)
        shapes = [arm]
        def thumb(t):
            r = 0.088 * ends(t, 0.35, 0.40); return (-0.13 - 0.17 * t, -0.58 - 0.22 * t, r, r)
        shapes.append(thumb)
    else:
        # One leg under the body: a short, full stump on a flat foot that points a little forward.
        def leg(t):
            r = (0.255 + 0.03 * smooth((t - 0.45) / 0.4)) * ends(t, 0.25, 0.001)
            low = 0.16
            if t > 1 - low: r *= max(0.002, 1 - ((t - (1 - low)) / low) ** 2.8) ** (1 / 2.8)
            return (0.0, 0.26 - 0.62 * t, r, r)
        shapes = [leg]
    for shape in shapes:
        v, f = tube(shape); ob = mesh_from(v, f, part); ob.data.materials.append(skin); ob.data.update()
        furry(ob, lambda p: 0 if p.y > 0.1 else 1, int(DENS * (0.05 if shape is not shapes[0] else 0.26 if part == 'arm' else 0.16)))

# A soft studio: a wide key above on the left, a cool fill, and a strong rim that draws the fur's edge.
def area(loc, target, size, power, color=(1, 1, 1)):
    l = bpy.data.lights.new('a', 'AREA'); l.shape = 'DISK'; l.size = size; l.energy = power; l.color = color
    o = bpy.data.objects.new('a', l); sc.collection.objects.link(o); o.location = loc
    o.rotation_euler = (Vector(target) - Vector(loc)).to_track_quat('-Z', 'Y').to_euler()
g = 0.62 if who == 'nox' else 0.50
area((-2.6, -4.0, 3.6), (0, 0, 0.1), 2.6, (330 if who == 'nox' else 400) * g, (1, 0.96, 0.90))
area((3.4, -3.4, 1.0), (0, 0, 0), 3.0, 110 * g, (0.88, 0.93, 1))
rim = (0.22 if part != 'body' else 1.0) * (1.0 if who == 'nox' else 0.32)
area((1.8, 3.2, 3.0), (0, 0, 0.4), 1.6, 420 * g * rim, (1, 1, 1))
area((-3.0, 2.4, 1.2), (0, 0, 0), 1.6, 260 * g * rim, (0.93, 0.96, 1))
w = bpy.data.worlds.new('w'); sc.world = w; w.use_nodes = True
bg = next(n for n in w.node_tree.nodes if n.type == 'BACKGROUND'); bg.inputs[0].default_value = (0.9, 0.92, 0.96, 1); bg.inputs[1].default_value = 0.30 if who == 'nox' else 0.42

cam = bpy.data.cameras.new('c'); co = bpy.data.objects.new('c', cam); sc.collection.objects.link(co); sc.camera = co
cam.type = 'PERSP'; cam.lens = 110; cam.sensor_width = 36
# Body: 2.6 units across; arm: 1.4 and leg: 0.95, with the shoulder and the hip at a known place.
span, centre = {'body': (2.6, -0.06), 'arm': (1.4, -0.45), 'leg': (0.95, -0.06)}[part]
dist = span * cam.lens / 36
co.location = (0, -dist, centre); co.rotation_euler = (math.pi / 2, 0, 0)
sc.render.engine = 'CYCLES'; sc.cycles.samples = samples; sc.cycles.use_denoising = True
try:
    pr = bpy.context.preferences.addons['cycles'].preferences; pr.compute_device_type = 'METAL'; pr.get_devices()
    for d in pr.devices: d.use = d.type == 'METAL'
    sc.cycles.device = 'GPU'
except Exception: sc.cycles.device = 'CPU'
sc.render.film_transparent = True; sc.render.resolution_x = sc.render.resolution_y = size
sc.render.image_settings.file_format = 'WEBP' if out.endswith('webp') else 'PNG'; sc.render.image_settings.quality = 90; sc.render.image_settings.color_mode = 'RGBA'
sc.view_settings.view_transform = 'Standard'
sc.render.filepath = out; bpy.ops.render.render(write_still=True)
