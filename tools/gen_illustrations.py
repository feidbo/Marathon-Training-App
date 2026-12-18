#!/usr/bin/env python3
"""Generate the animated exercise illustrations (app/.../ui/IllustrationData.kt).

Each exercise is a side-view stick figure on a machine, with a start pose and an end pose.
The app animates between them. Joints come from simple 2-link inverse kinematics so the
limbs keep their length while moving.

    python3 tools/gen_illustrations.py            # writes the Kotlin file
    python3 tools/gen_illustrations.py --preview  # also writes PNG previews to build/illustrations/
"""
import math
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "app/src/main/java/com/feidbo/marathon/ui/IllustrationData.kt"

TORSO, NECK, HEAD_R = 27.0, 4.0, 6.0
UPPER_ARM, FOREARM = 14.0, 13.0
THIGH, SHIN, FOOT = 21.0, 20.0, 7.0


def pt(x, y):
    return (round(x, 2), round(y, 2))


def polar(origin, length, deg):
    """Screen coordinates: 0° points right, 90° points up."""
    r = math.radians(deg)
    return pt(origin[0] + length * math.cos(r), origin[1] - length * math.sin(r))


def ik(root, target, l1, l2, bend):
    """Middle joint of a 2-link chain from root to target. bend=+1 bends counter-clockwise."""
    dx, dy = target[0] - root[0], target[1] - root[1]
    d = math.hypot(dx, dy)
    d = min(d, l1 + l2 - 1e-6)
    a = (l1 * l1 + d * d - l2 * l2) / (2 * l1 * d)
    a = max(-1.0, min(1.0, a))
    base = math.atan2(dy, dx)
    ang = base - bend * math.acos(a)
    mid = pt(root[0] + l1 * math.cos(ang), root[1] + l1 * math.sin(ang))
    # Re-place the end so the second link keeps its exact length.
    end_ang = math.atan2(target[1] - mid[1], target[0] - mid[0])
    end = pt(mid[0] + l2 * math.cos(end_ang), mid[1] + l2 * math.sin(end_ang))
    return mid, end


def figure(hip, torso_deg, hand, elbow_bend, ankle, knee_bend, foot_deg,
           far_hand=None, far_ankle=None, far_foot_deg=None, far_offset=(2.5, -1.5), far_knee_bend=None):
    """Returns (head, chains) where each chain is (points, far)."""
    shoulder = polar(hip, TORSO, torso_deg)
    head = polar(hip, TORSO + NECK + HEAD_R, torso_deg)
    elbow, hand_p = ik(shoulder, hand, UPPER_ARM, FOREARM, elbow_bend)
    knee, ankle_p = ik(hip, ankle, THIGH, SHIN, knee_bend)
    toe = polar(ankle_p, FOOT, foot_deg)
    chains = []
    ox, oy = far_offset
    if far_hand is not None or far_ankle is not None:
        fhip = pt(hip[0] + ox, hip[1] + oy)
        fsh = pt(shoulder[0] + ox, shoulder[1] + oy)
        if far_ankle is not None:
            fk, fa = ik(fhip, far_ankle, THIGH, SHIN, knee_bend if far_knee_bend is None else far_knee_bend)
            chains.append(([fhip, fk, fa, polar(fa, FOOT, far_foot_deg if far_foot_deg is not None else foot_deg)], True))
        if far_hand is not None:
            fe, fh = ik(fsh, far_hand, UPPER_ARM, FOREARM, elbow_bend)
            chains.append(([fsh, fe, fh], True))
    chains.append(([hip, knee, ankle_p, toe], False))
    chains.append(([hip, shoulder], False))
    chains.append(([shoulder, elbow, hand_p], False))
    return head, chains


# Shapes: (kind, start_coords, end_coords, width, style). kind: line (x1,y1,x2,y2), rect (x,y,w,h), circle (x,y,r)
def line(a, b, w=3.0, style="FRAME", a2=None, b2=None):
    return ("LINE", (*a, *b), (*(a2 or a), *(b2 or b)), w, style)


def rect(x, y, w, h, style="PAD", moved=None):
    return ("RECT", (x, y, w, h), moved or (x, y, w, h), 0.0, style)


def circle(x, y, r, style="WEIGHT", moved=None):
    return ("CIRCLE", (x, y, r), moved or (x, y, r), 0.0, style)


FLOOR = line((4, 92), (96, 92), 2.0, "FLOOR")


