"""Sorts BodyParts3D elements into the app's twin views and body groups.

usage: classify.py <bodyparts3d dir> <bounds.json> <out.json>
Output: element id -> list of [view, group]; group REST is faint context.
"""
import collections, csv, json, re, sys

SRC, BOUNDS, OUT = sys.argv[1:4]
B = json.load(open(BOUNDS))
conc = collections.defaultdict(set)
size = collections.Counter()
rows = []
for f in ("isa_element_parts.txt", "partof_element_parts.txt"):
    for r in csv.reader(open(f"{SRC}/{f}", encoding="utf-8"), delimiter="\t"):
        if r[0].startswith("FMA"):
            rows.append((f[:3], r[1].lower(), r[2]))
            size[(f[:3], r[1].lower())] += 1
leaf = {}
for tree, n, e in rows:
    conc[e].add(n)
    if tree == "isa" and (e not in leaf or size[("isa", leaf[e])] > size[("isa", n)]):
        leaf[e] = n

def whole(e, *words):  # the element belongs to a concept named exactly (left|right) <word>
    return any(re.fullmatch(r"(left |right )?(" + "|".join(words) + ")", n) for n in conc[e])

def named(e, *words):  # its own name holds one of the words
    return re.search(r"\b(" + "|".join(words) + r")\b", leaf[e]) is not None

def centre(e):
    b = B[e]
    return (b[0] + b[3]) / 2, (b[1] + b[4]) / 2, (b[2] + b[5]) / 2

BONES = [
    ("TEETH_MOUTH", ["mandible"]),
    ("PELVIS_HIP", ["sacrum", "coccyx", "hip bone"]),
    ("RIBS_STERNUM", ["sternum", "manubrium"]),
    ("SPINE", ["vertebra", "atlas", "axis", "intervertebral disk"]),
    ("RIBS_STERNUM", ["rib", "sternum", "costal cartilage", "manubrium", "xiphoid process"]),
    ("SHOULDER_ARM", ["clavicle", "scapula", "humerus", "radius", "ulna"]),
    ("THIGH_KNEE_SHIN", ["femur", "patella", "tibia", "fibula"]),
]
MUSCLES = [
    ("MUSCLES_CHEST", ["pectoralis major", "pectoralis minor", "serratus anterior", "subclavius", "diaphragm"], ["muscle of thorax"]),
    ("MUSCLES_BACK", ["trapezius", "latissimus dorsi", "rhomboid major", "rhomboid minor", "levator scapulae",
                      "intertransversarius", "intertransversarii"], ["muscle of vertebral column", "muscle of back"]),
    ("MUSCLES_SHOULDER", ["deltoid"], ["muscle of shoulder"]),
    ("MUSCLES_UPPER_ARM", ["biceps brachii", "triceps brachii"], ["muscle of arm"]),
    ("MUSCLES_FOREARM_HAND", ["pollicis", "carpi ulnaris", "pronator teres", "of hand", "of wrist"], ["muscle of forearm", "muscle of hand"]),
    ("MUSCLES_HEAD_NECK", ["longus colli", "cricothyroid", "aryepiglotticus", "levator palpebrae superioris"], ["muscle of head", "muscle of neck"]),
    ("MUSCLES_ABDOMEN", [], ["muscle of abdomen"]),
    ("MUSCLES_HIP", ["iliococcygeus", "pubococcygeus", "puborectalis", "coccygeus"], ["muscle of pelvic girdle", "muscle of pelvis"]),
    ("MUSCLES_THIGH", ["femoris", "vastus \\w+", "iliotibial tract"], ["muscle of thigh"]),
    ("MUSCLES_LOWER_LEG", ["gastrocnemius", "calcaneal tendon", "hallucis", "of foot"], ["muscle of leg", "muscle of foot"]),
]
ORGANS = [
    ("EYES", ["eyeball"], ["lacrimal", "eyelid", "cornea", "lens", "retina", "corona ciliaris", "choroid", "sclera", "iris", "anterior chamber", "posterior chamber", "vitreous"]),
    ("BRAIN_NERVES", ["brain", "spinal cord"], ["nerve", "ganglion"]),
    ("HEART_CIRCULATION", ["heart"], []),
    ("LUNGS", ["lung", "trachea"], ["bronchus", "bronchial tree"]),
    ("LIVER", ["liver"], []),
    ("DIGESTIVE", ["stomach", "esophagus", "small intestine", "large intestine", "pancreas", "gallbladder", "duodenum", "jejunum",
                   "ileum", "rectum", "biliary tree"],
     ["colon", "appendix", "ileocecal junction", "cystic duct", "hepatic duct", "bile duct", "anal canal"]),
    ("KIDNEYS_URINARY", ["kidney", "ureter", "urinary bladder", "urethra"], []),
    ("ENDOCRINE", ["thyroid gland", "adrenal gland", "pituitary gland", "parathyroid gland"], []),
    ("REPRODUCTIVE", ["testis", "epididymis", "prostate", "penis", "seminal vesicle", "deferent duct"], ["penis"]),
    ("TEETH_MOUTH", ["tongue"], ["gingiva of (upper|lower) jaw", "sublingual gland", "submandibular gland", "parotid gland"]),
    ("EARS_NOSE_THROAT", ["external ear", "larynx", "pharynx"],
     ["cartilage", "epiglottis", "vocal ligament", "conus elasticus", "thyrohyoid membrane", "nasal concha"]),
]
VESSEL = r"(.* )?(artery|arteries|vein|veins|arterial tree.*|venous tree.*|vena cava|aorta|venous arch.*|venous network.*|palmar arch|plantar arch|coronary sinus|.* trunk)"

