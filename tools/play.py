"""Plays the game by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
The moves made are read back from the app's own save, so a touch that only looks right does not pass.
What lies where is read from what the game tells a screen reader; which card goes on which, and which cards lie open, is worked out here again.
"""
import re, subprocess, sys, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.oreurak.debug"; D = 2.625
OUT.mkdir(parents=True, exist_ok=True)

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true")
def steps(): m = re.search(r'name="log">([^<]*)<', save()); return [s for s in (m[1] if m else "").split(",") if s]
def number(): m = re.search(r'name="trail" value="(\d+)"', save()); return int(m[1]) if m else 1
def screen(tries=3):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the game: it is told to wait, and the screen is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m or not tries: return xml
    x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1)
    return screen(tries - 1)
def drag(a, b, ms=260): sh(f"input swipe {int(a[0])} {int(a[1])} {int(b[0])} {int(b[1])} {ms}"); time.sleep(.5)
def tap(p): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(.7)
def check(ok, what, seconds=6):
    """ok may be a function: it is then asked again for a few seconds. The game writes its save a moment after the screen shows the change,
    and on a slow emulator that moment can outlast the pause after a tap."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.5); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok: shot("failed"); raise SystemExit(what)
def wait(f, seconds=4):
    """What f gives, asked again for a few seconds while it gives nothing: the save and the screen reader's tree both lag a little behind a touch."""
    end = time.time() + seconds; v = f()
    while not v and time.time() < end: time.sleep(.5); v = f()
    return v
def press(p, done, what, seconds=8):
    """Taps p and waits for done. The emulator now and then loses a tap while the game is still warming up: it is then tapped once more, and that is said."""
    tap(p)
    if not wait(done, seconds): print("a second tap for:", what, flush=True); tap(p)
    check(done, what, seconds)
BULB = "하나 걸어 주기"; W = 1080; bar, gap = 60 * D, 20 * D; top, low = 128, 63
def measure(xml):
    """Where things are is taken from the game's own screen: the bars of the emulator are not always there, and then everything lies a little lower."""
    global top, low, H, bulb, again
    b = re.search(rf'content-desc="{BULB}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml); t = re.search(r'text="\d+번째 [^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if b and t and abs((int(b[1]) + int(b[3])) / 2 - (W - 40 * D)) < 4:
        low = round(2400 - 30 * D - (int(b[2]) + int(b[4])) / 2); top = round((int(t[2]) + int(t[4])) / 2 - 30 * D)
    H = 2400 - top - low; bulb = (W - 16 * D - 24 * D, 2400 - low - 30 * D); again = (bulb[0] - 48 * D, bulb[1])
    print("bars", top, low, flush=True)
def start(n=None):
    sh(f"am force-stop {PKG}")
    if n:
        xml = f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="trail" value="{n}" /></map>'
        subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/play.xml'"], input=xml.encode(), check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.oreurak.ui.MainActivity"); began = time.time()
    while "번째 산길" not in screen():
        if time.time() - began > 40: check(False, "the game came up")
    time.sleep(1); measure(screen())

adb("install", "-r", DEBUG)
sh("settings put global hide_error_dialogs 1")  # dialogs about other apps of the emulator would cover the game
sh("cmd overlay enable com.android.internal.systemui.navbar.gestural || true"); time.sleep(3)
def settle(limit=90):
    """For a minute or so after the emulator says it is up it is still busy starting its own apps, and a touch or a save can then come seconds late.
    The game is started once the processors are mostly idle; after `limit` seconds it is started anyway. How idle they were is said either way."""
    def idle():
        try: a = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]; time.sleep(2); b = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]
        except (ValueError, subprocess.CalledProcessError): return None
        d = [y - x for x, y in zip(a, b)]; return d[3] / max(1, sum(d))
    began = time.time(); share = idle()
    while share is not None and share < .6 and time.time() - began < limit: time.sleep(3); share = idle()
    print("how busy the emulator is could not be read" if share is None else f"the emulator was {share:.0%} idle after {time.time() - began:.0f} s", flush=True)
settle(); start()