def leg_press():
    hip = (36, 74)
    t = 128
    sled = 34  # sled direction (deg)
    def ankle_at(dist):
        return polar(hip, dist, sled)
    bent, straight = ankle_at(31), ankle_at(39.5)
    s_head, s_chains = figure(hip, t, (44, 76), -1, bent, 1, sled + 90, far_hand=(46, 75), far_ankle=bent)
    e_head, e_chains = figure(hip, t, (44, 76), -1, straight, 1, sled + 90, far_hand=(46, 75), far_ankle=straight)
    def platform(c):
        a, b = polar(c, 9, sled + 90), polar(c, 7, sled - 90)
        return a, b
    pa, pb = platform(polar(hip, 33, sled))
    qa, qb = platform(polar(hip, 41.5, sled))
    props = [
        FLOOR,
        line((30, 92), (36, 80), 3), line((56, 92), (50, 80), 3),             # seat legs
        line((25, 82), (54, 80), 5, "PAD"),                                   # seat
        line((31, 82), polar((31, 82), 34, t), 6, "PAD"),                     # back rest
        line(polar(hip, 20, sled), polar(hip, 58, sled), 2.5, "RAIL"),        # sled rail
        line((86, 92), polar(hip, 58, sled), 3),
        line(pa, pb, 4, "WEIGHT", qa, qb),                                    # foot platform
        rect(78, 30, 10, 14, "WEIGHT", (82, 22, 10, 14)),                     # weight stack moves with the sled
    ]
    return props, (s_head, s_chains), (e_head, e_chains)


def calf_raise():
    hip = (36, 74)
    t, sled = 128, 34
    ankle_lo = polar(hip, 40.0, sled)
    ankle_hi = polar(hip, 40.5, sled)
    # Single-leg: the working leg is straight on the platform edge; the other foot rests off to the side.
    tucked = (55, 70)
    s = figure(hip, t, (44, 76), -1, ankle_lo, 1, sled + 70, far_hand=(46, 75), far_ankle=tucked, far_foot_deg=-10)
    e = figure(hip, t, (44, 76), -1, ankle_hi, 1, sled + 130, far_hand=(46, 75), far_ankle=tucked, far_foot_deg=-10)
    # Platform edge under the balls of the feet.
    def plat(foot_deg, ankle):
        ball = polar(ankle, FOOT * 0.8, foot_deg)
        c = polar(ball, 1.5, sled)
        return polar(c, 3, sled - 90), polar(c, 12, sled + 90)
    pa, pb = plat(sled + 70, ankle_lo)
    qa, qb = plat(sled + 130, ankle_hi)
    props = [
        FLOOR,
        line((30, 92), (36, 80), 3), line((56, 92), (50, 80), 3),
        line((25, 82), (54, 80), 5, "PAD"),
        line((31, 82), polar((31, 82), 34, t), 6, "PAD"),
        line(polar(hip, 20, sled), polar(hip, 58, sled), 2.5, "RAIL"),
        line((86, 92), polar(hip, 58, sled), 3),
        line(pa, pb, 4, "WEIGHT", qa, qb),
    ]
    return props, s, e


def pull_up():
    # Kneeling on the assist pad, facing right. Bar overhead.
    bar_y = 10
    hand = (60, bar_y + 2)
    s_hip = (50, 62)
    e_hip = (50, 44)
    s = figure(s_hip, 92, hand, 1, (31, 85), 1, 180, far_hand=(62, bar_y + 2), far_ankle=(32, 84))
    e = figure(e_hip, 96, hand, 1, (31, 67), 1, 180, far_hand=(62, bar_y + 2), far_ankle=(32, 66))
    props = [
        FLOOR,
        line((72, 92), (72, 6), 4), line((72, 6), (52, 6), 4),                 # upright and top beam
        line((54, bar_y), (70, bar_y), 3, "PAD"),                              # handles
        line((72, 82), (56, 82), 3, "FRAME", (72, 64), (56, 64)),             # pad arm
        line((28, 88), (56, 88), 6, "PAD", (28, 70), (56, 70)),               # knee pad moves up
        rect(76, 60, 12, 16, "WEIGHT", (76, 42, 12, 16)),                       # counterweight
        line((82, 6), (82, 60), 1.5, "RAIL", (82, 6), (82, 42)),
        line((72, 6), (82, 6), 1.5, "RAIL"),
    ]
    return props, s, e


def hip_thrust():
    # Upper back on a bench at left, feet on the floor at right, facing up.
    s_hip = (44, 82)
    e_hip = (46, 66)
    ankle = (72, 88)
    s = figure(s_hip, 160, (47, 82), 1, ankle, 1, 0, far_hand=(49, 81), far_ankle=(73, 87))
    e = figure(e_hip, 178, (49, 66), 1, ankle, 1, 0, far_hand=(51, 65), far_ankle=(73, 87))
    props = [
        FLOOR,
        rect(6, 72, 18, 6, "PAD"),                                             # bench top
        line((10, 78), (10, 92), 3), line((20, 78), (20, 92), 3),
        circle(47, 79, 4.5, "WEIGHT", (49, 63, 4.5)),                           # bar / belt across hips
        line((40, 79), (54, 79), 2.5, "FRAME", (42, 63), (56, 63)),
    ]
    return props, s, e


