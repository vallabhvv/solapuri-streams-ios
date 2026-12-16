"""Local mock of the Xtream Codes player API, for end-to-end testing without a real provider account.

Serves a tiny fake catalogue; stream URLs redirect (HTTP 302) to public test videos
(Apple / Mux HLS test streams, MDN CC0 sample, test-videos.co.uk clips).

Usage (binds to localhost only):
    python -I mock_xtream.py [port] [--samples DIR]   # default 8085; DIR holds the "Audio format samples" clips
    adb reverse tcp:8085 tcp:8085            # phone/TV reaches it at http://127.0.0.1:8085
Login in the app: server http://127.0.0.1:8085, username demo, password demo.
"""
import json
import os
import sys
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

USER, PASSWORD = "demo", "demo"

LIVE = [
    # id, name, category, target, epg id, catch-up days
    ("1", "Bipbop TS (Apple HLS)", "100", "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_ts/master.m3u8", "apple.ts", 3),
    ("2", "Bipbop fMP4 (Apple HLS)", "100", "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8", "apple.fmp4", 0),
    ("3", "Bipbop 16x9 (Apple HLS)", "101", "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_16x9/bipbop_16x9_variant.m3u8", None, 0),
    ("4", "Big Buck Bunny (Mux HLS)", "101", "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8", "mux.bbb", 3),
]
SERVER_TZ = "Asia/Kolkata"
# Catch-up (timeshift) requests redirect to a single public MPEG-TS file with muxed audio + video
# (the "adv example" segments are video-only, with audio in a separate rendition, so they stall as a plain file).
TIMESHIFT_TARGET = "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_4x3/gear2/fileSequence0.ts"
# Guide entries: ids above, plus display-name-only match for channel 3 ("Bipbop 16x9 (Apple HLS)").
GUIDE_CHANNELS = [("apple.ts", "Bipbop TS"), ("apple.fmp4", "Bipbop fMP4"), ("other.id", "Bipbop 16x9 (Apple HLS)"), ("mux.bbb", "Big Buck Bunny")]
MOVIES = [
    ("10", "Big Buck Bunny", "200", "m3u8", "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8", 2008, "7.9"),
    ("11", "Tears of Steel", "200", "m3u8", "https://test-streams.mux.dev/tos_ismc/main.m3u8", 2012, "6.8"),
    ("12", "Flower (MP4 sample)", "201", "mp4", "https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4", 2020, ""),
    ("13", "Big Buck Bunny clip (MP4)", "201", "mp4", "https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/360/Big_Buck_Bunny_360_10s_1MB.mp4", 2008, "7.0"),
    # Audio-format clips from Media3's test data (libraries/test_data/.../media), served from --samples DIR.
    # Used to check the FFmpeg audio decoders on devices without AC3/DTS decoders. Each is a few seconds long.
    ("20", "AC3 audio (TS)", "202", "ts", "sample:ts/sample_ac3.ts", 2024, ""),
    ("21", "AC3 audio (MP4)", "202", "mp4", "sample:mp4/sample_ac3.mp4", 2024, ""),
    ("22", "E-AC3 audio (TS)", "202", "ts", "sample:ts/sample_eac3.ts", 2024, ""),
    ("23", "DTS audio (TS)", "202", "ts", "sample:ts/sample_dts.ts", 2024, ""),
    ("24", "H.264 video + DTS audio (TS)", "202", "ts", "sample:ts/sample_h264_dts_audio.ts", 2024, ""),
    ("25", "DTS audio (MKV)", "202", "mkv", "sample:mkv/sample_with_dts.mkv", 2024, ""),
]
SAMPLES_DIR = None  # set from --samples; sample: targets 404 without it
SAMPLE_TYPES = {".ts": "video/mp2t", ".mp4": "video/mp4", ".mkv": "video/x-matroska"}
EPISODES = [
    # id, season, number, title, target
    ("501", 1, 1, "Jellyfish", "https://test-videos.co.uk/vids/jellyfish/mp4/h264/360/Jellyfish_360_10s_1MB.mp4"),
    ("502", 1, 2, "Bunny", "https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/360/Big_Buck_Bunny_360_10s_1MB.mp4"),
    ("503", 2, 1, "Flower", "https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4"),
]
TARGETS = {("live", i): t for i, _, _, t, _, _ in LIVE}
TARGETS.update({("movie", i): t for i, _, _, _, t, _, _ in MOVIES})
TARGETS.update({("series", i): t for i, _, _, _, t in EPISODES})


