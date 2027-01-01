"""Play Store assets for Elevate Fitness: phone, tablet, foldable and desktop screenshots and the
feature graphic. Renders HTML with headless Chrome.
Usage: python3 compose.py [raw_dir] [out_dir] [only the names that contain this, e.g. foldable]"""
import os, subprocess, sys
HERE = os.path.dirname(os.path.abspath(__file__))
RAW = os.path.abspath(sys.argv[1]) if len(sys.argv) > 1 else f'{HERE}/raw'
OUT = os.path.abspath(sys.argv[2]) if len(sys.argv) > 2 else f'{HERE}/out'
ONLY = sys.argv[3] if len(sys.argv) > 3 else ''
HTML = f'{OUT}/html'
os.makedirs(HTML, exist_ok=True)
ICON = f'{os.path.dirname(HERE)}/app/src/main/ic_launcher-playstore.png'

FONT = ('<link href="https://fonts.googleapis.com/css2?family=Plus+Jakarta+Sans:wght@500;600;700;800'
        '&display=block" rel="stylesheet">')

def img(name):
    return f'file://{RAW}/{name}.png'

# ---------- device frames ----------
def phone(name, w, style='', dark_bg=False, extra=''):
    """Phone frame of width w (px). Screenshot aspect 1080x2424."""
    pad = round(w * 0.018)
    r_out = round(w * 0.105)
    ring = 'rgba(255,255,255,.14)' if dark_bg else 'rgba(0,0,0,.06)'
    return (f'<div class="dev" style="width:{w}px;padding:{pad}px;border-radius:{r_out}px;'
            f'box-shadow:0 0 0 2px {ring},0 30px 70px rgba(0,0,0,{.5 if dark_bg else .22});{style}" {extra}>'
            f'<img src="{img(name)}" style="border-radius:{r_out - pad}px"></div>')

def slab(name, w, style='', dark_bg=False, radius=0.035):
    """Tablet / unfolded foldable frame."""
    pad = round(w * 0.012)
    r_out = round(w * radius)
    ring = 'rgba(255,255,255,.14)' if dark_bg else 'rgba(0,0,0,.06)'
    return (f'<div class="dev" style="width:{w}px;padding:{pad}px;border-radius:{r_out}px;'
            f'box-shadow:0 0 0 2px {ring},0 30px 70px rgba(0,0,0,{.5 if dark_bg else .2});{style}">'
            f'<img src="{img(name)}" style="border-radius:{r_out - pad}px"></div>')

def watch(name, w, style='', dark_bg=False):
    """Round Wear OS watch: case, bezel ring and crown."""
    pad = round(w * 0.07)
    crown = (f'<div style="position:absolute;right:{-round(w*0.035)}px;top:{round(w*0.40)}px;width:{round(w*0.06)}px;'
             f'height:{round(w*0.2)}px;border-radius:{round(w*0.03)}px;background:#2b2e35"></div>')
    return (f'<div class="dev" style="width:{w}px;height:{w}px;padding:{pad}px;border-radius:50%;background:#16181d;'
            f'box-shadow:inset 0 0 0 {max(2, round(w*0.012))}px #3a3e46,0 0 0 2px {"rgba(255,255,255,.12)" if dark_bg else "rgba(0,0,0,.06)"},'
            f'0 26px 60px rgba(0,0,0,{.55 if dark_bg else .25});{style}">{crown}'
            f'<img src="{img(name)}" style="border-radius:50%;background:#000;position:relative"></div>')

def page(w, h, bg, fg, body, scale=1.0):
    return f"""<!doctype html><html><head><meta charset="utf-8">{FONT}<style>
*{{margin:0;padding:0;box-sizing:border-box}}
html,body{{width:{w}px;height:{h}px;overflow:hidden}}
body{{font-family:'Plus Jakarta Sans',sans-serif;background:{bg};color:{fg};position:relative}}
.dev{{position:absolute;background:#0c0d10}}
.dev img{{display:block;width:100%}}
h1{{font-size:{round(84*scale)}px;line-height:1.06;font-weight:800;letter-spacing:{-2*scale:.1f}px;text-wrap:balance}}
p{{margin-top:{round(24*scale)}px;font-size:{round(37*scale)}px;line-height:1.38;font-weight:500;opacity:.72;text-wrap:balance}}
.txt{{position:absolute}}
</style></head><body>{body}</body></html>"""