def hip_abduction():
    # Front view, seated: knees push apart against pads.
    head_c = (50, 18)
    shoulder_y, hip_y = 31, 58
    knee_y = 66
    def pose(spread):
        lh, rh = (45, hip_y), (55, hip_y)
        lk, rk = (45 - spread, knee_y), (55 + spread, knee_y)
        la, ra = (lk[0] + spread * 0.25, 88), (rk[0] - spread * 0.25, 88)
        chains = [
            ([(50, shoulder_y), (50, hip_y)], False),
            ([lh, rh], False),
            ([(42, shoulder_y + 1), (58, shoulder_y + 1)], False),
            ([(42, shoulder_y + 1), (36, 44), (36, 56)], False),
            ([(58, shoulder_y + 1), (64, 44), (64, 56)], False),
            ([lh, lk, la, (la[0] - 5, 89)], False),
            ([rh, rk, ra, (ra[0] + 5, 89)], False),
        ]
        return head_c, chains
    s, e = pose(3), pose(13)
    props = [
        FLOOR,
        rect(30, 56, 40, 6, "PAD"),                                            # seat
        rect(34, 22, 32, 34, "BACKREST"),                                      # backrest behind
        line((50, 62), (50, 92), 3),
        rect(36, 62, 4, 12, "WEIGHT", (26, 62, 4, 12)),                         # knee pads
        rect(60, 62, 4, 12, "WEIGHT", (70, 62, 4, 12)),
        line((34, 56), (34, 60), 3), line((66, 56), (66, 60), 3),              # handles
    ]
    return props, s, e


def leg_curl():
    # Seated, facing right. Legs go from straight out in front to curled under the seat.
    hip = (38, 66)
    s = figure(hip, 100, (34, 68), -1, polar(hip, 40.5, -5), 1, 85, far_hand=(36, 67), far_ankle=polar(hip, 40.5, -5))
    e = figure(hip, 100, (34, 68), -1, polar((hip[0] + THIGH * 0.97, hip[1] + 4), SHIN, -115), 1, 0,
               far_hand=(36, 67), far_ankle=polar((hip[0] + THIGH * 0.97, hip[1] + 4), SHIN, -115))
    s_ankle = s[1][2][0][2]
    e_ankle = e[1][2][0][2]
    props = [
        FLOOR,
        line((26, 70), (58, 70), 6, "PAD"),                                    # seat
        line((28, 70), (24, 34), 6, "PAD"),                                    # backrest
        line((40, 70), (40, 92), 3), line((24, 92), (28, 70), 3),
        line((44, 60), (58, 60), 4, "PAD"),                                    # thigh pad
        circle(59, 68, 2.5, "FRAME"),                                          # pivot at the knee
        line((59, 68), (s_ankle[0] + 1, s_ankle[1] + 3), 2.5, "FRAME", (59, 68), (e_ankle[0] + 3, e_ankle[1] + 1)),
        circle(s_ankle[0] + 1, s_ankle[1] + 3, 3.5, "WEIGHT", (e_ankle[0] + 3, e_ankle[1] + 1, 3.5)),  # heel pad
    ]
    return props, s, e


def quad_stretch():
    # Kneeling lunge facing right: left knee down, right foot forward. Hand draws the back heel to the glute.
    hip_s, hip_e = (44, 60), (45, 61)
    front_ankle = (68, 88)
    def pose(hip, back_ankle, foot_deg, hand, torso):
        shoulder = polar(hip, TORSO, torso)
        head = polar(hip, TORSO + NECK + HEAD_R, torso)
        # Front leg: knee up.
        fk, fa = ik(hip, front_ankle, THIGH, SHIN, 1)
        # Back leg: knee on the floor behind the hip, shin rising to the hand.
        back_knee = (hip[0] - 6, 88)
        ba = polar(back_knee, SHIN, back_ankle)
        toe = polar(ba, FOOT, foot_deg)
        knee_top = polar(fk, 2.5, 90)
        reach = knee_top if hand == "knee" else polar(ba, 1.5, back_ankle + 90)
        el, hd = ik(shoulder, reach, UPPER_ARM, FOREARM, 1 if hand == "knee" else -1)
        fe, fh = ik(shoulder, knee_top, UPPER_ARM, FOREARM, 1)
        chains = [
            ([hip, back_knee, ba, toe], True),
            ([shoulder, fe, fh], True),
            ([hip, fk, fa, polar(fa, FOOT, 0)], False),
            ([hip, shoulder], False),
            ([shoulder, el, hd], False),
        ]
        return head, chains
    s = pose(hip_s, 165, 175, "knee", 88)
    e = pose(hip_e, 105, 120, "ankle", 96)
    props = [FLOOR, rect(30, 88, 22, 4, "PAD")]
    return props, s, e


# ---- Dumbbell / bodyweight routine ---------------------------------------------------------------

def dumbbell(c, moved=None):
    """A dumbbell seen end-on: a weight disc at the hand."""
    return circle(c[0], c[1] + 2, 3.2, "WEIGHT", (moved[0], moved[1] + 2, 3.2) if moved else None)


