# V3 Manual Coaching Rule Catalog

## Purpose
This document explains the current V3 manual coaching implementation used by the Android app when the user:

1. opens `Real-time tracker`
2. switches to `Chosen exercise coaching`
3. selects one exercise from the 22-class list
4. starts a live front-camera coaching session

It documents:

- the strategy and runtime pipeline
- the global pose-quality and cue-selection logic
- every exercise rule set currently implemented in code
- the source basis used to design each rule
- where the rules are heuristic engineering choices rather than direct prescriptions from literature

Primary code source:

- [ExerciseCoaching.kt](app/src/main/java/com/example/capstone_project/coaching/ExerciseCoaching.kt)

Related runtime files:

- [LiveCameraPreview.kt](app/src/main/java/com/example/capstone_project/camera/LiveCameraPreview.kt)
- [PoseLandmarkerManager.kt](app/src/main/java/com/example/capstone_project/mediapipe/PoseLandmarkerManager.kt)
- [WorkoutCoachViewModel.kt](app/src/main/java/com/example/capstone_project/ui/WorkoutCoachViewModel.kt)
- [WorkoutCoachScreen.kt](app/src/main/java/com/example/capstone_project/ui/WorkoutCoachScreen.kt)

---

## 1. Live Coaching Pipeline

The manual coaching path uses this runtime pipeline:

`front camera frame -> MediaPipe pose landmarks -> geometric body features -> selected exercise rule set -> one prioritized coaching cue -> UI`

Detailed runtime flow:

1. `LiveCameraPreview` captures front-camera frames.
2. `PoseLandmarkerManager` sends frames into MediaPipe Pose Landmarker in `LIVE_STREAM` mode.
3. MediaPipe returns:
   - normalized landmarks
   - world landmarks
   - timestamp
   - tracking status
4. `PoseFeatureExtractor` converts those landmarks into a `PoseFeatureSnapshot`.
5. `PoseQualityGate` checks whether the body is visible enough and centered enough to trust the pose.
6. `ExerciseRuleCatalog` looks up the selected exercise profile.
7. `LiveExerciseCoach` runs the exercise-specific rule function.
8. `CuePrioritizer` stabilizes the output so the app does not flicker messages every frame.
9. The UI shows:
   - selected exercise
   - support tier
   - setup hint
   - one live coaching cue
   - pose-quality / reposition message when needed

Important implementation choice:

- In manual coaching mode, the CNN recognizer is paused on purpose.
- The app does not try to recognize the exercise and coach at the same time.
- It spends the live budget on pose tracking and coaching responsiveness instead.

---

## 2. What "One Prioritized Coaching Cue" Means

### Plain meaning
The app tries to show only one main coaching message at a time instead of showing multiple simultaneous corrections like:

- "Go deeper"
- "Keep your chest up"
- "Keep knees over toes"

all at once.

That is what `one prioritized coaching cue` means: one primary message is selected and surfaced to the user as the current coaching instruction.

### Why this was done
This reduces:

- UI clutter
- frame-to-frame message flicker
- contradictory or overwhelming feedback

The goal is to make the app behave more like a coach giving the most useful instruction first.

### How it is implemented right now
The current implementation prioritizes cues in 2 ways:

1. `Rule order inside each exercise`
   - Each exercise rule uses a `when` block.
   - The first matching condition wins.
   - This means the order of the checks is the real cue priority inside that exercise.

2. `CuePrioritizer cooldown`
   - Once a cue is shown, the app tries to keep it stable.
   - `CuePrioritizer` uses a `1.2 second` cooldown before switching to a different cue.
   - If a cue disappears briefly, the app may keep the old cue for a short time instead of instantly clearing it.

Important honesty note:

- The `priority` field exists on `ExerciseCue`.
- In the current code, that field is stored but not yet used as a full multi-cue ranking engine.
- In practice, priority currently comes mainly from rule ordering plus the cooldown behavior.

So the phrase `one prioritized coaching cue` is correct, but the current V3 implementation is still a simple priority system, not a multi-candidate optimizer.

---

## 3. Global Strategy

### 3.1 Rule-based rather than model-based coaching
The guidance system is rule-based.

That means:

- the user selects the exercise
- the app measures joints and posture
- the app compares those measurements against expected movement patterns
- the app chooses one cue

Why this approach was used:

- easier to explain than a black-box model
- easier to debug
- safer for a prototype
- works directly on top of MediaPipe landmarks

### 3.2 Support tiers
Every exercise is assigned a support tier:

- `STRONG`
- `EXPERIMENTAL`

