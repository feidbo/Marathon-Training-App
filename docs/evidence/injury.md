# Injury mode: stopping running, cross-training, and the way back

**Question (Dec 14 2026):** the left foot hurts when running, near the front of the arch. What should training do
until it's sorted, and how should running come back?

**What this log is not:** a diagnosis. Foot pain in that area could be a bone stress injury (metatarsal or
navicular), the plantar fascia, a tendon, or something else. Only an examination can tell. The sources below are
about bone stress injuries (BSIs) because those are the injuries where running on through pain does the most harm
and where return-to-run guidance is most developed. A clinician's timeline always overrides the app.

**How searched:** Europe PMC REST API and PubMed (eutils) for return-to-run guidance after bone stress injuries in
runners. Full text read where open access (PMC); otherwise abstract only, as marked. Accessed Dec 14 2026. The
full text of Warden 2021 is not open access and its publisher site refused the request, so only its abstract was
used.

## Sources

### Warden SJ, Edwards WB, Willy RW. Optimal load for managing low-risk tibial and metatarsal bone stress injuries in runners: the science behind the clinical reasoning. *J Orthop Sports Phys Ther* 2021;51(7):322–330. doi:10.2519/jospt.2021.9982. PMID 33962529. — ABS
Clinical commentary, specific to **low-risk** tibial and metatarsal (shaft) BSIs. From the abstract:
- "At all stages, the optimal load does not produce symptoms during, after, or the day following loading."
- "A period of initial load reduction, via partial or non-weight bearing, is typically needed to alleviate
  presenting symptoms."
- "Analgesics or nonsteroidal anti-inflammatory drugs may be used in the short term (sooner than 7 days), but
  only for resting pain and night pain."
- "Athletes can maintain cardiopulmonary fitness via cross-training, while simultaneously addressing
  musculoskeletal fitness."
- "A return-to-run program can be initiated once an athlete is pain free during daily activities for 5
  consecutive days. Progress is directed by symptom provocation and initially focuses on increasing running
  volume before speed."
- Limits: expert reasoning, "requires further scientific validation"; low-risk sites only.

### Warden SJ, Davis IS, Fredericson M. Management and prevention of bone stress injuries in long-distance runners. *J Orthop Sports Phys Ther* 2014;44(10):749–765. doi:10.2519/jospt.2014.5334. PMID 25103133. — ABS
Clinical commentary (level 5). BSI means "localized bone pain and tenderness"; it runs on a continuum from a
stress reaction to a stress fracture to a complete fracture; "most BSIs readily heal following a period of
modified loading and a progressive return to running activities"; recurrence is common, so causes (training
design, impact forces, local muscle strength such as "the foot intrinsics for BSIs of the metatarsals") should be
addressed.

### Kahanov L, Eberman LE, Games KE, Wasik M. Diagnosis, treatment, and rehabilitation of stress fractures in the lower extremity in runners. *Open Access J Sports Med* 2015;6:87. doi:10.2147/OAJSM.S39512. PMID 25848327 (PMC4384749). — FT
Narrative review.
- Phase one: "weight-bearing as tolerated and ambulation modification if needed, yet running should be avoided",
  with "minimal-impact activities to maintain cardiovascular fitness … such as cycling, pool running, antigravity
  treadmill running, cycling, and swimming."
- "Once the athlete is pain-free for 10 to 14 days, with resolution of focal point tenderness, phase two should
  begin." Elsewhere: phase two "should begin 2 weeks after the athlete is pain free with ambulation and
  cross-training." "Runners should gradually increase to preinjury level over 3 to 6 weeks under medical
  supervision dictated by pain reccurrence."
- Return-to-weight-bearing table: tension (high-risk) stress fractures typically include the 5th metatarsal and
  the tarsal navicular, with risk of non-union; navicular stress fractures give "diffuse midfoot pain that
  radiates to the medial arch". Metatarsal stress fractures present with pain on weight-bearing, focal swelling and
  point tenderness.

