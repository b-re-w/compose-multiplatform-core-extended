#!/usr/bin/env python3
"""Probe instrument (probe/396-timing-10, not for merging): lines up a UTM screen recording of
the Windows VM with a PROBE_TRIPLE=1 resize probe log, and prints, per size change, for each of
the three sources (dd: desktop duplication, wgc: Windows.Graphics.Capture, utm: the recording)
whether an old-picture frame was seen and when, on the probe's QPC clock.

  python3 vm-align.py --video run.mov --log probe.log [--width 640] [--ffmpeg ffmpeg] [--verbose]

Stdlib only; ffmpeg/ffprobe give raw RGB frames and their times. The stamp and the picture judge
mirror c/test/win32_probe_stamp.h: 18 blocks (yellow, 16 bits white/black MSB first, cyan) at
client 8,8; intact = the grey run right of and below the stamp ends in the magenta strip with no
more picture or black after it. Verdicts: intact, cut, padded, no-stamp.

Clock lock: the probe paints its window in 8 flat colours (red, blue, white, black, red, white,
blue, black) before the size changes; the recording's colour changes at the window's centre are
matched in order to the probe's own times for them (desktop duplication's "dd flash colour"
lines when present, else the draw times), and the median offset maps video time to QPC.

A frame is OLD when its stamp was drawn before the size change began and the picture is cut or
padded (the old picture in the new rectangle); PARTIAL when the stamp is of the change and the
picture is cut or padded.
"""
import argparse
import json
import re
import statistics
import subprocess
import sys

BLOCKS = 18
BITS = 16
FLASH_COLOURS = {0xFF0000: "red", 0x0000FF: "blue", 0xFFFFFF: "white", 0x000000: "black"}
CHANGE_PHASES = {"maximise", "restore", "left-half", "back"}


# ---- the judge (mirror of win32_probe_stamp.h; pixels are (r, g, b) tuples) ----
def yellow(p): return p[0] > 170 and p[1] > 170 and p[2] < 100
def cyan(p): return p[0] < 100 and p[1] > 170 and p[2] > 170
def magenta(p): return p[0] > 150 and p[2] > 150 and p[1] < 110
def grey(p): return all(0x50 - 36 < c < 0x50 + 36 for c in p)
def black(p): return p[0] < 40 and p[1] < 40 and p[2] < 40


class Image:
    def __init__(self, data, width, height):
        self.data, self.width, self.height = data, width, height

    def px(self, x, y):
        i = (y * self.width + x) * 3
        return self.data[i], self.data[i + 1], self.data[i + 2]

    def inside(self, x, y):
        return 0 <= x < self.width and 0 <= y < self.height