def api(action, query):
    now = int(time.time())
    if action is None:
        return {
            "user_info": {
                "username": USER, "auth": 1, "status": "Active", "exp_date": str(now + 30 * 86400),
                "is_trial": "0", "active_cons": "0", "max_connections": "1", "allowed_output_formats": ["m3u8"],
            },
            "server_info": {"url": "127.0.0.1", "port": "8085", "server_protocol": "http", "timestamp_now": now, "timezone": SERVER_TZ},
        }
    if action == "get_live_categories":
        return [{"category_id": "100", "category_name": "Apple test streams", "parent_id": 0},
                {"category_id": "101", "category_name": "Mixed", "parent_id": 0}]
    if action == "get_live_streams":
        return [{"num": n + 1, "name": name, "stream_type": "live", "stream_id": int(i), "stream_icon": "",
                 "epg_channel_id": epg, "category_id": cat, "tv_archive": 1 if days else 0, "tv_archive_duration": days}
                for n, (i, name, cat, _, epg, days) in enumerate(LIVE)]
    if action == "get_vod_categories":
        return [{"category_id": "200", "category_name": "Open movies (HLS)", "parent_id": 0},
                {"category_id": "201", "category_name": "Short clips (MP4)", "parent_id": 0},
                {"category_id": "202", "category_name": "Audio format samples", "parent_id": 0}]
    if action == "get_vod_streams":
        return [{"num": n + 1, "name": name, "stream_type": "movie", "stream_id": i, "stream_icon": "",
                 "rating": rating, "added": str(now - n * 3600), "category_id": cat, "container_extension": ext}
                for n, (i, name, cat, ext, _, _, rating) in enumerate(MOVIES)]
    if action == "get_vod_info":
        vid = query.get("vod_id", [""])[0]
        m = next((m for m in MOVIES if m[0] == vid), None)
        if not m:
            return {"info": [], "movie_data": {}}
        return {"info": {"plot": f"{m[1]}: public test video used for end-to-end testing.", "genre": "Test",
                         "director": "Blender Foundation / sample", "releasedate": f"{m[5]}-01-01", "duration_secs": "600"},
                "movie_data": {"stream_id": m[0], "name": m[1], "container_extension": m[3]}}
    if action == "get_series_categories":
        return [{"category_id": "300", "category_name": "Test series", "parent_id": 0}]
    if action == "get_series":
        return [{"num": 1, "name": "Open Clips", "series_id": 50, "cover": "", "plot": "Short public test clips.",
                 "genre": "Test", "releaseDate": "2024-01-01", "rating": "8", "category_id": "300"}]
    if action == "get_series_info":
        seasons = {}
        for i, s, e, title, _ in EPISODES:
            seasons.setdefault(str(s), []).append({"id": i, "episode_num": e, "title": title, "container_extension": "mp4",
                                                   "season": s, "info": {"duration_secs": "10", "plot": f"Clip: {title}"}})
        return {"seasons": [], "info": {"name": "Open Clips", "plot": "Short public test clips.", "genre": "Test",
                                        "backdrop_path": []}, "episodes": seasons}
    return []