The reason is camera reliability.

Front-camera-only pose coaching works best when:

- the body is upright or side-visible
- key joints are not hidden
- the movement pattern is visible from shoulders, elbows, hips, knees, ankles

It works worse when:

- the user is lying on a bench
- equipment blocks elbows or wrists
- the exercise is bent-over or machine-occluded
- the movement depends on an unseen object path like a bar handle

So V3 deliberately marks some exercises as experimental instead of pretending all 22 are equally reliable.

### 3.3 Surrogate measurement strategy
The app cannot track the barbell, machine handle, cable path, or bench geometry directly.

So when an exercise normally depends on external equipment path, the app uses a body-joint surrogate instead.

Examples:

- bench press depth -> elbow angle surrogate
- lat pulldown finish -> elbow-down position surrogate
- chest fly shape -> elbow softness surrogate
- tricep pushdown finish -> elbow extension + elbow drift surrogate

This is an intentional design rule in V3.

---

## 4. Global Pose-Quality Logic

Before any coaching rule can fire, the pose must pass quality gating.

### 4.1 Tracking gate
If MediaPipe is not tracking the person well enough:

- the app does not give form feedback
- it gives a repositioning message instead

### 4.2 Landmark visibility gate
Each exercise profile defines its required joints.

Examples:

- upper-body arm exercises need shoulders, elbows, wrists, hips
- squats need hips, knees, ankles, shoulders
- floor exercises need torso and lower-body landmarks

The current gate requires at least roughly `60%` of required landmarks to be visible, with a minimum of `2`.

### 4.3 Frame-centering gate
The app also checks whether the body center is reasonably inside the frame.

Current code gate:

- center X must stay between `0.12` and `0.88`
- center Y must stay between `0.12` and `0.88`

If the user is too far off-center, the app prefers:

- "Center your body in the frame"

instead of giving form advice.

### 4.4 Visibility threshold
Per-landmark visibility/presence threshold:

- `0.55`

This threshold is an engineering choice for the prototype, not a literature-defined gold standard.

---

## 5. Geometric Features Used

The app currently uses these geometric measurements:

- elbow angle
- knee angle
- torso angle from vertical
- shoulder-hip-ankle body-line angle
- horizontal distance between landmarks
- vertical distance between landmarks
- body center
- simple knee valgus surrogate

Important note:

- these are 2D landmark-driven approximations in normalized image space
- they are not a clinical biomechanics measurement system
- they are suitable for prototype coaching cues, not medical diagnosis

---

## 6. Exercise Rule Sets

The sections below reflect the current code exactly.

### Reading the rule format
For each exercise, this document lists:

- support tier
- landmarks expected
- metrics used
- actual implemented thresholds
- the current cue text
- rationale
- source basis

### Important interpretation rule
Most threshold values in code are not directly copied from papers.

Instead, the source basis informed:

- which joints matter
- which movement errors matter
- which general angle ranges are meaningful

Then the app-specific thresholds were chosen as engineering heuristics for normalized MediaPipe front-camera tracking.

So throughout this catalog:

- `movement pattern / coaching idea` may be source-informed
- `exact numeric threshold in code` is often heuristic

---

## 6.1 Barbell Biceps Curl

- Family: `BICEPS_CURL`
- Tier: `STRONG`
- Required landmarks: shoulders, elbows, wrists, hips
- Metrics:
  - elbow angle
  - elbow horizontal drift relative to hip

### Implemented rules
- If elbow drift `> 0.20`:
  - cue: `Keep your elbows closer to your ribs during the curl.`
- Else if elbow angle `> 95° and < 150°`:
  - cue: `Curl higher so your elbows bend more at the top.`
- Else:
  - no cue

### Rationale
- The app is looking for two common issues:
  - elbows drifting away from the torso
  - insufficient peak elbow flexion