def split_squat():
    # Facing right. Back foot laces-down on a bench behind; front foot flat. Dumbbells hang at the sides.
    front_ankle = (66, 88)
    back_ankle = (24, 67)
    def pose(hip):
        hand = (hip[0] + 2, hip[1] + 4)
        head, chains = figure(hip, 90, hand, -1, front_ankle, 1, 0,
                              far_hand=(hip[0] + 4, hip[1] + 3), far_ankle=back_ankle, far_foot_deg=175,
                              far_offset=(-1.5, -1.0))
        return head, chains, hand
    sh, sc, s_hand = pose((49, 50))
    eh, ec, e_hand = pose((45, 62))
    props = [
        FLOOR,
        rect(6, 70, 22, 5, "PAD"),
        line((10, 75), (10, 92), 3), line((24, 75), (24, 92), 3),
        dumbbell(s_hand, e_hand),
    ]
    return props, (sh, sc), (eh, ec)


def _calf_raise(bent):
    # Facing right, one foot on a step edge (heel hanging off), hand on a wall, dumbbell in the other hand.
    toe = (60, 87)
    wall_hand = (80, 34)
    def pose(foot_deg):
        r = math.radians(foot_deg)
        ankle = pt(toe[0] - FOOT * math.cos(r), toe[1] + FOOT * math.sin(r))
        hip = pt(ankle[0] - 5, ankle[1] - 35.5) if bent else pt(ankle[0], ankle[1] - (THIGH + SHIN - 0.3))
        head, chains = figure(hip, 92, wall_hand, 1, ankle, 1, foot_deg,
                              far_hand=(hip[0] + 1, hip[1] + 3), far_ankle=(hip[0] - 14, hip[1] + 30), far_foot_deg=-60,
                              far_knee_bend=-1)
        return head, chains, (hip[0] + 3.5, hip[1] + 1.5)
    sh, sc, s_dumb = pose(22)
    eh, ec, e_dumb = pose(-22)
    props = [
        FLOOR,
        rect(55, 88, 30, 4, "PAD"),                                            # step
        line((84, 8), (84, 92), 3),                                            # wall
        dumbbell(s_dumb, e_dumb),
    ]
    return props, (sh, sc), (eh, ec)


def calf_raise_straight():
    return _calf_raise(False)


def calf_raise_bent():
    return _calf_raise(True)


def calf_isometric():
    # Hold: one foot on the floor, heel partway up, hand on the wall. The pose barely moves.
    toe = (58, 90)
    def pose(foot_deg):
        r = math.radians(foot_deg)
        ankle = pt(toe[0] - FOOT * math.cos(r), toe[1] + FOOT * math.sin(r))
        hip = pt(ankle[0], ankle[1] - (THIGH + SHIN - 0.3))
        return figure(hip, 92, (80, 38), 1, ankle, 1, foot_deg,
                      far_hand=(hip[0] + 2, hip[1] + 6), far_ankle=(hip[0] - 14, hip[1] + 30), far_foot_deg=-60,
                      far_knee_bend=-1)
    s = pose(-24)
    e = pose(-26)
    props = [FLOOR, line((84, 8), (84, 92), 3)]
    return props, s, e


def hip_thrust_db():
    props, s, e = hip_thrust()
    # Same movement with a dumbbell held across the hips instead of a machine belt.
    props = [p for p in props if not (p[0] == "LINE" and p[4] == "FRAME" and p[1][1] == 79)]
    props = [circle(47, 78, 4.5, "WEIGHT", (49, 62, 4.5)) if p[0] == "CIRCLE" else p for p in props]
    return props, s, e


def side_abduction():
    # Lying on the left side, seen from the front: the top leg lifts to about 40 degrees.
    hip = (54, 80)
    torso = 184
    def pose(leg_deg):
        ankle = polar(hip, THIGH + SHIN - 0.3, leg_deg)
        arm_end = polar(polar(hip, TORSO, torso), UPPER_ARM + FOREARM - 0.1, 2)   # top arm rests along the body
        return figure(hip, torso, arm_end, 1, ankle, 1, leg_deg - 70,
                      far_ankle=polar((hip[0], hip[1] + 4), THIGH + SHIN - 0.3, -3), far_foot_deg=-70,
                      far_offset=(0, 4))
    s = pose(2)
    e = pose(38)
    props = [FLOOR, rect(6, 88, 90, 4, "PAD")]
    return props, s, e


def single_leg_rdl():
    # Facing right: hinge on one leg; the free leg reaches back as the chest lowers. Dumbbell in hand.
    ankle = (52, 88)
    def pose(hip, torso, free_ankle, free_foot):
        shoulder = polar(hip, TORSO, torso)
        hand = (shoulder[0] + 1, shoulder[1] + UPPER_ARM + FOREARM - 1.5)
        head, chains = figure(hip, torso, hand, 1, ankle, 1, 0,
                              far_ankle=free_ankle, far_foot_deg=free_foot, far_knee_bend=-1)
        return head, chains, hand
    sh, sc, s_hand = pose((51, 48), 90, (48, 82), -70)
    eh, ec, e_hand = pose((46, 52), 14, polar((46, 52), THIGH + SHIN - 0.5, 188), 100)
    props = [FLOOR, dumbbell(s_hand, e_hand)]
    return props, (sh, sc), (eh, ec)


