"""Builds web/assets/mascotte.svg: an SVG sprite with the traced body and two hand-drawn faces.

Usage: python3 tools/build_mascot.py <trace.json from vectorize_mascot.py>
Symbols: #m-fill (silhouette), #m-body, #m-grumpy (the original look), #m-smile ("l'ho fatta sorriderla").
Coordinates are in the trace's 0..707 x 0..952 space.
"""
import json
import re
import sys
from pathlib import Path

trace = json.load(open(sys.argv[1]))
W, H = trace["w"], trace["h"]
# the traced face features are mush at this resolution: dropped and redrawn below
# tight boxes around the features only, so the cheek and the side of the face survive
FACE = [(135, 405, 215, 480),   # left brow and eye
        (255, 410, 375, 510),   # right brow and eye
        (185, 495, 250, 570)]   # nose and mouth


def inside_face(d):
    nums = list(map(float, re.findall(r"-?\d+(?:\.\d+)?", d)))
    pts = list(zip(nums[0::2], nums[1::2]))
    return any(all(b[0] <= x <= b[2] and b[1] <= y <= b[3] for x, y in pts) for b in FACE)


def in_box(x, y):
    return any(b[0] <= x <= b[2] and b[1] <= y <= b[3] for b in FACE)


def clip(d):
    """Keep the longest run of points outside the face boxes (a hair line can run into a brow)."""
    nums = list(map(float, re.findall(r"-?\d+(?:\.\d+)?", d)))
    pts = list(zip(nums[0::2], nums[1::2]))
    if not any(in_box(*p) for p in pts):
        return d
    runs, cur = [], []
    for p in pts:
        if in_box(*p):
            runs.append(cur); cur = []
        else:
            cur.append(p)
    runs.append(cur)
    run = max(runs, key=len)
    if len(run) < 3:
        return None
    out = f"M{run[0][0]:.0f},{run[0][1]:.0f}"
    for a, b in zip(run[1:-1], run[2:]):
        out += f"Q{a[0]:.0f},{a[1]:.0f} {(a[0] + b[0]) / 2:.0f},{(a[1] + b[1]) / 2:.0f}"
    return out


body = [c for c in (clip(d) for d in trace["paths"]) if c]

NOSE = "M207,505 L230,512"
GRUMPY = [
    "M128,402 Q165,420 205,446",                      # brows pulled down to the middle
    "M204,447 Q212,444 216,436",                      # the cross little flicks at their inner ends
    "M262,446 Q310,428 366,420",
    "M262,446 Q264,456 270,463",
    "M126,462 Q160,482 202,470",                      # eyes shut tight
    "M272,478 Q320,486 368,468",
    "M140,475 L134,487", "M156,479 L152,492", "M173,480 L171,493",
    "M291,484 L288,497", "M311,487 L310,500", "M333,484 L334,497", "M352,478 L357,490",
    NOSE,
    "M193,534 Q192,544 200,545 Q222,549 247,563",     # lopsided pout, as embroidered
]
SMILE = [
    "M132,418 Q162,402 196,416",                      # brows relaxed and lifted
    "M272,426 Q316,408 362,420",
    "M130,478 Q163,454 198,476",                      # happy closed eyes
    "M276,484 Q320,458 366,480",
    "M128,476 L117,469", "M367,478 L379,470",
    NOSE,
    "M188,538 Q221,576 254,536",                      # the smile
    "M118,512 L131,505", "M133,518 L146,511",         # blush
    "M332,514 L345,507", "M347,520 L360,513",
]

# ---- Preciosa: the same head and hair, a new pose and face ----
# Below the neck the stencil is her crossed arms: dropped. Kept: every line that stays above the collar.
def ys(d):
    nums = list(map(float, re.findall(r"-?\d+(?:\.\d+)?", d)))
    return nums[1::2]