### George ERM, Sheerin KR, Reid D. Criteria and guidelines for returning to running following a tibial bone stress injury: a scoping review. *Sports Med* 2024;54(9):2247–2265. doi:10.1007/s40279-024-02051-y. PMID 39141251 (PMC11393297). — FT
Scoping review of return-to-run guidance; **tibial** BSIs, used here as the closest reviewed evidence for the
walk-run process (none was found specific to the foot). Most recommendations are expert opinion (level IV).
- Criteria: "There is consensus from all studies that the athlete should be pain-free with walking." Pain-free
  periods before running ranged from days to weeks across studies. "Forty percent of reviewed studies stated that
  bony tenderness should have resolved before introducing running-related loads"; resolution of bony tenderness is
  "an important criterion following a high-risk tibial BSI".
- Walking: "Walking between 1 mile and 45 min has been suggested by a number of studies".
- Walk-run: "Typically, this is achieved via a walk-run progression on alternate days, gradually substituting
  walking with increasing time increments of running at a slower pace." "Starting with 30- to 60-s increments, and
  progressing by 1–2 min, or equivalent distance was suggested by half of the studies." "Beginning with two 30- to
  60-s running increments, interspersed with walking, has been recommended". The bone science supports "short-
  duration running periods initially, such as 30–60 s, with adequate recovery, such as 60 s". "It is important to
  repeat each level of the walk-run program several times". Several studies kept alternate days for 2 to 4
  weeks.
- Pain: "If pain is present, then athletes should rest until symptoms have resolved, then resume at a lower
  level." Distance should be progressed before speed; the six-phase programme it cites builds distance "to 50% of
  pre-injury level, before increases in speed are introduced".
- The "10% rule" for return has no empirical validation (the review's own conclusion).

## What the app does with this (docs/decisions.md, Dec 14 2026 amendment)

| App rule | Rests on | Strength |
|---|---|---|
| Running stops at once; run days become cross-training of about the same time (cycling, pool running or swimming) | Kahanov 2015 phase one; Warden 2021 cross-training | Expert opinion |
| Everything only if it's pain-free during, after and the next day | Warden 2021 | Expert opinion |
| Strength stays, minus standing calf raises and hops (the most forefoot-loading moves); any lift that hurts is skipped | Warden 2021 symptom rule; which moves to drop is the app's call | App default |
| Daily check-in: pain walking around (0–10) and a tender spot on the bone (yes/no) | Warden 2021 (daily activities); Kahanov 2015 and George 2024 (point tenderness) | Expert opinion |
| Ladder unlocks after **5 pain-free days in a row** with no tender spot | Warden 2021 (low-risk BSIs). Kahanov 2015 says 10–14 days; George 2024 found a wide range. 5 days is the lower, most recent figure, so a reported tender spot also requires a doctor's or PT's OK | Expert opinion; site-dependent |
| Ladder: 30-min brisk walk, then 2 × 1 min run with 1-min walks, runs growing 1–2 min a step to 30 min non-stop; each level twice; alternate days; slow, flat | George 2024 (pattern and ranges). The exact steps are the app's choice inside those ranges; the whole ladder takes about 5 weeks, inside Kahanov's 3–6 | Expert opinion; numbers are app defaults |
| Pain during, after or the next day → no running until a check-in is pain-free, then one level down | George 2024; Warden 2021 | Expert opinion |
| Back on the plan: the long-run rule (no run >10% longer than the longest in 30 days, Frandsen 2025) rebuilds distance from the walk-runs; hills, tempo and marathon-pace runs stay easy until the longest run is back to its pre-injury value | Warden 2021 and George 2024 (volume before speed) | Expert opinion |
| Honest race note: how long the long runs can get before the taper, and a warning if the Mar 7 half is a big jump | The plan's own rules | — |

**Not found:** a trial of any return-to-run programme for foot bone stress injuries; validated criteria for the
foot specifically; evidence on which strength exercises are safe with a foot BSI.