def sliding_leg_curl():
    # On the back, hips up, heels on a towel: slide the heels out, then curl them back in.
    def pose(hip, heel):
        return figure(hip, 188, (38, 89), 1, heel, 1, 95,
                      far_hand=(40, 89), far_ankle=(heel[0] + 1, heel[1]))
    s = pose((52, 76), (91, 86))
    e = pose((54, 70), (70, 86))
    props = [FLOOR, rect(86, 88, 10, 4, "PAD", (65, 88, 10, 4))]
    return props, s, e


def pogo_hops():
    # Facing right, quick hops off the balls of the feet.
    def pose(lift):
        hip = (50, 50 - lift)
        ankle = (50, 86 - lift)
        return figure(hip, 92, (54, 60 - lift), -1, ankle, 1, -40,
                      far_hand=(56, 59 - lift), far_ankle=(48, 86 - lift))
    s = pose(0)
    e = pose(7)
    return [FLOOR], s, e


def _calf_stretch(bent):
    # Facing a wall at the right: hands on the wall, front foot forward, back heel down.
    front_ankle = (66, 88)
    back_ankle = (38, 88) if bent else (28, 88)
    def pose(hip):
        return figure(hip, 70, (82, 36), 1, back_ankle, 1, 0,
                      far_hand=(82, 40), far_ankle=front_ankle, far_foot_deg=0, far_knee_bend=1)
    if bent:
        s, e = pose((48, 58)), pose((50, 60))
    else:
        s, e = pose((48, 52)), pose((50, 53))
    props = [FLOOR, line((86, 8), (86, 92), 3)]
    return props, s, e


def calf_stretch_straight():
    return _calf_stretch(False)


def calf_stretch_bent():
    return _calf_stretch(True)


# ---- Pulling without a machine, and the abs block ------------------------------------------------

def dumbbell_row():
    # Facing right: left hand and knee on a bench, back flat, right arm rows the dumbbell to the ribs.
    hip = (36, 52)
    torso = 8
    shoulder = polar(hip, TORSO, torso)
    def pose(hand):
        head, chains = figure(hip, torso, hand, -1, (40, 88), -1, 0,
                              far_hand=(54, 66), far_ankle=(12, 65), far_foot_deg=180,
                              far_offset=(0, 0), far_knee_bend=1)
        return head, chains
    s_hand = (shoulder[0] + 1, shoulder[1] + UPPER_ARM + FOREARM - 1)
    e_hand = (shoulder[0] - 4, shoulder[1] + 9)
    s, e = pose(s_hand), pose(e_hand)
    props = [
        FLOOR,
        rect(8, 68, 48, 5, "PAD"),
        line((14, 73), (14, 92), 3), line((50, 73), (50, 92), 3),
        dumbbell(s_hand, e_hand),
    ]
    return props, s, e


def curl_up():
    # On the back, knees bent, feet flat: shoulders curl off the floor.
    hip = (52, 86)
    ankle = (84, 88)
    def pose(torso):
        shoulder = polar(hip, TORSO, torso)
        head_c = polar(hip, TORSO + NECK + HEAD_R, torso)
        hand = (head_c[0] + 2, head_c[1] - 3)
        return figure(hip, torso, hand, -1, ankle, 1, 0, far_ankle=(85, 87))
    s, e = pose(181), pose(155)
    return [FLOOR], s, e


def ab_rollout():
    # Kneeling, hands on a towel: slide out until the body is long, then pull back.
    knee = (34, 88)
    def pose(hip, torso, hand):
        shoulder = polar(hip, TORSO, torso)
        head_c = polar(hip, TORSO + NECK + HEAD_R, torso)
        el, hd = ik(shoulder, hand, UPPER_ARM, FOREARM, 1)
        chains = [
            ([hip, knee, (14, 88), (8, 90)], False),
            ([hip, shoulder], False),
            ([shoulder, el, hd], False),
        ]
        return head_c, chains
    s = pose((36, 67), 15, (63, 86))
    e = pose((46, 72), 5, (94, 86))
    props = [FLOOR, rect(58, 89, 10, 3, "PAD", (89, 89, 10, 3))]
    return props, s, e


def russian_twist():
    # Front view, seated, leaning back a little, knees up; hands clasped swing from one hip to the other.
    hip_y, sh_y = 76, 52
    def pose(side):
        sh_x = 50 + side * 4
        lk, rk = (40, 60), (60, 60)
        la, ra = (38, 86), (62, 86)
        hands = (50 + side * 22, 68)
        lsh, rsh = (sh_x - 8, sh_y), (sh_x + 8, sh_y)
        le, _ = ik(lsh, hands, UPPER_ARM, FOREARM, 1 if side < 0 else -1)
        re_, _ = ik(rsh, hands, UPPER_ARM, FOREARM, 1 if side < 0 else -1)
        chains = [
            ([(50, hip_y), (sh_x, sh_y)], False),
            ([(44, hip_y), (56, hip_y)], False),
            ([lsh, rsh], False),
            ([(44, hip_y), lk, la, (la[0] - 5, 89)], True),
            ([(56, hip_y), rk, ra, (ra[0] + 5, 89)], True),
            ([lsh, hands], False),
            ([rsh, hands], False),
        ]
        return (sh_x + side * 2, sh_y - 11), chains
    return [FLOOR], pose(-1), pose(1)