def xmltv():
    """Programmes every 30 minutes from 8 h ago to 16 h ahead, generated around the current time."""
    half = 1800
    now = int(time.time())
    start = (now // half) * half - 16 * half
    fmt = lambda t: time.strftime("%Y%m%d%H%M%S +0000", time.gmtime(t))
    out = ['<?xml version="1.0" encoding="UTF-8"?>', '<!DOCTYPE tv SYSTEM "xmltv.dtd">', '<tv generator-info-name="mock-xtream">']
    for cid, name in GUIDE_CHANNELS:
        out.append(f'  <channel id="{cid}"><display-name>{name}</display-name></channel>')
    for cid, name in GUIDE_CHANNELS:
        for k in range(48):
            s = start + k * half
            out.append(
                f'  <programme start="{fmt(s)}" stop="{fmt(s + half)}" channel="{cid}">'
                f'<title>{name} · Show {k + 1}</title><desc>Mock programme {k + 1} on {name} (generated test data).</desc>'
                f'<category>Test</category></programme>'
            )
    out.append("</tv>")
    return "\n".join(out).encode()


class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):  # credentials are fake, but keep logs path-only anyway
        sys.stdout.write("%s %s\n" % (self.command, urlparse(self.path).path))
        sys.stdout.flush()

    def do_GET(self):
        url = urlparse(self.path)
        parts = [p for p in url.path.split("/") if p]
        query = parse_qs(url.query)
        if parts[-1:] == ["player_api.php"]:
            if query.get("username", [""])[0] != USER or query.get("password", [""])[0] != PASSWORD:
                return self.send_json({"user_info": {"auth": 0}})
            return self.send_json(api(query.get("action", [None])[0], query))
        if parts[-1:] == ["xmltv.php"] or parts == ["epg.xml"]:
            if parts[-1:] == ["xmltv.php"] and query.get("username", [""])[0] != USER:
                self.send_response(403)
                self.end_headers()
                return
            body = xmltv()
            self.send_response(200)
            self.send_header("Content-Type", "application/xml")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return
        if len(parts) == 6 and parts[0] == "timeshift" and parts[1] == USER and parts[2] == PASSWORD:
            # /timeshift/{user}/{pass}/{minutes}/{YYYY-MM-DD:HH-MM}/{id}.ts  (start in server timezone)
            sys.stdout.write(f"TIMESHIFT minutes={parts[3]} start={parts[4]} ({SERVER_TZ}) stream={parts[5]}\n")
            sys.stdout.flush()
            self.send_response(302)
            self.send_header("Location", TIMESHIFT_TARGET)
            self.end_headers()
            return
        if len(parts) == 4 and parts[0] in ("live", "movie", "series") and parts[1] == USER and parts[2] == PASSWORD:
            target = TARGETS.get((parts[0], parts[3].split(".")[0]))
            if target and target.startswith("sample:"):
                return self.send_sample(target[len("sample:"):])
            if target:
                self.send_response(302)
                self.send_header("Location", target)
                self.end_headers()
                return
        self.send_response(404)
        self.end_headers()

    def send_sample(self, relative):
        """Serves a file from SAMPLES_DIR; never anything outside it."""
        if SAMPLES_DIR is None:
            self.send_response(404)
            self.end_headers()
            return
        path = os.path.realpath(os.path.join(SAMPLES_DIR, relative))
        if os.path.commonpath([path, SAMPLES_DIR]) != SAMPLES_DIR or not os.path.isfile(path):
            self.send_response(404)
            self.end_headers()
            return
        with open(path, "rb") as f:
            body = f.read()
        self.send_response(200)
        self.send_header("Content-Type", SAMPLE_TYPES.get(os.path.splitext(path)[1], "application/octet-stream"))
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def send_json(self, payload):
        body = json.dumps(payload).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


if __name__ == "__main__":
    args = sys.argv[1:]
    if "--samples" in args:
        k = args.index("--samples")
        SAMPLES_DIR = os.path.realpath(args[k + 1])
        del args[k:k + 2]
        print(f"audio samples from {SAMPLES_DIR}", flush=True)
    port = int(args[0]) if args else 8085
    print(f"mock Xtream on http://127.0.0.1:{port} (user {USER} / pass {PASSWORD})", flush=True)
    ThreadingHTTPServer(("127.0.0.1", port), Handler).serve_forever()