HEAD_BODY = [d for d in body if max(ys(d)) <= 712]
# open shoulders, and both hands holding a heart in front of her chest
PRECIOSA_POSE = [
    "M222,642 Q160,650 110,680 Q55,715 45,790 Q36,860 40,946",          # left shoulder and side
    "M345,642 Q410,652 450,690 Q492,735 488,810 Q484,880 490,946",      # right shoulder and side
    "M270,772 C250,734 196,744 204,786 C212,824 254,842 270,868 C286,842 328,824 336,786 C344,744 290,734 270,772",  # the heart
    "M210,804 Q192,816 199,834 Q207,848 226,845",                         # left hand round the heart
    "M204,818 L216,816", "M209,831 L221,829",                             # its fingers
    "M199,834 Q160,870 132,946", "M226,845 Q198,890 186,946",             # left forearm
    "M330,804 Q348,816 341,834 Q333,848 314,845",                         # right hand
    "M336,818 L324,816", "M331,831 L319,829",
    "M341,834 Q380,870 408,946", "M314,845 Q342,890 354,946",             # right forearm
]
PRECIOSA_FACE = [
    "M132,416 Q164,390 202,406",                      # left brow arched up: "of course"
    "M272,424 Q318,404 364,418",
    "M136,470 Q168,440 204,466 Q172,492 136,470",    # left eye open
    "M170,466 m-9,0 a9,9 0 1,0 18,0 a9,9 0 1,0 -18,0",
    "M137,466 L125,458", "M146,456 L139,445",         # lashes
    "M278,480 Q320,454 362,478",                      # right eye: a wink
    "M362,478 L375,470",
    NOSE,
    "M186,534 Q222,546 258,530",                      # open smile
    "M186,534 Q222,588 258,530",
    "M118,512 L131,505", "M133,518 L146,511",         # blush
    "M332,514 L345,507", "M347,520 L360,513",
]