def calf_raise_seated():
    # Facing right, seated on a bench: knee bent ~90°, ball of the foot on a block, dumbbell resting on the knee.
    hip = (36, 60)
    toe = (62, 84)
    def pose(foot_deg):
        r = math.radians(foot_deg)
        ankle = pt(toe[0] - FOOT * math.cos(r), toe[1] + FOOT * math.sin(r))
        head, chains = figure(hip, 95, (54, 58), -1, ankle, 1, foot_deg,
                              far_hand=(56, 57), far_ankle=(ankle[0] - 3, 88), far_foot_deg=0)
        knee = chains[-3][0][1]
        return (head, chains), knee
    (s, s_knee), (e, e_knee) = pose(25), pose(-20)
    props = [
        FLOOR,
        rect(16, 61, 26, 5, "PAD"), line((20, 66), (20, 92), 3), line((38, 66), (38, 92), 3),
        rect(56, 85, 14, 7, "PAD"),
        circle(s_knee[0], s_knee[1] - 5, 4.5, "WEIGHT", (e_knee[0], e_knee[1] - 5, 4.5)),
    ]
    return props, s, e


def roman_chair_leg_raise():
    # Facing right in a Roman chair: back on the pad, forearms on the arm pads; knees rise to the chest.
    def pose(hip, torso, ankle, foot_deg, far_ankle):
        return figure(hip, torso, (54, 31), -1, ankle, 1, foot_deg,
                      far_hand=(56, 32), far_ankle=far_ankle, far_foot_deg=foot_deg)
    s = pose((40, 47), 90, (40.5, 87), -70, (42.5, 86))
    e = pose((42, 45), 96, (60, 66), -40, (62, 65))
    props = [
        FLOOR,
        line((33, 92), (33, 8), 4),                      # upright
        rect(34, 12, 4, 40, "PAD"),                      # back pad
        line((36, 36), (60, 36), 3.5, "PAD"),            # arm pads
        line((54, 38), (34, 56), 2.5),                   # brace
    ]
    return props, s, e


# A head in profile, facing +x with the crown at +y, about 1 unit tall (for close-ups where a nod must show).
HEAD_PROFILE = [
    (-0.42, 0.00), (-0.40, 0.20), (-0.30, 0.38), (-0.14, 0.49), (0.05, 0.52), (0.22, 0.46),      # skull
    (0.32, 0.33), (0.36, 0.20), (0.34, 0.13),                                                   # forehead, brow
    (0.38, 0.08), (0.44, 0.00), (0.52, -0.07), (0.42, -0.10),                                   # nose
    (0.41, -0.15), (0.43, -0.19), (0.39, -0.22), (0.41, -0.26), (0.37, -0.30),                  # lips
    (0.40, -0.36), (0.36, -0.43), (0.26, -0.47), (0.10, -0.44),                                 # chin, jaw
    (-0.10, -0.30), (-0.26, -0.24), (-0.38, -0.14),                                             # nape
]


def head_outline(center, size, facing, crown):
    """HEAD_PROFILE placed at center, scaled to size, face toward `facing`, top of the head toward `crown`."""
    return [head_point(center, size, facing, crown, x, y) for x, y in HEAD_PROFILE]


def head_point(center, size, facing, crown, x, y):
    """One point given in HEAD_PROFILE coordinates, placed like head_outline."""
    fr, cr = math.radians(facing), math.radians(crown)
    return pt(center[0] + size * (x * math.cos(fr) + y * math.cos(cr)),
              center[1] - size * (x * math.sin(fr) + y * math.sin(cr)))


def rest_on(outline, floor_y):
    """Shift an outline up or down so its lowest point just touches floor_y."""
    dy = floor_y - max(p[1] for p in outline)
    return [pt(x, y + dy) for x, y in outline], dy


def arrow(a, b, w=1.8, head=3.2):
    """A small gold arrow from a to b (motion cue; drawn under the figure)."""
    ang = math.degrees(math.atan2(-(b[1] - a[1]), b[0] - a[0]))
    return [line(a, b, w, "WEIGHT"),
            line(b, polar(b, head, ang + 150), w, "WEIGHT"),
            line(b, polar(b, head, ang - 150), w, "WEIGHT")]


def curved_arrow(center, radius, a0, a1, w=1.8, head=3.2, steps=6):
    """A gold arc around center from angle a0 to a1 (degrees), arrowhead at a1."""
    pts = [polar(center, radius, a0 + (a1 - a0) * i / steps) for i in range(steps + 1)]
    out = [line(pts[i], pts[i + 1], w, "WEIGHT") for i in range(steps)]
    tangent = a1 + (90 if a1 > a0 else -90)
    b = pts[-1]
    out += [line(b, polar(b, head, tangent + 150), w, "WEIGHT"), line(b, polar(b, head, tangent - 150), w, "WEIGHT")]
    return out


