# Deep-dive review prompt

Paste everything below the line into a new Claude Code session on this repository.

---

Do a deep-dive review of this app (an offline Android marathon-training app for my first marathon, Eugene,
Apr 25 2027) and make it better to use day to day. Read `docs/First_Marathon_Plan_Eugene_2027.md`,
`docs/decisions.md` and `docs/evidence/` first so you know what the app is meant to do and why.

**Rules that always apply**
- Never lose or corrupt my logged data. Any new saved field must be optional so old saves load; add a test in
  `OldDataTest` for anything that touches saving or loading.
- Be accurate; don't guess. Training, injury, strength and nutrition advice must come from peer-reviewed sources
  (Europe PMC / PubMed), not AI summaries or Reddit, and be checked before it's cited. Mark app defaults as defaults.
- Keep my standing choices: no pork, no fish, no snacks, breakfasts or desserts in the recipe deck; recipes only
  from trusted, tested sources; strength order dumbbells → bodyweight → machine, pull-up last; no machines except
  the assisted pull-up and the Roman chair; calf raises without straps or a backpack.
- Don't create a pull request unless I ask. Commit and push to the session branch; CI must stay green.

**How to look**
1. Use the app the way I do. Walk through a real week: open Today in the morning, log an easy run, a strength day
   (including the pull-up/row choice and failure sets), a missed day, a rest-day swap, the injury check-in and the
   walk-run ladder, the recipe swipe → shopping list → cook flow, the Progress tab, Settings, the widget and the
   report export. Use Paparazzi screenshots (add temporary ones if needed) to actually look at each screen in light
   and dark theme, at the largest system font size, and on a small phone width. Look at the exercise illustrations
   animated (start and end poses).
2. For each screen ask: What is the one thing I need here, and is it the first thing I see? How many taps does
   the common action take? Is anything repeated, cluttered, cut off, unclear or jargon? Is there a dead end,
   a missing undo, or a way to lose typed input? Does it work one-handed, mid-run, sweaty, outdoors in sun?
3. Check correctness: dates and time zones (week boundaries, DST, the Sun Apr 25 2027 race day), the schedule
   adjustments (blocked days, injury mode, rebuild, missed workouts), strength progression and failure-set targets,
   ingredient adding on the shopping list, XP/badges, the widget, and notifications. Look for crashes on empty
   or odd data (no logs, a year of logs, deleted recipes, retired exercises).
4. Check accessibility: content descriptions, touch targets of at least 48dp, contrast, TalkBack order, and that
   colour isn't the only signal.
5. Check performance and robustness: work on the main thread, recomposition hot spots, the size of the save file
   over a full training block, and what happens if a save is interrupted.
6. Check the training content against `docs/evidence`: anything stale, unsourced, contradicted by newer
   evidence, or out of step with my current phase and injury status.

**What to give me**
- Start with a short ranked list: the top 10 changes by how much they'd help me, each with the problem (what I'd
  notice), the evidence (screenshot, file:line, or test), the fix, and its size (S/M/L).
- Then group the rest by severity: bugs or data-loss risks, confusing UX, polish, and ideas.
- Fix the clear bugs and small, obviously-right usability issues right away, with tests and updated screenshots.
  Ask me before anything that changes the training plan, removes a feature, or reshapes a screen.
- Finish with a build link, what you changed, what you checked and found fine, and what you couldn't verify.