def preciosa_fill():
    """Silhouette for the new pose: the original head (above the collar) plus the new body, filled solid."""
    import cv2
    import numpy as np
    k = 2
    m = np.zeros((H * k, W * k), np.uint8)
    head = re.findall(r"[ML]?(-?\d+),(-?\d+)", trace["silhouette"])
    pts = np.array([[int(x) * k, int(y) * k] for x, y in head], np.int32)
    cv2.fillPoly(m, [pts], 255)
    m[655 * k:, :] = 0
    body_poly = np.array([[222, 640], [110, 680], [45, 790], [40, 946], [490, 946], [488, 810], [450, 690], [345, 642]], np.int32) * k
    cv2.fillPoly(m, [body_poly], 255)
    cv2.rectangle(m, (200 * k, 560 * k), (360 * k, 700 * k), 255, -1)   # neck
    m = cv2.morphologyEx(m, cv2.MORPH_CLOSE, np.ones((25, 25), np.uint8))
    cs, _ = cv2.findContours(m, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
    c = cv2.approxPolyDP(max(cs, key=cv2.contourArea), 2 * k, True)[:, 0, :] / k
    return "M" + "L".join(f"{x:.0f},{y:.0f}" for x, y in c) + "Z"


# ---- Malamente: the owner, judged like the girls. A new drawing in the same line style, not traced:
# curly hair, one brow up, bored half-closed eyes on the phone, a smirk, her heart on the screen ignored.
import math  # noqa: E402
f = lambda v: f"{v:.0f}"  # noqa: E731
def _curl(cx, cy, r, a0=200, sweep=330, tight=0.35):
    pts = []
    n = 16
    for i in range(n + 1):
        t = i / n; a = math.radians(a0 + sweep * t); rr = r * (1 - (1 - tight) * t)
        pts.append((cx + rr * math.cos(a), cy + 0.9 * rr * math.sin(a)))
    d = f"M{f(pts[0][0])},{f(pts[0][1])}"
    for a, b in zip(pts[1::2], pts[2::2]):
        d += f"Q{f(a[0])},{f(a[1])} {f(b[0])},{f(b[1])}"
    return d

def _scallop(cx, cy, rx, ry, a_from, a_to, n, bulge):
    """Cloud outline: bumps along an ellipse arc (angles in degrees, screen coords: -90 = top)."""
    pts = [(cx + rx * math.cos(math.radians(a)), cy + ry * math.sin(math.radians(a)))
           for a in [a_from + (a_to - a_from) * i / n for i in range(n + 1)]]
    d = f"M{f(pts[0][0])},{f(pts[0][1])}"
    for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
        mx, my = (x0 + x1) / 2, (y0 + y1) / 2
        nx, ny = mx - cx, my - cy; L = math.hypot(nx, ny)
        d += f"Q{f(mx + bulge * nx / L)},{f(my + bulge * ny / L)} {f(x1)},{f(y1)}"
    return d

M_HAIR = [_scallop(300, 300, 225, 215, 158, 382, 13, 46)]
# curls inside the cloud, loose rows; a few tumble onto the forehead
for x, y, r, a in [(170,250,30,200),(235,200,32,230),(305,180,32,250),(375,195,32,270),(435,245,30,300),
                   (200,320,28,180),(265,275,30,210),(335,262,30,240),(400,300,28,280),(460,330,26,310),
                   (150,340,24,160)]:
    M_HAIR.append(_curl(x, y, r, a))
for x, y, r, a in [(205,388,26,240),(262,372,28,220),(322,376,26,260),(378,392,24,300)]:
    M_HAIR.append(_curl(x, y, r, a, 300, 0.4))

M_HEAD = [
    "M150,390 Q136,488 168,560 Q212,640 290,644 Q362,640 398,580 Q428,526 428,450",   # face
    "M428,446 Q466,430 472,478 Q476,524 428,532",                                     # ear
    "M440,466 Q454,480 440,504",
    "M428,400 L428,446",
    "M248,640 L246,690", "M338,632 L342,686",                                           # neck
]
M_BODY = [
    "M246,690 Q292,714 342,686",
    "M246,690 Q150,694 92,746 Q48,796 40,946",
    "M342,686 Q452,684 512,734 Q566,786 574,946",
    "M246,690 Q240,724 258,744", "M342,686 Q352,724 334,746",
    "M258,744 L256,790", "M334,746 L338,792",
    "M340,790 L436,770 Q452,767 455,782 L482,918 Q485,934 469,937 L377,946",
    "M340,790 Q324,793 327,809 L352,938",
    "M347,816 L441,797",
    "M472,850 Q500,856 503,882 Q506,914 482,934",
    "M477,872 L499,874", "M481,895 L501,898",
    "M354,904 Q330,896 326,915 Q325,934 342,940",
    "M503,882 Q524,914 534,946",
]
M_BROKEN = [   # the heart on his phone, broken in two (malamente)
    "M392,842 C382,816 346,826 352,856 C356,876 376,890 390,904 L382,884 L395,870 L386,856 L392,842",
    "M410,840 C422,814 456,824 450,854 C446,874 426,888 408,902 L401,884 L414,870 L404,856 L410,840",
]
M_HEART = [    # the same heart, whole (precioso, misterioso)
    "M401,848 C392,818 348,824 352,856 C356,880 382,894 401,910 C420,894 446,880 450,856 C454,824 410,818 401,848",
]
# misterioso: eyes open on you, one brow up, a closed half smile
M_MYSTERY = [
    "M180,430 Q210,414 244,422",
    "M296,416 Q332,394 368,408",
    "M186,466 Q214,446 244,464", "M186,468 Q214,486 244,468",
    "M298,470 Q330,450 364,470", "M298,472 Q330,490 364,472",
    "M215,467 m-6,0 a6,6 0 1,0 12,0 a6,6 0 1,0 -12,0",
    "M331,471 m-6,0 a6,6 0 1,0 12,0 a6,6 0 1,0 -12,0",
    "M270,494 Q260,532 282,536",
    "M242,570 Q284,586 322,568",
]
# precioso: happy closed eyes, a real smile, blush
M_PRECIOSO = [
    "M180,426 Q212,408 244,420",
    "M296,420 Q332,404 368,416",
    "M184,472 Q214,446 244,470",
    "M298,476 Q330,450 364,474",
    "M270,494 Q260,532 282,536",
    "M228,562 Q282,612 336,562",
    "M176,522 L189,515", "M190,530 L203,523",
    "M352,526 L365,519", "M366,534 L379,527",
]
# malamente: sunglasses on, one brow raised over them, the smirk, and a chain round the neck
M_FACE = [
    "M176,424 Q200,394 246,410",                 # left brow raised above the shades
    "M296,430 Q332,422 370,436",                 # right brow flat
    # the shades: two big dark lenses (hatched), the bridge, the arms back to the hair and the ear
    "M164,442 Q213,430 260,442 Q264,490 236,510 Q206,522 182,506 Q162,488 164,442",
    "M168,454 L258,454",
    "M169,466 L259,466",
    "M172,478 L256,478",
    "M178,490 L250,490",
    "M190,502 L236,502",
    "M284,446 Q333,434 380,446 Q384,494 356,514 Q326,526 302,510 Q282,492 284,446",
    "M288,458 L378,458",
    "M289,470 L379,470",
    "M292,482 L376,482",
    "M298,494 L370,494",
    "M310,506 L356,506",
    "M260,450 Q272,440 284,454",
    "M164,448 L148,442", "M380,456 L428,450",
    "M270,516 Q260,540 282,544",                 # nose
    "M232,580 Q282,592 328,562",                 # smirk
    "M328,562 L339,551",
]


def _chain():
    """A chain round the neck: links along a curve under the collar, a round pendant at the bottom."""
    (x0, y0), (cx, cy), (x1, y1) = (224, 712), (292, 842), (362, 708)
    out = []
    n = 11
    for i in range(n + 1):
        t = i / n
        x = (1 - t) ** 2 * x0 + 2 * (1 - t) * t * cx + t * t * x1
        y = (1 - t) ** 2 * y0 + 2 * (1 - t) * t * cy + t * t * y1
        out.append(f"M{f(x - 9)},{f(y)} a9,6 0 1,0 18,0 a9,6 0 1,0 -18,0")
    out.append("M293,782 L293,792")
    out.append("M293,792 m-22,22 a22,22 0 1,0 44,0 a22,22 0 1,0 -44,0")
    out.append("M293,814 m-10,0 a10,10 0 1,0 20,0 a10,10 0 1,0 -20,0")
    return out


M_CHAIN = _chain()


def malamente_fill():
    """Silhouette: the lines drawn fat, holes filled, outer contour."""
    import subprocess
    import tempfile
    import cv2
    import numpy as np
    paths = "".join(f'<path d="{d}"/>' for d in M_HAIR + M_HEAD + M_BODY)
    with tempfile.TemporaryDirectory() as tmp:
        Path(tmp, "m.svg").write_text(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H}" width="{W}" height="{H}">'
                                      f'<rect width="100%" height="100%" fill="#000"/><g fill="none" stroke="#fff" stroke-width="40" '
                                      f'stroke-linecap="round" stroke-linejoin="round">{paths}</g></svg>')
        subprocess.run(["magick", f"{tmp}/m.svg", f"{tmp}/m.png"], check=True)
        m = cv2.imread(f"{tmp}/m.png", cv2.IMREAD_GRAYSCALE)
    m = (m > 127).astype(np.uint8) * 255
    m = cv2.morphologyEx(m, cv2.MORPH_CLOSE, np.ones((31, 31), np.uint8))
    cs, _ = cv2.findContours(m, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
    c = cv2.approxPolyDP(max(cs, key=cv2.contourArea), 2, True)[:, 0, :]
    return "M" + "L".join(f"{x:.0f},{y:.0f}" for x, y in c) + "Z"


g = lambda ds: "".join(f'<path pathLength="1" d="{d}"/>' for d in ds)
STYLE = 'fill="none" stroke="currentColor" stroke-linecap="round" stroke-linejoin="round"'
svg = f"""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H}">
<!-- Malmostosa mascot, traced from the embroidered patch on the owner's own garment (tools/vectorize_mascot.py), faces redrawn by hand. -->
<symbol id="m-fill" viewBox="0 0 {W} {H}"><path fill="currentColor" d="{trace['silhouette']}"/></symbol>
<symbol id="m-body" viewBox="0 0 {W} {H}"><g {STYLE}>{g(body)}</g></symbol>
<symbol id="m-grumpy" viewBox="0 0 {W} {H}"><g {STYLE}>{g(GRUMPY)}</g></symbol>
<symbol id="m-smile" viewBox="0 0 {W} {H}"><g {STYLE}>{g(SMILE)}</g></symbol>
<symbol id="m-preciosa-fill" viewBox="0 0 {W} {H}"><path fill="currentColor" d="{preciosa_fill()}"/></symbol>
<symbol id="m-preciosa-body" viewBox="0 0 {W} {H}"><g {STYLE}>{g(HEAD_BODY + PRECIOSA_POSE)}</g></symbol>
<symbol id="m-preciosa" viewBox="0 0 {W} {H}"><g {STYLE}>{g(PRECIOSA_FACE)}</g></symbol>
<symbol id="m-malamente-fill" viewBox="0 0 {W} {H}"><path fill="currentColor" d="{malamente_fill()}"/></symbol>
<symbol id="m-malamente-body" viewBox="0 0 {W} {H}"><g {STYLE}>{g(M_HAIR + M_HEAD + M_BODY)}</g></symbol>
<symbol id="m-malamente" viewBox="0 0 {W} {H}"><g {STYLE}>{g(M_FACE + M_CHAIN + M_BROKEN)}</g></symbol>
<symbol id="m-boy-mystery" viewBox="0 0 {W} {H}"><g {STYLE}>{g(M_MYSTERY + M_HEART)}</g></symbol>
<symbol id="m-boy-precioso" viewBox="0 0 {W} {H}"><g {STYLE}>{g(M_PRECIOSO + M_HEART)}</g></symbol>
<use href="#m-body"/><use href="#m-grumpy"/>
</svg>
"""
out = Path(__file__).resolve().parent.parent / "web/assets/mascotte.svg"
out.write_text(svg)
print(out, len(body), "body paths")