def chin_nod():
    # Close-up, lying on the back, knees bent (the thigh rises out of frame), no pillow; the arms lie by the
    # sides, hidden behind the body in this side view. A small "yes" nod: the chin
    # draws toward the throat while the back of the head stays on the floor.
    k = 2.6                                   # close-up scale
    size = 2.1 * HEAD_R * k                   # head height
    floor_y = 80
    axis_y = floor_y - 6 * k + 0.4            # torso line, as in the full-size figures
    center0 = pt(20, floor_y - 0.44 * size)
    shoulder = pt(center0[0] + (NECK + HEAD_R) * k + 2, axis_y)
    hip = pt(shoulder[0] + TORSO * k, axis_y)
    hip = pt(min(hip[0], 90), hip[1])         # the body runs out of the frame; a bent thigh rises at the edge
    knee_out = polar(hip, 22, 58)
    def pose(nod):
        facing = 90 - nod                     # 90 = looking at the ceiling; the nod turns the face toward the chest
        crown = facing + 90
        outline, dy = rest_on(head_outline(center0, size, facing, crown), floor_y - 0.3)
        c = pt(center0[0], center0[1] + dy)
        neck_end = head_point(c, size, facing, crown, -0.05, -0.30)
        chains = [
            ([hip, knee_out], False),
            ([hip, shoulder], False),
            ([shoulder, neck_end], False),
            (outline + [outline[0]], False, True),
        ]
        return c, chains
    props = [line((2, floor_y + 1), (98, floor_y + 1), 2.0, "FLOOR")]
    props += curved_arrow(center0, 0.62 * size + 3, 62, 22)   # chin toward the throat
    return props, pose(0), pose(18), 0.0


def prone_y_raise():
    # Face down, forehead on a folded towel, arms overhead in a Y (thumbs up). Lift the arms and the chest a few
    # inches, chin tucked (eyes on the floor), legs stay down. Inset, top left: the Y seen from above.
    hip = (34, 85.5)
    ankle, toe = (8, 87.5), (3, 90)
    def pose(torso, arm_deg):
        shoulder = polar(hip, TORSO, torso)
        head_c = polar(shoulder, NECK + HEAD_R, torso)
        facing = torso - 90                   # eyes on the floor, head in line with the body
        hand = polar(shoulder, UPPER_ARM + FOREARM - 0.5, arm_deg)
        far_hand = polar(pt(shoulder[0] + 2, shoulder[1] - 1.5), UPPER_ARM + FOREARM - 0.5, arm_deg + 2)
        knee = pt((hip[0] + ankle[0]) / 2 + 0.5, hip[1] + 0.8)
        outline = head_outline(head_c, 2.1 * HEAD_R, facing, torso)
        chains = [
            ([pt(shoulder[0] + 2, shoulder[1] - 1.5), far_hand], True),
            ([hip, knee, ankle, toe], False),
            ([hip, shoulder], False),
            ([shoulder, hand], False),
            (outline + [outline[0]], False, True),
        ]
        return head_c, chains
    s, e = pose(5, -6), pose(14, 22)
    forehead = head_point(s[0], 2.1 * HEAD_R, 5 - 90, 5, 0.34, 0.2)      # brow, where the towel goes
    # Top view of the Y: head, body and two arms angled out overhead.
    # Same direction as the figure (head to the right), lying flat.
    cy, hx = 22, 62
    inset = [
        rect(30, 9, 46, 26, "BACKREST"),                      # the floor seen from above
        circle(hx, cy, 2.8, "RAIL"),
        line((hx - 3, cy), (hx - 17, cy), 2.4, "RAIL"),        # body
        line((hx - 4, cy), (hx + 8, cy - 9), 1.8, "RAIL"),     # arms out in a Y
        line((hx - 4, cy), (hx + 8, cy + 9), 1.8, "RAIL"),
        line((hx - 17, cy), (hx - 28, cy - 3), 1.8, "RAIL"),   # legs
        line((hx - 17, cy), (hx - 28, cy + 3), 1.8, "RAIL"),
    ]
    props = [FLOOR, rect(forehead[0] - 3, forehead[1] + 1.0, 10, 92 - forehead[1] - 1.0, "PAD")] + inset + arrow((94, 79), (94, 63))
    return props, s, e, 0.0


EXERCISES = {
    "leg_press": leg_press,
    "calf_raise": calf_raise,
    "assisted_pull_up": pull_up,
    "hip_thrust": hip_thrust,
    "hip_abduction": hip_abduction,
    "leg_curl": leg_curl,
    "quad_stretch": quad_stretch,
    "split_squat": split_squat,
    "calf_raise_straight": calf_raise_straight,
    "calf_raise_bent": calf_raise_bent,
    "calf_raise_slow": calf_raise_straight,
    "calf_raise_seated": calf_raise_seated,
    "crunch_weighted": curl_up,
    "roman_chair_leg_raise": roman_chair_leg_raise,
    "hip_thrust_db": hip_thrust_db,
    "side_abduction": side_abduction,
    "single_leg_rdl": single_leg_rdl,
    "sliding_leg_curl": sliding_leg_curl,
    "pogo_hops": pogo_hops,
    "calf_stretch_straight": calf_stretch_straight,
    "calf_stretch_bent": calf_stretch_bent,
    "calf_isometric": calf_isometric,
    "dumbbell_row": dumbbell_row,
    "curl_up": curl_up,
    "ab_rollout": ab_rollout,
    "russian_twist": russian_twist,
    "chin_nod": chin_nod,
    "prone_y_raise": prone_y_raise,
}