def find(words, xml=None):
    """The middle of the thing on the screen that says exactly these words, or None."""
    m = re.search(rf'(?:text|content-desc)="{re.escape(words)}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml or screen())
    return ((int(m[1]) + int(m[3])) / 2, (int(m[2]) + int(m[4])) / 2) if m else None
def table(xml=None):
    """The table as the screen tells it: the name of the hills, every card still there by (row from the back, place in the row) with its number (None face down) and its box,
    how many cards the pile holds and where it is, and the card last put down (0 for the star). None once the trail is walked, or while the screen is not all there."""
    xml = xml or screen()
    m = re.search(r'content-desc="\d+번째 산길, ([^,"]+), 패 (\d+)장 남음"', xml)
    if not m: return None
    cards = {}
    for k in re.finditer(r'content-desc="(\d+)줄 (\d+)번째 (?:패 (\d)|덮인 패)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml):
        cards[(int(k[1]), int(k[2]))] = (int(k[3]) if k[3] else None, int(k[4]), int(k[5]), int(k[6]), int(k[7]))
    p = re.search(r'content-desc="더미 (\d+)장"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml) or re.search(r'content-desc="빈 더미, 누르면 다시 섞어요"()[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    t = re.search(r'content-desc="놓인 패 (\d|별)"', xml)
    if not p or not t or len(cards) != int(m[2]): return None
    return {"name": m[1], "cards": cards, "pile": int(p[1] or 0), "at": ((int(p[2]) + int(p[4])) / 2, (int(p[3]) + int(p[5])) / 2), "top": 0 if t[1] == "별" else int(t[1])}
def middle(card): return ((card[1] + card[3]) / 2, (card[2] + card[4]) / 2)
def lying_on(cards, key):
    """The cards that lie on this one, by where they are: those of the next row half a card to either side."""
    cw = cards[key][3] - cards[key][1]
    return [k for k, v in cards.items() if k[0] == key[0] + 1 and .3 * cw < abs(v[1] - cards[key][1]) < .7 * cw]
def fits(rank, top): return top == 0 or (rank - top) % 9 in (1, 8)
def walked(t, key, what):
    """Takes a card and checks what follows: the save has its spot, it is the card last put down, it is gone from the table, and the cards it alone lay on are open now.
    Gives the table as it then is; None when the trail is walked."""
    rank = t["cards"][key][0]; log = steps(); under = [k for k in t["cards"] if key in lying_on(t["cards"], k)]
    tap(middle(t["cards"][key]))
    check(lambda: steps() == log + [str(SPOT[key])], f"{what}: taking the {rank} of row {key[0]} on the {t['top'] or 'star'} was written down as spot {SPOT[key]}", 10)
    end = time.time() + 10; now = None; xml = ""
    while time.time() < end:
        xml = screen(); now = table(xml)
        if now is None and "다음 산길로" in xml: return None
        if now and key not in now["cards"]: break
        time.sleep(.4)
    check(now is not None and key not in now["cards"] and now["top"] == rank and now["pile"] == t["pile"], f"{what}: the {rank} left the table and is the card last put down")
    for k, v in now["cards"].items():
        opened = k in under and not lying_on(now["cards"], k)
        if (opened and v[0] is None) or (not opened and v[0] != t["cards"][k][0]): check(False, f"{what}: the card of row {k[0]} place {k[1]} should be {'open now' if opened else 'as it was'} and is told as {v[0]}")
    return now
def turned(t, what):
    """Turns a card of the pile and checks it: the save has a d more, the pile holds one card less, the table is as it was. Gives the table as it then is."""
    log = steps(); tap(t["at"])
    check(lambda: steps() == log + ["d"], f"{what}: turning a card was written down", 10)
    now = wait(lambda: (lambda n: n if n and n["pile"] == t["pile"] - 1 else None)(table()), 10)
    check(now is not None and {k: v[0] for k, v in now["cards"].items()} == {k: v[0] for k, v in t["cards"].items()}, f"{what}: the pile holds {t['pile'] - 1} cards and the table is as it was (the {now['top'] if now else '?'} came up)")
    return now

shot("1-start")
t = wait(table, 10); check(t is not None, "the table tells a screen reader every card, the pile and the card last put down")
SPOT = {key: i for i, key in enumerate(sorted(t["cards"]))}; first = t
rows = sorted({k[0] for k in t["cards"]})
check(t["name"] == "작은 언덕" and [sum(1 for k in t["cards"] if k[0] == r) for r in rows] == [2, 3, 4], "the first trail is a small hill: rows of two, three and four cards")
check(all((v[0] is not None) == (not lying_on(t["cards"], k)) for k, v in t["cards"].items()) and sum(1 for v in t["cards"].values() if v[0]) == 4, "the four cards of the front row lie open, and every card with one on it lies face down")
check(t["pile"] >= 3 and 1 <= t["top"] <= 9, f"the pile holds {t['pile']} cards and a {t['top']} lies open beside it")
shut = min(k for k, v in t["cards"].items() if v[0] is None)
tap(middle(t["cards"][shut])); time.sleep(1.2); check(steps() == [] and (table() or {}).get("cards") == t["cards"], "a tap on a card that lies face down takes nothing")
wrong = [k for k, v in sorted(t["cards"].items()) if v[0] and not fits(v[0], t["top"])]
if wrong:
    tap(middle(t["cards"][wrong[0]])); time.sleep(1.2); check(steps() == [] and (table() or {}).get("top") == t["top"], f"a tap on the {t['cards'][wrong[0]][0]}, which does not go on the {t['top']}, takes nothing")
else: print("every open card goes on the first card: a card that does not go was not tried", flush=True)
def step(t, what):
    """One move as worked out here: the first open card that goes on the card last put down, or a card of the pile."""
    going = [k for k, v in sorted(t["cards"].items()) if v[0] and fits(v[0], t["top"])]
    return walked(t, going[0], what) if going else turned(t, what)
second = step(t, "the first move"); log1 = steps()
press(again, lambda: steps() == [], "the button took the move back")
check(lambda: (lambda n: n and n["cards"] == first["cards"] and n["top"] == first["top"] and n["pile"] == first["pile"])(table()), "and the table, the pile and the open card are as at the start", 10)
third = step(first, "the same move again"); check(third["cards"] == second["cards"] and third["top"] == second["top"] and steps() == log1, "and it gave the same table as before")
start(); check(lambda: steps() == log1 and (lambda n: n and n["cards"] == second["cards"] and n["top"] == second["top"])(table()), "the table is as it was after a restart", 10)
t = table(); took = 0
for turn in range(12):
    was = len(t["cards"]); t = step(t, f"move {turn + 2}")
    if t is None: break
    took += was - len(t["cards"])
    if turn == 4: shot("2-walking")
check(t is None or took >= 1, f"{took} more cards were taken by the rule worked out here")
def helped(times, what):
    """Presses help so many times, each press waiting for its move to be written down. Stops when the trail is walked."""
    for k in range(times):
        if "다음 산길로" in screen(): return k
        n = len(steps()); press(bulb, lambda: len(steps()) > n or "다음 산길로" in screen(), f"{what}: help made move {k + 1}", 10)
    return times
helped(60, "trail 1")
check(lambda: "다음 산길로" in screen() and "9장을 모두" in screen(), "the first trail is walked, and the game says so", 10)
time.sleep(2); shot("3-done")
tap(find("다음 산길로")); time.sleep(1.5); check(lambda: number() == 2, "the next trail came")

# A pile that runs out is made anew: every card of it is turned, and then one more.
start(2); t = wait(table, 10); check(t is not None and t["name"] == "나란한 능선", "the second trail is a ridge"); had = t["pile"]
for k in range(had): tap(t["at"])
check(lambda: steps() == ["d"] * had and (table() or {}).get("pile") == 0, f"after {had} turns the pile is empty, and says a tap makes it anew", 12)
shot("pile-empty"); tap(t["at"]); said = "다시 섞었어요" in screen()  # read at once: the words stay only a few seconds
check(lambda: steps() == ["d"] * (had + 1) and (table() or {}).get("pile") in (had - 1, had), "one more tap made the pile anew from the cards put down and turned its first card", 10)
check(said, "and the game said that the pile was made anew"); shot("pile-anew")

for n, name, many in ((4, "뾰족한 봉우리", 15), (5, "세 봉우리", 16), (8, "큰 산", 21), (10, "가장 높은 산", 28), (16, "큰 산", 21)):
    start(n); t = wait(table, 10); check(t is not None, f"trail {n} tells what lies on it")
    check(t["name"] == name and len(t["cards"]) == many and all((v[0] is not None) == (not lying_on(t["cards"], k)) for k, v in t["cards"].items()), f"trail {n} is {t['name']} with {len(t['cards'])} cards, open where nothing lies on them")
    helped(8, f"trail {n}"); time.sleep(.8); shot(f"trail-{n:02d}")
# Help alone walks a trail.
start(6); made = helped(90, "trail 6")
check(lambda: "다음 산길로" in screen() and "장을 모두" in screen(), f"help alone walked trail 6 in {made} moves", 10)
time.sleep(2); shot("trail-06-done")
start(14); tap(find("걸은 산길 보기")); time.sleep(6); shot("4-album")
for size in ("2400x1080", "1080x420", "420x1080"):  # a phone on its side, and a sliver of a split screen both ways
    sh(f"wm size {size}"); time.sleep(3); start(10); shot(f"size-{size}")
    w, h = map(int, size.split("x"))
    for x, y in ((.3, .6), (.7, .8), (.5, .5), (.2, .5)): tap((x * w, y * h))
sh("wm size reset"); time.sleep(3); start(23)
print(sh(f"monkey -p {PKG} -s 7 --throttle 15 --pct-touch 60 --pct-motion 30 --pct-rotation 5 --pct-syskeys 0 --pct-appswitch 5 --ignore-security-exceptions 3000 2>&1 | tail -3"))
sh("cmd statusbar collapse"); sh("input keyevent 4")  # the monkey sometimes leaves the shade of the system, or a dialog opened from it, over the game
# Other apps on the emulator crash too, so keep every trace but judge only by this game's.
crashes = adb("logcat", "-b", "crash", "-d"); (OUT / "crashes.txt").write_text(crashes, "utf-8")
check(f"Process: {PKG}" not in crashes and f">>> {PKG} <<<" not in crashes, "the game never crashed"); print(adb("logcat", "-d", "-s", "Oreurak:W")[-300:])
sh("input keyevent 3"); time.sleep(1)  # home first: what the monkey left open is not in the way of the next start
adb("install", "-r", RELEASE); sh("am start -n com.jeiel85.oreurak/.ui.MainActivity")
check(lambda: "com.jeiel85.oreurak/" in sh("dumpsys activity activities | grep topResumed || true"), "the shrunk release build runs", 30); time.sleep(6); shot("5-release")
