"""Fills a copy of the app database with made up workouts, for the Play Store screenshots.
Deletes the workouts already in it. Usage: python3 seed.py <database> <strings.xml with the exercise names>
Exercise ids, column order and the end date are hardcoded: check them after a schema change."""
import sqlite3, sys, random, re, datetime as dt, json
random.seed(7)
db = sys.argv[1]
strings_xml = open(sys.argv[2], encoding='utf-8').read()
def res(key):
    m = re.search(r'<string name="%s">(.*?)</string>' % re.escape(key), strings_xml, re.S)
    return m.group(1).replace("\\'", "'") if m else ''

c = sqlite3.connect(db)
for t in ['WorkoutAchievement', 'ExerciseRecord', 'WorkoutExercise', 'WorkoutRecord']:
    c.execute(f'delete from {t}')

# per-exercise (start weight, end weight, step, tare, barbellKey). Weight per dumbbell / per side
W = {
 9:(24,30,2,0,''), 4:(15,20,2.5,0,''), 8:(40,55,5,0,''), 110:(16,22,2,0,''), 108:(8,12,2,0,''),
 58:(0,10,2.5,0,''), 51:(10,15,2.5,10,'barbells_ez_curl_bar'),
 21:(0,7.5,2.5,0,''), 28:(26,32,2,0,''), 14:(20,30,2.5,20,'barbells_men_s_olympic_bar'), 45:(30,40,5,0,''),
 48:(12,16,2,0,''), 42:(50,65,5,0,''),
 67:(30,45,2.5,20,'barbells_men_s_olympic_bar'), 74:(0,0,1,0,''), 88:(24,30,2,0,''), 77:(60,80,5,0,''),
 81:(40,55,5,0,''), 73:(20,27.5,2.5,0,''), 89:(15,22.5,2.5,20,'barbells_men_s_olympic_bar'),
}
pes = c.execute('select programExerciseId,extProgramId,orderInProgram,extExerciseId,reps,rest,note,variation,variationResKey,supersetExercise,overriddenDurationBased,setTypes from ProgramExercise order by extProgramId,orderInProgram').fetchall()
ex = {r[0]: r for r in c.execute('select exerciseId,nameResKey,image,imageResKey,descriptionResKey,equipment,wearRepTrackable,firstPhase from Exercise')}

# schedule: Mon/Wed/Fri-ish over 10 weeks ending yesterday
end = dt.datetime(2026, 10, 30, 18, 30)
days = []
d = end
while d > end - dt.timedelta(days=70):
    days.append(d)
    d -= dt.timedelta(days=random.choice([2, 2, 2, 3]))
days = sorted(days)
N = len(days)

def rnd(x, step):
    return round(x / step) * step

workouts = []  # (wid, prog, volume, date)
history = {}  # exId -> list of (wid, sets[(reps, load)], volume)
best_streak = 0
def streak(dates):
    weeks = sorted({(x.isocalendar()[0], x.isocalendar()[1]) for x in dates})
    best = cur = 0; prev = None
    for y, w in weeks:
        dd = dt.date.fromisocalendar(y, w, 1)
        cur = cur + 1 if prev and (dd - prev).days == 7 else 1
        best = max(best, cur); prev = dd
    return best