def render(name, html, w, h, folder='.'):
    if ONLY not in name: return
    path = f'{HTML}/{name}.html'
    open(path, 'w').write(html)
    out = os.path.normpath(f'{OUT}/{folder}/{name}.png')
    os.makedirs(os.path.dirname(out), exist_ok=True)
    subprocess.run(['google-chrome', '--headless=new', '--disable-gpu', '--hide-scrollbars',
                    '--allow-file-access-from-files', f'--window-size={w},{h}', '--force-device-scale-factor=1',
                    '--virtual-time-budget=8000', f'--screenshot={out}', f'file://{path}'],
                   check=True, capture_output=True)
    # Play does not accept alpha; also enforce exact size
    subprocess.run(['convert', out, '-background', 'white', '-alpha', 'remove', '-alpha', 'off',
                    '-resize', f'{w}x{h}!', out], check=True)
    print('wrote', out)

# ---------- phone screenshots (1080x1920) ----------
W, H = 1080, 1920

def text_block(title, sub, style, align='center'):
    return f'<div class="txt" style="{style};text-align:{align}"><h1>{title}</h1><p>{sub}</p></div>'

PHONE = []

# 1. smart suggestions: text top-left, phone pushed right and bleeding off the bottom
PHONE.append(('1_smart', '#1F1828', '#F3ECFA', True, lambda t, s: (
    text_block(t, s, 'left:84px;right:150px;top:120px', 'left') +
    phone('p_workout', 860, 'left:150px;top:600px', dark_bg=True) +
    watch('watch_skip_suggestion', 400, 'left:40px;top:1490px;z-index:2', dark_bg=True))))

# 2. achievements + heart rate: two overlapping phones, fully visible
PHONE.append(('2_achievements', '#E4EEDF', '#16301A', False, lambda t, s: (
    text_block(t, s, 'left:80px;right:80px;top:110px') +
    phone('g_recap2', 500, 'left:500px;top:640px;transform:rotate(4deg)') +
    phone('g_recap', 540, 'left:70px;top:560px;transform:rotate(-3deg)'))))

# 3. rest timer: phone comes down from the top, text at the bottom
PHONE.append(('3_rest', '#D8EBEC', '#0D3034', False, lambda t, s: (
    phone('t_rest', 800, 'left:140px;top:-400px') +
    text_block(t, s, 'left:80px;right:80px;bottom:120px'))))

# 4. themes: three phones fanned out
PHONE.append(('4_themes', '#F1EEE9', '#211E1A', False, lambda t, s: (
    text_block(t, s, 'left:80px;right:80px;top:110px') +
    phone('g_home', 440, 'left:30px;top:700px;transform:rotate(-8deg)') +
    phone('o_history', 440, 'left:610px;top:700px;transform:rotate(8deg)', dark_bg=True) +
    phone('p_workout', 470, 'left:305px;top:610px;z-index:2', dark_bg=True))))

# 5. history (dark): phone left-aligned, bleeding off the left and bottom; text on the top right
PHONE.append(('5_history', '#261B15', '#FBEADF', True, lambda t, s: (
    text_block(t, s, 'left:90px;right:90px;top:110px', 'right') +
    phone('o_history', 860, 'left:-60px;top:560px', dark_bg=True))))

# 6. Wear OS smart rest: watches on a diagonal
PHONE.append(('6_wear', '#14171C', '#ECEFF4', True, lambda t, s: (
    text_block(t, s, 'left:80px;right:80px;top:110px') +
    watch('watch_workout', 330, 'left:670px;top:590px', dark_bg=True) +
    watch('watch_not_yet_recovered', 520, 'left:70px;top:820px', dark_bg=True) +
    watch('watch_rest_recovered', 520, 'left:490px;top:1250px', dark_bg=True))))

# 7. foldable: unfolded device, list and detail side by side
PHONE.append(('7_foldable', '#F5E4EB', '#3A1326', False, lambda t, s: (
    text_block(t, s, 'left:80px;right:80px;top:120px') +
    slab('fold_x', 980, 'left:50px;top:620px', radius=0.05))))

# 8. plan generator: phone tilted, bleeding off the right
PHONE.append(('8_generate', '#E2E7F5', '#17203E', False, lambda t, s: (
    text_block(t, s, 'left:84px;right:240px;top:120px', 'left') +
    phone('generate', 760, 'left:330px;top:560px;transform:rotate(6deg)'))))

# 9. AI coach: phone centred, bleeding off the bottom
PHONE.append(('9_ai_coach', '#ECE5F6', '#2A1B4A', False, lambda t, s: (
    text_block(t, s, 'left:80px;right:80px;top:110px') +
    phone('ai_recap', 840, 'left:120px;top:570px'))))