def stamp_at(img, x, y):
    """The stamp whose yellow block has a pixel at x, y (the run's left end is found first)."""
    while x > 0 and yellow(img.px(x - 1, y)):
        x -= 1
    while y > 0 and yellow(img.px(x, y - 1)):
        y -= 1
    run = 0
    while x + run < img.width and yellow(img.px(x + run, y)):
        run += 1
    p = run
    cy = y + p // 2
    cx = x + (BLOCKS - 1) * p + p // 2
    if run < 2 or cy >= img.height or cx >= img.width or not cyan(img.px(cx, cy)):
        return None
    value = 0
    for bit in range(BITS):
        q = img.px(x + (1 + bit) * p + p // 2, cy)
        value = (value << 1) | (1 if sum(q) / 3 > 128 else 0)
    return value, x, y, p


_hint = [None]


def stamp_find(img):
    """Near where the last stamp was first, then the whole frame on a 2 px grid."""
    tried = set()
    if _hint[0] is not None:
        hx, hy = _hint[0]
        for y in range(max(0, hy - 24), min(img.height, hy + 25), 2):
            for x in range(max(0, hx - 24), min(img.width, hx + 25), 2):
                if yellow(img.px(x, y)):
                    found = stamp_at(img, x, y)
                    if found:
                        _hint[0] = (found[1], found[2])
                        return found
    for y in range(0, img.height, 2):
        for x in range(0, img.width, 2):
            if yellow(img.px(x, y)):
                key = (x // 8, y // 8)
                if key in tried:
                    continue
                tried.add(key)
                found = stamp_at(img, x, y)
                if found:
                    _hint[0] = (found[1], found[2])
                    return found
    return None


def edge(img, x, y, dx, dy, scale):
    while img.inside(x, y) and grey(img.px(x, y)):
        x, y = x + dx, y + dy
    strip = False
    for _ in range(scale * 2 + 2):
        if not img.inside(x, y):
            break
        if magenta(img.px(x, y)):
            strip = True
            break
        x, y = x + dx, y + dy
    if not strip:
        return 0
    while img.inside(x, y) and magenta(img.px(x, y)):
        x, y = x + dx, y + dy
    more = 0
    while img.inside(x, y) and (grey(img.px(x, y)) or black(img.px(x, y))):
        more += 1
        x, y = x + dx, y + dy
    return -1 if more > scale * 2 + 2 else 1


def judge(img):
    found = stamp_find(img)
    if found is None:
        return None, "no-stamp", None
    value, x, y, p = found
    scale = max(1, p // 4)
    right = edge(img, x, y + 3 * p, 1, 0, scale)
    bottom = edge(img, x + p // 2, y + 2 * p, 0, 1, scale)
    if right == 0 or bottom == 0:
        return value, "cut", found
    if right < 0 or bottom < 0:
        return value, "padded", found
    return value, "intact", found


def colour_name(p, tolerance=60):
    for rgb, name in FLASH_COLOURS.items():
        r, g, b = (rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255
        if abs(p[0] - r) < tolerance and abs(p[1] - g) < tolerance and abs(p[2] - b) < tolerance:
            return name
    return None


# ---- the probe log ----
def read_log(path):
    log = {"phases": [], "stamps": [], "requested": [], "dd_flash": [], "frames": {"dd": [], "wgc": []}}
    with open(path, encoding="utf-8", errors="replace") as f:
        for line in f:
            m = re.search(r"probe: phase ([a-z-]+) at ([0-9.]+) ms", line)
            if m:
                log["phases"].append((m.group(1), float(m.group(2))))
                continue
            m = re.search(r"probe: triple stamp (\d+) (\d+)x(\d+) drawn at ([0-9.]+) ms", line)
            if m:
                log["stamps"].append((int(m.group(1)), int(m.group(2)), int(m.group(3)), float(m.group(4))))
                continue
            m = re.search(r"probe: triple flash (\d+) colour ([0-9a-f]{6}) requested at ([0-9.]+) ms", line)
            if m:
                log["requested"].append((int(m.group(2), 16), float(m.group(3))))
                continue
            m = re.search(r"probe: triple dd flash colour ([0-9a-f]{6}) at ([0-9.]+) ms", line)
            if m:
                log["dd_flash"].append((int(m.group(1), 16), float(m.group(2))))
                continue
            m = re.search(r"probe: triple (dd|wgc) frame \d+ qpc ([0-9.]+) ms phase \S+ stamp (-?\d+) verdict (\S+)", line)
            if m:
                log["frames"][m.group(1)].append((float(m.group(2)), int(m.group(3)), m.group(4)))
    return log


def flash_reference(log):
    """The probe's QPC time of each flash colour: dd's first sighting after its request, else the request."""
    reference = []
    for colour, asked in log["requested"]:
        seen = [t for c, t in log["dd_flash"] if c == colour and t >= asked - 1.0]
        later = [t for t in seen if not reference or t > reference[-1][1]]
        reference.append((colour, later[0] if later else asked, "dd" if later else "requested"))
    return reference


# ---- the video ----
def probe_video(ffprobe, video):
    out = subprocess.run([ffprobe, "-v", "error", "-select_streams", "v:0", "-show_entries",
                          "stream=width,height", "-of", "json", video], capture_output=True, check=True, text=True)
    stream = json.loads(out.stdout)["streams"][0]
    return int(stream["width"]), int(stream["height"])


def video_frames(ffmpeg, video, width, height):
    """(time in s, Image) for every frame, with its own presentation time (no frame-rate conversion)."""
    command = [ffmpeg, "-v", "info", "-nostats", "-i", video, "-map", "0:v:0", "-fps_mode", "passthrough",
               "-vf", "showinfo,scale=%d:%d:flags=area" % (width, height), "-f", "rawvideo", "-pix_fmt", "rgb24", "-"]
    process = subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    out, err = process.communicate()
    if process.returncode != 0:
        sys.exit("ffmpeg failed:\n" + err.decode(errors="replace")[-2000:])
    times = [float(m) for m in re.findall(r"pts_time:\s*([0-9.]+)", err.decode(errors="replace"))]
    size = width * height * 3
    count = len(out) // size
    for i in range(count):
        yield (times[i] if i < len(times) else None), Image(out[i * size:(i + 1) * size], width, height)


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--video", required=True)
    parser.add_argument("--log", required=True)
    parser.add_argument("--width", type=int, default=640, help="frames are scaled to this width first")
    parser.add_argument("--ffmpeg", default="ffmpeg")
    parser.add_argument("--ffprobe", default="ffprobe")
    parser.add_argument("--verbose", action="store_true")
    args = parser.parse_args()

    log = read_log(args.log)
    if not log["phases"]:
        sys.exit("no 'probe: phase' lines in %s" % args.log)
    vw, vh = probe_video(args.ffprobe, args.video)
    width = args.width
    height = max(2, int(round(vh * width / vw / 2)) * 2)

    # Pass over the video: stamps and verdicts, and the flash colour at the window's centre (found
    # from the stamp of the first stamped frame: client origin = stamp - 8 px, centre = +320,+240).
    frames, centre, events, last = [], None, [], None
    for t, img in video_frames(args.ffmpeg, args.video, width, height):
        if t is None:
            continue
        value, verdict, found = judge(img)
        if found is not None and centre is None:
            _, x, y, p = found
            k = p / 16.0
            centre = (int(x - 8 * k + 320 * k), int(y - 8 * k + 240 * k))
        frames.append((t, value, verdict))
        if centre is not None and img.inside(*centre):
            name = colour_name(img.px(*centre))
            if name != last:
                last = name
                if name is not None:
                    events.append((t, name))
        if args.verbose:
            print("utm frame t=%.4f s stamp %s verdict %s" % (t, value, verdict))
    if not frames:
        sys.exit("no video frames read")

    # Lock: the logged flash sequence matched, in order, against the recording's colour changes.
    reference = flash_reference(log)
    offset, spread = None, None
    if reference:
        names = [FLASH_COLOURS[c] for c, _, _ in reference]
        for start in range(len(events)):
            matched, j = [], start
            for name in names:
                while j < len(events) and events[j][1] != name:
                    j += 1
                if j == len(events):
                    break
                matched.append(events[j][0])
                j += 1
            if len(matched) == len(names) and matched[-1] - matched[0] < 10.0:
                diffs = [q - t * 1000.0 for (_, q, _), t in zip(reference, matched)]
                offset, spread = statistics.median(diffs), max(diffs) - min(diffs)
                break
    if offset is None:
        print("clock lock: FAILED (flash sequence not found in the recording; colour changes seen: %d)" % len(events))
        print("utm: not aligned; dd and wgc below are on QPC already")
    else:
        print("clock lock: qpc_ms = video_s * 1000 + %.3f (flash fit spread %.1f ms, reference %s)"
              % (offset, spread, ",".join(sorted({r for _, _, r in reference}))))

    sources = {"dd": log["frames"]["dd"], "wgc": log["frames"]["wgc"]}
    sources["utm"] = [(t * 1000.0 + offset, v if v is not None else -1, verdict) for t, v, verdict in frames] \
        if offset is not None else []

    # Stamps: value -> draw times (16-bit values; the latest draw at or before a frame is its draw).
    draws = {}
    for value, w, h, at in log["stamps"]:
        draws.setdefault(value, []).append((at, w, h))

    def drawn_at(value, when):
        best = None
        for at, w, h in draws.get(value, []):
            if at <= when + 0.5 and (best is None or at > best[0]):
                best = (at, w, h)
        return best

    phases = log["phases"]
    print("%-10s %-11s %-6s %s" % ("change", "at qpc ms", "source", "result"))
    for i, (name, start) in enumerate(phases):
        if name not in CHANGE_PHASES:
            continue
        end = phases[i + 1][1] if i + 1 < len(phases) else start + 700.0
        for source in ("dd", "wgc", "utm"):
            rows = [r for r in sources[source] if start <= r[0] < end]
            if not rows:
                print("%-10s %11.1f %-6s no frames" % (name, start, source))
                continue
            old, partial = [], []
            for when, value, verdict in rows:
                if verdict not in ("cut", "padded") or value < 0:
                    continue
                draw = drawn_at(value, when)
                if draw is not None and draw[0] < start:
                    old.append((when, verdict, draw))
                else:
                    partial.append((when, verdict, draw))
            text = "%d frames; " % len(rows)
            if old:
                text += "OLD picture seen: %d frames, first at +%.1f ms, last at +%.1f ms (%s, stamp drawn %dx%d)" % (
                    len(old), old[0][0] - start, old[-1][0] - start, old[0][1], old[0][2][1], old[0][2][2])
            else:
                text += "no old picture"
            if partial:
                text += "; PARTIAL %d frames, first at +%.1f ms (%s)" % (len(partial), partial[0][0] - start,
                                                                       partial[0][1])
            print("%-10s %11.1f %-6s %s" % (name, start, source, text))
    return 0


if __name__ == "__main__":
    sys.exit(main())