weid = 1
for i, day in enumerate(days):
    wid = i + 1
    prog = (i % 3) + 1
    frac = i / max(1, N - 1)
    start = day.replace(hour=random.choice([7, 12, 18, 19]), minute=random.randint(0, 59))
    t = start
    wvol = 0.0
    hr = []
    cur = 78.0
    base = random.randint(110, 116)
    def sim(seconds, target, tau):
        global cur
        for _ in range(int(seconds)):
            cur += (target - cur) / tau
            hr.append(int(round(cur + random.uniform(-1.2, 1.2))))
    sim(240, 108, 60)  # warm up / setting up
    achievements = []
    prev_workouts = list(workouts)
    for pe in [p for p in pes if p[1] == prog]:
        peid, _, order, exid, reps, rest, note, var, varkey, sup, odb, stypes = pe
        e = ex[exid]
        nrep = [int(x) for x in reps.split(',')]
        st = [int(x) for x in stypes.split(',')]
        lo, hi, step, tare, bkey = W[exid]
        target = rnd(lo + (hi - lo) * frac + random.uniform(-0.4, 0.4) * step, step)
        rr, ww = [], []
        for k, (r, s) in enumerate(zip(nrep, st)):
            if s == 0:
                ww.append(rnd(target * 0.6, step)); rr.append(r + 4)
            else:
                drop = 1 if (k == len(nrep) - 1 and random.random() < 0.4) else 0
                rr.append(max(1, r + random.choice([0, 0, 0, 1]) - drop)); ww.append(target)
        c.execute('insert into WorkoutExercise values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)',
                  (weid, wid, peid, exid, res(e[1]), e[1], e[2], e[3], res(e[4]), e[4], e[5], order, reps, rest, note, var, varkey,
                   None, 0, odb, stypes, e[6], e[7]))
        heavy = 1.0 if exid in (67, 88, 14, 9, 110, 21) else 0.75
        restl = [int(x) for x in rest.split(',')]
        for k in range(len(rr)):
            peak = base + (46 if st[k] else 22) * heavy + random.uniform(-4, 4)
            sim(random.randint(35, 50), peak, 9)
            sim(restl[k] + random.randint(-5, 25), base + random.uniform(-3, 3), 22)
        sim(random.randint(60, 120), base, 30)  # moving to the next exercise
        t = start + dt.timedelta(seconds=len(hr) - 40)
        fmt = lambda v: ','.join(str(float(x)) for x in v)
        c.execute('insert into ExerciseRecord (extExerciseId,extWorkoutId,extWorkoutExerciseId,exerciseInWorkout,date,reps,weights,variation,variationResKey,rest,tare,barbellTypeResKey,overriddenDurationBased,setTypes,trackingResults) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)',
                  (exid, wid, weid, order, int(t.timestamp() * 1000), ','.join(map(str, rr)), fmt(ww), var, varkey, rest, float(tare), bkey or 'barbells_other', odb, stypes, json.dumps([None] * len(rr))))
        weid += 1
        eq = e[5]
        mult = 2 if eq in ('BARBELL', 'DUMBBELL') else 1
        def load(w):
            return w * 2 + tare if eq in ('BARBELL', 'DUMBBELL') else (w if eq == 'BODY_WEIGHT' else w + tare)
        sets = [(r, load(w)) for r, w, s in zip(rr, ww, st) if s != 0]
        vol = sum(tare * r + w * r * mult for r, w, s in zip(rr, ww, st) if s != 0)
        allvol = sum(tare * r + w * r * mult for r, w in zip(rr, ww))
        wvol += allvol
        hist = history.setdefault(exid, [])
        if hist:
            psets = [s for h in hist for s in h[1]]
            got = False
            hv = max(sets, key=lambda s: (s[1], s[0])); ph = max(s[1] for s in psets)
            if ph > 0.01 and hv[1] - ph > 0.01:
                achievements.append(('HEAVIEST_WEIGHT', exid, hv[1], ph, hv[0])); got = True
            orm = lambda ss: max([l * (1 + r / 30) for r, l in ss if r <= 12 and l > 0], default=None)
            o, po = orm(sets), orm(psets)
            if o and po and o - po > 0.01:
                achievements.append(('ESTIMATED_ONE_REP_MAX', exid, o, po, None)); got = True
            if not got:
                cands = []
                for r, l in sets:
                    pb = max([pr for pr, pl in psets if pl >= l - 0.01], default=None)
                    if pb is not None and r > pb: cands.append((l, r, pb))
                if cands:
                    l, r, pb = max(cands)
                    achievements.append(('REP_RECORD', exid, r, pb, l))
            pv = max(h[2] for h in hist)
            if pv > 0.01 and vol - pv > 0.01:
                achievements.append(('EXERCISE_VOLUME', exid, vol, pv, None))
        hist.append((wid, sets, vol))
    sim(120, 95, 40)
    dur = len(hr)
    cal = 4.5 * 78 * dur / 3600
    c.execute('insert into WorkoutRecord (workoutId,extProgramId,startDate,intensity,intensityPercent,durationSeconds,volume,activeTimeSeconds,calories,workoutModifications,healthRecordId,maxHeartRate,avgHeartRate,minHeartRate,heartRates,watchOffsetSeconds) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)',
              (wid, prog, int(start.timestamp() * 1000), 'NORMAL_INTENSITY', 50.0, dur, wvol, int(dur * 0.3), cal, '', None,
               max(hr), int(sum(hr) / len(hr)), min(hr), ','.join(map(str, hr)), 0))
    # whole workout achievements (volume in app's WorkoutRecord.volume)
    if wvol > 0:
        bv = max([w[2] for w in prev_workouts], default=None)
        bpv = max([w[2] for w in prev_workouts if w[1] == prog], default=None)
        if bv and wvol - bv > 0.01: achievements.append(('WORKOUT_VOLUME', None, wvol, bv, None))
        elif bpv and wvol - bpv > 0.01: achievements.append(('PROGRAM_VOLUME', None, wvol, bpv, None))
    cnt = len(prev_workouts) + 1
    if cnt in (1, 10, 25, 50): achievements.append(('WORKOUT_COUNT', None, cnt, None, None))
    pl = sum(w[2] for w in prev_workouts)
    ms = [m for m in (1000, 10000, 50000, 100000, 250000) if pl < m <= pl + wvol]
    if ms: achievements.append(('LIFETIME_VOLUME', None, ms[-1], None, None))
    ps = streak([w[3] for w in prev_workouts]); ns = streak([w[3] for w in prev_workouts] + [start])
    if ns > ps and ns >= 2: achievements.append(('LONGEST_STREAK', None, ns, ps, None))
    for a in achievements:
        c.execute('insert into WorkoutAchievement (extWorkoutId,type,extExerciseId,value,previousValue,secondaryValue) values (?,?,?,?,?,?)',
                  (wid, a[0], a[1], float(a[2]), None if a[3] is None else float(a[3]), None if a[4] is None else float(a[4])))
    workouts.append((wid, prog, wvol, start))

