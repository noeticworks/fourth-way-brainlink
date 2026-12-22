"""Makes the summary of every recording and one page that shows them all.

  python pc/page.py                          recordings/old-app and recordings/v2  ->  data/
  python pc/page.py --out <folder> <recordings-folder> ...

The numbers come from the core (the engine that also runs on the phone), through its command
line. This file computes nothing: it prints each number as the engine gives it. The page is plain
HTML with no script, so it opens from disk. It is written again only when something changed.
"""
import argparse
import datetime
import html
import os
import json
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PACKAGE = "gr.fourthway.brainlink2"

# State of a stretch of time: (key in the summary, name on the page).
STATES = [
    ("settled_steady", "Steady"),
    ("active_shift", "Change"),
    ("drowsy_risk", "Drowsy signs"),
    ("noisy", "Noise"),
    ("spectrum_unavailable", "Too little data"),
    ("no_signal", "No signal"),
]
# The columns of a row: (key in the summary, heading, unit).
COLUMNS = [
    ("contactPercent", "Contact", "%"),
    ("capturedPercent", "Captured", "%"),
    ("cleanPercent", "Clean", "%"),
    ("noisyPercent", "Noise", "%"),
    ("settledPercent", "Steady", "%"),
    ("activePercent", "Change", "%"),
    ("drowsyPercent", "Drowsy", "%"),
    ("medianAlphaTheta", "Alpha/theta", ""),
    ("medianIafHz", "IAF", " Hz"),
]
BANDS = [
    ("meanDThetaDb", "Theta"),
    ("meanDLowAlphaDb", "Low alpha"),
    ("meanDHighAlphaDb", "High alpha"),
    ("meanDLowBetaDb", "Low beta"),
    ("meanDHighBetaDb", "High beta"),
]
MEANINGS = [
    ("Contact", "Share of the time with the headset linked and touching the skin well."),
    ("Captured", "Share of the time with enough samples saved to analyse."),
    ("Clean", "Share of the time in windows that passed the noise checks. Clean is the sum of steady, change and drowsy signs."),
    ("Noise", "Windows spoiled by muscle tension or movement, or with under 55% of their 2-second slices clean."),
    ("Steady", "A clean window whose mix of rhythms (theta to high beta) stayed close to the window before it, with beta at most 1.8 dB over the reference."),
    ("Change", "A clean window whose mix of rhythms moved away from the window before it, or with beta more than 1.8 dB over the reference. "
               "It says that the pattern moved. It does not say that attention was good or bad."),
    ("Drowsy signs", "Alpha at least 2 dB under the reference together with more theta or delta, or a downward nod of the head."),
    ("Alpha/theta", "Power at 8–13 Hz over power at 4–8 Hz; the middle value of the clean windows."),
    ("IAF", "The frequency of the alpha peak, in Hz."),
    ("Bands against the reference", "Each rhythm's share of the 4–45 Hz power, in dB over or under the reference."),
]
REFERENCES = {
    "pre_session": "its own reference, taken right before the recording",
    "saved_context": "a saved reference from an earlier day",
    "session_self": "none taken, so the recording is compared with its own average",
}
KINDS = {"sitting": "Sitting", "day_monitor": "Day", "research": "Research", "body_point": "Point in the body", "control_usual": "Comparison", "custom": "My own"}
MONTHS = "Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec".split()

