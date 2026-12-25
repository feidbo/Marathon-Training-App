package com.feidbo.marathon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Bump when there's a new "What's new" note to show once after updating. */
const val WHATS_NEW_VERSION = 28

/** One change from the original plan document, with what it rests on (docs/decisions.md, docs/evidence/). */
private class Amendment(val title: String, val was: String, val now: String, val evidence: String, val strength: String)

private val amendments = listOf(
    Amendment(
        "Strength, Phase 1 (to Dec 13)",
        "Leg press, hip thrust and leg curl 2 × 12; other machines 2 sets of 8–15. Twice a week.",
        "Main lifts (split squat, single-leg RDL) 3 × 8–10; smaller lifts 2 sets. About 3 reps left in the tank.",
        "More weekly sets give a bit more strength (Ralston 2017); 8–12 reps suits people new to lifting (ACSM 2009).",
        "Moderate",
    ),
    Amendment(
        "Strength, Phase 2 (Dec 14 – Feb 7)",
        "Leg press and hip thrust 3 × 6 (start light the first week); leg curl 2 × 8; others 2 sets.",
        "Main lifts 3 × 5–6, heavy (about 2 reps left); pull-up (or row) 3 sets from Dec 18; plus 3 × 10 pogo hops " +
            "once your calf is cleared.",
        "Heavy loads, and heavy loads combined with jumping, improved runners' economy and performance most in two " +
            "meta-analyses (Llanos-Lagos 2024). Hop sets and reps are an app default.",
        "Moderate",
    ),
    Amendment(
        "Strength, Phase 3 (Feb 8 – Apr 5)",
        "Once a week: leg press and hip thrust 2 × 5; others 1 set.",
        "Once a week, heavy: 2 sets on the main lifts, 1 set on the others, plus 2 × 10 pogo hops once your calf is cleared.",
        "One session a week with a maintained load keeps strength (Spiering 2021).",
        "Moderate",
    ),
    Amendment(
        "Dumbbell / bodyweight routine",
        "Leg press, leg-press calf raise, hip thrust machine, hip abductor, seated leg curl, assisted pull-up.",
        "Bulgarian split squat · single-leg calf raise, 3 sets with a comfortable weight (e.g. 40 lb), last set to " +
            "failure · single-leg RDL (or sliding leg curl) · dumbbell row · weighted crunch and Roman chair leg raise, " +
            "3 sets each, last set to failure (set 3's reps are next week's target) · assisted " +
            "pull-up last, only when there's a machine. The hip thrust and side-lying abduction were dropped at your request. Each has a bodyweight version. Your machine history is kept; " +
            "the new exercises start fresh benchmarks.",
        "Matched by muscle. Split squats built strength as well as back squats (Speirs 2016). Knee straight vs bent " +
            "shifts calf work between gastrocnemius and soleus (Hébert-Losier 2012; Kovács 2024). Muscle grows across a " +
            "wide range of loads (Schoenfeld 2021), more so as sets end closer to failure (Robinson 2024); standing calf " +
            "raises grew the calf more than seated ones (Kinoshita 2023). Muscle-activity studies " +
            "show what an exercise works, not which builds the most strength (Vigotsky 2017).",
        "Weak to moderate",
    ),
    Amendment(
        "Pulling without a machine (new)",
        "Assisted pull-up only.",
        "On days without a pull-up machine, pick the one-arm dumbbell row when you log (or the inverted row under a " +
            "sturdy table). Same sets as the pull-up.",
        "It works the same muscles, but no study has tested the dumbbell row itself or whether rows improve pull-ups. " +
            "The inverted row had the highest lat activity of three rows in one small study (Fenwick 2009); the pullover " +
            "mainly works the chest (Di Fonza 2026).",
        "Weak",
    ),
    Amendment(
        "Abs block (new; changed Nov 28 2026)",
        "—",
        "Your system: weighted crunch (3 sets, start at 12) and Roman chair leg raise (3 sets, start at 10), twice a " +
            "week throughout (from Feb 8, an abs-only day in weeks with one strength day). Sets 1–2 at the target, set 3 to failure; set 3's reps are next week's target. The crunch adds 5 lb when " +
            "set 3 reaches 20. Replaced the weighted curl-up and Russian twist.",
        "The crunch thickened the rectus abdominis more than a leg raise (Gomirato 2023); the hanging knee-up was among " +
            "the highest for ab activity (Escamilla 2006). Growth rises as sets end closer to failure (Robinson 2024); " +
            "for the same weekly sets, twice vs more often makes little difference (Schoenfeld 2019). The 12/10 starting " +
            "reps and the 20-rep weight step are app defaults: " +
            "no trial has tested the dose that grows the abs. Ab work builds the muscle; whether it shows depends mostly " +
            "on body fat — six weeks of ab exercises alone changed no fat measure (Vispute 2011), though one small trial " +
            "found more trunk fat lost with long ab sessions (Brobakken 2023).",
        "Weak",
    ),
    Amendment(
        "Meal prep (new)",
        "—",
        "Food tab (simplified Dec 10 at your request): Recipes, Shop and Cook only. Three meals a day (no snacks, light " +
            "breakfast). You swipe to pick 2–4 lunch/dinner recipes a week, cooked once a week, from kitchen-tested " +
            "university Extension recipes: 35 from Food Hero (Oregon State University) and, from Dec 14, 21 from Spend " +
            "Smart. Eat Smart. (Iowa State University), which join the deck 2–3 a week from Dec 21 to Feb 22. Each meal " +
            "is sized to about 60 g protein and about 650 kcal; when a recipe is short of protein, the meal gets more of " +
            "that recipe's own meat (more beef for a beef dish, never chicken), so ground-beef dishes run up to about " +
            "900 kcal. Daily calorie targets, fuel servings, meal ticks and weigh-ins were removed (your past entries are kept).",
        "Slow loss kept muscle better than fast loss in athletes (Garthe 2011); 1.6–2.4 g/kg protein while losing " +
            "weight (Hector 2018); low energy availability harms hormones and bone in male endurance athletes (IOC 2023; " +
            "Cupka 2023). Resting energy by Mifflin-St Jeor (Frankenfield 2005); running cost from Brueckner 1991. The 1.4 " +
            "activity factor is an assumption. A deficit puts carbohydrate below the 5–7 g/kg endurance guideline. Recipe " +
            "nutrition: each recipe's published label; plain foods and the meat top-ups: USDA FoodData Central. An " +
            "estimate, not a dietitian's plan.",
        "Moderate (principles) / Judgment (menu)",
    ),
    Amendment(
        "Stretching",
        "Kneeling quad stretch, 3 min daily.",
        "Quad stretch plus two wall calf stretches (knee straight, knee bent), shown as optional mobility. Long holds " +
            "after runs or in the evening; under 60 s if you stretch before a run. Calf stretches pause in calf stages 1–2.",
        "Stretching hasn't been shown to prevent running injuries (Cochrane, Yeung 2011; Pope 2000; Lauersen 2014). " +
            "It does improve range of motion; long holds right before effort slightly reduce performance (Behm 2016).",
        "Strong (no injury prevention)",
    ),
    Amendment(
        "Calf guidance (new)",
        "—",
        "Turn it on for a tight or sore calf: four stages (Settle, Rebuild, Strengthen, Return), a calf test log, and the " +
            "experts' running rules. It never changes your schedule by itself. Hold times and sets are app defaults.",
        "No randomized trials exist for calf-strain rehab; this follows expert consensus and reviews (Green 2022; " +
            "Halabchi 2024; Pagan-Rosado 2025). Return benchmark: 30+ single-leg raises each leg, within 10%.",
        "Expert opinion",
    ),
    Amendment(
        "Easy runs",
        "Easy = 11:45–13:00 /mi.",
        "Easy is judged by effort first (talk test, 3–4/10), then by an optional personal heart-rate cap. A faster pace " +
            "is no longer flagged when effort and heart rate say easy. Pace zones aren't changed; the Mar 7 half resets them.",
        "The talk test tracks the first ventilatory threshold (Persinger 2004; Reed 2014); that threshold sits at a very " +
            "individual heart rate, so no age formula is used (age formulas such as Tanaka 2001 predict only an average).",
        "Moderate",
    ),
    Amendment(
        "Speed-work instructions",
        "One line of text per workout.",
        "Numbered steps you can copy into a Garmin workout, plus what each session is for. Every number comes from the " +
            "plan document; the steps are checked by automated tests against every workout.",
        "Your plan document is the source; terms follow the training literature (Faude 2009; Bok 2022).",
        "—",
    ),
    Amendment(
        "Widget",
        "Needed a 4 × 2 space.",
        "Fits a 2 × 2 space by default and fills more room when you make it bigger.",
        "Android developer guidance on widget sizes and responsive layouts.",
        "—",
    ),
    Amendment(
        "Injury mode (from Dec 14 2026, left foot)",
        "No guidance for an injury: the plan carried on.",
        "Running paused; run days become cross-training of the same time, only if pain-free. A daily check-in; after 5 " +
            "pain-free days in a row (no tender spot), a walk-run ladder on alternate days, each level twice, pain steps " +
            "back a level. Back on the plan, distance rebuilds before hills, tempo and marathon pace return.",
        "Warden 2021 (pain-free daily activities for 5 days; nothing that causes symptoms during, after or the next " +
            "day; volume before speed); George 2024 scoping review (walk-run pattern); Kahanov 2015 (cross-training; " +
            "high-risk foot bones). A clinician's timeline comes first.",
        "Expert opinion",
    ),
    Amendment(
        "Posture pair and pull-up volume (Dec 18 2026)",
        "No posture work; pull-ups 2 sets in Phase 2.",
        "On both of the week's abs days (about 4 minutes): prone Y raise 2 × 12 and chin nod 10 × 10-second holds, " +
            "for the forward head and rounded upper back behind a \"neck hump\" — a set of nods on other days is a bonus. " +
            "Still two strength days, not three; pull-up (or row) up to 3 sets in Phase 2.",
        "Exercise improved the head-to-neck angle in meta-analyses (Sheikhhoseini 2018; Xing 2026, moderate " +
            "certainty) and the upper-back curve, strengthening more than stretching (González-Gálvez 2019); the chin " +
            "nod is the deep-neck-flexor exercise from Suvarnnato 2019. Trials used longer, often more frequent " +
            "sessions; sets, reps and holds here are app defaults. For the same weekly sets, more days add no strength " +
            "(Grgic 2018) or muscle (Schoenfeld 2019); running alongside doesn't blunt either (Schumann 2022).",
        "Weak to moderate",
    ),
    Amendment(
        "Six-pack goal: lean-out and more ab volume (Dec 19 2026)",
        "No weight goal; abs 3 sets of each exercise per session (12 direct ab sets a week).",
        "Daily morning weigh-in typed into the Today card; this week's average against last week's, aiming for 1% of " +
            "body weight a week (your choice), eat about 200 kcal a day more or less outside 0.75–1.25%; protein " +
            "2.2 g/kg a day; no deficit in the taper or on race days; stop at your goal weight. Abs 4 sets of each from " +
            "Dec 21 (16 a week), last set to failure.",
        "Visible abs depend mostly on fat over them (Vispute 2011). 0.5–1% a week keeps muscle (Helms 2014; Garthe " +
            "2011); higher protein in a deficit keeps more lean mass (Wycherley 2012; Hudson 2020), 1.6–2.4 g/kg for " +
            "athletes (Hector & Phillips 2018); short sleep shifted loss from fat to lean mass (Nedeltcheva 2010). " +
            "More weekly sets, more growth (Pelland 2026). The ±0.25 band, 200 kcal step and set count are app defaults.",
        "Moderate (direction) / Judgment (numbers)",
    ),
    Amendment(
        "No pogo hops or posture moves (Dec 21 2026)",
        "Pogo hops in Phase 2–3 once the calf was cleared; prone Y raise 2 × 12 and chin nod 10 × 10-s holds on both abs days.",
        "No pogo hops (strength sessions and the calf guidance) and no posture moves. Days before Dec 21 keep what they had.",
        "Your choice. Plyometrics alone didn't significantly improve running economy overall in the runner " +
            "meta-analysis (Llanos-Lagos 2024; a sub-group effect at slower speeds); the heavy lifting that did stays.",
        "Your choice",
    ),
    Amendment(
        "Shorter rests (Dec 21 2026)",
        "90 s – 2 min after every set in Phase 2–3; 60–90 s on abs days.",
        "60 s when you move to the next exercise, 90 s before the same one again. The circuit order (one set of each " +
            "exercise in a block, then repeat) already gives each exercise several minutes between its own sets.",
        "No appreciable difference in muscle growth with rests over 90 s (Singer 2024, Bayesian meta-analysis of 9 " +
            "studies); supersets kept strength and muscle gains with shorter sessions (Zhang 2025, 19 studies); 60–120 s " +
            "was enough for strength in untrained lifters, longer helped trained ones (Grgic 2018). 60 s and 90 s are app defaults.",
        "Moderate",
    ),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AmendmentsScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Changes from your plan") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Everything else follows your original plan document. Full sources are in the app's repository " +
                    "(docs/decisions.md and docs/evidence/); the evidence was gathered before these decisions were made.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            amendments.forEach { a ->
                SectionCard {
                    Row {
                        Text(a.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    }
                    if (a.strength != "—") {
                        Text("Evidence: ${a.strength}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Labeled("Was", a.was)
                    Labeled("Now", a.now)
                    Labeled("Why", a.evidence)
                }
            }
            SectionCard {
                Text("Calf guidance stages", style = MaterialTheme.typography.titleMedium)
                CalfStagesSummary()
            }
        }
    }
}