# ---------- tablet screenshots (2560x1440, 16:9) ----------
TW, TH = 2560, 1440
TABLET = []
TABLET.append(('1_workout', '#E2E7F5', '#17203E', False, lambda t, s: (
    text_block(t, s, 'left:150px;width:720px;top:50%;transform:translateY(-50%)', 'left') +
    slab('tab_workout', 1580, 'left:900px;top:215px'))))
TABLET.append(('2_recap', '#1A2119', '#E7F1E4', True, lambda t, s: (
    text_block(t, s, 'left:300px;right:300px;top:100px') +
    slab('tab_recap', 1800, 'left:380px;top:420px', dark_bg=True))))
TABLET.append(('3_stats', '#E9EEF0', '#13262A', False, lambda t, s: (
    slab('tab_stats', 1560, 'left:80px;top:200px') +
    text_block(t, s, 'left:1760px;right:130px;top:50%;transform:translateY(-50%)', 'left'))))
TABLET.append(('4_foldable', '#F5E4EB', '#3A1326', False, lambda t, s: (
    text_block(t, s, 'left:150px;width:760px;top:50%;transform:translateY(-50%)', 'left') +
    slab('fold_x', 1180, 'left:1150px;top:130px', radius=0.05))))

# ---------- foldables (Play wants 1:1 and 4:3 unfolded and 10:16 folded, sides of 960-3840 px) ----------
def tabletop(name, sw, sh, w, style='', lean=14, base=52, persp=3.2):
    """Half-folded device standing like a laptop, from a screenshot of sw x sh folded in the middle."""
    half = round(w * sh / sw / 2)
    pad, r = round(w * .016), round(w * .05)
    top = 'border-radius:%dpx %dpx 0 0;transform-origin:50%% 100%%;transform:rotateX(%sdeg)' % (r, r, lean)
    bottom = 'top:%dpx;border-radius:0 0 %dpx %dpx;transform-origin:50%% 0;transform:rotateX(%sdeg)' % (half, r, r, base)
    def part(css, pos, padding, edge, inner, light):
        return (f'<div style="position:absolute;left:0;width:{w}px;height:{half}px;background:#0c0d10;padding:{padding};'
                f'box-shadow:inset 0 0 0 2px rgba(255,255,255,.16),{edge};{css}">'
                f'<div style="width:100%;height:100%;border-radius:{inner};'
                f'background:{light},url({img(name)}) {pos}/100% auto no-repeat"></div></div>')
    i = r - pad
    return (f'<div style="position:absolute;width:{w}px;height:{half * 2}px;perspective:{round(w * persp)}px;perspective-origin:50% -10%;{style}">'
            f'<div style="position:absolute;left:-4%;width:108%;top:{half + round(half * .25)}px;height:{round(half * .75)}px;'
            f'background:radial-gradient(closest-side,rgba(0,0,0,.6),transparent);filter:blur(24px)"></div>'
            + part(bottom, '0 100%', f'0 {pad}px {pad}px', f'0 {round(w * .014)}px 0 #2b2d33,0 {round(w * .05)}px 60px rgba(0,0,0,.5)', f'0 0 {i}px {i}px',
                   'linear-gradient(rgba(0,0,0,.45),rgba(255,255,255,.05) 22%,rgba(255,255,255,.07)) 0 0/100% 100%')
            + part(top, '0 0', f'{pad}px {pad}px 0', '0 0 90px rgba(255,255,255,.05)', f'{i}px {i}px 0 0',
                   'linear-gradient(transparent 80%,rgba(0,0,0,.35)) 0 0/100% 100%')
            + f'<div style="position:absolute;left:0;top:{half - 2}px;width:{w}px;height:4px;background:#000;opacity:.7"></div></div>')

FOLD = []
# 1. half-folded on a table, for a large foldable
FOLD.append(('1_tabletop_4x3', 2400, 1800, 1.12, 'radial-gradient(circle at 50% 62%,#4A3560,#1B1424 68%)', '#F5EDFC', lambda t, s: (
    text_block(t, s, 'left:200px;right:200px;top:110px') +
    tabletop('f_tabletop', 2152, 2076, 1480, 'left:460px;top:400px', lean=6, base=58))))