CSS = """
:root{color-scheme:light dark;--bg:#fff;--fg:#191919;--dim:#666;--line:#e2e2e2;--soft:#f5f5f5;
--steady:#366942;--change:#8a5a24;--drowsy:#345d85;--noisy:#a83e32;--little:#c4c4c4}
@media (prefers-color-scheme:dark){:root{--bg:#191919;--fg:#efefef;--dim:#9c9c9c;--line:#363636;--soft:#232323;
--steady:#7da371;--change:#cca870;--drowsy:#6e94bd;--noisy:#cc6e5e;--little:#555}}
body{margin:0 auto;max-width:1280px;padding:28px 24px 48px;background:var(--bg);color:var(--fg);font:14px/1.45 system-ui,"Segoe UI",sans-serif}
h1{font-size:22px;margin:0 0 4px}h2{font-size:16px;margin:36px 0 8px}
p,.more{color:var(--dim)}.lead{margin:0 0 16px}
.wide{overflow-x:auto}.list{min-width:1080px}
.grid{display:grid;grid-template-columns:148px 58px 58px repeat(7,62px) 78px 68px minmax(170px,1fr);gap:0 10px;align-items:center;padding:7px 8px}
.grid>span{text-align:right;font-variant-numeric:tabular-nums;white-space:nowrap}
.grid>.l{text-align:left}
.head{color:var(--dim);font-size:12px;border-bottom:1px solid var(--line)}
details{border-bottom:1px solid var(--line)}
summary{cursor:pointer;list-style:none}summary::-webkit-details-marker{display:none}
summary:hover,details[open]>summary{background:var(--soft)}
.when::before{content:"\\25B8";display:inline-block;width:14px;color:var(--dim)}
details[open] .when::before{content:"\\25BE"}
.flag{color:var(--dim);font-size:12px}
.strip{display:flex;gap:1px;height:14px}.more .strip{gap:2px;height:20px}
.strip i{display:block;min-width:1px;border-radius:2px}
.dot{display:inline-block;width:10px;height:10px;border-radius:2px;margin-right:5px;vertical-align:-1px}
.s-settled_steady{background:var(--steady)}.s-active_shift{background:var(--change)}.s-drowsy_risk{background:var(--drowsy)}
.s-noisy{background:var(--noisy)}.s-spectrum_unavailable{background:var(--little)}
.s-no_signal{background:transparent;box-shadow:inset 0 0 0 1px var(--little)}
.legend{display:flex;flex-wrap:wrap;gap:4px 18px;margin:0 0 14px;color:var(--dim);font-size:12px}
.more{padding:6px 8px 16px 22px;max-width:900px}.more b{color:var(--fg);font-weight:600}
.ends{display:flex;justify-content:space-between;font-size:12px;font-variant-numeric:tabular-nums}
table{border-collapse:collapse;margin:8px 0}td,th{padding:3px 14px 3px 0;text-align:left;vertical-align:top;font-weight:400}
th{color:var(--dim);font-size:12px}td.n{text-align:right;font-variant-numeric:tabular-nums}
.means td:first-child{color:var(--fg);white-space:nowrap}.means td{color:var(--dim)}
"""


def engine():
    """The compiled core. It is compiled again when a source file is newer than the classes.
    A caller that has just compiled it (tests/run.py) names its classes in FW2_CLASSES."""
    if os.environ.get("FW2_CLASSES"):
        return Path(os.environ["FW2_CLASSES"])
    classes = ROOT / "build" / "core"
    stamp = classes / ".built"
    sources = sorted((ROOT / "core").glob("*.java"))
    if not stamp.exists() or stamp.stat().st_mtime < max(p.stat().st_mtime for p in sources):
        shutil.rmtree(classes, ignore_errors=True)
        classes.mkdir(parents=True, exist_ok=True)
        c = subprocess.run(["javac", "-encoding", "UTF-8", "--release", "8", "-Xlint:-options", "-nowarn",
                            "-d", str(classes), *map(str, sources)], capture_output=True, text=True)
        if c.returncode:
            sys.exit("javac failed:\n" + c.stdout + c.stderr)
        stamp.write_text("")
    return classes


def number(value):
    """A number exactly as the engine rounded it; a value the recording could not give is a dash."""
    if value is None:
        return "–"
    text = ("%.4f" % value).rstrip("0").rstrip(".")
    return "0" if text == "-0" else text