### Source basis
- ACE biceps curl guidance emphasizes curling by bending the elbows while avoiding torso cheating and unnecessary elbow movement:
  - [ACE Seated Biceps Curl](https://www.acefitness.org/resources/everyone/exercise-library/44/seated-biceps-curl/)

### Engineering note
- The `0.20` drift threshold is heuristic in normalized image coordinates.

---

## 6.2 Bench Press

- Family: `BENCH_PRESS`
- Tier: `EXPERIMENTAL`
- Required landmarks: nose, shoulders, elbows, wrists, hips
- Metrics:
  - elbow angle

### Implemented rules
- If elbow angle `> 100° and < 145°`:
  - cue: `Lower with control until your elbows reach about 90 degrees if that feels comfortable.`
- Else:
  - no cue

### Rationale
- The app uses elbow flexion as a depth surrogate because it cannot directly track the barbell-to-chest relationship.

### Source basis
- Bench press literature discusses the role of elbow position and lowering phase mechanics:
  - [Bench Press Biomechanics / Muscle Activation Study](https://pmc.ncbi.nlm.nih.gov/articles/PMC6835758/)
- Camera-angle limitations for exercise pose estimation support treating this as experimental from a front camera:
  - [Smartphone Camera Positioning Study](https://pubmed.ncbi.nlm.nih.gov/41813421/)

### Engineering note
- The `100° to 145°` gate is heuristic.
- The code intentionally softens the wording with `if that feels comfortable`.

---

## 6.3 Chest Fly Machine

- Family: `CHEST_FLY_MACHINE`
- Tier: `EXPERIMENTAL`
- Required landmarks: nose, shoulders, elbows, wrists, hips
- Metrics:
  - elbow angle

### Implemented rules
- If elbow angle `> 170°`:
  - cue: `Keep a slight bend in your elbows and hold that shape through the fly.`
- Else:
  - no cue

### Rationale
- The app is checking whether the arm becomes too straight or locked during the fly.

### Source basis
- Chest fly form references commonly describe maintaining a slight bend in the elbows through the arc:
  - [ACE Lying Chest Fly](https://www.acefitness.org/resources/everyone/exercise-library/21/lying-chest-fly/)
  - [ACE Standing Chest Fly](https://www.acefitness.org/resources/everyone/exercise-library/160/standing-chest-fly/)

### Engineering note
- The threshold `170°` is a prototype rule to detect near-lockout.

---

## 6.4 Deadlift

- Family: `DEADLIFT`
- Tier: `EXPERIMENTAL`
- Required landmarks: shoulders, hips, knees, ankles, nose
- Metrics:
  - torso angle from vertical

### Implemented rules
- If torso angle `> 65°`:
  - cue: `Keep your chest taller and hinge from the hips instead of folding through the upper body.`
- Else:
  - no cue

### Rationale
- The app is trying to detect excessive trunk collapse instead of a hip-driven hinge.

### Source basis
- Deadlift guidance emphasizes a straight back, lifted chest, and hip-driven setup:
  - [ACE Deadlift](https://www.acefitness.org/resources/everyone/exercise-library/6/deadlift/)
- Camera and occlusion limits justify experimental status:
  - [Smartphone Camera Positioning Study](https://pubmed.ncbi.nlm.nih.gov/41813421/)

### Engineering note
- Torso angle from vertical is a simplified 2D surrogate.

---

## 6.5 Decline Bench Press

- Shared family with `BENCH_PRESS`
- Tier: `EXPERIMENTAL`
- Rule logic: same as Bench Press
- Source basis: same as Bench Press

Why shared:

- the current V3 code treats flat, decline, and incline benching as one front-camera coaching family
- because the main visible surrogate is elbow flexion depth, not bench geometry

---

## 6.6 Hammer Curl

- Shared family with `BICEPS_CURL`
- Tier: `STRONG`
- Rule logic: same as Barbell Biceps Curl
- Source basis: same as Barbell Biceps Curl

Why shared:

- the prototype monitors elbow bending and elbow drift, which are common to both curl variants
- it does not yet distinguish wrist orientation or grip-specific mechanics

---

## 6.7 Hip Thrust

- Family: `HIP_THRUST`
- Tier: `EXPERIMENTAL`
- Required landmarks: shoulders, elbows, wrists, hips, knees, ankles, nose
- Metrics:
  - hip line angle
  - knee angle

### Implemented rules
- If hip line angle `< 160°`:
  - cue: `Drive your hips higher until your torso and thighs are closer to a straight line.`
- Else if knee angle `< 75° or > 110°`:
  - cue: `Adjust your foot position so your knees stay around 90 degrees at the top.`
- Else:
  - no cue

### Rationale
- The app checks whether the user reaches hip extension and whether the foot position creates a roughly 90° knee angle at the top.

### Source basis
- Hip thrust literature emphasizes hip extensor mechanics and top-position hip extension:
  - [Barbell Hip Thrust Systematic Review](https://pmc.ncbi.nlm.nih.gov/articles/PMC6544005/)
- The glute bridge pattern also supports the body-line cue:
  - [ACE Glute Bridge](https://www.acefitness.org/exerciselibrary/66/stability-ball-shoulder-glute-bridge)

### Engineering note
- Front-camera and bench/floor occlusion are major reasons this remains experimental.

---

## 6.8 Incline Bench Press

- Shared family with `BENCH_PRESS`
- Tier: `EXPERIMENTAL`
- Rule logic: same as Bench Press
- Source basis: same as Bench Press plus incline/decline bench comparison work cited inside bench press literature:
  - [Bench Press Biomechanics / Muscle Activation Study](https://pmc.ncbi.nlm.nih.gov/articles/PMC6835758/)

---

## 6.9 Lat Pulldown

- Family: `LAT_PULL`
- Tier: `EXPERIMENTAL`
- Required landmarks: nose, shoulders, elbows, wrists, hips
- Metrics:
  - elbow angle

### Implemented rules
- If elbow angle `> 120°`:
  - cue: `Drive your elbows down toward your sides and finish the pull with more control.`
- Else:
  - no cue

### Rationale
- The app uses elbow bend and elbow-down finish as a body surrogate for the pull.

### Source basis
- Lat pulldown technique references emphasize pulling elbows down and avoiding excessive torso compensation:
  - [ACE Seated Lat Pulldown](https://www.acefitness.org/resources/everyone/exercise-library/158/seated-lat-pulldown/)

### Engineering note
- The app does not track the bar path directly.

---

## 6.10 Lateral Raises

- Family: `LATERAL_RAISE`
- Tier: `STRONG`
- Required landmarks: nose, shoulders, elbows, wrists, hips
- Metrics:
  - elbow angle
  - average elbow height versus shoulder height

### Implemented rules
- If elbow angle `> 165°`:
  - cue: `Keep a slight bend in your elbows instead of locking your arms.`
- Else if elbow height is lower than shoulder height by more than `0.04` normalized units:
  - cue: `Raise until your elbows reach shoulder height with control.`
- Else:
  - no cue

### Rationale
- The app is coaching:
  - soft elbow shape
  - lift height near shoulder level

### Source basis
- Lateral raise technique guidance emphasizes a slight elbow bend and raising toward shoulder level:
  - [ACE Dumbbell Lateral Raise](https://www.acefitness.org/exerciselibrary/26/dumbbell-lateral-raise)

### Engineering note
- The `0.04` threshold is heuristic.

---

## 6.11 Leg Extension

- Family: `LEG_EXTENSION`
- Tier: `STRONG`
- Required landmarks: hips, knees, ankles
- Metrics:
  - knee angle

### Implemented rules
- If knee angle `< 155°`:
  - cue: `Extend closer to straight at the top, but do not lock your knee.`
- Else if knee angle `> 120°`:
  - cue: `Start each rep with a deeper bend so your knee begins closer to 90 degrees.`
- Else:
  - no cue

### Rationale
- The rule checks for:
  - not reaching enough extension
  - not starting from enough flexion

### Source basis
- Mayo Clinic explicitly describes:
  - starting around `90°`
  - extending until nearly straight
  - not locking out
  - returning fully
  - [Mayo Clinic Knee Extension](https://www.mayoclinic.org/healthy-lifestyle/fitness/multimedia/knee-extension/vid-20084686)

### Engineering note
- This is one of the clearest rules because the source pattern aligns well with visible knee mechanics.

---

## 6.12 Leg Raises

- Family: `LEG_RAISE`
- Tier: `STRONG`
- Required landmarks: shoulders, elbows, wrists, hips, knees, ankles, nose
- Metrics:
  - hip angle from shoulder-hip-ankle
  - knee angle

### Implemented rules
- If knee angle `< 160°`:
  - cue: `Keep your legs straighter as you raise them.`
- Else if hip angle `> 95°`:
  - cue: `Lift your legs higher and control the top position.`
- Else:
  - no cue

### Rationale
- The app is coaching:
  - straighter knees
  - greater raise height

### Source basis
- Leg-raise guidance broadly emphasizes controlled leg lifting and maintaining the movement through the trunk/hip flexors:
  - [Cleveland Clinic Leg Lifts](https://health.clevelandclinic.org/how-to-do-leg-lifts)
  - [Verywell Fit Hanging Leg Raise](https://www.verywellfit.com/how-to-do-the-hanging-leg-raise-3498232)

### Engineering note
- The exact `95°` hip-angle threshold is heuristic for front-camera geometry.

---

## 6.13 Plank

- Family: `PLANK`
- Tier: `STRONG`
- Required landmarks: shoulders, elbows, wrists, hips, knees, ankles, nose
- Metrics:
  - hip line angle
  - vertical shoulder-hip relationship

### Implemented rules
- If hip angle `< 165°` and hips are too high:
  - cue: `Lower your hips slightly so your body forms a straighter line.`
- Else if hip angle `< 165°` and hips are too low:
  - cue: `Lift your hips slightly and brace your core to avoid sagging.`
- Else:
  - no cue

### Rationale
- The app is trying to maintain a straight line through shoulders, hips, and ankles.

### Source basis
- Standard plank form guidance emphasizes a stiff torso and avoiding both sagging and hiking the hips:
  - [ACE Front Plank](https://www.acefitness.org/acefit/exercise-library-details/0/32/)

---

## 6.14 Pull Up

- Family: `PULL_UP`
- Tier: `EXPERIMENTAL`
- Required landmarks: nose, shoulders, elbows, wrists, hips
- Metrics:
  - elbow angle

### Implemented rules
- If elbow angle `> 120°`:
  - cue: `Pull your elbows down and back with more control before lowering again.`
- Else:
  - no cue

### Rationale
- The app uses elbow flexion and elbow-down pulling as a finish surrogate.

### Source basis
- Pull-up / chin-up technique references emphasize pulling the elbows down and controlling the body without swing:
  - [ACE Chin-Ups Technique Series](https://www.acefitness.org/education-and-resources/professional/prosource/february-2016/5799/ace-technique-series-chin-ups/)
  - [ACE Chin-Ups Exercise Library](https://www.acefitness.org/acefit/exercise-library-details/3/190/)

### Engineering note
- Overhead-bar occlusion and front-angle limitations are why this remains experimental.

---

## 6.15 Push Up

- Family: `PUSH_UP`
- Tier: `STRONG`
- Required landmarks: shoulders, elbows, wrists, hips, knees, ankles, nose
- Metrics:
  - elbow angle
  - hip line angle
  - hip vertical position relative to shoulder

### Implemented rules
- If hip angle `< 165°` and hips are too low:
  - cue: `Brace your core and keep your hips from sagging.`
- Else if hip angle `< 165°` and hips are too high:
  - cue: `Lower your hips slightly to keep a straighter push-up line.`
- Else if elbow angle `> 95° and < 145°`:
  - cue: `Please go deeper until your elbows reach about 90 degrees.`
- Else:
  - no cue

### Rationale
- The push-up rule checks:
  - trunk line first
  - depth second

That is intentional. If the whole body line is broken, the app corrects alignment before depth.

### Source basis
- NASM explicitly describes a practical depth cue around `90°` elbow bend and warns against losing alignment:
  - [NASM Push-Up Guide](https://www.nasm.org/resource-center/exercise-library/push-up)
- Camera-angle literature reinforces why floor exercise coaching depends heavily on viewpoint:
  - [Smartphone Camera Positioning Study](https://pubmed.ncbi.nlm.nih.gov/41813421/)

---

## 6.16 Romanian Deadlift

- Family: `ROMANIAN_DEADLIFT`
- Tier: `EXPERIMENTAL`
- Required landmarks: shoulders, hips, knees, ankles, nose
- Metrics:
  - torso angle from vertical
  - knee angle

### Implemented rules
- If knee angle `< 145°`:
  - cue: `Keep only a slight knee bend and hinge more through the hips.`
- Else if torso angle `> 70°`:
  - cue: `Keep your chest up and spine neutral while the hips move back.`
- Else:
  - no cue

### Rationale
- The RDL rule distinguishes it from a deeper-knee-bend deadlift:
  - slight knee flexion
  - more pronounced hip hinge

### Source basis
- ACE describes the RDL as:
  - slight bend in knees
  - straight back
  - hips back
  - [ACE Romanian Deadlift](https://www.acefitness.org/resources/everyone/exercise-library/317/romanian-deadlift/)
  - [ACE RDL vs Deadlift Article](https://www.acefitness.org/resources/pros/expert-articles/7963/what-is-the-difference-between-romanian-deadlift-vs-deadlift/)

### Engineering note
- Thresholds are heuristic, but the movement distinction is source-informed.

---

## 6.17 Russian Twist

- Family: `RUSSIAN_TWIST`
- Tier: `STRONG`
- Required landmarks: nose, shoulders, elbows, wrists, hips, knees, ankles
- Metrics:
  - torso angle from vertical

### Implemented rules
- If torso angle `< 30°`:
  - cue: `Lean back a little more and keep your spine long while you rotate.`
- Else:
  - no cue

### Rationale
- The current V3 rule is simple:
  - it checks whether the user is leaning back enough to meaningfully load the trunk instead of sitting too upright

### Source basis
- Russian twist references generally describe a leaned-back trunk with controlled rotation:
  - [ACE Russian Twist](https://www.acefitness.org/resources/everyone/exercise-library/65/russian-twist/)

### Engineering note
- This rule does not yet measure actual left-right rotation quality.

---

## 6.18 Shoulder Press

- Family: `SHOULDER_PRESS`
- Tier: `STRONG`
- Required landmarks: nose, shoulders, elbows, wrists, hips
- Metrics:
  - elbow angle
  - wrist horizontal offset from elbow

### Implemented rules
- If wrist stack error `> 0.12`:
  - cue: `Keep your wrists stacked more directly over your elbows.`
- Else if elbow angle `< 155°`:
  - cue: `Press higher and finish with straighter arms overhead.`
- Else:
  - no cue

### Rationale
- The app coaches:
  - vertical forearm / wrist-over-elbow stacking
  - full overhead finish

### Source basis
- ACE shoulder press guidance emphasizes wrist alignment, elbow position, and stable pressing mechanics:
  - [ACE Seated Shoulder Press](https://www.acefitness.org/resources/everyone/exercise-library/186/seated-shoulder-press/)

### Engineering note
- Wrist-stack error is measured in normalized 2D space, so the threshold is heuristic.

---

## 6.19 Squat

- Family: `SQUAT`
- Tier: `STRONG`
- Required landmarks: shoulders, hips, knees, ankles
- Metrics:
  - knee angle
  - knee valgus surrogate
  - torso angle from vertical

### Implemented rules
- If knee angle `< 165° and > 105°`:
  - cue: `Go deeper until your squat reaches a stronger bottom position.`
- Else if valgus surrogate `> 0.08`:
  - cue: `Keep your knees tracking over your toes as you squat.`
- Else if torso angle `> 28°`:
  - cue: `Keep your chest taller and avoid leaning too far forward.`
- Else:
  - no cue

### Rationale
- The app checks:
  - depth first
  - then knee tracking
  - then torso lean

### Source basis
- Squat depth literature shows that `90° knee flexion` is only one category of depth rather than a universal rule:
  - [Squat Depth Paper](https://pubmed.ncbi.nlm.nih.gov/23085977/)
- Camera-angle study supports front/diagonal view importance for squat tracking:
  - [Smartphone Camera Positioning Study](https://pubmed.ncbi.nlm.nih.gov/41813421/)

### Engineering note
- The `valgus > 0.08` rule is a simple image-space surrogate, not a clinical frontal-plane assessment.

---

## 6.20 T Bar Row

- Family: `T_BAR_ROW`
- Tier: `EXPERIMENTAL`
- Required landmarks: shoulders, hips, knees, ankles, elbows, wrists, nose
- Metrics:
  - torso angle from vertical

### Implemented rules
- If torso angle `> 65°`:
  - cue: `Hold a stronger hip hinge and keep your chest from dropping during the row.`
- Else:
  - no cue

### Rationale
- The current V3 row rule focuses primarily on preserving the hinge posture.

### Source basis
- This rule was derived from the same hinge/posture logic used in deadlift and RDL patterns:
  - [ACE Deadlift](https://www.acefitness.org/resources/everyone/exercise-library/6/deadlift/)
  - [ACE Romanian Deadlift](https://www.acefitness.org/resources/everyone/exercise-library/317/romanian-deadlift/)

### Engineering note
- The app does not yet track row stroke path or scapular retraction quality.

---

## 6.21 Tricep Dips

- Family: `TRICEP_DIPS`
- Tier: `EXPERIMENTAL`
- Required landmarks: nose, shoulders, elbows, wrists, hips
- Metrics:
  - elbow angle

### Implemented rules
- If elbow angle `< 90°`:
  - cue: `Do not drop lower than about 90 degrees at the elbow.`
- Else if elbow angle `> 130°`:
  - cue: `Lower with more control so you reach a fuller dip range.`
- Else:
  - no cue

### Rationale
- The app attempts to keep depth within a moderate triceps-emphasis range and avoid both shallow reps and excessive depth.

### Source basis
- Dips are difficult to standardize from a front camera, but general coaching references often cue roughly 90° depth and controlled shoulder positioning:
  - [NASM Bench Dips](https://www.nasm.org/resource-center/exercise-library/bench-dips)
  - [WebMD Tricep Dips](https://www.webmd.com/fitness-exercise/how-to-do-tricep-dips)

### Engineering note
- This remains experimental because shoulder and torso orientation are hard to interpret reliably with front-camera occlusion.

---

## 6.22 Tricep Pushdown

- Family: `TRICEP_PUSHDOWN`
- Tier: `STRONG`
- Required landmarks: nose, shoulders, elbows, wrists, hips
- Metrics:
  - elbow angle
  - elbow horizontal drift relative to hip

### Implemented rules
- If elbow drift `> 0.16`:
  - cue: `Keep your elbows tucked closer to your sides.`
- Else if elbow angle `< 165°`:
  - cue: `Finish by straightening your elbows more at the bottom.`
- Else:
  - no cue

### Rationale
- The app coaches:
  - elbows staying tucked
  - stronger terminal extension

### Source basis
- Triceps pushdown guidance emphasizes elbows close to the body and full extension without losing arm position:
  - [ACE Triceps Pushdowns](https://www.acefitness.org/resources/everyone/exercise-library/185/triceps-pushdowns/)
  - [ACE Triceps Pressdown](https://www.acefitness.org/resources/everyone/exercise-library/3/triceps-pressdown/)
  - [Mayo Clinic Triceps Extension](https://www.mayoclinic.org/healthy-lifestyle/fitness/multimedia/triceps-extension/vid-20084691)

### Engineering note
- The `0.16` drift threshold is heuristic in normalized image space.

---

## 7. Exercises That Share the Same Rule Family

The current code uses 19 internal exercise families for 22 labels.

Shared families:

- `barbell biceps curl` + `hammer curl` -> `BICEPS_CURL`
- `bench press` + `decline bench press` + `incline bench press` -> `BENCH_PRESS`

Why this was done:

- the visible front-camera coaching signals are very similar
- the V3 prototype favors a maintainable catalog over overfitting tiny variants too early

---

## 8. Source Map by Exercise

This section is a short mapping from each user-facing exercise to the main source basis used in the current design.

| Exercise | Source basis |
| --- | --- |
| barbell biceps curl | ACE biceps curl form |
| bench press | bench press biomechanics paper + camera positioning paper |
| chest fly machine | ACE chest fly form |
| deadlift | ACE deadlift form + camera positioning paper |
| decline bench press | bench press biomechanics paper + camera positioning paper |
| hammer curl | ACE biceps curl form |
| hip thrust | hip thrust systematic review + ACE glute bridge pattern |
| incline bench press | bench press biomechanics paper + camera positioning paper |
| lat pulldown | ACE seated lat pulldown |
| lateral raises | ACE dumbbell lateral raise |
| leg extension | Mayo Clinic knee extension |
| leg raises | Cleveland Clinic / Verywell Fit leg raise guidance |
| plank | ACE front plank |
| pull up | ACE chin-up / pull-up guidance |
| push up | NASM push-up + camera positioning paper |
| romanian deadlift | ACE Romanian deadlift + ACE RDL vs deadlift |
| russian twist | ACE Russian twist |
| shoulder press | ACE seated shoulder press |
| squat | squat depth paper + camera positioning paper |
| t bar row | deadlift / RDL hinge guidance used as surrogate basis |
| tricep dips | NASM bench dips + WebMD tricep dips |
| tricep pushdown | ACE triceps pushdown / pressdown + Mayo triceps extension |

---

## 9. Limitations of the Current Rule Catalog

These are important.

### 9.1 Not all numeric thresholds come from literature
Many exact values in the current code are heuristic:

- `0.20` elbow drift
- `0.16` elbow drift
- `0.04` shoulder-height gap
- `0.08` valgus surrogate
- several angle cutoffs

They were selected as prototype-friendly decision boundaries, not validated clinical standards.

### 9.2 2D camera geometry is limited
The app currently reasons mostly from normalized 2D image-space landmarks.

That means depth, camera yaw, and occlusion can distort:

- elbow angle estimates
- torso angle estimates
- knee tracking surrogates

### 9.3 Equipment is not tracked directly
The app does not see:

- the bar
- cable handle
- machine lever
- bench path

So several rules use body surrogates instead of true external-load tracking.

### 9.4 Some exercises are intentionally conservative
Experimental exercises should be interpreted as:

- basic live guidance
- camera/setup feedback
- rough range checks

not as high-confidence biomechanical coaching.

---

## 10. What Should Be Improved Next

If this manual coaching system is expanded in a future version, the most valuable next improvements would be:

1. use `phase-aware` state machines for more exercises instead of single-frame checks
2. use `world landmarks` more aggressively where camera perspective is causing distortion
3. replace single-cue `when` chains with a real multi-candidate scoring system
4. calibrate thresholds on labeled validation videos
5. split shared families like `bench press / incline / decline` only after real validation data exists
6. add side-view or diagonal-view setup guidance per exercise

---

## 11. Reference Links

- MediaPipe Pose Landmarker Android:
  - [Google AI Edge Pose Landmarker](https://ai.google.dev/edge/mediapipe/solutions/vision/pose_landmarker/android)
- Camera-angle / occlusion limits:
  - [Evaluation of Smartphone Camera Positioning on AI Pose Estimation Accuracy for Exercise Detection](https://pubmed.ncbi.nlm.nih.gov/41813421/)
- Bench press:
  - [Muscle Activation in Traditional and Experimental Barbell Bench Press Exercise](https://pmc.ncbi.nlm.nih.gov/articles/PMC6835758/)
- Squat depth:
  - [Effect of Squat Depth on EMG Activity](https://pubmed.ncbi.nlm.nih.gov/23085977/)
- Push-up:
  - [NASM Push-Up Guide](https://www.nasm.org/resource-center/exercise-library/push-up)
- Leg extension:
  - [Mayo Clinic Knee Extension](https://www.mayoclinic.org/healthy-lifestyle/fitness/multimedia/knee-extension/vid-20084686)
- Biceps curl:
  - [ACE Seated Biceps Curl](https://www.acefitness.org/resources/everyone/exercise-library/44/seated-biceps-curl/)
- Lateral raise:
  - [ACE Dumbbell Lateral Raise](https://www.acefitness.org/exerciselibrary/26/dumbbell-lateral-raise)
- Shoulder press:
  - [ACE Seated Shoulder Press](https://www.acefitness.org/resources/everyone/exercise-library/186/seated-shoulder-press/)
- Plank:
  - [ACE Front Plank](https://www.acefitness.org/acefit/exercise-library-details/0/32/)
- Lat pulldown:
  - [ACE Seated Lat Pulldown](https://www.acefitness.org/resources/everyone/exercise-library/158/seated-lat-pulldown/)
- Deadlift:
  - [ACE Deadlift](https://www.acefitness.org/resources/everyone/exercise-library/6/deadlift/)
- Romanian deadlift:
  - [ACE Romanian Deadlift](https://www.acefitness.org/resources/everyone/exercise-library/317/romanian-deadlift/)
  - [ACE RDL vs Deadlift Article](https://www.acefitness.org/resources/pros/expert-articles/7963/what-is-the-difference-between-romanian-deadlift-vs-deadlift/)
- Russian twist:
  - [ACE Russian Twist](https://www.acefitness.org/resources/everyone/exercise-library/65/russian-twist/)
- Chest fly:
  - [ACE Lying Chest Fly](https://www.acefitness.org/resources/everyone/exercise-library/21/lying-chest-fly/)
  - [ACE Standing Chest Fly](https://www.acefitness.org/resources/everyone/exercise-library/160/standing-chest-fly/)
- Pull-up / chin-up:
  - [ACE Chin-Ups Technique Series](https://www.acefitness.org/education-and-resources/professional/prosource/february-2016/5799/ace-technique-series-chin-ups/)
  - [ACE Chin-Ups Exercise Library](https://www.acefitness.org/acefit/exercise-library-details/3/190/)
- Hip thrust:
  - [Barbell Hip Thrust Systematic Review](https://pmc.ncbi.nlm.nih.gov/articles/PMC6544005/)
  - [ACE Glute Bridge](https://www.acefitness.org/exerciselibrary/66/stability-ball-shoulder-glute-bridge)
- Triceps pushdown:
  - [ACE Triceps Pushdowns](https://www.acefitness.org/resources/everyone/exercise-library/185/triceps-pushdowns/)
  - [ACE Triceps Pressdown](https://www.acefitness.org/resources/everyone/exercise-library/3/triceps-pressdown/)
  - [Mayo Clinic Triceps Extension](https://www.mayoclinic.org/healthy-lifestyle/fitness/multimedia/triceps-extension/vid-20084691)
- Tricep dips:
  - [NASM Bench Dips](https://www.nasm.org/resource-center/exercise-library/bench-dips)
  - [WebMD Tricep Dips](https://www.webmd.com/fitness-exercise/how-to-do-tricep-dips)
- Leg raises:
  - [Cleveland Clinic Leg Lifts](https://health.clevelandclinic.org/how-to-do-leg-lifts)
  - [Verywell Fit Hanging Leg Raise](https://www.verywellfit.com/how-to-do-the-hanging-leg-raise-3498232)