def unpack(result):
    """An exercise returns (props, start, end) or, for a close-up, (props, start, end, head_radius)."""
    return (*result, HEAD_R) if len(result) == 3 else result


def kt_f(x):
    return f"{x:.2f}f"


def to_kotlin():
    out = [
        "// GENERATED by tools/gen_illustrations.py. Do not edit.",
        "package com.feidbo.marathon.ui",
        "",
        "internal val illustrations: Map<String, Illustration> = mapOf(",
    ]
    for name, fn in EXERCISES.items():
        props, (sh, sc), (eh, ec), head_r = unpack(fn())
        assert len(sc) == len(ec), name
        out.append(f'    "{name}" to Illustration(')
        out.append("        shapes = listOf(")
        for kind, a, b, w, style in props:
            vals = ", ".join(kt_f(v) for v in (*a, *b))
            out.append(f"            Shape(ShapeKind.{kind}, floatArrayOf({vals}), {kt_f(w)}, ShapeStyle.{style}),")
        out.append("        ),")
        out.append(f"        head = floatArrayOf({kt_f(sh[0])}, {kt_f(sh[1])}, {kt_f(eh[0])}, {kt_f(eh[1])}),")
        out.append(f"        headRadius = {kt_f(head_r)},")
        out.append("        chains = listOf(")
        for sch, ech in zip(sc, ec):
            spts, far, filled = (*sch, False)[:3]
            epts = ech[0]
            assert len(spts) == len(epts), name
            vals = ", ".join(kt_f(v) for p in spts for v in p)
            evals = ", ".join(kt_f(v) for p in epts for v in p)
            fill = ", filled = true" if filled else ""
            out.append(f"            Chain(floatArrayOf({vals}), floatArrayOf({evals}), far = {'true' if far else 'false'}{fill}),")
        out.append("        ),")
        out.append("    ),")
    out.append(")")
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(out) + "\n", encoding="utf-8")
    print(f"wrote {OUT.relative_to(ROOT)}", file=sys.stderr)


def preview():
    from PIL import Image, ImageDraw
    outdir = ROOT / "build" / "illustrations"
    outdir.mkdir(parents=True, exist_ok=True)
    S = 4
    colors = {"FLOOR": (180, 180, 180), "FRAME": (90, 100, 110), "RAIL": (150, 160, 170), "PAD": (40, 60, 80),
              "WEIGHT": (230, 160, 40), "BACKREST": (200, 210, 220)}
    sheet = Image.new("RGB", (len(EXERCISES) * 100 * S, 2 * 100 * S), "white")
    for col, (name, fn) in enumerate(EXERCISES.items()):
        props, s, e, head_r = unpack(fn())
        for row, (pose, idx) in enumerate(((s, 1), (e, 2))):
            img = Image.new("RGB", (100 * S, 100 * S), "white")
            d = ImageDraw.Draw(img)
            for kind, a, b, w, style in props:
                c = b if idx == 2 else a
                if kind == "LINE":
                    d.line([c[0] * S, c[1] * S, c[2] * S, c[3] * S], fill=colors[style], width=int(w * S))
                elif kind == "RECT":
                    d.rounded_rectangle([c[0] * S, c[1] * S, (c[0] + c[2]) * S, (c[1] + c[3]) * S], 2 * S, fill=colors[style])
                else:
                    d.ellipse([(c[0] - c[2]) * S, (c[1] - c[2]) * S, (c[0] + c[2]) * S, (c[1] + c[2]) * S], fill=colors[style])
            head, chains = pose
            for ch in chains:
                pts, far, filled = (*ch, False)[:3]
                if filled:
                    d.polygon([(x * S, y * S) for x, y in pts], fill=(14, 107, 77))
                    continue
                d.line([v * S for p in pts for v in p], fill=(140, 200, 170) if far else (14, 107, 77), width=int(4.5 * S), joint="curve")
            d.ellipse([(head[0] - head_r) * S, (head[1] - head_r) * S, (head[0] + head_r) * S, (head[1] + head_r) * S], fill=(14, 107, 77))
            d.text((4, 4), f"{name} {'start' if idx == 1 else 'end'}", fill="black")
            sheet.paste(img, (col * 100 * S, row * 100 * S))
    sheet.save(outdir / "sheet.png")
    print(f"preview: {outdir / 'sheet.png'}", file=sys.stderr)


if __name__ == "__main__":
    to_kotlin()
    if "--preview" in sys.argv:
        preview()