def clock(ms):
    seconds = int(ms) // 1000
    if seconds >= 3600:
        return "%d:%02d:%02d" % (seconds // 3600, seconds // 60 % 60, seconds % 60)
    return "%d:%02d" % (seconds // 60, seconds % 60)


def when(stem):
    """The date and time in the recording's name, which the phone wrote in its own local time."""
    try:
        t = datetime.datetime.strptime(stem[:15], "%Y%m%d-%H%M%S")
    except ValueError:
        return stem
    return "%d %s %d, %02d:%02d" % (t.day, MONTHS[t.month - 1], t.year, t.hour, t.minute)


def strip(summary):
    total = max(1, summary.get("durationMs") or 1)
    names = dict(STATES)
    parts = []
    for phase in summary.get("phases") or []:
        length = max(0, phase["endMs"] - phase["startMs"])
        state = phase.get("state", "")
        parts.append('<i class="s-%s" style="flex:%d 1 0" title="%s, %s to %s"></i>' % (
            html.escape(state), max(1, round(1000 * length / total)), html.escape(names.get(state, state)),
            clock(phase["startMs"]), clock(phase["endMs"])))
    return '<span class="strip l" role="img" aria-label="states over time">%s</span>' % "".join(parts)


def cell(summary, key, unit, signed=False):
    value = summary.get(key)
    text = number(value)
    if value is not None:
        text = ("+" if signed and value > 0 else "") + text + unit
    return '<span data-k="%s">%s</span>' % (key, text)


def recording(stem, s):
    e = html.escape
    flag = "" if s.get("complete", True) else ' <span class="flag" data-k="flag" title="%s">&#9888; incomplete</span>' % e(s.get("completenessIssue", ""))
    row = ['<span class="l when" data-k="when">%s%s</span>' % (e(when(stem)), flag),
           '<span class="l" data-k="category">%s</span>' % e(KINDS.get(s.get("category"), s.get("category") or "–")),
           '<span data-k="durationMs">%s</span>' % clock(s.get("durationMs", 0))]
    row += [cell(s, key, unit) for key, _, unit in COLUMNS]
    row.append(strip(s))

    more = ['<p><b>Reference:</b> <span data-k="baselineSource">%s</span>. <b>Eyes:</b> %s. <b>File:</b> %s</p>' % (
        e(REFERENCES.get(s.get("baselineSource"), s.get("baselineSource") or "unknown")), e(s.get("eyes") or "unknown"), e(stem))]
    if not s.get("complete", True):
        more.append('<p><b>Incomplete:</b> %s</p>' % e((s.get("completenessIssue") or "unknown").replace("_", " ").replace(",", ", ")))
    more.append('%s<div class="ends"><span>0:00</span><span>%s</span></div>' % (strip(s), clock(s.get("durationMs", 0))))
    more.append('<table><tr><th>Bands against the reference</th>%s</tr><tr><td></td>%s</tr></table>' % (
        "".join("<th>%s</th>" % name for _, name in BANDS),
        "".join('<td class="n">%s</td>' % cell(s, key, " dB", signed=True) for key, _ in BANDS)))
    activities = s.get("activitySummaries") or []
    if activities:
        rows = "".join('<tr><td data-k="activity%d.label">%s</td><td class="n" data-k="activity%d.durationMs">%s</td>'
                       '<td class="n" data-k="activity%d.windows">%d of %d</td><td class="n" data-k="activity%d.meanAlphaTheta">%s</td></tr>' % (
                           i, e(a.get("label") or "–"), i, clock(a.get("durationMs", 0)), i, a.get("cleanWindows", 0), a.get("totalWindows", 0),
                           i, number(a.get("meanAlphaTheta"))) for i, a in enumerate(activities))
        more.append('<table><tr><th>Activity</th><th>Length</th><th>Clean windows</th><th>Alpha/theta</th></tr>%s</table>' % rows)
    return '<details data-rec="%s"><summary class="grid">%s</summary><div class="more">%s</div></details>' % (
        e(stem), "".join(row), "".join(more))


def render(recordings):
    """The whole page for a list of (stem, summary), newest first."""
    swatch = {"Steady": "settled_steady", "Change": "active_shift", "Drowsy": "drowsy_risk", "Noise": "noisy"}
    head = ['<span class="l">When</span>', '<span class="l">Kind</span>', "<span>Length</span>"]
    for _, name, _ in COLUMNS:
        dot = '<i class="dot s-%s"></i>' % swatch[name] if name in swatch else ""
        head.append("<span>%s%s</span>" % (dot, name))
    head.append('<span class="l">States over time</span>')
    legend = "".join('<span><i class="dot s-%s"></i>%s</span>' % (key, name) for key, name in STATES)
    means = "".join("<tr><td>%s</td><td>%s</td></tr>" % (html.escape(a), html.escape(b)) for a, b in MEANINGS)
    return "\n".join([
        '<!DOCTYPE html>', '<html lang="en"><head><meta charset="utf-8">',
        '<meta name="viewport" content="width=device-width,initial-scale=1">',
        "<title>Fourth Way 2: recordings</title>", "<style>%s</style></head><body>" % CSS,
        "<h1>Recordings</h1>",
        '<p class="lead">%d recordings, newest first. Open a row for its bands, reference and activities. '
        "The numbers come from the same engine that runs on the phone.</p>" % len(recordings),
        '<div class="legend">%s</div>' % legend,
        '<div class="wide"><div class="list">', '<div class="grid head">%s</div>' % "".join(head),
        *[recording(stem, s) for stem, s in recordings],
        "</div></div>",
        "<h2>What each number means</h2>", '<table class="means">%s</table>' % means,
        "<p>A window is 10 s long in recordings of up to 15 minutes, 30 s up to 60 minutes and 60 s beyond that. "
        "A percentage is a share of the recording's whole length.</p>",
        "</body></html>", ""])


def build(folders, out, say=print):
    """Summaries of every recording in the folders, and the page. Returns the page's path."""
    out = Path(out)
    folders = [Path(f) for f in folders if Path(f).is_dir()]
    summaries = out / "summaries"
    summaries.mkdir(parents=True, exist_ok=True)
    stems = []
    if folders:
        r = subprocess.run(["java", "-Dfile.encoding=UTF-8", "-cp", str(engine()), PACKAGE + ".Cli", "summaries", "--list",
                            str(summaries), *map(str, folders)], capture_output=True, text=True, encoding="utf-8", errors="replace")
        if r.returncode:
            sys.exit("the engine failed:\n" + r.stdout + r.stderr)
        for warning in r.stderr.splitlines():
            if warning.startswith("Warning:"):
                say(warning)
        for line in r.stdout.splitlines():
            if line.startswith("summaries:"):
                say(line)
            elif line.startswith("stem\t"):
                stems.append(line[5:])
            elif line.startswith("missing\t"):
                say("left out for now, no summary yet: " + line[8:])
    recordings = [(s, json.loads((summaries / (s + ".json")).read_text(encoding="utf-8")))
                  for s in sorted(set(stems), reverse=True)]
    page = out / "recordings.html"
    text = render(recordings).encode("utf-8")
    if not page.is_file() or page.read_bytes() != text:
        page.write_bytes(text)
    return page


def main():
    ap = argparse.ArgumentParser(description="Make the summaries and the page of all recordings.")
    ap.add_argument("folders", nargs="*")
    ap.add_argument("--out", default=str(ROOT / "data"))
    args = ap.parse_args()
    if gone := [f for f in args.folders if not Path(f).is_dir()]:
        sys.exit("no such folder: " + ", ".join(gone))
    print("page: " + str(build(args.folders or [ROOT / "recordings" / "old-app", ROOT / "recordings" / "v2"], args.out)))


if __name__ == "__main__":
    main()
