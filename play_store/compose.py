"""Play Store assets for Elevate Fitness: phone + tablet screenshots and the feature graphic.
Renders HTML with headless Chrome. Usage: python3 compose.py [raw_dir] [out_dir]"""
import os, subprocess, sys
HERE = os.path.dirname(os.path.abspath(__file__))
RAW = os.path.abspath(sys.argv[1]) if len(sys.argv) > 1 else f'{HERE}/raw'
OUT = os.path.abspath(sys.argv[2]) if len(sys.argv) > 2 else f'{HERE}/out'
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

COPY = {
 'en': {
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
    feature(lang, *c['feature'])