# 2. the same on a flip phone
FOLD.append(('2_flip_10x16', 1200, 1920, 1.0, 'radial-gradient(circle at 50% 66%,#574070,#1B1424 70%)', '#F5EDFC', lambda t, s: (
    text_block(t, s, 'left:90px;right:90px;top:110px') +
    tabletop('f_flip', 1080, 2520, 540, 'left:330px;top:440px', lean=8, base=50, persp=3.6))))
# 3. unfolded, 1:1
FOLD.append(('3_history_1x1', 2160, 2160, 1.12, '#F7DDE4', '#3A1326', lambda t, s: (
    text_block(t, s, 'left:160px;right:160px;top:120px') +
    slab('f_hist', 1500, 'left:330px;top:500px', radius=.05))))
# 4. unfolded, 4:3, next to the same workout on the outer screen
FOLD.append(('4_continue_4x3', 2400, 1800, 1.12, '#E6DDF4', '#271A3D', lambda t, s: (
    text_block(t, s, 'left:160px;right:160px;top:100px') +
    slab('f_unfolded', 1240, 'left:150px;top:445px', radius=.05) +
    phone('f_folded', 560, 'left:1690px;top:473px') +
    '<svg style="position:absolute;left:1465px;top:1035px" width="150" height="100" viewBox="0 0 150 100" fill="none" '
    'stroke="#6B4E9B" stroke-width="14" stroke-linecap="round" stroke-linejoin="round"><path d="M12 50H138M104 16L138 50L104 84M46 16L12 50L46 84"/></svg>')))
# 5. outer screen, 10:16
FOLD.append(('5_folded_10x16', 1200, 1920, 1.0, '#211A2C', '#F3ECFA', lambda t, s: (
    text_block(t, s, 'left:90px;right:90px;top:110px') +
    phone('f_folded', 760, 'left:220px;top:500px', dark_bg=True))))
# 6. the divider, dragged: the handle is drawn larger, over the one of the app
FOLD.append(('6_panes_16x10', 2560, 1600, 1.15, '#3B1226', '#FDE8EF', lambda t, s: (
    text_block(t, s, 'left:150px;width:760px;top:50%;transform:translateY(-50%)', 'left') +
    slab('f_hist_l', 1380, 'left:1010px;top:85px', dark_bg=True, radius=.05) +
    '<div style="position:absolute;left:1752px;top:745px;width:200px;height:84px;border-radius:42px;background:#FDE8EF;'
    'box-shadow:0 16px 50px rgba(0,0,0,.45);display:flex;align-items:center;justify-content:center">'
    '<svg width="150" height="43" viewBox="0 0 210 60" fill="none" stroke="#8A4A5E" stroke-width="10" stroke-linecap="round" '
    'stroke-linejoin="round"><path d="M70 30H8M30 8L8 30L30 52M140 30H202M180 8L202 30L180 52"/><path stroke-width="14" d="M105 6V54"/></svg></div>')))
# 7. picture-in-picture, over a made up app
def any_app(w, style):
    def bar(x, y, bw, h, c='rgba(255,255,255,.10)', r=14):
        return f'<div style="position:absolute;left:{x}px;top:{y}px;width:{bw}px;height:{h}px;border-radius:{r}px;background:{c}"></div>'
    b = bar(50, 90, 300, 40, r=20) + bar(w - 130, 78, 64, 64, r=32)
    for i in range(4):
        y = 200 + i * 290
        b += bar(50, y, 210, 210, 'rgba(160,190,255,.16)', 34) + bar(300, y + 24, w - 430, 34) + bar(300, y + 86, w - 400, 24) + bar(300, y + 130, w - 520, 24)
    return (f'<div class="dev" style="width:{w}px;height:{round(w * 2.24)}px;border-radius:84px;background:#151B2B;'
            f'border:14px solid #0c0d10;box-shadow:0 0 0 2px rgba(255,255,255,.14),0 30px 70px rgba(0,0,0,.5);{style}">{b}</div>')
FOLD.append(('7_small_window_10x16', 1200, 1920, 1.0, '#26324F', '#EAF0FF', lambda t, s: (
    text_block(t, s, 'left:90px;right:90px;top:110px') + any_app(760, 'left:140px;top:520px') +
    f'<img src="{img("f_pip")}" style="position:absolute;left:470px;top:1180px;width:650px;border-radius:52px;'
    'box-shadow:0 0 0 3px rgba(255,255,255,.22),0 40px 90px rgba(0,0,0,.6)">')))