def vessel_place(e):
    if named(e, "coronary", "cardiac", "interventricular", "marginal", "atrial") and whole(e, "heart"):
        return "CORONARY_VESSELS"
    if whole(e, "coronary artery", "cardiac vein") or named(e, "coronary sinus"):
        return "CORONARY_VESSELS"
    if whole(e, "pulmonary artery", "pulmonary vein", "pulmonary trunk", "lung"):
        return "LUNG_VESSELS"
    if whole(e, "aorta") or named(e, "aorta"):
        return "AORTA"
    if named(e, "vena cava", "brachiocephalic vein"):
        return "VENA_CAVA"
    if named(e, "carotid", "jugular", "vertebral artery", "vertebral vein", "thyroid"):
        return "NECK_VESSELS"
    if named(e, "iliac"):
        return "PELVIC_VESSELS"
    x, y, z = centre(e)
    if z > 1400:
        return "REST"  # vessels of the head
    if (abs(x) > 165 and z > 600) or z < 790:
        return "LIMB_VESSELS"
    if z < 950:
        return "PELVIC_VESSELS"
    if z < 1190:
        return "ABDOMINAL_VESSELS"
    return "REST"

out = {}
later = []
for e in sorted(leaf):
    n = leaf[e]
    put = []
    if whole(e, "tooth") or "tooth" in conc[e]:
        put = [("organs", "TEETH_MOUTH"), ("skeleton", "TEETH_MOUTH")]
    elif n == "skin":
        put = [("skin", "SKIN")]
    elif re.search(r"\bhair\b|eyebrow", n):
        put = []
    elif re.fullmatch(VESSEL, n) or any(re.fullmatch(r"(artery|vein|arterial tree organ|venous tree organ|vascular tree)", c) for c in conc[e]):
        put = [("vessels", vessel_place(e))]
    elif named(e, "papillary muscle"):
        put = [("organs", "HEART_CIRCULATION")]
    elif "bone organ" in conc[e] or named(e, "costal cartilage", "sternum", "manubrium", "intervertebral disk"):
        g = next((g for g, w in BONES if named(e, *w)), None)
        x, y, z = centre(e)
        if g is None and whole(e, "skull") or n == "hyoid bone":
            g = "SKULL"
        if g is None:
            g = "WRIST_HAND" if z > 500 else "ANKLE_FOOT"
        put = [("skeleton", g)]
    elif "muscle organ" in conc[e] or re.search(r"muscle|tendon|iliotibial|deltoid|trapezius|pectoralis|head of|part of longus|cricothyroid|"
                                               r"vastus|rectus femoris|coccygeus|puborectalis|aryepiglotticus|interossei|lumbricals|"
                                               r"intertransversarii|retinaculum", n):
        g = next((g for g, own, wh in MUSCLES if (own and named(e, *own)) or (wh and whole(e, *wh))), None)
        if g is None:
            later.append(e)
            continue
        put = [("muscles", g)]
    else:
        g = next((g for g, wh, own in ORGANS if (wh and whole(e, *wh)) or (own and named(e, *own))), None)
        x, y, z = centre(e)
        if g is None and z > 1480 and abs(x) < 80 and not re.search(r"ligament|raphe|tarsal plate|mouth|conduit|trochlea|ring", n):
            g = "BRAIN_NERVES"
        if g is None and n == "spleen":
            g = "REST"
        put = [("organs", g)] if g else []
    out[e] = put
known = [(centre(e), p[0][1]) for e, p in out.items() if p and p[0][0] == "muscles"]
for e in later:  # a muscle part with no region of its own takes the region of the nearest muscle
    c = centre(e)
    out[e] = [("muscles", min(known, key=lambda k: sum((a - b) ** 2 for a, b in zip(k[0], c)))[1])]
json.dump({"groups": out, "names": leaf}, open(OUT, "w"))
c = collections.Counter(p for ps in out.values() for p in ps)
for k in sorted(c):
    print(k, c[k])
short = lambda es: "; ".join(sorted({re.sub(r"\b(right|left) ", "", leaf[e]) for e in es}))
print("\n## dropped:", short(e for e, p in out.items() if not p)[:1800])
print("\n## by nearest muscle:", "; ".join(sorted({re.sub(r"\b(right|left) ", "", leaf[e]) + ">" + out[e][0][1][8:] for e in later}))[:1500])
for g in ("REST", "ABDOMINAL_VESSELS", "PELVIC_VESSELS", "NECK_VESSELS", "VENA_CAVA"):
    print("\n## vessels", g, short(e for e, p in out.items() if ("vessels", g) in [tuple(q) for q in p])[:900])
print("\n## organs BRAIN", short(e for e, p in out.items() if ("organs", "BRAIN_NERVES") in p)[:700])
print("\n## skull", short(e for e, p in out.items() if ("skeleton", "SKULL") in p)[:500])