@Composable
private fun Labeled(label: String, text: String) {
    Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
    Text(text, style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun WhatsNewDialog(onDismiss: () -> Unit, onOpenAmendments: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("What's new 🦆") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    "🏋️ Strength log: tick a set and the page moves to the next one, marked with an outline. It follows the " +
                        "circuit, or stays on one exercise if you tick two of its sets in a row.",
                    "🌙 Calmer screens, made for dark mode: the foot check and weigh-in come first on Today, details fold " +
                        "away until you tap them, and the return-to-run ladder waits for that morning's check-in.",
                    "🔢 Clearer workout steps: repeats are listed one by one — Tempo 1 of 2 · 10 min, Easy jog 3 min, " +
                        "Tempo 2 of 2 · 10 min — and hills, strides and fartlek say how many and how long each.",
                    "🦘 Pogo hops and the posture moves (Y raise, chin nod) are out (your request). Your logged sessions " +
                        "keep what they had.",
                    "⏱️ Shorter rests: 60 s when you move to the next exercise, 90 s before the same one again. The " +
                        "circuit order already rests each exercise for several minutes between its own sets.",
                    "🥚 Protein made realistic: the lean-out card shows that your Food-tab meals already reach about 170 g " +
                        "(breakfast 49 g, each prepped meal about 60 g) at about 1,700 kcal, plus what flavor add-ons cost " +
                        "(¼ cup granola +101 kcal, 1 oz cheddar +113 kcal) and backups if you miss a meal. Values from USDA " +
                        "FoodData Central.",
                    "🔥 New goal, a shredded six-pack: the Today screen has a lean-out card. Type your morning weight from " +
                        "your scale; it compares this week's average with last week's, aims for 1% of your weight a " +
                        "week, says when to eat about 200 kcal a day more or less, and gives today's protein (2.2 g per " +
                        "kg, about 175 g now). Set a goal weight in Settings so it knows when to stop. Abs go to 4 sets " +
                        "of each exercise from Dec 21 (16 a week), last set to failure.",
                    "🛟 Safer saving: each save is flushed to storage before it replaces the old file, the previous good " +
                        "copy is kept, and if the file is ever damaged the app loads that copy instead of starting over. " +
                        "Settings changes now save when you leave the tab, and changing the days you can't train no " +
                        "longer reshuffles days already behind you. Injury-mode strength days read \"Strength · running " +
                        "paused\", the chin nod and Y raise skip the reps-left question, and the week strip shows " +
                        "cross-training days as done.",
                    "ℹ️ While you log strength, tap \"How to do it\" under any exercise (or its little picture) for the " +
                        "moving illustration, steps, form cues and why it's in your plan — no need to leave the log. " +
                        "The chin nod and Y raise pictures are redrawn so you can see the movement.",
                    "🧍 New on both abs days, about 4 minutes: prone Y raise and chin nod, for the forward head and rounded " +
                        "upper back behind a \"neck hump\". Chin nods are fine daily too. Two strength days a week is " +
                        "enough — weekly sets matter, not days — so instead of a third day, pull-ups (or rows) go up to 3 " +
                        "sets. From Feb 8, one strength day keeps what you built while the long runs peak.",
                    "🦶 Injury mode is on from Dec 14 for your left foot: no running. Run days are cross-training " +
                        "(bike, pool running or swimming) of about the same time, only if it's pain-free; strength stays " +
                        "without calf raises or hops. Check in each morning — after 5 pain-free days in a row, a walk-run " +
                        "ladder brings running back on alternate days. Please see a doctor or physical therapist.",
                    "🥩 Protein top-ups are now more of the recipe's own meat: a beef dish gets more ground beef, a turkey " +
                        "dish more turkey, never chicken it didn't have. The extra adds into that meat's line on the " +
                        "shopping list and shows as its own line when you cook.",
                    "🆕 21 more recipes from Spend Smart. Eat Smart. (Iowa State University Extension) — beef stew, chicken " +
                        "fajitas, Thai chicken curry, pad thai, white chili and more. They join the deck 2–3 a week from " +
                        "next week, marked \"New this week\" and shown first; recipes you had in the last two weeks go to the back.",
                    "🥗 Food is now just Recipes, Shop and Cook. Calorie targets, fuel servings, meal ticks and weigh-ins " +
                        "are gone (anything you logged is kept). Pick 2–4 recipes, then − / + under \"In your prep\" shares " +
                        "the 14 meals between them.",
                    "➕ The shopping list adds up the same ingredient across recipes: 1 lb chicken + 1¼ lb chicken breast " +
                        "is one line, 2¼ lb (counted breasts and any protein top-up included). Teaspoons, " +
                        "tablespoons and cups of the same thing add up too.",
                    "🍽️ Food → Recipes: swipe through lunch and dinner recipes (Tex-Mex, Asian-style, " +
                        "roasted, pasta, soups). Swipe right to add one to next week's prep — 2 to 4 recipes share the week's " +
                        "14 meals — or left to skip.",
                    "✎ Tap a recipe to change an amount, swap or leave out an ingredient, add your own, and write notes. " +
                        "Your version and notes are saved and come back every time you pick or cook it.",
                    "🛒 Food → Shop and Cook: one shopping list by aisle with your changes, then a cooking view for each " +
                        "recipe with the amounts already multiplied, steps to tick off, and the screen kept on.",
                    "🗓️ No training on the 1st and 3rd Tuesday or the 2nd Thursday of the month. Tuesdays were already rest " +
                        "days; each 2nd-Thursday workout swaps with Friday's rest day, so nothing is lost. Free after all? " +
                        "Tap \"I'm free — swap back\". Change the days in Settings.",
                    "📆 Abs twice a week all the way to the taper: from Feb 8, weeks with one strength day get a short " +
                        "abs-only session (about 10 min) on an easy-run day that's followed by a rest day.",
                    "🎯 Your system: calf raises, weighted crunches and Roman chair leg raises are 3 sets, the last to " +
                        "failure. The reps you get on that last set become next week's target for sets 1–2.",
                    "🦵 One calf exercise now: the single-leg calf raise with a weight you can hold (e.g. 40 lb).",
                    "🏋️ Abs: weighted crunch and Roman chair leg raise replace curl-ups and Russian twists. No Roman chair? " +
                        "Do reverse crunches and log them there.",
                    "🔆 The screen stays on while you're logging a strength session.",
                    "🧘 Your yoga video replaces the stretch routine (change the link in Settings).",
                    "✂️ Side-lying hip abduction is out.",
                    "🔁 Need a rest today? When tomorrow is a rest day, \"Rest today, do this workout tomorrow\" swaps the two days.",
                    "📅 Can't lift today? On a strength day, tap \"Do it tomorrow\" to move the session to the next day " +
                        "(when that day has no strength of its own). The run stays put, and the day counts as done.",
                    "📤 Settings → Share my progress: a text report of everything you've logged, ready to paste into a chat.",
                    "🥣 Three meals, no snacks: a light breakfast (2 veggie quiche muffins + protein yogurt) and bigger " +
                        "lunches and dinners. The chicken cabbage stir-fry replaces beef and broccoli to keep protein up.",
                    "🍳 New recipes: all six meals are now kitchen-tested Food Hero recipes (Oregon State University), " +
                        "shown exactly as published, with their own nutrition labels. One cook on Sunday covers the week.",
                    "📋 Strength order: every dumbbell exercise, then bodyweight, then the pull-up machine last.",
                    "🥗 New Food tab: prep-ahead meals to tick off, a weekly shopping list, daily calorie and protein " +
                        "targets that follow your mileage, and a weekly weigh-in. Turn it on from the Food tab.",
                    "💪 No pull-up machine? Pick the one-arm dumbbell row when you log.",
                    "✅ Your logged progress, XP and badges are all kept.",
                ).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Let's go") } },
        dismissButton = { TextButton(onClick = onOpenAmendments) { Text("See every change") } },
    )
}