# ---------- desktop (16:9, sides of 1080-7680 px) ----------
DW, DH = 2560, 1440
def laptop(name, w, style=''):
    pad = round(w * .012)
    return (f'<div style="position:absolute;width:{w}px;{style}"><div style="padding:{pad}px {pad}px {pad}px;border-radius:{pad * 2}px {pad * 2}px 0 0;background:#0c0d10;'
            f'box-shadow:0 0 0 2px rgba(255,255,255,.14)"><img src="{img(name)}" style="display:block;width:100%;border-radius:{pad}px {pad}px 0 0"></div>'
            f'<div style="position:relative;left:-6%;width:112%;height:{round(w * .018)}px;background:linear-gradient(#C9CDD6,#7D828E);'
            f'border-radius:4px 4px {round(w * .02)}px {round(w * .02)}px;box-shadow:0 30px 60px rgba(0,0,0,.35)">'
            f'<div style="margin:auto;width:13%;height:45%;background:#8D929E;border-radius:0 0 12px 12px"></div></div></div>')

def window(name, w, style=''):
    return (f'<div style="position:absolute;width:{w}px;border-radius:22px;overflow:hidden;box-shadow:0 0 0 1px rgba(0,0,0,.12),'
            f'0 30px 80px rgba(20,30,60,.35);{style}"><img src="{img(name)}" style="display:block;width:100%"></div>')

def keys(combo, label):
    caps = '<span style="opacity:.5;margin:0 12px;font-size:32px;font-weight:700">+</span>'.join(
        f'<span style="display:inline-block;min-width:78px;text-align:center;padding:17px 24px;font-size:31px;font-weight:700;border-radius:16px;'
        f'color:#1A2340;background:linear-gradient(#fff,#E3E8F6);box-shadow:0 7px 0 #9AA5C6,0 16px 26px rgba(0,0,0,.4)">{k}</span>' for k in combo)
    return (f'<div style="display:flex;align-items:center;justify-content:space-between;height:106px"><span style="white-space:nowrap">{caps}</span>'
            f'<span style="font-size:33px;font-weight:600;opacity:.9">{label}</span></div>')

DESKTOP = []
DESKTOP.append(('1_workout', 'radial-gradient(circle at 50% 70%,#31477F,#111729 70%)', '#EAF0FF', lambda t, s: (
    text_block(t, s, 'left:200px;right:200px;top:80px') + laptop('d_workout', 1750, 'left:405px;top:345px'))))
DESKTOP.append(('2_windows', '#DCE3F6', '#17203E', lambda t, s: (
    text_block(t, s, 'left:200px;right:200px;top:80px') + laptop('d_windows', 1750, 'left:405px;top:345px'))))
DESKTOP.append(('3_keyboard', '#151C33', '#EAF0FF', lambda t, s: (
    window('d_workout_window', 1750, 'left:1290px;top:228px') +
    f'<div class="txt" style="left:130px;width:1010px;top:50%;transform:translateY(-50%)"><h1>{t}</h1><p>{s}</p><div style="margin-top:56px">' +
    keys(['Ctrl', 'Enter'], 'Complete the set') + keys(['Ctrl', 'Page Down'], 'Next exercise') + keys(['Space'], 'Play or pause music') +
    keys(['Ctrl', 'Shift', 'N'], 'New window') + keys(['F11'], 'Full screen') + '</div></div>')))
DESKTOP.append(('4_any_size', '#E3EEE6', '#16301F', lambda t, s: (
    text_block(t, s, 'left:200px;right:200px;top:80px') +
    window('d_stats_large', 1560, 'left:130px;top:400px') + window('d_stats_medium', 980, 'left:1090px;top:560px') +
    window('d_stats_small', 470, 'left:1960px;top:470px'))))
DESKTOP.append(('5_history', '#F3E3EA', '#3A1326', lambda t, s: (
    text_block(t, s, 'left:200px;right:200px;top:80px') + laptop('d_history', 1750, 'left:405px;top:345px'))))