c.execute('update plan set currentProgram=?', (N % 3,))
c.commit()
print(N, 'workouts; last achievements:', c.execute('select type,count(*) from WorkoutAchievement group by type').fetchall())
print(c.execute('select workoutId, extProgramId, datetime(startDate/1000,"unixepoch"), durationSeconds, volume from WorkoutRecord order by workoutId desc limit 4').fetchall())

# last leg day: squat was replaced with leg press -> the app suggests it again next time
wl = c.execute('select max(workoutId) from WorkoutRecord where extProgramId=3').fetchone()[0]
sq_we, sq_order = c.execute('select workoutExerciseId, orderInProgram from WorkoutExercise where extWorkoutId=? and extExerciseId=67', (wl,)).fetchone()
sq_date = c.execute('select date from ExerciseRecord where extWorkoutId=? and extExerciseId=67', (wl,)).fetchone()[0]
c.execute('delete from ExerciseRecord where extWorkoutId=? and extExerciseId=67', (wl,))
c.execute('delete from WorkoutAchievement where extWorkoutId=? and extExerciseId=67', (wl,))
e = ex[80]
lp_we = c.execute('select max(workoutExerciseId)+1 from WorkoutExercise').fetchone()[0]
c.execute('insert into WorkoutExercise values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)',
          (lp_we, wl, None, 80, res(e[1]), e[1], e[2], e[3], res(e[4]), e[4], e[5], sq_order, '10,10,10,10', '120,120,120,120', '', '', '',
           None, 0, 0, '1,1,1,1', e[6], e[7]))
c.execute('insert into ExerciseRecord (extExerciseId,extWorkoutId,extWorkoutExerciseId,exerciseInWorkout,date,reps,weights,variation,variationResKey,rest,tare,barbellTypeResKey,overriddenDurationBased,setTypes,trackingResults) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)',
          (80, wl, lp_we, sq_order, sq_date, '10,10,10,9', '140.0,140.0,140.0,140.0', '', '', '120,120,120,120', 0.0, 'barbells_other', 0, '1,1,1,1', json.dumps([None]*4)))
mod = '/<mod_separator>/'.join(['EXERCISE_REPLACED', '14', '67', str(sq_we), str(lp_we), '80'])
c.execute('update WorkoutRecord set workoutModifications=? where workoutId=?', (mod, wl))
c.commit()
print('replacement in workout', wl)