COPY = {
 'en': {
  'foldable': {
   '1_tabletop_4x3': ('Fold it, set it down, lift', 'In tabletop mode your exercises stay on top, with the timer and controls below'),
   '2_flip_10x16': ('Stands by while you train', 'Half-fold your phone: the exercise above, the controls below'),
   '3_history_1x1': ('Unfold the full picture', 'Your year of training next to the recap of each workout'),
   '4_continue_4x3': ('Fold, unfold, keep lifting', 'Your workout moves between the big screen and the outer one without losing its place'),
   '5_folded_10x16': ('All you need, even when folded', 'Exercise, rest timer and next set on the outer screen'),
   '6_panes_16x10': ('Your screen, your split', 'Drag the divider to give more space to what matters to you'),
   '7_small_window_10x16': ('Keep your rest in sight', 'The timer floats in a small window while you use other apps'),
  },
  'desktop': {
   '1_workout': ('Your workout, on the big screen', 'Exercises, rest timer and sets, all in one view'),
   '2_windows': ('Open more than one window', 'Follow your workout in one and look back at your history in another'),
   '3_keyboard': ('Hands on the keyboard', 'Shortcuts to get through a workout without the mouse'),
   '4_any_size': ('At home in any window', 'The layout adapts as you resize it'),
   '5_history': ('Every workout in detail', 'Records, heart rate and progress next to your full history'),
  },
  'phone': {
   '1_smart': ('Tailored smart suggestions', 'Reps, weights and exercise swaps are suggested based on how you train, on your phone and your watch'),
   '2_achievements': ('Celebrate every PR', 'Get records, milestones and heart rate insights after each workout'),
   '3_rest': ('Rest timers that keep you moving', 'Complete a set and the countdown starts on its own'),
   '4_themes': ('Your colours, light or dark', 'Material You theming that follows your wallpaper'),
   '5_history': ('Consistency at a glance', 'A full year of training on one screen'),
   '6_wear': ('Smart rest on your wrist', 'Your watch reads your heart rate and tells you when you have recovered for the next set'),
   '7_foldable': ('Made for foldables', 'Lists and details side by side when you unfold'),
   '8_generate': ('A plan built around you', 'Pick a goal and a split and get a full plan in seconds'),
   '9_ai_coach': ('A private AI coach', 'Gemini Nano sums up each workout on your device. Nothing is sent online. Supported devices only'),
  },
  'tablet': {
   '1_workout': ('Your whole workout at a glance', 'Every exercise on one side, your sets and smart suggestions on the other'),
   '2_recap': ('Review every session', 'Personal records, volume and heart rate for each workout'),
   '3_stats': ('Progress on a bigger canvas', 'Volume, streaks and calories for any period'),
   '4_foldable': ('Built for foldables, too', 'An adaptive layout that makes use of every pixel'),
  },
  'feature': ('Elevate Fitness', 'A Material 3 Expressive gym tracker for phone, tablet and Wear OS.'),
 },
}

def feature(lang, title, tagline):
    w, h = 1024, 500
    body = f"""
<div class="txt" style="left:64px;width:470px;top:50%;transform:translateY(-50%)">
  <div style="display:flex;align-items:center;gap:20px">
    <div style="width:92px;height:92px;flex:none;border-radius:26px;background:#fff url(file://{ICON}) center/86% no-repeat;
      box-shadow:0 8px 24px rgba(0,0,0,.18)"></div>
    <div style="font-size:48px;font-weight:800;letter-spacing:-1.2px;line-height:1.02">{title}</div>
  </div>
  <div style="margin-top:26px;font-size:25px;line-height:1.4;font-weight:500;opacity:.75">{tagline}</div>
</div>
{phone('g_recap', 230, 'left:590px;top:70px;transform:rotate(-7deg)')}
{phone('p_workout', 240, 'left:760px;top:40px;transform:rotate(6deg)', dark_bg=False)}
{watch('watch_workout', 185, 'left:545px;top:290px;z-index:2')}
"""
    render(f'{lang}_feature_graphic', page(w, h, '#E6EAF4', '#141B33', body, 0.4), w, h)

for lang, c in COPY.items():
    for key, bg, fg, dark, fn in PHONE:
        t, s = c['phone'][key]
        render(f'{lang}_phone_{key}', page(W, H, bg, fg, fn(t, s)), W, H, 'phone')
    for key, bg, fg, dark, fn in TABLET:
        t, s = c['tablet'][key]
        render(f'{lang}_tablet_{key}', page(TW, TH, bg, fg, fn(t, s), 1.15), TW, TH, 'tablet')
    for key, w, h, scale, bg, fg, fn in FOLD:
        t, s = c['foldable'][key]
        render(f'{lang}_foldable_{key}', page(w, h, bg, fg, fn(t, s), scale), w, h, 'foldable_graphics')
    for key, bg, fg, fn in DESKTOP:
        t, s = c['desktop'][key]
        render(f'{lang}_desktop_{key}', page(DW, DH, bg, fg, fn(t, s), 1.05), DW, DH, 'desktop_graphics')
    feature(lang, *c['feature'])
